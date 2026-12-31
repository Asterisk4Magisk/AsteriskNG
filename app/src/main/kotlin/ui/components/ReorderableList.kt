// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import top.yukonga.miuix.kmp.anim.folmeSpring
import ui.layout.PageGap
import kotlin.math.abs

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

    // Invalidate a pending drop if the draft changes before the animation finishes.
    key(items) {
        val gap = with(LocalDensity.current) { verticalArrangement.spacing.roundToPx() }
        val drag = remember(canDrag, gap) { EditorDrag(items.size, gap) }
        if (drag.settling) {
            LaunchedEffect(drag) {
                animate(drag.offset, drag.destination, animationSpec = EditorPlacement) { value, _ ->
                    drag.offset = value
                }
                val from = drag.from
                val to = drag.to
                drag.reset()
                if (from != to) {
                    currentOnReorder(items.toMutableList().apply { add(to, removeAt(from)) })
                }
            }
        }

        Column(verticalArrangement = verticalArrangement) {
            items.forEachIndexed { index, item ->
                val active = drag.from == index
                val shift = animateFloatAsState(drag.shift(index), EditorPlacement, label = "editorPlacement")
                val lift = animateDraggedCardLift(active && !drag.settling, label = "editorItem")
                Box(
                    Modifier
                        .onSizeChanged { drag.heights[index] = it.height }
                        .zIndex(if (active) 1f else 0f)
                        .graphicsLayer { translationY = if (active) drag.offset else shift.value },
                ) {
                    val handle = if (canDrag) Modifier.editorDragHandle(drag, index, haptics) else Modifier
                    content(index, item, handle.draggedCardLift(lift))
                }
            }
        }
    }
}

private val EditorPlacement = tween<Float>(durationMillis = 150)

private class EditorDrag(count: Int, private val gap: Int) {
    val heights = IntArray(count)
    var from by mutableIntStateOf(-1)
    var to by mutableIntStateOf(-1)
    var offset by mutableFloatStateOf(0f)
    var destination = 0f
    var settling by mutableStateOf(false)

    fun reset() {
        from = -1
        to = -1
        offset = 0f
        destination = 0f
        settling = false
    }

    // Compare the moving edge with the original row centers, never animated coordinates.
    fun move(delta: Float): Boolean {
        offset += delta
        val direction = if (offset > 0f) 1 else -1
        var target = from
        var distance = 0
        while (target + direction in heights.indices) {
            val height = heights[target + direction]
            if (height == 0 || abs(offset) < distance + gap + height / 2f) break
            distance += gap + height
            target += direction
        }
        destination = (distance * direction).toFloat()
        if (target == to) return false
        to = target
        return true
    }

    fun shift(index: Int): Float = when (index) {
        in (from + 1)..to -> -(heights[from] + gap).toFloat()
        in to..<from -> (heights[from] + gap).toFloat()
        else -> 0f
    }
}

private fun Modifier.editorDragHandle(drag: EditorDrag, index: Int, haptics: HapticFeedback): Modifier =
    pointerInput(drag, index) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            if (drag.from != -1) return@awaitEachGesture
            drag.from = index
            drag.to = index
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            try {
                while (true) {
                    // Claim the release before nested edit/delete buttons see it.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != held.id || change.isConsumed) break
                    val released = change.changedToUp()
                    val delta = change.positionChange().y
                    change.consume()
                    if (delta != 0f && drag.move(delta)) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    }
                    if (released) {
                        drag.settling = true
                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                        break
                    }
                }
            } finally {
                if (!drag.settling) drag.reset()
            }
        }
    }

internal fun verticalReorderScrollThresholdPadding(contentPadding: PaddingValues): PaddingValues = PaddingValues(
    top = contentPadding.calculateTopPadding(),
    bottom = contentPadding.calculateBottomPadding(),
)

@Composable
internal fun LazyItemScope.ReorderableCard(
    state: ReorderableLazyListState,
    key: Any,
    preview: ReorderPreview<*>,
    content: @Composable (isDragging: Boolean, dragModifier: Modifier) -> Unit,
) {
    ReorderableItem(
        state = state,
        key = key,
        // Keep the gap on the same edge when a card moves into first place.
        modifier = Modifier.padding(bottom = PageGap),
        animateItemModifier = Modifier.animateItem(
            fadeInSpec = null,
            fadeOutSpec = null,
            placementSpec = folmeSpring(damping = 0.9f, response = 0.38f),
        ),
    ) { isDragging ->
        val handle = Modifier.longPressReorderDragHandle(this, preview.items.size > 1, preview)
        content(isDragging, handle)
    }
}

@Composable
internal fun Modifier.longPressReorderDragHandle(
    scope: ReorderableCollectionItemScope,
    enabled: Boolean,
    preview: ReorderPreview<*>,
): Modifier {
    val gesture = remember { ReorderGesture() }
    val currentPreview by rememberUpdatedState(preview)
    return with(scope) {
        this@longPressReorderDragHandle.consumeReorderRelease(gesture, enabled).longPressDraggableHandle(
            enabled = enabled,
            onDragStarted = {
                gesture.started = true
                currentPreview.onDragStarted()
            },
            onDragStopped = { currentPreview.onDragStopped(null) },
        )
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
            do {
                val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                if (gesture.started) {
                    // Even a stationary long press must not click the card or its buttons.
                    changes.forEach { change ->
                        if (change.changedToUpIgnoreConsumed()) change.consume()
                    }
                }
            } while (changes.any { it.pressed })
        }
    }
