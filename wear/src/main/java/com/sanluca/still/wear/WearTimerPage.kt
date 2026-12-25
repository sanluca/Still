@file:Suppress("WearMaterialTheme")

package com.sanluca.still.wear

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.BreathingPhase
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.FIVE_RITES_MAX_REPS
import com.sanluca.still.core.FIVE_RITES_MIN_REPS
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.FiveRitesStage
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.TibetanRite
import com.sanluca.still.core.formatTime
import com.sanluca.still.core.nextRiteReps
import com.sanluca.still.core.previousRiteReps
import com.sanluca.still.wear.ui.theme.LocalStillColors

private val AmbientPrimaryTextColor = Color(0xFFBDBDBD)
private val AmbientSecondaryTextColor = Color(0xFF8E8E8E)
private val AmbientArcColor = Color(0xFF7A7A7A)
private val BurnInShiftOffsetsDp = arrayOf(
    0 to 0, -2 to -1, 2 to -1, -2 to 1, 2 to 1, 0 to -2, 0 to 2, -1 to 0, 1 to 0
)

@Immutable
internal data class WearTimerPageUiState(
    val isAmbient: Boolean,
    val burnInProtection: Boolean = false,
    val ambientShiftStep: Int = 0,
    val isTimerRunning: Boolean,
    val isPreparing: Boolean,
    val isOvertime: Boolean,
    val isInitialState: Boolean,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val fiveRitesFollowUpMeditation: Boolean = false,
    val isChainedMeditation: Boolean = false,
    val breathingConfig: BreathingConfig = BreathingConfig(),
    val breathingSnapshot: BreathingSnapshot? = null,
    val fiveRitesConfig: FiveRitesConfig = FiveRitesConfig(),
    val fiveRitesSnapshot: FiveRitesSnapshot? = null,
    val previewRite: TibetanRite = TibetanRite.RITE_1,
    val selectedTimeInSeconds: Int,
    val timeLeftInSeconds: Int,
    val prepTimeSeconds: Int,
    val prepTimeLeftSeconds: Int,
    val overtimeSeconds: Int,
    val progress: Float,
    val currentClockText: String,
    val overtimeColor: Color,
    val prepColor: Color,
    val showSettingsPage: Boolean,
    val currentPage: Int
)

@Immutable
internal data class WearTimerPageActions(
    val onUpdateTimeSelection: (Int) -> Unit,
    val onStepBreathingDuration: (Int) -> Unit,
    val onUpdateFiveRitesReps: (Int) -> Unit,
    val onCyclePreviewRite: () -> Unit,
    val onSkipGuidedStage: () -> Unit,
    val onResetTimer: () -> Unit,
    val onSaveAndFinish: (Boolean) -> Unit,
    val onToggleTimer: () -> Unit
)

@Composable
internal fun WearTimerPage(
    uiState: WearTimerPageUiState,
    actions: WearTimerPageActions,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val fontScale = LocalDensity.current.fontScale
    val burnInShift = if (uiState.isAmbient && uiState.burnInProtection) {
        BurnInShiftOffsetsDp[uiState.ambientShiftStep.mod(BurnInShiftOffsetsDp.size)]
    } else {
        0 to 0
    }
    val ambientOffsetX = burnInShift.first.dp
    val ambientOffsetY = burnInShift.second.dp

    val showMeditationLayout = uiState.practiceMode == PracticeMode.MEDITATION || uiState.isChainedMeditation
    val showBreathingLayout = uiState.practiceMode == PracticeMode.BREATHING && !uiState.isChainedMeditation
    val showFiveRitesLayout = uiState.practiceMode == PracticeMode.FIVE_RITES && !uiState.isChainedMeditation

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val diameter = minOf(maxWidth, maxHeight)
        val isPausedState = !uiState.isInitialState && !uiState.isTimerRunning && !uiState.isOvertime
        val showSideControls = uiState.isInitialState || isPausedState || uiState.isOvertime
        val primaryColor = MaterialTheme.colorScheme.primary
        val tertiaryColor = MaterialTheme.colorScheme.tertiary
        val prepProgress = if (uiState.prepTimeSeconds > 0) {
            (uiState.prepTimeLeftSeconds.toFloat() / uiState.prepTimeSeconds.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }

        // 1. CANVAS PERIMETRALE / SFONDO GUIDATO
        when {
            showBreathingLayout -> WearKumbhakaVesselCanvas(
                pattern = uiState.breathingConfig.pattern,
                snapshot = uiState.breathingSnapshot,
                isAmbient = uiState.isAmbient,
                ambientOffsetX = ambientOffsetX,
                ambientOffsetY = ambientOffsetY,
                isRunning = uiState.isTimerRunning,
                isInitialState = uiState.isInitialState,
                isPreparing = uiState.isPreparing,
                isOvertime = uiState.isOvertime,
                prepProgress = prepProgress,
                sessionProgress = uiState.progress,
                overtimeColor = uiState.overtimeColor,
                prepColor = uiState.prepColor
            )

            showFiveRitesLayout -> WearFiveRitesPerimeterRing(
                config = uiState.fiveRitesConfig,
                snapshot = uiState.fiveRitesSnapshot,
                previewRite = uiState.previewRite,
                isAmbient = uiState.isAmbient,
                ambientOffsetX = ambientOffsetX,
                ambientOffsetY = ambientOffsetY,
                isInitialState = uiState.isInitialState,
                isPreparing = uiState.isPreparing,
                isOvertime = uiState.isOvertime,
                prepProgress = prepProgress,
                overtimeColor = uiState.overtimeColor,
                prepColor = uiState.prepColor
            )

            else -> WearTimerPerimeterCanvas(
                isAmbient = uiState.isAmbient,
                ambientOffsetX = ambientOffsetX,
                ambientOffsetY = ambientOffsetY,
                isTimerRunning = uiState.isTimerRunning,
                isPreparing = uiState.isPreparing,
                isOvertime = uiState.isOvertime,
                selectedTimeInSeconds = uiState.selectedTimeInSeconds,
                prepTimeSeconds = uiState.prepTimeSeconds,
                prepTimeLeftSeconds = uiState.prepTimeLeftSeconds,
                progress = uiState.progress,
                primaryColor = primaryColor,
                tertiaryColor = tertiaryColor,
                overtimeColor = uiState.overtimeColor,
                prepColor = uiState.prepColor
            )
        }

        // 2. CONTENITORE INTERNO IN SAFE-ZONE CIRCOLARE
        val verticalSafePadding = diameter * if (showFiveRitesLayout && !uiState.isAmbient) 0.115f else 0.14f
        val equatorHorizontalPadding = diameter * 0.065f
        val polarExtraHorizontalPadding = diameter * 0.08f
        val compactTopRow = fontScale >= 1.25f && diameter < 210.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset(x = ambientOffsetX, y = ambientOffsetY)
                .padding(horizontal = equatorHorizontalPadding, vertical = verticalSafePadding),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            WearTimerTopHeader(
                uiState = uiState,
                compactTopRow = compactTopRow,
                polarExtraHorizontalPadding = polarExtraHorizontalPadding
            )

            when {
                showFiveRitesLayout && !uiState.isAmbient && !uiState.isPreparing && !uiState.isOvertime && !isPausedState -> {
                    WearFiveRitesCenterStage(
                        diameter = diameter,
                        fontScale = fontScale,
                        isInitialState = uiState.isInitialState,
                        isTimerRunning = uiState.isTimerRunning,
                        config = uiState.fiveRitesConfig,
                        snapshot = uiState.fiveRitesSnapshot,
                        previewRite = uiState.previewRite,
                        primaryColor = primaryColor,
                        overtimeColor = uiState.overtimeColor,
                        prepColor = uiState.prepColor,
                        onDecreaseReps = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            actions.onUpdateFiveRitesReps(previousRiteReps(uiState.fiveRitesConfig.targetReps))
                        },
                        onIncreaseReps = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            actions.onUpdateFiveRitesReps(nextRiteReps(uiState.fiveRitesConfig.targetReps))
                        },
                        onCyclePreviewRite = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            actions.onCyclePreviewRite()
                        },
                        onSkipStage = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            actions.onSkipGuidedStage()
                        }
                    )
                }

                showBreathingLayout && !uiState.isAmbient && uiState.isTimerRunning && !uiState.isPreparing && !uiState.isOvertime -> {
                    WearBreathingActiveCenter(
                        diameter = diameter,
                        fontScale = fontScale,
                        snapshot = uiState.breathingSnapshot,
                        timeLeftInSeconds = uiState.timeLeftInSeconds,
                        primaryColor = primaryColor
                    )
                }

                else -> {
                    val effectiveSelected = if (showBreathingLayout) {
                        uiState.breathingConfig.totalDurationSec
                    } else {
                        uiState.selectedTimeInSeconds
                    }
                    WearTimerCenterRow(
                        diameter = diameter,
                        equatorHorizontalPadding = equatorHorizontalPadding,
                        fontScale = fontScale,
                        isAmbient = uiState.isAmbient,
                        isTimerRunning = uiState.isTimerRunning,
                        isPreparing = uiState.isPreparing,
                        isOvertime = uiState.isOvertime,
                        isInitialState = uiState.isInitialState && (showMeditationLayout || showBreathingLayout),
                        showSideControls = showSideControls,
                        selectedTimeInSeconds = effectiveSelected,
                        timeLeftInSeconds = uiState.timeLeftInSeconds,
                        prepTimeLeftSeconds = uiState.prepTimeLeftSeconds,
                        overtimeSeconds = uiState.overtimeSeconds,
                        primaryColor = primaryColor,
                        prepColor = uiState.prepColor,
                        overtimeColor = uiState.overtimeColor,
                        onLeftButtonClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (uiState.isInitialState) {
                                if (showBreathingLayout) {
                                    actions.onStepBreathingDuration(-60)
                                } else if (uiState.selectedTimeInSeconds > 60) {
                                    actions.onUpdateTimeSelection(uiState.selectedTimeInSeconds - 60)
                                } else if (uiState.selectedTimeInSeconds == 60) {
                                    actions.onUpdateTimeSelection(-1)
                                }
                            } else {
                                actions.onResetTimer()
                            }
                        },
                        onRightButtonClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (uiState.isInitialState) {
                                if (showBreathingLayout) {
                                    actions.onStepBreathingDuration(60)
                                } else {
                                    actions.onUpdateTimeSelection(
                                        if (uiState.selectedTimeInSeconds == -1) 60 else uiState.selectedTimeInSeconds + 60
                                    )
                                }
                            } else {
                                actions.onSaveAndFinish(false)
                            }
                        }
                    )
                }
            }

            WearTimerBottomControls(
                diameter = diameter,
                polarExtraHorizontalPadding = polarExtraHorizontalPadding,
                isAmbient = uiState.isAmbient,
                isTimerRunning = uiState.isTimerRunning,
                isOvertime = uiState.isOvertime,
                isInitialState = uiState.isInitialState,
                overtimeSeconds = uiState.overtimeSeconds,
                primaryColor = primaryColor,
                overtimeColor = uiState.overtimeColor,
                showSettingsPage = uiState.showSettingsPage,
                currentPage = uiState.currentPage,
                onActionClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (uiState.isOvertime) {
                        actions.onSaveAndFinish(true)
                    } else {
                        actions.onToggleTimer()
                    }
                }
            )
        }
    }
}

internal fun breathingPatternRatioText(pattern: BreathingPattern): String = when (pattern) {
    BreathingPattern.COHERENT -> "5-5"
    BreathingPattern.BOX -> "4-4-4-4"
    BreathingPattern.RELAX_4_7_8 -> "4-7-8"
}

@Composable
private fun WearBreathingActiveCenter(
    diameter: Dp,
    fontScale: Float,
    snapshot: BreathingSnapshot?,
    timeLeftInSeconds: Int,
    primaryColor: Color
) {
    val phaseSecText = "${snapshot?.phaseRemainingSec ?: 1}s"
    val secondaryText = when {
        snapshot?.isUnlimited == true -> stringResource(R.string.breath_cycle_format, snapshot.currentCycle)
        snapshot?.isFinishingLastCycle == true -> stringResource(R.string.breath_last_cycle)
        else -> formatTime(timeLeftInSeconds.coerceAtLeast(0))
    }
    val mainSp = ((diameter.value * 0.165f) / fontScale.coerceAtLeast(1f)).coerceIn(18f, 34f)
    val subSp = (11.5f / fontScale.coerceAtLeast(1f)).coerceIn(9.5f, 12f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = phaseSecText,
            fontSize = mainSp.sp,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.onBackground,
            style = TextStyle(
                fontFeatureSettings = "tnum",
                fontWeight = FontWeight.Light
            )
        )
        Text(
            text = secondaryText,
            fontSize = subSp.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            color = primaryColor.copy(alpha = 0.88f),
            style = TextStyle(
                fontFeatureSettings = "tnum",
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun WearFiveRitesCenterStage(
    diameter: Dp,
    fontScale: Float,
    isInitialState: Boolean,
    isTimerRunning: Boolean,
    config: FiveRitesConfig,
    snapshot: FiveRitesSnapshot?,
    previewRite: TibetanRite,
    primaryColor: Color,
    overtimeColor: Color,
    prepColor: Color,
    onDecreaseReps: () -> Unit,
    onIncreaseReps: () -> Unit,
    onCyclePreviewRite: () -> Unit,
    onSkipStage: () -> Unit
) {
    val sideBtnTouchSize = (diameter * 0.175f).coerceIn(34.dp, 42.dp)
    val sideBtnVisualSize = (diameter * 0.148f).coerceIn(26.dp, 34.dp)
    val iconSp = (14f / fontScale.coerceAtLeast(1f)).coerceAtLeast(10f)
    val silhouetteSide = (diameter * 0.34f).coerceIn(60.dp, 86.dp)

    val isRestPreparing = !isInitialState &&
        snapshot?.stage == FiveRitesStage.REST &&
        snapshot.isRestPreparing
    val centerCaption = when {
        isInitialState -> stringResource(R.string.five_rites_reps_short, config.targetReps)
        isRestPreparing -> "${snapshot.stageRemainingSec}s · ${stringResource(R.string.text_prepare)}"
        snapshot?.stage == FiveRitesStage.REST ->
            "${snapshot.stageRemainingSec}s · ${stringResource(R.string.five_rites_rest_hint)}"
        snapshot?.isTimedRite == true -> "${snapshot.stageRemainingSec}s"
        snapshot != null -> stringResource(R.string.five_rites_rep_counter, snapshot.currentRep, snapshot.targetReps)
        else -> stringResource(R.string.five_rites_reps_short, config.targetReps)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (isInitialState) {
            WearTimerSideCircleButton(
                symbol = "−",
                iconSp = iconSp,
                touchSize = sideBtnTouchSize,
                visualSize = sideBtnVisualSize,
                accentColor = primaryColor,
                borderAccentColor = primaryColor,
                enabled = config.targetReps > FIVE_RITES_MIN_REPS,
                onClick = onDecreaseReps
            )
        } else {
            Spacer(modifier = Modifier.size(sideBtnTouchSize))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (isInitialState) {
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onCyclePreviewRite)
                    } else {
                        Modifier
                    }
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            WearSumiEPoseSilhouette(
                snapshot = snapshot,
                previewRite = previewRite,
                isRunning = isTimerRunning,
                isInitialState = isInitialState,
                isPreparing = false,
                isOvertime = false,
                overtimeColor = overtimeColor,
                prepColor = prepColor,
                modifier = Modifier.size(silhouetteSide)
            )
            Text(
                text = centerCaption,
                fontSize = (11f / fontScale.coerceAtLeast(1f)).coerceIn(9.5f, 11.5f).sp,
                lineHeight = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = if (isRestPreparing) {
                    prepColor
                } else {
                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f)
                },
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Medium
                )
            )
        }

        if (isInitialState) {
            WearTimerSideCircleButton(
                symbol = "+",
                iconSp = iconSp,
                touchSize = sideBtnTouchSize,
                visualSize = sideBtnVisualSize,
                accentColor = primaryColor,
                borderAccentColor = primaryColor,
                enabled = config.targetReps < FIVE_RITES_MAX_REPS,
                onClick = onIncreaseReps
            )
        } else {
            WearTimerSideCircleButton(
                symbol = "›",
                iconSp = (16f / fontScale.coerceAtLeast(1f)).coerceAtLeast(12f),
                touchSize = sideBtnTouchSize,
                visualSize = sideBtnVisualSize,
                accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                borderAccentColor = MaterialTheme.colorScheme.outline,
                enabled = isTimerRunning,
                onClick = onSkipStage
            )
        }
    }
}

@Composable
private fun WearTimerPerimeterCanvas(
    isAmbient: Boolean,
    ambientOffsetX: Dp,
    ambientOffsetY: Dp,
    isTimerRunning: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    selectedTimeInSeconds: Int,
    prepTimeSeconds: Int,
    prepTimeLeftSeconds: Int,
    progress: Float,
    primaryColor: Color,
    tertiaryColor: Color,
    overtimeColor: Color,
    prepColor: Color
) {
    val breathGlowAlphaState: State<Float>? = if (isTimerRunning && !isAmbient) {
        val infiniteTransition = rememberInfiniteTransition(label = "wear_breath_transition")
        infiniteTransition.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.22f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wear_breath_glow"
        )
    } else {
        null
    }

    val ringTrackColor = if (isAmbient) Color.Transparent else primaryColor.copy(alpha = 0.14f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val centerOffset = Offset(w / 2f, h / 2f)
                val outerPaddingPx = 4.dp.toPx()
                val arcDiameter = (minOf(w, h) - outerPaddingPx * 2).coerceAtLeast(10f)
                val arcTopLeft = Offset((w - arcDiameter) / 2f, (h - arcDiameter) / 2f)
                val arcSize = Size(arcDiameter, arcDiameter)
                val strokeWidthPx = if (isAmbient) 1.5.dp.toPx() else 2.5.dp.toPx()
                val arcStroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                val glowRadius = arcDiameter * 0.52f
                val radialBrush = Brush.radialGradient(
                    colors = listOf(
                        tertiaryColor,
                        primaryColor.copy(alpha = 0.45f),
                        Color.Transparent
                    ),
                    center = centerOffset,
                    radius = glowRadius
                )
                val sweepBrush = Brush.sweepGradient(
                    colors = listOf(primaryColor, tertiaryColor, primaryColor),
                    center = centerOffset
                )

                onDrawBehind {
                    val shiftPxX = if (isAmbient) ambientOffsetX.toPx() * 0.75f else 0f
                    val shiftPxY = if (isAmbient) ambientOffsetY.toPx() * 0.75f else 0f
                    val effectiveTopLeft = Offset(arcTopLeft.x + shiftPxX, arcTopLeft.y + shiftPxY)

                    if (!isAmbient) {
                        val glowAlpha = breathGlowAlphaState?.value ?: 0.10f
                        drawCircle(
                            brush = radialBrush,
                            radius = glowRadius,
                            center = centerOffset,
                            alpha = glowAlpha
                        )
                    }

                    if (ringTrackColor != Color.Transparent) {
                        drawArc(
                            color = ringTrackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = effectiveTopLeft,
                            size = arcSize,
                            style = arcStroke
                        )
                    }

                    val sweepAngle = when {
                        isPreparing -> (prepTimeLeftSeconds.toFloat() / prepTimeSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) * 360f
                        isOvertime -> 360f
                        selectedTimeInSeconds == -1 -> if (isTimerRunning) 360f else 0f
                        else -> progress.coerceIn(0f, 1f) * 360f
                    }

                    if (isAmbient) {
                        if (sweepAngle > 0.5f) {
                            drawArc(
                                color = AmbientArcColor,
                                startAngle = -90f,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = effectiveTopLeft,
                                size = arcSize,
                                style = arcStroke
                            )
                        }
                    } else if (isOvertime) {
                        drawArc(
                            color = overtimeColor,
                            startAngle = -90f,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            topLeft = effectiveTopLeft,
                            size = arcSize,
                            style = arcStroke
                        )
                    } else if (isPreparing) {
                        drawArc(
                            color = prepColor,
                            startAngle = -90f,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            topLeft = effectiveTopLeft,
                            size = arcSize,
                            style = arcStroke
                        )
                    } else if (sweepAngle > 0.5f) {
                        drawArc(
                            brush = sweepBrush,
                            startAngle = -90f,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            topLeft = effectiveTopLeft,
                            size = arcSize,
                            style = arcStroke
                        )
                    }
                }
            }
    )
}

@Composable
private fun WearTimerTopHeader(
    uiState: WearTimerPageUiState,
    compactTopRow: Boolean,
    polarExtraHorizontalPadding: Dp
) {
    val statusText = when {
        uiState.isPreparing -> stringResource(R.string.text_prepare)
        uiState.isOvertime -> stringResource(R.string.status_extra)
        uiState.isChainedMeditation -> stringResource(R.string.status_chained_meditation)
        uiState.practiceMode == PracticeMode.BREATHING -> {
            if (uiState.isTimerRunning && !uiState.isAmbient && uiState.breathingSnapshot != null) {
                when (uiState.breathingSnapshot.phase) {
                    BreathingPhase.INHALE -> stringResource(R.string.breath_phase_inhale)
                    BreathingPhase.HOLD_IN, BreathingPhase.HOLD_OUT -> stringResource(R.string.breath_phase_hold)
                    BreathingPhase.EXHALE -> stringResource(R.string.breath_phase_exhale)
                }
            } else {
                "${stringResource(R.string.status_breathing)} · ${breathingPatternRatioText(uiState.breathingConfig.pattern)}"
            }
        }
        uiState.practiceMode == PracticeMode.FIVE_RITES -> {
            val snap = uiState.fiveRitesSnapshot
            when {
                !uiState.isInitialState && snap != null && snap.stage == FiveRitesStage.REST ->
                    stringResource(R.string.five_rites_rest_header, snap.nextRite?.number ?: snap.currentRite.number)
                !uiState.isInitialState && snap != null ->
                    stringResource(R.string.five_rites_rite_header, snap.currentRite.number, 5)
                uiState.fiveRitesFollowUpMeditation ->
                    stringResource(R.string.practice_five_rites_meditation_short)
                else ->
                    "${stringResource(R.string.status_five_rites)} · R${uiState.previewRite.number}"
            }
        }
        else -> stringResource(R.string.status_still)
    }

    val statusColor = when {
        uiState.isAmbient -> AmbientSecondaryTextColor
        uiState.isPreparing -> uiState.prepColor
        uiState.isOvertime -> uiState.overtimeColor
        uiState.practiceMode == PracticeMode.BREATHING && uiState.isTimerRunning -> MaterialTheme.colorScheme.primary
        else -> LocalStillColors.current.titleColor
    }
    val clockColor = if (uiState.isAmbient) {
        AmbientSecondaryTextColor
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    }
    val hideDuplicateAmbientPrepare = uiState.isAmbient && uiState.isPreparing

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = polarExtraHorizontalPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (hideDuplicateAmbientPrepare) {
            Text(
                text = uiState.currentClockText,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = clockColor,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Normal
                )
            )
        } else if (compactTopRow) {
            Text(
                text = "${uiState.currentClockText} · $statusText",
                fontSize = 11.sp,
                lineHeight = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = statusColor,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Normal
                )
            )
        } else {
            Text(
                text = uiState.currentClockText,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = clockColor,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Normal
                )
            )
            Text(
                text = statusText,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (!uiState.isAmbient && !uiState.isPreparing && !uiState.isOvertime) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = statusColor
            )
        }
    }
}

@Composable
private fun WearTimerCenterRow(
    diameter: Dp,
    equatorHorizontalPadding: Dp,
    fontScale: Float,
    isAmbient: Boolean,
    isTimerRunning: Boolean,
    isPreparing: Boolean,
    isOvertime: Boolean,
    isInitialState: Boolean,
    showSideControls: Boolean,
    selectedTimeInSeconds: Int,
    timeLeftInSeconds: Int,
    prepTimeLeftSeconds: Int,
    overtimeSeconds: Int,
    primaryColor: Color,
    prepColor: Color,
    overtimeColor: Color,
    onLeftButtonClick: () -> Unit,
    onRightButtonClick: () -> Unit
) {
    val sideBtnTouchSize = (diameter * 0.18f).coerceIn(36.dp, 44.dp)
    val sideBtnVisualSize = (diameter * 0.155f).coerceIn(28.dp, 36.dp)
    val canDecrease = selectedTimeInSeconds != -1

    val ambientTimerText = when {
        isPreparing -> stringResource(R.string.text_prepare)
        isOvertime -> stringResource(
            R.string.ambient_extra_minutes_format,
            (overtimeSeconds / 60).coerceAtLeast(1)
        )
        selectedTimeInSeconds == -1 -> "∞"
        else -> stringResource(
            R.string.ambient_minutes_format,
            ((timeLeftInSeconds + 59) / 60).coerceAtLeast(1)
        )
    }
    val interactiveTimerText = when {
        isPreparing -> "${prepTimeLeftSeconds}s"
        isOvertime -> "+${formatTime(overtimeSeconds)}"
        selectedTimeInSeconds == -1 && !isTimerRunning && timeLeftInSeconds == 0 -> "∞"
        else -> formatTime(timeLeftInSeconds)
    }
    val displayTimerText = if (isAmbient) ambientTimerText else interactiveTimerText

    val equatorWidthDp = (diameter - equatorHorizontalPadding * 2).value
    val timerSlotWidthDp = if (showSideControls && !isAmbient) {
        (equatorWidthDp - sideBtnTouchSize.value * 2f - 6f).coerceAtLeast(64f)
    } else {
        (equatorWidthDp - 16f).coerceAtLeast(80f)
    }
    val baseTimerSp = when {
        isAmbient && selectedTimeInSeconds != -1 -> diameter.value * 0.125f
        isOvertime -> diameter.value * 0.135f
        else -> diameter.value * 0.155f
    }
    val effectiveChars = displayTimerText.length.coerceAtLeast(3).toFloat()
    val maxFittingSp = (timerSlotWidthDp / (effectiveChars * 0.64f * fontScale)).coerceAtLeast(12f)
    val maxVerticalSp = ((diameter.value * 0.22f) / fontScale).coerceAtLeast(13f)
    val adaptiveTimerSp = minOf(baseTimerSp, maxFittingSp, maxVerticalSp)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (showSideControls && !isAmbient) {
            val leftEnabled = !isInitialState || canDecrease
            val leftIconSp = ((if (isInitialState) 15f else 12f) / fontScale.coerceAtLeast(1f)).coerceAtLeast(11f)
            val leftAccent = if (isInitialState) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
            val leftBorderAccent = if (isInitialState) primaryColor else MaterialTheme.colorScheme.outline
            WearTimerSideCircleButton(
                symbol = if (isInitialState) "−" else "✕",
                iconSp = leftIconSp,
                touchSize = sideBtnTouchSize,
                visualSize = sideBtnVisualSize,
                accentColor = leftAccent,
                borderAccentColor = leftBorderAccent,
                enabled = leftEnabled,
                onClick = onLeftButtonClick
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayTimerText,
                fontSize = adaptiveTimerSp.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                color = when {
                    isAmbient -> AmbientPrimaryTextColor
                    isPreparing -> prepColor
                    isOvertime -> overtimeColor
                    else -> MaterialTheme.colorScheme.onBackground
                },
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Light
                )
            )
        }

        if (showSideControls && !isAmbient) {
            val rightIconSp = ((if (isInitialState) 15f else 13f) / fontScale.coerceAtLeast(1f)).coerceAtLeast(11f)
            WearTimerSideCircleButton(
                symbol = if (isInitialState) "+" else "✓",
                iconSp = rightIconSp,
                touchSize = sideBtnTouchSize,
                visualSize = sideBtnVisualSize,
                accentColor = primaryColor,
                borderAccentColor = primaryColor,
                enabled = true,
                onClick = onRightButtonClick
            )
        }
    }
}

@Composable
private fun WearTimerSideCircleButton(
    symbol: String,
    iconSp: Float,
    touchSize: Dp,
    visualSize: Dp,
    accentColor: Color,
    borderAccentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(touchSize)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(visualSize)
                .background(accentColor.copy(alpha = if (enabled) 0.12f else 0.04f), CircleShape)
                .border(1.dp, borderAccentColor.copy(alpha = if (enabled) 0.45f else 0.15f), CircleShape)
        ) {
            Text(
                text = symbol,
                fontSize = iconSp.sp,
                fontWeight = FontWeight.Normal,
                color = if (enabled) accentColor else accentColor.copy(alpha = 0.3f)
            )
        }
    }
}

@Composable
private fun WearTimerBottomControls(
    diameter: Dp,
    polarExtraHorizontalPadding: Dp,
    isAmbient: Boolean,
    isTimerRunning: Boolean,
    isOvertime: Boolean,
    isInitialState: Boolean,
    overtimeSeconds: Int,
    primaryColor: Color,
    overtimeColor: Color,
    showSettingsPage: Boolean,
    currentPage: Int,
    onActionClick: () -> Unit
) {
    val bottomPillColor = when {
        isAmbient -> Color.Transparent
        isOvertime -> overtimeColor
        isTimerRunning -> MaterialTheme.colorScheme.secondary
        else -> primaryColor
    }
    val bottomPillTextColor = when {
        isAmbient -> AmbientSecondaryTextColor
        isOvertime -> Color.Black
        isTimerRunning -> MaterialTheme.colorScheme.onSecondary
        else -> MaterialTheme.colorScheme.onPrimary
    }
    val pillMinHeight = (diameter * 0.175f).coerceIn(36.dp, 40.dp)
    val pillTextSp = if (diameter >= 220.dp) 12.5f else 12f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = polarExtraHorizontalPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showSettingsPage && !isAmbient) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(2) { index ->
                    val selected = currentPage == index
                    Box(
                        modifier = Modifier
                            .size(if (selected) 5.dp else 3.5.dp)
                            .background(
                                if (selected) primaryColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                CircleShape
                            )
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
        }

        if (isAmbient) {
            Spacer(modifier = Modifier.height(pillMinHeight))
        } else {
            val bottomText = when {
                isOvertime -> stringResource(R.string.button_save_extra, (overtimeSeconds / 60))
                isTimerRunning -> stringResource(R.string.button_pause)
                !isInitialState -> stringResource(R.string.button_resume)
                else -> stringResource(R.string.button_start)
            }
            val pillShape = RoundedCornerShape(50)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .widthIn(min = 84.dp, max = diameter * 0.68f)
                    .heightIn(min = pillMinHeight)
                    .clip(pillShape)
                    .background(bottomPillColor, pillShape)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = bottomText,
                    fontSize = pillTextSp.sp,
                    lineHeight = (pillTextSp + 2f).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = bottomPillTextColor
                )
            }
        }
    }
}
