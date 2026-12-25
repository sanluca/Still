package com.sanluca.still

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.BreathingPhase
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.FiveRitesStage
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.TibetanRite
import com.sanluca.still.core.formatTime
import com.sanluca.still.ui.theme.LocalStillColors
import kotlin.math.ceil

@Immutable
internal data class StillTimerCenterStageUiState(
    val isTimerRunning: Boolean,
    val isPreparing: Boolean,
    val isOvertime: Boolean,
    val isInitialState: Boolean,
    val timerStyle: Int,
    val selectedTimeInSeconds: Int,
    val activeSessionPlannedSeconds: Int,
    val timeLeftInSeconds: Int,
    val prepTimeLeftSeconds: Int,
    val overtimeSeconds: Int,
    val progress: Float,
    val hideTimerNumbers: Boolean,
    val isCompactHeight: Boolean,
    val isRenderingPaused: Boolean = false,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val breathingConfig: BreathingConfig = BreathingConfig(),
    val fiveRitesConfig: FiveRitesConfig = FiveRitesConfig(),
    val breathingSnapshot: BreathingSnapshot? = null,
    val fiveRitesSnapshot: FiveRitesSnapshot? = null,
    val isChainedMeditation: Boolean = false,
    val sessionSeed: Long = 0L
)

@Immutable
internal data class StillTimerCenterStageActions(
    val onToggleHideTimerNumbers: () -> Unit,
    val onStartTimer: () -> Unit = {}
)

@Composable
internal fun StillTimerCenterStage(
    uiState: StillTimerCenterStageUiState,
    actions: StillTimerCenterStageActions,
    modifier: Modifier = Modifier
) {
    val (
        isTimerRunning,
        isPreparing,
        isOvertime,
        isInitialState,
        timerStyle,
        selectedTimeInSeconds,
        activeSessionPlannedSeconds,
        timeLeftInSeconds,
        prepTimeLeftSeconds,
        overtimeSeconds,
        progress,
        hideTimerNumbers,
        isCompactHeight,
        isRenderingPaused
    ) = uiState
    val onToggleHideTimerNumbers = actions.onToggleHideTimerNumbers
    val onStartTimer = actions.onStartTimer
    val stillColors = LocalStillColors.current
    val overtimeColor = stillColors.overtime

    val initialLabelText = if (!isInitialState && !isPreparing && selectedTimeInSeconds > 0) {
        if (activeSessionPlannedSeconds != selectedTimeInSeconds && activeSessionPlannedSeconds > 0) {
            stringResource(
                R.string.timer_initial_adjusted_format,
                formatTime(selectedTimeInSeconds),
                formatTime(activeSessionPlannedSeconds)
            )
        } else {
            stringResource(R.string.timer_initial_format, formatTime(selectedTimeInSeconds))
        }
    } else {
        null
    }

    val isExtinguishableStyleActive = (timerStyle == 2 || timerStyle == TIMER_STYLE_INCENSE) &&
        (uiState.practiceMode == PracticeMode.MEDITATION || uiState.isChainedMeditation)
    val isExtinguishedInOvertime = isExtinguishableStyleActive && isOvertime
    val candleOvertimeGlowMultiplier by animateFloatAsState(
        targetValue = if (isExtinguishedInOvertime) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (isExtinguishedInOvertime && overtimeSeconds > 3) 0 else 280,
            easing = LinearEasing
        ),
        label = "candle_overtime_glow_fade"
    )
    val baseAmbientGlowAlpha = if (isTimerRunning && !isPreparing && !isExtinguishedInOvertime) {
        val glowTransition = rememberInfiniteTransition(label = "ambient_glow")
        val animatedAlpha by glowTransition.animateFloat(
            initialValue = 0.07f,
            targetValue = 0.16f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "ambient_glow_alpha"
        )
        animatedAlpha
    } else {
        0.08f
    }
    val ambientGlowAlpha = baseAmbientGlowAlpha * candleOvertimeGlowMultiplier
    val ambientGlowColor = if (isOvertime && !isExtinguishableStyleActive) overtimeColor else MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val circleSize = minOf(
            if (isCompactHeight) 180.dp else 250.dp,
            maxWidth * 0.88f,
            maxHeight * 0.92f
        ).coerceAtLeast(120.dp)

        if (ambientGlowAlpha > 0.001f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glowRadius = size.minDimension * 0.62f
                if (glowRadius > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ambientGlowColor.copy(alpha = ambientGlowAlpha),
                                ambientGlowColor.copy(alpha = ambientGlowAlpha * 0.35f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = glowRadius
                        ),
                        radius = glowRadius,
                        center = center
                    )
                }
            }
        }
        if (uiState.practiceMode == PracticeMode.BREATHING && !uiState.isChainedMeditation) {
            GuidedBreathingCenterStage(
                uiState = uiState,
                circleSize = circleSize,
                overtimeColor = overtimeColor,
                timerDigitsColor = stillColors.timerDigitsColor,
                onStartTimer = onStartTimer,
                onToggleHideTimerNumbers = onToggleHideTimerNumbers
            )
        } else if (uiState.practiceMode == PracticeMode.FIVE_RITES && !uiState.isChainedMeditation) {
            FiveRitesCenterStage(
                uiState = uiState,
                circleSize = circleSize,
                overtimeColor = overtimeColor,
                timerDigitsColor = stillColors.timerDigitsColor,
                onStartTimer = onStartTimer,
                onToggleHideTimerNumbers = onToggleHideTimerNumbers
            )
        } else if (timerStyle == TIMER_STYLE_ESSENTIAL) {
            val animatedEssentialProgress by animateFloatAsState(
                targetValue = when {
                    isPreparing -> 1f
                    isOvertime -> 1f
                    selectedTimeInSeconds == -1 -> 1f
                    else -> progress.coerceIn(0f, 1f)
                },
                animationSpec = tween(durationMillis = 320, easing = LinearEasing),
                label = "essential_progress"
            )
            val essentialTrackColor = MaterialTheme.colorScheme.outline
            val essentialArcColor = when {
                isPreparing -> MaterialTheme.colorScheme.tertiary
                isOvertime -> overtimeColor
                else -> MaterialTheme.colorScheme.primary
            }
            val essentialInnerPadding = if (isCompactHeight || circleSize < 210.dp) 28.dp else 36.dp

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(circleSize)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (isInitialState) {
                            onStartTimer()
                        } else {
                            onToggleHideTimerNumbers()
                        }
                    }
            ) {
                EssentialTimerGraphic(
                    progress = animatedEssentialProgress,
                    isRunning = isTimerRunning,
                    isInitialState = isInitialState,
                    isOvertime = isOvertime,
                    isPreparing = isPreparing,
                    isInfiniteMode = selectedTimeInSeconds == -1,
                    trackColor = essentialTrackColor,
                    accentColor = essentialArcColor,
                    isRenderingPaused = isRenderingPaused,
                    modifier = Modifier.fillMaxSize()
                )

                StillCircularTimerOverlayReadout(
                    uiState = uiState,
                    initialLabelText = initialLabelText,
                    overtimeColor = overtimeColor,
                    timerDigitsColor = stillColors.timerDigitsColor,
                    innerPadding = essentialInnerPadding,
                    isEssentialTypography = true
                )
            }
        } else if (timerStyle == 1 || timerStyle == 2 || timerStyle == TIMER_STYLE_INCENSE) {
            val digitsAutoSize = TextAutoSize.StepBased(
                minFontSize = 24.sp,
                maxFontSize = 45.sp,
                stepSize = 1.sp
            )
            val prepareAutoSize = TextAutoSize.StepBased(
                minFontSize = 16.sp,
                maxFontSize = 28.sp,
                stepSize = 1.sp
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        enabled = !isInitialState,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        onToggleHideTimerNumbers()
                    }
            ) {
                val remainingFraction = if (timerStyle == 2) {
                    computeCandleRemainingFraction(
                        isPreparing = isPreparing,
                        isInitialState = isInitialState,
                        isOvertime = isOvertime,
                        selectedTimeInSeconds = selectedTimeInSeconds,
                        timeLeftInSeconds = timeLeftInSeconds,
                        progress = progress
                    )
                } else {
                    when {
                        isPreparing -> 1f
                        isOvertime -> 0f
                        selectedTimeInSeconds == -1 -> if (isInitialState) {
                            1f
                        } else {
                            (1f - (timeLeftInSeconds.coerceAtMost(60) / 120f))
                        }
                        else -> progress.coerceIn(0f, 1f)
                    }
                }
                val isActiveFlow = isTimerRunning && !isPreparing && !isOvertime

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val preferredGraphicHeight = if (isCompactHeight) 168.dp else 240.dp
                    val graphicHeight = minOf(preferredGraphicHeight, maxHeight).coerceAtLeast(72.dp)
                    val graphicWidth = (graphicHeight * (185f / 240f)).coerceAtMost(maxWidth * 0.82f)

                    if (timerStyle == 1) {
                        AutumnHourglassGraphic(
                            topSandFraction = remainingFraction,
                            isFlowing = isActiveFlow,
                            isOvertime = isOvertime,
                            isPreparing = isPreparing,
                            modifier = Modifier.size(width = graphicWidth, height = graphicHeight),
                            isInitialState = isInitialState,
                            isRenderingPaused = isRenderingPaused,
                            onFlipToStart = if (isInitialState) onStartTimer else null
                        )
                    } else if (timerStyle == 2) {
                        CandleTimerGraphic(
                            waxFraction = remainingFraction,
                            isRunning = isTimerRunning,
                            isOvertime = isOvertime,
                            isPreparing = isPreparing,
                            modifier = Modifier.size(width = graphicWidth, height = graphicHeight),
                            isInitialState = isInitialState,
                            isRenderingPaused = isRenderingPaused,
                            overtimeSeconds = overtimeSeconds,
                            sessionSeed = uiState.sessionSeed,
                            onLightToStart = if (isInitialState) onStartTimer else null
                        )
                    } else {
                        val incenseBurnProgress = computeIncenseBurnProgress(
                            isPreparing = isPreparing,
                            isInitialState = isInitialState,
                            isOvertime = isOvertime,
                            selectedTimeInSeconds = selectedTimeInSeconds,
                            timeLeftInSeconds = timeLeftInSeconds,
                            progress = progress
                        )
                        val incenseWidth = minOf(
                            maxWidth * 0.90f,
                            if (isCompactHeight) 280.dp else 330.dp
                        ).coerceAtLeast(160.dp)
                        val incenseHeight = minOf(
                            preferredGraphicHeight,
                            maxHeight,
                            incenseWidth * 0.68f
                        ).coerceAtLeast(96.dp)

                        IncenseTimerGraphic(
                            burnProgress = incenseBurnProgress,
                            isRunning = isTimerRunning,
                            isOvertime = isOvertime,
                            isPreparing = isPreparing,
                            modifier = Modifier.size(width = incenseWidth, height = incenseHeight),
                            isInitialState = isInitialState,
                            isRenderingPaused = isRenderingPaused,
                            overtimeSeconds = overtimeSeconds,
                            onLightToStart = if (isInitialState) onStartTimer else null
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 4.dp else 10.dp))

                // Il blocco dei numeri ha sempre la stessa struttura (testo displayMedium + riga "Iniziale")
                // così candela e clessidra non si spostano di un pixel quando cambia lo stato del timer
                Box(contentAlignment = Alignment.TopCenter) {
                    if (isPreparing) {
                        Text(
                            text = "${stringResource(R.string.text_prepare)} ${prepTimeLeftSeconds}s",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = prepareAutoSize,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    val numbersAlpha = when {
                        isPreparing -> 0f
                        isOvertime -> if (hideTimerNumbers) 0f else 1f
                        else -> if (hideTimerNumbers && isTimerRunning) 0f else 1f
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.alpha(numbersAlpha)
                    ) {
                        if (isOvertime) {
                            Text(
                                text = "+${formatTime(overtimeSeconds)}",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = digitsAutoSize,
                                style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                                color = overtimeColor
                            )
                        } else {
                            Text(
                                text = if (selectedTimeInSeconds == -1 && !isTimerRunning && timeLeftInSeconds == 0) {
                                    "∞"
                                } else {
                                    formatTime(timeLeftInSeconds)
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = digitsAutoSize,
                                style = MaterialTheme.typography.displayMedium.copy(
                                    fontWeight = FontWeight.Light,
                                    color = stillColors.timerDigitsColor
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        StillInitialTimerLabel(initialLabelText = initialLabelText)
                    }
                }
            }
        } else {
            val circleInnerPadding = if (isCompactHeight || circleSize < 210.dp) 36.dp else 48.dp
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(circleSize)
                    .clickable(
                        enabled = !isInitialState,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        onToggleHideTimerNumbers()
                    }
            ) {
                ZenWheelTimerGraphic(
                    isRunning = isTimerRunning,
                    isInitialState = isInitialState,
                    isOvertime = isOvertime,
                    isPreparing = isPreparing,
                    modifier = Modifier.size(circleSize),
                    progress = progress,
                    isInfiniteMode = selectedTimeInSeconds == -1,
                    isRenderingPaused = isRenderingPaused,
                    onTouchToStart = if (isInitialState) onStartTimer else null
                )

                StillCircularTimerOverlayReadout(
                    uiState = uiState,
                    initialLabelText = initialLabelText,
                    overtimeColor = overtimeColor,
                    timerDigitsColor = stillColors.timerDigitsColor,
                    innerPadding = circleInnerPadding,
                    isEssentialTypography = false
                )
            }
        }
    }
}

@Composable
private fun StillInitialTimerLabel(initialLabelText: String?) {
    Text(
        text = initialLabelText ?: " ",
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = 8.sp,
            maxFontSize = 12.sp,
            stepSize = 0.5.sp
        ),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.alpha(if (initialLabelText != null) 1f else 0f)
    )
}

@Composable
private fun StillCircularTimerOverlayReadout(
    uiState: StillTimerCenterStageUiState,
    initialLabelText: String?,
    overtimeColor: Color,
    timerDigitsColor: Color,
    innerPadding: Dp,
    isEssentialTypography: Boolean
) {
    val labelSpacerHeight = if (isEssentialTypography) 4.dp else 2.dp
    val fontFeatureSettings = if (isEssentialTypography) "tnum" else null

    if (uiState.isPreparing) {
        val prepMinSp: TextUnit = if (isEssentialTypography) 18.sp else 16.sp
        val prepMaxSp: TextUnit = if (isEssentialTypography) 48.sp else 42.sp
        val prepStyle = if (isEssentialTypography) {
            MaterialTheme.typography.displayLarge.copy(
                fontSize = 48.sp,
                fontWeight = FontWeight.Light,
                fontFeatureSettings = fontFeatureSettings
            )
        } else {
            MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = innerPadding)
        ) {
            Text(
                text = stringResource(R.string.text_prepare),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.tertiary
            )
            Text(
                text = "${uiState.prepTimeLeftSeconds}s",
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = prepMinSp,
                    maxFontSize = prepMaxSp,
                    stepSize = 1.sp
                ),
                style = prepStyle,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    } else if (uiState.isOvertime) {
        val overtimeMinSp = if (isEssentialTypography) 16.sp else 14.sp
        val overtimeMaxSp = when {
            isEssentialTypography && uiState.overtimeSeconds >= 6000 -> 40.sp
            isEssentialTypography -> 48.sp
            uiState.overtimeSeconds >= 6000 -> 36.sp
            else -> 42.sp
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = innerPadding)
                .alpha(if (uiState.hideTimerNumbers) 0f else 1f)
        ) {
            Text(
                text = stringResource(R.string.text_extra),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
                color = overtimeColor
            )
            Text(
                text = "+${formatTime(uiState.overtimeSeconds)}",
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = overtimeMinSp,
                    maxFontSize = overtimeMaxSp,
                    stepSize = 1.sp
                ),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = overtimeMaxSp,
                    fontWeight = if (isEssentialTypography) FontWeight.Light else FontWeight.Bold,
                    fontFeatureSettings = fontFeatureSettings
                ),
                color = overtimeColor
            )
            Spacer(modifier = Modifier.height(labelSpacerHeight))
            StillInitialTimerLabel(initialLabelText = initialLabelText)
        }
    } else {
        val digitsMinSp = if (isEssentialTypography) 16.sp else 14.sp
        val isIdleInfinite = uiState.selectedTimeInSeconds == -1 &&
            !uiState.isTimerRunning &&
            uiState.timeLeftInSeconds == 0
        val digitsMaxSp = when {
            isIdleInfinite -> if (isEssentialTypography) 76.sp else 72.sp
            uiState.timeLeftInSeconds >= 6000 -> if (isEssentialTypography) 44.sp else 38.sp
            else -> if (isEssentialTypography) 54.sp else 44.sp
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = innerPadding)
                .alpha(if (uiState.hideTimerNumbers && uiState.isTimerRunning) 0f else 1f)
        ) {
            Text(
                text = if (isIdleInfinite) "∞" else formatTime(uiState.timeLeftInSeconds),
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = digitsMinSp,
                    maxFontSize = digitsMaxSp,
                    stepSize = 1.sp
                ),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = digitsMaxSp,
                    fontWeight = if (isEssentialTypography) FontWeight.ExtraLight else FontWeight.Light,
                    fontFeatureSettings = fontFeatureSettings,
                    color = timerDigitsColor,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                )
            )
            Spacer(modifier = Modifier.height(labelSpacerHeight))
            StillInitialTimerLabel(initialLabelText = initialLabelText)
        }
    }
}

@Composable
private fun GuidedBreathingCenterStage(
    uiState: StillTimerCenterStageUiState,
    circleSize: Dp,
    overtimeColor: Color,
    timerDigitsColor: Color,
    onStartTimer: () -> Unit,
    onToggleHideTimerNumbers: () -> Unit
) {
    val snapshot = uiState.breathingSnapshot
    val patternShort = when (uiState.breathingConfig.pattern) {
        BreathingPattern.COHERENT -> stringResource(R.string.breathing_pattern_coherent)
        BreathingPattern.BOX -> stringResource(R.string.breathing_pattern_box)
        BreathingPattern.RELAX_4_7_8 -> stringResource(R.string.breathing_pattern_478)
    }
    val vesselSize = if (uiState.isCompactHeight) {
        minOf(circleSize, 174.dp)
    } else {
        minOf(circleSize, 234.dp)
    }

    val labelsAlpha by animateFloatAsState(
        targetValue = if (uiState.hideTimerNumbers && uiState.isTimerRunning && !uiState.isPreparing) 0f else 1f,
        animationSpec = tween(durationMillis = 280),
        label = "breathing_zen_labels_alpha"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (uiState.isInitialState) {
                    onStartTimer()
                } else {
                    onToggleHideTimerNumbers()
                }
            }
    ) {
        GuidedBreathingGraphic(
            config = uiState.breathingConfig,
            snapshot = snapshot,
            isRunning = uiState.isTimerRunning,
            isInitialState = uiState.isInitialState,
            isPreparing = uiState.isPreparing,
            isOvertime = uiState.isOvertime,
            isRenderingPaused = uiState.isRenderingPaused,
            modifier = Modifier.size(vesselSize)
        )

        Spacer(modifier = Modifier.height(if (uiState.isCompactHeight) 6.dp else 12.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.alpha(labelsAlpha)
        ) {
            when {
                uiState.isPreparing -> {
                    Text(
                        text = "${stringResource(R.string.text_prepare)} ${uiState.prepTimeLeftSeconds}s",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = patternShort,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                uiState.isOvertime -> {
                    Text(
                        text = stringResource(R.string.text_extra),
                        style = MaterialTheme.typography.titleSmall,
                        color = overtimeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "+${formatTime(uiState.overtimeSeconds)}",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Light,
                            fontFeatureSettings = "tnum"
                        ),
                        color = overtimeColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                uiState.isInitialState || snapshot == null -> {
                    Text(
                        text = patternShort,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (uiState.breathingConfig.isUnlimited) {
                            "∞"
                        } else {
                            formatTime(uiState.breathingConfig.normalized().totalDurationSec)
                        },
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.ExtraLight,
                            fontFeatureSettings = "tnum"
                        ),
                        color = timerDigitsColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                else -> {
                    val phaseLabel = when (snapshot.phase) {
                        BreathingPhase.INHALE -> stringResource(R.string.tts_breath_inhale)
                        BreathingPhase.HOLD_IN, BreathingPhase.HOLD_OUT -> stringResource(R.string.tts_breath_hold)
                        BreathingPhase.EXHALE -> stringResource(R.string.tts_breath_exhale)
                    }
                    Text(
                        text = "$phaseLabel · ${snapshot.phaseRemainingSec}s",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = timerDigitsColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            snapshot.isUnlimited -> stringResource(R.string.breathing_cycle_format, snapshot.currentCycle)
                            snapshot.isFinishingLastCycle -> stringResource(R.string.breathing_last_cycle)
                            else -> formatTime(uiState.timeLeftInSeconds)
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (snapshot.isFinishingLastCycle) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun FiveRitesCenterStage(
    uiState: StillTimerCenterStageUiState,
    circleSize: Dp,
    overtimeColor: Color,
    timerDigitsColor: Color,
    onStartTimer: () -> Unit,
    onToggleHideTimerNumbers: () -> Unit
) {
    val context = LocalContext.current
    val snapshot = uiState.fiveRitesSnapshot
    val normConfig = uiState.fiveRitesConfig.normalized()
    val activeRites = remember(normConfig.riteOneMode) { normConfig.activeRites() }
    var previewIndex by remember(activeRites) { mutableIntStateOf(0) }
    val safePreviewIndex = previewIndex.coerceIn(0, (activeRites.size - 1).coerceAtLeast(0))
    val previewRite = activeRites.getOrElse(safePreviewIndex) { TibetanRite.RITE_1 }
    val firstActiveRite = activeRites.firstOrNull() ?: TibetanRite.RITE_1
    val estimatedTotalSec = ceil(normConfig.totalDurationMs() / 1000.0).toInt().coerceAtLeast(1)
    val figureSize = if (uiState.isCompactHeight) {
        minOf(circleSize, 168.dp)
    } else {
        minOf(circleSize, 226.dp)
    }
    var dragAccumulated by remember { mutableFloatStateOf(0f) }
    val labelsAlpha by animateFloatAsState(
        targetValue = if (uiState.hideTimerNumbers && uiState.isTimerRunning && !uiState.isPreparing) 0f else 1f,
        animationSpec = tween(durationMillis = 280),
        label = "five_rites_zen_labels_alpha"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (uiState.isInitialState && activeRites.size > 1) {
                    Modifier.pointerInput(activeRites) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragAccumulated = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                dragAccumulated += dragAmount
                            },
                            onDragEnd = {
                                if (dragAccumulated < -48f) {
                                    previewIndex = (safePreviewIndex + 1) % activeRites.size
                                } else if (dragAccumulated > 48f) {
                                    previewIndex = (safePreviewIndex - 1 + activeRites.size) % activeRites.size
                                }
                                dragAccumulated = 0f
                            },
                            onDragCancel = { dragAccumulated = 0f }
                        )
                    }
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (uiState.isInitialState) {
                    onStartTimer()
                } else {
                    onToggleHideTimerNumbers()
                }
            }
    ) {
        FiveRitesPoseGraphic(
            config = normConfig,
            snapshot = snapshot,
            isRunning = uiState.isTimerRunning,
            isInitialState = uiState.isInitialState,
            isPreparing = uiState.isPreparing,
            isOvertime = uiState.isOvertime,
            isRenderingPaused = uiState.isRenderingPaused,
            previewRiteOverride = if (uiState.isInitialState) previewRite else null,
            modifier = Modifier.size(figureSize)
        )

        Spacer(modifier = Modifier.height(if (uiState.isCompactHeight) 6.dp else 10.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.alpha(labelsAlpha)
        ) {
            when {
                uiState.isPreparing -> {
                    Text(
                        text = "${stringResource(R.string.text_prepare)} ${uiState.prepTimeLeftSeconds}s",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.five_rites_rite_header,
                            firstActiveRite.number,
                            getRiteDisplayName(context, firstActiveRite)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                uiState.isOvertime -> {
                    Text(
                        text = stringResource(R.string.five_rites_completed_label),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = overtimeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "+${formatTime(uiState.overtimeSeconds)}",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Light,
                            fontFeatureSettings = "tnum"
                        ),
                        color = overtimeColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                uiState.isInitialState || snapshot == null -> {
                    Text(
                        text = stringResource(
                            R.string.five_rites_rite_header,
                            previewRite.number,
                            getRiteDisplayName(context, previewRite)
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = timerDigitsColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${stringResource(R.string.five_rites_reps_label, normConfig.targetReps)} · ${formatTime(estimatedTotalSec)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (activeRites.size > 1) {
                        Spacer(modifier = Modifier.height(8.dp))
                        // Selettore discreto dei 5 riti per esplorare le pose prima dell'avvio
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            activeRites.forEachIndexed { idx, rite ->
                                val selected = idx == safePreviewIndex
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                            } else {
                                                Color.Transparent
                                            }
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            },
                                            shape = CircleShape
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            previewIndex = idx
                                        }
                                ) {
                                    Text(
                                        text = rite.number.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                snapshot.stage == FiveRitesStage.REST -> {
                    val upcoming = snapshot.nextRite ?: snapshot.currentRite
                    val restHintText = if (snapshot.isRestPreparing) {
                        stringResource(R.string.text_prepare)
                    } else {
                        stringResource(R.string.five_rites_rest_hands_on_hips_hint)
                    }
                    val restHintColor = if (snapshot.isRestPreparing) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    }
                    Text(
                        text = restHintText,
                        style = MaterialTheme.typography.labelMedium,
                        color = restHintColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${stringResource(R.string.five_rites_rest_header, upcoming.number)} · ${snapshot.stageRemainingSec}s",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                else -> {
                    Text(
                        text = stringResource(
                            R.string.five_rites_rite_header,
                            snapshot.currentRite.number,
                            getRiteDisplayName(context, snapshot.currentRite)
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = timerDigitsColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val primaryMetric = if (snapshot.isTimedRite) {
                        "${snapshot.stageRemainingSec}s"
                    } else {
                        stringResource(R.string.five_rites_rep_progress, snapshot.currentRep, snapshot.targetReps)
                    }
                    Text(
                        text = "$primaryMetric · ${formatTime(uiState.timeLeftInSeconds)}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Light,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
