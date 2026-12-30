// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.R
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.material.GlassCapsule
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.DialogLayout
import ui.layout.EditorEntryTransition
import ui.layout.InlineEditorPane
import ui.layout.LocalAdaptiveWindow
import ui.layout.LocalSheetHandlesHorizontalInsets
import ui.layout.PageGap
import ui.layout.PopupLayer
import ui.layout.avoidFold

private val SheetActionSize = 48.dp

@Composable
internal fun Modifier.sheetHorizontalInsets(insideMargin: Dp): Modifier {
    // A centered sheet and its own margins already clear part or all of a side cutout.
    val sideMargin = (LocalAdaptiveWindow.current.width - BottomSheetDefaults.maxWidth).coerceAtLeast(0.dp) / 2
    return consumeWindowInsets(PaddingValues(horizontal = sideMargin + insideMargin))
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
}

@Composable
internal fun Modifier.sheetBottomInsetPadding(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))

@Composable
internal fun AdaptiveEditor(
    show: Boolean,
    inline: Boolean,
    selectedId: Int?,
    title: String,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
    saveEnabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!inline) {
        AdaptiveBottomSheet(
            show = show,
            title = title,
            onDismissRequest = onDismissRequest,
            onSave = onSave,
            saveEnabled = saveEnabled,
            content = content,
        )
        return
    }

    InlineEditorPane(show = show, modifier = modifier) {
        EditorEntryTransition(selectedId = selectedId, animateChanges = show) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(PageGap),
                colors = CardDefaults.defaultColors(
                    color = MiuixTheme.colorScheme.background,
                    contentColor = MiuixTheme.colorScheme.onBackground,
                ),
            ) {
                Column {
                    EditorHeader(title, onDismissRequest, onSave, saveEnabled)
                    Box(Modifier.weight(1f, fill = false).padding(top = PageGap)) { content() }
                }
            }
        }
    }
}

@Composable
internal fun AdaptiveBottomSheet(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
    saveEnabled: Boolean = true,
    savingLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val window = LocalAdaptiveWindow.current
    val currentContent = rememberUpdatedState(content)
    val sheetContent = remember {
        movableContentOf {
            CompositionLocalProvider(LocalSheetHandlesHorizontalInsets provides true) {
                currentContent.value()
            }
        }
    }
    val header: @Composable () -> Unit = {
        EditorHeader(title, onDismissRequest, onSave, saveEnabled, savingLabel)
    }
    if (!window.hasSeparatingFold) {
        val insets = Modifier.sheetHorizontalInsets(BottomSheetDefaults.insideMargin.width)
        OverlayBottomSheet(
            show = show,
            // Miuix overlays its title on the actions. Measure the whole header in one slot.
            startAction = { Box(insets) { header() } },
            onDismissRequest = onDismissRequest,
        ) {
            PopupLayer(insets, backgroundColor = BottomSheetDefaults.backgroundColor()) { sheetContent() }
        }
    } else {
        AnimatedFoldDialog(
            show = show,
            alignment = Alignment.BottomCenter,
            onDismissRequest = onDismissRequest,
        ) {
            Card(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 12.dp),
                colors = CardDefaults.defaultColors(
                    color = MiuixTheme.colorScheme.background,
                    contentColor = MiuixTheme.colorScheme.onBackground,
                ),
            ) {
                Column {
                    header()
                    Box(Modifier.weight(1f, fill = false)) { sheetContent() }
                }
            }
        }
    }
}

@Composable
private fun EditorHeader(
    title: String,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
    saveEnabled: Boolean,
    savingLabel: String? = null,
) {
    val compact = LocalAdaptiveWindow.current.hasSeparatingFold
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 56.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SheetActionButton(
            symbol = MiuixIcons.Symbol.Close,
            label = stringResource(R.string.common_cancel),
            enabled = savingLabel == null,
            onClick = onDismissRequest,
        )
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MiuixTheme.textStyles.title4,
            fontWeight = if (compact) null else FontWeight.Medium,
            color = if (compact) MiuixTheme.colorScheme.onBackground else MiuixTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (savingLabel == null) {
            SheetActionButton(
                symbol = MiuixIcons.Symbol.Ok,
                label = stringResource(R.string.common_save),
                enabled = saveEnabled,
                onClick = onSave,
            )
        } else {
            Box(
                modifier = Modifier.size(SheetActionSize).inactiveSheetAction().semantics {
                    contentDescription = savingLabel
                    liveRegion = LiveRegionMode.Polite
                },
                contentAlignment = Alignment.Center,
            ) {
                InfiniteProgressIndicator(size = 24.dp)
            }
        }
    }
}

@Composable
internal fun SheetActionButton(
    symbol: VariableSymbol,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val modifier = Modifier.size(SheetActionSize).clearAndSetSemantics {
        role = Role.Button
        contentDescription = label
        if (enabled) {
            onClick {
                onClick()
                true
            }
        } else {
            disabled()
        }
    }
    val icon: @Composable () -> Unit = {
        Icon(
            painter = rememberSymbolPainter(symbol),
            modifier = Modifier.size(26.dp),
            contentDescription = null,
            tint = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        )
    }
    // GlassIconButton has no enabled parameter. Omit the click action entirely when disabled.
    if (enabled) {
        GlassIconButton(
            onClick = onClick,
            modifier = modifier,
            size = SheetActionSize,
            shape = GlassCapsule,
            content = icon,
        )
    } else {
        Box(modifier.inactiveSheetAction(), contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
private fun Modifier.inactiveSheetAction(): Modifier {
    val shape = rememberSquircleShape(GlassCapsule)
    return background(MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f), shape)
        .border(1.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f), shape)
}

@Composable
internal fun AnimatedFoldDialog(
    show: Boolean,
    alignment: Alignment,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = show
    if (!show && visibility.isIdle && !visibility.currentState) return

    val window = LocalAdaptiveWindow.current
    val bottomSheet = alignment == Alignment.BottomCenter
    val sheetPosition = remember { folmeSpring<IntOffset>(damping = 0.9f, response = 0.38f) }
    val sheetEffects = remember { folmeSpring<Float>(damping = 0.9f, response = 0.38f) }
    val dialogEffects = remember { folmeSpring<Float>(damping = 0.9f, response = 0.3f) }
    DialogLayout(
        visible = remember { mutableStateOf(true) },
        enableAutoLargeScreen = false,
        enterTransition = EnterTransition.None,
        exitTransition = ExitTransition.None,
    ) {
        BackHandler(enabled = show, onBack = onDismissRequest)
        Box(
            modifier = Modifier.fillMaxSize().avoidFold(window).safeDrawingPadding().clipToBounds(),
            contentAlignment = alignment,
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = if (bottomSheet) {
                    slideInVertically(sheetPosition) { it } + fadeIn(sheetEffects)
                } else {
                    scaleIn(dialogEffects, initialScale = 0.94f) + fadeIn(dialogEffects)
                },
                exit = if (bottomSheet) {
                    slideOutVertically(sheetPosition) { it } + fadeOut(sheetEffects)
                } else {
                    scaleOut(dialogEffects, targetScale = 0.94f) + fadeOut(dialogEffects)
                },
                label = "foldedWindow",
            ) {
                PopupLayer { content() }
            }
        }
    }
}
