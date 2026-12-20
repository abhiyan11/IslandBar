package com.islandbar.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SignalCellularOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islandbar.app.tracking.BatteryInfo
import com.islandbar.app.tracking.NetworkKind
import com.islandbar.app.tracking.SystemMonitors
import com.islandbar.app.ui.theme.IslandColors

/**
 * Replacement status bar. Everything is event-driven (minute tick, network callback,
 * battery broadcast) and stops while the app is in the background.
 */
@Composable
fun CustomStatusBar(ink: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val time by remember(context) { SystemMonitors.clock(context) }
        .collectAsStateWithLifecycle(initialValue = "")
    val network by remember(context) { SystemMonitors.network(context) }
        .collectAsStateWithLifecycle(initialValue = NetworkKind.None)
    val battery by remember(context) { SystemMonitors.battery(context) }
        .collectAsStateWithLifecycle(initialValue = null)

    val inkColor by animateColorAsState(ink, tween(400), label = "statusInk")
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(max(cutoutTop, 32.dp))
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedContent(
            targetState = time,
            transitionSpec = {
                (slideInVertically(tween(350)) { it / 2 } + fadeIn(tween(350))) togetherWith
                    (slideOutVertically(tween(250)) { -it / 2 } + fadeOut(tween(200))) using
                    SizeTransform(clip = false)
            },
            label = "time"
        ) { t ->
            Text(t, color = inkColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        // Centre stays empty for the pill and the camera hole.
        Spacer(Modifier.weight(1f))

        Crossfade(targetState = network, animationSpec = tween(300), label = "net") { kind ->
            Icon(
                imageVector = when (kind) {
                    NetworkKind.Wifi -> Icons.Rounded.Wifi
                    NetworkKind.Cellular -> Icons.Rounded.SignalCellularAlt
                    NetworkKind.None -> Icons.Rounded.SignalCellularOff
                },
                contentDescription = kind.name,
                tint = if (kind == NetworkKind.None) inkColor.copy(alpha = 0.5f) else inkColor,
                modifier = Modifier.size(15.dp)
            )
        }

        battery?.let { info ->
            Spacer(Modifier.width(7.dp))
            Text("${info.percent}%", color = inkColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(5.dp))
            BatteryGlyph(info, inkColor)
        }
    }
}

@Composable
private fun BatteryGlyph(info: BatteryInfo, ink: Color) {
    val fillTarget = when {
        info.charging -> IslandColors.Camera
        info.percent <= 20 -> IslandColors.Danger
        else -> ink
    }
    val fill by animateColorAsState(fillTarget, tween(400), label = "battFill")
    val fraction by animateFloatAsState(
        targetValue = (info.percent / 100f).coerceIn(0.04f, 1f),
        animationSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow),
        label = "battLevel"
    )

    // 22 × 11 dp body + 2 dp terminal nub.
    Canvas(Modifier.size(width = 24.dp, height = 11.dp)) {
        val stroke = 1.dp.toPx()
        val bodyW = 22.dp.toPx()
        val radius = 3.dp.toPx()
        drawRoundRect(
            color = ink.copy(alpha = 0.45f),
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(bodyW - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radius),
            style = Stroke(stroke)
        )
        val inset = 2.dp.toPx()
        drawRoundRect(
            color = fill,
            topLeft = Offset(inset, inset),
            size = Size((bodyW - inset * 2) * fraction, size.height - inset * 2),
            cornerRadius = CornerRadius(radius - inset / 2)
        )
        drawRoundRect(
            color = ink.copy(alpha = 0.45f),
            topLeft = Offset(bodyW + 0.5.dp.toPx(), size.height * 0.32f),
            size = Size(1.5.dp.toPx(), size.height * 0.36f),
            cornerRadius = CornerRadius(1.dp.toPx())
        )
    }
}
