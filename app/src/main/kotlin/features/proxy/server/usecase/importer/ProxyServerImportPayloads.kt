// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.usecase.ProxyServerImportSource
import utils.decodeFlexibleBase64StringOrNull

internal fun String.importPayloads(source: ProxyServerImportSource): List<String> {
    return if (source.decodeBase64) {
        listOfNotNull(trimStart(ImportByteOrderMark).decodeFlexibleBase64StringOrNull(), this).distinct()
    } else {
        listOf(this)
    }
}

internal const val ImportByteOrderMark = '\uFEFF'
