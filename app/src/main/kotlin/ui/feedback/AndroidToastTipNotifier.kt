// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.feedback

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidToastTipNotifier(context: Context) {
    private val appContext = context.applicationContext

    suspend fun show(message: String) {
        withContext(Dispatchers.Main.immediate) {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    internal suspend fun showStartFailure(
        error: Throwable,
        runMode: Int,
        @StringRes titleRes: Int = R.string.proxy_error_dialog_title,
    ) {
        appContext.reportProxyStartFailure(error, runMode, titleRes)?.let { show(it) }
    }

    suspend fun showError(error: Throwable, fallbackMessage: String? = null) {
        val rootMessage = error.rootOperationTipMessageOrNull(appContext)
        val message = rootMessage ?: error.tipMessage(fallbackMessage)
        show(message)
    }
}

private fun Throwable.tipMessage(fallbackMessage: String? = null): String {
    return message.orEmpty().ifBlank {
        fallbackMessage.orEmpty().ifBlank { this::class.simpleName.orEmpty() }
    }
}
