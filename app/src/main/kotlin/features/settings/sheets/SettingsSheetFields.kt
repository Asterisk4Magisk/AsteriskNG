// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.settings.sheets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import engine.network.toPortOrNull
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import ui.components.AnimatedFieldMessage
import ui.components.StringListStatusText
import ui.components.sheetBottomInsetPadding

internal val SettingsSheetFieldSpacing = 12.dp

@Composable
internal fun SettingsSheetContent(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .sheetBottomInsetPadding()
            .padding(bottom = 24.dp),
        content = content,
    )
}

@Composable
internal fun SettingsSheetSectionTitle(text: String) {
    SmallTitle(
        text = text,
        insideMargin = PaddingValues(horizontal = TextFieldDefaults.InsideMargin.width, vertical = 8.dp),
    )
}

@Composable
internal fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    errorText: String?,
    modifier: Modifier = Modifier,
    summary: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    sanitizeInput: (String) -> String = { it },
) {
    val statusText = errorText ?: summary
    SheetTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        keyboardOptions = keyboardOptions,
        sanitizeInput = sanitizeInput,
    )
    AnimatedFieldMessage(statusText) {
        StringListStatusText(text = it, error = summary == null || errorText != null)
    }
    Spacer(Modifier.height(SettingsSheetFieldSpacing - 4.dp))
}

@Composable
internal fun SheetTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    sanitizeInput: (String) -> String = { it },
) {
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestSanitizeInput by rememberUpdatedState(sanitizeInput)
    val inputTransformation = remember {
        InputTransformation
            .byValue { _, proposed -> latestSanitizeInput(proposed.toString()) }
            .then {
                latestOnValueChange(asCharSequence().toString())
            }
    }

    TextField(
        label = label,
        state = rememberTextFieldState(initialText = value),
        lineLimits = TextFieldLineLimits.SingleLine,
        inputTransformation = inputTransformation,
        keyboardOptions = keyboardOptions,
        enabled = enabled,
        modifier = modifier,
    )
}

internal fun sanitizeFiveDigitInput(value: String): String {
    return value.filter(Char::isDigit).take(5)
}

internal fun fiveDigitKeyboardOptions(): KeyboardOptions {
    return KeyboardOptions(
        keyboardType = KeyboardType.Number,
        imeAction = ImeAction.Done,
    )
}

internal fun isPort(value: String): Boolean {
    return value.toPortOrNull() != null
}
