package com.islandbar.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islandbar.app.state.AppUsageState
import com.islandbar.app.tracking.LocationTracker
import com.islandbar.app.ui.components.CameraPreview
import com.islandbar.app.ui.components.CustomStatusBar
import com.islandbar.app.ui.components.StatusPill
import com.islandbar.app.ui.theme.IslandThemeId
import com.islandbar.app.ui.theme.IslandThemes
import com.islandbar.app.ui.theme.LocalIslandPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun MainScreen(
    userName: String,
    currentTheme: IslandThemeId,
    onSelectTheme: (IslandThemeId) -> Unit,
    onLogOut: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalIslandPalette.current
    val hazeState = remember { HazeState() }
    val supportsBackdropBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val locationTracker = remember(context) { LocationTracker(context) }
    val locationRunning by locationTracker.isRunning.collectAsStateWithLifecycle()
    val latestLocation by locationTracker.latestLocation.collectAsStateWithLifecycle()
    val cameraActive by AppUsageState.cameraActive.collectAsStateWithLifecycle()
    val micActive by AppUsageState.micActive.collectAsStateWithLifecycle()

    var showCamera by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showCamera = true
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) AppUsageState.setMicActive(true)
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) locationTracker.start()
    }

    DisposableEffect(locationTracker) {
        onDispose {
            locationTracker.stop()
            AppUsageState.setCameraActive(false)
            AppUsageState.setMicActive(false)
        }
    }

    fun stopAll() {
        showCamera = false
        locationTracker.stop()
        AppUsageState.setMicActive(false)
    }

    fun toggleCamera() {
        if (showCamera) {
            showCamera = false
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) showCamera = true else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun toggleLocation() {
        if (locationRunning) {
            locationTracker.stop()
        } else if (locationTracker.hasLocationPermission()) {
            locationTracker.start()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    fun toggleMic() {
        if (micActive) {
            AppUsageState.setMicActive(false)
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) AppUsageState.setMicActive(true) else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val foregroundInk = if (showCamera) Color.White else palette.statusBarText

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Content (hazeSource for Android 12+ blur)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (supportsBackdropBlur) Modifier.hazeSource(hazeState) else Modifier)
                .background(Brush.linearGradient(palette.gradientStops))
        ) {
            if (showCamera) {
                CameraPreview(modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.45f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.72f)
                                )
                            )
                        )
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                if (!showCamera) {
                    Text(
                        text = userName,
                        color = palette.statusBarText,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tap any sensor to trigger the glass status pill.",
                        color = palette.statusBarText.copy(alpha = 0.62f),
                        fontSize = 14.sp
                    )
                    if (locationRunning && latestLocation != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val lat = String.format("%.4f", latestLocation!!.latitude)
                        val lon = String.format("%.4f", latestLocation!!.longitude)
                        Text(
                            text = "GPS: $lat, $lon",
                            color = palette.locationColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // Minimal theme swatch selector
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IslandThemes.all.forEach { option ->
                            val selected = option.id == currentTheme
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(option.gradientStops.first())
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) palette.accent else palette.statusBarText.copy(alpha = 0.25f),
                                        shape = CircleShape
                                    )
                                    .clickable { onSelectTheme(option.id) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(34.dp))
                }

                Button(
                    onClick = ::toggleCamera,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (cameraActive || showCamera) palette.cameraColor else palette.primaryButtonBg,
                        contentColor = if (cameraActive || showCamera) Color.White else palette.primaryButtonText
                    ),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(
                        text = if (showCamera) "Close camera" else "Open camera",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = ::toggleLocation,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (locationRunning) palette.locationColor else palette.secondaryButtonBg,
                            contentColor = if (locationRunning) Color.White else foregroundInk
                        ),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(
                            text = if (locationRunning) "Stop GPS" else "Location",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = ::toggleMic,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (micActive) palette.micColor else palette.secondaryButtonBg,
                            contentColor = if (micActive) Color.White else foregroundInk
                        ),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(
                            text = if (micActive) "Stop mic" else "Microphone",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        stopAll()
                        onLogOut()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                        brush = SolidColor(foregroundInk.copy(alpha = 0.22f))
                    ),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(
                        text = "Log out",
                        color = foregroundInk.copy(alpha = 0.85f),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 2. Custom Status Bar
        CustomStatusBar(
            modifier = Modifier.align(Alignment.TopCenter),
            overrideInk = foregroundInk
        )

        // 3. Dynamic-Island Status Pill
        StatusPill(
            userName = userName,
            hazeState = hazeState,
            modifier = Modifier.align(Alignment.TopCenter),
            onStopAll = ::stopAll
        )
    }
}
