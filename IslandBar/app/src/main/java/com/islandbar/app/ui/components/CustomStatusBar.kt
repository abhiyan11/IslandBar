package com.islandbar.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islandbar.app.tracking.BatteryStatus
import com.islandbar.app.tracking.NetworkStatus
import com.islandbar.app.tracking.rememberBatteryStatus
import com.islandbar.app.tracking.rememberFormattedTime
import com.islandbar.app.tracking.rememberNetworkStatus
import com.islandbar.app.ui.theme.IslandGreen
import com.islandbar.app.ui.theme.IslandRed
import com.islandbar.app.ui.theme.LocalIslandPalette

@Composable
fun CustomStatusBar(
    modifier: Modifier = Modifier,
    overrideInk: Color? = null
) {
    val palette = LocalIslandPalette.current
    val ink = overrideInk ?: palette.statusBarText
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val barHeight = if (cutoutTop > 32.dp) cutoutTop else 32.dp

    val timeText = rememberFormattedTime()
    val networkStatus = rememberNetworkStatus()
    val batteryStatus = rememberBatteryStatus()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = timeText,
                style = TextStyle(
                    color = ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                )
            )

            Spacer(modifier = Modifier.weight(1f))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NetworkIcon(status = networkStatus, ink = ink)
                BatteryIndicator(status = batteryStatus, ink = ink)
            }
        }
    }
}

@Composable
private fun NetworkIcon(status: NetworkStatus, ink: Color) {
    val icon = when (status) {
        NetworkStatus.WIFI -> Icons.Rounded.Wifi
        NetworkStatus.CELLULAR -> Icons.Rounded.SignalCellularAlt
        NetworkStatus.NONE -> Icons.Rounded.SignalCellularOff
    }
    Icon(
        imageVector = icon,
        contentDescription = status.name,
        tint = if (status == NetworkStatus.NONE) ink.copy(alpha = 0.55f) else ink,
        modifier = Modifier.size(15.dp)
    )
}

@Composable
private fun BatteryIndicator(status: BatteryStatus, ink: Color) {
    val fillColor = when {
        status.isCharging -> IslandGreen
        status.percent <= 20 -> IslandRed
        else -> ink
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "${status.percent}%",
            style = TextStyle(
                color = ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            )
        )

        Canvas(modifier = Modifier.size(width = 22.dp, height = 11.dp)) {
            val strokeWidth = 1.dp.toPx()
            val capWidth = 1.8.dp.toPx()
            val capGap = 1.dp.toPx()
            val bodyWidth = size.width - capWidth - capGap
            val bodyHeight = size.height
            val corner = 2.5.dp.toPx()

            drawRoundRect(
                color = ink.copy(alpha = 0.85f),
                topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                size = Size(bodyWidth - strokeWidth, bodyHeight - strokeWidth),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = strokeWidth)
            )

            val inset = 2.dp.toPx()
            val maxFillWidth = (bodyWidth - inset * 2f).coerceAtLeast(0f)
            val fillWidth = maxFillWidth * (status.percent.coerceIn(0, 100) / 100f)

            if (fillWidth > 0f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(inset, inset),
                    size = Size(fillWidth, (bodyHeight - inset * 2f).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx())
                )
            }

            val capHeight = bodyHeight * 0.42f
            drawRoundRect(
                color = ink.copy(alpha = 0.7f),
                topLeft = Offset(bodyWidth + capGap, (bodyHeight - capHeight) / 2f),
                size = Size(capWidth, capHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}
