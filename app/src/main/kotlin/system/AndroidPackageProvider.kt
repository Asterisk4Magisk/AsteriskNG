// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package system

import android.content.Context

class AndroidPackageProvider(
    context: Context,
    rootAccess: AndroidRootShellGateway,
) {
    private val packageRepository = AndroidPackageRepository(
        context = context.applicationContext,
        exec = { command -> rootAccess.exec(command, ShellExecOptions(logFailure = false)) },
    )

    suspend fun getRootPackagesInfo(type: String, userIds: List<Int>): List<InstalledPackageInfo> {
        return packageRepository.getRootPackagesInfo(type, userIds)
    }

    suspend fun getCurrentUserPackagesInfo(type: String): List<InstalledPackageInfo> {
        return packageRepository.getCurrentUserPackagesInfo(type)
    }
}
