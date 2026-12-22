// Copyright 2026, AsteriskMETA contributors
// SPDX-License-Identifier: GPL-3.0

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import javax.inject.Inject

abstract class BuildAsteriskdTask : DefaultTask() {
    @get:Inject
    abstract val execOperations: ExecOperations

    @get:InputDirectory
    abstract val sourceDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Input
    abstract val minSdk: Property<Int>

    @get:Input
    abstract val ndkVersion: Property<String>

    @get:Internal
    abstract val ndkDirectory: DirectoryProperty

    @get:Input
    abstract val targetAbis: ListProperty<String>

    init {
        group = "resources"
        description = "Build the native asteriskd helper."
    }

    @TaskAction
    fun build() {
        val sourceDir = sourceDirectory.get().asFile
        // The root and its module directories.
        val sources = sourceDir.walkTopDown()
            .onEnter { directory -> directory == sourceDir || (!directory.name.startsWith(".") && directory.name != "build") }
            .filter { file -> file.isFile && file.extension == "c" }
            .sortedBy { file -> file.relativeTo(sourceDir).invariantSeparatorsPath }
            .toList()
        if (sources.isEmpty()) {
            throw GradleException("No asteriskd C sources found in ${sourceDir.absolutePath}")
        }
        val ndkDir = ndkDirectory.get().asFile
        val outputDir = outputDirectory.get().asFile
        outputDir.mkdirs()
        targetAbis.get().map { abi -> abi.toNdkAbiTarget("asteriskd") }.forEach { target ->
            val output = outputDir.resolve("${target.androidAbi}/libasteriskd.so")
            output.parentFile.mkdirs()
            execOperations.exec {
                commandLine(
                    findNdkClang(ndkDir, target, minSdk.get()).absolutePath,
                    "-O2",
                    "-flto=full",
                    "-Wall",
                    "-Wextra",
                    "-std=c17",
                    "-fPIE",
                    "-pie",
                    "-I${sourceDir.absolutePath}",
                    "-ldl",
                    "-lz",
                    *sources.map(File::getAbsolutePath).toTypedArray(),
                    "-o",
                    output.absolutePath,
                )
            }
            if (!output.exists() || output.length() <= 0) {
                throw GradleException("Failed to build asteriskd: ${output.absolutePath}")
            }
        }
    }
}
