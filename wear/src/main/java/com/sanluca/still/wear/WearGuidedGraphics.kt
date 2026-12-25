@file:Suppress("WearMaterialTheme")

package com.sanluca.still.wear

import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sanluca.still.core.BodySilhouettePose
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.BreathingPhase
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.FiveRitesStage
import com.sanluca.still.core.PoseLibrary
import com.sanluca.still.core.PoseLimb
import com.sanluca.still.core.PosePoint
import com.sanluca.still.core.TibetanRite
import com.sanluca.still.wear.ui.theme.LocalStillColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val WearAmbientArcColor = Color(0xFF7A7A7A)

/**
 * Grafica 2D OLED per la Respirazione Guidata su Wear OS:
 * **Il Vaso di Quiete (*Kumbhaka*)** adattato al quadrante circolare dell'orologio,
 * con anello perimetrale segmentato sul ritmo scelto (`5-5`, `4-4-4-4`, `4-7-8`)
 * e `Path` riutilizzati per zero allocazioni a ogni frame.
 */
@Composable
internal fun WearKumbhakaVesselCanvas(
    pattern: BreathingPattern,
    snapshot: BreathingSnapshot?,
    isAmbient: Boolean,
    ambientOffsetX: Dp,
    ambientOffsetY: Dp,
    isRunning: Boolean,
    isInitialState: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    prepProgress: Float,
    sessionProgress: Float,
    overtimeColor: Color,
    prepColor: Color,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val rimLightColor = LocalStillColors.current.titleColor
    val trackColor = MaterialTheme.colorScheme.outline

    val idleExpansion = if (isInitialState && !isAmbient) {
        val transition = rememberInfiniteTransition(label = "wear_kumbhaka_idle")
        val anim by transition.animateFloat(
            initialValue = 0.24f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wear_kumbhaka_idle_exp"
        )
        anim
    } else {
        0.48f
    }

    val targetExpansion = when {
        isAmbient -> 0.5f
        isInitialState -> idleExpansion
        isPreparing -> 0.30f
        isOvertime -> 0.60f
        snapshot != null -> snapshot.smoothExpansion.coerceIn(0f, 1f)
        else -> 0.48f
    }

    val animatedExpansion by animateFloatAsState(
        targetValue = targetExpansion,
        animationSpec = tween(durationMillis = if (isRunning) 105 else 260, easing = LinearEasing),
        label = "wear_kumbhaka_expansion"
    )

    val isHoldPhase = !isInitialState && !isPreparing && !isOvertime &&
        (snapshot?.phase == BreathingPhase.HOLD_IN || snapshot?.phase == BreathingPhase.HOLD_OUT)

    val accentColor = when {
        isPreparing -> prepColor
        isOvertime -> overtimeColor
        else -> primaryColor
    }

    val vesselInteriorPath = remember { Path() }
    val vesselOpenPath = remember { Path() }
    val meniscusPath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val diameter = minOf(w, h)
        if (diameter <= 0f) return@Canvas

        val shiftPxX = if (isAmbient) ambientOffsetX.toPx() * 0.75f else 0f
        val shiftPxY = if (isAmbient) ambientOffsetY.toPx() * 0.75f else 0f
        val center = Offset(w / 2f + shiftPxX, h / 2f + shiftPxY)

        val outerInset = 4.dp.toPx()
        val arcDiameter = (diameter - outerInset * 2f).coerceAtLeast(10f)
        val arcTopLeft = Offset(center.x - arcDiameter / 2f, center.y - arcDiameter / 2f)
        val arcSize = Size(arcDiameter, arcDiameter)
        val strokeWidthPx = if (isAmbient) 1.5.dp.toPx() else 2.5.dp.toPx()
        val arcStroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)

        // 1. Anello perimetrale
        if (isAmbient) {
            val sweep = when {
                isPreparing -> prepProgress.coerceIn(0f, 1f) * 360f
                isOvertime -> 360f
                else -> sessionProgress.coerceIn(0f, 1f) * 360f
            }
            if (sweep > 0.5f) {
                drawArc(
                    color = WearAmbientArcColor,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = arcStroke
                )
            }
            return@Canvas
        }

        // Segmenti proporzionali al ritmo respiratorio (5-5, 4-4-4-4, 4-7-8) sul perimetro
        val phases = pattern.activePhases()
        val totalCycleSec = pattern.cycleDurationSec.coerceAtLeast(1).toFloat()
        val gapDeg = 7f
        val availableDeg = (360f - gapDeg * phases.size).coerceAtLeast(60f)
        var cursorAngle = -90f + gapDeg / 2f

        for (step in phases) {
            val spanDeg = availableDeg * (step.durationSec.toFloat() / totalCycleSec)
            val isActiveStep = !isInitialState && !isPreparing && !isOvertime && snapshot?.phase == step.phase

            drawArc(
                color = trackColor.copy(alpha = 0.24f),
                startAngle = cursorAngle,
                sweepAngle = spanDeg,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = arcStroke
            )

            val fillFraction = when {
                isOvertime -> 1f
                isPreparing -> prepProgress.coerceIn(0f, 1f)
                isInitialState -> 0.35f
                isActiveStep -> snapshot.phaseProgress.coerceIn(0.06f, 1f)
                else -> 0f
            }

            if (fillFraction > 0.005f) {
                drawArc(
                    color = when {
                        isOvertime -> overtimeColor
                        isPreparing -> prepColor
                        isInitialState -> primaryColor.copy(alpha = 0.45f)
                        else -> accentColor
                    },
                    startAngle = cursorAngle,
                    sweepAngle = spanDeg * fillFraction,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = arcStroke
                )
            }
            cursorAngle += spanDeg + gapDeg
        }

        // 2. Vaso di Quiete (Kumbha) traslucido dietro la lettura centrale
        val vesselW = diameter * 0.48f
        val vesselH = diameter * 0.54f
        val vesselTop = center.y - vesselH * 0.49f
        val vesselBottom = vesselTop + vesselH
        val cx = center.x

        val neckHalfW = vesselW * 0.22f
        val lipHalfW = vesselW * 0.28f
        val bellyHalfW = vesselW * 0.49f
        val baseHalfW = vesselW * 0.26f

        val lipY = vesselTop
        val neckY = vesselTop + vesselH * 0.17f
        val bellyY = vesselTop + vesselH * 0.57f
        val footY = vesselBottom

        val haloRadius = (vesselW * (0.68f + 0.14f * animatedExpansion)).coerceAtMost(arcDiameter * 0.45f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.11f + 0.10f * animatedExpansion),
                    tertiaryColor.copy(alpha = 0.04f + 0.04f * animatedExpansion),
                    Color.Transparent
                ),
                center = Offset(cx, center.y + vesselH * 0.04f),
                radius = haloRadius
            ),
            radius = haloRadius,
            center = Offset(cx, center.y + vesselH * 0.04f)
        )

        vesselInteriorPath.reset()
        vesselInteriorPath.apply {
            moveTo(cx - lipHalfW, lipY)
            cubicTo(
                cx - neckHalfW * 0.95f, neckY * 0.65f + lipY * 0.35f,
                cx - neckHalfW * 1.05f, neckY,
                cx - neckHalfW, neckY
            )
            cubicTo(
                cx - bellyHalfW * 1.04f, vesselTop + vesselH * 0.30f,
                cx - bellyHalfW * 1.08f, bellyY,
                cx - bellyHalfW * 0.88f, vesselTop + vesselH * 0.78f
            )
            cubicTo(
                cx - bellyHalfW * 0.66f, vesselTop + vesselH * 0.95f,
                cx - baseHalfW * 1.15f, footY,
                cx - baseHalfW, footY
            )
            quadraticTo(cx, footY + vesselH * 0.025f, cx + baseHalfW, footY)
            cubicTo(
                cx + baseHalfW * 1.15f, footY,
                cx + bellyHalfW * 0.66f, vesselTop + vesselH * 0.95f,
                cx + bellyHalfW * 0.88f, vesselTop + vesselH * 0.78f
            )
            cubicTo(
                cx + bellyHalfW * 1.08f, bellyY,
                cx + bellyHalfW * 1.04f, vesselTop + vesselH * 0.30f,
                cx + neckHalfW, neckY
            )
            cubicTo(
                cx + neckHalfW * 1.05f, neckY,
                cx + neckHalfW * 0.95f, neckY * 0.65f + lipY * 0.35f,
                cx + lipHalfW, lipY
            )
            close()
        }

        vesselOpenPath.reset()
        vesselOpenPath.apply {
            moveTo(cx - lipHalfW, lipY)
            cubicTo(
                cx - neckHalfW * 0.95f, neckY * 0.65f + lipY * 0.35f,
                cx - neckHalfW * 1.05f, neckY,
                cx - neckHalfW, neckY
            )
            cubicTo(
                cx - bellyHalfW * 1.04f, vesselTop + vesselH * 0.30f,
                cx - bellyHalfW * 1.08f, bellyY,
                cx - bellyHalfW * 0.88f, vesselTop + vesselH * 0.78f
            )
            cubicTo(
                cx - bellyHalfW * 0.66f, vesselTop + vesselH * 0.95f,
                cx - baseHalfW * 1.15f, footY,
                cx - baseHalfW, footY
            )
            quadraticTo(cx, footY + vesselH * 0.025f, cx + baseHalfW, footY)
            cubicTo(
                cx + baseHalfW * 1.15f, footY,
                cx + bellyHalfW * 0.66f, vesselTop + vesselH * 0.95f,
                cx + bellyHalfW * 0.88f, vesselTop + vesselH * 0.78f
            )
            cubicTo(
                cx + bellyHalfW * 1.08f, bellyY,
                cx + bellyHalfW * 1.04f, vesselTop + vesselH * 0.30f,
                cx + neckHalfW, neckY
            )
            cubicTo(
                cx + neckHalfW * 1.05f, neckY,
                cx + neckHalfW * 0.95f, neckY * 0.65f + lipY * 0.35f,
                cx + lipHalfW, lipY
            )
        }

        val fillableBottom = footY + vesselH * 0.02f
        val fillableTop = neckY + vesselH * 0.04f
        val fillLevelFraction = (0.12f + 0.80f * animatedExpansion).coerceIn(0.08f, 0.94f)
        val surfaceY = fillableBottom - (fillableBottom - fillableTop) * fillLevelFraction

        clipPath(vesselInteriorPath) {
            val liquidHeight = (fillableBottom - surfaceY).coerceAtLeast(1f)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (isHoldPhase) 0.38f else 0.28f),
                        accentColor.copy(alpha = 0.18f),
                        tertiaryColor.copy(alpha = 0.12f)
                    ),
                    startY = surfaceY,
                    endY = fillableBottom
                ),
                topLeft = Offset(cx - bellyHalfW * 1.2f, surfaceY),
                size = Size(bellyHalfW * 2.4f, liquidHeight)
            )

            val meniscusSag = if (isHoldPhase) 0f else vesselH * 0.012f * (0.5f - animatedExpansion)
            meniscusPath.reset()
            meniscusPath.moveTo(cx - bellyHalfW * 1.1f, surfaceY)
            meniscusPath.quadraticTo(cx, surfaceY + meniscusSag, cx + bellyHalfW * 1.1f, surfaceY)

            drawPath(
                path = meniscusPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        rimLightColor.copy(alpha = if (isHoldPhase) 0.78f else 0.52f),
                        accentColor.copy(alpha = if (isHoldPhase) 0.85f else 0.62f),
                        rimLightColor.copy(alpha = if (isHoldPhase) 0.78f else 0.52f),
                        Color.Transparent
                    ),
                    startX = cx - bellyHalfW,
                    endX = cx + bellyHalfW
                ),
                style = Stroke(
                    width = (if (isHoldPhase) 2.2f else 1.6f).dp.toPx(),
                    cap = StrokeCap.Round
                )
            )
        }

        drawPath(
            path = vesselOpenPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    rimLightColor.copy(alpha = 0.32f),
                    accentColor.copy(alpha = 0.54f),
                    rimLightColor.copy(alpha = 0.36f)
                ),
                startY = lipY,
                endY = footY
            ),
            style = Stroke(
                width = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/**
 * Anello perimetrale **Sigillo Zen a 5 archi** per i 5 Riti Tibetani su Wear OS.
 */
@Composable
internal fun WearFiveRitesPerimeterRing(
    config: FiveRitesConfig,
    snapshot: FiveRitesSnapshot?,
    previewRite: TibetanRite,
    isAmbient: Boolean,
    ambientOffsetX: Dp,
    ambientOffsetY: Dp,
    isInitialState: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    prepProgress: Float,
    overtimeColor: Color,
    prepColor: Color,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outline
    val nodeHighlightColor = LocalStillColors.current.titleColor
    val activeRites = remember(config) { config.normalized().activeRites() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val diameter = minOf(w, h)
        if (diameter <= 0f) return@Canvas

        val shiftPxX = if (isAmbient) ambientOffsetX.toPx() * 0.75f else 0f
        val shiftPxY = if (isAmbient) ambientOffsetY.toPx() * 0.75f else 0f
        val center = Offset(w / 2f + shiftPxX, h / 2f + shiftPxY)

        val outerInset = 4.dp.toPx()
        val arcDiameter = (diameter - outerInset * 2f).coerceAtLeast(10f)
        val radius = arcDiameter / 2f
        val arcTopLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(arcDiameter, arcDiameter)
        val strokeWidthPx = if (isAmbient) 1.5.dp.toPx() else 2.6.dp.toPx()
        val arcStroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)

        val count = activeRites.size.coerceAtLeast(1)
        val gapDeg = 9f
        val segmentSpan = (360f - gapDeg * count) / count

        activeRites.forEachIndexed { index, rite ->
            val startAngle = -90f + index * (segmentSpan + gapDeg) + gapDeg / 2f
            val isPreviewSelected = isInitialState && rite == previewRite
            val isCompleted = isOvertime || (snapshot?.isRiteCompleted(rite) == true)
            val isActive = !isInitialState && !isPreparing &&
                snapshot?.stage == FiveRitesStage.ACTIVE_RITE &&
                snapshot.currentRite == rite

            if (!isAmbient) {
                drawArc(
                    color = if (isPreviewSelected) primaryColor.copy(alpha = 0.45f) else trackColor.copy(alpha = 0.24f),
                    startAngle = startAngle,
                    sweepAngle = segmentSpan,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = arcStroke
                )
            }

            val fillFraction = when {
                isPreparing -> prepProgress.coerceIn(0f, 1f)
                isOvertime -> 1f
                isInitialState || snapshot == null -> if (isPreviewSelected) 1f else 0f
                isCompleted -> 1f
                isActive -> {
                    if (snapshot.isTimedRite) {
                        val totalMs = config.durationForRiteMs(rite).coerceAtLeast(1L)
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
                        isAmbient -> WearAmbientArcColor
                        isOvertime -> overtimeColor
                        isPreparing -> prepColor
                        isPreviewSelected -> primaryColor.copy(alpha = 0.85f)
                        else -> primaryColor
                    },
                    startAngle = startAngle,
                    sweepAngle = segmentSpan * fillFraction,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = arcStroke
                )
            }

            if (!isAmbient) {
                val nodeRad = startAngle * PI / 180.0
                val nodeCenter = Offset(
                    x = center.x + (radius * cos(nodeRad)).toFloat(),
                    y = center.y + (radius * sin(nodeRad)).toFloat()
                )
                val nodeLit = isPreviewSelected || isActive || isCompleted
                drawCircle(
                    color = if (nodeLit) nodeHighlightColor.copy(alpha = 0.9f) else trackColor.copy(alpha = 0.4f),
                    radius = if (nodeLit) strokeWidthPx * 0.8f else strokeWidthPx * 0.5f,
                    center = nodeCenter
                )
            }
        }
    }
}

/**
 * Figura calligrafica Sumi-e compatta per il centro del quadrante Wear OS.
 * Riutilizza integralmente [PoseLibrary] di `:core` inclusa la posa di riposo con mani sui fianchi.
 */
@Composable
internal fun WearSumiEPoseSilhouette(
    snapshot: FiveRitesSnapshot?,
    previewRite: TibetanRite,
    isRunning: Boolean,
    isInitialState: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    overtimeColor: Color,
    prepColor: Color,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val nearColor = LocalStillColors.current.titleColor
    val groundColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    val isRestPreparing = !isInitialState && !isPreparing && !isOvertime &&
        snapshot?.stage == FiveRitesStage.REST && snapshot.isRestPreparing
    val isRestHandsOnHips = !isInitialState && !isPreparing && !isOvertime &&
        ((snapshot?.stage == FiveRitesStage.REST && !snapshot.isRestPreparing) ||
            snapshot?.stage == FiveRitesStage.COMPLETED)

    val idleMotion = if (isInitialState || isPreparing || isOvertime || isRestHandsOnHips) {
        val transition = rememberInfiniteTransition(label = "wear_sumie_idle")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wear_sumie_idle_phase"
        )
        anim
    } else {
        0.35f
    }

    val rawPhase = when {
        isInitialState -> if (previewRite == TibetanRite.RITE_1) idleMotion else idleMotion * 0.80f
        isRestPreparing -> 0f
        isPreparing || isOvertime || isRestHandsOnHips || snapshot == null -> idleMotion
        else -> snapshot.movementPhase
    }

    val animatedPhase by animateFloatAsState(
        targetValue = rawPhase.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (isRunning) 95 else 240, easing = LinearEasing),
        label = "wear_sumie_phase"
    )

    val displayedRite: TibetanRite? = when {
        isPreparing || isOvertime || isRestHandsOnHips -> null
        isRestPreparing -> snapshot.nextRite ?: snapshot.currentRite
        isInitialState || snapshot == null -> previewRite
        else -> snapshot.currentRite
    }

    val targetPose: BodySilhouettePose = when {
        isRestPreparing && displayedRite != null -> PoseLibrary.evaluateRitePose(displayedRite, 0f)
        isRestHandsOnHips -> PoseLibrary.restHandsOnHipsPose(breathWave = animatedPhase)
        isPreparing || isOvertime -> PoseLibrary.neutralStandingPose(breathWave = animatedPhase)
        displayedRite != null -> PoseLibrary.evaluateRitePose(displayedRite, animatedPhase)
        else -> PoseLibrary.neutralStandingPose(breathWave = animatedPhase)
    }

    val stageMorphKey = Triple(displayedRite, isRestHandsOnHips, isRestPreparing)
    val morphProgress = remember { Animatable(1f) }
    var morphFromPose by remember { mutableStateOf<BodySilhouettePose?>(null) }
    val lastObservedPoseRef = remember { arrayOf(targetPose) }
    val lastMorphKeyRef = remember { arrayOf(stageMorphKey) }

    LaunchedEffect(stageMorphKey) {
        if (stageMorphKey != lastMorphKeyRef[0]) {
            morphFromPose = lastObservedPoseRef[0]
            lastMorphKeyRef[0] = stageMorphKey
            morphProgress.snapTo(0f)
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
            )
            morphFromPose = null
        }
    }

    val pose: BodySilhouettePose = morphFromPose?.let { from ->
        val t = morphProgress.value.coerceIn(0f, 1f)
        if (t < 1f) PoseLibrary.interpolatePose(from, targetPose, t) else targetPose
    } ?: targetPose
    SideEffect {
        lastObservedPoseRef[0] = pose
    }

    val accentColor = when {
        isPreparing || isRestPreparing -> prepColor
        isOvertime -> overtimeColor
        isRestHandsOnHips -> tertiaryColor
        else -> primaryColor
    }

    val scratchPath = remember { Path() }

    Canvas(modifier = modifier) {
        val side = minOf(size.width, size.height)
        if (side <= 0f) return@Canvas
        val stageRect = Rect(
            offset = Offset((size.width - side) / 2f, (size.height - side) / 2f),
            size = Size(side, side)
        )
        drawCompactWearSumiEPose(
            pose = pose,
            stageRect = stageRect,
            nearColor = nearColor,
            primaryWashColor = primaryColor,
            farColor = nearColor.copy(alpha = (pose.farLayerAlpha * 0.58f).coerceIn(0.24f, 0.58f)),
            groundColor = groundColor,
            accentGlowColor = accentColor,
            isRiteOneSpin = displayedRite == TibetanRite.RITE_1 && !isRestPreparing,
            isRestBreathAura = isRestHandsOnHips,
            restBreathWave = animatedPhase,
            scratchPath = scratchPath
        )
    }
}

private fun DrawScope.drawCompactWearSumiEPose(
    pose: BodySilhouettePose,
    stageRect: Rect,
    nearColor: Color,
    primaryWashColor: Color,
    farColor: Color,
    groundColor: Color,
    accentGlowColor: Color,
    isRiteOneSpin: Boolean,
    isRestBreathAura: Boolean,
    restBreathWave: Float,
    scratchPath: Path
) {
    fun pt(p: PosePoint): Offset = Offset(
        x = stageRect.left + p.x.coerceIn(0f, 1f) * stageRect.width,
        y = stageRect.top + p.y.coerceIn(0f, 1f) * stageRect.height
    )

    val unit = stageRect.width.coerceAtLeast(1f)
    val groundPxY = stageRect.top + pose.groundY.coerceIn(0.1f, 0.96f) * stageRect.height

    // Linea orizzonte tappetino
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, groundColor, groundColor, Color.Transparent),
            startX = stageRect.left + unit * 0.08f,
            endX = stageRect.right - unit * 0.08f
        ),
        start = Offset(stageRect.left + unit * 0.08f, groundPxY),
        end = Offset(stageRect.right - unit * 0.08f, groundPxY),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round
    )

    // Traccia ellittica minimale nella sabbia a terra per Rito 1
    if (isRiteOneSpin) {
        val orbitRx = unit * 0.25f
        val orbitRy = unit * 0.045f
        drawOval(
            color = accentGlowColor.copy(alpha = 0.30f),
            topLeft = Offset(stageRect.center.x - orbitRx, groundPxY - orbitRy * 0.6f),
            size = Size(orbitRx * 2f, orbitRy * 2f),
            style = Stroke(width = 1.dp.toPx())
        )
    }

    // Aura toracica calma in pausa
    if (isRestBreathAura) {
        val chestPx = pt(pose.upperBack)
        val auraR = unit * (0.12f + 0.06f * restBreathWave)
        drawCircle(
            color = accentGlowColor.copy(alpha = 0.28f + 0.16f * restBreathWave),
            radius = auraR,
            center = chestPx,
            style = Stroke(width = 1.dp.toPx())
        )
    }

    // Arti posteriori
    drawWearTaperedLimb(pose.farLeg, ::pt, farColor, unit * 0.055f, unit * 0.040f, unit * 0.026f, unit * 0.020f, scratchPath)
    drawWearTaperedLimb(pose.farArm, ::pt, farColor, unit * 0.042f, unit * 0.032f, unit * 0.022f, unit * 0.018f, scratchPath)

    // Busto curvo
    val spinePx = pose.spine.map(::pt)
    if (spinePx.size >= 2) {
        val torsoStroke = (unit * 0.082f * pose.torsoWidthScale.coerceIn(0.45f, 1.15f)).coerceAtLeast(3f)
        scratchPath.reset()
        scratchPath.moveTo(spinePx.first().x, spinePx.first().y)
        for (i in 1 until spinePx.size) {
            val prev = spinePx[i - 1]
            val curr = spinePx[i]
            val mid = Offset((prev.x + curr.x) * 0.5f, (prev.y + curr.y) * 0.5f)
            scratchPath.quadraticTo(prev.x, prev.y, mid.x, mid.y)
        }
        scratchPath.lineTo(spinePx.last().x, spinePx.last().y)
        drawPath(
            path = scratchPath,
            color = primaryWashColor.copy(alpha = 0.42f),
            style = Stroke(width = torsoStroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = scratchPath,
            color = nearColor.copy(alpha = 0.72f),
            style = Stroke(width = torsoStroke * 0.34f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Collo e testa
    val shouldersPx = pt(pose.shoulders)
    val neckPx = pt(pose.neck)
    val headPx = pt(pose.headCenter)
    val headRadiusPx = (pose.headRadius * unit).coerceAtLeast(3.5f)
    drawWearTaperedSegment(shouldersPx, neckPx, unit * 0.032f, unit * 0.024f, nearColor.copy(alpha = 0.9f), scratchPath)
    drawCircle(color = nearColor.copy(alpha = 0.95f), radius = headRadiusPx, center = headPx)

    // Arti anteriori
    drawWearTaperedLimb(pose.nearLeg, ::pt, nearColor, unit * 0.056f, unit * 0.041f, unit * 0.027f, unit * 0.021f, scratchPath)
    drawWearTaperedLimb(pose.nearArm, ::pt, nearColor, unit * 0.043f, unit * 0.033f, unit * 0.023f, unit * 0.018f, scratchPath)
}

private fun DrawScope.drawWearTaperedSegment(
    start: Offset,
    end: Offset,
    startWidth: Float,
    endWidth: Float,
    color: Color,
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
    scratchPath.reset()
    scratchPath.moveTo(start.x + nx * rStart, start.y + ny * rStart)
    scratchPath.lineTo(end.x + nx * rEnd, end.y + ny * rEnd)
    scratchPath.lineTo(end.x - nx * rEnd, end.y - ny * rEnd)
    scratchPath.lineTo(start.x - nx * rStart, start.y - ny * rStart)
    scratchPath.close()
    drawPath(path = scratchPath, color = color)
    drawCircle(color = color, radius = rStart, center = start)
    drawCircle(color = color, radius = rEnd, center = end)
}

private fun DrawScope.drawWearTaperedLimb(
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
    drawWearTaperedSegment(root, mid, rootWidth, midWidth, color, scratchPath)
    drawWearTaperedSegment(mid, end, midWidth * 0.96f, endWidth, color, scratchPath)
    limb.tip?.let { tip ->
        drawWearTaperedSegment(end, project(tip), endWidth * 0.92f, tipWidth, color, scratchPath)
    }
}
