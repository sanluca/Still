package com.sanluca.still

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sanluca.still.ui.theme.LocalStillColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private const val INFINITE_CANDLE_MAX_BURN = 0.72f
private const val INFINITE_CANDLE_TAU_SECONDS = 3600.0
private const val BACKGROUND_EXPIRE_SMOKE_CUTOFF_SEC = 3
internal const val MAX_CANDLE_DRIPS = 8
internal const val MAX_CANDLE_SPECKS = 6

internal data class CandleCrownProfile(
    val dipAngleRad: Float,
    val primaryAmp: Float,
    val secondaryAmp: Float,
    val secondaryPhase: Float,
    val tertiaryAmp: Float,
    val tertiaryPhase: Float
) {
    companion object {
        val CLEAN = CandleCrownProfile(
            dipAngleRad = (PI * 0.5).toFloat(),
            primaryAmp = 0f,
            secondaryAmp = 0f,
            secondaryPhase = 0f,
            tertiaryAmp = 0f,
            tertiaryPhase = 0f
        )
    }
}

internal data class CandleDripSpec(
    val angleRad: Float,
    val reach: Float,
    val scaleWidth: Float,
    val threshold: Float,
    val growthSpan: Float
)

internal data class CandlePuddleProfile(
    val rotationDeg: Float,
    val eccentricityX: Float,
    val eccentricityZ: Float
) {
    companion object {
        val DEFAULT = CandlePuddleProfile(
            rotationDeg = 0f,
            eccentricityX = 1f,
            eccentricityZ = 1f
        )
    }
}

internal data class CandleSpeckSpec(
    val x: Float,
    val z: Float,
    val radius: Float,
    val threshold: Float
)

internal data class CandleMeltProfile(
    val sessionSeed: Long,
    val crown: CandleCrownProfile,
    val drips: List<CandleDripSpec>,
    val puddle: CandlePuddleProfile,
    val specks: List<CandleSpeckSpec>
)

private class CandleSeededRandom(rawSeed: Long) {
    private var state: Long = mix64(rawSeed)

    private fun nextLong(): Long {
        state += -0x61c8864680b583ebL
        return mix64(state)
    }

    fun nextFloat(): Float = ((nextLong() ushr 40).toInt()) / 16_777_216f

    fun nextInt(bound: Int): Int {
        if (bound <= 1) return 0
        return ((nextLong() ushr 1) % bound.toLong()).toInt()
    }

    fun nextRange(min: Float, max: Float): Float = min + (max - min) * nextFloat()

    companion object {
        private fun mix64(seed: Long): Long {
            var z = seed + -0x61c8864680b583ebL
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            return z xor (z ushr 31)
        }
    }
}

/**
 * Valuta l'ondulazione verticale organica della corona superiore all'angolo `theta`.
 * Usata sia dalla mesh 3D Filament che dal fallback 2D per garantire piena coerenza.
 */
internal fun evalCrownRimOffsetY(crown: CandleCrownProfile, theta: Float): Float {
    if (crown.primaryAmp == 0f && crown.secondaryAmp == 0f && crown.tertiaryAmp == 0f) return 0f
    return -crown.primaryAmp * cos(theta - crown.dipAngleRad) +
        crown.secondaryAmp * cos(2f * theta + crown.secondaryPhase) +
        crown.tertiaryAmp * sin(3f * theta + crown.tertiaryPhase)
}

/**
 * Genera in modo deterministico un profilo di scioglimento unico per la sessione corrente.
 * Con `sessionSeed == 0L` (stato idle) restituisce una candela integra e pulita senza colate.
 */
internal fun generateCandleMeltProfile(sessionSeed: Long): CandleMeltProfile {
    if (sessionSeed == 0L) {
        return CandleMeltProfile(
            sessionSeed = 0L,
            crown = CandleCrownProfile.CLEAN,
            drips = emptyList(),
            puddle = CandlePuddleProfile.DEFAULT,
            specks = emptyList()
        )
    }

    val rng = CandleSeededRandom(sessionSeed)
    val twoPi = (2.0 * PI).toFloat()

    // 1. Corona asimmetrica: incavatura principale orientata sull'arco visibile + cresta opposta morbida
    val crown = CandleCrownProfile(
        dipAngleRad = rng.nextRange(0.35f, 2.79f),
        primaryAmp = rng.nextRange(0.013f, 0.021f),
        secondaryAmp = rng.nextRange(0.004f, 0.009f),
        secondaryPhase = rng.nextRange(0f, twoPi),
        tertiaryAmp = rng.nextRange(0.002f, 0.005f),
        tertiaryPhase = rng.nextRange(0f, twoPi)
    )

    // 2. 6..8 colate ben distribuite in bucket angolari stratificati (zero sovrapposizioni sgradevoli)
    val dripCount = 6 + rng.nextInt(3)
    val arcStart = 0.38f
    val arcEnd = 2.76f
    val slotWidth = (arcEnd - arcStart) / dripCount.toFloat()

    val angles = FloatArray(dripCount) { idx ->
        val slotStart = arcStart + idx * slotWidth
        slotStart + slotWidth * rng.nextRange(0.26f, 0.74f)
    }

    // Ordine temporale mescolato (Fisher-Yates) affinché le colate non nascano in sequenza lineare
    val timeOrder = IntArray(dripCount) { it }
    for (i in dripCount - 1 downTo 1) {
        val j = rng.nextInt(i + 1)
        val tmp = timeOrder[i]
        timeOrder[i] = timeOrder[j]
        timeOrder[j] = tmp
    }

    val drips = ArrayList<CandleDripSpec>(dripCount)
    var groundedCount = 0
    for (slotIdx in 0 until dripCount) {
        val angle = angles[slotIdx]
        val rank = timeOrder[slotIdx]
        val baseThreshold = 0.045f + (rank.toFloat() / (dripCount - 1).coerceAtLeast(1)) * 0.54f
        val threshold = (baseThreshold + rng.nextRange(-0.025f, 0.025f)).coerceIn(0.04f, 0.64f)

        val angleDistToDip = abs(angle - crown.dipAngleRad)
        val nearDipBonus = (1f - (angleDistToDip / 1.15f).coerceIn(0f, 1f)) * 0.14f
        var reach = (rng.nextRange(0.46f, 0.96f) + nearDipBonus).coerceIn(0.45f, 1.00f)
        if (rank < 2 && reach < 0.96f) {
            reach = rng.nextRange(0.96f, 1.00f)
        }
        if (reach >= 0.95f) groundedCount++

        drips.add(
            CandleDripSpec(
                angleRad = angle,
                reach = reach,
                scaleWidth = rng.nextRange(1.15f, 1.55f),
                threshold = threshold,
                growthSpan = rng.nextRange(0.18f, 0.25f)
            )
        )
    }
    if (groundedCount == 0 && drips.isNotEmpty()) {
        drips[0] = drips[0].copy(reach = 1.00f)
    }

    // 3. Pozza alla base con orientamento ed eccentricità leggermente variati
    val puddle = CandlePuddleProfile(
        rotationDeg = rng.nextRange(0f, 360f),
        eccentricityX = rng.nextRange(0.91f, 1.11f),
        eccentricityZ = rng.nextRange(0.91f, 1.11f)
    )

    // 4. 4..6 goccioline nel piattino in ottone con soglie scaglionate
    val speckCount = 4 + rng.nextInt(3)
    val speckArcStart = 0.25f
    val speckArcEnd = 2.90f
    val speckSlotWidth = (speckArcEnd - speckArcStart) / speckCount.toFloat()
    val speckOrder = IntArray(speckCount) { it }
    for (i in speckCount - 1 downTo 1) {
        val j = rng.nextInt(i + 1)
        val tmp = speckOrder[i]
        speckOrder[i] = speckOrder[j]
        speckOrder[j] = tmp
    }
    val specks = List(speckCount) { idx ->
        val angle = speckArcStart + idx * speckSlotWidth + speckSlotWidth * rng.nextRange(0.22f, 0.78f)
        val radialDist = rng.nextRange(0.315f, 0.395f)
        val rank = speckOrder[idx]
        val threshold = (0.14f + (rank.toFloat() / (speckCount - 1).coerceAtLeast(1)) * 0.66f + rng.nextRange(-0.03f, 0.03f))
            .coerceIn(0.12f, 0.84f)
        CandleSpeckSpec(
            x = radialDist * cos(angle),
            z = radialDist * sin(angle),
            radius = rng.nextRange(0.020f, 0.032f),
            threshold = threshold
        )
    }

    return CandleMeltProfile(
        sessionSeed = sessionSeed,
        crown = crown,
        drips = drips,
        puddle = puddle,
        specks = specks
    )
}

/**
 * Consumo lento e continuo per la modalità infinito (∞): parte integra (`1f`) a `elapsedSeconds == 0`
 * e si accorcia asintoticamente secondo il tempo attivo trascorso (escludendo le pause), senza mai esaurirsi.
 */
internal fun computeCandleInfiniteRemainingFraction(elapsedSeconds: Int): Float {
    if (elapsedSeconds <= 0) return 1f
    val burn = INFINITE_CANDLE_MAX_BURN * (1.0 - exp(-elapsedSeconds.toDouble() / INFINITE_CANDLE_TAU_SECONDS))
    return (1.0 - burn).toFloat().coerceIn(1f - INFINITE_CANDLE_MAX_BURN, 1f)
}

/**
 * Calcola la frazione di cera rimanente (`1f -> 0f`) in modo lineare sul tempo reale per sessioni a durata,
 * oppure con curva asintotica lenta per la modalità infinito (`selectedTimeInSeconds == -1`).
 */
internal fun computeCandleRemainingFraction(
    isPreparing: Boolean,
    isInitialState: Boolean,
    isOvertime: Boolean,
    selectedTimeInSeconds: Int,
    timeLeftInSeconds: Int,
    progress: Float
): Float = when {
    isPreparing || isInitialState -> 1f
    isOvertime -> 0f
    selectedTimeInSeconds == -1 -> computeCandleInfiniteRemainingFraction(timeLeftInSeconds)
    else -> progress.coerceIn(0f, 1f)
}

/**
 * Determina se mostrare il pennacchio di fumo allo spegnimento:
 * - sì allo scadere del timer in foreground (`overtimeSeconds <= 3`) o su Stop/Reset mentre era accesa;
 * - no se già spenta (evita doppio fumo su Stop/Reset dopo 00:00) o se scaduta in background.
 */
internal fun shouldShowCandleExtinguishSmoke(
    wasLit: Boolean,
    shouldBeLit: Boolean,
    isOvertime: Boolean,
    overtimeSeconds: Int,
    isLifecycleResumed: Boolean
): Boolean {
    if (!wasLit || shouldBeLit) return false
    if (!isOvertime) return true
    return isLifecycleResumed && overtimeSeconds <= BACKGROUND_EXPIRE_SMOKE_CUTOFF_SEC
}

@Composable
internal fun CandleTimerGraphic(
    waxFraction: Float,
    isRunning: Boolean,
    isOvertime: Boolean,
    isPreparing: Boolean,
    modifier: Modifier = Modifier,
    isInitialState: Boolean = false,
    isRenderingPaused: Boolean = false,
    overtimeSeconds: Int = 0,
    sessionSeed: Long = 0L,
    onLightToStart: (() -> Unit)? = null
) {
    val stillColors = LocalStillColors.current
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val isInspectionMode = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Accensione/spegnimento: la candela è accesa solo durante una sessione attiva/in pausa prima dello 00:00.
    // A 00:00 (isOvertime) si spegne davvero; un successivo Stop/Reset non riattiva un secondo fumo.
    val shouldBeLit = !isInitialState && !isOvertime
    val litAnimatable = remember { Animatable(if (shouldBeLit) 1f else 0f) }
    val smokeProgress = remember { Animatable(1f) }
    var wasLit by remember { mutableStateOf(shouldBeLit) }
    val dragSpark = remember { Animatable(0f) }
    val latestIsOvertime by rememberUpdatedState(isOvertime)
    val latestOvertimeSeconds by rememberUpdatedState(overtimeSeconds)

    // La chiave composita (shouldBeLit, isInitialState) garantisce che un Stop/Reset premuto durante
    // il fumo di 00:00 (wasLit == false -> isInitialState == true) riporti subito la candela pulita in idle,
    // mantenendo invece intatto il fumo quando si ferma una sessione ancora accesa.
    LaunchedEffect(shouldBeLit, isInitialState) {
        if (!wasLit && shouldBeLit) {
            wasLit = true
            smokeProgress.snapTo(1f)
            launch {
                dragSpark.animateTo(0f, tween(durationMillis = 450, easing = FastOutSlowInEasing))
            }
            litAnimatable.animateTo(1f, tween(durationMillis = 550, easing = FastOutSlowInEasing))
        } else if (wasLit && !shouldBeLit) {
            val isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            val showSmoke = shouldShowCandleExtinguishSmoke(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = latestIsOvertime,
                overtimeSeconds = latestOvertimeSeconds,
                isLifecycleResumed = isResumed
            )
            wasLit = false
            dragSpark.snapTo(0f)
            if (showSmoke) {
                launch {
                    litAnimatable.animateTo(0f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
                }
                smokeProgress.snapTo(0f)
                smokeProgress.animateTo(1f, tween(durationMillis = 3800, easing = LinearEasing))
            } else {
                litAnimatable.snapTo(0f)
                smokeProgress.snapTo(1f)
            }
        } else {
            val target = if (shouldBeLit) 1f else 0f
            litAnimatable.snapTo(target)
            dragSpark.snapTo(0f)
            smokeProgress.snapTo(1f)
            wasLit = shouldBeLit
        }
    }

    // Guardia al rientro dal background se il timer è scaduto da qualche secondo mentre l'animazione era sospesa
    LaunchedEffect(isOvertime, overtimeSeconds) {
        if (isOvertime && overtimeSeconds > BACKGROUND_EXPIRE_SMOKE_CUTOFF_SEC + 1) {
            if (litAnimatable.value > 0f || litAnimatable.isRunning) {
                litAnimatable.snapTo(0f)
            }
            if (smokeProgress.value < 1f || smokeProgress.isRunning) {
                smokeProgress.snapTo(1f)
            }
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

    val tilt = rememberAccelerometerTilt(isRunning = isRunning && shouldBeLit, smoothing = 0.14f)

    // Colori dinamici della fiamma in base al tema e allo stato
    val flameOuterColor = when {
        isPreparing -> tertiaryColor
        else -> stillColors.sandDeep
    }
    val flameMidColor = when {
        isPreparing -> stillColors.glassOutline
        else -> stillColors.sandLight
    }

    val motionIntensity = when {
        !isRunning || !shouldBeLit -> 0.18f
        isPreparing -> 0.45f
        else -> 1.0f
    }

    val targetWax = if (isOvertime) 0f else waxFraction.coerceIn(0f, 1f)
    val activeSessionSeed = if (isInitialState || isPreparing) 0L else sessionSeed

    var filamentFailed by remember { mutableStateOf(false) }

    if (isInspectionMode || filamentFailed) {
        CandlePreviewFallback(
            waxFraction = targetWax,
            isLit = shouldBeLit,
            sessionSeed = activeSessionSeed,
            flameOuterColor = flameOuterColor,
            flameMidColor = flameMidColor,
            modifier = modifier.then(gestureModifier)
        )
        return
    }

    val flameTimeRef = remember { FloatArray(1) }

    // Transizione morbida dell'altezza della cera (0..1 lineare; istantanea al rientro da background scaduto)
    val animatedWaxFraction by animateFloatAsState(
        targetValue = targetWax,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "candle_wax_fraction"
    )
    val effectiveWaxFraction = if (isOvertime && overtimeSeconds > BACKGROUND_EXPIRE_SMOKE_CUTOFF_SEC) {
        0f
    } else {
        animatedWaxFraction
    }

    val litFactor = if (isInitialState) maxOf(dragSpark.value, litAnimatable.value) else litAnimatable.value

    val currentInput = CandleRenderInput(
        waxFraction = effectiveWaxFraction,
        litFactor = litFactor,
        tiltX = tilt.x,
        motionIntensity = motionIntensity,
        smokeProgress = smokeProgress.value,
        isOvertime = isOvertime,
        isPreparing = isPreparing,
        sessionSeed = activeSessionSeed,
        flameOuterColor = flameOuterColor,
        flameMidColor = flameMidColor,
        woodColor = stillColors.woodFrame,
        glassAccentColor = stillColors.glassOutline
    )

    val isAnimating = !isRenderingPaused && (
        (isRunning && shouldBeLit) ||
            litAnimatable.isRunning ||
            smokeProgress.isRunning ||
            dragSpark.isRunning ||
            dragSpark.value > 0.005f ||
            (smokeProgress.value in 0.002f..0.998f)
        )

    FilamentTextureHost(
        currentInput = currentInput,
        isAnimating = isAnimating,
        isRenderingPaused = isRenderingPaused,
        modifier = modifier.then(gestureModifier),
        createController = { ctx, textureView -> FilamentCandleController(ctx, textureView) },
        renderStaticFrame = { ctrl, input, frameNanos ->
            ctrl.updateAndRender(input.toRenderState(flameTimeRef[0]), frameNanos)
        },
        renderAnimatedFrame = { ctrl, input, deltaNanos, frameNanos ->
            if (deltaNanos > 0L) {
                val deltaSec = deltaNanos.toDouble() / 1_000_000_000.0
                flameTimeRef[0] = (flameTimeRef[0] + deltaSec.toFloat()) % 3600f
            }
            ctrl.updateAndRender(input.toRenderState(flameTimeRef[0]), frameNanos)
        },
        onFilamentFailed = { filamentFailed = true }
    )
}

private data class CandleRenderInput(
    val waxFraction: Float,
    val litFactor: Float,
    val tiltX: Float,
    val motionIntensity: Float,
    val smokeProgress: Float,
    val isOvertime: Boolean,
    val isPreparing: Boolean,
    val sessionSeed: Long,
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
            sessionSeed = sessionSeed,
            flameOuterColor = flameOuterColor,
            flameMidColor = flameMidColor,
            woodColor = woodColor,
            glassAccentColor = glassAccentColor
        )
    }
}

/**
 * Fallback statico leggero usato esclusivamente in Android Studio Compose Preview o se Filament non è disponibile.
 * Riflette lo stesso seed di sessione (bordo ondulato progressivo, poche colate, pozza alla base e stato spento).
 */
@Composable
private fun CandlePreviewFallback(
    waxFraction: Float,
    isLit: Boolean,
    sessionSeed: Long,
    flameOuterColor: Color,
    flameMidColor: Color,
    modifier: Modifier = Modifier
) {
    val profile = remember(sessionSeed) { generateCandleMeltProfile(sessionSeed) }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val candleW = w * 0.34f
        val leftX = cx - candleW * 0.5f
        val rightX = cx + candleW * 0.5f
        val clampedWax = waxFraction.coerceIn(0f, 1f)
        val burnProgress = (1f - clampedWax).coerceIn(0f, 1f)
        val topY = h * (0.70f - 0.34f * clampedWax)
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

        // Fusto cera con bordo superiore irregolare che evolve progressivamente col burnProgress
        val waxColors = if (isLit) {
            listOf(Color(0xFFE5D5B5), Color(0xFFF3EAD8), Color(0xFFB8A27E))
        } else {
            listOf(Color(0xFFD5C5A6), Color(0xFFE1D4B8), Color(0xFFA89474))
        }
        val rimMorph = (burnProgress / 0.55f).coerceIn(0f, 1f)
        val rimReliefScale = h * 0.95f * (rimMorph * rimMorph * (3f - 2f * rimMorph))
        val bodyPath = Path().apply {
            val steps = 16
            moveTo(leftX, bottomY)
            for (s in 0..steps) {
                val u = s.toFloat() / steps
                val x = leftX + candleW * u
                val theta = (PI * (1.0 - u)).toFloat() // da sinistra (PI) a destra (0)
                val yOffset = -evalCrownRimOffsetY(profile.crown, theta) * rimReliefScale
                lineTo(x, (topY + yOffset).coerceAtMost(bottomY - 4f))
            }
            lineTo(rightX, bottomY)
            close()
        }
        drawPath(
            path = bodyPath,
            brush = Brush.horizontalGradient(
                colors = waxColors,
                startX = leftX,
                endX = rightX
            )
        )

        // Poche colate semplici guidate dallo stesso seed della sessione
        if (burnProgress > 0.01f && profile.drips.isNotEmpty()) {
            val dripColor = if (isLit) Color(0xFFFBF3E2) else Color(0xFFEBE0CA)
            val dripShadowColor = Color(0x385A4322)
            val bodyHeight = (bottomY - topY).coerceAtLeast(1f)
            var drawn = 0
            for (spec in profile.drips) {
                if (drawn >= 5) break
                val raw = ((burnProgress - spec.threshold) / spec.growthSpan).coerceIn(0f, 1f)
                if (raw <= 0.02f) continue
                val growth = 1f - (1f - raw) * (1f - raw)
                val normX = cos(spec.angleRad).coerceIn(-0.88f, 0.88f)
                val dripX = cx + normX * (candleW * 0.44f)
                val rimY = topY - evalCrownRimOffsetY(profile.crown, spec.angleRad) * rimReliefScale
                val dripW = (candleW * 0.085f * spec.scaleWidth).coerceAtLeast(3f)
                val dripH = (bodyHeight * spec.reach * growth * 0.72f).coerceAtMost((bottomY - rimY).coerceAtLeast(0f))
                if (dripH > 3f) {
                    val shadowOffset = (dripW * 0.18f).coerceAtLeast(1.2f)
                    drawRoundRect(
                        color = dripShadowColor,
                        topLeft = Offset(dripX - dripW * 0.5f + shadowOffset, rimY + shadowOffset * 0.6f),
                        size = Size(dripW, dripH),
                        cornerRadius = CornerRadius(dripW * 0.5f, dripW * 0.5f)
                    )
                    drawRoundRect(
                        color = dripColor,
                        topLeft = Offset(dripX - dripW * 0.5f, rimY),
                        size = Size(dripW, dripH),
                        cornerRadius = CornerRadius(dripW * 0.5f, dripW * 0.5f)
                    )
                    drawn++
                }
            }
        }

        // Stoppino carbonizzato
        val centerRimY = topY - evalCrownRimOffsetY(profile.crown, (PI * 0.5).toFloat()) * rimReliefScale
        drawLine(
            color = Color(0xFF2B221D),
            start = Offset(cx, centerRimY + h * 0.006f),
            end = Offset(cx + w * 0.008f, centerRimY - h * 0.040f),
            strokeWidth = (w * 0.016f).coerceAtLeast(2f)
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

        // Piccola pozza di cera alla base + goccioline nel piattino proporzionali al consumo
        if (burnProgress > 0.12f && sessionSeed != 0L) {
            val puddleGrowth = ((burnProgress - 0.12f) / 0.80f).coerceIn(0f, 1f)
            val puddleColor = if (isLit) Color(0xFFEDE0C4) else Color(0xFFD5C7AB)
            val puddleW = candleW * (0.42f + 0.55f * puddleGrowth) * profile.puddle.eccentricityX
            val puddleH = h * (0.012f + 0.016f * puddleGrowth)
            val shiftX = sin(Math.toRadians(profile.puddle.rotationDeg.toDouble())).toFloat() * candleW * 0.08f
            drawOval(
                color = puddleColor,
                topLeft = Offset(cx + shiftX - puddleW * 0.5f, bottomY - puddleH * 0.55f),
                size = Size(puddleW, puddleH)
            )
            for (speck in profile.specks.take(3)) {
                val sRaw = ((burnProgress - speck.threshold) / 0.14f).coerceIn(0f, 1f)
                if (sRaw > 0.05f) {
                    val sx = cx + (speck.x / 0.45f) * (w * 0.24f)
                    val sy = bottomY + h * 0.008f
                    val sr = (w * 0.016f * (speck.radius / 0.022f) * sRaw).coerceAtLeast(1.5f)
                    drawOval(
                        color = puddleColor,
                        topLeft = Offset(sx - sr, sy - sr * 0.55f),
                        size = Size(sr * 2f, sr * 1.1f)
                    )
                }
            }
        }

        if (isLit) {
            // Leggera traslucenza calda attorno allo stoppino solo da accesa
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(flameOuterColor.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(cx, centerRimY + h * 0.02f),
                    radius = candleW * 0.65f
                ),
                radius = candleW * 0.65f,
                center = Offset(cx, centerRimY + h * 0.02f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, flameMidColor, flameOuterColor, Color.Transparent),
                    center = Offset(cx, centerRimY - h * 0.08f),
                    radius = h * 0.14f
                ),
                radius = h * 0.14f,
                center = Offset(cx, centerRimY - h * 0.08f)
            )
        }
    }
}
