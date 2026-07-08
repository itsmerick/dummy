package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val ProfessionalColorScheme = lightColorScheme(
    primary = PrimaryBlue,
    onPrimary = OnPrimaryWhite,
    secondary = SecondaryPillBg,
    onSecondary = OnSecondaryPillText,
    secondaryContainer = SecondaryPillBg,
    onSecondaryContainer = OnSecondaryPillText,
    background = BackgroundSlate,
    onBackground = OnBackgroundDark,
    surface = SurfacePill,
    onSurface = OnSurfaceText,
    outline = DividerGray,
    error = SoftRed
)

private val DarkProfessionalColorScheme = darkColorScheme(
    primary = SecondaryPillBg,
    onPrimary = OnSecondaryPillText,
    secondary = PrimaryBlue,
    onSecondary = OnPrimaryWhite,
    secondaryContainer = PrimaryBlue,
    onSecondaryContainer = OnPrimaryWhite,
    background = OnBackgroundDark,
    onBackground = BackgroundSlate,
    surface = OnSurfaceText,
    onSurface = SurfacePill,
    outline = DividerGray,
    error = SoftRed
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false, // Keep light mode by default to perfectly match the requested style palette
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkProfessionalColorScheme else ProfessionalColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
