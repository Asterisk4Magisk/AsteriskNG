// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.about

import app.LocalIsWideScreen
import app.LocalNavigator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.R
import ui.components.BackNavigationIcon
import androidx.compose.ui.res.stringResource
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import ui.layout.AdaptiveTopAppBar
import ui.layout.PageScaffold
import ui.layout.PageScrollBar
import ui.layout.pageContentPaddingWithCutout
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
        val contentPadding = pageContentPaddingWithCutout(
            innerPadding = innerPadding,
            outerPadding = padding,
            isWideScreen = isWideScreen,
        )

        Box(Modifier.singleColumnPageWidth()) {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.pageScrollModifiers(
                    topAppBarScrollBehavior,
                ),
                contentPadding = contentPadding,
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
                item {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
            PageScrollBar(lazyListState, contentPadding, topAppBarScrollBehavior)
        }
    }
}
