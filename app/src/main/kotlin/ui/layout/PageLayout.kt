// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.layout

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBarDefaults
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

internal val LocalRailHandlesHorizontalInsets = staticCompositionLocalOf { false }
internal val LocalSheetHandlesHorizontalInsets = staticCompositionLocalOf { false }

internal class PageTopBarState(val backdrop: LayerBackdrop?) {
    var searchFocused by mutableStateOf(false)
}

internal val LocalPageTopBar = staticCompositionLocalOf<PageTopBarState?> { null }
internal val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }

// MIUIX can target only the nearest or the outermost Scaffold. Keep the owner's
// Scaffold and blur source together across nested page scaffolds.
private class MenuHost(val view: View, val context: CompositionLocalContext)
private val LocalMenuHost = staticCompositionLocalOf<MenuHost?> { null }

@Composable
private fun ProvideMenuHost(content: @Composable () -> Unit) {
    val view = LocalView.current
    val context = currentCompositionLocalContext
    val host = remember(view, context) { MenuHost(view, context) }
    CompositionLocalProvider(LocalMenuHost provides host, content = content)
}

@Composable
internal fun WithMenuHost(content: @Composable () -> Unit) {
    val host = LocalMenuHost.current
    // A platform Dialog inherits composition locals but draws in a separate window.
    if (host != null && host.view === LocalView.current) {
        CompositionLocalProvider(host.context, content)
    } else {
        content()
    }
}

@Composable
internal fun PageMenuHost(content: @Composable () -> Unit) {
    AppPopupHost { ProvideMenuHost(content) }
}

@Composable
internal fun rememberPageBackdrop(): LayerBackdrop? {
    if (!isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
}

// Keep the popup host outside the recorded scene, including when a dialog opens a second menu.
@Composable
internal fun AppPopupHost(content: @Composable () -> Unit) {
    val backdrop = if (isRuntimeShaderSupported()) rememberLayerBackdrop() else null
    CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
        Scaffold(containerColor = Color.Transparent) {
            val modifier = if (backdrop == null) Modifier else Modifier.layerBackdrop(backdrop)
            Box(Modifier.fillMaxSize().then(modifier)) { content() }
        }
    }
}

@Composable
internal fun PopupLayer(
    modifier: Modifier = Modifier,
    backgroundColor: Color = MiuixTheme.colorScheme.background,
    content: @Composable () -> Unit,
) {
    val layer = if (isRuntimeShaderSupported()) rememberLayerBackdrop() else null
    val backdrop = remember(layer, backgroundColor) {
        layer?.let { PopupBackdrop(it, backgroundColor) }
    }
    CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
        Box(if (layer == null) modifier else modifier.layerBackdrop(layer)) {
            ProvideMenuHost(content)
        }
    }
}

// A menu can extend past the dialog that owns it. Fill the entire blur sample, including
// its padding, so the window dim and unblurred page never show through the uncovered area.
private class PopupBackdrop(private val layer: LayerBackdrop, color: Color) : Backdrop by layer {
    private val fill = color.toArgb()
    override val backdropCoordinates: LayoutCoordinates? get() = null

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        drawContext.canvas.nativeCanvas.drawColor(fill)
        with(layer) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

@Composable
internal fun PageScaffold(
    topBar: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    val backdrop = rememberPageBackdrop()
    val topBarState = remember(backdrop) { PageTopBarState(backdrop) }
    val focusManager = LocalFocusManager.current
    Scaffold(
        topBar = {
            CompositionLocalProvider(
                LocalPageTopBar provides topBarState,
                LocalPageBackdrop provides backdrop,
                content = topBar,
            )
        },
    ) { padding ->
        var modifier = Modifier.fillMaxSize()
        if (backdrop != null) modifier = modifier.layerBackdrop(backdrop)
        if (topBarState.searchFocused) {
            // Let the same touch scroll the list or activate its item.
            modifier = modifier.pointerInput(focusManager) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    focusManager.clearFocus()
                }
            }
        }
        Box(modifier) {
            CompositionLocalProvider(LocalPageBackdrop provides backdrop) { content(padding) }
        }
    }
}

@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun BoxScope.PageScrollBar(
    state: ScrollableState,
    trackPadding: PaddingValues,
    scrollBehavior: ScrollBehavior?,
    thumbWidth: Dp = ScrollBarDefaults.ThumbWidth,
    thumbMinLength: Dp = ScrollBarDefaults.ThumbMinLength,
    thumbColor: Color = Color.Unspecified,
) {
    VerticalScrollBar(
        adapter = rememberScrollBarAdapter(state),
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        trackPadding = trackPadding,
        topAppBarScrollBehavior = scrollBehavior,
        thumbWidth = thumbWidth,
        thumbMinLength = thumbMinLength,
        colors = ScrollBarDefaults.scrollBarColors(thumbColor = thumbColor),
    )
}

fun Modifier.pageReadableWidth(maxWidth: Dp = 1120.dp): Modifier = this
    .fillMaxWidth()
    .wrapContentWidth(Alignment.CenterHorizontally)
    .widthIn(max = maxWidth)
    .fillMaxWidth()

internal fun Modifier.singleColumnPageWidth(): Modifier = pageReadableWidth(maxWidth = 760.dp)

fun Modifier.pageScrollModifiers(
    topAppBarScrollBehavior: ScrollBehavior,
): Modifier = this
    .scrollEndHaptic()
    .overScrollVertical(onOffsetChanged = { topAppBarScrollBehavior.state.overscrollOffset = it })
    .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection)
    .fillMaxHeight()

@Composable
fun Modifier.pageWindowPadding(
    outerPadding: PaddingValues,
): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return padding(
        start = outerPadding.calculateStartPadding(layoutDirection),
        end = outerPadding.calculateEndPadding(layoutDirection),
    ).imePadding()
}

@Composable
fun pageContentPadding(
    innerPadding: PaddingValues,
    outerPadding: PaddingValues,
    isWideScreen: Boolean,
    extraTop: Dp = 0.dp,
    extraStart: Dp = 0.dp,
    extraEnd: Dp = 0.dp,
): PaddingValues {
    val topPadding = innerPadding.calculateTopPadding() + extraTop
    val bottomPadding = if (isWideScreen) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + outerPadding.calculateBottomPadding()
    } else {
        outerPadding.calculateBottomPadding()
    }
    return remember(topPadding, bottomPadding, extraStart, extraEnd) {
        PaddingValues(
            top = topPadding,
            start = extraStart,
            end = extraEnd,
            bottom = bottomPadding,
        )
    }
}

@Composable
fun pageContentPaddingWithCutout(
    innerPadding: PaddingValues,
    outerPadding: PaddingValues,
    isWideScreen: Boolean,
    extraTop: Dp = 0.dp,
): PaddingValues {
    val cutoutPadding = if (LocalRailHandlesHorizontalInsets.current || LocalSheetHandlesHorizontalInsets.current) {
        PaddingValues()
    } else {
        WindowInsets.displayCutout.asPaddingValues()
    }
    val layoutDirection = LocalLayoutDirection.current
    return pageContentPadding(
        innerPadding = innerPadding,
        outerPadding = outerPadding,
        isWideScreen = isWideScreen,
        extraTop = extraTop,
        extraStart = cutoutPadding.calculateStartPadding(layoutDirection),
        extraEnd = cutoutPadding.calculateEndPadding(layoutDirection),
    )
}

@Composable
fun pageListPadding(
    contentPadding: PaddingValues,
    bottomExtra: Dp = 12.dp,
): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        top = contentPadding.calculateTopPadding(),
        start = contentPadding.calculateStartPadding(layoutDirection),
        end = contentPadding.calculateEndPadding(layoutDirection),
        bottom = contentPadding.calculateBottomPadding() + bottomExtra,
    )
}

@Composable
fun AdaptiveTopAppBar(
    title: String,
    isWideScreen: Boolean,
    scrollBehavior: ScrollBehavior,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
) {
    val backdrop = LocalPageTopBar.current?.backdrop
    val expandable = !isWideScreen && !LocalRailHandlesHorizontalInsets.current
    // The compact bar's blur band includes system insets already consumed by the host sheet.
    val barBounds = if (expandable) Modifier else Modifier.clipToBounds()
    GlassTopAppBar(
        title = title,
        subtitle = subtitle,
        // Keep the buttons floating even while the large title is expanded.
        isContentScrolled = true,
        // Filtering can move list items under the expanded title before the blur band fades in.
        modifier = barBounds.background(MiuixTheme.colorScheme.surface),
        contentModifier = modifier,
        expandable = expandable,
        defaultWindowInsetsPadding = !isWideScreen,
        backdrop = backdrop,
        progressiveBlur = backdrop != null,
        scrollBehavior = scrollBehavior,
        navigationIcon = navigationIcon,
        actions = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        },
        bottomContent = bottomContent,
    )
}

