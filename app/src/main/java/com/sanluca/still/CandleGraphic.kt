package com.sanluca.still

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import kotlin.math.sin

@Composable
internal fun CandleTimerGraphic(
    waxFraction: Float,
    isRunning: Boolean,
    isOvertime: Boolean,
    isPreparing: Boolean,
    modifier: Modifier = Modifier,
    isInitialState: Boolean = false,
    isRenderingPaused: Boolean = false,
    onLightToStart: (() -> Unit)? = null
) {
    val stillColors = LocalStillColors.current
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val isInspectionMode = LocalInspectionMode.current

    // Accensione della candela: a riposo (isInitialState) è spenta; quando il timer parte (o si scorre verso l'alto) la fiamma nasce.
    // Allo spegnimento (da accesa -> spenta) si attiva una brace residua + un pennacchio di fumo volumetrico per ~3.8s.
    val litAnimatable = remember { Animatable(if (isInitialState) 0f else 1f) }
    val smokeProgress = remember { Animatable(1f) }
    var wasInitialState by remember { mutableStateOf(isInitialState) }
    val dragSpark = remember { Animatable(0f) }

    LaunchedEffect(isInitialState) {
        if (wasInitialState && !isInitialState) {
            smokeProgress.snapTo(1f)
            launch {
                dragSpark.animateTo(0f, tween(durationMillis = 450, easing = FastOutSlowInEasing))
            }
            litAnimatable.animateTo(1f, tween(durationMillis = 550, easing = FastOutSlowInEasing))
            wasInitialState = false
        } else if (!wasInitialState && isInitialState) {
            wasInitialState = true
            dragSpark.snapTo(0f)
            launch {
                litAnimatable.animateTo(0f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
            }
            smokeProgress.snapTo(0f)
            smokeProgress.animateTo(1f, tween(durationMillis = 3800, easing = LinearEasing))
        } else {
            val target = if (isInitialState) 0f else 1f
            litAnimatable.snapTo(target)
            dragSpark.snapTo(0f)
            smokeProgress.snapTo(1f)
            wasInitialState = isInitialState
        }
    }

    // Gesto verso l'alto per accendere la candela quando è a riposo
    val currentOnLightToStart by rememberUpdatedState(onLightToStart)
    val dragScope = rememberCoroutineScope()
    val gestureModifier = if (isInitialState && onLightToStart != null) {
        Modifier.pointerInput(Unit) {
            val thresholdPx = 40.dp.toPx()
            var upwardDy = 0f
            var completed = false
            detectDragGestures(
                onDragStart = {
                    upwardDy = 0f
                    completed = false
                },
                onDragEnd = {
                    if (!completed) {
                        dragScope.launch {
                            dragSpark.animateTo(
                                0f,
                                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
                            )
                        }
                    }
                },
                onDragCancel = {
                    if (!completed) {
                        dragScope.launch {
                            dragSpark.animateTo(
                                0f,
                                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
                            )
                        }
                    }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    if (!completed) {
                        upwardDy = (upwardDy - dragAmount.y).coerceAtLeast(0f)
                        val progressToThreshold = (upwardDy / thresholdPx).coerceIn(0f, 1f)
                        dragScope.launch { dragSpark.snapTo(progressToThreshold * 0.45f) }
                        if (upwardDy >= thresholdPx) {
                            completed = true
                            currentOnLightToStart?.invoke()
                        }
                    }
                }
            )
        }
    } else {
        Modifier
    }

    // Micro-inclinazione fisica della fiamma tramite accelerometro (nessun permesso richiesto, attivo solo in foreground con timer avviato)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var smoothedTiltX by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, lifecycleOwner, isRunning, isInspectionMode) {
        if (isInspectionMode || !isRunning) {
            smoothedTiltX = 0f
            onDispose { }
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            var isRegistered = false

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val normTilt = (event.values[0] / 9.81f).coerceIn(-0.85f, 0.85f)
                    smoothedTiltX += (normTilt - smoothedTiltX) * 0.14f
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

    // Colori dinamici della fiamma in base al tema e allo stato (vira verso overtime in Overtime)
    val flameOuterColor = when {
        isOvertime -> stillColors.overtime
        isPreparing -> tertiaryColor
        else -> stillColors.sandDeep
    }
    val flameMidColor = when {
        isOvertime -> stillColors.sandLight
        isPreparing -> stillColors.glassOutline
        else -> stillColors.sandLight
    }

    val motionIntensity = when {
        !isRunning -> 0.18f
        isPreparing -> 0.45f
        else -> 1.0f
    }

    var filamentFailed by remember { mutableStateOf(false) }

    if (isInspectionMode || filamentFailed) {
        CandlePreviewFallback(
            waxFraction = waxFraction,
            isInitialState = isInitialState,
            flameOuterColor = flameOuterColor,
            flameMidColor = flameMidColor,
            modifier = modifier.then(gestureModifier)
        )
        return
    }

    var controller by remember { mutableStateOf<FilamentCandleController?>(null) }
    val flameTimeRef = remember { FloatArray(1) }

    // Transizione morbida dell'altezza della cera (scivola dolcemente ogni secondo e su -1m / +1m)
    val targetWax = if (isOvertime) 0.10f else waxFraction.coerceIn(0.10f, 1f)
    val animatedWaxFraction by androidx.compose.animation.core.animateFloatAsState(
        targetValue = targetWax,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "candle_wax_fraction"
    )

    val litFactor = if (isInitialState) maxOf(dragSpark.value, litAnimatable.value) else litAnimatable.value

    // Snapshot immutabile con value-equality (evita la memorizzazione stantia di function reference in rememberUpdatedState)
    val currentInput = CandleRenderInput(
        waxFraction = animatedWaxFraction,
        litFactor = litFactor,
        tiltX = smoothedTiltX,
        motionIntensity = motionIntensity,
        smokeProgress = smokeProgress.value,
        isOvertime = isOvertime,
        isPreparing = isPreparing,
        flameOuterColor = flameOuterColor,
        flameMidColor = flameMidColor,
        woodColor = stillColors.woodFrame,
        glassAccentColor = stillColors.glassOutline
    )
    val latestInputState = rememberUpdatedState(currentInput)

    // Risparmio batteria: il loop GPU a ~40 fps gira solo quando il timer è attivo/animato e non coperto da dialog
    val isAnimating = !isRenderingPaused && (
        isRunning ||
            litAnimatable.isRunning ||
            smokeProgress.isRunning ||
            dragSpark.isRunning ||
            dragSpark.value > 0.005f ||
            (smokeProgress.value in 0.002f..0.998f)
        )

    LaunchedEffect(controller, isAnimating) {
        val activeController = controller ?: return@LaunchedEffect
        if (isAnimating) {
            var lastFrameNanos = -1L
            while (true) {
                androidx.compose.runtime.withFrameNanos { frameNanos ->
                    if (lastFrameNanos < 0L) {
                        lastFrameNanos = frameNanos
                        activeController.updateAndRender(
                            latestInputState.value.toRenderState(flameTimeRef[0]),
                            frameNanos
                        )
                    } else if (frameNanos - lastFrameNanos >= 25_000_000L) {
                        val deltaSec = ((frameNanos - lastFrameNanos).coerceAtLeast(0L)).toDouble() / 1_000_000_000.0
                        flameTimeRef[0] = (flameTimeRef[0] + deltaSec.toFloat()) % 3600f
                        lastFrameNanos = frameNanos
                        activeController.updateAndRender(
                            latestInputState.value.toRenderState(flameTimeRef[0]),
                            frameNanos
                        )
                    }
                }
            }
        }
    }

    // Ridisegna un singolo frame pulito quando cambia lo stato statico (es. candela spenta, pausa, cambio tema o tempo)
    LaunchedEffect(controller, currentInput, isAnimating, isRenderingPaused) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isAnimating && !isRenderingPaused) {
            activeController.updateAndRender(
                currentInput.toRenderState(flameTimeRef[0]),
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
                        val created = FilamentCandleController(ctx, this)
                        controller = created
                        created.updateAndRender(
                            latestInputState.value.toRenderState(flameTimeRef[0]),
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

private data class CandleRenderInput(
    val waxFraction: Float,
    val litFactor: Float,
    val tiltX: Float,
    val motionIntensity: Float,
    val smokeProgress: Float,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val flameOuterColor: Color,
    val flameMidColor: Color,
    val woodColor: Color,
    val glassAccentColor: Color
) {
    fun toRenderState(currentTimeSec: Float): FilamentCandleRenderState {
        val t = currentTimeSec * 2.2f
        val swayWave = sin(t) * 0.60f +
            sin(t * 2.37f) * 0.25f +
            sin(t * 4.13f) * 0.15f
        val stretchWave = sin(t * 1.73f + 0.4f) * 0.60f +
            sin(t * 3.19f) * 0.25f +
            sin(t * 5.07f) * 0.15f

        return FilamentCandleRenderState(
            waxFraction = waxFraction,
            litFactor = litFactor,
            flameTimeSec = currentTimeSec,
            swayWave = swayWave,
            stretchWave = stretchWave,
            tiltX = tiltX,
            motionIntensity = motionIntensity,
            smokeProgress = smokeProgress,
            isOvertime = isOvertime,
            isPreparing = isPreparing,
            flameOuterColor = flameOuterColor,
            flameMidColor = flameMidColor,
            woodColor = woodColor,
            glassAccentColor = glassAccentColor
        )
    }
}

/**
 * Fallback statico leggero usato esclusivamente in Android Studio Compose Preview o se Filament non è disponibile.
 */
@Composable
private fun CandlePreviewFallback(
    waxFraction: Float,
    isInitialState: Boolean,
    flameOuterColor: Color,
    flameMidColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val candleW = w * 0.34f
        val topY = h * (0.72f - 0.36f * waxFraction.coerceIn(0.1f, 1f))
        val bottomY = h * 0.87f

        val brassDark = Color(0xFF7B5D2B)
        val brassMid = Color(0xFFC5A059)
        val brassLight = Color(0xFFE5CA86)

        // Manico ad anello laterale della bugia in ottone spazzolato
        drawCircle(
            color = brassMid,
            radius = w * 0.085f,
            center = Offset(cx + w * 0.305f, bottomY - h * 0.005f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.028f)
        )
        // Bacinella concava della bugia
        drawOval(
            brush = Brush.horizontalGradient(
                colors = listOf(brassDark, brassLight, brassMid, brassDark),
                startX = cx - w * 0.30f,
                endX = cx + w * 0.30f
            ),
            topLeft = Offset(cx - w * 0.30f, bottomY - h * 0.025f),
            size = Size(w * 0.60f, h * 0.068f)
        )
        // Fusto cera
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFFE5D5B5), Color(0xFFF3EAD8), Color(0xFFB8A27E)),
                startX = cx - candleW / 2f,
                endX = cx + candleW / 2f
            ),
            topLeft = Offset(cx - candleW / 2f, topY),
            size = Size(candleW, (bottomY - topY).coerceAtLeast(1f))
        )
        // Boccola bassa in ottone attorno alla base della candela
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(brassDark, brassLight, brassMid, brassDark),
                startX = cx - candleW * 0.56f,
                endX = cx + candleW * 0.56f
            ),
            topLeft = Offset(cx - candleW * 0.56f, bottomY - h * 0.045f),
            size = Size(candleW * 1.12f, h * 0.045f)
        )
        if (!isInitialState) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, flameMidColor, flameOuterColor, Color.Transparent),
                    center = Offset(cx, topY - h * 0.08f),
                    radius = h * 0.14f
                ),
                radius = h * 0.14f,
                center = Offset(cx, topY - h * 0.08f)
            )
        }
    }
}
