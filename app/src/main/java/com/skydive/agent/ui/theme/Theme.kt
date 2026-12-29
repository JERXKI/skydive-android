package com.skydive.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SkydiveColors {
    val Background = Color(0xFF0B1020)
    val Surface = Color(0xFF121933)
    val SurfaceElevated = Color(0xFF1A2347)
    val Border = Color(0xFF28345F)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val SkyAccent = Color(0xFF38BDF8)
    val Indigo = Color(0xFF6366F1)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Coral = Color(0xFFEF4444)
}

private val SkydiveDarkColorScheme = darkColorScheme(
    primary = SkydiveColors.SkyAccent,
    onPrimary = SkydiveColors.Background,
    secondary = SkydiveColors.Indigo,
    onSecondary = Color.White,
    tertiary = SkydiveColors.Emerald,
    background = SkydiveColors.Background,
    onBackground = SkydiveColors.TextPrimary,
    surface = SkydiveColors.Surface,
    onSurface = SkydiveColors.TextPrimary,
    surfaceVariant = SkydiveColors.SurfaceElevated,
    onSurfaceVariant = SkydiveColors.TextSecondary,
    error = SkydiveColors.Coral,
    onError = Color.White,
    outline = SkydiveColors.Border,
)

@Composable
fun SkydiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkydiveDarkColorScheme,
        content = content,
    )
}
