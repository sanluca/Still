package com.sanluca.still

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp

@Composable
internal fun EssentialTimerGraphic(
    progress: Float,
    isRunning: Boolean,
    isInitialState: Boolean,
    isOvertime: Boolean,
    isPreparing: Boolean,
    isInfiniteMode: Boolean,
    trackColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    isRenderingPaused: Boolean = false
) {
    val isInspectionMode = LocalInspectionMode.current
    val tilt = rememberAccelerometerTilt(isRunning = isRunning, smoothing = 0.12f)
    var filamentFailed by remember { mutableStateOf(false) }

    if (isInspectionMode || filamentFailed) {
        EssentialPreviewFallback(
            progress = progress,
            trackColor = trackColor,
            accentColor = accentColor,
            modifier = modifier
        )
        return
    }

    val timeSecRef = remember { FloatArray(1) }

    val currentInput = EssentialRenderInput(
        progress = progress.coerceIn(0f, 1f),
        isRunning = isRunning,
        isInitialState = isInitialState,
        isOvertime = isOvertime,
        isPreparing = isPreparing,
        isInfiniteMode = isInfiniteMode,
        tiltX = tilt.x,
        tiltY = tilt.y,
        trackColor = trackColor,
        accentColor = accentColor
    )

    val shouldAnimate = isRunning && !isRenderingPaused

    FilamentTextureHost(
        currentInput = currentInput,
        isAnimating = shouldAnimate,
        isRenderingPaused = isRenderingPaused,
        modifier = modifier,
        createController = { ctx, textureView -> FilamentEssentialController(ctx, textureView) },
        renderStaticFrame = { ctrl, input, frameNanos ->
            ctrl.updateAndRender(input.toRenderState(timeSecRef[0]), frameNanos)
        },
        renderAnimatedFrame = { ctrl, input, deltaNanos, frameNanos ->
            if (deltaNanos > 0L) {
                val deltaSec = deltaNanos.coerceAtMost(100_000_000L).toFloat() / 1_000_000_000f
                timeSecRef[0] = (timeSecRef[0] + deltaSec) % 3600f
            }
            ctrl.updateAndRender(input.toRenderState(timeSecRef[0]), frameNanos)
        },
        onFilamentFailed = { filamentFailed = true }
    )
}

private data class EssentialRenderInput(
    val progress: Float,
    val isRunning: Boolean,
    val isInitialState: Boolean,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val isInfiniteMode: Boolean,
    val tiltX: Float,
    val tiltY: Float,
    val trackColor: Color,
    val accentColor: Color
) {
    fun toRenderState(timeSec: Float): FilamentEssentialRenderState {
        return FilamentEssentialRenderState(
            progress = progress,
            isRunning = isRunning,
            isInitialState = isInitialState,
            isOvertime = isOvertime,
            isPreparing = isPreparing,
            isInfiniteMode = isInfiniteMode,
            timeSec = timeSec,
            tiltX = tiltX,
            tiltY = tiltY,
            trackColor = trackColor,
            accentColor = accentColor
        )
    }
}

@Composable
private fun EssentialPreviewFallback(
    progress: Float,
    trackColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val trackWidth = 2.dp.toPx()
        val arcWidth = 3.dp.toPx()
        val inset = arcWidth / 2f + 2.dp.toPx()
        val diameter = (size.minDimension - inset * 2f).coerceAtLeast(1f)
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val arcSize = Size(diameter, diameter)

        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = trackWidth)
        )
        val sweep = (360f * progress.coerceIn(0f, 1f)).coerceIn(0f, 360f)
        if (sweep > 0.5f) {
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = arcWidth, cap = StrokeCap.Round)
            )
        }
    }
}
