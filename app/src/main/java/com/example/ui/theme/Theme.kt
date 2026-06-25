package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val ElderColorScheme = darkColorScheme(
    primary = ElderPrimary,
    secondary = ElderSecondary,
    background = ElderBackground,
    surface = ElderSurface,
    onPrimary = ElderWhite,
    onSecondary = ElderWhite,
    onBackground = ElderWhite,
    onSurface = ElderWhite,
    error = DangerRed
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true, // Force dark theme by default for better elderly high-contrast visibility
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ElderColorScheme,
        typography = Typography,
        content = content
    )
}
