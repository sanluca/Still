package com.sanluca.still

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Contenitore Dialog adattivo unificato per tutto il modulo :app,
 * allineato per margini, padding, angoli e tipografia a StillSettingsDialog.
 */
@Composable
internal fun StillAdaptiveDialog(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    maxDialogWidth: Dp = 520.dp,
    maxDialogHeightCap: Dp = 640.dp,
    actions: @Composable () -> Unit,
    content: @Composable (useStackedRowLayout: Boolean) -> Unit
) {
    val density = LocalDensity.current
    val windowContainerSize = LocalWindowInfo.current.containerSize
    val screenWidthDp = with(density) { windowContainerSize.width.toDp() }
    val screenHeightDp = with(density) { windowContainerSize.height.toDp() }
    val fontScale = density.fontScale

    val outerHorizontalMargin = when {
        screenWidthDp < 360.dp -> 12.dp
        screenWidthDp < 600.dp -> 16.dp
        else -> 24.dp
    }
    val outerVerticalMargin = if (screenHeightDp < 520.dp) 12.dp else 24.dp
    val dialogWidth = (screenWidthDp - outerHorizontalMargin * 2)
        .coerceAtLeast(260.dp)
        .coerceAtMost(maxDialogWidth)
    val maxDialogHeight = (screenHeightDp - outerVerticalMargin * 2)
        .coerceAtLeast(240.dp)
        .coerceAtMost(maxDialogHeightCap)
    val contentPaddingHorizontal = when {
        screenWidthDp < 360.dp -> 14.dp
        screenWidthDp < 400.dp -> 16.dp
        else -> 20.dp
    }
    val contentPaddingVertical = if (screenHeightDp < 520.dp) 14.dp else 18.dp
    val innerContentWidth = dialogWidth - contentPaddingHorizontal * 2
    val useStackedRowLayout = innerContentWidth < 310.dp || fontScale >= 1.3f

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = modifier
                .width(dialogWidth)
                .heightIn(max = maxDialogHeight),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                ) {
                    content(useStackedRowLayout)
                }

                Spacer(modifier = Modifier.height(12.dp))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    actions()
                }
            }
        }
    }
}
