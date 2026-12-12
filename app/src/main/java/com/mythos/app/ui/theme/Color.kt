package com.mythos.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object MythosTokens {
    val background = Color(0xFF0A0A0F)
    val surface = Color(0xFF14141A)
    val surfaceElevated = Color(0xFF1C1B26)
    val primaryDark = Color(0xFF5B21B6)
    val primary = Color(0xFF7C3AED)
    val primaryLight = Color(0xFF8B5CF6)
    val accent = Color(0xFFC026D3)
    val textPrimary = Color(0xFFF4F3FA)
    val textSecondary = Color(0xFF9C9AB0)
    val error = Color(0xFFF43F5E)
    val outline = Color(0xFF282638)
    val starGold = Color(0xFFFBBF24)

    val brandGradient = Brush.linearGradient(
        colors = listOf(primaryDark, primary, accent)
    )
}

// Semantic aliases preserved for existing components
val DeepObsidian = MythosTokens.background
val DarkSlate = MythosTokens.surface
val ElevatedSlate = MythosTokens.surfaceElevated
val SurfaceGlass = MythosTokens.surface
val ElectricViolet = MythosTokens.primary
val ElectricVioletDim = MythosTokens.primaryDark
val ElectricVioletGlow = MythosTokens.primaryLight
val AccentMagenta = MythosTokens.accent
val SoftCyan = MythosTokens.primaryLight
val StarGold = MythosTokens.starGold
val TextPrimary = MythosTokens.textPrimary
val TextSecondary = MythosTokens.textSecondary
val OutlineSubtle = MythosTokens.outline
val ErrorRed = MythosTokens.error
