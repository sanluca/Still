package com.sanluca.still

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sanluca.still.core.BREATHING_DEFAULT_DURATION_SEC
import com.sanluca.still.core.BREATHING_MAX_DURATION_SEC
import com.sanluca.still.core.BREATHING_MIN_DURATION_SEC
import com.sanluca.still.core.BREATHING_UNLIMITED_DURATION_SEC
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.FIVE_RITES_MAX_REPS
import com.sanluca.still.core.FIVE_RITES_MIN_REPS
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.FiveRitesStage
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.nextRiteReps
import com.sanluca.still.core.previousRiteReps
import com.sanluca.still.ui.theme.LocalStillColors

@Immutable
internal data class StillBottomControlsUiState(
    val isInitialState: Boolean,
    val isTimerRunning: Boolean,
    val isPreparing: Boolean,
    val isOvertime: Boolean,
    val selectedTimeInSeconds: Int,
    val activeSessionPlannedSeconds: Int,
    val lastTimedSeconds: Int,
    val timeLeftInSeconds: Int,
    val overtimeSeconds: Int,
    val isCompactHeight: Boolean,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val breathingConfig: BreathingConfig = BreathingConfig(),
    val fiveRitesConfig: FiveRitesConfig = FiveRitesConfig(),
    val lastTimedBreathingSeconds: Int = BREATHING_DEFAULT_DURATION_SEC,
    val guidedFollowUpMeditationSec: Int = 0,
    val isChainedMeditation: Boolean = false,
    val fiveRitesSnapshot: FiveRitesSnapshot? = null
)

@Immutable
internal data class StillBottomControlsActions(
    val onUpdateTimeSelection: (Int) -> Unit,
    val onAdjustActiveTimer: (Int) -> Unit,
    val onToggleTimer: () -> Unit,
    val onResetTimer: () -> Unit,
    val onSaveAndFinish: (Boolean) -> Unit,
    val onUpdateBreathingConfig: (BreathingConfig) -> Unit = {},
    val onUpdateFiveRitesConfig: (FiveRitesConfig) -> Unit = {},
    val onOpenGuidedOptions: () -> Unit = {},
    val onSkipGuidedStage: () -> Unit = {}
)

@Composable
internal fun StillBottomControls(
    uiState: StillBottomControlsUiState,
    actions: StillBottomControlsActions,
    modifier: Modifier = Modifier
) {
    val (
        isInitialState,
        isTimerRunning,
        isPreparing,
        isOvertime,
        selectedTimeInSeconds,
        activeSessionPlannedSeconds,
        lastTimedSeconds,
        timeLeftInSeconds,
        overtimeSeconds,
        isCompactHeight
    ) = uiState
    val (
        onUpdateTimeSelection,
        onAdjustActiveTimer,
        onToggleTimer,
        onResetTimer,
        onSaveAndFinish
    ) = actions
    val overtimeColor = LocalStillColors.current.overtime
    val isGuidedActiveMode = uiState.practiceMode.isGuided && !uiState.isChainedMeditation
    val canShowTimeRow = if (!isGuidedActiveMode) {
        isInitialState || (activeSessionPlannedSeconds > 0 && !isOvertime && !isPreparing)
    } else if (uiState.practiceMode == PracticeMode.FIVE_RITES) {
        isInitialState || (isTimerRunning && !isPreparing && !isOvertime && uiState.fiveRitesSnapshot?.isCompleted != true)
    } else {
        isInitialState
    }
    val timeRowAlpha by animateFloatAsState(
        targetValue = if (canShowTimeRow) 1f else 0f,
        label = "time_row_alpha"
    )
    val showSecondaryRow = isOvertime || (!isInitialState && !isTimerRunning)
    val secondaryRowAlpha by animateFloatAsState(
        targetValue = if (showSecondaryRow) 1f else 0f,
        label = "secondary_row_alpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (isCompactHeight) 96.dp else 130.dp)
            .padding(bottom = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // I controlli inferiori rimangono sempre nel layout e vengono mostrati/nascosti tramite alpha,
            // così l'altezza complessiva non cambia mai e la figura centrale resta ferma
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.alpha(timeRowAlpha)
            ) {
                if (uiState.practiceMode == PracticeMode.BREATHING && !uiState.isChainedMeditation) {
                    GuidedBreathingTopControlsRow(
                        config = uiState.breathingConfig,
                        lastTimedSec = uiState.lastTimedBreathingSeconds,
                        followUpMeditationSec = uiState.guidedFollowUpMeditationSec,
                        enabled = canShowTimeRow,
                        onUpdateConfig = actions.onUpdateBreathingConfig,
                        onOpenOptions = actions.onOpenGuidedOptions
                    )
                } else if (uiState.practiceMode == PracticeMode.FIVE_RITES && !uiState.isChainedMeditation) {
                    FiveRitesTopControlsRow(
                        config = uiState.fiveRitesConfig,
                        followUpMeditationSec = uiState.guidedFollowUpMeditationSec,
                        isInitialState = isInitialState,
                        isRestStage = uiState.fiveRitesSnapshot?.stage == FiveRitesStage.REST,
                        enabled = canShowTimeRow,
                        onUpdateConfig = actions.onUpdateFiveRitesConfig,
                        onOpenOptions = actions.onOpenGuidedOptions,
                        onSkipStage = actions.onSkipGuidedStage
                    )
                } else {
                val isInfinity = isInitialState && selectedTimeInSeconds == -1
                val currentBasisSeconds = if (isInitialState) selectedTimeInSeconds else timeLeftInSeconds
                val stepAutoSize = TextAutoSize.StepBased(
                    minFontSize = 7.sp,
                    maxFontSize = 14.sp,
                    stepSize = 0.5.sp
                )
                val infinityAutoSize = TextAutoSize.StepBased(
                    minFontSize = 8.sp,
                    maxFontSize = 18.sp,
                    stepSize = 0.5.sp
                )

                val stepButtonColors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.tertiary
                )
                val stepButtonBorder = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isInitialState) {
                                if (selectedTimeInSeconds > 300) onUpdateTimeSelection(selectedTimeInSeconds - 300)
                            } else {
                                onAdjustActiveTimer(-300)
                            }
                        },
                        enabled = canShowTimeRow && currentBasisSeconds > 300,
                        colors = stepButtonColors,
                        border = stepButtonBorder,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "-5m",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = stepAutoSize
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (isInitialState) {
                                if (selectedTimeInSeconds > 60) onUpdateTimeSelection(selectedTimeInSeconds - 60)
                            } else {
                                onAdjustActiveTimer(-60)
                            }
                        },
                        enabled = canShowTimeRow && currentBasisSeconds > 60,
                        colors = stepButtonColors,
                        border = stepButtonBorder,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "-1m",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = stepAutoSize
                        )
                    }

                    val onInfinityClick = {
                        if (isInfinity) {
                            onUpdateTimeSelection(lastTimedSeconds)
                        } else {
                            onUpdateTimeSelection(-1)
                        }
                    }
                    val infinityLabel: @Composable () -> Unit = {
                        Text(
                            text = "∞",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = infinityAutoSize,
                            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                        )
                    }

                    if (isInfinity) {
                        Button(
                            onClick = onInfinityClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                        ) { infinityLabel() }
                    } else {
                        OutlinedButton(
                            onClick = onInfinityClick,
                            enabled = isInitialState,
                            colors = stepButtonColors,
                            border = stepButtonBorder,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                        ) { infinityLabel() }
                    }

                    OutlinedButton(
                        onClick = {
                            if (isInitialState) {
                                onUpdateTimeSelection(if (isInfinity) 60 else selectedTimeInSeconds + 60)
                            } else {
                                onAdjustActiveTimer(60)
                            }
                        },
                        enabled = canShowTimeRow,
                        colors = stepButtonColors,
                        border = stepButtonBorder,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "+1m",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = stepAutoSize
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (isInitialState) {
                                onUpdateTimeSelection(if (isInfinity) 300 else selectedTimeInSeconds + 300)
                            } else {
                                onAdjustActiveTimer(300)
                            }
                        },
                        enabled = canShowTimeRow,
                        colors = stepButtonColors,
                        border = stepButtonBorder,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "+5m",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = stepAutoSize
                        )
                    }
                }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }

            // --- PULSANTE PRINCIPALE INIZIA / PAUSA / COMPLETA EXTRA ---
            val canStart = isTimerRunning || uiState.practiceMode.isGuided || selectedTimeInSeconds == -1 || timeLeftInSeconds > 0
            val mainButtonAutoSize = TextAutoSize.StepBased(
                minFontSize = 11.sp,
                maxFontSize = 16.sp,
                stepSize = 0.5.sp
            )
            val secondaryButtonAutoSize = TextAutoSize.StepBased(
                minFontSize = 10.sp,
                maxFontSize = 14.sp,
                stepSize = 0.5.sp
            )
            Button(
                onClick = {
                    if (isOvertime) {
                        onSaveAndFinish(true)
                    } else {
                        onToggleTimer()
                    }
                },
                enabled = isOvertime || canStart,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .heightIn(min = 54.dp)
                    .fillMaxWidth(if (isOvertime) 0.85f else 0.80f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = when {
                        isOvertime -> overtimeColor
                        isTimerRunning -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
            ) {
                Text(
                    text = when {
                        isOvertime -> stringResource(R.string.button_save_with_extra, (overtimeSeconds / 60))
                        isTimerRunning -> stringResource(R.string.button_pause)
                        !isInitialState -> stringResource(R.string.button_resume)
                        uiState.practiceMode == PracticeMode.BREATHING -> stringResource(R.string.button_start_breathing)
                        uiState.practiceMode == PracticeMode.FIVE_RITES && uiState.guidedFollowUpMeditationSec > 0 ->
                            stringResource(R.string.button_start_five_rites_meditation)
                        uiState.practiceMode == PracticeMode.FIVE_RITES -> stringResource(R.string.button_start_five_rites)
                        else -> stringResource(R.string.button_start_meditation)
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = mainButtonAutoSize,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isOvertime) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isOvertime) Color.Black else Color.Unspecified
                )
            }

            // Riga secondaria (Reset / Salva): sempre nel layout, visibile solo in pausa o in overtime
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(IntrinsicSize.Min)
                    .alpha(secondaryRowAlpha),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onResetTimer,
                    enabled = showSecondaryRow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.button_reset),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = secondaryButtonAutoSize
                    )
                }

                if (isOvertime) {
                    OutlinedButton(
                        onClick = { onSaveAndFinish(false) },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.button_save_planned),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = secondaryButtonAutoSize
                        )
                    }
                } else {
                    Button(
                        onClick = { onSaveAndFinish(false) },
                        enabled = showSecondaryRow,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.button_save_and_reset),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = secondaryButtonAutoSize
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuidedBreathingTopControlsRow(
    config: BreathingConfig,
    lastTimedSec: Int,
    followUpMeditationSec: Int,
    enabled: Boolean,
    onUpdateConfig: (BreathingConfig) -> Unit,
    onOpenOptions: () -> Unit
) {
    val norm = config.normalized()
    val chipAutoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 13.sp, stepSize = 0.5.sp)
    val stepButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
    val stepButtonBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Riga 1: selezione rapida ritmo (5-5 / 4-4-4-4 / 4-7-8)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                BreathingPattern.COHERENT to R.string.breathing_pattern_coherent_short,
                BreathingPattern.BOX to R.string.breathing_pattern_box_short,
                BreathingPattern.RELAX_4_7_8 to R.string.breathing_pattern_478_short
            ).forEach { (pattern, labelRes) ->
                val isSelected = norm.pattern == pattern
                if (isSelected) {
                    Button(
                        onClick = { onUpdateConfig(norm.copy(pattern = pattern)) },
                        enabled = enabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = chipAutoSize
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { onUpdateConfig(norm.copy(pattern = pattern)) },
                        enabled = enabled,
                        colors = stepButtonColors,
                        border = stepButtonBorder,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = chipAutoSize
                        )
                    }
                }
            }
        }

        // Riga 2: durata (-1m / ∞ / +1m) + Opzioni guidate
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    if (!norm.isUnlimited && norm.totalDurationSec > BREATHING_MIN_DURATION_SEC) {
                        val next = (norm.totalDurationSec - 60).coerceAtLeast(BREATHING_MIN_DURATION_SEC)
                        onUpdateConfig(norm.copy(totalDurationSec = next))
                    }
                },
                enabled = enabled && !norm.isUnlimited && norm.totalDurationSec > BREATHING_MIN_DURATION_SEC,
                colors = stepButtonColors,
                border = stepButtonBorder,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text("-1m", maxLines = 1, softWrap = false, autoSize = chipAutoSize)
            }

            if (norm.isUnlimited) {
                Button(
                    onClick = { onUpdateConfig(norm.copy(totalDurationSec = lastTimedSec)) },
                    enabled = enabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    ),
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Text("∞", maxLines = 1, softWrap = false, autoSize = chipAutoSize)
                }
            } else {
                OutlinedButton(
                    onClick = { onUpdateConfig(norm.copy(totalDurationSec = BREATHING_UNLIMITED_DURATION_SEC)) },
                    enabled = enabled,
                    colors = stepButtonColors,
                    border = stepButtonBorder,
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Text("∞", maxLines = 1, softWrap = false, autoSize = chipAutoSize)
                }
            }

            OutlinedButton(
                onClick = {
                    val base = if (norm.isUnlimited) 60 else norm.totalDurationSec + 60
                    onUpdateConfig(norm.copy(totalDurationSec = base.coerceAtMost(BREATHING_MAX_DURATION_SEC)))
                },
                enabled = enabled && (norm.isUnlimited || norm.totalDurationSec < BREATHING_MAX_DURATION_SEC),
                colors = stepButtonColors,
                border = stepButtonBorder,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text("+1m", maxLines = 1, softWrap = false, autoSize = chipAutoSize)
            }

            val optionsLabel = if (followUpMeditationSec > 0 && !norm.isUnlimited) {
                "${stringResource(R.string.button_guided_options)} +${followUpMeditationSec / 60}m"
            } else {
                stringResource(R.string.button_guided_options)
            }
            OutlinedButton(
                onClick = onOpenOptions,
                enabled = enabled,
                colors = stepButtonColors,
                border = stepButtonBorder,
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Text(
                    text = optionsLabel,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = chipAutoSize
                )
            }
        }
    }
}

@Composable
private fun FiveRitesTopControlsRow(
    config: FiveRitesConfig,
    followUpMeditationSec: Int,
    isInitialState: Boolean,
    isRestStage: Boolean,
    enabled: Boolean,
    onUpdateConfig: (FiveRitesConfig) -> Unit,
    onOpenOptions: () -> Unit,
    onSkipStage: () -> Unit
) {
    val norm = config.normalized()
    val chipAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)
    val stepButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
    val stepButtonBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))

    if (!isInitialState) {
        OutlinedButton(
            onClick = onSkipStage,
            enabled = enabled,
            colors = stepButtonColors,
            border = stepButtonBorder,
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = if (isRestStage) {
                    "${stringResource(R.string.button_skip_rest)} →"
                } else {
                    "${stringResource(R.string.button_skip_rite)} →"
                },
                maxLines = 1,
                softWrap = false,
                autoSize = chipAutoSize
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    onUpdateConfig(norm.copy(targetReps = previousRiteReps(norm.targetReps)))
                },
                enabled = enabled && norm.targetReps > FIVE_RITES_MIN_REPS,
                colors = stepButtonColors,
                border = stepButtonBorder,
                modifier = Modifier
                    .weight(0.75f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text("−2", maxLines = 1, softWrap = false, autoSize = chipAutoSize)
            }

            Button(
                onClick = onOpenOptions,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
                    contentColor = MaterialTheme.colorScheme.tertiary
                ),
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.five_rites_reps_label, norm.targetReps),
                    maxLines = 1,
                    softWrap = false,
                    fontWeight = FontWeight.SemiBold,
                    autoSize = chipAutoSize
                )
            }

            OutlinedButton(
                onClick = {
                    onUpdateConfig(norm.copy(targetReps = nextRiteReps(norm.targetReps)))
                },
                enabled = enabled && norm.targetReps < FIVE_RITES_MAX_REPS,
                colors = stepButtonColors,
                border = stepButtonBorder,
                modifier = Modifier
                    .weight(0.75f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text("+2", maxLines = 1, softWrap = false, autoSize = chipAutoSize)
            }

            val optionsLabel = if (followUpMeditationSec > 0) {
                "${stringResource(R.string.button_guided_options)} +${followUpMeditationSec / 60}m"
            } else {
                stringResource(R.string.button_guided_options)
            }
            OutlinedButton(
                onClick = onOpenOptions,
                enabled = enabled,
                colors = stepButtonColors,
                border = stepButtonBorder,
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Text(
                    text = optionsLabel,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = chipAutoSize
                )
            }
        }
    }
}
