package com.sanluca.still

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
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

    val tickTimeRef = remember { FloatArray(1) }
    val spawnState = remember { FloatArray(1) }
    val nextSpawnIndexRef = remember { IntArray(1) }

    val flipValue = flipAnimatable.value
    val flipActive = (wasInitialState && !isInitialState) || flipValue > 0f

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

    val isAnimating = !isRenderingPaused && (
        effectiveFlowing ||
            hasGrainsInFlight ||
            flipAnimatable.isRunning ||
            flipActive ||
            dragAngle.isRunning ||
            abs(dragAngle.value) > 0.05f
        )

    FilamentTextureHost(
        currentInput = currentInput,
        isAnimating = isAnimating,
        isRenderingPaused = isRenderingPaused,
        modifier = modifier.then(gestureModifier),
        createController = { ctx, textureView -> FilamentHourglassController(ctx, textureView) },
        renderStaticFrame = { ctrl, input, frameNanos ->
            ctrl.updateAndRender(
                input.toRenderState(tickTimeRef[0], hasGrainsInFlight),
                grainPool,
                frameNanos
            )
        },
        renderAnimatedFrame = { ctrl, input, deltaNanos, frameNanos ->
            if (deltaNanos == 0L) {
                spawnState[0] = 0f
                nextSpawnIndexRef[0] = 0
                ctrl.updateAndRender(
                    input.toRenderState(tickTimeRef[0], hasGrainsInFlight),
                    grainPool,
                    frameNanos
                )
            } else {
                val dt = deltaNanos.coerceAtMost(100_000_000L).toFloat() / 1_000_000_000f

                if (input.effectiveFlowing) {
                    spawnState[0] += dt * 12.5f
                    while (spawnState[0] >= 1f) {
                        spawnState[0] -= 1f
                        for (attempt in 0 until grainCount) {
                            val candidate = (nextSpawnIndexRef[0] + attempt) % grainCount
                            val base = candidate * stride
                            if (grainPool[base] < 0f) {
                                grainPool[base] = 0f
                                nextSpawnIndexRef[0] = (candidate + 1) % grainCount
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

                ctrl.updateAndRender(
                    input.toRenderState(tickTimeRef[0], anyActive),
                    grainPool,
                    frameNanos
                )
            }
        },
        onFilamentFailed = { filamentFailed = true }
    )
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
 * Fallback statico leggero solo vetro usato esclusivamente in Android Studio Compose Preview o se Filament non è disponibile.
 */
@Suppress("UNUSED_PARAMETER")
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
        val midY = h * 0.50f
        val topY = h * 0.09f
        val botY = h * 0.90f
        val bulbSpan = botY - midY
        val flatHalf = w * 0.16f
        val bellyHalf = w * 0.34f
        val neckHalf = (w * 0.036f).coerceAtLeast(3.dp.toPx())

        val sandPrimary = if (isOvertime) overtimeColor else sandLight
        val sandSecondary = if (isOvertime) sandLight else sandDeep
        val glassRim = if (isOvertime) overtimeColor else glassOutline
        val topFrac = topSandFraction.coerceIn(0f, 1f)
        val bottomFrac = if (isOvertime) 1f else (1f - topFrac).coerceIn(0f, 1f)

        // 1. Ombra morbida di appoggio sotto la base in vetro
        val shadowRx = w * 0.33f
        val shadowRy = h * 0.045f
        drawOval(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.Black.copy(alpha = 0.38f),
                    0.55f to glassRim.copy(alpha = 0.10f),
                    1.0f to Color.Transparent
                ),
                center = Offset(cx, botY + shadowRy * 0.35f),
                radius = shadowRx
            ),
            topLeft = Offset(cx - shadowRx, botY - shadowRy * 0.65f),
            size = Size(shadowRx * 2f, shadowRy * 2f)
        )

        // 2. Silhouette monolitica chiusa in vetro soffiato (calotte leggermente appiattite con raccordi morbidi)
        val bulbPath = Path().apply {
            moveTo(cx - flatHalf, topY)
            lineTo(cx + flatHalf, topY)
            cubicTo(cx + bellyHalf, topY, cx + bellyHalf, topY + bulbSpan * 0.28f, cx + bellyHalf, topY + bulbSpan * 0.42f)
            cubicTo(cx + bellyHalf, midY - bulbSpan * 0.22f, cx + neckHalf * 1.4f, midY - bulbSpan * 0.08f, cx + neckHalf, midY)
            cubicTo(cx + neckHalf * 1.4f, midY + bulbSpan * 0.08f, cx + bellyHalf, midY + bulbSpan * 0.22f, cx + bellyHalf, botY - bulbSpan * 0.42f)
            cubicTo(cx + bellyHalf, botY - bulbSpan * 0.28f, cx + bellyHalf, botY, cx + flatHalf, botY)
            lineTo(cx - flatHalf, botY)
            cubicTo(cx - bellyHalf, botY, cx - bellyHalf, botY - bulbSpan * 0.28f, cx - bellyHalf, botY - bulbSpan * 0.42f)
            cubicTo(cx - bellyHalf, midY + bulbSpan * 0.22f, cx - neckHalf * 1.4f, midY + bulbSpan * 0.08f, cx - neckHalf, midY)
            cubicTo(cx - neckHalf * 1.4f, midY - bulbSpan * 0.08f, cx - bellyHalf, midY - bulbSpan * 0.22f, cx - bellyHalf, topY + bulbSpan * 0.42f)
            cubicTo(cx - bellyHalf, topY + bulbSpan * 0.28f, cx - bellyHalf, topY, cx - flatHalf, topY)
            close()
        }

        // 3. Interno vetro + sabbia superiore e inferiore clippati esattamente dentro l'ampolla
        clipPath(bulbPath) {
            drawPath(
                path = bulbPath,
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to glassRim.copy(alpha = 0.16f),
                        0.28f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to glassRim.copy(alpha = 0.14f)
                    )
                )
            )

            if (topFrac > 0.02f) {
                val upperHeight = bulbSpan * (0.12f + 0.68f * topFrac)
                val sandTopY = (midY - upperHeight).coerceAtLeast(topY + bulbSpan * 0.16f)
                val funnelDip = bulbSpan * 0.055f * topFrac
                val upperSandPath = Path().apply {
                    moveTo(cx - bellyHalf, sandTopY)
                    quadraticTo(cx, sandTopY + funnelDip, cx + bellyHalf, sandTopY)
                    lineTo(cx + bellyHalf, midY)
                    lineTo(cx - bellyHalf, midY)
                    close()
                }
                drawPath(
                    path = upperSandPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(sandPrimary, sandSecondary),
                        startY = sandTopY,
                        endY = midY
                    )
                )
            }

            if (bottomFrac > 0.02f) {
                val sideY = botY - bulbSpan * (0.58f * bottomFrac)
                val peakY = (sideY - bulbSpan * (0.20f * bottomFrac)).coerceAtLeast(midY + bulbSpan * 0.10f)
                val lowerSandPath = Path().apply {
                    moveTo(cx - bellyHalf, botY)
                    lineTo(cx - bellyHalf, sideY)
                    quadraticTo(cx, peakY, cx + bellyHalf, sideY)
                    lineTo(cx + bellyHalf, botY)
                    close()
                }
                drawPath(
                    path = lowerSandPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(sandPrimary, sandSecondary),
                        startY = peakY,
                        endY = botY
                    )
                )
            }
        }

        // 4. Riflesso laterale morbido stile softbox lungo la curva sinistra di entrambe le ampolle
        val highlightStroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        val upperHighlight = Path().apply {
            moveTo(cx - bellyHalf * 0.68f, topY + bulbSpan * 0.22f)
            cubicTo(
                cx - bellyHalf * 0.80f, topY + bulbSpan * 0.42f,
                cx - bellyHalf * 0.72f, midY - bulbSpan * 0.24f,
                cx - neckHalf * 2.1f, midY - bulbSpan * 0.09f
            )
        }
        val lowerHighlight = Path().apply {
            moveTo(cx - neckHalf * 2.1f, midY + bulbSpan * 0.11f)
            cubicTo(
                cx - bellyHalf * 0.72f, midY + bulbSpan * 0.26f,
                cx - bellyHalf * 0.80f, botY - bulbSpan * 0.40f,
                cx - bellyHalf * 0.66f, botY - bulbSpan * 0.18f
            )
        }
        drawPath(path = upperHighlight, color = Color.White.copy(alpha = 0.34f), style = highlightStroke)
        drawPath(path = lowerHighlight, color = Color.White.copy(alpha = 0.28f), style = highlightStroke)

        // 5. Profilo esterno del vetro cristallino
        drawPath(
            path = bulbPath,
            color = glassRim.copy(alpha = 0.78f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = bulbPath,
            color = Color.White.copy(alpha = 0.22f),
            style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
