// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.LocalAppServices
import app.R
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.layout.LocalAdaptiveWindow

private typealias StringListItemValidator = (String) -> String?

@Composable
internal fun StringListEditor(
    editorKey: Any?,
    title: String,
    values: List<String>,
    onValuesChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    emptyText: String = stringResource(R.string.string_list_empty),
    description: String? = null,
    validateInput: (String) -> String? = { null },
    normalizeInput: (String) -> String = String::trim,
    onPendingChange: ((Boolean) -> Unit)? = null,
    headerActions: @Composable RowScope.() -> Unit = {},
) {
    val inputState = remember(editorKey, title) { TextFieldState() }
    val editInputState = remember(editorKey, title) { TextFieldState() }
    val bulkInput = remember(editorKey, title) { TextFieldState() }
    var editingIndex by remember(editorKey, title) { mutableIntStateOf(NoEditingIndex) }
    var showBulkEditor by remember(editorKey, title) { mutableStateOf(false) }
    val tipNotifier = LocalAppServices.current.tipNotifier
    val scope = rememberCoroutineScope()
    val sanitizedValues = values.normalizedStringList(normalizeInput)
    val cancelEdit = {
        editingIndex = NoEditingIndex
        editInputState.clearText()
    }
    LaunchedEffect(sanitizedValues.size, editingIndex) {
        if (editingIndex != NoEditingIndex && editingIndex !in sanitizedValues.indices) cancelEdit()
    }
    val trimmedInput = normalizeInput(inputState.text.toString())
    val inputError = if (trimmedInput.isEmpty()) null else validateInput(trimmedInput)
    val canAddInput = trimmedInput.isNotEmpty() && inputError == null
    val hasPendingInput = trimmedInput.isNotEmpty() || editingIndex != NoEditingIndex
    val currentOnPendingChange by rememberUpdatedState(onPendingChange)

    LaunchedEffect(hasPendingInput) {
        currentOnPendingChange?.invoke(hasPendingInput)
    }
    val addInput = {
        if (canAddInput) {
            onValuesChange((sanitizedValues + trimmedInput).normalizedStringList(normalizeInput))
            inputState.clearText()
        }
    }
    val editInput = editInputState.text.toString()
    val emptyItemText = stringResource(R.string.string_list_item_empty)
    val editError = if (editingIndex in sanitizedValues.indices) {
        validateStringListItem(
            input = editInput,
            emptyText = emptyItemText,
            validateInput = validateInput,
            normalizeInput = normalizeInput,
        )
    } else {
        null
    }
    val canSaveEdit = editingIndex in sanitizedValues.indices && editError == null
    val saveEdit = {
        if (canSaveEdit) {
            val nextValues = sanitizedValues.toMutableList()
            nextValues[editingIndex] = normalizeInput(editInput)
            onValuesChange(nextValues.normalizedStringList(normalizeInput))
            cancelEdit()
        }
    }
    val showBulkEdit = {
        val draft = sanitizedValues.joinToString(separator = "\n")
        bulkInput.setTextAndPlaceCursorAtEnd(draft)
        showBulkEditor = true
    }
    val bulkParseResult = parseStringListDraft(
        text = bulkInput.text.toString(),
        validateInput = validateInput,
        normalizeInput = normalizeInput,
    )
    val bulkErrorText = bulkParseResult.error?.let { error ->
        stringResource(R.string.string_list_line_error, error.lineNumber, error.message)
    }
    val saveBulkEdit: () -> Unit = {
        if (bulkErrorText != null) {
            scope.launch {
                tipNotifier.show(bulkErrorText)
            }
        } else {
            cancelEdit()
            onValuesChange(bulkParseResult.values)
            showBulkEditor = false
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        // Monet already separates the standard card from both the sheet and the input field.
        colors = if (MiuixTheme.isDynamicColor) {
            CardDefaults.defaultColors()
        } else {
            CardDefaults.defaultColors(
                color = MiuixTheme.colorScheme.surfaceContainerHighest,
                contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest,
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 0.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    fontSize = StringListTitleFontSize,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StringListCountChip(count = sanitizedValues.size)
                // Icon buttons carry 9dp of inner padding; this keeps every header gap at 18dp.
                Spacer(Modifier.width(9.dp))
                headerActions()
                IconButton(
                    modifier = Modifier.size(StringListBulkEditButtonSize),
                    onClick = showBulkEdit,
                ) {
                    Icon(
                        modifier = Modifier.size(StringListBulkEditIconSize),
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                        contentDescription = stringResource(R.string.common_edit_all),
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
            description?.let {
                StringListStatusText(
                    text = it,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    state = inputState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    insideMargin = DpSize(width = 10.dp, height = 8.dp),
                    cornerRadius = 12.dp,
                    textStyle = MiuixTheme.textStyles.main.copy(fontSize = 14.sp),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(2.dp))
                IconButton(
                    modifier = Modifier.size(36.dp),
                    onClick = addInput,
                    enabled = canAddInput,
                ) {
                    Icon(
                        modifier = Modifier.size(20.dp),
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                        contentDescription = stringResource(R.string.common_add),
                        tint = if (canAddInput) {
                            MiuixTheme.colorScheme.onSurface
                        } else {
                            MiuixTheme.colorScheme.disabledOnSecondaryVariant
                        },
                    )
                }
            }
            AnimatedFieldMessage(inputError) {
                StringListStatusText(text = it, error = true)
            }
            AnimatedVisibility(
                visible = hasPendingInput && onPendingChange != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                StringListStatusText(text = stringResource(R.string.string_list_pending_value))
            }
            if (sanitizedValues.isEmpty()) {
                StringListStatusText(text = emptyText)
            } else {
                Spacer(Modifier.height(4.dp))
            }
            ReorderableEditorColumn(
                items = sanitizedValues,
                onReorder = onValuesChange,
                enabled = editingIndex == NoEditingIndex && !showBulkEditor,
            ) { index, value, dragModifier ->
                StringListItem(
                    value = value,
                    modifier = Modifier.padding(bottom = 2.dp).then(dragModifier),
                    editing = index == editingIndex,
                    editState = editInputState,
                    editError = editError,
                    canSaveEdit = canSaveEdit,
                    onStartEdit = {
                        editingIndex = index
                        editInputState.setTextAndPlaceCursorAtEnd(value)
                    },
                    onSaveEdit = saveEdit,
                    onCancelEdit = cancelEdit,
                    onDelete = {
                        if (editingIndex != NoEditingIndex) {
                            cancelEdit()
                        }
                        onValuesChange(sanitizedValues.filterIndexed { valueIndex, _ -> valueIndex != index })
                    },
                )
            }
        }
    }

    StringListBulkEditorDialog(
        show = showBulkEditor,
        title = title,
        state = bulkInput,
        onDismissRequest = {
            showBulkEditor = false
        },
        onSave = saveBulkEdit,
    )
}

@Composable
private fun StringListCountChip(count: Int) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = count.toString(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.primary,
        )
    }
}

@Composable
internal fun StringListStatusText(
    text: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = modifier.padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun StringListItem(
    value: String,
    modifier: Modifier,
    editing: Boolean,
    editState: TextFieldState,
    editError: String?,
    canSaveEdit: Boolean,
    onStartEdit: () -> Unit,
    onSaveEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.08f))
            .padding(start = 8.dp, end = 4.dp, top = 1.dp, bottom = 1.dp),
    ) {
        AnimatedContent(
            targetState = editing,
            transitionSpec = {
                (fadeIn() + expandVertically()) togetherWith (fadeOut() + shrinkVertically())
            },
            label = "stringListItemEditState",
        ) { isEditing ->
            if (isEditing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(StringListItemRowHeight)
                        .padding(vertical = StringListItemEditingRowVerticalPadding),
                    horizontalArrangement = Arrangement.spacedBy(StringListItemActionSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextField(
                        state = editState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        insideMargin = StringListItemEditFieldInsideMargin,
                        cornerRadius = StringListItemEditFieldCornerRadius,
                        textStyle = MiuixTheme.textStyles.main.copy(fontSize = 14.sp),
                        modifier = Modifier.weight(1f),
                    )
                    StringListItemActionButton(
                        symbol = MiuixIcons.Symbol.Ok,
                        contentDescription = stringResource(R.string.common_save),
                        enabled = canSaveEdit,
                        onClick = onSaveEdit,
                    )
                    StringListItemActionButton(
                        symbol = MiuixIcons.Symbol.Close,
                        contentDescription = stringResource(R.string.common_cancel),
                        onClick = onCancelEdit,
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(StringListItemRowHeight)
                        .padding(vertical = StringListItemEditingRowVerticalPadding),
                    horizontalArrangement = Arrangement.spacedBy(StringListItemActionSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = value,
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    StringListItemActionButton(
                        symbol = MiuixIcons.Symbol.Edit,
                        contentDescription = stringResource(R.string.common_edit),
                        onClick = onStartEdit,
                    )
                    StringListItemActionButton(
                        symbol = MiuixIcons.Symbol.Delete,
                        contentDescription = stringResource(R.string.common_delete),
                        onClick = onDelete,
                    )
                }
            }
        }
        AnimatedFieldMessage(editError.takeIf { editing }) {
            StringListStatusText(text = it, error = true)
        }
    }
}

@Composable
private fun StringListItemActionButton(
    symbol: VariableSymbol,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(
        modifier = Modifier.size(StringListItemActionButtonSize),
        onClick = onClick,
        enabled = enabled,
    ) {
        Icon(
            modifier = Modifier.size(StringListItemActionIconSize),
            painter = rememberSymbolPainter(symbol),
            contentDescription = contentDescription,
            tint = if (enabled) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.disabledOnSecondaryVariant
            },
        )
    }
}

@Composable
private fun StringListBulkEditorDialog(
    show: Boolean,
    title: String,
    state: TextFieldState,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
) {
    if (LocalAdaptiveWindow.current.hasSeparatingFold) {
        AdaptiveBottomSheet(
            show = show,
            title = title,
            onDismissRequest = onDismissRequest,
            onSave = onSave,
        ) {
            StringListBulkTextField(
                state = state,
                modifier = Modifier.fillMaxWidth().sheetBottomInsetPadding().heightIn(min = 180.dp),
            )
        }
        return
    }
    OverlayDialog(
        show = show,
        title = title,
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            StringListBulkTextField(
                state = state,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp)
                    .padding(bottom = 16.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = stringResource(R.string.common_save),
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StringListBulkTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
) {
    AsteriskNoWrapTextField(
        state = state,
        modifier = modifier,
        minLines = 8,
        maxLines = 20,
        textStyle = MiuixTheme.textStyles.main.copy(color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp),
    )
}

private fun validateStringListItem(
    input: String,
    emptyText: String,
    validateInput: StringListItemValidator,
    normalizeInput: (String) -> String,
): String? {
    val trimmed = normalizeInput(input)
    if (trimmed.isEmpty()) return emptyText

    return validateInput(trimmed)
}

private fun parseStringListDraft(
    text: String,
    validateInput: StringListItemValidator,
    normalizeInput: (String) -> String,
): StringListParseResult {
    val values = mutableListOf<String>()

    text.lineSequence().forEachIndexed { index, line ->
        val trimmed = normalizeInput(line)
        if (trimmed.isEmpty()) return@forEachIndexed
        validateInput(trimmed)?.let { error ->
            return StringListParseResult(error = StringListLineError(index + 1, error))
        }
        values += trimmed
    }

    return StringListParseResult(values = values)
}

private fun List<String>.normalizedStringList(
    normalizeInput: (String) -> String,
): List<String> = map(normalizeInput).filter(String::isNotEmpty).distinct()

private data class StringListParseResult(
    val values: List<String> = emptyList(),
    val error: StringListLineError? = null,
)

private data class StringListLineError(
    val lineNumber: Int,
    val message: String,
)

private val StringListItemActionSpacing = 2.dp
private val StringListItemRowHeight = 34.dp
private val StringListItemActionButtonSize = 30.dp
private val StringListItemActionIconSize = 17.dp
private val StringListItemEditingRowVerticalPadding = 1.dp
private val StringListItemEditFieldInsideMargin = DpSize(width = 8.dp, height = 6.dp)
private val StringListItemEditFieldCornerRadius = 6.dp
private val StringListTitleFontSize = 17.sp
private val StringListBulkEditButtonSize = 38.dp
private val StringListBulkEditIconSize = 20.dp
private const val NoEditingIndex = -1
