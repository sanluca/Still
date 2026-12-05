package com.sanluca.still

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

    // Leggerissima parallasse fisica 3D tramite accelerometro (nessun permesso, attiva solo in foreground col timer avviato)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var smoothedTiltX by remember { mutableFloatStateOf(0f) }
    var smoothedTiltY by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, lifecycleOwner, isRunning, isInspectionMode) {
        if (isInspectionMode || !isRunning) {
            smoothedTiltX = 0f
            smoothedTiltY = 0f
            onDispose { }
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            var isRegistered = false

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val normX = (event.values[0] / 9.81f).coerceIn(-0.85f, 0.85f)
                    val normY = ((event.values[1] - 5.0f) / 9.81f).coerceIn(-0.85f, 0.85f)
                    smoothedTiltX += (normX - smoothedTiltX) * 0.12f
                    smoothedTiltY += (normY - smoothedTiltY) * 0.12f
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            fun registerIfPossible() {
                if (!isRegistered && sensorManager != null && accelSensor != null) {
                    isRegistered = sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
                }
            }

            fun unregisterIfNeeded() {
                if (isRegistered && sensorManager != null) {
                    sensorManager.unregisterListener(listener)
                    isRegistered = false
                }
            }

            val lifecycleObserver = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> registerIfPossible()
                    Lifecycle.Event.ON_PAUSE -> unregisterIfNeeded()
                    else -> Unit
                }
            }

            lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                registerIfPossible()
            }

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                unregisterIfNeeded()
            }
        }
    }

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

    var controller by remember { mutableStateOf<FilamentZenWheelController?>(null) }

    val awake = if (isInitialState) touchGlow.value else awakeAnimatable.value

    // Snapshot immutabile con value-equality per propagare in modo deterministico ogni stato nel loop 3D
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
        tiltX = smoothedTiltX,
        tiltY = smoothedTiltY,
        mainLightColor = mainLightColor,
        deepLightColor = deepLightColor,
        skyBottomColor = stillColors.skyBottom,
        skyTopColor = stillColors.skyTop,
        glassOutlineColor = stillColors.glassOutline
    )
    val latestInputState = rememberUpdatedState(currentInput)

    // Risparmio batteria: il loop GPU a ~40 fps gira solo mentre il timer scorre/animazioni attive e non è coperto da dialog
    val isAnimating = !isRenderingPaused && (
        isRunning ||
            awakeAnimatable.isRunning ||
            startWaveAnimatable.isRunning ||
            touchGlow.isRunning ||
            touchGlow.value > 0.005f ||
            startWaveAnimatable.value > 0.005f
        )

    LaunchedEffect(controller, isAnimating) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isAnimating) return@LaunchedEffect

        var lastFrameNanos = -1L
        while (true) {
            androidx.compose.runtime.withFrameNanos { frameNanos ->
                val input = latestInputState.value
                if (lastFrameNanos < 0L) {
                    lastFrameNanos = frameNanos
                    activeController.updateAndRender(
                        input.toRenderState(accumulatedSecRef[0], pulseSecRef[0]),
                        frameNanos
                    )
                } else if (frameNanos - lastFrameNanos >= 25_000_000L) {
                    val deltaSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.25f)
                    lastFrameNanos = frameNanos
                    if (input.isRunning) {
                        accumulatedSecRef[0] = (accumulatedSecRef[0] + deltaSec) % 60f
                        pulseSecRef[0] = (pulseSecRef[0] + deltaSec) % 3600f
                    }
                    activeController.updateAndRender(
                        input.toRenderState(accumulatedSecRef[0], pulseSecRef[0]),
                        frameNanos
                    )
                }
            }
        }
    }

    // Ridisegna un frame pulito quando cambia lo stato statico (pausa, cambio tema, -1m/+1m, reset)
    LaunchedEffect(controller, currentInput, isAnimating, isRenderingPaused) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isAnimating && !isRenderingPaused) {
            activeController.updateAndRender(
                currentInput.toRenderState(accumulatedSecRef[0], pulseSecRef[0]),
                System.nanoTime()
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller?.destroy()
            controller = null
        }
    }

    Box(modifier = modifier.then(gestureModifier)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    isClickable = false
                    isFocusable = false
                    try {
                        val created = FilamentZenWheelController(ctx, this)
                        controller = created
                        created.updateAndRender(
                            latestInputState.value.toRenderState(accumulatedSecRef[0], pulseSecRef[0]),
                            System.nanoTime()
                        )
                    } catch (_: Throwable) {
                        filamentFailed = true
                    }
                }
            },
            onRelease = {
                controller?.destroy()
                controller = null
            }
        )
    }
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
