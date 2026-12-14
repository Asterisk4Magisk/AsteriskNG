// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package utils

internal fun Iterable<String>.toTrimmedNonEmptyList(): List<String> {
    return mapNotNull { value -> value.trim().takeIf(String::isNotEmpty) }
}

internal fun Iterable<String>.toTrimmedNonEmptyDistinctList(): List<String> {
    return toTrimmedNonEmptyList().distinct()
}

internal fun String?.toCsvValues(): List<String> {
    return orEmpty()
        .split(',')
        .toTrimmedNonEmptyList()
}

internal fun String?.toDistinctCsvValues(): List<String> {
    return toCsvValues().distinct()
}

internal fun String.toBooleanFlagOrNull(): Boolean? = when (trim().lowercase()) {
    "1", "true", "yes", "on" -> true
    "0", "false", "no", "off" -> false
    else -> null
}

internal fun String.isEnabledFlag(): Boolean = toBooleanFlagOrNull() == true

internal fun String.toIntInRangeOrNull(range: IntRange): Int? {
    return trim().toIntOrNull()?.takeIf { value -> value in range }
}

internal fun String.toIntInRangeOrDefault(range: IntRange, default: Int): Int {
    return toIntInRangeOrNull(range) ?: default
}

internal fun String.toIntCoercedInOrDefault(range: IntRange, default: Int): Int {
    val value = trim().toIntOrNull() ?: return default
    return value.coerceIn(range.first, range.last)
}

private val HttpHeaderName = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")

internal fun String.isHttpHeaderName(): Boolean = HttpHeaderName.matches(this)

internal fun String.isHttpHeaderValue(): Boolean = none { it == '\r' || it == '\n' || it == '\u0000' }
