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

private val DarkColorScheme =
  darkColorScheme(
    primary = ElegantDarkPrimary,
    onPrimary = ElegantDarkOnPrimary,
    primaryContainer = ElegantDarkPrimaryContainer,
    onPrimaryContainer = ElegantDarkOnPrimaryContainer,
    background = ElegantDarkBg,
    onBackground = ElegantDarkOnBg,
    surface = ElegantDarkSurface,
    onSurface = ElegantDarkOnSurface,
    onSurfaceVariant = ElegantDarkOnSurfaceVariant,
    outlineVariant = ElegantDarkOutlineVariant,
    errorContainer = ElegantDarkErrorContainer,
    onErrorContainer = ElegantDarkOnErrorContainer,
    secondary = ElegantDarkPrimaryContainer,
    onSecondary = ElegantDarkOnPrimaryContainer
  )

private val LightColorScheme = DarkColorScheme // Standardize on Elegant Dark


@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true,
  // Disable dynamic color to enforce our custom design guidelines
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }

      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
