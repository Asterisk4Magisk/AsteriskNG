// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.calvin.reorderable.ReorderableColumn

/** Reorder a draft inside an already scrolling editor, without a nested scroll container. */
@Composable
internal fun <T> ReorderableEditorColumn(
    items: List<T>,
    onReorder: (List<T>) -> Unit,
    enabled: Boolean = true,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable (index: Int, item: T, dragModifier: Modifier) -> Unit,
) {
    if (items.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val currentOnReorder by rememberUpdatedState(onReorder)
    val canDrag = enabled && items.size > 1

    // A drop settles asynchronously. Discard it if the draft changes under the gesture.
    key(items) {
        ReorderableColumn(
            list = items,
            verticalArrangement = verticalArrangement,
            onMove = { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) },
            onSettle = { from, to ->
                currentOnReorder(items.toMutableList().apply { add(to, removeAt(from)) })
            },
        ) { index, item, isDragging ->
            ReorderableItem {
                val lift = animateDraggedCardLift(isDragging, label = "editorItem")
                val gesture = remember { ReorderGesture() }
                val dragModifier = Modifier
                    .draggedCardLift(lift)
                    .consumeReorderRelease(gesture, canDrag)
                    .longPressDraggableHandle(
                        enabled = canDrag,
                        onDragStarted = {
                            gesture.started = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragStopped = { haptics.performHapticFeedback(HapticFeedbackType.GestureEnd) },
                    )
                content(index, item, dragModifier)
            }
        }
    }
}

private class ReorderGesture {
    var started = false
}

private fun Modifier.consumeReorderRelease(gesture: ReorderGesture, enabled: Boolean): Modifier =
    pointerInput(gesture, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            gesture.started = false
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (gesture.started) {
                        // Action buttons inside the row handle clicks. Consume the
                        // release before its Main pass, even when the item never moved.
                        event.changes.forEach { change ->
                            if (change.changedToUpIgnoreConsumed()) change.consume()
                        }
                    }
                } while (event.changes.any { it.pressed })
            } finally {
                gesture.started = false
            }
        }
    }
