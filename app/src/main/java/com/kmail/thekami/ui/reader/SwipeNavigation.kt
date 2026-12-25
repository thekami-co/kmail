package com.kmail.thekami.ui.reader

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal enum class SwipeDirection(val slot: Int) { NEXT(1), PREVIOUS(-1) }

/** Logical order is independent of layout direction. Keep the outgoing page for swiping back. */
internal data class ReaderPages<T : Any>(val current: T, val older: T? = null, val newer: T? = null) {
    fun neighbor(direction: SwipeDirection): T? = if (direction == SwipeDirection.NEXT) older else newer

    fun slots(): List<Pair<Int, T>> = buildList {
        newer?.let { add(SwipeDirection.PREVIOUS.slot to it) }
        add(0 to current)
        older?.let { add(SwipeDirection.NEXT.slot to it) }
    }

    fun advance(direction: SwipeDirection): ReaderPages<T> {
        val neighbor = neighbor(direction) ?: return this
        return if (direction == SwipeDirection.NEXT) ReaderPages(neighbor, newer = current)
        else ReaderPages(neighbor, older = current)
    }
}

internal object SwipeDecision {
    fun direction(dx: Float, rtl: Boolean): SwipeDirection =
        if ((dx < 0f) != rtl) SwipeDirection.NEXT else SwipeDirection.PREVIOUS

    fun isHorizontal(dx: Float, dy: Float, slop: Float): Boolean =
        abs(dx) > slop && abs(dx) >= abs(dy) * 2f

    fun offset(fraction: Float, hasNeighbor: Boolean): Float = if (hasNeighbor) {
        fraction.coerceIn(-1f, 1f)
    } else {
        // Rubber band with a 12% asymptote, even if dragged across the whole viewport.
        0.12f * fraction / (0.35f + abs(fraction))
    }

    fun <T : Any> settle(dx: Float, rtl: Boolean, threshold: Float, pages: ReaderPages<T>): SwipeDirection? =
        if (abs(dx) < threshold) null else direction(dx, rtl).takeIf { pages.neighbor(it) != null }
}

/** Keep center-started and vertical gestures with the reader, including its embedded WebViews. */
@Composable
internal fun ReaderPager(
    pages: ReaderPages<ReaderPage>,
    reducedMotion: Boolean,
    onSettle: (Long, SwipeDirection) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (ReaderPage) -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val system = WindowInsets.systemGestures
    val density = LocalDensity.current
    val left = system.getLeft(density, LocalLayoutDirection.current).toFloat()
    val right = system.getRight(density, LocalLayoutDirection.current).toFloat()
    val sign = if (rtl) -1 else 1
    val latestPages by rememberUpdatedState(pages)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)
    val latestSettle by rememberUpdatedState(onSettle)
    val scope = rememberCoroutineScope()
    var shift by remember(rtl) { mutableFloatStateOf(0f) }
    var fromId by remember(rtl) { mutableLongStateOf(-1L) }
    var settling by remember(rtl) { mutableStateOf(false) }

    Box(modifier.fillMaxSize().clipToBounds().pointerInput(rtl, left, right) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (settling || (shift != 0f && fromId == latestPages.current.messageId)) {
                down.consume()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                return@awaitEachGesture
            }
            val width = size.width.toFloat()
            val edge = 32.dp.toPx()
            if (width <= 0f || down.type != PointerType.Touch || down.isConsumed ||
                down.position.x < left || down.position.x > width - right ||
                (down.position.x >= left + edge && down.position.x <= width - right - edge)
            ) return@awaitEachGesture

            val window = latestPages
            val id = window.current.messageId
            val slop = viewConfiguration.touchSlop
            var claimed = false
            var destination: SwipeDirection? = null
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    val dx = change.position.x - down.position.x
                    if (!change.pressed) {
                        if (claimed) {
                            change.consume()
                            destination = SwipeDecision.settle(dx, rtl, minOf(96.dp.toPx(), width * 0.3f), window)
                        }
                        break
                    }
                    val dy = change.position.y - down.position.y
                    if (!claimed) {
                        if (!SwipeDecision.isHorizontal(dx, dy, slop)) {
                            if (abs(dy) > slop) break
                            continue
                        }
                        claimed = true
                        fromId = id
                    }
                    change.consume()
                    val hasNeighbor = window.neighbor(SwipeDecision.direction(dx, rtl)) != null
                    shift = SwipeDecision.offset(dx / width, hasNeighbor)
                }
            } finally {
                if (claimed) {
                    val target = destination
                    settling = true
                    scope.launch {
                        try {
                            val end = target?.let { -it.slot * sign }?.toFloat() ?: 0f
                            if (!latestReducedMotion) {
                                animate(shift, end, animationSpec = spring(visibilityThreshold = 0.001f)) { value, _ ->
                                    shift = value
                                }
                            }
                            shift = end
                            if (target != null) latestSettle(id, target)
                        } finally {
                            settling = false
                        }
                    }
                }
            }
        }
    }) {
        val currentId = pages.current.messageId
        for ((slot, page) in pages.slots()) {
            key(page.messageId) {
                val accessibility = if (slot == 0) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() }
                Box(Modifier.fillMaxSize().layout { measurable, constraints ->
                    val pageContent = measurable.measure(constraints)
                    layout(pageContent.width, pageContent.height) {
                        // Recenter without resetting the promoted page's composition or WebView.
                        val fraction = slot * sign + if (fromId == currentId) shift else 0f
                        pageContent.place((pageContent.width * fraction).roundToInt(), 0)
                    }
                }.then(accessibility)) {
                    content(page)
                }
            }
        }
    }
}
