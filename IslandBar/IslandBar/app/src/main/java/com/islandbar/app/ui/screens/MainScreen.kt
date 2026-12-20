package com.islandbar.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islandbar.app.state.AppUsageState
import com.islandbar.app.tracking.LocationTracker
import com.islandbar.app.tracking.MicrophoneTracker
import com.islandbar.app.ui.components.CameraPreview
import com.islandbar.app.ui.components.CustomStatusBar
import com.islandbar.app.ui.components.StatusPill
import com.islandbar.app.ui.components.bouncyClick
import com.islandbar.app.ui.theme.IslandColors
import com.islandbar.app.ui.theme.LocalPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale

@Composable
fun MainScreen(
    userName: String,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onLogOut: () -> Unit,
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val hazeState = remember { HazeState() }
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val camera by AppUsageState.cameraActive.collectAsStateWithLifecycle()
    val mic by AppUsageState.micActive.collectAsStateWithLifecycle()
    val location by AppUsageState.locationActive.collectAsStateWithLifecycle()
    val micLevel by MicrophoneTracker.level.collectAsStateWithLifecycle()
    val lastLocation by LocationTracker.lastLocation.collectAsStateWithLifecycle()

    var cameraOpen by rememberSaveable { mutableStateOf(false) }
    var toastText by remember { mutableStateOf("") }
    var toastId by remember { mutableIntStateOf(0) }
    var toastVisible by remember { mutableStateOf(false) }
    fun toast(text: String) {
        toastText = text
        toastId++
    }

    // Battery: mic and GPS never run in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        MicrophoneTracker.stop()
        LocationTracker.stop()
    }

    LaunchedEffect(toastId) {
        if (toastId == 0) return@LaunchedEffect
        toastVisible = true
        delay(2_500)
        toastVisible = false
    }

    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun startMic() {
        if (!MicrophoneTracker.start(context)) toast("Microphone unavailable")
    }

    fun startLocation() {
        if (!LocationTracker.start(context)) toast("Location unavailable — is it switched on?")
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        if (ok) { cameraOpen = true } else { toast("Camera permission denied") }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok -> if (ok) startMic() else toast("Microphone permission denied") }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result -> if (result.values.any { it }) startLocation() else toast("Location permission denied") }

    fun onCamera() {
        when {
            cameraOpen -> cameraOpen = false
            granted(Manifest.permission.CAMERA) -> cameraOpen = true
            else -> cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }
    fun onMic() {
        when {
            mic -> MicrophoneTracker.stop()
            granted(Manifest.permission.RECORD_AUDIO) -> startMic()
            else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    fun onLocation() {
        when {
            location -> LocationTracker.stop()
            granted(Manifest.permission.ACCESS_FINE_LOCATION) ||
                granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> startLocation()
            else -> locationPermission.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Over the live camera feed, text is always white for contrast.
    val ink = if (cameraOpen) Color.White else p.ink
    val inkMuted = if (cameraOpen) Color.White.copy(alpha = 0.7f) else p.inkMuted

    Box(Modifier.fillMaxSize()) {
        // 1 — Content (the blur source).
        Box(
            Modifier
                .fillMaxSize()
                .then(if (blurSupported) Modifier.hazeSource(hazeState) else Modifier)
                .background(Brush.verticalGradient(listOf(p.bgTop, p.bgBottom)))
        ) {
            // Soft static glow: drawn once, never animated.
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.55f)
                    .background(Brush.radialGradient(listOf(p.glow, Color.Transparent)))
            )

            AnimatedVisibility(
                visible = cameraOpen,
                enter = fadeIn(tween(400)) + scaleIn(tween(400), initialScale = 1.06f),
                exit = fadeOut(tween(250))
            ) {
                Box(Modifier.fillMaxSize()) {
                    CameraPreview(
                        modifier = Modifier.fillMaxSize(),
                        onError = {
                            cameraOpen = false
                            toast("Camera unavailable")
                        }
                    )
                    // Bottom scrim keeps the controls legible over the feed.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.45f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.75f)
                                )
                            )
                    )
                }
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp)
            ) {
                Spacer(Modifier.height(72.dp))
                Text(greeting(), color = inkMuted, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    userName,
                    color = ink,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                LiveCount(count = listOf(camera, mic, location).count { it }, color = inkMuted)

                Spacer(Modifier.weight(1f))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SensorTile(
                        icon = Icons.Rounded.Videocam,
                        title = "Camera",
                        subtitle = if (camera) "Live" else if (cameraOpen) "Starting…" else "Off",
                        active = camera,
                        activeColor = IslandColors.Camera,
                        overMedia = cameraOpen,
                        modifier = Modifier.weight(1f),
                        onClick = { onCamera() }
                    )
                    SensorTile(
                        icon = Icons.Rounded.Mic,
                        title = "Microphone",
                        subtitle = if (mic) "Listening" else "Off",
                        active = mic,
                        activeColor = IslandColors.Mic,
                        overMedia = cameraOpen,
                        modifier = Modifier.weight(1f),
                        onClick = { onMic() }
                    ) { LevelBars(level = micLevel, color = IslandColors.Mic) }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SensorTile(
                        icon = Icons.Rounded.LocationOn,
                        title = "Location",
                        subtitle = lastLocation.let { fix ->
                            when {
                                !location -> "Off"
                                fix == null -> "Locating…"
                                else -> String.format(Locale.US, "%.3f, %.3f", fix.latitude, fix.longitude)
                            }
                        },
                        active = location,
                        activeColor = IslandColors.Location,
                        overMedia = cameraOpen,
                        modifier = Modifier.weight(1f),
                        onClick = { onLocation() }
                    )
                    SensorTile(
                        icon = if (dark) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                        title = "Theme",
                        subtitle = if (dark) "Dark" else "Light",
                        active = false,
                        activeColor = p.accent,
                        overMedia = cameraOpen,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleTheme
                    )
                }

                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .bouncyClick(onClick = {
                            MicrophoneTracker.stop()
                            LocationTracker.stop()
                            cameraOpen = false
                            onLogOut()
                        })
                        .clip(RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Logout, null,
                        tint = inkMuted, modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Log out", color = inkMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(12.dp))
            }

            // Toast-style message.
            AnimatedVisibility(
                visible = toastVisible,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 84.dp),
                enter = slideInVertically(spring(Spring.DampingRatioMediumBouncy)) { it } + fadeIn(),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200))
            ) {
                Text(
                    toastText,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(IslandColors.PillFill)
                        .border(0.5.dp, IslandColors.PillBorder, RoundedCornerShape(50))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        // 2 — Custom status bar, drawn over the content.
        CustomStatusBar(ink = if (cameraOpen) Color.White else p.statusInk)

        // 3 — The pill, top centre, over everything.
        StatusPill(
            userName = userName,
            hazeState = hazeState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
        )
    }
}

@Composable
private fun LiveCount(count: Int, color: Color) {
    AnimatedContent(
        targetState = count,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                (slideOutVertically { if (up) -it else it } + fadeOut())
        },
        label = "liveCount"
    ) { n ->
        Text(
            when (n) {
                0 -> "Nothing is listening."
                1 -> "1 sensor live"
                else -> "$n sensors live"
            },
            color = color,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun SensorTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    activeColor: Color,
    overMedia: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(26.dp)
    val idleBg = if (overMedia) Color.Black.copy(alpha = 0.35f) else p.chip
    val idleBorder = if (overMedia) Color.White.copy(alpha = 0.15f) else p.chipBorder
    val ink = if (overMedia) Color.White else p.ink
    val inkMuted = if (overMedia) Color.White.copy(alpha = 0.7f) else p.inkMuted

    val bg by animateColorAsState(if (active) activeColor.copy(alpha = 0.18f) else idleBg, tween(350), label = "tileBg")
    val border by animateColorAsState(if (active) activeColor.copy(alpha = 0.6f) else idleBorder, tween(350), label = "tileBorder")
    val iconBg by animateColorAsState(if (active) activeColor else idleBg, tween(350), label = "iconBg")
    val iconTint by animateColorAsState(if (active) Color.White else ink, tween(350), label = "iconTint")

    Column(
        modifier
            .bouncyClick(onClick = onClick)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(16.dp)
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = icon,
                transitionSpec = {
                    (fadeIn(tween(250)) + scaleIn(spring(Spring.DampingRatioMediumBouncy), initialScale = 0.4f)) togetherWith
                        (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.4f))
                },
                label = "tileIcon"
            ) { ic ->
                Icon(ic, contentDescription = title, tint = iconTint, modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(title, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(
                targetState = subtitle,
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                label = "tileSub"
            ) { s -> Text(s, color = inkMuted, fontSize = 12.sp, maxLines = 1) }
            if (extra != null) {
                AnimatedVisibility(
                    visible = active,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row {
                        Spacer(Modifier.width(8.dp))
                        extra()
                    }
                }
            }
        }
    }
}

/** Five tiny equaliser bars driven by the real mic level. */
@Composable
private fun LevelBars(level: Float, color: Color) {
    val weights = floatArrayOf(0.55f, 0.85f, 1f, 0.8f, 0.6f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(12.dp)
    ) {
        weights.forEachIndexed { i, w ->
            val h by animateFloatAsState(
                targetValue = (0.2f + level * w * 0.8f).coerceIn(0.2f, 1f),
                animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
                label = "bar$i"
            )
            Box(
                Modifier
                    .width(2.5.dp)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning,"
    in 12..16 -> "Good afternoon,"
    in 17..21 -> "Good evening,"
    else -> "Hello,"
}
