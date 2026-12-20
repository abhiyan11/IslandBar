package com.islandbar.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.islandbar.app.R
import com.islandbar.app.ui.components.bouncyClick
import com.islandbar.app.ui.theme.LocalPalette

@Composable
fun LoginScreen(onSignIn: (String) -> Unit) {
    val p = LocalPalette.current
    val focus = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    val canSubmit = name.isNotBlank()

    fun submit() {
        if (!canSubmit) return
        focus.clearFocus()
        onSignIn(name)
    }

    val border by animateColorAsState(
        if (focused) p.accent else p.chipBorder, tween(250), label = "fieldBorder"
    )
    val buttonAlpha by animateFloatAsState(if (canSubmit) 1f else 0.35f, tween(250), label = "btnAlpha")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(p.bgTop, p.bgBottom)))
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visibleState = appear,
            enter = fadeIn(tween(600)) +
                slideInVertically(spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow)) { it / 5 }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_app_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                )
                Spacer(Modifier.height(28.dp))
                Text("IslandBar", color = p.ink, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Your status, beautifully quiet.", color = p.inkMuted, fontSize = 14.sp)
                Spacer(Modifier.height(40.dp))

                val fieldShape = RoundedCornerShape(20.dp)
                BasicTextField(
                    value = name,
                    onValueChange = { if (it.length <= 24) name = it },
                    singleLine = true,
                    textStyle = TextStyle(color = p.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(p.accent),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(fieldShape)
                        .background(p.chip)
                        .border(1.dp, border, fieldShape)
                        .onFocusChanged { focused = it.isFocused }
                        .padding(horizontal = 20.dp, vertical = 17.dp),
                    decorationBox = { inner ->
                        Box {
                            if (name.isEmpty()) Text("Your name", color = p.inkMuted, fontSize = 16.sp)
                            inner()
                        }
                    }
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = buttonAlpha }
                        .bouncyClick(enabled = canSubmit) { submit() }
                        .clip(fieldShape)
                        .background(p.accent)
                        .padding(vertical = 17.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Continue", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward, null,
                        tint = Color.White, modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
