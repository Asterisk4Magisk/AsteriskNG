// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

import groovy.json.JsonOutput
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.ExternalModuleDependency
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.maven.MavenModule
import org.gradle.maven.MavenPomArtifact
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

abstract class GenerateAboutLibrariesJsonTask : DefaultTask() {
    @get:Input
    abstract val jsonContents: Property<String>

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        outputFile.get().asFile.apply {
            parentFile.mkdirs()
            writeText(jsonContents.get())
        }
    }
}

fun aboutLibrariesJson(project: Project): Provider<String> =
    project.providers.provider {
        val library =
            { id: String, version: String?, name: String, description: String, website: String, scmUrl: String, licenses: List<String> ->
                mapOf(
                    "uniqueId" to id,
                    "artifactVersion" to version,
                    "name" to name,
                    "description" to description,
                    "website" to website,
                    "scm" to mapOf("url" to scmUrl),
                    "licenses" to licenses,
                ).filterValues { it != null }
            }
        val text = { element: Element, tag: String ->
            element.getElementsByTagName(tag).item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
        }
        val licenseName = { value: String ->
            when {
                value.equals("MIT License", ignoreCase = true) -> "MIT"
                value.equals("The MIT License", ignoreCase = true) -> "MIT"
                value.contains("Apache", ignoreCase = true) && value.contains("2.0") -> "Apache-2.0"
                value.contains("BSD", ignoreCase = true) && value.contains("3") -> "BSD-3-Clause"
                else -> value
            }
        }
        val dependencyBucketSuffixes = listOf("api", "implementation", "compileonly", "runtimeonly")
        val libraryOverrides = mapOf(
            "com.github.Asterisk4Magisk:libv2ray" to
                { version: String ->
                    library(
                        "github:Asterisk4Magisk/AndroidLibXrayLite",
                        version,
                        "AndroidLibXrayLite",
                        "Android AAR wrapper for Xray-core, built with gomobile.",
                        "https://github.com/Asterisk4Magisk/AndroidLibXrayLite",
                        "https://github.com/Asterisk4Magisk/AndroidLibXrayLite",
                        listOf("LGPL-3.0"),
                    )
                },
            "com.github.topjohnwu.libsu:core" to
                { version: String ->
                    library(
                        "com.github.topjohnwu.libsu:core",
                        version,
                        "libsu",
                        "A complete solution for apps using root permissions.",
                        "https://github.com/topjohnwu/libsu",
                        "https://github.com/topjohnwu/libsu",
                        listOf("Apache-2.0"),
                    )
                },
            "javax.annotation:javax.annotation-api" to
                { version: String ->
                    library(
                        "javax.annotation:javax.annotation-api",
                        version,
                        "javax.annotation API",
                        "Common Annotations for the JavaTM Platform API",
                        "http://jcp.org/en/jsr/detail?id=250",
                        "https://github.com/javaee/javax.annotation",
                        listOf("CDDL + GPLv2 with classpath exception"),
                    )
                },
            "com.google.protobuf:protobuf-javalite" to
                { version: String ->
                    library(
                        "com.google.protobuf:protobuf-javalite",
                        version,
                        "Protocol Buffers [Lite]",
                        "Lite version of Protocol Buffers library.",
                        "https://developers.google.com/protocol-buffers/",
                        "https://github.com/protocolbuffers/protobuf",
                        listOf("BSD-3-Clause"),
                    )
                },
        )
        val bundledRuntimeLibraries = listOf(
            library(
                "github:Asterisk4Magisk/AsteriskEnhance",
                ProjectConfig.ENHANCE_VERSION,
                "Asterisk Enhance",
                "System DNS enhancement for Asterisk apps, powered by Zygisk Next.",
                "https://github.com/Asterisk4Magisk/AsteriskEnhance",
                "https://github.com/Asterisk4Magisk/AsteriskEnhance",
                listOf("GPL-3.0"),
            ),
            library(
                "github:Asterisk4Magisk/asteriskd",
                ProjectConfig.ASTERISKD_VERSION,
                "asteriskd",
                "A root Android daemon that synchronizes local-address bypass rules and pinned eBPF maps.",
                "https://github.com/Asterisk4Magisk/asteriskd",
                "https://github.com/Asterisk4Magisk/asteriskd",
                listOf("GPL-3.0"),
            ),
            library(
                "github:Asterisk4Magisk/bpf2socks",
                ProjectConfig.BPF2SOCKS_VERSION,
                "bpf2socks",
                "A root Android/Linux traffic bridge that forwards TCP and UDP through a SOCKS5 upstream using eBPF.",
                "https://github.com/Asterisk4Magisk/bpf2socks",
                "https://github.com/Asterisk4Magisk/bpf2socks",
                listOf("GPL-3.0"),
            ),
            library(
                "github:Asterisk4Magisk/bpfmatcher",
                ProjectConfig.BPF_MATCHER_VERSION,
                "bpfmatcher",
                "An eBPF socket-filter loader for iptables xt_bpf matching.",
                "https://github.com/Asterisk4Magisk/bpfmatcher",
                "https://github.com/Asterisk4Magisk/bpfmatcher",
                listOf("GPL-3.0"),
            ),
            library(
                "github:XTLS/Xray-core",
                null,
                "Xray-core",
                "An open platform for proxy and anti-censorship networking.",
                "https://github.com/XTLS/Xray-core",
                "https://github.com/XTLS/Xray-core",
                listOf("MPL-2.0"),
            ),
            library(
                "github:heiher/hev-socks5-tunnel",
                ProjectConfig.HEV_SOCKS5_TUNNEL_VERSION,
                "hev-socks5-tunnel",
                "A tun2socks tunnel that forwards TUN traffic to a SOCKS5 server.",
                "https://github.com/heiher/hev-socks5-tunnel",
                "https://github.com/heiher/hev-socks5-tunnel",
                listOf("MIT"),
            ),
        )

        val gradleLibraries = project.rootProject.allprojects
            .flatMap { it.configurations }
            .filter { configuration ->
                val name = configuration.name.lowercase()
                "test" !in name && dependencyBucketSuffixes.any { suffix ->
                    name.endsWith(suffix) || name.endsWith("${suffix}dependenciesmetadata")
                }
            }
            .flatMap { it.dependencies.withType(ExternalModuleDependency::class.java) }
            .mapNotNull { dependency ->
                val group = dependency.group.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = dependency.name
                val version = dependency.version?.takeIf { it.isNotBlank() }
                    ?: dependency.versionConstraint.requiredVersion.takeIf { it.isNotBlank() }
                    ?: dependency.versionConstraint.preferredVersion.takeIf { it.isNotBlank() }
                    ?: dependency.versionConstraint.strictVersion.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null

                if (group == "org.jetbrains.compose.hot-reload") return@mapNotNull null
                val id = "$group:$name"
                libraryOverrides[id]?.let { override -> return@mapNotNull override(version) }
                val fallbackUrl = "https://mvnrepository.com/artifact/$group/$name"
                runCatching {
                    val artifact = project.dependencies.createArtifactResolutionQuery()
                        .forModule(group, name, version)
                        .withArtifacts(MavenModule::class.java, MavenPomArtifact::class.java)
                        .execute()
                        .resolvedComponents
                        .flatMap { it.getArtifacts(MavenPomArtifact::class.java) }
                        .filterIsInstance<ResolvedArtifactResult>()
                        .firstOrNull()
                        ?: return@runCatching null

                    val pomFile = project.layout.file(project.providers.provider { artifact.file })
                    val pomContents = project.providers.fileContents(pomFile).asBytes.get()
                    val pom = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                        .parse(pomContents.inputStream()).documentElement
                    val website = text(pom, "url") ?: fallbackUrl
                    val scmUrl =
                        (pom.getElementsByTagName("scm").item(0) as? Element)?.let { text(it, "url") } ?: website
                    val licenses = pom.getElementsByTagName("license")
                        .let { elements -> (0 until elements.length).mapNotNull { elements.item(it) as? Element } }
                        .mapNotNull { text(it, "name")?.let(licenseName) }
                        .takeIf { it.isNotEmpty() }
                        ?: listOf("Unknown")

                    library(
                        id,
                        version,
                        text(pom, "name") ?: name,
                        text(pom, "description") ?: id,
                        website,
                        scmUrl,
                        licenses,
                    )
                }.getOrNull() ?: library(id, version, name, id, fallbackUrl, fallbackUrl, listOf("Unknown"))
            }

        val libraries = (gradleLibraries + bundledRuntimeLibraries)
            .distinctBy { it["uniqueId"] }
            .sortedWith(
                compareBy<Map<String, Any?>> { (it["name"] as String).lowercase() }
                    .thenBy { it["uniqueId"] as String },
            )

        JsonOutput.prettyPrint(JsonOutput.toJson(mapOf("libraries" to libraries))) + "\n"
    }
