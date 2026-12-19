package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlin.math.max

fun decodeSignatureDataUrlToImageBitmap(dataUrl: String): ImageBitmap? {
  if (!dataUrl.startsWith("data:image/png;base64,", ignoreCase = true)) return null
  val b64 = dataUrl.substringAfter("base64,", "").trim()
  if (b64.isEmpty()) return null
  return runCatching {
    val bytes = Base64.decode(b64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
  }.getOrNull()
}

private fun renderSignatureStrokesToPngDataUrl(
  strokes: List<List<Offset>>,
  canvasSize: IntSize,
): String {
  val widthPx = 560
  val heightPx = 200
  val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
  val canvas = android.graphics.Canvas(bmp)
  canvas.drawColor(android.graphics.Color.TRANSPARENT)

  val srcW = max(1, canvasSize.width).toFloat()
  val srcH = max(1, canvasSize.height).toFloat()
  val scaleX = widthPx.toFloat() / srcW
  val scaleY = heightPx.toFloat() / srcH

  val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.parseColor("#0B2545")
    style = Paint.Style.STROKE
    strokeWidth = 6f
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.parseColor("#0B2545")
    style = Paint.Style.FILL
  }

  strokes.forEach { pts ->
    if (pts.isEmpty()) return@forEach
    if (pts.size == 1) {
      canvas.drawCircle(pts[0].x * scaleX, pts[0].y * scaleY, 3.2f, dotPaint)
    } else {
      val path = AndroidPath()
      path.moveTo(pts[0].x * scaleX, pts[0].y * scaleY)
      for (i in 1 until pts.size) {
        val prev = pts[i - 1]
        val cur = pts[i]
        val midX = ((prev.x + cur.x) / 2f) * scaleX
        val midY = ((prev.y + cur.y) / 2f) * scaleY
        path.quadTo(prev.x * scaleX, prev.y * scaleY, midX, midY)
      }
      val last = pts.last()
      path.lineTo(last.x * scaleX, last.y * scaleY)
      canvas.drawPath(path, paint)
    }
  }

  val out = ByteArrayOutputStream()
  bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
  bmp.recycle()
  val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
  return "data:image/png;base64,$b64"
}

@Composable
fun SignaturePadDialog(
  onDismiss: () -> Unit,
  onSaveSignature: (pngDataUrl: String) -> Unit,
  titleText: String = "Firma del trabajador",
  subtitleText: String = "Dibuja tu firma con el dedo dentro del recuadro. Se guardará para insertarla automáticamente sobre \"Firma del trabajador\" en el Excel.",
  confirmButtonText: String = "Guardar firma",
) {
  val strokes = remember { mutableStateListOf<List<Offset>>() }
  var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
  var padSize by remember { mutableStateOf(IntSize(560, 200)) }

  val hasDrawing = strokes.isNotEmpty() || activeStroke.isNotEmpty()

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.Draw,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = titleText,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = subtitleText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
          color = Color.White,
          modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(14.dp))
            .testTag("signature_pad_canvas"),
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
              modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .onSizeChanged { padSize = it }
                .pointerInput(Unit) {
                  detectTapGestures { pos ->
                    strokes.add(listOf(pos))
                  }
                }
                .pointerInput(Unit) {
                  detectDragGestures(
                    onDragStart = { start ->
                      activeStroke = listOf(start)
                    },
                    onDrag = { change, _ ->
                      change.consume()
                      val pos = change.position
                      if (pos.x in 0f..size.width.toFloat() && pos.y in 0f..size.height.toFloat()) {
                        activeStroke = activeStroke + pos
                      }
                    },
                    onDragEnd = {
                      if (activeStroke.isNotEmpty()) {
                        strokes.add(activeStroke)
                        activeStroke = emptyList()
                      }
                    },
                    onDragCancel = {
                      if (activeStroke.isNotEmpty()) {
                        strokes.add(activeStroke)
                        activeStroke = emptyList()
                      }
                    },
                  )
                },
            ) {
              // Subtle baseline guide
              val guideY = size.height * 0.78f
              drawLine(
                color = Color(0xFFCBD5E1),
                start = Offset(24f, guideY),
                end = Offset(size.width - 24f, guideY),
                strokeWidth = 2f,
              )

              val inkColor = Color(0xFF0B2545)
              val strokeStyle = Stroke(
                width = 6f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
              )
              val all = strokes + listOf(activeStroke)
              all.forEach { pts ->
                if (pts.size == 1) {
                  drawCircle(color = inkColor, radius = 3.2f, center = pts[0])
                } else if (pts.size > 1) {
                  val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size) {
                      val prev = pts[i - 1]
                      val cur = pts[i]
                      quadraticTo(prev.x, prev.y, (prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                    }
                    lineTo(pts.last().x, pts.last().y)
                  }
                  drawPath(path = path, color = inkColor, style = strokeStyle)
                }
              }
            }
            if (!hasDrawing) {
              Text(
                text = "Firma aquí",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF94A3B8),
                modifier = Modifier.align(Alignment.Center),
              )
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = {
              if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
            },
            enabled = strokes.isNotEmpty(),
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("signature_undo_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Deshacer")
          }
          OutlinedButton(
            onClick = {
              strokes.clear()
              activeStroke = emptyList()
            },
            enabled = hasDrawing,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("signature_clear_button"),
          ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Limpiar")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val allStrokes = strokes.toList() + if (activeStroke.isNotEmpty()) listOf(activeStroke) else emptyList()
          if (allStrokes.isNotEmpty()) {
            val dataUrl = renderSignatureStrokesToPngDataUrl(allStrokes, padSize)
            onSaveSignature(dataUrl)
          }
        },
        enabled = hasDrawing,
        modifier = Modifier
          .height(48.dp)
          .testTag("signature_save_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(confirmButtonText)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}
