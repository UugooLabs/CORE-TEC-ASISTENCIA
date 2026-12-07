package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

val LocalIsDarkTheme = compositionLocalOf { false }

enum class ThemeMode(val label: String) {
  SYSTEM("Sistema"),
  LIGHT("Claro"),
  DARK("Oscuro");

  companion object {
    fun fromRaw(raw: String?): ThemeMode = entries.firstOrNull { it.name == raw } ?: SYSTEM
  }
}

private val DarkColorScheme = darkColorScheme(
  primary = SageEmeraldDark,
  onPrimary = OnSageEmeraldDark,
  primaryContainer = ForestContainerDark,
  onPrimaryContainer = OnForestContainerDark,
  secondary = MossCyanDark,
  onSecondary = OnMossCyanDark,
  secondaryContainer = MossContainerDark,
  onSecondaryContainer = OnMossContainerDark,
  tertiary = WarmAmberDark,
  onTertiary = OnWarmAmberDark,
  tertiaryContainer = WarmAmberContainerDark,
  onTertiaryContainer = OnWarmAmberContainerDark,
  background = FieldBackgroundDark,
  onBackground = FieldOnBackgroundDark,
  surface = FieldSurfaceDark,
  onSurface = FieldOnBackgroundDark,
  surfaceVariant = FieldSurfaceVariantDark,
  onSurfaceVariant = FieldOnSurfaceVariantLightDark,
  outline = FieldOutlineDark,
  outlineVariant = FieldOutlineVariantDark,
  error = ErrorRedDark,
  errorContainer = ErrorRedBgDark,
)

private val LightColorScheme = lightColorScheme(
  primary = ForestGreen,
  onPrimary = OnForestGreen,
  primaryContainer = SoftMintContainer,
  onPrimaryContainer = OnSoftMintContainer,
  secondary = MossTeal,
  onSecondary = OnMossTeal,
  secondaryContainer = MossTealContainer,
  onSecondaryContainer = OnMossTealContainer,
  tertiary = WarmOchre,
  onTertiary = OnWarmOchre,
  tertiaryContainer = WarmOchreContainer,
  onTertiaryContainer = OnWarmOchreContainer,
  background = FieldBackgroundLight,
  onBackground = FieldOnBackgroundLight,
  surface = FieldSurfaceLight,
  onSurface = FieldOnBackgroundLight,
  surfaceVariant = FieldSurfaceVariantLight,
  onSurfaceVariant = FieldOnSurfaceVariantLight,
  outline = FieldOutlineLight,
  outlineVariant = FieldOutlineVariantLight,
  error = ErrorRedLight,
  errorContainer = ErrorRedBgLight,
)

val AppShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun AvanceWtgTheme(
  themeMode: ThemeMode = ThemeMode.SYSTEM,
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val darkTheme = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
  }

  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = AppShapes,
      content = content,
    )
  }
}
