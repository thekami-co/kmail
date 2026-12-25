package com.kmail.thekami.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kmail.thekami.ui.theme.rememberReducedMotion

/** The app's own loading ring: a quiet track with a short brand-colored arc going around it. */
@Composable
fun KmailSpinner(modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val reduced = rememberReducedMotion()
    val scheme = MaterialTheme.colorScheme
    val spin = if (reduced) null else rememberInfiniteTransition(label = "spinner").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
        label = "spinner-angle",
    )
    Canvas(modifier.size(size).progressSemantics()) {
        val width = minOf(3.dp.toPx(), this.size.minDimension / 10f)
        val topLeft = Offset(width / 2, width / 2)
        val arcSize = Size(this.size.width - width, this.size.height - width)
        drawArc(
            color = scheme.surfaceContainerHighest,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = width),
        )
        drawArc(
            color = scheme.primary,
            startAngle = (spin?.value ?: 0f) - 90f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = width, cap = StrokeCap.Round),
        )
    }
}
