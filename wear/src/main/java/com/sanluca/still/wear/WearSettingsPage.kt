@file:Suppress("WearMaterialTheme")

package com.sanluca.still.wear

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.media.AudioAttributes
import com.sanluca.still.core.ALERT_MODE_BOTH
import com.sanluca.still.core.ALERT_MODE_SOUND
import com.sanluca.still.core.ALERT_MODE_VIBRATION
import com.sanluca.still.core.BellSound
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.FIVE_RITES_MAX_CADENCE_SEC
import com.sanluca.still.core.FIVE_RITES_MAX_REPS
import com.sanluca.still.core.FIVE_RITES_MAX_REST_SEC
import com.sanluca.still.core.FIVE_RITES_MIN_CADENCE_SEC
import com.sanluca.still.core.FIVE_RITES_MIN_REPS
import com.sanluca.still.core.FIVE_RITES_MIN_REST_SEC
import com.sanluca.still.core.FIVE_RITES_RITE1_MAX_TIMED_SEC
import com.sanluca.still.core.FIVE_RITES_RITE1_MIN_TIMED_SEC
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode
import com.sanluca.still.core.nextRiteReps
import com.sanluca.still.core.playGongSound
import com.sanluca.still.core.previousRiteReps
import com.sanluca.still.core.triggerHapticGong
import com.sanluca.still.wear.ui.theme.StillColorPalette
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
internal fun WearSettingsPage(
    isParentSettingsPageVisible: Boolean,
    practiceChoice: WearPracticeChoice,
    onPracticeChoiceSelected: (WearPracticeChoice) -> Unit,
    breathingConfig: BreathingConfig,
    onBreathingPatternSelected: (BreathingPattern) -> Unit,
    fiveRitesConfig: FiveRitesConfig,
    onFiveRitesConfigChange: (FiveRitesConfig) -> Unit,
    guidedKeepScreenOn: Boolean,
    onGuidedKeepScreenOnChange: (Boolean) -> Unit,
    alertMode: Int,
    onAlertModeChange: (Int) -> Unit,
    gongFreqHz: Double,
    onGongFreqChange: (Double) -> Unit,
    gongVolumePercent: Int,
    onGongVolumeChange: (Int) -> Unit,
    selectedPalette: StillColorPalette,
    onPaletteSelected: (StillColorPalette) -> Unit,
    prepTimeSeconds: Int,
    onPrepTimeChange: (Int) -> Unit,
    prepColor: Color,
    onBackToTimer: () -> Unit,
    modifier: Modifier = Modifier,
    resetSubpageTick: Long = 0L,
    intervalMins: Int = 0,
    onIntervalMinsChange: (Int) -> Unit = {},
    startGongCount: Int = 1,
    onStartGongCountChange: (Int) -> Unit = {},
    intervalGongCount: Int = 1,
    onIntervalGongCountChange: (Int) -> Unit = {},
    endGongCount: Int = 3,
    onEndGongCountChange: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val isSoundEnabled = alertMode != ALERT_MODE_VIBRATION
    val activePageCount = wearSettingsPageCount(isSoundEnabled)
    val settingsPagerState = rememberPagerState(pageCount = { activePageCount })
    val practiceScrollState = rememberScrollState()
    val audioScrollState = rememberScrollState()
    val bellScrollState = rememberScrollState()
    val appearanceScrollState = rememberScrollState()
    val activePageScrollStates = if (isSoundEnabled) {
        listOf(practiceScrollState, audioScrollState, bellScrollState, appearanceScrollState)
    } else {
        listOf(practiceScrollState, audioScrollState, appearanceScrollState)
    }
    val settingsFocusRequester = remember { FocusRequester() }
    var rotaryInteractionTick by remember { mutableLongStateOf(0L) }
    var previewGongJob by remember { mutableStateOf<Job?>(null) }
    var heartRateGranted by remember { mutableStateOf(hasHeartRatePermission(context)) }
    var heartRateEnabledPref by remember {
        mutableStateOf(
            if (heartRateGranted) {
                isHeartRateTrackingEnabled(context)
            } else {
                if (isHeartRateTrackingEnabled(context)) {
                    setHeartRateTrackingEnabled(context, false)
                }
                false
            }
        )
    }
    val isHeartRateActive = heartRateGranted && heartRateEnabledPref

    fun refreshHeartRateState() {
        val grantedNow = hasHeartRatePermission(context)
        heartRateGranted = grantedNow
        if (!grantedNow) {
            if (isHeartRateTrackingEnabled(context)) {
                setHeartRateTrackingEnabled(context, false)
            }
            heartRateEnabledPref = false
            StillTimerService.clearHeartRateSamples()
        } else {
            heartRateEnabledPref = isHeartRateTrackingEnabled(context)
        }
    }

    val heartRatePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val grantedNow = granted || hasHeartRatePermission(context)
        heartRateGranted = grantedNow
        heartRateEnabledPref = grantedNow
        setHeartRateTrackingEnabled(context, grantedNow)
    }
    val currentIsVisible by rememberUpdatedState(isParentSettingsPageVisible)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshHeartRateState()
                if (currentIsVisible) {
                    settingsFocusRequester.requestFocus()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun playPreviewGong(freq: Double, vol: Int) {
        previewGongJob?.cancel()
        previewGongJob = coroutineScope.launch(Dispatchers.Default) {
            playGongSound(
                context = context,
                frequencyHz = freq,
                repeatCount = 1,
                volumePercent = vol,
                requestAudioFocus = false,
                usage = AudioAttributes.USAGE_ALARM,
                contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            previewGongJob?.cancel()
        }
    }

    LaunchedEffect(resetSubpageTick) {
        if (resetSubpageTick > 0L) {
            settingsPagerState.scrollToPage(0)
        }
    }

    LaunchedEffect(isParentSettingsPageVisible) {
        if (isParentSettingsPageVisible) {
            refreshHeartRateState()
            settingsFocusRequester.requestFocus()
        } else {
            previewGongJob?.cancel()
        }
    }

    LaunchedEffect(activePageCount) {
        if (settingsPagerState.currentPage >= activePageCount) {
            settingsPagerState.scrollToPage((activePageCount - 1).coerceAtLeast(0))
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                rotaryInteractionTick += 1L
                val pageIdx = settingsPagerState.currentPage.coerceIn(0, activePageCount - 1)
                val scrollState = activePageScrollStates[pageIdx]
                if (!settingsPagerState.isScrollInProgress) {
                    if (event.verticalScrollPixels > 0f) {
                        if (scrollState.canScrollForward) {
                            coroutineScope.launch { scrollState.scrollBy(event.verticalScrollPixels) }
                        } else if (pageIdx < activePageCount - 1) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch { settingsPagerState.animateScrollToPage(pageIdx + 1) }
                        }
                    } else if (event.verticalScrollPixels < 0f) {
                        if (scrollState.canScrollBackward) {
                            coroutineScope.launch { scrollState.scrollBy(event.verticalScrollPixels) }
                        } else if (pageIdx > 0) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch { settingsPagerState.animateScrollToPage(pageIdx - 1) }
                        }
                    }
                }
                true
            }
            .focusRequester(settingsFocusRequester)
            .focusable()
    ) {
        val diameter = minOf(maxWidth, maxHeight)
        val sideStartPadding = (diameter * 0.11f).coerceAtLeast(20.dp)
        val sideEndPadding = (diameter * 0.115f).coerceAtLeast(22.dp)
        val topBottomSafePadding = (diameter * 0.165f).coerceAtLeast(32.dp)

        VerticalPager(
            state = settingsPagerState,
            modifier = Modifier.fillMaxSize()
        ) { settingsPage ->
            when {
                settingsPage == 0 -> WearPracticeSettingsSubpage(
                    scrollState = practiceScrollState,
                    sideStartPadding = sideStartPadding,
                    sideEndPadding = sideEndPadding,
                    topBottomSafePadding = topBottomSafePadding,
                    practiceChoice = practiceChoice,
                    breathingConfig = breathingConfig,
                    fiveRitesConfig = fiveRitesConfig,
                    guidedKeepScreenOn = guidedKeepScreenOn,
                    onBackToTimer = onBackToTimer,
                    onPracticeChoiceSelected = { choice ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPracticeChoiceSelected(choice)
                    },
                    onBreathingPatternSelected = { pattern ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onBreathingPatternSelected(pattern)
                    },
                    onFiveRitesConfigChange = { updated ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFiveRitesConfigChange(updated)
                    },
                    onGuidedKeepScreenOnChange = { enabled ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onGuidedKeepScreenOnChange(enabled)
                    }
                )

                settingsPage == 1 -> WearAudioSettingsSubpage(
                    scrollState = audioScrollState,
                    sideStartPadding = sideStartPadding,
                    sideEndPadding = sideEndPadding,
                    topBottomSafePadding = topBottomSafePadding,
                    alertMode = alertMode,
                    isSoundEnabled = isSoundEnabled,
                    gongVolumePercent = gongVolumePercent,
                    isHeartRateActive = isHeartRateActive,
                    heartRateGranted = heartRateGranted,
                    onBackToTimer = {
                        coroutineScope.launch { settingsPagerState.animateScrollToPage(0) }
                    },
                    onAlertModeSelected = { modeValue ->
                        onAlertModeChange(modeValue)
                        if (modeValue == ALERT_MODE_BOTH || modeValue == ALERT_MODE_VIBRATION) {
                            triggerHapticGong(context, repeatCount = 1)
                        }
                        if (modeValue == ALERT_MODE_BOTH || modeValue == ALERT_MODE_SOUND) {
                            playPreviewGong(gongFreqHz, gongVolumePercent)
                        } else {
                            previewGongJob?.cancel()
                        }
                    },
                    onGongVolumeChange = { newVol ->
                        onGongVolumeChange(newVol)
                        playPreviewGong(gongFreqHz, newVol)
                    },
                    onHeartRateDisable = {
                        heartRateEnabledPref = false
                        setHeartRateTrackingEnabled(context, false)
                        StillTimerService.clearHeartRateSamples()
                    },
                    onHeartRateEnable = {
                        if (hasHeartRatePermission(context)) {
                            heartRateGranted = true
                            heartRateEnabledPref = true
                            setHeartRateTrackingEnabled(context, true)
                        } else {
                            heartRatePermissionLauncher.launch(requiredHeartRatePermission())
                        }
                    },
                    intervalMins = intervalMins,
                    onIntervalMinsChange = { mins ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onIntervalMinsChange(mins)
                    },
                    startGongCount = startGongCount,
                    onStartGongCountChange = { count ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onStartGongCountChange(count)
                    },
                    intervalGongCount = intervalGongCount,
                    onIntervalGongCountChange = { count ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onIntervalGongCountChange(count)
                    },
                    endGongCount = endGongCount,
                    onEndGongCountChange = { count ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onEndGongCountChange(count)
                    }
                )

                settingsPage == 2 && isSoundEnabled -> WearBellSoundSubpage(
                    scrollState = bellScrollState,
                    sideStartPadding = sideStartPadding,
                    sideEndPadding = sideEndPadding,
                    topBottomSafePadding = topBottomSafePadding,
                    gongFreqHz = gongFreqHz,
                    isSoundEnabled = isSoundEnabled,
                    onBackToPreviousSubpage = {
                        coroutineScope.launch { settingsPagerState.animateScrollToPage(1) }
                    },
                    onBellSelected = { bell ->
                        onGongFreqChange(bell.code)
                        playPreviewGong(bell.code, gongVolumePercent)
                    }
                )

                else -> WearAppearanceSettingsSubpage(
                    scrollState = appearanceScrollState,
                    sideStartPadding = sideStartPadding,
                    sideEndPadding = sideEndPadding,
                    topBottomSafePadding = topBottomSafePadding,
                    selectedPalette = selectedPalette,
                    prepTimeSeconds = prepTimeSeconds,
                    prepColor = prepColor,
                    onBackToPreviousSubpage = {
                        val previousPage = if (isSoundEnabled) 2 else 1
                        coroutineScope.launch { settingsPagerState.animateScrollToPage(previousPage) }
                    },
                    onPaletteSelected = { palette ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPaletteSelected(palette)
                    },
                    onPrepTimeChange = onPrepTimeChange
                )
            }
        }

        val activePageIdx = settingsPagerState.currentPage.coerceIn(0, activePageScrollStates.lastIndex)
        val activeScrollState = activePageScrollStates[activePageIdx]

        WearSettingsPageIndicator(
            currentPage = activePageIdx,
            pageCount = activePageCount,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 5.dp)
        )

        WearSettingsScrollbar(
            scrollState = activeScrollState,
            pageIndex = activePageIdx,
            isScreenVisible = isParentSettingsPageVisible,
            interactionTick = rotaryInteractionTick
        )
    }
}

@Composable
private fun WearPracticeSettingsSubpage(
    scrollState: ScrollState,
    sideStartPadding: Dp,
    sideEndPadding: Dp,
    topBottomSafePadding: Dp,
    practiceChoice: WearPracticeChoice,
    breathingConfig: BreathingConfig,
    fiveRitesConfig: FiveRitesConfig,
    guidedKeepScreenOn: Boolean,
    onBackToTimer: () -> Unit,
    onPracticeChoiceSelected: (WearPracticeChoice) -> Unit,
    onBreathingPatternSelected: (BreathingPattern) -> Unit,
    onFiveRitesConfigChange: (FiveRitesConfig) -> Unit,
    onGuidedKeepScreenOnChange: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = sideStartPadding,
                end = sideEndPadding,
                top = topBottomSafePadding,
                bottom = topBottomSafePadding
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsHeaderButton(
            text = "‹ " + stringResource(R.string.settings_practice_title),
            onClick = onBackToTimer
        )

        val practiceOptions = listOf(
            WearPracticeChoice.MEDITATION to stringResource(R.string.practice_meditation),
            WearPracticeChoice.BREATHING to stringResource(R.string.practice_breathing),
            WearPracticeChoice.FIVE_RITES to stringResource(R.string.practice_five_rites),
            WearPracticeChoice.FIVE_RITES_MEDITATION to stringResource(R.string.practice_five_rites_meditation)
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            practiceOptions.forEach { (choice, label) ->
                SettingsPillChip(
                    text = label,
                    selected = practiceChoice == choice,
                    onClick = { onPracticeChoiceSelected(choice) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (practiceChoice.practiceMode == PracticeMode.BREATHING) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_breathing_pattern),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val patterns = listOf(
                        BreathingPattern.COHERENT to "${stringResource(R.string.breath_pattern_coherent)} 5-5",
                        BreathingPattern.BOX to "${stringResource(R.string.breath_pattern_box)} 4-4-4-4",
                        BreathingPattern.RELAX_4_7_8 to "${stringResource(R.string.breath_pattern_4_7_8)} 4-7-8"
                    )
                    patterns.forEach { (pattern, label) ->
                        SettingsPillChip(
                            text = label,
                            selected = breathingConfig.pattern == pattern,
                            onClick = { onBreathingPatternSelected(pattern) }
                        )
                    }
                }
            }
        }

        if (practiceChoice.practiceMode == PracticeMode.FIVE_RITES) {
            // Ripetizioni (3..21 dispari)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_five_rites_reps),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsStepChip(
                        text = "-2",
                        enabled = fiveRitesConfig.targetReps > FIVE_RITES_MIN_REPS,
                        fontSizeSp = 11f,
                        onClick = {
                            onFiveRitesConfigChange(
                                fiveRitesConfig.copy(targetReps = previousRiteReps(fiveRitesConfig.targetReps))
                            )
                        }
                    )
                    Text(
                        text = "${fiveRitesConfig.targetReps}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsStepChip(
                        text = "+2",
                        enabled = fiveRitesConfig.targetReps < FIVE_RITES_MAX_REPS,
                        fontSizeSp = 11f,
                        onClick = {
                            onFiveRitesConfigChange(
                                fiveRitesConfig.copy(targetReps = nextRiteReps(fiveRitesConfig.targetReps))
                            )
                        }
                    )
                }
            }

            // Rito 1: Ripetizioni / Tempo / Salta
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_five_rites_rite1),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val rite1Modes = listOf(
                        RiteOneMode.REPS to stringResource(R.string.settings_rite1_reps),
                        RiteOneMode.TIMED to stringResource(R.string.settings_rite1_timed),
                        RiteOneMode.SKIP to stringResource(R.string.settings_rite1_skip)
                    )
                    rite1Modes.forEach { (mode, label) ->
                        SettingsPillChip(
                            text = label,
                            selected = fiveRitesConfig.riteOneMode == mode,
                            onClick = { onFiveRitesConfigChange(fiveRitesConfig.copy(riteOneMode = mode)) }
                        )
                    }
                }
                if (fiveRitesConfig.riteOneMode == RiteOneMode.TIMED) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsStepChip(
                            text = "-5s",
                            enabled = fiveRitesConfig.riteOneDurationSec > FIVE_RITES_RITE1_MIN_TIMED_SEC,
                            fontSizeSp = 11f,
                            onClick = {
                                onFiveRitesConfigChange(
                                    fiveRitesConfig.copy(riteOneDurationSec = fiveRitesConfig.riteOneDurationSec - 5)
                                )
                            }
                        )
                        Text(
                            text = "${fiveRitesConfig.riteOneDurationSec}s",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.primary
                        )
                        SettingsStepChip(
                            text = "+5s",
                            enabled = fiveRitesConfig.riteOneDurationSec < FIVE_RITES_RITE1_MAX_TIMED_SEC,
                            fontSizeSp = 11f,
                            onClick = {
                                onFiveRitesConfigChange(
                                    fiveRitesConfig.copy(riteOneDurationSec = fiveRitesConfig.riteOneDurationSec + 5)
                                )
                            }
                        )
                    }
                }
            }

            // Cadenza
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_five_rites_cadence),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsStepChip(
                        text = "-1s",
                        enabled = fiveRitesConfig.repCadenceSec > FIVE_RITES_MIN_CADENCE_SEC,
                        fontSizeSp = 11f,
                        onClick = {
                            onFiveRitesConfigChange(
                                fiveRitesConfig.copy(repCadenceSec = fiveRitesConfig.repCadenceSec - 1)
                            )
                        }
                    )
                    Text(
                        text = "${fiveRitesConfig.repCadenceSec}s",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsStepChip(
                        text = "+1s",
                        enabled = fiveRitesConfig.repCadenceSec < FIVE_RITES_MAX_CADENCE_SEC,
                        fontSizeSp = 11f,
                        onClick = {
                            onFiveRitesConfigChange(
                                fiveRitesConfig.copy(repCadenceSec = fiveRitesConfig.repCadenceSec + 1)
                            )
                        }
                    )
                }
            }

            // Pausa tra i Riti
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_five_rites_rest),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsStepChip(
                        text = "-5s",
                        enabled = fiveRitesConfig.restBetweenRitesSec > FIVE_RITES_MIN_REST_SEC,
                        fontSizeSp = 11f,
                        onClick = {
                            onFiveRitesConfigChange(
                                fiveRitesConfig.copy(restBetweenRitesSec = fiveRitesConfig.restBetweenRitesSec - 5)
                            )
                        }
                    )
                    Text(
                        text = "${fiveRitesConfig.restBetweenRitesSec}s",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary
                    )
                    SettingsStepChip(
                        text = "+5s",
                        enabled = fiveRitesConfig.restBetweenRitesSec < FIVE_RITES_MAX_REST_SEC,
                        fontSizeSp = 11f,
                        onClick = {
                            onFiveRitesConfigChange(
                                fiveRitesConfig.copy(restBetweenRitesSec = fiveRitesConfig.restBetweenRitesSec + 5)
                            )
                        }
                    )
                }
            }
        }

        // Schermo attivo (solo per pratiche guidate: Respiro / 5 Riti)
        if (practiceChoice.practiceMode.isGuided) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_keep_screen_on),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsPillChip(
                        text = stringResource(R.string.settings_hr_off),
                        selected = !guidedKeepScreenOn,
                        onClick = { onGuidedKeepScreenOnChange(false) }
                    )
                    SettingsPillChip(
                        text = stringResource(R.string.settings_hr_on),
                        selected = guidedKeepScreenOn,
                        onClick = { onGuidedKeepScreenOnChange(true) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WearAudioSettingsSubpage(
    scrollState: ScrollState,
    sideStartPadding: Dp,
    sideEndPadding: Dp,
    topBottomSafePadding: Dp,
    alertMode: Int,
    isSoundEnabled: Boolean,
    gongVolumePercent: Int,
    isHeartRateActive: Boolean,
    heartRateGranted: Boolean,
    onBackToTimer: () -> Unit,
    onAlertModeSelected: (Int) -> Unit,
    onGongVolumeChange: (Int) -> Unit,
    onHeartRateDisable: () -> Unit,
    onHeartRateEnable: () -> Unit,
    intervalMins: Int = 0,
    onIntervalMinsChange: (Int) -> Unit = {},
    startGongCount: Int = 1,
    onStartGongCountChange: (Int) -> Unit = {},
    intervalGongCount: Int = 1,
    onIntervalGongCountChange: (Int) -> Unit = {},
    endGongCount: Int = 3,
    onEndGongCountChange: (Int) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = sideStartPadding,
                end = sideEndPadding,
                top = topBottomSafePadding,
                bottom = topBottomSafePadding
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsHeaderButton(
            text = "‹ " + stringResource(R.string.settings_title),
            onClick = onBackToTimer
        )

        // 1. MODALITA AVVISO (FlowRow adattiva, zero taglio su 192 dp e font Largest)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_alert_mode),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val modeOptions = listOf(
                    ALERT_MODE_BOTH to stringResource(R.string.alert_mode_both),
                    ALERT_MODE_SOUND to stringResource(R.string.alert_mode_bell),
                    ALERT_MODE_VIBRATION to stringResource(R.string.alert_mode_vibrate)
                )
                modeOptions.forEach { (modeValue, labelText) ->
                    SettingsPillChip(
                        text = labelText,
                        selected = alertMode == modeValue,
                        onClick = { onAlertModeSelected(modeValue) }
                    )
                }
            }
        }

        // 2. VOLUME CAMPANA (visibile solo se le campane sono attive)
        if (isSoundEnabled) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_gong_volume),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsStepChip(
                        text = "−",
                        enabled = gongVolumePercent > 20,
                        fontSizeSp = 14f,
                        onClick = {
                            if (gongVolumePercent > 20) {
                                onGongVolumeChange((gongVolumePercent - 20).coerceAtLeast(20))
                            }
                        }
                    )

                    Text(
                        text = "$gongVolumePercent%",
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.primary
                    )

                    SettingsStepChip(
                        text = "+",
                        enabled = gongVolumePercent < 100,
                        fontSizeSp = 14f,
                        onClick = {
                            if (gongVolumePercent < 100) {
                                onGongVolumeChange((gongVolumePercent + 20).coerceAtMost(100))
                            }
                        }
                    )
                }
            }
        }

        // 3. RINTOCCHI / VIBRAZIONI INIZIO (1 / 2 / 3)
        WearStrikeCountSection(
            label = stringResource(R.string.settings_start_strikes),
            selectedCount = startGongCount,
            onSelectCount = onStartGongCountChange
        )

        // 4. RINTOCCHI / VIBRAZIONI FINE (1 / 2 / 3)
        WearStrikeCountSection(
            label = stringResource(R.string.settings_end_strikes),
            selectedCount = endGongCount,
            onSelectCount = onEndGongCountChange
        )

        // 5. CAMPANA / VIBRAZIONE INTERMEDIA (Off, 1m..60m + 1/2/3 rintocchi)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_interval_label),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsStepChip(
                    text = "−",
                    enabled = intervalMins > 0,
                    fontSizeSp = 14f,
                    onClick = {
                        val prev = previousWearIntervalStep(intervalMins)
                        onIntervalMinsChange(prev)
                    }
                )

                Text(
                    text = if (intervalMins <= 0) {
                        stringResource(R.string.settings_interval_off)
                    } else {
                        "${intervalMins}m"
                    },
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = if (intervalMins > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )

                SettingsStepChip(
                    text = "+",
                    enabled = intervalMins < 60,
                    fontSizeSp = 14f,
                    onClick = {
                        val next = nextWearIntervalStep(intervalMins)
                        onIntervalMinsChange(next)
                    }
                )
            }
        }

        if (intervalMins > 0) {
            WearStrikeCountSection(
                label = stringResource(R.string.settings_interval_strikes),
                selectedCount = intervalGongCount,
                onSelectCount = onIntervalGongCountChange
            )
        }

        // 6. RILEVAMENTO BATTITO CARDIACO (Off / On in FlowRow adattiva)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_hr_label),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SettingsPillChip(
                    text = stringResource(R.string.settings_hr_off),
                    selected = !isHeartRateActive,
                    onClick = onHeartRateDisable
                )
                SettingsPillChip(
                    text = stringResource(R.string.settings_hr_on),
                    selected = isHeartRateActive,
                    accentTextWhenUnselected = !heartRateGranted,
                    onClick = onHeartRateEnable
                )
            }
        }
    }
}

private val WEAR_INTERVAL_STEPS_MINS = intArrayOf(0, 1, 2, 3, 5, 10, 15, 20, 30, 45, 60)

internal fun nextWearIntervalStep(currentMins: Int): Int =
    WEAR_INTERVAL_STEPS_MINS.firstOrNull { it > currentMins } ?: WEAR_INTERVAL_STEPS_MINS.last()

internal fun previousWearIntervalStep(currentMins: Int): Int =
    WEAR_INTERVAL_STEPS_MINS.lastOrNull { it < currentMins } ?: 0

@Composable
private fun WearStrikeCountSection(
    label: String,
    selectedCount: Int,
    onSelectCount: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(1, 2, 3).forEach { count ->
                SettingsPillChip(
                    text = count.toString(),
                    selected = selectedCount == count,
                    onClick = { onSelectCount(count) }
                )
            }
        }
    }
}

@Composable
private fun WearBellSoundSubpage(
    scrollState: ScrollState,
    sideStartPadding: Dp,
    sideEndPadding: Dp,
    topBottomSafePadding: Dp,
    gongFreqHz: Double,
    isSoundEnabled: Boolean,
    onBackToPreviousSubpage: () -> Unit,
    onBellSelected: (BellSound) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = sideStartPadding,
                end = sideEndPadding,
                top = topBottomSafePadding,
                bottom = topBottomSafePadding
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SettingsHeaderButton(
            text = "⌃ " + stringResource(R.string.settings_gong_sound),
            onClick = onBackToPreviousSubpage
        )

        val selectedBell = BellSound.fromCode(gongFreqHz, BellSound.CLASSIC_BOWL)

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            BellSound.entries.forEach { bell ->
                SettingsPillChip(
                    text = stringResource(bell.labelRes),
                    selected = selectedBell == bell,
                    enabled = isSoundEnabled,
                    minHeight = 48.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onBellSelected(bell) }
                )
            }
        }
    }
}

@Composable
private fun WearAppearanceSettingsSubpage(
    scrollState: ScrollState,
    sideStartPadding: Dp,
    sideEndPadding: Dp,
    topBottomSafePadding: Dp,
    selectedPalette: StillColorPalette,
    prepTimeSeconds: Int,
    prepColor: Color,
    onBackToPreviousSubpage: () -> Unit,
    onPaletteSelected: (StillColorPalette) -> Unit,
    onPrepTimeChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = sideStartPadding,
                end = sideEndPadding,
                top = topBottomSafePadding,
                bottom = topBottomSafePadding
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsHeaderButton(
            text = "⌃ " + stringResource(R.string.settings_title),
            onClick = onBackToPreviousSubpage
        )

        // 1. SELETTORE TEMA (4 PALLINI COLORATI SU SINGOLA RIGA ANCHE SU 192 DP)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.settings_color_theme,
                    stringResource(selectedPalette.labelRes)
                ),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StillColorPalette.entries.forEach { palette ->
                    val isSelected = selectedPalette == palette
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable {
                                onPaletteSelected(palette)
                            }
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(palette.swatchColor.copy(alpha = 0.22f), CircleShape)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(if (isSelected) 22.dp else 19.dp)
                                .background(palette.swatchColor, CircleShape)
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.outline.copy(alpha = 0.40f),
                                    shape = CircleShape
                                )
                        )
                    }
                }
            }
        }

        // 2. PREPARAZIONE (-5s / +5s sempre su singola riga)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_prep_time),
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsStepChip(
                    text = "-5s",
                    enabled = prepTimeSeconds >= 5,
                    fontSizeSp = 11f,
                    onClick = {
                        if (prepTimeSeconds >= 5) {
                            onPrepTimeChange(prepTimeSeconds - 5)
                        }
                    }
                )

                Text(
                    text = "${prepTimeSeconds}s",
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = prepColor
                )

                SettingsStepChip(
                    text = "+5s",
                    enabled = true,
                    fontSizeSp = 11f,
                    onClick = {
                        onPrepTimeChange(prepTimeSeconds + 5)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = stringResource(R.string.settings_app_version, BuildConfig.VERSION_NAME),
            fontSize = 11.sp,
            lineHeight = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}

internal fun wearSettingsPageCount(isSoundEnabled: Boolean): Int =
    if (isSoundEnabled) SETTINGS_PAGE_COUNT else SETTINGS_PAGE_COUNT - 1

internal data class WearScrollIndicatorMetrics(
    val isScrollable: Boolean,
    val positionFraction: Float,
    val sizeFraction: Float
)

internal fun computeWearScrollIndicatorMetrics(
    scrollValue: Int,
    maxValue: Int,
    viewportSize: Int
): WearScrollIndicatorMetrics {
    if (maxValue <= 0 || maxValue == Int.MAX_VALUE) {
        return WearScrollIndicatorMetrics(
            isScrollable = false,
            positionFraction = 0f,
            sizeFraction = 1f
        )
    }
    val position = (scrollValue.toFloat() / maxValue.toFloat()).coerceIn(0f, 1f)
    val size = if (viewportSize > 0) {
        (viewportSize.toFloat() / (viewportSize.toFloat() + maxValue.toFloat())).coerceIn(0.22f, 0.80f)
    } else {
        0.30f
    }
    return WearScrollIndicatorMetrics(
        isScrollable = true,
        positionFraction = position,
        sizeFraction = size
    )
}

@Composable
private fun WearSettingsScrollbar(
    scrollState: ScrollState,
    pageIndex: Int,
    isScreenVisible: Boolean,
    interactionTick: Long,
    modifier: Modifier = Modifier
) {
    val isScrollable by remember(scrollState) {
        derivedStateOf {
            scrollState.maxValue in 1 until Int.MAX_VALUE
        }
    }
    var isIndicatorVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isScreenVisible, pageIndex, isScrollable, scrollState, interactionTick) {
        if (!isScreenVisible || !isScrollable) {
            isIndicatorVisible = false
            return@LaunchedEffect
        }
        snapshotFlow { scrollState.value to scrollState.isScrollInProgress }
            .collectLatest { (_, isScrolling) ->
                isIndicatorVisible = true
                if (!isScrolling) {
                    delay(2.seconds)
                    isIndicatorVisible = false
                }
            }
    }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (isIndicatorVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (isIndicatorVisible) 120 else 350),
        label = "wear_scrollbar_alpha"
    )

    if (indicatorAlpha <= 0.005f || !isScrollable) return

    val isScreenRound = LocalConfiguration.current.isScreenRound
    val trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.24f * indicatorAlpha)
    val thumbColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f * indicatorAlpha)

    Canvas(modifier = modifier.fillMaxSize()) {
        val (canScroll, positionFraction, sizeFraction) = computeWearScrollIndicatorMetrics(
            scrollValue = scrollState.value,
            maxValue = scrollState.maxValue,
            viewportSize = scrollState.viewportSize
        )
        if (!canScroll) return@Canvas

        val strokeWidthPx = 4.dp.toPx()
        val edgeInsetPx = 3.dp.toPx() + strokeWidthPx / 2f

        if (isScreenRound) {
            val diameterPx = (minOf(size.width, size.height) - edgeInsetPx * 2f).coerceAtLeast(10f)
            val topLeft = Offset(
                (size.width - diameterPx) / 2f,
                (size.height - diameterPx) / 2f
            )
            val arcSize = Size(diameterPx, diameterPx)
            val stroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)

            val trackSweepAngle = 50f
            val trackStartAngle = -trackSweepAngle / 2f
            val thumbSweepAngle = trackSweepAngle * sizeFraction
            val thumbStartAngle =
                trackStartAngle + (trackSweepAngle - thumbSweepAngle) * positionFraction

            drawArc(
                color = trackColor,
                startAngle = trackStartAngle,
                sweepAngle = trackSweepAngle,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke
            )
            drawArc(
                color = thumbColor,
                startAngle = thumbStartAngle,
                sweepAngle = thumbSweepAngle,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke
            )
        } else {
            val x = size.width - edgeInsetPx
            val trackHeight = size.height * 0.45f
            val trackTop = (size.height - trackHeight) / 2f
            val thumbHeight = trackHeight * sizeFraction
            val thumbTop = trackTop + (trackHeight - thumbHeight) * positionFraction

            drawLine(
                color = trackColor,
                start = Offset(x, trackTop),
                end = Offset(x, trackTop + trackHeight),
                strokeWidth = strokeWidthPx,
                cap = StrokeCap.Round
            )
            drawLine(
                color = thumbColor,
                start = Offset(x, thumbTop),
                end = Offset(x, thumbTop + thumbHeight),
                strokeWidth = strokeWidthPx,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun WearSettingsPageIndicator(
    currentPage: Int,
    modifier: Modifier = Modifier,
    pageCount: Int = SETTINGS_PAGE_COUNT
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        repeat(pageCount) { idx ->
            val selected = currentPage == idx
            Box(
                modifier = Modifier
                    .size(if (selected) 6.dp else 4.dp)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        CircleShape
                    )
            )
        }
    }
}
