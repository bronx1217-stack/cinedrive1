package com.cinedrive.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CineDriveDarkColors = darkColorScheme(
    primary = Color(0xFF3B82F6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1D4ED8),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF64748B),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFF0B0E14),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131822),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1A2130),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF283244),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF)
)

@Composable
fun CineDriveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CineDriveDarkColors,
        content = content
    )
}
