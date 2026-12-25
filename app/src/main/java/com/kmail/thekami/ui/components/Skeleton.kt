package com.kmail.thekami.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.translate
import com.kmail.thekami.ui.theme.rememberReducedMotion

/** Share one clock across the placeholders. Only drawing reads the animated value. */
@Composable
internal fun skeletonFill(): Modifier {
    val ink = MaterialTheme.colorScheme.onSurface
    val base = ink.copy(alpha = 0.06f)
    if (rememberReducedMotion()) return Modifier.background(base)
    val progress = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
        label = "highlight",
    )
    return Modifier.drawWithCache {
        val width = size.width * 0.85f
        val band = Size(width, size.height)
        val edge = ink.copy(alpha = 0f)
        val brush = Brush.horizontalGradient(listOf(edge, ink.copy(alpha = 0.075f), edge), endX = width)
        onDrawBehind {
            drawRect(base)
            if (width > 0f) {
                translate(left = (size.width + width) * progress.value - width) {
                    drawRect(brush, size = band)
                }
            }
        }
    }
}
