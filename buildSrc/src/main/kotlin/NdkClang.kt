// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

import org.gradle.api.GradleException
import java.io.File

internal enum class NdkAbiTarget(
    val androidAbi: String,
    val clangTarget: String,
) {
    Arm64("arm64-v8a", "aarch64-linux-android"),
    Arm32("armeabi-v7a", "armv7a-linux-androideabi"),
    X86("x86", "i686-linux-android"),
    X64("x86_64", "x86_64-linux-android"),
}

internal fun String.toNdkAbiTarget(module: String): NdkAbiTarget =
    NdkAbiTarget.entries.firstOrNull { it.androidAbi == this }
        ?: throw GradleException("Unsupported $module ABI: $this")

internal fun ndkHostTag(): String = when {
    System.getProperty("os.name").startsWith("Windows", ignoreCase = true) -> "windows-x86_64"
    System.getProperty("os.name").contains("Mac", ignoreCase = true) -> "darwin-x86_64"
    else -> "linux-x86_64"
}

internal fun findNdkClang(ndkDir: File, target: NdkAbiTarget, minSdk: Int): File {
    val hostTag = ndkHostTag()
    val suffix = if (hostTag.startsWith("windows")) ".cmd" else ""
    val executableName = "${target.clangTarget}$minSdk-clang$suffix"
    val clang = ndkDir.resolve("toolchains/llvm/prebuilt/$hostTag/bin/$executableName")
    if (!clang.exists()) {
        throw GradleException("Android NDK clang not found: ${clang.absolutePath}")
    }
    return clang
}
