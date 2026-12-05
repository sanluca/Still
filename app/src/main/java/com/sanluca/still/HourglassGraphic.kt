package com.sanluca.still

import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sanluca.still.ui.theme.LocalStillColors
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

@Composable
internal fun AutumnHourglassGraphic(
    topSandFraction: Float,
    isFlowing: Boolean,
    isOvertime: Boolean,
    isPreparing: Boolean,
    modifier: Modifier = Modifier,
    isInitialState: Boolean = false,
    isRenderingPaused: Boolean = false,
    onFlipToStart: (() -> Unit)? = null
) {
    val stillColors = LocalStillColors.current
    val isInspectionMode = LocalInspectionMode.current

    // 1A. Inerzia fisica: anima le variazioni improvvise di progress (es. -1m / +1m) con molla morbida
    val targetTopSand = topSandFraction.coerceIn(0f, 1f)
    val animatedTopSand by animateFloatAsState(
        targetValue = targetTopSand,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "hourglass_sand_inertia"
    )

    // 2. Pool pre-allocato (FloatArray) di 40 granelli indipendenti (zero allocazioni nel loop di rendering)
    // Struttura per granello (8 float ciascuno = 320 float totali):
    // [0] progress: < 0f inattivo, 0f..1f caduta in aria, 1f..1.35f scivolamento lungo il pendio del cono
    // [1] fallDuration: durata di caduta tra 1.05s e 1.55s
    // [2] neckOffsetNorm: piccolo offset orizzontale iniziale nel collo (-1f..+1f)
    // [3] fanDirectionNorm: apertura a ventaglio/cono verso l'esterno (-1f..+1f)
    // [4] swayPhase: fase individuale dell'oscillazione sinusoidale (corrente d'aria)
    // [5] swayFreq: frequenza individuale dell'oscillazione sinusoidale
    // [6] radiusNorm: raggio individuale tra 1.0 e 2.2
    // [7] baseAlpha: opacità / luminosità individuale
    val grainCount = FilamentHourglassController.GRAIN_COUNT
    val stride = FilamentHourglassController.GRAIN_STRIDE
    val grainPool = remember {
        FloatArray(grainCount * stride).apply {
            for (i in 0 until grainCount) {
                val b = i * stride
                val h1 = ((i * 73 + 19) % 100) / 100f
                val h2 = ((i * 41 + 53) % 100) / 100f
                val h3 = ((i * 89 + 11) % 100) / 100f
                val h4 = ((i * 31 + 67) % 100) / 100f
                this[b + 0] = -1f
                this[b + 1] = 2.15f + h1 * 1.05f // caduta lenta e ipnotica (2.15s .. 3.20s)
                this[b + 2] = (h2 - 0.5f) * 1.9f
                val side = if (i % 2 == 0) 1f else -1f
                this[b + 3] = side * (0.18f + h3 * 0.82f)
                this[b + 4] = h4 * 6.2831855f
                this[b + 5] = 1.2f + h1 * 1.5f
                this[b + 6] = 1.0f + h2 * 1.2f
                this[b + 7] = 0.56f + h3 * 0.42f
            }
        }
    }

    // 3. Animazione di capovolgimento a 180° all'avvio (da stato a riposo con sabbia sul fondo)
    val flipAnimatable = remember { Animatable(0f) }
    var wasInitialState by remember { mutableStateOf(isInitialState) }
    val dragAngle = remember { Animatable(0f) }

    LaunchedEffect(isInitialState) {
        if (wasInitialState && !isInitialState) {
            launch {
                dragAngle.animateTo(0f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
            }
            flipAnimatable.animateTo(180f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
            wasInitialState = false
            flipAnimatable.snapTo(0f)
        } else {
            flipAnimatable.snapTo(0f)
            wasInitialState = isInitialState
            if (isInitialState) {
                for (i in 0 until grainCount) {
                    grainPool[i * stride] = -1f
                }
            }
        }
    }

    // Il rivolo di sabbia resta sospeso mentre la clessidra si sta capovolgendo
    val isFlipSuspended by remember(isInitialState) {
        derivedStateOf {
            (wasInitialState && !isInitialState) || flipAnimatable.value in 1f..179f
        }
    }
    val effectiveFlowing = isFlowing && !isPreparing && !isFlipSuspended
    var hasGrainsInFlight by remember { mutableStateOf(false) }

    // 4. Gesto manuale per girare la clessidra quando è a riposo
    val currentOnFlipToStart by rememberUpdatedState(onFlipToStart)
    val dragScope = rememberCoroutineScope()
    val gestureModifier = if (isInitialState && onFlipToStart != null) {
        Modifier.pointerInput(Unit) {
            val thresholdPx = 40.dp.toPx()
            val maxTiltDeg = 35f
            var total = Offset.Zero
            var completed = false
            detectDragGestures(
                onDragStart = {
                    total = Offset.Zero
                    completed = false
                },
                onDragEnd = {
                    if (!completed) {
                        dragScope.launch {
                            dragAngle.animateTo(
                                0f,
                                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
                            )
                        }
                    }
                },
                onDragCancel = {
                    if (!completed) {
                        dragScope.launch {
                            dragAngle.animateTo(
                                0f,
                                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
                            )
                        }
                    }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    if (!completed) {
                        total += dragAmount
                        val distance = total.getDistance()
                        val direction = if (abs(total.x) >= abs(total.y)) sign(total.x) else -sign(total.y)
                        val progressToThreshold = (distance / thresholdPx).coerceIn(0f, 1f)
                        val tilt = direction * progressToThreshold * maxTiltDeg
                        dragScope.launch { dragAngle.snapTo(tilt) }
                        if (distance >= thresholdPx) {
                            completed = true
                            dragScope.launch {
                                dragAngle.animateTo(
                                    0f,
                                    spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
                                )
                            }
                            currentOnFlipToStart?.invoke()
                        }
                    }
                }
            )
        }
    } else {
        Modifier
    }

    var filamentFailed by remember { mutableStateOf(false) }

    if (isInspectionMode || filamentFailed) {
        HourglassPreviewFallback(
            topSandFraction = if (isInitialState) 0f else animatedTopSand,
            isOvertime = isOvertime,
            woodColor = stillColors.woodFrame,
            sandLight = stillColors.sandLight,
            sandDeep = stillColors.sandDeep,
            overtimeColor = stillColors.overtime,
            glassOutline = stillColors.glassOutline,
            modifier = modifier.then(gestureModifier)
        )
        return
    }

    var controller by remember { mutableStateOf<FilamentHourglassController?>(null) }
    val tickTimeRef = remember { FloatArray(1) }

    val flipValue = flipAnimatable.value
    val flipActive = (wasInitialState && !isInitialState) || flipValue > 0f

    // Snapshot immutabile con value-equality per propagare in modo deterministico ogni stato nel loop 3D
    val currentInput = HourglassRenderInput(
        topSandFraction = animatedTopSand,
        effectiveFlowing = effectiveFlowing,
        hasGrainsInFlight = hasGrainsInFlight,
        isOvertime = isOvertime,
        isPreparing = isPreparing,
        isInitialState = isInitialState,
        flipValue = flipValue,
        flipActive = flipActive,
        dragAngleDeg = dragAngle.value,
        sandLightColor = stillColors.sandLight,
        sandDeepColor = stillColors.sandDeep,
        overtimeColor = stillColors.overtime,
        woodColor = stillColors.woodFrame,
        glassAccentColor = stillColors.glassOutline
    )
    val latestInputState = rememberUpdatedState(currentInput)

    // Risparmio batteria: il loop GPU a ~40 fps gira solo quando scorre sabbia/animazioni e non è coperto da dialog
    val isAnimating = !isRenderingPaused && (
        effectiveFlowing ||
            hasGrainsInFlight ||
            flipAnimatable.isRunning ||
            flipActive ||
            dragAngle.isRunning ||
            abs(dragAngle.value) > 0.05f
        )

    LaunchedEffect(controller, isAnimating) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isAnimating) return@LaunchedEffect

        var lastFrameNanos = -1L
        var spawnAccumulator = 0f
        var nextSpawnIndex = 0

        while (true) {
            androidx.compose.runtime.withFrameNanos { frameNanos ->
                val input = latestInputState.value
                if (lastFrameNanos < 0L) {
                    lastFrameNanos = frameNanos
                    activeController.updateAndRender(
                        input.toRenderState(tickTimeRef[0], hasGrainsInFlight),
                        grainPool,
                        frameNanos
                    )
                } else if (frameNanos - lastFrameNanos >= 25_000_000L) {
                    val dt = ((frameNanos - lastFrameNanos).coerceAtMost(100_000_000L)).toFloat() / 1_000_000_000f
                    lastFrameNanos = frameNanos

                    // Emette nuovi granelli lenti e ben spaziati; in pausa lascia esaurire quelli in volo
                    if (input.effectiveFlowing) {
                        spawnAccumulator += dt * 12.5f
                        while (spawnAccumulator >= 1f) {
                            spawnAccumulator -= 1f
                            for (attempt in 0 until grainCount) {
                                val candidate = (nextSpawnIndex + attempt) % grainCount
                                val base = candidate * stride
                                if (grainPool[base] < 0f) {
                                    grainPool[base] = 0f
                                    nextSpawnIndex = (candidate + 1) % grainCount
                                    break
                                }
                            }
                        }
                    }

                    var anyActive = false
                    for (i in 0 until grainCount) {
                        val base = i * stride
                        val p = grainPool[base]
                        if (p >= 0f) {
                            val fallDur = grainPool[base + 1]
                            val nextP = if (p < 1f) {
                                p + dt / fallDur
                            } else {
                                // Fase di scivolamento dolce lungo il pendio del cono inferiore (~0.54s)
                                p + dt * 0.65f
                            }
                            if (nextP >= 1.35f) {
                                grainPool[base] = -1f
                            } else {
                                grainPool[base] = nextP
                                anyActive = true
                            }
                        }
                    }

                    if (hasGrainsInFlight != anyActive) {
                        hasGrainsInFlight = anyActive
                    }
                    tickTimeRef[0] = (tickTimeRef[0] + dt) % 3600f

                    activeController.updateAndRender(
                        input.toRenderState(tickTimeRef[0], anyActive),
                        grainPool,
                        frameNanos
                    )
                }
            }
        }
    }

    // Ridisegna un frame pulito quando cambia lo stato statico (es. pausa, inerzia -1m/+1m, cambio tema o reset)
    LaunchedEffect(controller, currentInput, isAnimating, isRenderingPaused) {
        val activeController = controller ?: return@LaunchedEffect
        if (!isAnimating && !isRenderingPaused) {
            activeController.updateAndRender(
                currentInput.toRenderState(tickTimeRef[0], hasGrainsInFlight),
                grainPool,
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
                        val created = FilamentHourglassController(ctx, this)
                        controller = created
                        created.updateAndRender(
                            latestInputState.value.toRenderState(tickTimeRef[0], hasGrainsInFlight),
                            grainPool,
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

private data class HourglassRenderInput(
    val topSandFraction: Float,
    val effectiveFlowing: Boolean,
    val hasGrainsInFlight: Boolean,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val isInitialState: Boolean,
    val flipValue: Float,
    val flipActive: Boolean,
    val dragAngleDeg: Float,
    val sandLightColor: Color,
    val sandDeepColor: Color,
    val overtimeColor: Color,
    val woodColor: Color,
    val glassAccentColor: Color
) {
    fun toRenderState(tickTimeSec: Float, grainsInFlight: Boolean): FilamentHourglassRenderState {
        return FilamentHourglassRenderState(
            topSandFraction = topSandFraction,
            isFlowing = effectiveFlowing,
            hasGrainsInFlight = grainsInFlight,
            isOvertime = isOvertime,
            isPreparing = isPreparing,
            isInitialState = isInitialState,
            flipValue = flipValue,
            flipActive = flipActive,
            dragAngleDeg = dragAngleDeg,
            tickTimeSec = tickTimeSec,
            sandLightColor = sandLightColor,
            sandDeepColor = sandDeepColor,
            overtimeColor = overtimeColor,
            woodColor = woodColor,
            glassAccentColor = glassAccentColor
        )
    }
}

/**
 * Fallback statico leggero usato esclusivamente in Android Studio Compose Preview o se Filament non è disponibile.
 */
@Composable
private fun HourglassPreviewFallback(
    topSandFraction: Float,
    isOvertime: Boolean,
    woodColor: Color,
    sandLight: Color,
    sandDeep: Color,
    overtimeColor: Color,
    glassOutline: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val midY = h * 0.5f
        val capH = 12.dp.toPx()
        val neckHalf = 4.dp.toPx()
        val sandColor = if (isOvertime) overtimeColor else sandLight

        val bulbPath = Path().apply {
            moveTo(w * 0.18f, capH)
            lineTo(w * 0.82f, capH)
            cubicTo(w * 0.86f, h * 0.28f, w * 0.82f, h * 0.42f, cx + neckHalf, midY)
            cubicTo(w * 0.82f, h * 0.58f, w * 0.86f, h * 0.72f, w * 0.82f, h - capH)
            lineTo(w * 0.18f, h - capH)
            cubicTo(w * 0.14f, h * 0.72f, w * 0.18f, h * 0.58f, cx - neckHalf, midY)
            cubicTo(w * 0.18f, h * 0.42f, w * 0.14f, h * 0.28f, w * 0.18f, capH)
            close()
        }

        drawPath(
            path = bulbPath,
            brush = Brush.verticalGradient(listOf(sandColor.copy(alpha = 0.22f), sandDeep.copy(alpha = 0.28f)))
        )
        drawPath(
            path = bulbPath,
            color = glassOutline.copy(alpha = 0.75f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )

        val bottomFrac = (1f - topSandFraction).coerceIn(0f, 1f)
        if (bottomFrac > 0.02f) {
            drawOval(
                color = sandColor,
                topLeft = Offset(w * 0.24f, h - capH - h * 0.26f * bottomFrac),
                size = Size(w * 0.52f, h * 0.24f * bottomFrac)
            )
        }

        drawRoundRect(
            color = woodColor,
            topLeft = Offset(w * 0.08f, 2.dp.toPx()),
            size = Size(w * 0.84f, capH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
        drawRoundRect(
            color = woodColor,
            topLeft = Offset(w * 0.08f, h - capH - 2.dp.toPx()),
            size = Size(w * 0.84f, capH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
    }
}
