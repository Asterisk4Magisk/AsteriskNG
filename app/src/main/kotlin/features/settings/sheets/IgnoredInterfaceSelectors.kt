// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.sheets

import utils.toTrimmedNonEmptyDistinctList

// The xtables limit includes the optional prefix marker. Count UTF-8 bytes, not UTF-16 units.
private const val MaxIgnoredInterfaceSelectorBytes = 15
private const val MaxIgnoredInterfaceSelectors = 64

internal fun isIgnoredInterfaceSelector(value: String): Boolean =
    value.isNotEmpty() && value != "." && value != ".." && value != "+" &&
        value.encodeToByteArray().size <= MaxIgnoredInterfaceSelectorBytes &&
        value.none { it <= ' ' || it == '\u007f' || it in "/\"'\\" }

internal fun List<String>.sanitizeIgnoredInterfaceSelectors(): List<String> =
    toTrimmedNonEmptyDistinctList().take(MaxIgnoredInterfaceSelectors)
