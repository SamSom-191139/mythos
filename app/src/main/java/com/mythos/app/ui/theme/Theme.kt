package com.mythos.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MythosDarkColorScheme = darkColorScheme(
    primary = ElectricViolet,
    onPrimary = TextPrimary,
    primaryContainer = ElectricVioletDim,
    onPrimaryContainer = TextPrimary,
    secondary = SoftCyan,
    onSecondary = DeepObsidian,
    background = DeepObsidian,
    onBackground = TextPrimary,
    surface = DarkSlate,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = TextSecondary,
    outline = OutlineSubtle,
    error = ErrorRed,
    onError = TextPrimary
)

@Composable
fun MythosTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MythosDarkColorScheme,
        typography = MythosTypography,
        content = content
    )
}
