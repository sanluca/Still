package com.sanluca.still.wear

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.sanluca.still.core.ALERT_MODE_SOUND
import com.sanluca.still.core.ALERT_MODE_VIBRATION
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesStage
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.wear.ui.theme.DarkWarmColorScheme
import com.sanluca.still.wear.ui.theme.SpringColorScheme
import com.sanluca.still.wear.ui.theme.StillColorPalette
import com.sanluca.still.wear.ui.theme.SummerColorScheme
import com.sanluca.still.wear.ui.theme.WinterColorScheme
import kotlin.math.roundToInt

private const val TILE_RESOURCES_VERSION = "10"
internal const val CLICK_ID_CYCLE_PRACTICE = "cycle_practice_choice"

internal data class TileArcSegment(
    val sweepDegrees: Float,
    val gapAfterDegrees: Float,
    val alpha: Float,
    val useOvertimeColor: Boolean = false,
    val useTertiaryColor: Boolean = false
)

internal fun computeTilePerimeterSegments(
    practiceChoice: WearPracticeChoice,
    breathingConfig: BreathingConfig,
    fiveRitesConfig: FiveRitesConfig,
    isRunning: Boolean,
    snapshot: WearTimerSnapshot
): List<TileArcSegment> {
    val activeMode = if (isRunning) snapshot.practiceMode else practiceChoice.practiceMode

    // Meditazione o fase di meditazione concatenata -> anello unico calmo 360°
    if (activeMode == PracticeMode.MEDITATION || (isRunning && snapshot.isChainedMeditation)) {
        val alpha = when {
            isRunning -> 1f
            else -> 0.42f
        }
        return listOf(
            TileArcSegment(
                sweepDegrees = 360f,
                gapAfterDegrees = 0f,
                alpha = alpha,
                useOvertimeColor = isRunning && snapshot.isOvertime,
                useTertiaryColor = isRunning && snapshot.isPreparing
            )
        )
    }

    // Respirazione -> archi proporzionali al ritmo scelto (5-5, 4-4-4-4, 4-7-8)
    if (activeMode == PracticeMode.BREATHING) {
        val pattern = if (isRunning && snapshot.breathingSnapshot != null) {
            snapshot.breathingSnapshot.pattern
        } else {
            breathingConfig.pattern
        }
        val phases = pattern.activePhases()
        val totalSec = pattern.cycleDurationSec.coerceAtLeast(1).toFloat()
        val gapDeg = 8f
        val availableDeg = (360f - gapDeg * phases.size).coerceAtLeast(60f)
        return phases.mapIndexed { index, step ->
            val sweep = availableDeg * (step.durationSec.toFloat() / totalSec)
            val isCurrentPhase = isRunning && !snapshot.isPreparing && !snapshot.isOvertime &&
                snapshot.breathingSnapshot?.phase == step.phase
            val alpha = when {
                isRunning && snapshot.isOvertime -> 1f
                isRunning && snapshot.isPreparing -> 0.85f
                isRunning -> if (isCurrentPhase) 1f else 0.28f
                else -> if (index == 0) 0.78f else 0.48f
            }
            TileArcSegment(
                sweepDegrees = sweep,
                gapAfterDegrees = gapDeg,
                alpha = alpha,
                useOvertimeColor = isRunning && snapshot.isOvertime,
                useTertiaryColor = isRunning && snapshot.isPreparing
            )
        }
    }

    // 5 Riti Tibetani -> Sigillo Zen a 5 archi (o 4 se Rito 1 è saltato)
    val activeRites = fiveRitesConfig.normalized().activeRites()
    val count = activeRites.size.coerceAtLeast(1)
    val gapDeg = 10f
    val span = (360f - gapDeg * count) / count
    val ritesSnap = snapshot.fiveRitesSnapshot
    return activeRites.map { rite ->
        val isCompleted = isRunning && (snapshot.isOvertime || ritesSnap?.isRiteCompleted(rite) == true)
        val isCurrent = isRunning && !snapshot.isPreparing && !snapshot.isOvertime &&
            ritesSnap?.stage == FiveRitesStage.ACTIVE_RITE &&
            ritesSnap.currentRite == rite
        val alpha = when {
            isRunning && snapshot.isOvertime -> 1f
            isRunning && snapshot.isPreparing -> 0.80f
            isRunning && (isCompleted || isCurrent) -> 1f
            isRunning -> 0.25f
            practiceChoice.withFollowUpMeditation -> 0.72f
            else -> 0.56f
        }
        TileArcSegment(
            sweepDegrees = span,
            gapAfterDegrees = gapDeg,
            alpha = alpha,
            useOvertimeColor = isRunning && snapshot.isOvertime,
            useTertiaryColor = (isRunning && snapshot.isPreparing) || isCurrent
        )
    }
}

class StillTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val deviceParams = requestParams.deviceConfiguration

        // Cambio rapido della pratica direttamente dal Tile (solo quando nessuna sessione è attiva)
        if (!StillTimerService.isServiceRunning &&
            requestParams.currentState.lastClickableId == CLICK_ID_CYCLE_PRACTICE
        ) {
            val nextChoice = getSavedWearPracticeChoice(this).next()
            saveWearPracticeChoice(this, nextChoice)
        }

        val singleTileTimeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(
                        LayoutElementBuilders.Layout.Builder()
                            .setRoot(buildTileLayout(this, deviceParams))
                            .build()
                    )
                    .build()
            )
            .build()

        return Futures.immediateFuture(
            TileBuilders.Tile.Builder()
                .setResourcesVersion(TILE_RESOURCES_VERSION)
                .setTileTimeline(singleTileTimeline)
                .build()
        )
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> {
        return Futures.immediateFuture(
            ResourceBuilders.Resources.Builder()
                .setVersion(TILE_RESOURCES_VERSION)
                .build()
        )
    }

    private fun buildTileLayout(
        context: Context,
        deviceParameters: DeviceParametersBuilders.DeviceParameters
    ): LayoutElementBuilders.LayoutElement {
        val isRunning = StillTimerService.isServiceRunning
        val snapshot = StillTimerService.timerState.value
        val palette = getSavedColorPalette(context)
        val colorScheme = when (palette) {
            StillColorPalette.SPRING -> SpringColorScheme
            StillColorPalette.SUMMER -> SummerColorScheme
            StillColorPalette.AUTUMN -> DarkWarmColorScheme
            StillColorPalette.WINTER -> WinterColorScheme
        }

        val extendedColors = palette.extendedColors()
        val overtimeColorArgb = extendedColors.overtime.toArgb()

        val accentColorArgb = if (isRunning && snapshot.isOvertime) {
            overtimeColorArgb
        } else {
            colorScheme.primary.toArgb()
        }
        val onAccentColorArgb = if (isRunning && snapshot.isOvertime) {
            0xFF000000.toInt()
        } else {
            colorScheme.onPrimary.toArgb()
        }
        val primaryTextColorArgb = colorScheme.onBackground.toArgb()
        val secondaryTextColorArgb = colorScheme.onSurfaceVariant.copy(alpha = 0.85f).toArgb()
        val titleColorArgb = extendedColors.titleColor.toArgb()

        val savedChoice = getSavedWearPracticeChoice(context)
        val breathingConfig = getSavedBreathingConfig(context)
        val fiveRitesConfig = getSavedFiveRitesConfig(context)
        val savedMeditationSec = getSavedSelectedTime(context)

        val launchIntent = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(context.packageName)
                    .setClassName("com.sanluca.still.wear.MainActivity")
                    .addKeyToExtraMapping(
                        MainActivity.EXTRA_FROM_TILE,
                        ActionBuilders.AndroidBooleanExtra.Builder().setValue(true).build()
                    )
                    .build()
            )
            .build()

        val openAppClickable = ModifiersBuilders.Clickable.Builder()
            .setId(if (isRunning) "open_ongoing_session" else "launch_main_activity")
            .setOnClick(launchIntent)
            .build()

        val cyclePracticeClickable = ModifiersBuilders.Clickable.Builder()
            .setId(CLICK_ID_CYCLE_PRACTICE)
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        // 1. Etichetta superiore: pratica attiva o selettore ciclabile 1-tap quando inattivo
        val activePracticeLabel = if (isRunning) {
            when {
                snapshot.isChainedMeditation -> context.getString(R.string.status_chained_meditation)
                snapshot.practiceMode == PracticeMode.BREATHING -> context.getString(R.string.status_breathing)
                snapshot.practiceMode == PracticeMode.FIVE_RITES -> context.getString(R.string.status_five_rites)
                else -> context.getString(R.string.practice_meditation)
            }
        } else {
            when (savedChoice) {
                WearPracticeChoice.MEDITATION -> context.getString(R.string.practice_meditation)
                WearPracticeChoice.BREATHING -> context.getString(R.string.status_breathing)
                WearPracticeChoice.FIVE_RITES -> context.getString(R.string.status_five_rites)
                WearPracticeChoice.FIVE_RITES_MEDITATION -> context.getString(R.string.practice_five_rites_meditation_short)
            }
        }

        val topLabelString = if (isRunning) {
            context.getString(R.string.tile_label_format, activePracticeLabel)
        } else {
            "${context.getString(R.string.tile_label_format, activePracticeLabel)} ↻"
        }

        val titleText = Text.Builder(context, topLabelString)
            .setTypography(Typography.TYPOGRAPHY_CAPTION1)
            .setColor(argb(titleColorArgb))
            .setMaxLines(1)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(dp(8f))
                            .setEnd(dp(8f))
                            .setTop(dp(2f))
                            .setBottom(dp(2f))
                            .build()
                    )
                    .setClickable(if (isRunning) openAppClickable else cyclePracticeClickable)
                    .build()
            )
            .build()

        // 2. Valore principale + riga di contesto secondaria
        val (mainContentString, subtitleString) = buildTileTexts(
            context = context,
            isRunning = isRunning,
            snapshot = snapshot,
            savedChoice = savedChoice,
            savedMeditationSec = savedMeditationSec,
            breathingConfig = breathingConfig,
            fiveRitesConfig = fiveRitesConfig
        )

        val mainContentText = Text.Builder(context, mainContentString)
            .setTypography(if (isRunning) Typography.TYPOGRAPHY_TITLE3 else Typography.TYPOGRAPHY_TITLE2)
            .setColor(argb(if (isRunning && snapshot.isOvertime) overtimeColorArgb else primaryTextColorArgb))
            .setMaxLines(1)
            .build()

        val subtitleText = Text.Builder(context, subtitleString)
            .setTypography(Typography.TYPOGRAPHY_CAPTION2)
            .setColor(argb(secondaryTextColorArgb))
            .setMaxLines(1)
            .build()

        val centerColumn = LayoutElementBuilders.Column.Builder()
            .setWidth(wrap())
            .setHeight(wrap())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(mainContentText)
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(dp(3f))
                    .build()
            )
            .addContent(subtitleText)
            .build()

        // 3. Chip inferiore di avvio / apertura
        val chipLabel = context.getString(
            if (isRunning) R.string.tile_action_open else R.string.tile_action_start
        )
        val primaryChip = CompactChip.Builder(context, chipLabel, openAppClickable, deviceParameters)
            .setChipColors(ChipColors(accentColorArgb, onAccentColorArgb))
            .build()

        val primaryLayout = PrimaryLayout.Builder(deviceParameters)
            .setResponsiveContentInsetEnabled(true)
            .setPrimaryLabelTextContent(titleText)
            .setContent(centerColumn)
            .setPrimaryChipContent(primaryChip)
            .build()

        // 4. Bordo perimetrale semantico da 3 dp (anello calmo / archi ritmo respiro / Sigillo Zen 5 Riti)
        val segments = computeTilePerimeterSegments(
            practiceChoice = savedChoice,
            breathingConfig = breathingConfig,
            fiveRitesConfig = fiveRitesConfig,
            isRunning = isRunning,
            snapshot = snapshot
        )

        val arcBuilder = LayoutElementBuilders.Arc.Builder()
            .setAnchorAngle(degrees(0f))
            .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setAll(dp(4f))
                            .build()
                    )
                    .build()
            )

        if (segments.size > 1) {
            val halfInitialGap = segments.first().gapAfterDegrees / 2f
            if (halfInitialGap > 0f) {
                arcBuilder.addContent(
                    LayoutElementBuilders.ArcSpacer.Builder()
                        .setLength(degrees(halfInitialGap))
                        .build()
                )
            }
        }

        segments.forEachIndexed { index, segment ->
            val segmentColor = when {
                segment.useOvertimeColor -> extendedColors.overtime.copy(alpha = segment.alpha).toArgb()
                segment.useTertiaryColor -> colorScheme.tertiary.copy(alpha = segment.alpha).toArgb()
                else -> colorScheme.primary.copy(alpha = segment.alpha).toArgb()
            }
            arcBuilder.addContent(
                LayoutElementBuilders.ArcLine.Builder()
                    .setLength(degrees(segment.sweepDegrees))
                    .setThickness(dp(3f))
                    .setColor(argb(segmentColor))
                    .build()
            )
            if (segment.gapAfterDegrees > 0f) {
                val gapDeg = if (segments.size > 1 && index == segments.lastIndex) {
                    segment.gapAfterDegrees / 2f
                } else {
                    segment.gapAfterDegrees
                }
                if (gapDeg > 0f) {
                    arcBuilder.addContent(
                        LayoutElementBuilders.ArcSpacer.Builder()
                            .setLength(degrees(gapDeg))
                            .build()
                    )
                }
            }
        }

        // Sfondo nero OLED puro conforme alle Wear OS Tile Guidelines
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(0xFF000000.toInt()))
                            .build()
                    )
                    .setClickable(openAppClickable)
                    .build()
            )
            .addContent(arcBuilder.build())
            .addContent(primaryLayout)
            .build()
    }

    private fun buildTileTexts(
        context: Context,
        isRunning: Boolean,
        snapshot: WearTimerSnapshot,
        savedChoice: WearPracticeChoice,
        savedMeditationSec: Int,
        breathingConfig: BreathingConfig,
        fiveRitesConfig: FiveRitesConfig
    ): Pair<String, String> {
        if (isRunning) {
            val main = when {
                snapshot.isPreparing -> context.getString(R.string.tile_status_preparing)
                snapshot.isOvertime -> context.getString(R.string.tile_status_overtime)
                snapshot.isChainedMeditation -> context.getString(R.string.tile_status_active)
                snapshot.practiceMode == PracticeMode.FIVE_RITES && snapshot.fiveRitesSnapshot != null -> {
                    val ritesSnap = snapshot.fiveRitesSnapshot
                    if (ritesSnap.stage == FiveRitesStage.REST) {
                        context.getString(R.string.five_rites_rest_header, ritesSnap.nextRite?.number ?: ritesSnap.currentRite.number)
                    } else {
                        context.getString(R.string.five_rites_rite_header, ritesSnap.currentRite.number, 5)
                    }
                }
                else -> context.getString(R.string.tile_status_active)
            }
            val sub = when {
                snapshot.isChainedMeditation -> context.getString(R.string.practice_meditation)
                snapshot.practiceMode == PracticeMode.BREATHING -> {
                    val bSnap = snapshot.breathingSnapshot
                    val pattern = bSnap?.pattern ?: breathingConfig.pattern
                    if (bSnap != null) {
                        "${context.getString(R.string.breath_cycle_format, bSnap.currentCycle)} · ${breathingPatternRatioText(pattern)}"
                    } else {
                        breathingPatternLabelWithRatio(context, pattern)
                    }
                }
                snapshot.practiceMode == PracticeMode.FIVE_RITES ->
                    context.getString(R.string.five_rites_reps_short, fiveRitesConfig.targetReps)
                else -> context.getString(R.string.status_still)
            }
            return main to sub
        }

        return when (savedChoice) {
            WearPracticeChoice.MEDITATION -> {
                val main = if (savedMeditationSec == -1) {
                    context.getString(R.string.tile_duration_unlimited)
                } else {
                    val mins = (savedMeditationSec / 60).coerceAtLeast(1)
                    context.getString(R.string.tile_duration_minutes, mins)
                }
                val alertLabel = when (getSavedAlertMode(context)) {
                    ALERT_MODE_VIBRATION -> context.getString(R.string.alert_mode_vibrate)
                    ALERT_MODE_SOUND -> context.getString(R.string.alert_mode_bell)
                    else -> context.getString(R.string.alert_mode_bell)
                }
                val intervalMins = getSavedIntervalMins(context)
                val prepSec = getSavedPrepTime(context)
                val sub = when {
                    intervalMins > 0 -> "$alertLabel · ${context.getString(R.string.tile_meditation_interval, intervalMins)}"
                    prepSec > 0 -> "$alertLabel · ${context.getString(R.string.tile_prep_short, prepSec)}"
                    else -> alertLabel
                }
                main to sub
            }

            WearPracticeChoice.BREATHING -> {
                val main = if (breathingConfig.isUnlimited) {
                    context.getString(R.string.tile_duration_unlimited)
                } else {
                    val mins = (breathingConfig.totalDurationSec / 60).coerceAtLeast(1)
                    context.getString(R.string.tile_duration_minutes, mins)
                }
                val sub = breathingPatternLabelWithRatio(context, breathingConfig.pattern)
                main to sub
            }

            WearPracticeChoice.FIVE_RITES -> {
                val main = context.getString(R.string.five_rites_reps_short, fiveRitesConfig.targetReps)
                val estMins = (fiveRitesConfig.totalDurationMs() / 60_000.0).roundToInt().coerceAtLeast(1)
                val sub = if (fiveRitesConfig.restBetweenRitesSec > 0) {
                    context.getString(R.string.tile_five_rites_meta, estMins, fiveRitesConfig.restBetweenRitesSec)
                } else {
                    context.getString(R.string.tile_five_rites_no_rest_meta, estMins, fiveRitesConfig.activeRites().size)
                }
                main to sub
            }

            WearPracticeChoice.FIVE_RITES_MEDITATION -> {
                val main = if (savedMeditationSec == -1) {
                    context.getString(R.string.tile_five_rites_chained_unlimited, fiveRitesConfig.targetReps)
                } else {
                    val medMins = (savedMeditationSec / 60).coerceAtLeast(1)
                    context.getString(R.string.tile_five_rites_chained_value, fiveRitesConfig.targetReps, medMins)
                }
                val totalMs = fiveRitesConfig.totalDurationMs() +
                    if (savedMeditationSec > 0) savedMeditationSec * 1000L else 0L
                val estMins = (totalMs / 60_000.0).roundToInt().coerceAtLeast(1)
                val sub = context.getString(R.string.tile_five_rites_chained_meta, estMins)
                main to sub
            }
        }
    }

    private fun breathingPatternLabelWithRatio(context: Context, pattern: BreathingPattern): String {
        val name = when (pattern) {
            BreathingPattern.COHERENT -> context.getString(R.string.breath_pattern_coherent)
            BreathingPattern.BOX -> context.getString(R.string.breath_pattern_box)
            BreathingPattern.RELAX_4_7_8 -> context.getString(R.string.breath_pattern_4_7_8)
        }
        return "$name · ${breathingPatternRatioText(pattern)}"
    }
}
