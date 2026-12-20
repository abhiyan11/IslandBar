package com.islandbar.app.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islandbar.app.R
import com.islandbar.app.state.AppUsageState
import com.islandbar.app.ui.theme.IslandColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay

private const val SHOW_MS = 3_000L

/**
 * Dark glass pill. Drops in with a bouncy spring whenever a sensor starts, hides after
 * 3 s, hides at once if every sensor stops. While hidden it is not composed at all,
 * so the blur costs nothing.
 */
@Composable
fun StatusPill(
    userName: String,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val camera by AppUsageState.cameraActive.collectAsStateWithLifecycle()
    val mic by AppUsageState.micActive.collectAsStateWithLifecycle()
    val location by AppUsageState.locationActive.collectAsStateWithLifecycle()

    var visible by remember { mutableStateOf(false) }
    var showToken by remember { mutableIntStateOf(0) }
    val previous = remember { booleanArrayOf(false, false, false) }
    val anyActive by rememberUpdatedState(camera || mic || location)

    LaunchedEffect(camera, mic, location) {
        val started = (camera && !previous[0]) || (mic && !previous[1]) || (location && !previous[2])
        previous[0] = camera; previous[1] = mic; previous[2] = location
        when {
            !camera && !mic && !location -> visible = false
            started -> showToken++
        }
    }

    LaunchedEffect(showToken) {
        if (showToken == 0) return@LaunchedEffect
        if (visible) {
            // Already showing: retract briefly so the new sensor gets its own drop-in.
            visible = false
            delay(220)
            if (!anyActive) return@LaunchedEffect
        }
        visible = true
        delay(SHOW_MS)
        visible = false
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(
            spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)
        ) { -it * 2 } + fadeIn(tween(220)),
        exit = slideOutVertically(tween(260)) { -it * 2 } + fadeOut(tween(200)),
        label = "pill"
    ) {
        val shape = RoundedCornerShape(50)
        val glass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.hazeEffect(
                state = hazeState,
                style = HazeStyle(
                    backgroundColor = Color(0xFF141414),
                    tints = listOf(HazeTint(IslandColors.PillTint)),
                    blurRadius = 24.dp,
                    noiseFactor = 0f,
                )
            )
        } else {
            Modifier.background(IslandColors.PillFill)
        }

        Row(
            modifier = Modifier
                .size(width = 160.dp, height = 36.dp)
                .clip(shape)
                .then(glass)
                .border(0.5.dp, IslandColors.PillBorder, shape)
                .padding(start = 7.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = userName,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            PillIcon(camera, Icons.Rounded.Videocam, IslandColors.Camera, "Camera in use")
            PillIcon(mic, Icons.Rounded.Mic, IslandColors.Mic, "Microphone in use")
            PillIcon(location, Icons.Rounded.LocationOn, IslandColors.Location, "Location in use")
        }
    }
}

@Composable
private fun RowScope.PillIcon(active: Boolean, icon: ImageVector, tint: Color, description: String) {
    AnimatedVisibility(
        visible = active,
        enter = expandHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) +
            scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) +
            fadeIn(),
        exit = shrinkHorizontally(tween(200)) + scaleOut(tween(200)) + fadeOut(tween(150)),
        label = description
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier
                .padding(start = 6.dp)
                .size(14.dp)
        )
    }
}
