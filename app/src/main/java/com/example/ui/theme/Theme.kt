package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val BrutalistColorScheme = darkColorScheme(
    primary = BrutalistWhite,
    onPrimary = BrutalistBlack,
    background = BrutalistBlack,
    onBackground = BrutalistSilver,
    surface = BrutalistBlack,
    onSurface = BrutalistSilver,
    surfaceVariant = BrutalistDarkGrey,
    onSurfaceVariant = BrutalistTextVariant,
    outline = BrutalistOutline,
    outlineVariant = BrutalistOutlineVariant,
    error = BrutalistError,
    errorContainer = BrutalistErrorContainer
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    // We enforce the raw high-contrast dark theme for our brutalist design language
    MaterialTheme(
        colorScheme = BrutalistColorScheme,
        typography = Typography,
        content = content
    )
}
