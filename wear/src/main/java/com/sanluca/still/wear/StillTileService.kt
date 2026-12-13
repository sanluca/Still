package com.sanluca.still.wear

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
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
import com.sanluca.still.wear.ui.theme.DarkWarmColorScheme
import com.sanluca.still.wear.ui.theme.SpringColorScheme
import com.sanluca.still.wear.ui.theme.StillColorPalette
import com.sanluca.still.wear.ui.theme.SummerColorScheme
import com.sanluca.still.wear.ui.theme.WinterColorScheme

private const val TILE_RESOURCES_VERSION = "9"

class StillTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val deviceParams = requestParams.deviceConfiguration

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
        val titleColorArgb = extendedColors.titleColor.toArgb()
        val rimColorArgb = when {
            isRunning && snapshot.isOvertime -> overtimeColorArgb
            isRunning && snapshot.isPreparing -> colorScheme.tertiary.toArgb()
            isRunning -> colorScheme.primary.toArgb()
            else -> colorScheme.primary.copy(alpha = 0.35f).toArgb()
        }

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

        val clickable = ModifiersBuilders.Clickable.Builder()
            .setId(if (isRunning) "open_ongoing_session" else "launch_main_activity")
            .setOnClick(launchIntent)
            .build()

        val titleText = Text.Builder(context, context.getString(R.string.tile_title))
            .setTypography(Typography.TYPOGRAPHY_CAPTION1)
            .setColor(argb(titleColorArgb))
            .setMaxLines(1)
            .build()

        val mainContentString = if (isRunning) {
            when {
                snapshot.isPreparing -> context.getString(R.string.tile_status_preparing)
                snapshot.isOvertime -> context.getString(R.string.tile_status_overtime)
                else -> context.getString(R.string.tile_status_active)
            }
        } else {
            val savedTimeSeconds = getSavedSelectedTime(context)
            if (savedTimeSeconds == -1) {
                context.getString(R.string.tile_duration_unlimited)
            } else {
                val minutes = (savedTimeSeconds / 60).coerceAtLeast(1)
                context.getString(R.string.tile_duration_minutes, minutes)
            }
        }

        val mainContentText = Text.Builder(context, mainContentString)
            .setTypography(if (isRunning) Typography.TYPOGRAPHY_TITLE3 else Typography.TYPOGRAPHY_TITLE2)
            .setColor(argb(if (isRunning && snapshot.isOvertime) overtimeColorArgb else primaryTextColorArgb))
            .setMaxLines(2)
            .build()

        val chipLabel = context.getString(
            if (isRunning) R.string.tile_action_open else R.string.tile_action_start
        )
        val primaryChip = CompactChip.Builder(context, chipLabel, clickable, deviceParameters)
            .setChipColors(ChipColors(accentColorArgb, onAccentColorArgb))
            .build()

        val primaryLayout = PrimaryLayout.Builder(deviceParameters)
            .setResponsiveContentInsetEnabled(true)
            .setPrimaryLabelTextContent(titleText)
            .setContent(mainContentText)
            .setPrimaryChipContent(primaryChip)
            .build()

        val perimeterArc = LayoutElementBuilders.Arc.Builder()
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
            .addContent(
                LayoutElementBuilders.ArcLine.Builder()
                    .setLength(degrees(360f))
                    .setThickness(dp(2f))
                    .setColor(argb(rimColorArgb))
                    .build()
            )
            .build()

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
                    .setClickable(clickable)
                    .build()
            )
            .addContent(perimeterArc)
            .addContent(primaryLayout)
            .build()
    }
}