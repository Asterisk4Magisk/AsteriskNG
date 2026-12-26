// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package system

import android.content.Context
import android.content.pm.ApplicationInfo
import features.logs.AndroidAppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidPackageRepository(
    context: Context,
    private val exec: suspend (String) -> ShellExecResult,
) {
    private val appContext = context.applicationContext

    suspend fun getRootPackagesInfo(type: String, userIds: List<Int>): List<InstalledPackageInfo> = withContext(Dispatchers.IO) {
        val packageManager = appContext.packageManager
        val packageEntries = listPackageEntries(type, userIds)
        val applicationInfoCache = HashMap<String, ApplicationInfo?>()

        packageEntries.map { entry ->
            val applicationInfo = applicationInfoCache.getOrPut(entry.packageName) {
                runCatching { packageManager.getApplicationInfoCompat(entry.packageName) }
                    .onFailure { error ->
                        AndroidAppLogger.warn(LogTag, "Failed to load application info", error)
                    }
                    .getOrNull()
            }
            InstalledPackageInfo(
                packageName = entry.packageName,
                appLabel = applicationInfo?.loadLabel(packageManager)?.toString() ?: entry.packageName,
                isSystem = applicationInfo?.isSystemApp() == true,
                uid = entry.uid,
            )
        }.sortedByAppIdentity()
    }

    suspend fun getCurrentUserPackagesInfo(type: String): List<InstalledPackageInfo> = withContext(Dispatchers.IO) {
        val packageManager = appContext.packageManager
        packageManager.getInstalledApplicationsCompat()
            .mapNotNull { applicationInfo ->
                val matchesPackageScope = when (type) {
                    ANDROID_PACKAGE_SCOPE_SYSTEM -> applicationInfo.isSystemApp()
                    ANDROID_PACKAGE_SCOPE_USER -> !applicationInfo.isSystemApp()
                    else -> true
                }
                if (!matchesPackageScope) {
                    return@mapNotNull null
                }
                InstalledPackageInfo(
                    packageName = applicationInfo.packageName,
                    appLabel = applicationInfo.loadLabel(packageManager).toString(),
                    isSystem = applicationInfo.isSystemApp(),
                    uid = applicationInfo.uid,
                )
            }
            .distinctBy { info -> "${info.uid}:${info.packageName}" }
            .sortedByAppIdentity()
    }

    private suspend fun listPackageEntries(type: String, userIds: List<Int>): List<ListedPackage> {
        return userIds.flatMap { userId ->
            val result = exec(packageListCommand(type, userId))
            if (result.errno == 0) {
                parsePackageList(userId, result.stdout)
            } else {
                AndroidAppLogger.warn(
                    LogTag,
                    "Failed to list packages | user=$userId exit_code=${result.errno}",
                )
                emptyList()
            }
        }
    }

    private companion object {
        private const val LogTag = "AndroidPackageRepository"
    }
}

internal data class ListedPackage(
    val packageName: String,
    val uid: Int,
)

private fun packageListCommand(type: String, userId: Int): String {
    val scopeFlag = when (type) {
        ANDROID_PACKAGE_SCOPE_SYSTEM -> "-s"
        ANDROID_PACKAGE_SCOPE_USER -> "-3"
        ANDROID_PACKAGE_SCOPE_ALL -> null
        else -> null
    }
    return buildList {
        add("cmd package list packages")
        scopeFlag?.let(::add)
        add("-U")
        add("--user")
        add(userId.toString())
    }.joinToString(" ")
}

internal fun parsePackageList(userId: Int, output: String): List<ListedPackage> {
    return output.lineSequence()
        .mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            val packageName = parts.firstOrNull { part -> part.startsWith("package:") }
                ?.removePrefix("package:")
                ?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            val uid = parts.firstOrNull { part -> part.startsWith("uid:") }
                ?.removePrefix("uid:")
                ?.toIntOrNull()
                ?: return@mapNotNull null
            ListedPackage(
                packageName = packageName,
                // Some package managers report only the app ID even with --user.
                uid = if (uid < ANDROID_USER_UID_RANGE) userId * ANDROID_USER_UID_RANGE + uid else uid,
            )
        }
        .toList()
}

private fun ApplicationInfo.isSystemApp(): Boolean {
    return flags and ApplicationInfo.FLAG_SYSTEM != 0 ||
        flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
}

private fun List<InstalledPackageInfo>.sortedByAppIdentity(): List<InstalledPackageInfo> {
    return sortedWith(
        compareBy<InstalledPackageInfo> { info -> info.uid }
            .thenBy { info -> info.appLabel },
    )
}
