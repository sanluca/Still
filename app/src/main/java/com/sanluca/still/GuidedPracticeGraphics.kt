package com.sanluca.still

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sanluca.still.core.BodySilhouettePose
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPhase
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesEngine
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.FiveRitesStage
import com.sanluca.still.core.PoseLibrary
import com.sanluca.still.core.PoseLimb
import com.sanluca.still.core.PosePoint
import com.sanluca.still.core.TibetanRite
import com.sanluca.still.ui.theme.LocalStillColors
import com.sanluca.still.ui.theme.StillTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Punto di ingresso principale per la grafica della Respirazione Guidata su smartphone:
 * usa il **Vaso di Quiete 3D PBR (*Kumbhaka*)** in Google Filament con fallback automatico 2D.
 */
@Composable
internal fun GuidedBreathingGraphic(
    snapshot: BreathingSnapshot?,
    isRunning: Boolean,
    isInitialState: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    isRenderingPaused: Boolean,
    modifier: Modifier = Modifier,
    config: BreathingConfig = BreathingConfig()
) {
    KumbhakaVessel3DGraphic(
        config = config,
        snapshot = snapshot,
        isRunning = isRunning,
        isInitialState = isInitialState,
        isPreparing = isPreparing,
        isOvertime = isOvertime,
        isRenderingPaused = isRenderingPaused,
        modifier = modifier
    )
}

/**
 * Fallback 2D in Compose Canvas per la Respirazione Guidata (**Il Vaso di Quiete *Kumbhaka***):
 * usato automaticamente in Compose Preview e sui dispositivi senza supporto EGL/Filament.
 */
@Composable
internal fun GuidedBreathingGraphic2DFallback(
    snapshot: BreathingSnapshot?,
    isRunning: Boolean,
    isInitialState: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    isRenderingPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val stillColors = LocalStillColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.outline
    val rimLightColor = stillColors.titleColor
    val overtimeColor = stillColors.overtime

    val shouldAnimateDrift = !isRenderingPaused && (isInitialState || isRunning || isPreparing)
    val idleTransition = if (shouldAnimateDrift) {
        rememberInfiniteTransition(label = "kumbhaka_vessel_motion")
    } else {
        null
    }

    val idleExpansion = if (isInitialState && idleTransition != null) {
        val anim by idleTransition.animateFloat(
            initialValue = 0.24f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "kumbhaka_idle_expansion"
        )
        anim
    } else {
        0.52f
    }

    val motePhase = if (idleTransition != null) {
        val anim by idleTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "kumbhaka_anicca_motes"
        )
        anim
    } else {
        0.35f
    }

    val targetExpansion = when {
        isInitialState -> idleExpansion
        isPreparing -> 0.32f
        isOvertime -> 0.62f
        snapshot != null -> snapshot.smoothExpansion.coerceIn(0f, 1f)
        else -> 0.5f
    }

    val animatedExpansion by animateFloatAsState(
        targetValue = targetExpansion,
        animationSpec = tween(durationMillis = if (isRunning) 110 else 280, easing = LinearEasing),
        label = "kumbhaka_expansion"
    )

    val targetProgress = when {
        isInitialState || isPreparing -> 1f
        isOvertime -> 1f
        snapshot == null -> 1f
        snapshot.isUnlimited -> 1f
        else -> (1f - snapshot.sessionProgress).coerceIn(0f, 1f)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 160, easing = LinearEasing),
        label = "kumbhaka_session_progress"
    )

    val isHoldPhase = !isInitialState && !isPreparing && !isOvertime &&
        (snapshot?.phase == BreathingPhase.HOLD_IN || snapshot?.phase == BreathingPhase.HOLD_OUT)
    val isExhalePhase = !isInitialState && !isPreparing && !isOvertime &&
        snapshot?.phase == BreathingPhase.EXHALE

    val accentColor = when {
        isPreparing -> tertiaryColor
        isOvertime -> overtimeColor
        else -> primaryColor
    }

    // Path riutilizzati per zero allocazioni nel loop di disegno
    val vesselInteriorPath = remember { Path() }
    val vesselOpenStrokePath = remember { Path() }
    val meniscusPath = remember { Path() }
    val highlightPath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val diameter = size.minDimension
        if (diameter <= 0f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val ringStroke = (diameter * 0.015f).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val outerRadius = diameter * 0.468f
        val arcTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
        val arcSize = Size(outerRadius * 2f, outerRadius * 2f)

        // 1. Traccia esterna sottile della sessione
        drawArc(
            color = trackColor.copy(alpha = 0.28f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = ringStroke, cap = StrokeCap.Round)
        )

        if (animatedProgress > 0.002f) {
            drawArc(
                color = accentColor.copy(alpha = 0.80f),
                startAngle = -90f,
                sweepAngle = 360f * animatedProgress,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = ringStroke, cap = StrokeCap.Round)
            )
            if (!isInitialState && !isOvertime && animatedProgress < 0.995f) {
                val tipRad = ((-90f + 360f * animatedProgress) * PI / 180.0)
                val tipOffset = Offset(
                    x = center.x + (outerRadius * cos(tipRad)).toFloat(),
                    y = center.y + (outerRadius * sin(tipRad)).toFloat()
                )
                drawCircle(
                    color = rimLightColor.copy(alpha = 0.9f),
                    radius = ringStroke * 0.95f,
                    center = tipOffset
                )
            }
        }

        // 2. Geometria del Vaso di Quiete (Kumbha)
        val vesselW = diameter * 0.56f
        val vesselH = diameter * 0.62f
        val vesselTop = center.y - vesselH * 0.49f
        val vesselBottom = vesselTop + vesselH
        val vesselCenterX = center.x

        val neckHalfW = vesselW * 0.22f
        val lipHalfW = vesselW * 0.28f
        val bellyHalfW = vesselW * 0.49f
        val baseHalfW = vesselW * 0.26f

        val lipY = vesselTop
        val neckY = vesselTop + vesselH * 0.17f
        val bellyY = vesselTop + vesselH * 0.57f
        val footY = vesselBottom

        val haloRadius = (vesselW * (0.72f + 0.14f * animatedExpansion)).coerceAtMost(outerRadius * 0.94f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.14f + 0.12f * animatedExpansion),
                    tertiaryColor.copy(alpha = 0.05f + 0.04f * animatedExpansion),
                    Color.Transparent
                ),
                center = Offset(vesselCenterX, center.y + vesselH * 0.04f),
                radius = haloRadius
            ),
            radius = haloRadius,
            center = Offset(vesselCenterX, center.y + vesselH * 0.04f)
        )

        fun buildVesselContour(path: Path, closeTop: Boolean) {
            path.reset()
            path.moveTo(vesselCenterX - lipHalfW, lipY)
            path.cubicTo(
                vesselCenterX - neckHalfW * 0.95f, neckY * 0.65f + lipY * 0.35f,
                vesselCenterX - neckHalfW * 1.05f, neckY,
                vesselCenterX - neckHalfW, neckY
            )
            path.cubicTo(
                vesselCenterX - bellyHalfW * 1.04f, vesselTop + vesselH * 0.30f,
                vesselCenterX - bellyHalfW * 1.08f, bellyY,
                vesselCenterX - bellyHalfW * 0.88f, vesselTop + vesselH * 0.78f
            )
            path.cubicTo(
                vesselCenterX - bellyHalfW * 0.66f, vesselTop + vesselH * 0.95f,
                vesselCenterX - baseHalfW * 1.15f, footY,
                vesselCenterX - baseHalfW, footY
            )
            path.quadraticTo(vesselCenterX, footY + vesselH * 0.025f, vesselCenterX + baseHalfW, footY)
            path.cubicTo(
                vesselCenterX + baseHalfW * 1.15f, footY,
                vesselCenterX + bellyHalfW * 0.66f, vesselTop + vesselH * 0.95f,
                vesselCenterX + bellyHalfW * 0.88f, vesselTop + vesselH * 0.78f
            )
            path.cubicTo(
                vesselCenterX + bellyHalfW * 1.08f, bellyY,
                vesselCenterX + bellyHalfW * 1.04f, vesselTop + vesselH * 0.30f,
                vesselCenterX + neckHalfW, neckY
            )
            path.cubicTo(
                vesselCenterX + neckHalfW * 1.05f, neckY,
                vesselCenterX + neckHalfW * 0.95f, neckY * 0.65f + lipY * 0.35f,
                vesselCenterX + lipHalfW, lipY
            )
            if (closeTop) path.close()
        }

        buildVesselContour(vesselInteriorPath, closeTop = true)
        buildVesselContour(vesselOpenStrokePath, closeTop = false)

        // 3. Riempimento interno clippato al vaso
        val fillableBottom = footY + vesselH * 0.02f
        val fillableTop = neckY + vesselH * 0.04f
        val fillLevelFraction = (0.12f + 0.82f * animatedExpansion).coerceIn(0.08f, 0.96f)
        val surfaceY = fillableBottom - (fillableBottom - fillableTop) * fillLevelFraction

        clipPath(vesselInteriorPath) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.05f),
                        accentColor.copy(alpha = 0.11f)
                    ),
                    startY = vesselTop,
                    endY = footY
                ),
                topLeft = Offset(vesselCenterX - bellyHalfW * 1.2f, vesselTop),
                size = Size(bellyHalfW * 2.4f, vesselH * 1.05f)
            )

            val liquidHeight = (fillableBottom - surfaceY).coerceAtLeast(1f)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (isHoldPhase) 0.50f else 0.40f),
                        accentColor.copy(alpha = 0.28f),
                        tertiaryColor.copy(alpha = 0.20f)
                    ),
                    startY = surfaceY,
                    endY = fillableBottom
                ),
                topLeft = Offset(vesselCenterX - bellyHalfW * 1.2f, surfaceY),
                size = Size(bellyHalfW * 2.4f, liquidHeight)
            )

            val meniscusSag = if (isHoldPhase) 0f else vesselH * 0.012f * (0.5f - animatedExpansion)
            meniscusPath.reset()
            meniscusPath.moveTo(vesselCenterX - bellyHalfW * 1.1f, surfaceY)
            meniscusPath.quadraticTo(
                vesselCenterX,
                surfaceY + meniscusSag,
                vesselCenterX + bellyHalfW * 1.1f,
                surfaceY
            )
            drawPath(
                path = meniscusPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        rimLightColor.copy(alpha = if (isHoldPhase) 0.88f else 0.62f),
                        accentColor.copy(alpha = if (isHoldPhase) 0.95f else 0.72f),
                        rimLightColor.copy(alpha = if (isHoldPhase) 0.88f else 0.62f),
                        Color.Transparent
                    ),
                    startX = vesselCenterX - bellyHalfW,
                    endX = vesselCenterX + bellyHalfW
                ),
                style = Stroke(
                    width = (diameter * if (isHoldPhase) 0.011f else 0.008f).coerceAtLeast(1.5.dp.toPx()),
                    cap = StrokeCap.Round
                )
            )

            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        rimLightColor.copy(alpha = if (isHoldPhase) 0.22f else 0.14f),
                        Color.Transparent
                    ),
                    startY = surfaceY,
                    endY = surfaceY + vesselH * 0.09f
                ),
                topLeft = Offset(vesselCenterX - bellyHalfW, surfaceY),
                size = Size(bellyHalfW * 2f, vesselH * 0.09f)
            )

            val moteCount = 6
            val moteAlphaBoost = if (isExhalePhase) 1.25f else 0.85f
            for (i in 0 until moteCount) {
                val localT = (motePhase + i * 0.173f) % 1f
                val driftY = surfaceY - localT * (surfaceY - lipY + vesselH * 0.04f).coerceAtLeast(vesselH * 0.15f)
                val spreadRatio = (0.18f + 0.45f * (1f - localT)).coerceIn(0.12f, 0.62f)
                val xPhase = sin((localT * 2.0 * PI + i * 1.7)).toFloat()
                val driftX = vesselCenterX + xPhase * bellyHalfW * spreadRatio
                val fade = (sin(localT * PI).toFloat()).coerceIn(0f, 1f)
                val moteRadius = (diameter * (0.0055f + 0.003f * (1f - localT))).coerceAtLeast(1.2.dp.toPx())
                drawCircle(
                    color = rimLightColor.copy(alpha = (0.42f * fade * moteAlphaBoost).coerceIn(0f, 0.7f)),
                    radius = moteRadius,
                    center = Offset(driftX, driftY)
                )
            }
        }

        // 4. Contorno calligrafico del vaso + riflesso radente
        val vesselStrokeWidth = (diameter * 0.010f).coerceIn(1.5.dp.toPx(), 2.8.dp.toPx())
        drawPath(
            path = vesselOpenStrokePath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    rimLightColor.copy(alpha = 0.48f),
                    accentColor.copy(alpha = 0.82f),
                    rimLightColor.copy(alpha = 0.56f)
                ),
                startY = lipY,
                endY = footY
            ),
            style = Stroke(
                width = vesselStrokeWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        highlightPath.reset()
        highlightPath.moveTo(vesselCenterX - bellyHalfW * 0.72f, vesselTop + vesselH * 0.37f)
        highlightPath.cubicTo(
            vesselCenterX - bellyHalfW * 0.86f, vesselTop + vesselH * 0.50f,
            vesselCenterX - bellyHalfW * 0.82f, vesselTop + vesselH * 0.68f,
            vesselCenterX - bellyHalfW * 0.62f, vesselTop + vesselH * 0.82f
        )
        drawPath(
            path = highlightPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    rimLightColor.copy(alpha = 0.24f),
                    Color.Transparent
                ),
                startY = vesselTop + vesselH * 0.36f,
                endY = vesselTop + vesselH * 0.83f
            ),
            style = Stroke(width = vesselStrokeWidth * 0.7f, cap = StrokeCap.Round)
        )

        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, trackColor.copy(alpha = 0.35f), Color.Transparent),
                startX = vesselCenterX - baseHalfW * 1.45f,
                endX = vesselCenterX + baseHalfW * 1.45f
            ),
            start = Offset(vesselCenterX - baseHalfW * 1.45f, footY + vesselH * 0.055f),
            end = Offset(vesselCenterX + baseHalfW * 1.45f, footY + vesselH * 0.055f),
            strokeWidth = (diameter * 0.006f).coerceAtLeast(1.dp.toPx()),
            cap = StrokeCap.Round
        )
    }
}

private const val SUMIE_GHOST_SLOTS = 3
private const val SUMIE_MORPH_DURATION_SEC = 0.60f
private const val SUMIE_GHOST_SAMPLE_INTERVAL_SEC = 0.072f
private val SUMIE_GHOST_ALPHAS = floatArrayOf(0.055f, 0.095f, 0.145f)

/**
 * Calcola lo spostamento medio dei giunti principali tra due pose per dosare
 * la scia calligrafica Sumi-e: zero quando la figura è ferma o al picco, morbida in movimento.
 */
private fun measurePoseMotionEnergy(a: BodySilhouettePose, b: BodySilhouettePose): Float {
    val dHead = hypot(a.headCenter.x - b.headCenter.x, a.headCenter.y - b.headCenter.y)
    val dPelvis = hypot(a.pelvis.x - b.pelvis.x, a.pelvis.y - b.pelvis.y)
    val dNearHand = hypot(a.nearArm.end.x - b.nearArm.end.x, a.nearArm.end.y - b.nearArm.end.y)
    val dFarHand = hypot(a.farArm.end.x - b.farArm.end.x, a.farArm.end.y - b.farArm.end.y)
    val dNearFoot = hypot(a.nearLeg.end.x - b.nearLeg.end.x, a.nearLeg.end.y - b.nearLeg.end.y)
    return (dHead + dPelvis + dNearHand + dFarHand + dNearFoot) * 0.2f
}

/**
 * Grafica 2D calligrafica Sumi-e fluida su OLED per i **5 Riti Tibetani**:
 * - **Orologio continuo `withFrameNanos`** ancorato a [FiveRitesEngine]: 60–120 Hz nativi,
 *   zero scatti a 100ms e zero rimbalzo `360° → 0°` sul Rito 1.
 * - **Curve di Bézier organiche** su busto e arti (pennellata affusolata continua con zero
 *   allocazioni `Path` per frame).
 * - **Scia calligrafica d'inchiostro uniforme** (3 velature all'8%–14%) attiva solo in movimento
 *   e riassorbita al picco della posa, identica su tutti e 5 i Riti.
 * - **Morphing fluido (~600ms)** tramite [PoseLibrary.interpolatePose] nei cambi di stato e rito.
 */
@Composable
internal fun FiveRitesPoseGraphic(
    config: FiveRitesConfig,
    snapshot: FiveRitesSnapshot?,
    isRunning: Boolean,
    isInitialState: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    isRenderingPaused: Boolean,
    modifier: Modifier = Modifier,
    previewRiteOverride: TibetanRite? = null
) {
    val stillColors = LocalStillColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val trackColor = MaterialTheme.colorScheme.outline
    val figureNearColor = stillColors.titleColor
    val overtimeColor = stillColors.overtime

    val normConfig = remember(config) { config.normalized() }
    val activeRites = remember(normConfig.riteOneMode) { normConfig.activeRites() }
    val previewRite = previewRiteOverride?.takeIf { it in activeRites }
        ?: activeRites.firstOrNull()
        ?: TibetanRite.RITE_1

    val isRestPreparing = !isInitialState && !isPreparing && !isOvertime &&
        snapshot?.stage == FiveRitesStage.REST && snapshot.isRestPreparing
    val isRestHandsOnHips = !isInitialState && !isPreparing && !isOvertime &&
        ((snapshot?.stage == FiveRitesStage.REST && !snapshot.isRestPreparing) ||
            snapshot?.stage == FiveRitesStage.COMPLETED)
    val isRestStage = isRestHandsOnHips || isRestPreparing

    val displayedRite: TibetanRite? = when {
        isPreparing || isOvertime || isRestHandsOnHips -> null
        isRestPreparing -> snapshot.nextRite ?: snapshot.currentRite
        isInitialState || snapshot == null -> previewRite
        else -> snapshot.currentRite
    }

    val latestConfig by rememberUpdatedState(normConfig)
    val latestSnapshot by rememberUpdatedState(snapshot)
    val latestIsRunning by rememberUpdatedState(isRunning)
    val latestIsInitial by rememberUpdatedState(isInitialState)
    val latestIsPreparing by rememberUpdatedState(isPreparing)
    val latestIsOvertime by rememberUpdatedState(isOvertime)
    val latestIsRestHandsOnHips by rememberUpdatedState(isRestHandsOnHips)
    val latestIsRestPreparing by rememberUpdatedState(isRestPreparing)
    val latestDisplayedRite by rememberUpdatedState(displayedRite)

    // Ancora temporale per FiveRitesEngine.evaluate a frame rate nativo
    val clockAnchor = remember { LongArray(2) }
    val lastSnapElapsed = remember { LongArray(1) { Long.MIN_VALUE } }
    SideEffect {
        val snapElapsed = snapshot?.elapsedMs
        if (snapElapsed != null && snapElapsed != lastSnapElapsed[0]) {
            lastSnapElapsed[0] = snapElapsed
            clockAnchor[0] = snapElapsed
            clockAnchor[1] = System.nanoTime()
        }
    }

    fun evaluateTargetPose(
        phase: Float,
        rite: TibetanRite?,
        rest: Boolean,
        restPreparing: Boolean,
        prepOrOver: Boolean
    ): BodySilhouettePose {
        return when {
            restPreparing && rite != null -> PoseLibrary.evaluateRitePose(rite, 0f)
            rest -> PoseLibrary.restHandsOnHipsPose(breathWave = phase)
            prepOrOver -> PoseLibrary.neutralStandingPose(breathWave = phase)
            rite != null -> PoseLibrary.evaluateRitePose(rite, phase)
            else -> PoseLibrary.neutralStandingPose(breathWave = phase)
        }
    }

    val initialPose = remember(previewRite) {
        PoseLibrary.evaluateRitePose(previewRite, 0.35f)
    }

    var renderedPose by remember { mutableStateOf(initialPose) }
    var renderedBreathWave by remember { mutableFloatStateOf(0.35f) }
    var liveSnapshotForRing by remember { mutableStateOf(snapshot) }
    var ghostMotionEnergy by remember { mutableFloatStateOf(0f) }
    // Ring buffer pre-allocato di 3 pose fantasma + contatore revisione
    val ghostBuffer = remember { arrayOfNulls<BodySilhouettePose>(SUMIE_GHOST_SLOTS) }
    var ghostHead by remember { mutableIntStateOf(0) }

    val transitionKey = remember(displayedRite, isRestHandsOnHips, isRestPreparing, isPreparing, isOvertime) {
        Triple(displayedRite, isRestHandsOnHips to isRestPreparing, isPreparing || isOvertime)
    }
    val latestTransitionKey by rememberUpdatedState(transitionKey)

    val shouldAnimate = !isRenderingPaused && (isInitialState || isRunning || isPreparing || isOvertime || isRestStage)

    // Posa statica pura (calcolata senza mutare MutableState durante la composizione)
    val staticPhase = when {
        isInitialState -> if (previewRite == TibetanRite.RITE_1) 0.18f else 0.35f
        isRestPreparing -> 0f
        isPreparing || isOvertime || isRestHandsOnHips -> 0.45f
        snapshot != null -> snapshot.movementPhase
        else -> 0.35f
    }
    val staticPose = if (!shouldAnimate) {
        evaluateTargetPose(
            phase = staticPhase,
            rite = displayedRite,
            rest = isRestHandsOnHips,
            restPreparing = isRestPreparing,
            prepOrOver = isPreparing || isOvertime
        )
    } else {
        null
    }

    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) {
            for (i in 0 until SUMIE_GHOST_SLOTS) {
                ghostBuffer[i] = null
            }
            ghostMotionEnergy = 0f
            return@LaunchedEffect
        }
        var prevFrameNanos = 0L
        var idleClockSec = 0f
        var ghostSampleAccumSec = 0f
        var prevTransitionKey = latestTransitionKey
        var morphFromPose: BodySilhouettePose? = null
        var morphElapsedSec = SUMIE_MORPH_DURATION_SEC

        while (true) {
            withFrameNanos { frameNanos ->
                val dtSec = if (prevFrameNanos == 0L) {
                    0f
                } else {
                    ((frameNanos - prevFrameNanos).coerceIn(0L, 100_000_000L) / 1_000_000_000f)
                }
                prevFrameNanos = frameNanos
                idleClockSec += dtSec

                val currentKey = latestTransitionKey
                if (currentKey != prevTransitionKey) {
                    morphFromPose = renderedPose
                    morphElapsedSec = 0f
                    prevTransitionKey = currentKey
                    for (i in 0 until SUMIE_GHOST_SLOTS) {
                        ghostBuffer[i] = null
                    }
                    ghostMotionEnergy = 0f
                }

                val cfg = latestConfig
                val snap = latestSnapshot
                val running = latestIsRunning
                val initial = latestIsInitial
                val prep = latestIsPreparing
                val over = latestIsOvertime
                val restHandsOnHips = latestIsRestHandsOnHips
                val restPrep = latestIsRestPreparing
                val rite = latestDisplayedRite

                val evalSnap: FiveRitesSnapshot? = if (running && !prep && !over && snap != null && clockAnchor[1] > 0L) {
                    val extraMs = ((frameNanos - clockAnchor[1]) / 1_000_000L).coerceIn(0L, 180L)
                    FiveRitesEngine.evaluate(cfg, clockAnchor[0] + extraMs)
                } else {
                    snap
                }
                liveSnapshotForRing = evalSnap

                val liveRestPreparing = !initial && !prep && !over && evalSnap != null &&
                    evalSnap.stage == FiveRitesStage.REST && evalSnap.isRestPreparing
                val liveRestHandsOnHips = !initial && !prep && !over && evalSnap != null &&
                    ((evalSnap.stage == FiveRitesStage.REST && !evalSnap.isRestPreparing) ||
                        evalSnap.stage == FiveRitesStage.COMPLETED)
                val isActiveLiveRite = !initial && !prep && !over && evalSnap != null &&
                    evalSnap.stage == FiveRitesStage.ACTIVE_RITE

                val phase: Float = when {
                    isActiveLiveRite -> evalSnap.movementPhase.coerceIn(0f, 1f)
                    liveRestPreparing -> 0f
                    initial && rite == TibetanRite.RITE_1 -> {
                        // Rotazione continua senza rimbalzo 360° -> 0° nella preview del Rito 1
                        (idleClockSec / 3.8f) % 1f
                    }
                    initial -> {
                        // Ciclo calmo sinusoidale per i Riti 2-5 in anteprima
                        (0.5f - 0.5f * cos(idleClockSec * 1.38f)) * 0.90f
                    }
                    else -> {
                        // Onda respiratoria morbida in preparazione / pausa / extra
                        0.5f - 0.5f * cos(idleClockSec * 1.42f)
                    }
                }

                val effectiveRestPreparing = if (evalSnap != null && !initial && !prep && !over) {
                    liveRestPreparing
                } else {
                    restPrep
                }
                val effectiveRestHandsOnHips = if (evalSnap != null && !initial && !prep && !over) {
                    liveRestHandsOnHips
                } else {
                    restHandsOnHips
                }
                val effectiveRite = when {
                    isActiveLiveRite -> evalSnap.currentRite
                    effectiveRestPreparing -> evalSnap?.nextRite ?: evalSnap?.currentRite ?: rite
                    else -> rite
                }

                val targetPose = evaluateTargetPose(
                    phase = phase,
                    rite = effectiveRite,
                    rest = effectiveRestHandsOnHips,
                    restPreparing = effectiveRestPreparing,
                    prepOrOver = prep || over
                )

                val currentMorphFrom = morphFromPose
                val currentPose = if (currentMorphFrom != null && morphElapsedSec < SUMIE_MORPH_DURATION_SEC) {
                    morphElapsedSec = (morphElapsedSec + dtSec).coerceAtMost(SUMIE_MORPH_DURATION_SEC)
                    val u = (morphElapsedSec / SUMIE_MORPH_DURATION_SEC).coerceIn(0f, 1f)
                    val smoothT = u * u * (3f - 2f * u)
                    val blended = PoseLibrary.interpolatePose(currentMorphFrom, targetPose, smoothT)
                    if (u >= 1f) {
                        morphFromPose = null
                    }
                    blended
                } else {
                    targetPose
                }

                // Campiona la scia Sumi-e a intervalli regolari durante il movimento attivo
                ghostSampleAccumSec += dtSec
                if (ghostSampleAccumSec >= SUMIE_GHOST_SAMPLE_INTERVAL_SEC) {
                    ghostSampleAccumSec = 0f
                    ghostBuffer[ghostHead] = renderedPose
                    ghostHead = (ghostHead + 1) % SUMIE_GHOST_SLOTS
                }

                // Calcola l'energia di movimento reale rispetto alla posa fantasma più vecchia disponibile
                val oldestGhost = ghostBuffer[ghostHead]
                    ?: ghostBuffer[(ghostHead + SUMIE_GHOST_SLOTS - 1) % SUMIE_GHOST_SLOTS]
                val rawEnergy = if (oldestGhost != null && !effectiveRestHandsOnHips && !effectiveRestPreparing && !prep && !over) {
                    val disp = measurePoseMotionEnergy(currentPose, oldestGhost)
                    ((disp - 0.0045f) / 0.036f).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val energyAlpha = if (dtSec <= 0f) 1f else (dtSec * 8.5f).coerceIn(0.05f, 1f)
                ghostMotionEnergy += (rawEnergy - ghostMotionEnergy) * energyAlpha

                renderedPose = currentPose
                renderedBreathWave = phase
            }
        }
    }

    val displayPose = staticPose ?: renderedPose
    val displayBreathWave = if (shouldAnimate) renderedBreathWave else staticPhase
    val displaySnapshot = if (shouldAnimate) liveSnapshotForRing else snapshot

    val accentColor = when {
        isPreparing -> tertiaryColor
        isOvertime -> overtimeColor
        isRestStage -> tertiaryColor
        else -> primaryColor
    }

    // Path unico riutilizzato per zero allocazioni nel Canvas DrawScope
    val scratchPath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val diameter = size.minDimension
        if (diameter <= 0f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val ringStroke = (diameter * 0.018f).coerceIn(2.2.dp.toPx(), 4.5.dp.toPx())
        val outerRadius = diameter * 0.472f

        // 1. Anello Sigillo Zen a 5 archi con nodi discreti
        drawZenSealRitesRing(
            center = center,
            radius = outerRadius,
            strokeWidth = ringStroke,
            activeRites = activeRites,
            snapshot = displaySnapshot,
            highlightedPreviewRite = if (isInitialState) previewRite else null,
            isInitialState = isInitialState,
            isOvertime = isOvertime,
            trackColor = trackColor,
            completedColor = if (isOvertime) overtimeColor else primaryColor,
            activeColor = accentColor,
            nodeHighlightColor = figureNearColor
        )

        // 2. Palco calligrafico interno all'anello
        val stageSide = outerRadius * 1.58f
        val stageRect = Rect(
            offset = Offset(center.x - stageSide / 2f, center.y - stageSide / 2f),
            size = Size(stageSide, stageSide)
        )

        // 3. Scia Sumi-e uniforme (3 velature d'inchiostro a bassissima opacità, visibili solo in movimento)
        if (shouldAnimate && ghostMotionEnergy > 0.04f && !isRestStage && !isPreparing && !isOvertime) {
            for (age in 0 until SUMIE_GHOST_SLOTS) {
                val idx = (ghostHead + age) % SUMIE_GHOST_SLOTS
                val ghostPose = ghostBuffer[idx] ?: continue
                val ghostAlpha = (SUMIE_GHOST_ALPHAS[age] * ghostMotionEnergy).coerceIn(0f, 0.16f)
                if (ghostAlpha > 0.012f) {
                    drawSumiEGhostSilhouette(
                        pose = ghostPose,
                        stageRect = stageRect,
                        inkColor = primaryColor.copy(alpha = ghostAlpha),
                        scratchPath = scratchPath
                    )
                }
            }
        }

        // 4. Figura calligrafica principale con curve di Bézier organiche
        drawCalligraphicSumiEPose(
            pose = displayPose,
            stageRect = stageRect,
            nearColor = figureNearColor,
            primaryWashColor = primaryColor,
            tertiaryWashColor = tertiaryColor,
            farColor = figureNearColor.copy(alpha = (displayPose.farLayerAlpha * 0.62f).coerceIn(0.24f, 0.62f)),
            groundColor = trackColor.copy(alpha = 0.42f),
            accentGlowColor = accentColor,
            isRiteOneSpin = displayedRite == TibetanRite.RITE_1 && !isRestPreparing,
            isRestBreathAura = isRestHandsOnHips,
            restBreathWave = displayBreathWave,
            scratchPath = scratchPath
        )
    }
}

private fun DrawScope.drawZenSealRitesRing(
    center: Offset,
    radius: Float,
    strokeWidth: Float,
    activeRites: List<TibetanRite>,
    snapshot: FiveRitesSnapshot?,
    highlightedPreviewRite: TibetanRite?,
    isInitialState: Boolean,
    isOvertime: Boolean,
    trackColor: Color,
    completedColor: Color,
    activeColor: Color,
    nodeHighlightColor: Color
) {
    val count = activeRites.size.coerceAtLeast(1)
    val gapDegrees = 10f
    val segmentSpan = (360f - gapDegrees * count) / count
    val arcTopLeft = Offset(center.x - radius, center.y - radius)
    val arcSize = Size(radius * 2f, radius * 2f)
    val strokeStyle = Stroke(width = strokeWidth, cap = StrokeCap.Round)

    activeRites.forEachIndexed { index, rite ->
        val startAngle = -90f + index * (segmentSpan + gapDegrees) + gapDegrees / 2f
        val isPreviewSelected = isInitialState && rite == highlightedPreviewRite
        val isCompleted = isOvertime || (snapshot?.isRiteCompleted(rite) == true)
        val isActive = !isInitialState &&
            snapshot?.stage == FiveRitesStage.ACTIVE_RITE &&
            snapshot.currentRite == rite

        drawArc(
            color = if (isPreviewSelected) {
                activeColor.copy(alpha = 0.55f)
            } else {
                trackColor.copy(alpha = 0.28f)
            },
            startAngle = startAngle,
            sweepAngle = segmentSpan,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = strokeStyle
        )

        val fillFraction = when {
            isOvertime -> 1f
            isInitialState || snapshot == null -> if (isPreviewSelected) 1f else 0f
            isCompleted -> 1f
            isActive -> {
                if (snapshot.isTimedRite) {
                    val totalMs = snapshot.totalDurationMs.coerceAtLeast(1L)
                    (1f - snapshot.stageRemainingMs.toFloat() / totalMs.toFloat()).coerceIn(0.08f, 1f)
                } else {
                    val target = snapshot.targetReps.coerceAtLeast(1)
                    val completedReps = (snapshot.currentRep - 1).coerceAtLeast(0)
                    ((completedReps + snapshot.repProgress) / target.toFloat()).coerceIn(0.06f, 1f)
                }
            }
            else -> 0f
        }

        if (fillFraction > 0.005f) {
            drawArc(
                color = when {
                    isPreviewSelected -> activeColor.copy(alpha = 0.85f)
                    isCompleted -> completedColor
                    else -> activeColor
                },
                startAngle = startAngle,
                sweepAngle = segmentSpan * fillFraction,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = strokeStyle
            )
        }

        val nodeRad = (startAngle * PI / 180.0)
        val nodeCenter = Offset(
            x = center.x + (radius * cos(nodeRad)).toFloat(),
            y = center.y + (radius * sin(nodeRad)).toFloat()
        )
        val nodeActive = isPreviewSelected || isActive || isCompleted
        drawCircle(
            color = if (nodeActive) {
                nodeHighlightColor.copy(alpha = 0.90f)
            } else {
                trackColor.copy(alpha = 0.45f)
            },
            radius = if (nodeActive) strokeWidth * 0.88f else strokeWidth * 0.55f,
            center = nodeCenter
        )
    }
}

/**
 * Velatura d'inchiostro Sumi-e ultraleggera usata per la scia di movimento uniforme sui 5 Riti.
 */
private fun DrawScope.drawSumiEGhostSilhouette(
    pose: BodySilhouettePose,
    stageRect: Rect,
    inkColor: Color,
    scratchPath: Path
) {
    fun pt(p: PosePoint): Offset = Offset(
        x = stageRect.left + p.x.coerceIn(0f, 1f) * stageRect.width,
        y = stageRect.top + p.y.coerceIn(0f, 1f) * stageRect.height
    )

    val unit = stageRect.width.coerceAtLeast(1f)
    val softInk = inkColor.copy(alpha = inkColor.alpha * 0.72f)

    drawOrganicCalligraphicLimb(pose.farLeg, ::pt, softInk, unit * 0.044f, unit * 0.032f, unit * 0.020f, unit * 0.015f, scratchPath)
    drawOrganicCalligraphicLimb(pose.farArm, ::pt, softInk, unit * 0.032f, unit * 0.024f, unit * 0.017f, unit * 0.013f, scratchPath)
    drawOrganicCalligraphicLimb(pose.nearLeg, ::pt, inkColor, unit * 0.046f, unit * 0.033f, unit * 0.021f, unit * 0.016f, scratchPath)
    drawOrganicCalligraphicLimb(pose.nearArm, ::pt, inkColor, unit * 0.033f, unit * 0.025f, unit * 0.018f, unit * 0.013f, scratchPath)

    // Pennellata spinale fluida nel fantasma
    val p0 = pt(pose.pelvis)
    val p1 = pt(pose.lowerBack)
    val p2 = pt(pose.upperBack)
    val p3 = pt(pose.shoulders)
    scratchPath.reset()
    scratchPath.moveTo(p0.x, p0.y)
    scratchPath.cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)
    drawPath(
        path = scratchPath,
        color = inkColor,
        style = Stroke(
            width = (unit * 0.058f * pose.torsoWidthScale.coerceIn(0.45f, 1.15f)).coerceAtLeast(2f),
            cap = StrokeCap.Round
        )
    )
    drawCircle(
        color = inkColor,
        radius = (pose.headRadius * unit * 0.92f).coerceAtLeast(3f),
        center = pt(pose.headCenter)
    )
}

/**
 * Renderizza una [BodySilhouettePose] in stile **Tavola Calligrafica / Sumi-e luminoso su OLED**:
 * - Pennellate organiche a curve di Bézier su arti e busto (zero segmenti spezzati rigidi).
 * - Busto scolpito attorno alla curva spinale con velatura calda, rim-light e 4 punti monocromatici.
 * - Traccia minimale nella sabbia per il Rito 1 e aura respiratoria toracica durante la pausa.
 */
internal fun DrawScope.drawCalligraphicSumiEPose(
    pose: BodySilhouettePose,
    stageRect: Rect,
    nearColor: Color,
    primaryWashColor: Color,
    tertiaryWashColor: Color,
    farColor: Color,
    groundColor: Color,
    accentGlowColor: Color,
    isRiteOneSpin: Boolean = false,
    isRestBreathAura: Boolean = false,
    restBreathWave: Float = 0.5f,
    scratchPath: Path = Path()
) {
    fun pt(p: PosePoint): Offset = Offset(
        x = stageRect.left + p.x.coerceIn(0f, 1f) * stageRect.width,
        y = stageRect.top + p.y.coerceIn(0f, 1f) * stageRect.height
    )

    val unit = stageRect.width.coerceAtLeast(1f)
    val groundPxY = stageRect.top + pose.groundY.coerceIn(0.1f, 0.96f) * stageRect.height

    // 1. Orizzonte tappetino + leggera ombra morbida sotto il baricentro della figura
    val pelvisPx = pt(pose.pelvis)
    val shadowHalfW = unit * 0.30f
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                accentGlowColor.copy(alpha = 0.16f),
                Color.Transparent
            ),
            center = Offset(pelvisPx.x, groundPxY),
            radius = shadowHalfW
        ),
        topLeft = Offset(pelvisPx.x - shadowHalfW, groundPxY - unit * 0.022f),
        size = Size(shadowHalfW * 2f, unit * 0.044f)
    )
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, groundColor, groundColor, Color.Transparent),
            startX = stageRect.left + unit * 0.06f,
            endX = stageRect.right - unit * 0.06f
        ),
        start = Offset(stageRect.left + unit * 0.06f, groundPxY),
        end = Offset(stageRect.right - unit * 0.06f, groundPxY),
        strokeWidth = (unit * 0.0075f).coerceAtLeast(1.dp.toPx()),
        cap = StrokeCap.Round
    )

    // 2. Effetti tradizionali minimali per Rito 1 (traccia nella sabbia) e Pausa (aura respiro)
    if (isRiteOneSpin) {
        val orbitRx = unit * 0.25f
        val orbitRy = unit * 0.045f
        drawOval(
            color = accentGlowColor.copy(alpha = 0.28f),
            topLeft = Offset(stageRect.center.x - orbitRx, groundPxY - orbitRy * 0.65f),
            size = Size(orbitRx * 2f, orbitRy * 2f),
            style = Stroke(width = (unit * 0.007f).coerceAtLeast(1.dp.toPx()))
        )
    }

    if (isRestBreathAura) {
        val chestPx = pt(pose.upperBack)
        val auraR = unit * (0.12f + 0.07f * restBreathWave)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentGlowColor.copy(alpha = 0.24f + 0.12f * restBreathWave),
                    accentGlowColor.copy(alpha = 0.07f),
                    Color.Transparent
                ),
                center = chestPx,
                radius = auraR * 1.45f
            ),
            radius = auraR * 1.45f,
            center = chestPx
        )
        drawCircle(
            color = accentGlowColor.copy(alpha = 0.28f + 0.16f * restBreathWave),
            radius = auraR,
            center = chestPx,
            style = Stroke(width = (unit * 0.006f).coerceAtLeast(1.dp.toPx()))
        )
    }

    // 3. Piano posteriore (profondità `far`, pennellate calligrafiche organiche)
    drawOrganicCalligraphicLimb(
        limb = pose.farLeg,
        project = ::pt,
        color = farColor,
        rootWidth = unit * 0.050f,
        midWidth = unit * 0.036f,
        endWidth = unit * 0.023f,
        tipWidth = unit * 0.018f,
        scratchPath = scratchPath
    )
    drawOrganicCalligraphicLimb(
        limb = pose.farArm,
        project = ::pt,
        color = farColor,
        rootWidth = unit * 0.036f,
        midWidth = unit * 0.027f,
        endWidth = unit * 0.019f,
        tipWidth = unit * 0.015f,
        scratchPath = scratchPath
    )

    // 4. Busto calligrafico curvo (velatura calda + rim-light + 4 punti spinali monocromatici)
    drawCalligraphicTorso(
        pelvis = pelvisPx,
        lowerBack = pt(pose.lowerBack),
        upperBack = pt(pose.upperBack),
        shoulders = pt(pose.shoulders),
        unit = unit,
        torsoWidthScale = pose.torsoWidthScale.coerceIn(0.45f, 1.15f),
        primaryWashColor = primaryWashColor,
        tertiaryWashColor = tertiaryWashColor,
        rimColor = nearColor.copy(alpha = 0.60f),
        spineDotColor = nearColor.copy(alpha = 0.72f),
        scratchPath = scratchPath
    )

    // 5. Collo affusolato e testa con lieve aura/riflesso
    val shouldersPx = pt(pose.shoulders)
    val neckPx = pt(pose.neck)
    val headPx = pt(pose.headCenter)
    val headRadiusPx = (pose.headRadius * unit).coerceAtLeast(4f)

    drawOrganicBrushSegment(
        start = shouldersPx,
        end = neckPx,
        startWidth = unit * 0.030f,
        endWidth = unit * 0.022f,
        color = nearColor.copy(alpha = 0.90f),
        bellyBulge = 0.06f,
        scratchPath = scratchPath
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accentGlowColor.copy(alpha = 0.24f),
                Color.Transparent
            ),
            center = headPx,
            radius = headRadiusPx * 1.85f
        ),
        radius = headRadiusPx * 1.85f,
        center = headPx
    )
    drawCircle(
        color = nearColor.copy(alpha = 0.95f),
        radius = headRadiusPx,
        center = headPx
    )
    drawArc(
        color = primaryWashColor.copy(alpha = 0.45f),
        startAngle = -140f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(headPx.x - headRadiusPx * 0.78f, headPx.y - headRadiusPx * 0.78f),
        size = Size(headRadiusPx * 1.56f, headRadiusPx * 1.56f),
        style = Stroke(width = (unit * 0.006f).coerceAtLeast(1f), cap = StrokeCap.Round)
    )

    // 6. Piano anteriore (profondità `near`, pennellate organiche nitide)
    drawOrganicCalligraphicLimb(
        limb = pose.nearLeg,
        project = ::pt,
        color = nearColor,
        rootWidth = unit * 0.052f,
        midWidth = unit * 0.037f,
        endWidth = unit * 0.024f,
        tipWidth = unit * 0.019f,
        scratchPath = scratchPath
    )
    drawOrganicCalligraphicLimb(
        limb = pose.nearArm,
        project = ::pt,
        color = nearColor,
        rootWidth = unit * 0.037f,
        midWidth = unit * 0.028f,
        endWidth = unit * 0.020f,
        tipWidth = unit * 0.015f,
        scratchPath = scratchPath
    )
}

/**
 * Disegna un segmento anatomico con **curve di Bézier organiche** a ventre calligrafico
 * (pennellata Sumi-e morbida, riutilizzando `scratchPath` per zero allocazioni).
 */
private fun DrawScope.drawOrganicBrushSegment(
    start: Offset,
    end: Offset,
    startWidth: Float,
    endWidth: Float,
    color: Color,
    bellyBulge: Float,
    scratchPath: Path
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = hypot(dx, dy)
    val rStart = (startWidth * 0.5f).coerceAtLeast(1f)
    val rEnd = (endWidth * 0.5f).coerceAtLeast(1f)

    if (len < 0.5f) {
        drawCircle(color = color, radius = maxOf(rStart, rEnd), center = start)
        return
    }

    val nx = -dy / len
    val ny = dx / len
    val rMid = ((rStart + rEnd) * 0.5f) * (1f + bellyBulge)

    // Punti di controllo cubic Bézier morbidi (pancia muscolare leggermente verso il 38% prossimale)
    val c1x = start.x + dx * 0.36f
    val c1y = start.y + dy * 0.36f
    val c2x = start.x + dx * 0.72f
    val c2y = start.y + dy * 0.72f
    val rC1 = rStart * 0.42f + rMid * 0.58f
    val rC2 = rMid * 0.52f + rEnd * 0.48f

    scratchPath.reset()
    scratchPath.moveTo(start.x + nx * rStart, start.y + ny * rStart)
    scratchPath.cubicTo(
        c1x + nx * rC1, c1y + ny * rC1,
        c2x + nx * rC2, c2y + ny * rC2,
        end.x + nx * rEnd, end.y + ny * rEnd
    )
    scratchPath.quadraticTo(
        end.x + (dx / len) * rEnd * 0.35f,
        end.y + (dy / len) * rEnd * 0.35f,
        end.x - nx * rEnd,
        end.y - ny * rEnd
    )
    scratchPath.cubicTo(
        c2x - nx * rC2, c2y - ny * rC2,
        c1x - nx * rC1, c1y - ny * rC1,
        start.x - nx * rStart, start.y - ny * rStart
    )
    scratchPath.quadraticTo(
        start.x - (dx / len) * rStart * 0.35f,
        start.y - (dy / len) * rStart * 0.35f,
        start.x + nx * rStart,
        start.y + ny * rStart
    )
    scratchPath.close()

    drawPath(path = scratchPath, color = color)
    drawCircle(color = color, radius = rStart * 0.96f, center = start)
    drawCircle(color = color, radius = rEnd * 0.96f, center = end)
}

/**
 * Disegna un intero arto (root -> mid -> end -> tip) con curva continua sul giunto intermedio
 * per un tratto fluido Sumi-e senza spigoli al gomito o al ginocchio.
 */
private fun DrawScope.drawOrganicCalligraphicLimb(
    limb: PoseLimb,
    project: (PosePoint) -> Offset,
    color: Color,
    rootWidth: Float,
    midWidth: Float,
    endWidth: Float,
    tipWidth: Float,
    scratchPath: Path
) {
    val root = project(limb.root)
    val mid = project(limb.mid)
    val end = project(limb.end)

    drawOrganicBrushSegment(root, mid, rootWidth, midWidth, color, bellyBulge = 0.12f, scratchPath = scratchPath)
    drawOrganicBrushSegment(mid, end, midWidth * 0.96f, endWidth, color, bellyBulge = 0.08f, scratchPath = scratchPath)
    limb.tip?.let { footTip ->
        drawOrganicBrushSegment(end, project(footTip), endWidth * 0.92f, tipWidth, color, bellyBulge = 0.04f, scratchPath = scratchPath)
    }
}

private fun DrawScope.drawCalligraphicTorso(
    pelvis: Offset,
    lowerBack: Offset,
    upperBack: Offset,
    shoulders: Offset,
    unit: Float,
    torsoWidthScale: Float,
    primaryWashColor: Color,
    tertiaryWashColor: Color,
    rimColor: Color,
    spineDotColor: Color,
    scratchPath: Path
) {
    val hw0 = unit * 0.041f * torsoWidthScale // bacino
    val hw1 = unit * 0.029f * torsoWidthScale // vita / lombare
    val hw2 = unit * 0.044f * torsoWidthScale // torace
    val hw3 = unit * 0.048f * torsoWidthScale // spalle

    fun normalOf(prev: Offset, next: Offset): Offset {
        val dx = next.x - prev.x
        val dy = next.y - prev.y
        val len = hypot(dx, dy).coerceAtLeast(0.001f)
        return Offset(-dy / len, dx / len)
    }

    val n0 = normalOf(pelvis, lowerBack)
    val n1 = normalOf(pelvis, upperBack)
    val n2 = normalOf(lowerBack, shoulders)
    val n3 = normalOf(upperBack, shoulders)

    val l0 = Offset(pelvis.x + n0.x * hw0, pelvis.y + n0.y * hw0)
    val l1 = Offset(lowerBack.x + n1.x * hw1, lowerBack.y + n1.y * hw1)
    val l2 = Offset(upperBack.x + n2.x * hw2, upperBack.y + n2.y * hw2)
    val l3 = Offset(shoulders.x + n3.x * hw3, shoulders.y + n3.y * hw3)

    val r0 = Offset(pelvis.x - n0.x * hw0, pelvis.y - n0.y * hw0)
    val r1 = Offset(lowerBack.x - n1.x * hw1, lowerBack.y - n1.y * hw1)
    val r2 = Offset(upperBack.x - n2.x * hw2, upperBack.y - n2.y * hw2)
    val r3 = Offset(shoulders.x - n3.x * hw3, shoulders.y - n3.y * hw3)

    scratchPath.reset()
    scratchPath.moveTo(l0.x, l0.y)
    scratchPath.cubicTo(l1.x, l1.y, l2.x, l2.y, l3.x, l3.y)
    scratchPath.quadraticTo(
        (l3.x + r3.x) * 0.5f,
        (l3.y + r3.y) * 0.5f,
        r3.x,
        r3.y
    )
    scratchPath.cubicTo(r2.x, r2.y, r1.x, r1.y, r0.x, r0.y)
    scratchPath.quadraticTo(
        (l0.x + r0.x) * 0.5f,
        (l0.y + r0.y) * 0.5f,
        l0.x,
        l0.y
    )
    scratchPath.close()

    val minY = minOf(pelvis.y, lowerBack.y, upperBack.y, shoulders.y) - unit * 0.04f
    val maxY = maxOf(pelvis.y, lowerBack.y, upperBack.y, shoulders.y) + unit * 0.04f
    drawPath(
        path = scratchPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                primaryWashColor.copy(alpha = 0.86f),
                primaryWashColor.copy(alpha = 0.66f),
                tertiaryWashColor.copy(alpha = 0.54f)
            ),
            startY = minY,
            endY = maxY.coerceAtLeast(minY + 1f)
        )
    )
    drawPath(
        path = scratchPath,
        color = rimColor,
        style = Stroke(width = (unit * 0.0085f).coerceAtLeast(1.1f), join = StrokeJoin.Round)
    )

    // 4 punti monocromatici discreti lungo l'asse spinale
    val dotRadius = (unit * 0.0085f).coerceAtLeast(1.3.dp.toPx())
    drawCircle(color = spineDotColor.copy(alpha = 0.52f), radius = dotRadius, center = pelvis)
    drawCircle(color = spineDotColor.copy(alpha = 0.52f), radius = dotRadius, center = lowerBack)
    drawCircle(color = spineDotColor.copy(alpha = 0.78f), radius = dotRadius * 1.15f, center = upperBack)
    drawCircle(color = spineDotColor.copy(alpha = 0.52f), radius = dotRadius, center = shoulders)
}

@Preview(name = "Kumbhaka Vessel")
@Composable
private fun GuidedBreathingGraphicPreview() {
    StillTheme {
        GuidedBreathingGraphic(
            snapshot = null,
            isRunning = false,
            isInitialState = true,
            isPreparing = false,
            isOvertime = false,
            isRenderingPaused = true
        )
    }
}

@Preview(name = "Five Rites Sumi-e")
@Composable
private fun FiveRitesPoseGraphicPreview() {
    StillTheme {
        FiveRitesPoseGraphic(
            config = FiveRitesConfig(targetReps = 7),
            snapshot = null,
            isRunning = false,
            isInitialState = true,
            isPreparing = false,
            isOvertime = false,
            isRenderingPaused = true,
            previewRiteOverride = TibetanRite.RITE_4
        )
    }
}
