package com.sanluca.still

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import com.sanluca.still.ui.theme.LocalStillColors
import kotlinx.coroutines.launch

@Composable
internal fun ZenWheelTimerGraphic(
    isRunning: Boolean,
    isInitialState: Boolean,
    isOvertime: Boolean,
    isPreparing: Boolean,
    modifier: Modifier = Modifier,
    progress: Float = 1f,
    isInfiniteMode: Boolean = false,
    isRenderingPaused: Boolean = false,
    onTouchToStart: (() -> Unit)? = null
) {
    val stillColors = LocalStillColors.current
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val isInspectionMode = LocalInspectionMode.current

    // Accensione morbida e prima onda concentrica all'avvio (tocco sul cerchio o pulsante Inizia)
    val awakeAnimatable = remember { Animatable(if (isInitialState) 0f else 1f) }
    val startWaveAnimatable = remember { Animatable(0f) }
    var wasInitialState by remember { mutableStateOf(isInitialState) }
    val touchGlow = remember { Animatable(0f) }

    val accumulatedSecRef = remember { FloatArray(1) }
    val pulseSecRef = remember { FloatArray(1) }

    LaunchedEffect(isInitialState, isPreparing) {
        if (isInitialState || !isPreparing) {
            accumulatedSecRef[0] = 0f
        }
    }

    LaunchedEffect(isInitialState) {
        if (wasInitialState && !isInitialState) {
            launch {
                touchGlow.animateTo(0f, tween(durationMillis = 450, easing = FastOutSlowInEasing))
            }
            launch {
                startWaveAnimatable.snapTo(0.01f)
                startWaveAnimatable.animateTo(1f, tween(durationMillis = 1250, easing = FastOutSlowInEasing))
                startWaveAnimatable.snapTo(0f)
            }
            awakeAnimatable.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
            wasInitialState = false
        } else {
            awakeAnimatable.snapTo(if (isInitialState) 0f else 1f)
            startWaveAnimatable.snapTo(0f)
            touchGlow.snapTo(0f)
            wasInitialState = isInitialState
        }
    }

    // Progresso morbido dell'arco della sessione
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "breath_ring_progress"
    )

    val activeGlowBoost by animateFloatAsState(
        targetValue = when {
            isInitialState -> 0.35f
            isOvertime -> 1.15f
            isPreparing -> 0.85f
            isRunning -> 1.0f
            else -> 0.65f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "breath_ring_glow"
    )

    // A riposo: un tocco o una carezza sullo stagno genera la prima onda e avvia il timer
    val currentOnTouchToStart by rememberUpdatedState(onTouchToStart)
    val touchScope = rememberCoroutineScope()
    val gestureModifier = if (isInitialState && onTouchToStart != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                touchScope.launch {
                    touchGlow.snapTo(0.55f)
                }
                var maxMove = 0f
                var completed = false
                var finished = false
                while (!finished) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (change.isConsumed) {
                        finished = true
                    } else if (!change.pressed) {
                        change.consume()
                        completed = true
                        finished = true
                    } else {
                        val d = (change.position - down.position).getDistance()
                        if (d > maxMove) maxMove = d
                        change.consume()
                        if (maxMove >= 28.dp.toPx()) {
                            completed = true
                            finished = true
                        }
                    }
                }
                if (completed) {
                    currentOnTouchToStart?.invoke()
                } else {
                    touchScope.launch {
                        touchGlow.animateTo(0f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val tilt = rememberAccelerometerTilt(isRunning = isRunning, smoothing = 0.12f)

    val mainLightColor = when {
        isOvertime -> stillColors.overtime
        isPreparing -> tertiaryColor
        else -> stillColors.sandLight
    }
    val deepLightColor = when {
        isOvertime -> stillColors.sandLight
        isPreparing -> stillColors.glassOutline
        else -> stillColors.sandDeep
    }

    var filamentFailed by remember { mutableStateOf(false) }

    if (isInspectionMode || filamentFailed) {
        ZenWheelPreviewFallback(
            mainLightColor = mainLightColor,
            skyBottom = stillColors.skyBottom,
            skyTop = stillColors.skyTop,
            glassOutline = stillColors.glassOutline,
            modifier = modifier.then(gestureModifier)
        )
        return
    }

    val awake = if (isInitialState) touchGlow.value else awakeAnimatable.value

    val currentInput = ZenWheelRenderInput(
        isRunning = isRunning,
        isInitialState = isInitialState,
        isOvertime = isOvertime,
        isPreparing = isPreparing,
        isInfiniteMode = isInfiniteMode,
        progress = animatedProgress,
        awake = awake,
        activeGlowBoost = activeGlowBoost,
        startWave = startWaveAnimatable.value,
        tiltX = tilt.x,
        tiltY = tilt.y,
        mainLightColor = mainLightColor,
        deepLightColor = deepLightColor,
        skyBottomColor = stillColors.skyBottom,
        skyTopColor = stillColors.skyTop,
        glassOutlineColor = stillColors.glassOutline
    )

    val isAnimating = !isRenderingPaused && (
        isRunning ||
            awakeAnimatable.isRunning ||
            startWaveAnimatable.isRunning ||
            touchGlow.isRunning ||
            touchGlow.value > 0.005f ||
            startWaveAnimatable.value > 0.005f
        )

    FilamentTextureHost(
        currentInput = currentInput,
        isAnimating = isAnimating,
        isRenderingPaused = isRenderingPaused,
        modifier = modifier.then(gestureModifier),
        createController = { ctx, textureView -> FilamentZenWheelController(ctx, textureView) },
        renderStaticFrame = { ctrl, input, frameNanos ->
            ctrl.updateAndRender(input.toRenderState(accumulatedSecRef[0], pulseSecRef[0]), frameNanos)
        },
        renderAnimatedFrame = { ctrl, input, deltaNanos, frameNanos ->
            if (deltaNanos > 0L && input.isRunning) {
                val deltaSec = (deltaNanos / 1_000_000_000f).coerceIn(0f, 0.25f)
                accumulatedSecRef[0] = (accumulatedSecRef[0] + deltaSec) % 60f
                pulseSecRef[0] = (pulseSecRef[0] + deltaSec) % 3600f
            }
            ctrl.updateAndRender(input.toRenderState(accumulatedSecRef[0], pulseSecRef[0]), frameNanos)
        },
        onFilamentFailed = { filamentFailed = true }
    )
}

private data class ZenWheelRenderInput(
    val isRunning: Boolean,
    val isInitialState: Boolean,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val isInfiniteMode: Boolean,
    val progress: Float,
    val awake: Float,
    val activeGlowBoost: Float,
    val startWave: Float,
    val tiltX: Float,
    val tiltY: Float,
    val mainLightColor: Color,
    val deepLightColor: Color,
    val skyBottomColor: Color,
    val skyTopColor: Color,
    val glassOutlineColor: Color
) {
    fun toRenderState(accumulatedSeconds: Float, pulseSeconds: Float): FilamentZenWheelRenderState {
        return FilamentZenWheelRenderState(
            isRunning = isRunning,
            isInitialState = isInitialState,
            isOvertime = isOvertime,
            isPreparing = isPreparing,
            isInfiniteMode = isInfiniteMode,
            progress = progress,
            awake = awake,
            activeGlowBoost = activeGlowBoost,
            startWave = startWave,
            accumulatedSeconds = accumulatedSeconds,
            pulseSeconds = pulseSeconds,
            tiltX = tiltX,
            tiltY = tiltY,
            mainLightColor = mainLightColor,
            deepLightColor = deepLightColor,
            skyBottomColor = skyBottomColor,
            skyTopColor = skyTopColor,
            glassOutlineColor = glassOutlineColor
        )
    }
}

/**
 * Fallback statico leggero usato esclusivamente in Android Studio Compose Preview o se Filament non è disponibile.
 */
@Composable
private fun ZenWheelPreviewFallback(
    mainLightColor: Color,
    skyBottom: Color,
    skyTop: Color,
    glassOutline: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val ringR = size.minDimension * 0.422f
        val pondR = ringR * 0.96f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(skyBottom.copy(alpha = 0.78f), skyTop.copy(alpha = 0.45f), Color.Transparent),
                center = center,
                radius = pondR
            ),
            radius = pondR,
            center = center
        )
        drawCircle(
            color = glassOutline.copy(alpha = 0.35f),
            radius = ringR,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
            color = mainLightColor.copy(alpha = 0.85f),
            radius = 5.dp.toPx(),
            center = center.copy(y = center.y - ringR)
        )
    }
}
