// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package engine.root.publication

import android.content.Context
import engine.root.daemon.config.AsteriskdOwner
import features.resources.runtime.xrayRootResourceFilePaths
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import system.AndroidRootShellGateway
import system.ShellExecOptions
import utils.writeAtomically

/** Refresh APK paths after an update without compiling or restarting the running configuration. */
internal suspend fun Context.refreshRootBootPackagePaths() {
    val layout = xrayRootResourceFilePaths().toRootRuntimeLayout()
    val configFile = File(layout.asteriskdConfigPath)
    val startupFile = File(layout.startupScriptPath)
    if (!configFile.isFile || !startupFile.isFile) return

    val original = Json.parseToJsonElement(configFile.readText()) as? JsonObject ?: return
    val paths = listOf(
        layout.xrayCorePath,
        layout.bpfMatcherPath,
        layout.bpf2socksPath,
        layout.hevSocks5TunnelPath,
    ).associateBy { File(it).name }
    val updated = original.withUpdatedRootExecutablePaths(paths)
    val startup = RootBootPublicationCommand.buildStartupScript(layout)
    if (updated == original && startupFile.readText() == startup) return

    require(File(layout.asteriskdPath).canExecute()) { "Installed asteriskd is unavailable" }
    if (updated != original) {
        writeAtomically(configFile) { output -> output.write(updated.toString().toByteArray()) }
    }
    val result = AndroidRootShellGateway().exec(
        RootBootPublicationCommand.buildInstallation(layout),
        ShellExecOptions(logFailure = false),
    )
    check(result.errno == 0) { "Failed to update ROOT boot executable paths" }
}

internal fun JsonObject.withUpdatedRootExecutablePaths(paths: Map<String, String>): JsonObject {
    require((this["owner"] as? JsonPrimitive)?.contentOrNull == AsteriskdOwner.AsteriskNg.wireValue) {
        "Foreign ROOT boot owner"
    }

    fun MutableMap<String, JsonElement>.updateExecutable(key: String) {
        val old = (this[key] as? JsonPrimitive)?.contentOrNull ?: return
        // Custom cores live outside the APK and keep their original paths.
        if (!old.startsWith("/data/app/")) return
        this[key] = JsonPrimitive(paths[File(old).name] ?: error("Unknown ROOT boot executable"))
    }

    val updated = toMutableMap()
    updated.updateExecutable("coreExecutablePath")
    for (key in listOf("matcher", "helper")) {
        val section = this[key] as? JsonObject ?: continue
        val fields = section.toMutableMap()
        fields.updateExecutable("executablePath")
        updated[key] = JsonObject(fields)
    }
    return JsonObject(updated)
}
