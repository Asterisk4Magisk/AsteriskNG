// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@Composable
internal fun AnimatedFieldMessage(
    message: String?,
    label: String = "field-message",
    content: @Composable (String) -> Unit,
) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn() + expandVertically(),
        exit = shrinkVertically() + fadeOut(),
        label = label,
    ) {
        // Keep the last message visible while its space collapses.
        var lastMessage by remember { mutableStateOf(message) }
        if (message != null) SideEffect { lastMessage = message }
        (message ?: lastMessage)?.let { content(it) }
    }
}
