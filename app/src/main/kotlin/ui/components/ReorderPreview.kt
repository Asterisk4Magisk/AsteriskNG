// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import sh.calvin.reorderable.ReorderableCollectionItemScope

internal class ReorderPreview<T>(
    val items: List<T>,
    val onDragStarted: () -> Unit,
    val onMove: (Int, Int) -> Unit,
    val onDragStopped: (onUnchanged: (() -> Unit)?) -> Unit,
)

@Composable
internal fun <T, K> rememberReorderPreview(
    items: List<T>,
    key: (T) -> K,
    enabled: Boolean = true,
    itemIndexOffset: Int = 0,
    onCommit: suspend (List<K>) -> Boolean,
): ReorderPreview<T> {
    var session by remember { mutableStateOf(ReorderSession<K>()) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val commitMutex = remember { Mutex() }
    val liveIds = remember(items) { items.map(key) }
    val currentIds by rememberUpdatedState(liveIds)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentCommit by rememberUpdatedState(onCommit)
    LaunchedEffect(liveIds, enabled, session.pending, session.succeeded, session.dragging) {
        session = session.reconcile(if (enabled) liveIds else emptyList())
    }
    val displayedItems = remember(items, session.order, enabled) {
        if (enabled) items.reorderByIds(session.displayedIds(liveIds), key) else items
    }
    return ReorderPreview(
        items = displayedItems,
        onDragStarted = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (currentEnabled) session = session.start(currentIds)
        },
        onMove = { from, to ->
            if (currentEnabled) {
                val moved = session.move(currentIds, from - itemIndexOffset, to - itemIndexOffset)
                if (moved.order != null && moved.order !== session.order) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                }
                session = moved
            }
        },
        onDragStopped = { onUnchanged ->
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            val drag = session
            val [released, request] = drag.stop(if (currentEnabled) currentIds else emptyList())
            session = released
            if (request != null) {
                // Capture this release's target; later recompositions may show a different group.
                val commit = currentCommit
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    var success = false
                    try {
                        success = commitMutex.withLock { commit(request.ids) }
                    } finally {
                        session = session.complete(request, success).reconcile(currentIds)
                    }
                }
            } else if (drag.dragging && !released.invalidated && drag.order == drag.dragStartOrder) {
                onUnchanged?.invoke()
            }
        },
    )
}

@Composable
internal fun Modifier.longPressReorderDragHandle(
    scope: ReorderableCollectionItemScope,
    enabled: Boolean,
    preview: ReorderPreview<*>,
): Modifier {
    val currentPreview by rememberUpdatedState(preview)
    return with(scope) {
        this@longPressReorderDragHandle.longPressDraggableHandle(
            enabled = enabled,
            onDragStarted = { currentPreview.onDragStarted() },
            onDragStopped = { currentPreview.onDragStopped(null) },
        )
    }
}
