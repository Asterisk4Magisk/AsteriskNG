// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.about.license

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class Libs(
    val libraries: List<Library>,
)

@Serializable
internal data class Library(
    val uniqueId: String,
    val artifactVersion: String? = null,
    val name: String,
    val website: String? = null,
    val licenses: List<String> = emptyList(),
)

internal fun decodeAboutLibraries(json: String): List<Library> =
    aboutLibrariesJson.decodeFromString<Libs>(json).libraries

private val aboutLibrariesJson = Json {
    ignoreUnknownKeys = true
}
