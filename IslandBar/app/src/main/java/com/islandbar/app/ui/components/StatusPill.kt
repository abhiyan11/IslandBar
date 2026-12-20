package com.islandbar.app.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islandbar.app.R
import com.islandbar.app.state.AppUsageState
import com.islandbar.app.ui.theme.LocalIslandPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay

@Composable
fun StatusPill(
    userName: String,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    onStopAll: () -> Unit = {}
) {
    val palette = LocalIslandPalette.current
    val cameraActive by AppUsageState.cameraActive.collectAsStateWithLifecycle()
    val locationActive by AppUsageState.locationActive.collectAsStateWithLifecycle()
    val micActive by AppUsageState.micActive.collectAsStateWithLifecycle()
    val autoHideEnabled by AppUsageState.autoHideEnabled.collectAsStateWithLifecycle()

    val anyActive = cameraActive || locationActive || micActive

    var prevCam by remember { mutableStateOf(false) }
    var prevLoc by remember { mutableStateOf(false) }
    var prevMic by remember { mutableStateOf(false) }
    var triggerCount by remember { mutableIntStateOf(0) }
    var isVisible by remember { mutableStateOf(false) }
    var isExpanded by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(cameraActive, locationActive, micActive, autoHideEnabled) {
        val started = (cameraActive && !prevCam) ||
            (locationActive && !prevLoc) ||
            (micActive && !prevMic)
        prevCam = cameraActive
        prevLoc = locationActive
        prevMic = micActive

        if (!anyActive) {
            isVisible = false
            isExpanded = false
            elapsedSeconds = 0
        } else if (started || !autoHideEnabled) {
            triggerCount += 1
        }
    }

    LaunchedEffect(triggerCount, autoHideEnabled, isExpanded) {
        if (triggerCount > 0 && anyActive) {
            isVisible = true
            if (autoHideEnabled && !isExpanded) {
                delay(3_000L)
                isVisible = false
            }
        }
    }

    LaunchedEffect(anyActive) {
        if (!anyActive) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            elapsedSeconds += 1
        }
    }

    val timerText = remember(elapsedSeconds) {
        val m = elapsedSeconds / 60
        val s = elapsedSeconds % 60
        "%02d:%02d".format(m, s)
    }

    val supportsBackdropBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val pillShape = if (isExpanded) RoundedCornerShape(24.dp) else CircleShape

    Box(
        modifier = modifier.padding(top = 6.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = slideInVertically(
                initialOffsetY = { -(it * 2) },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { -(it * 2) },
                animationSpec = tween(220)
            ) + fadeOut(tween(180))
        ) {
            val glassModifier = if (supportsBackdropBlur) {
                Modifier.hazeEffect(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = palette.pillTintHaze.copy(alpha = 1f),
                        tint = HazeTint(palette.pillTintHaze),
                        blurRadius = 24.dp
                    )
                )
            } else {
                Modifier.background(color = palette.pillBackgroundLegacy, shape = pillShape)
            }

            Box(
                modifier = Modifier
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                    .width(if (isExpanded) 288.dp else 160.dp)
                    .clip(pillShape)
                    .then(glassModifier)
                    .border(0.5.dp, palette.pillBorder, pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { isExpanded = !isExpanded }
            ) {
                if (!isExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_app_logo),
                            contentDescription = "App logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = userName,
                            color = palette.pillText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (cameraActive) {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = "Camera active",
                                    tint = palette.cameraColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            if (locationActive) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = "Location active",
                                    tint = palette.locationColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            if (micActive) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Microphone active",
                                    tint = palette.micColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_app_logo),
                                contentDescription = "App logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = userName,
                                    color = palette.pillText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(
                                        if (cameraActive) "Camera" else null,
                                        if (locationActive) "Location" else null,
                                        if (micActive) "Mic" else null
                                    ).joinToString(" · "),
                                    color = palette.pillText.copy(alpha = 0.65f),
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = timerText,
                                style = TextStyle(
                                    color = palette.pillText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "Stop all",
                                color = Color(0xFFFF453A),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        onStopAll()
                                        isExpanded = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
