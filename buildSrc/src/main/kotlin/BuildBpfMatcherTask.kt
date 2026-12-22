// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import javax.inject.Inject

abstract class BuildBpfMatcherTask : DefaultTask() {
    @get:Inject
    abstract val execOperations: ExecOperations

    @get:InputFile
    abstract val sourceFile: RegularFileProperty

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
        description = "Build the native bpf-matcher helper."
    }

    @TaskAction
    fun build() {
        val source = sourceFile.get().asFile
        val ndkDir = ndkDirectory.get().asFile
        val outputDir = outputDirectory.get().asFile
        outputDir.mkdirs()
        targetAbis.get().map { abi -> abi.toNdkAbiTarget("bpf-matcher") }.forEach { target ->
            val output = outputDir.resolve("${target.androidAbi}/libbpf-matcher.so")
            output.parentFile.mkdirs()
            execOperations.exec {
                commandLine(
                    findNdkClang(ndkDir, target, minSdk.get()).absolutePath,
                    "-O2",
                    "-flto=full",
                    "-Wall",
                    "-Wextra",
                    "-fPIE",
                    "-pie",
                    source.absolutePath,
                    "-o",
                    output.absolutePath,
                )
            }
            if (!output.exists() || output.length() <= 0) {
                throw GradleException("Failed to build bpf-matcher: ${output.absolutePath}")
            }
        }
    }
}
