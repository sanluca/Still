package com.sanluca.still

import android.widget.Toast
import com.sanluca.still.core.ALERT_MODE_BOTH
import com.sanluca.still.core.ALERT_MODE_SOUND
import com.sanluca.still.core.ALERT_MODE_VIBRATION
import com.sanluca.still.core.BellSound
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.triggerHapticGong
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sanluca.still.ui.theme.StillColorPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
internal data class StillSettingsUiState(
    val prepTimeSeconds: Int,
    val intervalMins: Int,
    val gongFreqHz: Double,
    val intervalGongFreqHz: Double,
    val gongVolumePercent: Int,
    val alertMode: Int,
    val timerStyle: Int,
    val selectedPalette: StillColorPalette,
    val autoDndEnabled: Boolean,
    val dndGranted: Boolean,
    val isHealthConnected: Boolean,
    val isResyncing: Boolean,
    val ambientSoundscape: AmbientSoundscape = AmbientSoundscape.OFF,
    val ambientVolumePercent: Int = 50,
    val customAmbientUri: String? = null,
    val customAmbientName: String? = null,
    val presetCount: Int = 0,
    val reminderSummary: String = "",
    val startGongCount: Int = 1,
    val intervalGongCount: Int = 1,
    val endGongCount: Int = 3,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val guidedFollowUpMeditationSec: Int = 0,
    val canChangePracticeMode: Boolean = true
)

@Immutable
internal data class StillSettingsActions(
    val onPrepTimeChange: (Int) -> Unit,
    val onIntervalMinsChange: (Int) -> Unit,
    val onGongFreqChange: (Double) -> Unit,
    val onIntervalGongFreqChange: (Double) -> Unit,
    val onGongVolumeChange: (Int) -> Unit,
    val onAlertModeChange: (Int) -> Unit,
    val onTimerStyleChange: (Int) -> Unit,
    val onPaletteSelected: (StillColorPalette) -> Unit,
    val onAutoDndChange: (Boolean) -> Unit,
    val onResyncHealth: () -> Unit,
    val onConnectHealth: () -> Unit,
    val onDismiss: () -> Unit,
    val onAmbientSoundscapeChange: (AmbientSoundscape) -> Unit = {},
    val onAmbientVolumeChange: (Int) -> Unit = {},
    val onPickCustomAudio: () -> Unit = {},
    val onOpenPresetManager: () -> Unit = {},
    val onOpenReminderSettings: () -> Unit = {},
    val onStartGongCountChange: (Int) -> Unit = {},
    val onIntervalGongCountChange: (Int) -> Unit = {},
    val onEndGongCountChange: (Int) -> Unit = {},
    val onOpenGuidedOptions: () -> Unit = {},
    val onSelectPracticeChoice: (PracticeMode, Boolean) -> Unit = { _, _ -> },
    val onGuidedFollowUpMeditationSecChange: (Int) -> Unit = {}
)

private enum class SettingsTab(val labelRes: Int) {
    BELLS(R.string.settings_tab_bells),
    AMBIENT(R.string.settings_tab_ambient),
    STYLE(R.string.settings_tab_style),
    SYSTEM(R.string.settings_tab_system)
}

@Composable
internal fun StillSettingsDialog(
    uiState: StillSettingsUiState,
    actions: StillSettingsActions
) {
    val context = LocalContext.current
    val audioPreview = rememberAudioPreviewController(context)
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedTab = SettingsTab.entries.getOrElse(selectedTabIndex) { SettingsTab.BELLS }

    var prepInputText by rememberSaveable { mutableStateOf(uiState.prepTimeSeconds.toString()) }
    var intervalInputText by rememberSaveable { mutableStateOf(uiState.intervalMins.toString()) }

    LaunchedEffect(uiState.prepTimeSeconds) {
        if ((prepInputText.toIntOrNull() ?: 0) != uiState.prepTimeSeconds) {
            prepInputText = uiState.prepTimeSeconds.toString()
        }
    }
    LaunchedEffect(uiState.intervalMins) {
        if ((intervalInputText.toIntOrNull() ?: 0) != uiState.intervalMins) {
            intervalInputText = uiState.intervalMins.toString()
        }
    }

    val isSoundEnabled = uiState.alertMode != ALERT_MODE_VIBRATION
    var customAudioAvailable by remember(uiState.customAmbientUri) {
        mutableStateOf(!uiState.customAmbientUri.isNullOrBlank())
    }
    var lastPreviewedCustomUri by remember { mutableStateOf(uiState.customAmbientUri) }
    val toastCustomAudioMissingMsg = stringResource(R.string.toast_custom_audio_missing)

    fun playPreviewAmbient(
        soundscape: AmbientSoundscape,
        vol: Int = uiState.ambientVolumePercent,
        uriOverride: String? = uiState.customAmbientUri
    ) {
        audioPreview.playAmbientPreview(
            soundscape = soundscape,
            volumePercent = vol,
            customUri = uriOverride,
            durationMs = 4200L,
            fadeInSeconds = 0.6,
            fadeOutSeconds = 0.9,
            onPlaybackError = {
                if (soundscape == AmbientSoundscape.CUSTOM) {
                    customAudioAvailable = false
                    Toast.makeText(context, toastCustomAudioMissingMsg, Toast.LENGTH_LONG).show()
                }
            }
        )
    }

    LaunchedEffect(uiState.customAmbientUri) {
        val readable = !uiState.customAmbientUri.isNullOrBlank() &&
            withContext(Dispatchers.IO) { isAudioUriReadable(context, uiState.customAmbientUri) }
        customAudioAvailable = readable
        if (uiState.customAmbientUri != lastPreviewedCustomUri) {
            lastPreviewedCustomUri = uiState.customAmbientUri
            if (readable && uiState.ambientSoundscape == AmbientSoundscape.CUSTOM) {
                playPreviewAmbient(
                    AmbientSoundscape.CUSTOM,
                    uiState.ambientVolumePercent,
                    uiState.customAmbientUri
                )
            }
        }
    }

    fun playPreviewGong(freq: Double, vol: Int = uiState.gongVolumePercent) {
        actions.onGongFreqChange(freq)
        audioPreview.playBellPreview(freq, vol)
    }

    fun playPreviewIntervalGong(freq: Double, vol: Int = uiState.gongVolumePercent) {
        actions.onIntervalGongFreqChange(freq)
        audioPreview.playBellPreview(freq, vol)
    }

    fun selectTab(tab: SettingsTab) {
        if (tab.ordinal != selectedTabIndex) {
            audioPreview.stopAll()
            selectedTabIndex = tab.ordinal
        }
    }

    val density = LocalDensity.current
    val windowContainerSize = LocalWindowInfo.current.containerSize
    val screenWidthDp = with(density) { windowContainerSize.width.toDp() }
    val screenHeightDp = with(density) { windowContainerSize.height.toDp() }
    val fontScale = density.fontScale

    val isLandscapeSideRail = screenWidthDp >= 600.dp && screenWidthDp > screenHeightDp
    val outerHorizontalMargin = when {
        screenWidthDp < 360.dp -> 12.dp
        screenWidthDp < 600.dp -> 16.dp
        else -> 24.dp
    }
    val outerVerticalMargin = if (screenHeightDp < 520.dp) 12.dp else 24.dp
    val maxDialogWidth = if (isLandscapeSideRail) 720.dp else 560.dp
    val dialogWidth = (screenWidthDp - outerHorizontalMargin * 2)
        .coerceAtLeast(260.dp)
        .coerceAtMost(maxDialogWidth)
    val targetDialogHeight = (screenHeightDp - outerVerticalMargin * 2)
        .coerceAtLeast(260.dp)
        .coerceAtMost(if (isLandscapeSideRail) 520.dp else 560.dp)
    val contentPaddingHorizontal = when {
        screenWidthDp < 360.dp -> 14.dp
        screenWidthDp < 400.dp -> 16.dp
        else -> 20.dp
    }
    val contentPaddingVertical = if (screenHeightDp < 520.dp) 14.dp else 18.dp

    val tabScrollState = rememberScrollState()
    LaunchedEffect(selectedTab) {
        tabScrollState.scrollTo(0)
    }

    Dialog(
        onDismissRequest = {
            audioPreview.stopAll()
            actions.onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .width(dialogWidth)
                .heightIn(max = targetDialogHeight)
                .fillMaxHeight(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical)
            ) {
                Text(
                    text = stringResource(R.string.dialog_settings_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                @Composable
                fun ActiveTabContent(useStackedRowLayout: Boolean) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(tabScrollState),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (selectedTab) {
                            SettingsTab.BELLS -> {
                                SettingsBellsTabContent(
                                    prepInputText = prepInputText,
                                    onPrepInputChange = { input ->
                                        prepInputText = input
                                        actions.onPrepTimeChange(input.toIntOrNull() ?: 0)
                                    },
                                    gongFreqHz = uiState.gongFreqHz,
                                    onGongFreqChange = actions.onGongFreqChange,
                                    onPreviewGong = { freq, vol -> playPreviewGong(freq, vol) },
                                    intervalInputText = intervalInputText,
                                    onIntervalInputChange = { input ->
                                        intervalInputText = input
                                        actions.onIntervalMinsChange(input.toIntOrNull() ?: 0)
                                    },
                                    intervalMins = uiState.intervalMins,
                                    intervalGongFreqHz = uiState.intervalGongFreqHz,
                                    onIntervalGongFreqChange = actions.onIntervalGongFreqChange,
                                    onPreviewIntervalGong = { freq -> playPreviewIntervalGong(freq) },
                                    gongVolumePercent = uiState.gongVolumePercent,
                                    onGongVolumeChange = actions.onGongVolumeChange,
                                    alertMode = uiState.alertMode,
                                    onAlertModeChange = { modeVal ->
                                        actions.onAlertModeChange(modeVal)
                                        if (modeVal == ALERT_MODE_BOTH || modeVal == ALERT_MODE_VIBRATION) {
                                            triggerHapticGong(context, repeatCount = 1)
                                        }
                                        if (modeVal == ALERT_MODE_VIBRATION) {
                                            audioPreview.cancelBellPreview()
                                        }
                                    },
                                    isSoundEnabled = isSoundEnabled,
                                    compactSpacing = useStackedRowLayout,
                                    startGongCount = uiState.startGongCount,
                                    onStartGongCountChange = actions.onStartGongCountChange,
                                    intervalGongCount = uiState.intervalGongCount,
                                    onIntervalGongCountChange = actions.onIntervalGongCountChange,
                                    endGongCount = uiState.endGongCount,
                                    onEndGongCountChange = actions.onEndGongCountChange
                                )
                            }

                            SettingsTab.AMBIENT -> {
                                SettingsAmbientTabContent(
                                    ambientSoundscape = uiState.ambientSoundscape,
                                    onAmbientSoundscapeSelect = { soundOption ->
                                        if (soundOption == AmbientSoundscape.CUSTOM) {
                                            when {
                                                uiState.customAmbientUri.isNullOrBlank() -> actions.onPickCustomAudio()
                                                !customAudioAvailable -> {
                                                    Toast.makeText(
                                                        context,
                                                        toastCustomAudioMissingMsg,
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                    actions.onPickCustomAudio()
                                                }
                                                else -> {
                                                    actions.onAmbientSoundscapeChange(soundOption)
                                                    playPreviewAmbient(soundOption, uiState.ambientVolumePercent)
                                                }
                                            }
                                        } else {
                                            actions.onAmbientSoundscapeChange(soundOption)
                                            playPreviewAmbient(soundOption, uiState.ambientVolumePercent)
                                        }
                                    },
                                    customAmbientUri = uiState.customAmbientUri,
                                    customAmbientName = uiState.customAmbientName,
                                    customAudioAvailable = customAudioAvailable,
                                    onPickCustomAudio = actions.onPickCustomAudio,
                                    ambientVolumePercent = uiState.ambientVolumePercent,
                                    onAmbientVolumeAdjust = { newVol ->
                                        actions.onAmbientVolumeChange(newVol)
                                        audioPreview.setAmbientVolume(
                                            volumePercent = newVol,
                                            restartSoundscapeIfIdle = uiState.ambientSoundscape,
                                            customUri = uiState.customAmbientUri,
                                            durationMs = 4200L,
                                            fadeOutSeconds = 0.9,
                                            onPlaybackError = {
                                                if (uiState.ambientSoundscape == AmbientSoundscape.CUSTOM) {
                                                    customAudioAvailable = false
                                                    Toast.makeText(
                                                        context,
                                                        toastCustomAudioMissingMsg,
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        )
                                    },
                                    useStackedRowLayout = useStackedRowLayout
                                )
                            }

                            SettingsTab.STYLE -> {
                                SettingsStyleTabContent(
                                    practiceMode = uiState.practiceMode,
                                    guidedFollowUpMeditationSec = uiState.guidedFollowUpMeditationSec,
                                    canChangePracticeMode = uiState.canChangePracticeMode,
                                    onSelectPracticeChoice = actions.onSelectPracticeChoice,
                                    onGuidedFollowUpMeditationSecChange = actions.onGuidedFollowUpMeditationSecChange,
                                    timerStyle = uiState.timerStyle,
                                    onTimerStyleChange = actions.onTimerStyleChange,
                                    selectedPalette = uiState.selectedPalette,
                                    onPaletteSelected = actions.onPaletteSelected,
                                    onOpenGuidedOptions = {
                                        audioPreview.stopAll()
                                        actions.onOpenGuidedOptions()
                                    }
                                )
                            }

                            SettingsTab.SYSTEM -> {
                                SettingsDndCard(
                                    autoDndEnabled = uiState.autoDndEnabled,
                                    onAutoDndChange = actions.onAutoDndChange,
                                    dndGranted = uiState.dndGranted,
                                    onRequestDndAccess = { requestDndAccess(context) }
                                )

                                SettingsReminderCard(
                                    reminderSummary = uiState.reminderSummary,
                                    onOpenReminderSettings = {
                                        audioPreview.stopAll()
                                        actions.onOpenReminderSettings()
                                    },
                                    useStackedRowLayout = useStackedRowLayout
                                )

                                SettingsHealthConnectCard(
                                    isHealthConnected = uiState.isHealthConnected,
                                    isResyncing = uiState.isResyncing,
                                    onResyncHealth = actions.onResyncHealth,
                                    onConnectHealth = actions.onConnectHealth,
                                    useStackedRowLayout = useStackedRowLayout
                                )

                                SettingsPresetsCard(
                                    presetCount = uiState.presetCount,
                                    onOpenPresetManager = {
                                        audioPreview.stopAll()
                                        actions.onOpenPresetManager()
                                    },
                                    useStackedRowLayout = useStackedRowLayout
                                )
                            }
                        }
                    }
                }

                if (isLandscapeSideRail) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SettingsTabRail(
                            selectedTab = selectedTab,
                            onSelectTab = ::selectTab,
                            modifier = Modifier
                                .width(164.dp)
                                .fillMaxHeight()
                        )
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            val useStackedRowLayout = maxWidth < 275.dp || fontScale >= 1.3f
                            ActiveTabContent(useStackedRowLayout = useStackedRowLayout)
                        }
                    }
                } else {
                    SettingsTabBar(
                        selectedTab = selectedTab,
                        fontScale = fontScale,
                        onSelectTab = ::selectTab
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        val useStackedRowLayout = maxWidth < 310.dp || fontScale >= 1.3f
                        ActiveTabContent(useStackedRowLayout = useStackedRowLayout)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = {
                            audioPreview.stopAll()
                            actions.onDismiss()
                        },
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(stringResource(R.string.button_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTabBar(
    selectedTab: SettingsTab,
    fontScale: Float,
    onSelectTab: (SettingsTab) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val useScrollableTabs = maxWidth < 250.dp || fontScale >= 1.25f
        val containerShape = RoundedCornerShape(20.dp)
        val tabShape = RoundedCornerShape(16.dp)
        val rowModifier = Modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                shape = containerShape
            )
            .padding(4.dp)
            .selectableGroup()

        if (useScrollableTabs) {
            Row(
                modifier = rowModifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(tabShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                            )
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) }
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(tab.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        } else {
            val tabAutoSize = TextAutoSize.StepBased(
                minFontSize = 10.sp,
                maxFontSize = 13.sp,
                stepSize = 0.5.sp
            )
            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(tabShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                            )
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) }
                            )
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(tab.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            autoSize = tabAutoSize,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTabRail(
    selectedTab: SettingsTab,
    onSelectTab: (SettingsTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val containerShape = RoundedCornerShape(18.dp)
    val tabShape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(containerShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                shape = containerShape
            )
            .padding(6.dp)
            .verticalScroll(rememberScrollState())
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SettingsTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(tabShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelectTab(tab) }
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = stringResource(tab.labelRes),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsBellsTabContent(
    prepInputText: String,
    onPrepInputChange: (String) -> Unit,
    gongFreqHz: Double,
    onGongFreqChange: (Double) -> Unit,
    onPreviewGong: (Double, Int) -> Unit,
    intervalInputText: String,
    onIntervalInputChange: (String) -> Unit,
    intervalMins: Int,
    intervalGongFreqHz: Double,
    onIntervalGongFreqChange: (Double) -> Unit,
    onPreviewIntervalGong: (Double) -> Unit,
    gongVolumePercent: Int,
    onGongVolumeChange: (Int) -> Unit,
    alertMode: Int,
    onAlertModeChange: (Int) -> Unit,
    isSoundEnabled: Boolean,
    compactSpacing: Boolean,
    startGongCount: Int = 1,
    onStartGongCountChange: (Int) -> Unit = {},
    intervalGongCount: Int = 1,
    onIntervalGongCountChange: (Int) -> Unit = {},
    endGongCount: Int = 3,
    onEndGongCountChange: (Int) -> Unit = {}
) {
    // 1. Ritardo gong, scelta campana principale e rintocchi intermedi
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_prep_delay),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = prepInputText,
                onValueChange = { input ->
                    if (input.all { it.isDigit() } && input.length <= 3) {
                        onPrepInputChange(input)
                    }
                },
                label = {
                    Text(
                        text = stringResource(R.string.settings_prep_label),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                placeholder = { Text(stringResource(R.string.settings_prep_placeholder)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.settings_gong_sound),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            StillBellDropdown(
                selectedBell = BellSound.fromCode(gongFreqHz, BellSound.CLASSIC_BOWL),
                enabled = isSoundEnabled,
                onSelectBell = { bell -> bell?.let { onGongFreqChange(it.code) } },
                onPreviewBell = { bell -> onPreviewGong(bell.code, gongVolumePercent) },
                previewBellFallback = BellSound.CLASSIC_BOWL
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_start_gong_count),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            StillGongCountChips(
                selectedCount = startGongCount,
                onSelectCount = { count -> count?.let(onStartGongCountChange) }
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_end_gong_count),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            StillGongCountChips(
                selectedCount = endGongCount,
                onSelectCount = { count -> count?.let(onEndGongCountChange) }
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.settings_interval_gong),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = intervalInputText,
                onValueChange = { input ->
                    if (input.all { it.isDigit() } && input.length <= 3) {
                        onIntervalInputChange(input)
                    }
                },
                label = {
                    Text(
                        text = stringResource(R.string.settings_interval_label),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                placeholder = { Text(stringResource(R.string.settings_interval_placeholder)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (intervalMins > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.preset_section_interval_bell),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                StillBellDropdown(
                    selectedBell = BellSound.fromCode(intervalGongFreqHz, BellSound.PURE_BELL),
                    enabled = isSoundEnabled,
                    onSelectBell = { bell -> bell?.let { onIntervalGongFreqChange(it.code) } },
                    onPreviewBell = { bell -> onPreviewIntervalGong(bell.code) },
                    previewBellFallback = BellSound.PURE_BELL
                )

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_interval_gong_count),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                StillGongCountChips(
                    selectedCount = intervalGongCount,
                    onSelectCount = { count -> count?.let(onIntervalGongCountChange) }
                )
            }
        }
    }

    // 2. Volume campane e modalità avviso
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_gong_volume),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            StillVolumeStepperControl(
                valuePercent = gongVolumePercent,
                minPercent = 20,
                enabled = isSoundEnabled,
                compactSpacing = compactSpacing,
                onDecrease = {
                    val newVol = (gongVolumePercent - 10).coerceAtLeast(20)
                    onGongVolumeChange(newVol)
                    onPreviewGong(gongFreqHz, newVol)
                },
                onIncrease = {
                    val newVol = (gongVolumePercent + 10).coerceAtMost(100)
                    onGongVolumeChange(newVol)
                    onPreviewGong(gongFreqHz, newVol)
                }
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.settings_alert_mode),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    ALERT_MODE_BOTH to stringResource(R.string.alert_mode_both),
                    ALERT_MODE_SOUND to stringResource(R.string.alert_mode_bell),
                    ALERT_MODE_VIBRATION to stringResource(R.string.alert_mode_vibrate)
                ).forEach { (modeVal, modeLabel) ->
                    FilterChip(
                        selected = alertMode == modeVal,
                        onClick = { onAlertModeChange(modeVal) },
                        label = { Text(modeLabel, fontSize = 12.sp) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun StillGongCountChips(
    selectedCount: Int?,
    onSelectCount: (Int?) -> Unit,
    globalLabel: String? = null
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (globalLabel != null) {
            FilterChip(
                selected = selectedCount == null,
                onClick = { onSelectCount(null) },
                label = { Text(globalLabel, fontSize = 12.sp) }
            )
        }
        listOf(1, 2, 3).forEach { count ->
            FilterChip(
                selected = selectedCount == count,
                onClick = { onSelectCount(count) },
                label = { Text(count.toString(), fontSize = 12.sp) }
            )
        }
    }
}

@Composable
private fun SettingsAmbientTabContent(
    ambientSoundscape: AmbientSoundscape,
    onAmbientSoundscapeSelect: (AmbientSoundscape) -> Unit,
    customAmbientUri: String?,
    customAmbientName: String?,
    customAudioAvailable: Boolean,
    onPickCustomAudio: () -> Unit,
    ambientVolumePercent: Int,
    onAmbientVolumeAdjust: (Int) -> Unit,
    useStackedRowLayout: Boolean
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_ambient_sound),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ALL_AMBIENT_CHOICES.forEach { (soundOption, labelRes) ->
                    FilterChip(
                        selected = ambientSoundscape == soundOption,
                        onClick = { onAmbientSoundscapeSelect(soundOption) },
                        label = { Text(stringResource(labelRes), fontSize = 12.sp) }
                    )
                }
            }

            if (ambientSoundscape == AmbientSoundscape.CUSTOM) {
                Spacer(modifier = Modifier.height(8.dp))
                StillCustomAudioPickerRow(
                    customAmbientUri = customAmbientUri,
                    customAmbientName = customAmbientName,
                    customAudioAvailable = customAudioAvailable,
                    useStackedRowLayout = useStackedRowLayout,
                    onPickCustomAudio = onPickCustomAudio
                )
            }
        }
    }

    if (ambientSoundscape != AmbientSoundscape.OFF) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_ambient_volume),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                StillVolumeStepperControl(
                    valuePercent = ambientVolumePercent,
                    minPercent = 10,
                    enabled = true,
                    compactSpacing = useStackedRowLayout,
                    onDecrease = {
                        onAmbientVolumeAdjust((ambientVolumePercent - 10).coerceAtLeast(10))
                    },
                    onIncrease = {
                        onAmbientVolumeAdjust((ambientVolumePercent + 10).coerceAtMost(100))
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsStyleTabContent(
    practiceMode: PracticeMode,
    guidedFollowUpMeditationSec: Int,
    canChangePracticeMode: Boolean,
    onSelectPracticeChoice: (PracticeMode, Boolean) -> Unit,
    onGuidedFollowUpMeditationSecChange: (Int) -> Unit,
    timerStyle: Int,
    onTimerStyleChange: (Int) -> Unit,
    selectedPalette: StillColorPalette,
    onPaletteSelected: (StillColorPalette) -> Unit,
    onOpenGuidedOptions: () -> Unit
) {
    val isFiveRitesWithMeditation =
        practiceMode == PracticeMode.FIVE_RITES && guidedFollowUpMeditationSec > 0
    val isFiveRitesOnly =
        practiceMode == PracticeMode.FIVE_RITES && guidedFollowUpMeditationSec == 0
    val showTimerStyleSection =
        practiceMode == PracticeMode.MEDITATION || guidedFollowUpMeditationSec > 0

    // 1. Scelta Pratica (4 opzioni dirette dentro Impostazioni -> Stile)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_practice_mode_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = practiceMode == PracticeMode.MEDITATION,
                    enabled = canChangePracticeMode,
                    onClick = { onSelectPracticeChoice(PracticeMode.MEDITATION, false) },
                    label = { Text(stringResource(R.string.practice_mode_meditation)) }
                )
                FilterChip(
                    selected = practiceMode == PracticeMode.BREATHING,
                    enabled = canChangePracticeMode,
                    onClick = { onSelectPracticeChoice(PracticeMode.BREATHING, false) },
                    label = { Text(stringResource(R.string.practice_mode_breathing)) }
                )
                FilterChip(
                    selected = isFiveRitesOnly,
                    enabled = canChangePracticeMode,
                    onClick = { onSelectPracticeChoice(PracticeMode.FIVE_RITES, false) },
                    label = { Text(stringResource(R.string.practice_mode_five_rites)) }
                )
                FilterChip(
                    selected = isFiveRitesWithMeditation,
                    enabled = canChangePracticeMode,
                    onClick = { onSelectPracticeChoice(PracticeMode.FIVE_RITES, true) },
                    label = { Text(stringResource(R.string.practice_mode_five_rites_meditation)) }
                )
            }

            if (isFiveRitesWithMeditation) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.guided_followup_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                val durationChoices = remember(guidedFollowUpMeditationSec) {
                    val base = listOf(180, 300, 600, 900, 1200, 1800)
                    if (guidedFollowUpMeditationSec > 0 && guidedFollowUpMeditationSec !in base) {
                        (base + guidedFollowUpMeditationSec).sorted()
                    } else {
                        base
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    durationChoices.forEach { sec ->
                        val label = if (sec % 60 == 0) {
                            stringResource(R.string.guided_followup_min, sec / 60)
                        } else {
                            stringResource(R.string.guided_sec_format, sec)
                        }
                        FilterChip(
                            selected = guidedFollowUpMeditationSec == sec,
                            enabled = canChangePracticeMode,
                            onClick = { onGuidedFollowUpMeditationSecChange(sec) },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            if (practiceMode.isGuided) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenGuidedOptions,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_guided_configure),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }

    // 2. Stile del Timer & Tema colori
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            if (showTimerStyleSection) {
                Text(
                    text = stringResource(R.string.settings_timer_style),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = timerStyle == TIMER_STYLE_ESSENTIAL,
                        onClick = { onTimerStyleChange(TIMER_STYLE_ESSENTIAL) },
                        label = { Text(stringResource(R.string.settings_timer_style_essential)) }
                    )
                    FilterChip(
                        selected = timerStyle == 0,
                        onClick = { onTimerStyleChange(0) },
                        label = { Text(stringResource(R.string.settings_timer_style_circle)) }
                    )
                    FilterChip(
                        selected = timerStyle == 1,
                        onClick = { onTimerStyleChange(1) },
                        label = { Text(stringResource(R.string.settings_timer_style_hourglass)) }
                    )
                    FilterChip(
                        selected = timerStyle == 2,
                        onClick = { onTimerStyleChange(2) },
                        label = { Text(stringResource(R.string.settings_timer_style_candle)) }
                    )
                    FilterChip(
                        selected = timerStyle == TIMER_STYLE_INCENSE,
                        onClick = { onTimerStyleChange(TIMER_STYLE_INCENSE) },
                        label = { Text(stringResource(R.string.settings_timer_style_incense)) }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.height(10.dp))
            }

            Text(
                text = stringResource(R.string.settings_color_theme),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            SettingsPaletteDropdown(
                selectedPalette = selectedPalette,
                onPaletteSelected = onPaletteSelected
            )

            if (!practiceMode.isGuided) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.settings_guided_section_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onOpenGuidedOptions,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_guided_configure),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
internal fun StillVolumeStepperControl(
    valuePercent: Int,
    minPercent: Int,
    enabled: Boolean,
    compactSpacing: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    minButtonHeight: Dp = 40.dp
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = {
                if (valuePercent > minPercent) {
                    onDecrease()
                }
            },
            enabled = enabled && valuePercent > minPercent,
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = minButtonHeight),
            contentPadding = PaddingValues(0.dp)
        ) {
            Text("−", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        Text(
            text = "$valuePercent%",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            },
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = if (compactSpacing) 14.dp else 24.dp)
        )

        OutlinedButton(
            onClick = {
                if (valuePercent < 100) {
                    onIncrease()
                }
            },
            enabled = enabled && valuePercent < 100,
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = minButtonHeight),
            contentPadding = PaddingValues(0.dp)
        ) {
            Text("+", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun StillCustomAudioPickerRow(
    customAmbientUri: String?,
    customAmbientName: String?,
    customAudioAvailable: Boolean,
    useStackedRowLayout: Boolean,
    onPickCustomAudio: () -> Unit
) {
    val fileLabel = when {
        customAmbientUri.isNullOrBlank() -> stringResource(R.string.settings_custom_audio_choose)
        !customAudioAvailable -> stringResource(R.string.settings_custom_audio_missing)
        else -> customAmbientName ?: stringResource(R.string.ambient_sound_custom)
    }
    val fileLabelColor = if (!customAmbientUri.isNullOrBlank() && !customAudioAvailable) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val buttonLabel = stringResource(
        if (customAmbientUri.isNullOrBlank()) {
            R.string.settings_custom_audio_choose
        } else {
            R.string.settings_custom_audio_change
        }
    )

    if (useStackedRowLayout) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = fileLabel,
                style = MaterialTheme.typography.bodySmall,
                color = fileLabelColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedButton(
                onClick = onPickCustomAudio,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
            ) {
                Text(
                    text = buttonLabel,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = fileLabel,
                style = MaterialTheme.typography.bodySmall,
                color = fileLabelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            OutlinedButton(
                onClick = onPickCustomAudio,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 38.dp)
            ) {
                Text(
                    text = buttonLabel,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsPaletteDropdown(
    selectedPalette: StillColorPalette,
    onPaletteSelected: (StillColorPalette) -> Unit
) {
    val availablePalettes = StillColorPalette.entries
    var themeMenuExpanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { themeMenuExpanded = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .background(selectedPalette.swatchColor, CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                    Text(
                        text = stringResource(selectedPalette.labelRes),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (themeMenuExpanded) "▲" else "▼",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DropdownMenu(
            expanded = themeMenuExpanded,
            onDismissRequest = { themeMenuExpanded = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            availablePalettes.forEach { palette ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(palette.labelRes),
                            color = if (selectedPalette == palette) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontWeight = if (selectedPalette == palette) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .background(palette.swatchColor, CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )
                    },
                    trailingIcon = if (selectedPalette == palette) {
                        {
                            Text(
                                text = "✓",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else null,
                    onClick = {
                        onPaletteSelected(palette)
                        themeMenuExpanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsDndCard(
    autoDndEnabled: Boolean,
    onAutoDndChange: (Boolean) -> Unit,
    dndGranted: Boolean,
    onRequestDndAccess: () -> Unit
) {
    val dndUiState = resolveDndUiState(
        autoDndEnabled = autoDndEnabled,
        dndGranted = dndGranted
    )
    val statusText = when (dndUiState.status) {
        DndUiStatus.ACTIVE -> stringResource(R.string.settings_dnd_active)
        DndUiStatus.PERMISSION_REQUIRED -> stringResource(R.string.settings_dnd_permission_required)
        DndUiStatus.INACTIVE -> stringResource(R.string.settings_dnd_inactive)
    }
    val statusColor = when (dndUiState.status) {
        DndUiStatus.ACTIVE -> MaterialTheme.colorScheme.primary
        DndUiStatus.PERMISSION_REQUIRED -> MaterialTheme.colorScheme.error
        DndUiStatus.INACTIVE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_dnd_mode),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor
                    )
                }
                Switch(
                    checked = dndUiState.isSwitchChecked,
                    onCheckedChange = onAutoDndChange
                )
            }

            if (dndUiState.showAuthorizeAction || dndUiState.showDisableRequestAction) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (dndUiState.showAuthorizeAction) {
                        OutlinedButton(
                            onClick = onRequestDndAccess,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_dnd_authorize),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    if (dndUiState.showDisableRequestAction) {
                        TextButton(
                            onClick = { onAutoDndChange(false) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.settings_dnd_disable),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsReminderCard(
    reminderSummary: String,
    onOpenReminderSettings: () -> Unit,
    useStackedRowLayout: Boolean
) {
    val summaryText = reminderSummary.ifBlank { stringResource(R.string.reminder_status_off) }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (useStackedRowLayout) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_reminder_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedButton(
                    onClick = onOpenReminderSettings,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_reminder_configure),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_reminder_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onOpenReminderSettings,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_reminder_configure),
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsHealthConnectCard(
    isHealthConnected: Boolean,
    isResyncing: Boolean,
    onResyncHealth: () -> Unit,
    onConnectHealth: () -> Unit,
    useStackedRowLayout: Boolean
) {
    val statusText = if (isHealthConnected) {
        stringResource(R.string.settings_health_connected)
    } else {
        stringResource(R.string.settings_health_disconnected)
    }
    val statusColor = if (isHealthConnected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            if (useStackedRowLayout) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_health_status),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_health_status),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (isHealthConnected) {
                OutlinedButton(
                    onClick = onResyncHealth,
                    enabled = !isResyncing,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isResyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(R.string.settings_health_resync),
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onConnectHealth,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_health_reconnect),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Button(
                    onClick = onConnectHealth,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_health_connect),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsPresetsCard(
    presetCount: Int,
    onOpenPresetManager: () -> Unit,
    useStackedRowLayout: Boolean
) {
    val countText = when (presetCount) {
        0 -> stringResource(R.string.settings_presets_count_zero)
        1 -> stringResource(R.string.settings_presets_count_one)
        else -> stringResource(R.string.settings_presets_count_many, presetCount)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (useStackedRowLayout) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_presets_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onOpenPresetManager,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_presets_manage),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_presets_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onOpenPresetManager,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_presets_manage),
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
