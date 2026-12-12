package com.mythos.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mythos.app.R
import com.mythos.app.ui.theme.MythosTokens
import kotlinx.coroutines.delay

/**
 * Branded cold-start splash overlay (<1.1s) with subtle M ribbon reveal and violet ambient glow.
 */
@Composable
fun MythosSplashOverlay(
    visible: Boolean,
    onFinished: () -> Unit
) {
    var started by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            started = true
            delay(950L)
            onFinished()
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (started) 1f else 0.86f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "splash_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "splash_alpha"
    )

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(250))
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(MythosTokens.background)
        ) {
            // Subtle radial violet glow behind the M logo
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .alpha(alpha * 0.45f)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                MythosTokens.primary.copy(alpha = 0.55f),
                                MythosTokens.primaryDark.copy(alpha = 0.18f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .scale(scale)
                    .alpha(alpha)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_logo),
                    contentDescription = "Mythos",
                    modifier = Modifier.size(104.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "MYTHOS",
                    style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 5.sp),
                    color = MythosTokens.textPrimary
                )
            }
        }
    }
}
