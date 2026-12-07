package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.Project
import com.example.model.ProjectType
import com.example.ui.formatPercent
import com.example.ui.projectTypeVisual
import com.example.ui.theme.MonoMetricStyle

@Composable
fun CircularProgressGauge(
  percent: Double,
  accentColor: Color,
  modifier: Modifier = Modifier,
  size: Dp = 68.dp,
  strokeWidth: Dp = 7.dp,
) {
  val clamped = (percent / 100.0).toFloat().coerceIn(0f, 1f)
  val animatedSweep by animateFloatAsState(
    targetValue = clamped * 360f,
    animationSpec = spring(stiffness = 280f),
    label = "gauge_sweep",
  )
  val trackColor = MaterialTheme.colorScheme.surfaceVariant

  Box(
    modifier = modifier.size(size),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.size(size)) {
      val strokePx = strokeWidth.toPx()
      val inset = strokePx / 2f
      val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
      drawArc(
        color = trackColor,
        startAngle = -90f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
      )
      if (animatedSweep > 0f) {
        drawArc(
          color = accentColor,
          startAngle = -90f,
          sweepAngle = animatedSweep,
          useCenter = false,
          topLeft = Offset(inset, inset),
          size = arcSize,
          style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
      }
    }
    Text(
      text = formatPercent(percent),
      style = MonoMetricStyle.copy(
        fontSize = if (size >= 68.dp) 15.sp else 12.sp,
        color = MaterialTheme.colorScheme.onSurface,
      ),
    )
  }
}

@Composable
fun LinearProgressBar(
  percent: Double,
  accentColor: Color,
  modifier: Modifier = Modifier,
  height: Dp = 8.dp,
) {
  val animatedFraction by animateFloatAsState(
    targetValue = (percent / 100.0).toFloat().coerceIn(0f, 1f),
    animationSpec = spring(stiffness = 300f),
    label = "linear_progress",
  )
  val trackColor = MaterialTheme.colorScheme.surfaceVariant

  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(height)
      .clip(RoundedCornerShape(percent = 50))
      .background(trackColor),
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth(animatedFraction)
        .height(height)
        .clip(RoundedCornerShape(percent = 50))
        .background(accentColor),
    )
  }
}

@Composable
fun ProjectTypeBadge(
  type: ProjectType,
  modifier: Modifier = Modifier,
) {
  val visual = projectTypeVisual(type)
  Surface(
    modifier = modifier,
    color = visual.container,
    shape = RoundedCornerShape(8.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        imageVector = visual.icon,
        contentDescription = type.shortLabel,
        tint = visual.accent,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text = type.shortLabel.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = visual.accent,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
fun DisciplineSummaryStrip(
  projects: List<Project>,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    ProjectType.entries.forEach { type ->
      val group = projects.filter { it.resolvedType == type }
      val avgPercent = if (group.isEmpty()) 0.0 else group.map { it.progressPercent }.average()
      val visual = projectTypeVisual(type)

      Surface(
        modifier = Modifier.weight(1f),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(
          width = 1.dp,
          color = MaterialTheme.colorScheme.outlineVariant,
        ),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
              imageVector = visual.icon,
              contentDescription = type.shortLabel,
              tint = visual.accent,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = type.shortLabel,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
            )
          }
          Text(
            text = if (group.isEmpty()) "—" else formatPercent(avgPercent),
            style = MonoMetricStyle.copy(
              fontSize = 18.sp,
              color = if (group.isEmpty()) {
                MaterialTheme.colorScheme.onSurfaceVariant
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            ),
          )
          LinearProgressBar(
            percent = if (group.isEmpty()) 0.0 else avgPercent,
            accentColor = visual.accent,
            height = 5.dp,
          )
          Text(
            text = "${group.size} proy.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
