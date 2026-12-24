package com.sanluca.still

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sanluca.still.ui.theme.LocalStillColors
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.sin

private const val INFINITE_INCENSE_MAX_BURN = 0.72f
private const val INFINITE_INCENSE_TAU_SECONDS = 3600.0
private const val INCENSE_BACKGROUND_EXPIRE_CUTOFF_SEC = 3
private const val INCENSE_FRAME_INTERVAL_NANOS = 33_333_333L // ~30 fps per moto lento del fumo

/**
 * Avanzamento lento e continuo per la modalità infinito (∞):
 * parte da `0f` (bastoncino integro) a `elapsedSeconds == 0` e avanza asintoticamente
 * sul tempo attivo effettivo (pause escluse), senza mai esaurirsi.
 */
internal fun computeIncenseInfiniteBurnProgress(elapsedSeconds: Int): Float {
    if (elapsedSeconds <= 0) return 0f
    val burn = INFINITE_INCENSE_MAX_BURN * (1.0 - exp(-elapsedSeconds.toDouble() / INFINITE_INCENSE_TAU_SECONDS))
    return burn.toFloat().coerceIn(0f, INFINITE_INCENSE_MAX_BURN)
}

/**
 * Calcola il progresso di combustione dell'incenso (`0f` integro -> `1f` completamente consumato):
 * - idle / preparazione: `0f` (integro);
 * - overtime (`00:00`): `1f` (tutto consumato in cenere);
 * - infinito (`-1`): avanzamento asintotico lento su `timeLeftInSeconds` (tempo attivo trascorso);
 * - timer a durata: lineare `0f -> 1f` sull'intera durata senza blocchi finali.
 */
internal fun computeIncenseBurnProgress(
    isPreparing: Boolean,
    isInitialState: Boolean,
    isOvertime: Boolean,
    selectedTimeInSeconds: Int,
    timeLeftInSeconds: Int,
    progress: Float
): Float = when {
    isPreparing || isInitialState -> 0f
    isOvertime -> 1f
    selectedTimeInSeconds == -1 -> computeIncenseInfiniteBurnProgress(timeLeftInSeconds)
    else -> (1f - progress.coerceIn(0f, 1f)).coerceIn(0f, 1f)
}

/**
 * Determina se riprodurre la dissolvenza graduale di brace e fumo allo spegnimento:
 * - sì allo scadere in foreground (`overtimeSeconds <= 3`) o su Stop/Reset mentre era acceso;
 * - no se era già spento (evita doppi effetti su Stop/Reset dopo `00:00`) o se scaduto in background.
 */
internal fun shouldShowIncenseExtinguishFade(
    wasLit: Boolean,
    shouldBeLit: Boolean,
    isOvertime: Boolean,
    overtimeSeconds: Int,
    isLifecycleResumed: Boolean
): Boolean {
    if (!wasLit || shouldBeLit) return false
    if (!isOvertime) return true
    return isLifecycleResumed && overtimeSeconds <= INCENSE_BACKGROUND_EXPIRE_CUTOFF_SEC
}

@Composable
internal fun IncenseTimerGraphic(
    burnProgress: Float,
    isRunning: Boolean,
    isOvertime: Boolean,
    isPreparing: Boolean,
    modifier: Modifier = Modifier,
    isInitialState: Boolean = false,
    isRenderingPaused: Boolean = false,
    overtimeSeconds: Int = 0,
    onLightToStart: (() -> Unit)? = null
) {
    val stillColors = LocalStillColors.current
    val isInspectionMode = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val shouldBeLit = !isInitialState && !isOvertime
    val litAnimatable = remember { Animatable(if (shouldBeLit) 1f else 0f) }
    val smokeFadeAnimatable = remember { Animatable(if (shouldBeLit) 1f else 0f) }
    var wasLit by remember { mutableStateOf(shouldBeLit) }
    val latestIsOvertime by rememberUpdatedState(isOvertime)
    val latestOvertimeSeconds by rememberUpdatedState(overtimeSeconds)

    // La chiave composita (shouldBeLit, isInitialState) garantisce che un Stop/Reset premuto durante
    // la dissolvenza di 00:00 (wasLit == false -> isInitialState == true) azzeri subito fumo e brace residui,
    // mantenendo invece intatta la dissolvenza quando si ferma una sessione ancora accesa.
    LaunchedEffect(shouldBeLit, isInitialState) {
        if (!wasLit && shouldBeLit) {
            wasLit = true
            launch {
                litAnimatable.animateTo(1f, tween(durationMillis = 600, easing = FastOutSlowInEasing))
            }
            smokeFadeAnimatable.animateTo(1f, tween(durationMillis = 850, easing = FastOutSlowInEasing))
        } else if (wasLit && !shouldBeLit) {
            val isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            val showFade = shouldShowIncenseExtinguishFade(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = latestIsOvertime,
                overtimeSeconds = latestOvertimeSeconds,
                isLifecycleResumed = isResumed
            )
            wasLit = false
            if (showFade) {
                launch {
                    litAnimatable.animateTo(0f, tween(durationMillis = 1200, easing = FastOutSlowInEasing))
                }
                smokeFadeAnimatable.animateTo(0f, tween(durationMillis = 2400, easing = LinearEasing))
            } else {
                litAnimatable.snapTo(0f)
                smokeFadeAnimatable.snapTo(0f)
            }
        } else {
            val target = if (shouldBeLit) 1f else 0f
            litAnimatable.snapTo(target)
            smokeFadeAnimatable.snapTo(target)
            wasLit = shouldBeLit
        }
    }

    // Guardia al rientro dal background se il timer è già scaduto da qualche secondo
    LaunchedEffect(isOvertime, overtimeSeconds) {
        if (isOvertime && overtimeSeconds > INCENSE_BACKGROUND_EXPIRE_CUTOFF_SEC + 1) {
            if (litAnimatable.value > 0f || litAnimatable.isRunning) {
                litAnimatable.snapTo(0f)
            }
            if (smokeFadeAnimatable.value > 0f || smokeFadeAnimatable.isRunning) {
                smokeFadeAnimatable.snapTo(0f)
            }
        }
    }

    val targetBurn = if (isOvertime) 1f else burnProgress.coerceIn(0f, 1f)
    val animatedBurn by animateFloatAsState(
        targetValue = targetBurn,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "incense_burn_progress"
    )
    val effectiveBurn = if (isOvertime && overtimeSeconds > INCENSE_BACKGROUND_EXPIRE_CUTOFF_SEC) {
        1f
    } else {
        animatedBurn
    }

    val isAnimating = !isRenderingPaused && (
        (isRunning && shouldBeLit) ||
            litAnimatable.isRunning ||
            smokeFadeAnimatable.isRunning
        )

    val startModifier = if (isInitialState && onLightToStart != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onLightToStart
        )
    } else {
        Modifier
    }

    var filamentFailed by remember { mutableStateOf(false) }

    if (isInspectionMode || filamentFailed) {
        // Fallback 2D automatico (preview IDE o errore di inizializzazione GPU/Filament):
        // loop leggero ~30 fps solo quando brace/fumo sono in movimento, 0 fps in idle/pausa/overtime freddo.
        var fallbackSmokeTimeSec by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(isAnimating) {
            if (!isAnimating) return@LaunchedEffect
            var lastFrameNanos = -1L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastFrameNanos < 0L) {
                        lastFrameNanos = frameNanos
                    } else if (frameNanos - lastFrameNanos >= INCENSE_FRAME_INTERVAL_NANOS) {
                        val deltaSec = (frameNanos - lastFrameNanos).toDouble() / 1_000_000_000.0
                        lastFrameNanos = frameNanos
                        fallbackSmokeTimeSec = (fallbackSmokeTimeSec + deltaSec.toFloat()) % 3600f
                    }
                }
            }
        }

        val emberPulse = if (isRunning && shouldBeLit) {
            0.88f + 0.12f * sin(fallbackSmokeTimeSec * 3.1f)
        } else {
            0.92f
        }
        val prepTintFactor = if (isPreparing) 0.72f else 1.0f

        IncensePreviewFallback(
            burnProgress = effectiveBurn,
            litFactor = litAnimatable.value * emberPulse * prepTintFactor,
            smokeAlpha = smokeFadeAnimatable.value * (if (isPreparing) 0.65f else 1.0f),
            smokeTimeSec = fallbackSmokeTimeSec,
            woodColor = stillColors.woodFrame,
            sandLight = stillColors.sandLight,
            glassOutline = stillColors.glassOutline,
            modifier = modifier.then(startModifier)
        )
        return
    }

    // Sensore tilt attivo solo durante la combustione in corsa (spento in idle, pausa, background e 00:00)
    val tilt = rememberAccelerometerTilt(isRunning = isRunning && shouldBeLit, smoothing = 0.14f)
    val smokeTimeRef = remember { FloatArray(1) }

    val currentInput = IncenseRenderInput(
        burnProgress = effectiveBurn,
        litFactor = litAnimatable.value,
        smokeAlpha = smokeFadeAnimatable.value,
        tiltX = tilt.x,
        isPulseActive = isRunning && shouldBeLit,
        isPreparing = isPreparing,
        woodColor = stillColors.woodFrame,
        sandLight = stillColors.sandLight,
        glassOutline = stillColors.glassOutline
    )

    FilamentTextureHost(
        currentInput = currentInput,
        isAnimating = isAnimating,
        isRenderingPaused = isRenderingPaused,
        modifier = modifier.then(startModifier),
        minFrameIntervalNanos = INCENSE_FRAME_INTERVAL_NANOS,
        createController = { ctx, textureView -> FilamentIncenseController(ctx, textureView) },
        renderStaticFrame = { ctrl, input, frameNanos ->
            val t = smokeTimeRef[0]
            val pulse = if (input.isPulseActive) {
                0.90f + 0.08f * sin(t * 2.6f) + 0.03f * sin(t * 5.7f)
            } else {
                0.92f
            }
            ctrl.updateAndRender(
                burnProgress = input.burnProgress,
                litFactor = input.litFactor,
                smokeAlpha = input.smokeAlpha,
                smokeTimeSec = t,
                emberPulse = pulse,
                tiltX = input.tiltX,
                isPreparing = input.isPreparing,
                woodColor = input.woodColor,
                sandLight = input.sandLight,
                glassOutline = input.glassOutline,
                frameTimeNanos = frameNanos
            )
        },
        renderAnimatedFrame = { ctrl, input, deltaNanos, frameNanos ->
            if (deltaNanos > 0L) {
                val deltaSec = deltaNanos.toDouble() / 1_000_000_000.0
                smokeTimeRef[0] = (smokeTimeRef[0] + deltaSec.toFloat()) % 3600f
            }
            val t = smokeTimeRef[0]
            val pulse = if (input.isPulseActive) {
                0.90f + 0.08f * sin(t * 2.6f) + 0.03f * sin(t * 5.7f)
            } else {
                0.92f
            }
            ctrl.updateAndRender(
                burnProgress = input.burnProgress,
                litFactor = input.litFactor,
                smokeAlpha = input.smokeAlpha,
                smokeTimeSec = t,
                emberPulse = pulse,
                tiltX = input.tiltX,
                isPreparing = input.isPreparing,
                woodColor = input.woodColor,
                sandLight = input.sandLight,
                glassOutline = input.glassOutline,
                frameTimeNanos = frameNanos
            )
        },
        onFilamentFailed = { filamentFailed = true }
    )
}

private data class IncenseRenderInput(
    val burnProgress: Float,
    val litFactor: Float,
    val smokeAlpha: Float,
    val tiltX: Float,
    val isPulseActive: Boolean,
    val isPreparing: Boolean,
    val woodColor: Color,
    val sandLight: Color,
    val glassOutline: Color
)

/**
 * Grafica 2D leggera e neutra dell'incenso orizzontale su letto di cenere.
 * Usata come fallback automatico in caso di Compose Preview o indisponibilità della scena 3D Filament.
 */
@Composable
internal fun IncensePreviewFallback(
    burnProgress: Float,
    litFactor: Float,
    smokeAlpha: Float,
    smokeTimeSec: Float,
    woodColor: Color,
    sandLight: Color,
    glassOutline: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val clampedBurn = burnProgress.coerceIn(0f, 1f)
        val clampedLit = litFactor.coerceIn(0f, 1f)
        val clampedSmoke = smokeAlpha.coerceIn(0f, 1f)

        val cx = w * 0.5f
        val trayWidth = w * 0.86f
        val trayHeight = (h * 0.23f).coerceIn(24f, 64f)
        val trayLeft = cx - trayWidth * 0.5f
        val trayTop = h * 0.68f
        val trayCenterY = trayTop + trayHeight * 0.5f

        // Palette naturale neutra derivata dai colori già presenti nel tema (nessun tema dedicato)
        val trayDark = lerp(Color(0xFF262320), woodColor, 0.28f)
        val trayMid = lerp(Color(0xFF3E3832), woodColor, 0.36f)
        val trayRim = lerp(Color(0xFF5D544B), woodColor, 0.32f)
        val ashBaseLight = Color(0xFFC8C3BB)
        val ashBaseMid = Color(0xFFAFA9A0)
        val ashTrailColor = Color(0xFFDDD8D0)
        val stickLight = lerp(Color(0xFF946E4E), woodColor, 0.28f)
        val stickDark = lerp(Color(0xFF5C422D), woodColor, 0.34f)
        val emberOuter = Color(0xFFE8521A)
        val emberCore = lerp(Color(0xFFFFD8A0), sandLight, 0.22f)
        val smokeTint = lerp(Color(0xFFDCD9D3), glassOutline, 0.24f)

        // 1. Ombra morbida sotto il braciere
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(cx, trayTop + trayHeight * 0.92f),
                radius = trayWidth * 0.52f
            ),
            topLeft = Offset(trayLeft - trayWidth * 0.03f, trayTop + trayHeight * 0.56f),
            size = Size(trayWidth * 1.06f, trayHeight * 0.68f)
        )

        // 2. Piccolo braciere orizzontale rettangolare-ovale dal profilo naturale ed essenziale
        val outerRadius = trayHeight * 0.48f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(trayRim, trayMid, trayDark),
                startY = trayTop,
                endY = trayTop + trayHeight
            ),
            topLeft = Offset(trayLeft, trayTop),
            size = Size(trayWidth, trayHeight),
            cornerRadius = CornerRadius(outerRadius, outerRadius)
        )
        drawRoundRect(
            color = trayRim.copy(alpha = 0.45f),
            topLeft = Offset(trayLeft + 1.5f, trayTop + 1.5f),
            size = Size(trayWidth - 3f, trayHeight - 3f),
            cornerRadius = CornerRadius(outerRadius, outerRadius),
            style = Stroke(width = 1.6f)
        )

        // 3. Letto interno di cenere fine opaca
        val insetX = trayWidth * 0.06f
        val insetY = trayHeight * 0.20f
        val bedLeft = trayLeft + insetX
        val bedTop = trayTop + insetY
        val bedWidth = trayWidth - insetX * 2f
        val bedHeight = trayHeight - insetY * 2f
        val bedRadius = bedHeight * 0.5f

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(ashBaseMid, ashBaseLight, ashBaseMid),
                startY = bedTop,
                endY = bedTop + bedHeight
            ),
            topLeft = Offset(bedLeft, bedTop),
            size = Size(bedWidth, bedHeight),
            cornerRadius = CornerRadius(bedRadius, bedRadius)
        )

        // Micro-grana discreta sulla superficie della cenere (posizioni fisse e leggere)
        val grainOffsets = floatArrayOf(
            0.12f, 0.35f, 0.24f, 0.68f, 0.38f, 0.42f, 0.52f, 0.72f,
            0.66f, 0.33f, 0.79f, 0.62f, 0.88f, 0.44f, 0.31f, 0.28f
        )
        var g = 0
        while (g < grainOffsets.size) {
            val gx = bedLeft + bedWidth * grainOffsets[g]
            val gy = bedTop + bedHeight * grainOffsets[g + 1]
            drawCircle(
                color = Color(0xFF8C867D).copy(alpha = 0.24f),
                radius = (bedHeight * 0.055f).coerceIn(1f, 2.2f),
                center = Offset(gx, gy)
            )
            g += 2
        }

        // 4. Coordinate del bastoncino orizzontale: brucia dalla punta sinistra verso l'estremità destra ferma
        val stickStartX = bedLeft + bedWidth * 0.09f
        val stickEndX = bedLeft + bedWidth * 0.91f
        val stickLen = (stickEndX - stickStartX).coerceAtLeast(1f)
        val stickY = trayCenterY - bedHeight * 0.03f
        val stickThickness = (bedHeight * 0.20f).coerceIn(3.5f, 7.5f)
        val emberX = stickStartX + stickLen * clampedBurn

        // 4a. Scia sottile di cenere lasciata dietro il fronte di combustione (cresce da sinistra verso destra)
        val ashTrailLen = (emberX - stickStartX).coerceAtLeast(0f)
        if (ashTrailLen > 1f) {
            val trailThickness = stickThickness * 0.78f
            // Leggerissima ombra sotto la scia di cenere
            drawLine(
                color = Color(0xFF7B756D).copy(alpha = 0.26f),
                start = Offset(stickStartX, stickY + trailThickness * 0.45f),
                end = Offset(emberX, stickY + trailThickness * 0.45f),
                strokeWidth = trailThickness,
                cap = StrokeCap.Round
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(ashTrailColor.copy(alpha = 0.72f), ashTrailColor, Color(0xFFE7E2DA)),
                    startX = stickStartX,
                    endX = emberX
                ),
                start = Offset(stickStartX, stickY),
                end = Offset(emberX, stickY),
                strokeWidth = trailThickness,
                cap = StrokeCap.Round
            )
        }

        // 4b. Bastoncino integro rimanente (si accorcia SOLO dalla punta accesa emberX verso stickEndX ferma)
        val unburnedLen = (stickEndX - emberX).coerceAtLeast(0f)
        if (unburnedLen > 1f) {
            // Ombra leggera sul letto di cenere
            drawLine(
                color = Color.Black.copy(alpha = 0.22f),
                start = Offset(emberX, stickY + stickThickness * 0.55f),
                end = Offset(stickEndX, stickY + stickThickness * 0.55f),
                strokeWidth = stickThickness * 0.95f,
                cap = StrokeCap.Round
            )
            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(stickLight, stickDark),
                    startY = stickY - stickThickness * 0.5f,
                    endY = stickY + stickThickness * 0.5f
                ),
                start = Offset(emberX, stickY),
                end = Offset(stickEndX, stickY),
                strokeWidth = stickThickness,
                cap = StrokeCap.Round
            )
        }

        // 5. Brace calda sulla punta di combustione (presente solo quando acceso / in dissolvenza)
        if (clampedLit > 0.01f) {
            val glowRadius = stickThickness * (2.6f + 0.5f * clampedLit)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        emberOuter.copy(alpha = 0.42f * clampedLit),
                        emberOuter.copy(alpha = 0.14f * clampedLit),
                        Color.Transparent
                    ),
                    center = Offset(emberX, stickY),
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = Offset(emberX, stickY)
            )
            drawCircle(
                color = emberOuter.copy(alpha = clampedLit),
                radius = stickThickness * 0.62f,
                center = Offset(emberX, stickY)
            )
            drawCircle(
                color = emberCore.copy(alpha = 0.92f * clampedLit),
                radius = stickThickness * 0.30f,
                center = Offset(emberX, stickY)
            )
        }

        // 6. Filo di fumo leggero e morbido sopra la brace (spazio superiore dedicato, fermo in pausa, spento in idle/00:00)
        if (clampedSmoke > 0.01f) {
            val smokeTopY = h * 0.08f
            val smokeStartY = stickY - stickThickness * 0.9f
            val riseHeight = (smokeStartY - smokeTopY).coerceAtLeast(16f)
            val swayAmp = w * 0.048f

            val w1 = sin(smokeTimeSec * 1.15f)
            val w2 = sin(smokeTimeSec * 1.85f + 1.3f)
            val w3 = sin(smokeTimeSec * 0.72f + 2.5f)

            val primaryPath = Path().apply {
                moveTo(emberX, smokeStartY)
                cubicTo(
                    emberX + swayAmp * (0.28f * w1),
                    smokeStartY - riseHeight * 0.30f,
                    emberX + swayAmp * (-0.55f * w2 + 0.25f * w3),
                    smokeStartY - riseHeight * 0.65f,
                    emberX + swayAmp * (0.85f * w3 + 0.30f * w1),
                    smokeTopY
                )
            }
            val secondaryPath = Path().apply {
                moveTo(emberX, smokeStartY - riseHeight * 0.04f)
                cubicTo(
                    emberX + swayAmp * (-0.22f * w2),
                    smokeStartY - riseHeight * 0.34f,
                    emberX + swayAmp * (0.62f * w1 - 0.18f * w3),
                    smokeStartY - riseHeight * 0.70f,
                    emberX + swayAmp * (-0.48f * w2 + 0.55f * w3),
                    smokeTopY + riseHeight * 0.08f
                )
            }

            // Alone soffuso esterno del fumo
            drawPath(
                path = primaryPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        smokeTint.copy(alpha = 0.16f * clampedSmoke),
                        smokeTint.copy(alpha = 0.28f * clampedSmoke),
                        Color.Transparent
                    ),
                    startY = smokeTopY,
                    endY = smokeStartY
                ),
                style = Stroke(width = (w * 0.042f).coerceIn(6f, 15f), cap = StrokeCap.Round)
            )
            // Filo principale laminare
            drawPath(
                path = primaryPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        smokeTint.copy(alpha = 0.32f * clampedSmoke),
                        smokeTint.copy(alpha = 0.54f * clampedSmoke),
                        smokeTint.copy(alpha = 0.12f * clampedSmoke)
                    ),
                    startY = smokeTopY,
                    endY = smokeStartY
                ),
                style = Stroke(width = (w * 0.015f).coerceIn(2.2f, 5.5f), cap = StrokeCap.Round)
            )
            // Voluta secondaria tenue
            drawPath(
                path = secondaryPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        smokeTint.copy(alpha = 0.18f * clampedSmoke),
                        smokeTint.copy(alpha = 0.28f * clampedSmoke),
                        Color.Transparent
                    ),
                    startY = smokeTopY,
                    endY = smokeStartY
                ),
                style = Stroke(width = (w * 0.022f).coerceIn(3f, 8f), cap = StrokeCap.Round)
            )
        }
    }
}
