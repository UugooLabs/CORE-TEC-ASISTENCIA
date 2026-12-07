package com.example.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.PrecisionManufacturing
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.ProjectType
import com.example.ui.theme.CleaningAccentDark
import com.example.ui.theme.CleaningAccentLight
import com.example.ui.theme.CleaningBgDark
import com.example.ui.theme.CleaningBgLight
import com.example.ui.theme.HoistAccentDark
import com.example.ui.theme.HoistAccentLight
import com.example.ui.theme.HoistBgDark
import com.example.ui.theme.HoistBgLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.RepairAccentDark
import com.example.ui.theme.RepairAccentLight
import com.example.ui.theme.RepairBgDark
import com.example.ui.theme.RepairBgLight
import kotlin.math.roundToInt

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

enum class TaskFilter(val label: String) {
  ALL("Todas"),
  PENDING("Pendientes"),
  IN_PROGRESS("En curso"),
  COMPLETED("100%"),
}

data class ProjectTypeVisual(
  val accent: Color,
  val container: Color,
  val icon: ImageVector,
)

@Composable
fun projectTypeVisual(type: ProjectType): ProjectTypeVisual {
  val dark = LocalIsDarkTheme.current
  return when (type) {
    ProjectType.POLIPASTO -> ProjectTypeVisual(
      accent = if (dark) HoistAccentDark else HoistAccentLight,
      container = if (dark) HoistBgDark else HoistBgLight,
      icon = Icons.Rounded.PrecisionManufacturing,
    )
    ProjectType.REPARACION -> ProjectTypeVisual(
      accent = if (dark) RepairAccentDark else RepairAccentLight,
      container = if (dark) RepairBgDark else RepairBgLight,
      icon = Icons.Rounded.Build,
    )
    ProjectType.LIMPIEZA -> ProjectTypeVisual(
      accent = if (dark) CleaningAccentDark else CleaningAccentLight,
      container = if (dark) CleaningBgDark else CleaningBgLight,
      icon = Icons.Rounded.CleaningServices,
    )
  }
}

fun formatPercent(value: Double): String {
  val clamped = value.coerceIn(0.0, 100.0)
  val rounded = (clamped * 10.0).roundToInt() / 10.0
  return if (rounded % 1.0 == 0.0) {
    "${rounded.toInt()}%"
  } else {
    "$rounded%"
  }
}
