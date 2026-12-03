package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.ThemeMode

private val LapseLightColorScheme = lightColorScheme(
    primary = GalleryInk,
    onPrimary = GallerySurface,
    primaryContainer = GallerySurfaceVariant,
    onPrimaryContainer = GalleryInk,
    secondary = GalleryInkMuted,
    onSecondary = GallerySurface,
    secondaryContainer = GallerySurfaceContainerHigh,
    onSecondaryContainer = GalleryInk,
    tertiary = GalleryInk,
    onTertiary = GallerySurface,
    background = GalleryBackground,
    onBackground = GalleryInk,
    surface = GallerySurface,
    onSurface = GalleryInk,
    surfaceVariant = GallerySurfaceVariant,
    onSurfaceVariant = GalleryInkMuted,
    surfaceContainerLowest = GallerySurface,
    surfaceContainerLow = GalleryBackground,
    surfaceContainer = GallerySurfaceVariant,
    surfaceContainerHigh = GallerySurfaceContainerHigh,
    outline = GalleryOutline,
    outlineVariant = GalleryOutlineHairline,
    error = MonochromeDestructiveLight,
    onError = GallerySurface
)

private val LapseDarkColorScheme = darkColorScheme(
    primary = DarkroomBone,
    onPrimary = DarkroomBackground,
    primaryContainer = DarkroomSurfaceVariant,
    onPrimaryContainer = DarkroomBone,
    secondary = DarkroomBoneMuted,
    onSecondary = DarkroomBackground,
    secondaryContainer = DarkroomSurfaceContainerHigh,
    onSecondaryContainer = DarkroomBone,
    tertiary = DarkroomBone,
    onTertiary = DarkroomBackground,
    background = DarkroomBackground,
    onBackground = DarkroomBone,
    surface = DarkroomSurface,
    onSurface = DarkroomBone,
    surfaceVariant = DarkroomSurfaceVariant,
    onSurfaceVariant = DarkroomBoneMuted,
    surfaceContainerLowest = DarkroomBackground,
    surfaceContainerLow = DarkroomSurface,
    surfaceContainer = DarkroomSurfaceVariant,
    surfaceContainerHigh = DarkroomSurfaceContainerHigh,
    outline = DarkroomOutline,
    outlineVariant = DarkroomOutlineHairline,
    error = MonochromeDestructiveDark,
    onError = DarkroomBackground
)

private val LapseShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun LapseTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = if (isDark) LapseDarkColorScheme else LapseLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LapseTypography,
        shapes = LapseShapes,
        content = content
    )
}
