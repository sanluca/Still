package com.sanluca.still

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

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
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Leggerissima parallasse fisica 3D tramite accelerometro (nessun permesso, attivo solo in foreground col timer avviato)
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

    var controller by remember { mutableStateOf<FilamentEssentialController?>(null) }
    val timeSecRef = remember { FloatArray(1) }

    val currentInput = EssentialRenderInput(
        progress = progress.coerceIn(0f, 1f),
        isRunning = isRunning,
        isInitialState = isInitialState,
        isOvertime = isOvertime,
        isPreparing = isPreparing,
        isInfiniteMode = isInfiniteMode,
        tiltX = smoothedTiltX,
        tiltY = smoothedTiltY,
        trackColor = trackColor,
        accentColor = accentColor
    )
    val latestInputState = rememberUpdatedState(currentInput)

    // Risparmio batteria: il loop GPU a ~40 fps gira solo mentre il timer è attivo e non coperto da dialog
    val shouldAnimate = isRunning && !isRenderingPaused
    LaunchedEffect(controller, shouldAnimate) {
        val activeController = controller ?: return@LaunchedEffect
        if (!shouldAnimate) return@LaunchedEffect

        var lastFrameNanos = -1L
        while (true) {
            androidx.compose.runtime.withFrameNanos { frameNanos ->
                if (lastFrameNanos < 0L) {
                    lastFrameNanos = frameNanos
                    activeController.updateAndRender(
                        latestInputState.value.toRenderState(timeSecRef[0]),
                        frameNanos
                    )
                } else if (frameNanos - lastFrameNanos >= 25_000_000L) {
                    val deltaSec = ((frameNanos - lastFrameNanos).coerceAtMost(100_000_000L)).toFloat() / 1_000_000_000f
                    timeSecRef[0] = (timeSecRef[0] + deltaSec) % 3600f
                    lastFrameNanos = frameNanos
                    activeController.updateAndRender(
                        latestInputState.value.toRenderState(timeSecRef[0]),
                        frameNanos
                    )
                }
            }
        }
    }

    // Ridisegna un singolo frame pulito quando cambia lo stato statico (pausa, cambio tema, -1m/+1m, reset)
    LaunchedEffect(controller, currentInput, shouldAnimate, isRenderingPaused) {
        val activeController = controller ?: return@LaunchedEffect
        if (!shouldAnimate && !isRenderingPaused) {
            activeController.updateAndRender(
                currentInput.toRenderState(timeSecRef[0]),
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

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    isClickable = false
                    isFocusable = false
                    try {
                        val created = FilamentEssentialController(ctx, this)
                        controller = created
                        created.updateAndRender(
                            latestInputState.value.toRenderState(timeSecRef[0]),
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
