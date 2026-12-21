// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.R
import features.proxy.server.display.strategyGroupLabels
import features.proxy.server.model.ChainProxy
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.XrayTlsFingerprints
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import ui.layout.LocalPageBackdrop
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import ui.components.AsteriskNoWrapTextField
import ui.text.formatTemplate

internal data class ProxyServerEditorGroupOption(
    val id: Int?,
    val label: String,
)

internal data class ProxyServerEditorMemberOption(
    val id: Int,
    val label: String,
)

internal fun LazyListScope.strategyGroupProxyServer(
    strategyGroupEdit: StrategyGroup,
    groupOptions: List<ProxyServerEditorGroupOption>,
) {
    item(key = "properties") {
        val strategyLabels = strategyGroupLabels()
        val strategyValues = strategyLabels.keys.toList()
        val effectiveGroupOptions = groupOptions.ifEmpty {
            listOf(ProxyServerEditorGroupOption(null, stringResource(R.string.proxy_editor_strategy_group_all_groups)))
        }
        val strategyIndex = remember {
            mutableIntStateOf(strategyValues.indexOf(strategyGroupEdit.strategy).coerceAtLeast(0))
        }
        val groupIndex = remember {
            mutableIntStateOf(
                effectiveGroupOptions
                    .indexOfFirst { option -> option.id == strategyGroupEdit.subscriptionGroupId }
                    .coerceAtLeast(0),
            )
        }

        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), strategyGroupEdit.remarks) { strategyGroupEdit.remarks = it }
        GlassDropdownPreference(
            backdrop = LocalPageBackdrop.current,
            title = stringResource(R.string.proxy_editor_strategy_group_type),
            items = strategyLabels.values.toList(),
            selectedIndex = strategyIndex.intValue,
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
            onSelectedIndexChange = { index ->
                strategyIndex.intValue = index
                strategyGroupEdit.strategy = strategyValues[index]
            },
        )
        GlassDropdownPreference(
            backdrop = LocalPageBackdrop.current,
            title = stringResource(R.string.proxy_editor_strategy_group_source_group),
            items = effectiveGroupOptions.map { option -> option.label },
            selectedIndex = groupIndex.intValue,
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
            onSelectedIndexChange = { index ->
                groupIndex.intValue = index
                strategyGroupEdit.subscriptionGroupId = effectiveGroupOptions[index].id
            },
        )
        ProxyEditorTextField(stringResource(R.string.proxy_editor_strategy_group_filter), strategyGroupEdit.filter) { strategyGroupEdit.filter = it }
    }
}
internal fun LazyListScope.chainProxyServer(
    chainProxyEdit: ChainProxy,
    memberOptions: List<ProxyServerEditorMemberOption>,
) {
    item(key = "properties") {
        var members by remember(chainProxyEdit) {
            mutableStateOf(chainProxyEdit.proxyServerIds.ifEmpty { listOf(0, 0) })
        }
        val unselectedMember = ProxyServerEditorMemberOption(
            id = 0,
            label = stringResource(R.string.proxy_editor_chain_member_unselected),
        )
        val effectiveMemberOptions = listOf(unselectedMember) + memberOptions

        fun updateMembers(nextMembers: List<Int>) {
            members = nextMembers
            chainProxyEdit.proxyServerIds = nextMembers.filter { id -> id != unselectedMember.id }
        }

        SmallTitle(text = stringResource(R.string.proxy_editor_properties))
        ProxyEditorTextField(stringResource(R.string.proxy_editor_remarks), chainProxyEdit.remarks) { chainProxyEdit.remarks = it }
        SmallTitle(text = stringResource(R.string.proxy_editor_chain_members))
        members.forEachIndexed { index, memberId ->
            val selectedIndex = effectiveMemberOptions
                .indexOfFirst { option -> option.id == memberId }
                .coerceAtLeast(0)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                GlassDropdownPreference(
                    backdrop = LocalPageBackdrop.current,
                    title = stringResource(R.string.proxy_editor_chain_member)
                        .formatTemplate("index" to index + 1),
                    items = effectiveMemberOptions.map { option -> option.label },
                    selectedIndex = selectedIndex,
                    modifier = Modifier.weight(1f),
                    onSelectedIndexChange = { optionIndex ->
                        updateMembers(members.toMutableList().also { it[index] = effectiveMemberOptions[optionIndex].id })
                    },
                )
                IconButton(
                    modifier = Modifier.size(48.dp),
                    onClick = {
                        if (members.size > 1) {
                            updateMembers(members.filterIndexed { memberIndex, _ -> memberIndex != index })
                        }
                    },
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                        contentDescription = stringResource(R.string.common_delete),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            TextButton(
                text = stringResource(R.string.proxy_editor_chain_add_member),
                onClick = {
                    updateMembers(members + unselectedMember.id)
                },
            )
        }
    }
}

// Draft values are plain properties. Return the observable selection for dependent fields.
@Composable
internal fun proxyEditorSelectField(
    title: String,
    options: List<String>,
    value: String,
    defaultLabel: String = "",
    onValueChange: (String) -> Unit,
): String {
    var selected by remember(value) { mutableStateOf(value) }
    val values = if (selected in options) options else listOf(selected) + options
    GlassDropdownPreference(
        backdrop = LocalPageBackdrop.current,
        title = title,
        items = if (defaultLabel.isEmpty()) values else values.map { it.ifEmpty { defaultLabel } },
        selectedIndex = values.indexOf(selected),
        modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp),
        onSelectedIndexChange = { index ->
            val next = values[index]
            if (next != selected) {
                selected = next
                onValueChange(next)
            }
        },
    )
    return selected
}

private val FingerprintOptions = listOf("") + XrayTlsFingerprints

@Composable
internal fun ProxyEditorFingerprintField(
    value: String?,
    onValueChange: (String) -> Unit,
) {
    proxyEditorSelectField(
        title = stringResource(R.string.proxy_editor_tls_fingerprint),
        options = FingerprintOptions,
        value = value.orEmpty().lowercase(),
        onValueChange = onValueChange,
    )
}

@Composable
internal fun ProxyEditorHeadersField(headers: String?, onValueChange: (String) -> Unit) {
    ProxyEditorTextField(
        label = stringResource(R.string.proxy_editor_http_headers),
        initialText = headers.orEmpty(),
        multiLine = true,
        onValueChange = onValueChange,
    )
}

/** A single editor field: reports each edit, optionally digits-only or multi-line, and closes the keyboard on Done. */
@Composable
internal fun ProxyEditorTextField(
    label: String,
    initialText: String,
    digitsOnly: Boolean = false,
    multiLine: Boolean = false,
    onValueChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val state = rememberTextFieldState(initialText = initialText)
    val modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)
    val keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
    val onKeyboardAction = KeyboardActionHandler { focusManager.clearFocus() }
    val inputTransformation = InputTransformation {
        if (digitsOnly && asCharSequence().any { !it.isDigit() }) {
            revertAllChanges()
            return@InputTransformation
        }
        onValueChange(asCharSequence().toString())
    }
    if (multiLine) {
        AsteriskNoWrapTextField(
            state = state,
            label = label,
            minLines = 5,
            maxLines = 20,
            modifier = modifier,
            inputTransformation = inputTransformation,
            onKeyboardAction = onKeyboardAction,
            keyboardOptions = keyboardOptions,
        )
    } else {
        TextField(
            state = state,
            label = label,
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = modifier,
            inputTransformation = inputTransformation,
            onKeyboardAction = onKeyboardAction,
            keyboardOptions = keyboardOptions,
        )
    }
}
