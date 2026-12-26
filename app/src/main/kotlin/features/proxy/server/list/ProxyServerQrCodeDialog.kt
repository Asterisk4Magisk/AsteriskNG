// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import top.yukonga.miuix.kmp.glass.GlassDialog
import ui.layout.LocalPageBackdrop
import app.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import features.qr.generateQrCodeImageBitmap

@Composable
internal fun ProxyServerQrCodeDialog(
    title: String,
    text: String,
    onDismissRequest: () -> Unit,
) {
    val visible = remember(text) { mutableStateOf(true) }
    val qrCode = remember(text) {
        runCatching { generateQrCodeImageBitmap(text, QrCodeBitmapSizePx) }.getOrNull()
    }
    GlassDialog(
        show = visible.value,
        backdrop = LocalPageBackdrop.current,
        onDismissRequest = { visible.value = false },
        onDismissFinished = onDismissRequest,
        largeScreen = true,
        maxWidth = 380.dp,
        insideMargin = DpSize(20.dp, 20.dp),
        outsideMargin = DpSize(16.dp, 16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                modifier = Modifier.fillMaxWidth(),
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            if (qrCode == null) {
                Text(
                    text = stringResource(R.string.proxy_server_qr_generate_failed),
                    modifier = Modifier.fillMaxWidth(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            } else {
                Image(
                    bitmap = qrCode,
                    contentDescription = title,
                    modifier = Modifier
                        .size(288.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .padding(8.dp),
                )
            }
        }
    }
}

private const val QrCodeBitmapSizePx = 768
