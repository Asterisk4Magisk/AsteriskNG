// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.resources

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.CustomResourceFileState
import app.CustomResourceFileStatus
import app.R
import app.ResourceFileStatus
import app.ResourceFileUpdateSource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Replace
import top.yukonga.miuix.kmp.icon.symbol.Reset
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import ui.layout.LocalPageBackdrop
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassDialog
import ui.text.formatTemplate
import utils.ReadableByteUnit
import utils.toReadableBytes
import utils.toReadableDateTimeOrDash

@Composable
internal fun settingsResourceFileSourceOptions() = listOf(
    stringResource(R.string.settings_resource_files_source_loyalsoldier_github),
    stringResource(R.string.settings_resource_files_source_v2fly_github),
    stringResource(R.string.settings_resource_files_source_chocolate4u_github),
    stringResource(R.string.settings_resource_files_source_runetfreedom_github),
    stringResource(R.string.settings_resource_files_source_custom),
)

internal val ResourceFileCardContentPadding = 16.dp

@Composable
internal fun ResourceFileSourceCard(
    sourceOptions: List<String>,
    selectedSource: Int,
    enableResourceAutoUpdate: Boolean,
    autoUpdateInterval: String,
    onEnableResourceAutoUpdateChange: (Boolean) -> Unit,
    onAutoUpdateIntervalChange: (String) -> Unit,
    selectedUpdateSource: ResourceFileUpdateSource,
    customGeoIpUrl: String,
    customGeoSiteUrl: String,
    customGeoIpOnlyCnPrivateUrl: String,
    customDirectCidrIpv4Url: String,
    customDirectCidrIpv6Url: String,
    updating: Boolean,
    onSourceChange: (Int) -> Unit,
    onCustomSourceChange: (
        geoIpUrl: String,
        geoSiteUrl: String,
        geoIpOnlyCnPrivateUrl: String,
        directCidrIpv4Url: String,
        directCidrIpv6Url: String,
    ) -> Unit,
    onUpdate: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    actionsEnabled: Boolean = true,
) {
    var showCustomSourceDialog by remember { mutableStateOf(false) }
    val geoIpUrlDraftState = rememberTextFieldState(initialText = customGeoIpUrl)
    val geoSiteUrlDraftState = rememberTextFieldState(initialText = customGeoSiteUrl)
    val geoIpOnlyCnPrivateUrlDraftState = rememberTextFieldState(initialText = customGeoIpOnlyCnPrivateUrl)
    val directCidrIpv4UrlDraftState = rememberTextFieldState(initialText = customDirectCidrIpv4Url)
    val directCidrIpv6UrlDraftState = rememberTextFieldState(initialText = customDirectCidrIpv6Url)
    val selectedIndex = selectedSource.takeIf { it in sourceOptions.indices } ?: 0
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    ) {
        CustomResourceFileSourceDialog(
            show = showCustomSourceDialog,
            geoIpUrlState = geoIpUrlDraftState,
            geoSiteUrlState = geoSiteUrlDraftState,
            geoIpOnlyCnPrivateUrlState = geoIpOnlyCnPrivateUrlDraftState,
            directCidrIpv4UrlState = directCidrIpv4UrlDraftState,
            directCidrIpv6UrlState = directCidrIpv6UrlDraftState,
            onDismissRequest = { showCustomSourceDialog = false },
            onSave = {
                onCustomSourceChange(
                    geoIpUrlDraftState.text.toString().trim().ifBlank { selectedUpdateSource.geoIpUrl },
                    geoSiteUrlDraftState.text.toString().trim().ifBlank { selectedUpdateSource.geoSiteUrl },
                    geoIpOnlyCnPrivateUrlDraftState.text.toString().trim()
                        .ifBlank { selectedUpdateSource.geoIpOnlyCnPrivateUrl },
                    directCidrIpv4UrlDraftState.text.toString().trim()
                        .ifBlank { selectedUpdateSource.directCidrIpv4Url },
                    directCidrIpv6UrlDraftState.text.toString().trim()
                        .ifBlank { selectedUpdateSource.directCidrIpv6Url },
                )
                onSourceChange(ResourceFileSourceCustom)
                showCustomSourceDialog = false
            },
        )
        val updateAction: @Composable () -> Unit = {
            ArrowPreference(
                title = stringResource(
                    if (updating) R.string.common_cancel else R.string.settings_resource_files_update,
                ),
                onClick = { if (updating) onCancel() else onUpdate() },
                enabled = updating || actionsEnabled,
            )
        }
        val sourcePreference: @Composable () -> Unit = {
            GlassDropdownPreference(
                backdrop = LocalPageBackdrop.current,
                title = stringResource(R.string.settings_resource_files_source),
                items = sourceOptions,
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { index ->
                    if (index == ResourceFileSourceCustom) {
                        geoIpUrlDraftState.setTextAndPlaceCursorAtEnd(
                            customGeoIpUrl.ifBlank { selectedUpdateSource.geoIpUrl },
                        )
                        geoSiteUrlDraftState.setTextAndPlaceCursorAtEnd(
                            customGeoSiteUrl.ifBlank { selectedUpdateSource.geoSiteUrl },
                        )
                        geoIpOnlyCnPrivateUrlDraftState.setTextAndPlaceCursorAtEnd(
                            customGeoIpOnlyCnPrivateUrl.ifBlank { selectedUpdateSource.geoIpOnlyCnPrivateUrl },
                        )
                        directCidrIpv4UrlDraftState.setTextAndPlaceCursorAtEnd(
                            customDirectCidrIpv4Url.ifBlank { selectedUpdateSource.directCidrIpv4Url },
                        )
                        directCidrIpv6UrlDraftState.setTextAndPlaceCursorAtEnd(
                            customDirectCidrIpv6Url.ifBlank { selectedUpdateSource.directCidrIpv6Url },
                        )
                        showCustomSourceDialog = true
                    } else {
                        onSourceChange(index)
                    }
                },
            )
        }
        val wideLayout = useWideResourceLayout()
        ResourceAutoUpdatePreferences(
            enabled = enableResourceAutoUpdate,
            interval = autoUpdateInterval,
            reserveIntervalSpace = wideLayout,
            onEnabledChange = onEnableResourceAutoUpdateChange,
            onIntervalChange = onAutoUpdateIntervalChange,
        ) { autoUpdateToggle, updateInterval ->
            if (wideLayout) {
                ResourceFilePreferenceRow(start = sourcePreference, end = autoUpdateToggle)
                ResourceFilePreferenceRow(start = updateAction, end = updateInterval)
            } else {
                sourcePreference()
                autoUpdateToggle()
                updateInterval()
                updateAction()
            }
        }
    }
}

@Composable
private fun ResourceFilePreferenceRow(
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { start() }
        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { end() }
    }
}

@Composable
private fun CustomResourceFileSourceDialog(
    show: Boolean,
    geoIpUrlState: TextFieldState,
    geoSiteUrlState: TextFieldState,
    geoIpOnlyCnPrivateUrlState: TextFieldState,
    directCidrIpv4UrlState: TextFieldState,
    directCidrIpv6UrlState: TextFieldState,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
) {
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = stringResource(R.string.settings_resource_files_source_custom_title),
        onDismissRequest = onDismissRequest,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                TextField(
                    state = geoIpUrlState,
                    label = ResourceFileGeoIpName,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                TextField(
                    state = geoSiteUrlState,
                    label = ResourceFileGeoSiteName,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                TextField(
                    state = geoIpOnlyCnPrivateUrlState,
                    label = ResourceFileGeoIpOnlyCnPrivateName,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                TextField(
                    state = directCidrIpv4UrlState,
                    label = ResourceFileDirectCidrIpv4Name,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                TextField(
                    state = directCidrIpv6UrlState,
                    label = ResourceFileDirectCidrIpv6Name,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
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
        },
    )
}

@Composable
internal fun ResourceFileCard(
    fileName: String,
    status: ResourceFileStatus,
    onReplace: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
    updateState: ResourceFileUpdateDisplayState = ResourceFileUpdateDisplayState.Idle,
    onUpdate: (() -> Unit)? = null,
    description: String? = null,
    actionsEnabled: Boolean = true,
    inGrid: Boolean = false,
) {
    val cardActionsEnabled = actionsEnabled && updateState == ResourceFileUpdateDisplayState.Idle
    ResourceFileCardSurface(
        fileName = fileName,
        status = status,
        description = description,
        modifier = modifier,
        inGrid = inGrid,
    ) {
        if (onUpdate != null) {
            ResourceFileUpdateAction(
                updateState = updateState,
                enabled = actionsEnabled,
                onClick = onUpdate,
            )
        }
        IconButton(
            enabled = cardActionsEnabled,
            onClick = onReplace,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Replace),
                contentDescription = stringResource(R.string.common_replace),
                tint = if (!cardActionsEnabled) {
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
            )
        }
        IconButton(
            enabled = cardActionsEnabled,
            onClick = onRestore,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Reset),
                contentDescription = stringResource(R.string.common_restore),
                tint = if (!cardActionsEnabled) {
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun ResourceFileCardSurface(
    fileName: String,
    status: ResourceFileStatus,
    modifier: Modifier = Modifier,
    inGrid: Boolean = false,
    description: String? = null,
    actions: @Composable () -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (inGrid) Modifier else Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)),
        insideMargin = PaddingValues(ResourceFileCardContentPadding),
    ) {
        val fileInfo: @Composable () -> Unit = {
            Text(
                text = fileName,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (status.exists) {
                Text(
                    text = status.sizeText(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!status.isBundledCore) {
                    Text(
                        text = status.updatedAtText(),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val readiness: @Composable () -> Unit = {
            ResourceFileStatusChip(
                text = stringResource(
                    if (status.exists) R.string.settings_resource_files_ready
                    else R.string.settings_resource_files_missing,
                ),
                ready = status.exists,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val inlineActions = inGrid && maxWidth >= 336.dp && LocalDensity.current.fontScale <= 1.3f
            if (inlineActions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) { fileInfo() }
                    Column(horizontalAlignment = Alignment.End) {
                        readiness()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) { actions() }
                    }
                }
            } else {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f)) { fileInfo() }
                        readiness()
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        actions()
                    }
                }
            }
        }
    }
}

@Composable
internal fun CustomResourceFileEditorDialog(
    show: Boolean,
    nameState: TextFieldState,
    urlState: TextFieldState,
    onDismissRequest: () -> Unit,
    onSave: (name: String, url: String) -> Boolean,
) {
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = stringResource(R.string.settings_resource_files_custom_file),
        onDismissRequest = onDismissRequest,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                TextField(
                    state = nameState,
                    label = stringResource(R.string.settings_resource_files_custom_name),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
                TextField(
                    state = urlState,
                    label = stringResource(R.string.settings_resource_files_custom_url),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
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
                        onClick = {
                            val name = nameState.text.toString()
                            val url = urlState.text.toString()
                            if (onSave(name, url)) {
                                onDismissRequest()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
    )
}

@Composable
internal fun CustomResourceFileCard(
    fileStatus: CustomResourceFileStatus,
    onUpdate: (CustomResourceFileState) -> Unit,
    onReplace: (CustomResourceFileState) -> Unit,
    onEdit: (CustomResourceFileState) -> Unit,
    onDelete: (CustomResourceFileState) -> Unit,
    modifier: Modifier = Modifier,
    updateState: ResourceFileUpdateDisplayState = ResourceFileUpdateDisplayState.Idle,
    actionsEnabled: Boolean = true,
    inGrid: Boolean = false,
) {
    val cardActionsEnabled = actionsEnabled && updateState == ResourceFileUpdateDisplayState.Idle
    ResourceFileCardSurface(
        fileName = fileStatus.file.name,
        status = fileStatus.status,
        modifier = modifier,
        inGrid = inGrid,
    ) {
        if (fileStatus.file.url.isNotBlank()) {
            ResourceFileUpdateAction(
                updateState = updateState,
                enabled = actionsEnabled,
                onClick = { onUpdate(fileStatus.file) },
            )
        }
        IconButton(
            enabled = cardActionsEnabled,
            onClick = { onReplace(fileStatus.file) },
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Replace),
                contentDescription = stringResource(R.string.common_replace),
                tint = if (!cardActionsEnabled) {
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
            )
        }
        IconButton(
            enabled = cardActionsEnabled,
            onClick = { onEdit(fileStatus.file) },
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                contentDescription = stringResource(R.string.common_edit),
                tint = if (!cardActionsEnabled) {
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
            )
        }
        IconButton(
            enabled = cardActionsEnabled,
            onClick = { onDelete(fileStatus.file) },
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                contentDescription = stringResource(R.string.common_delete),
                tint = if (!cardActionsEnabled) {
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun ResourceFileUpdateAction(
    updateState: ResourceFileUpdateDisplayState,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    when (updateState) {
        ResourceFileUpdateDisplayState.Idle -> IconButton(
            enabled = enabled,
            onClick = onClick,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                contentDescription = stringResource(R.string.common_update),
                tint = if (enabled) {
                    MiuixTheme.colorScheme.onSurface
                } else {
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                },
            )
        }

        ResourceFileUpdateDisplayState.Queued -> IconButton(
            enabled = false,
            onClick = {},
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                contentDescription = stringResource(R.string.settings_resource_file_update_queued),
                tint = MiuixTheme.colorScheme.primary,
            )
        }

        ResourceFileUpdateDisplayState.Running -> IconButton(
            enabled = false,
            onClick = {},
        ) {
            val updatingDescription = stringResource(R.string.settings_resource_file_updating)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .semantics { contentDescription = updatingDescription },
                contentAlignment = Alignment.Center,
            ) {
                InfiniteProgressIndicator(
                    color = MiuixTheme.colorScheme.primary,
                    size = 20.dp,
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

@Composable
private fun ResourceFileStatusChip(
    text: String,
    ready: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (ready) {
                    MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    MiuixTheme.colorScheme.error.copy(alpha = 0.12f)
                },
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (ready) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
        )
    }
}

@Composable
private fun ResourceFileStatus.updatedAtText(): String {
    return stringResource(R.string.settings_resource_files_updated_at)
        .formatTemplate("time" to updatedAtMillis.toReadableDateTimeOrDash())
}

@Composable
private fun ResourceFileStatus.sizeText(): String {
    return stringResource(R.string.settings_resource_files_size).formatTemplate("size" to sizeBytes.toReadableBytes(maxUnit = ReadableByteUnit.MiB))
}
