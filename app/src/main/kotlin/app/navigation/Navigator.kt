// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.nav.core.NavKey

class Navigator(
    val backStack: MutableList<NavKey>,
) {
    private val pendingProxyServerEdit = MutableStateFlow<ProxyServerEditResult?>(null)

    /**
     * Push a key onto the back stack.
     */
    fun push(key: NavKey) {
        // Repeated taps must not create duplicate keys in the navigation host.
        if (backStack.lastOrNull() != key) {
            backStack.add(key)
        }
    }

    /**
     * Pop the top key if present.
     */
    fun pop() {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    fun finishProxyServerEdit(result: ProxyServerEditResult) {
        pendingProxyServerEdit.value = result
        pop()
    }

    suspend fun collectProxyServerEdits(onEdit: suspend (ProxyServerEditResult) -> Unit) {
        // Claim one save at a time, even when consecutive edits have identical values.
        val edits = pendingProxyServerEdit.filterNotNull()
        while (true) {
            val result = edits.first()
            if (pendingProxyServerEdit.compareAndSet(result, null)) onEdit(result)
        }
    }

    internal fun selectMainPage(select: () -> Unit) {
        while (backStack.size > 1) pop()
        select()
    }

    fun current() = backStack.lastOrNull()

    fun backStackSize() = backStack.size
}
