// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.about

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.LocalIsWideScreen
import app.LocalNavigator
import app.R
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.components.BackNavigationIcon
import ui.layout.AdaptiveTopAppBar
import ui.layout.PageScaffold
import ui.layout.PageScrollBar
import ui.layout.pageContentPaddingWithCutout
import ui.layout.pageListPadding
import ui.layout.pageScrollModifiers
import ui.layout.singleColumnPageWidth

@Composable
fun AboutPage(
    padding: PaddingValues,
) {
    val isWideScreen = LocalIsWideScreen.current
    val navigator = LocalNavigator.current
    val topAppBarScrollBehavior = MiuixScrollBehavior()

    PageScaffold(
        topBar = {
            AdaptiveTopAppBar(
                title = stringResource(R.string.about_title),
                backgroundColor = Color.Transparent,
                isWideScreen = isWideScreen,
                scrollBehavior = topAppBarScrollBehavior,
                navigationIcon = {
                    BackNavigationIcon(
                        onClick = { navigator.pop() },
                    )
                },
            )
        },
    ) { innerPadding ->
        val lazyListState = rememberLazyListState()
        val contentPadding = pageContentPaddingWithCutout(innerPadding, padding)

        AboutGlow()
        Box(Modifier.singleColumnPageWidth()) {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.pageScrollModifiers(
                    topAppBarScrollBehavior,
                ),
                contentPadding = pageListPadding(contentPadding),
            ) {
                item(key = "about_header") {
                    AboutHeader()
                }
                item(key = "about_runtime") {
                    AboutRuntimeCard()
                }
                item(key = "about_other") {
                    AboutLinksCard(title = stringResource(R.string.about_other))
                }
            }
            PageScrollBar(lazyListState, contentPadding, topAppBarScrollBehavior)
        }
    }
}

@Composable
private fun AboutGlow() {
    val surface = MiuixTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    val phase = remember { Animatable(0f) }
    LaunchedEffect(dark) {
        while (true) {
            delay(if (dark) 4000 else 2500)
            phase.animateTo(1f - phase.value, tween(1800))
        }
    }

    Spacer(Modifier.fillMaxSize().drawWithCache {
        val area = Size(size.width, minOf(size.height, 480.dp.toPx()))
        val palette = if (dark) {
            listOf(Color(0xFF13366A), Color(0xFF452F73), Color(0xFF243785))
        } else {
            listOf(Color(0xFFB8CFFF), Color(0xFFD5CBFF), Color(0xFFFFD1E2))
        }
        val end = Offset(area.width, area.height / 2)
        val base = Brush.linearGradient(palette, end = end)
        val shift = Brush.linearGradient(palette.reversed(), end = end)
        val fade = Brush.verticalGradient(
            0f to surface.copy(alpha = 0.08f),
            0.38f to surface.copy(alpha = 0.25f),
            1f to surface,
            endY = area.height,
        )
        onDrawBehind {
            drawRect(base, size = area)
            drawRect(shift, size = area, alpha = phase.value)
            drawRect(fade, size = area)
        }
    })
}
