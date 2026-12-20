package com.rustyfiles.android

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * The handle on the right edge of a long list: it shows while the list moves, and can be dragged to
 * get to the far end of a folder of thousands of files at once. While it is hidden it takes no touches.
 */
@Composable
fun FastScroller(total: Int, firstIndex: () -> Int, scrolling: Boolean, scrollTo: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (total < 60) return
    val c = Rf.colors
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val show = scrolling || dragging
    val alpha by animateFloatAsState(if (show) 1f else 0f, tween(if (show) 90 else 700), label = "scroller")
    BoxWithConstraints(modifier.fillMaxHeight().width(34.dp)) {
        val density = LocalDensity.current
        val trackPx = with(density) { maxHeight.toPx() }
        val thumbPx = with(density) { 52.dp.toPx() }
        val frac = if (dragging) dragFrac else (firstIndex().toFloat() / (total - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
        if (alpha > 0.01f) {
            Box(
                Modifier
                    .fillMaxHeight().width(34.dp)
                    .pointerInput(total) {
                        detectVerticalDragGestures(
                            onDragStart = { o ->
                                dragging = true
                                dragFrac = (o.y / size.height).coerceIn(0f, 1f)
                                scrollTo(((total - 1) * dragFrac).toInt())
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, _ ->
                            dragFrac = (change.position.y / size.height).coerceIn(0f, 1f)
                            scrollTo(((total - 1) * dragFrac).toInt())
                        }
                    }
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, ((trackPx - thumbPx) * frac).toInt()) }
                        .padding(end = 3.dp)
                        .size(width = if (dragging) 10.dp else 5.dp, height = 52.dp)
                        .background(
                            (if (dragging) c.accent else c.text3).copy(alpha = 0.85f * alpha),
                            RoundedCornerShape(5.dp),
                        )
                )
            }
        }
    }
}
