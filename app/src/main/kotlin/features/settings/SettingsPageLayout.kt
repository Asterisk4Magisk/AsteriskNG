// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import ui.layout.PageGap

internal enum class SettingsColumn { Start, End }

internal class SettingsPageSections {
    private class Section(
        val key: String,
        val column: SettingsColumn,
        val content: @Composable () -> Unit,
    )

    private val sections = mutableListOf<Section>()

    fun settingsSection(key: String, column: SettingsColumn, content: @Composable () -> Unit) {
        sections.add(Section(key, column, content))
    }

    fun addTo(grid: LazyGridScope, twoColumns: Boolean) {
        if (twoColumns) {
            grid.item(key = "settings_wide_sections") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PageGap)) {
                    SettingsColumn.entries.forEach { column ->
                        Column(Modifier.weight(1f)) {
                            sections.forEach { section ->
                                if (section.column == column) {
                                    key(section.key) { section.content() }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            sections.forEach { section ->
                grid.item(key = section.key) { Column { section.content() } }
            }
        }
    }
}
