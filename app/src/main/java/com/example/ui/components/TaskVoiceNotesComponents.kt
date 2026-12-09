package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.model.ProjectTask
import com.example.model.TaskVoiceNote
import com.example.ui.theme.MonoMetricStyle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private const val MAX_VOICE_NOTE_SECONDS = 90L
private const val MAX_VOICE_NOTE_BASE64_LENGTH = 680_000

internal fun formatVoiceNoteDuration(durationMs: Long): String {
  val totalSec = (durationMs.coerceAtLeast(0L) / 1000L)
  val mins = totalSec / 60L
  val secs = totalSec % 60L
  return String.format(Locale.US, "%d:%02d", mins, secs)
}

internal fun formatVoiceNoteTimestamp(createdAtMillis: Long): String {
  if (createdAtMillis <= 0L) return "Reciente"
  return runCatching {
    SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(createdAtMillis))
  }.getOrDefault("Reciente")
}

private fun fileExtensionForAudioMime(mimeType: String): String {
  val lower = mimeType.lowercase(Locale.ROOT)
  return when {
    lower.contains("webm") -> "webm"
    lower.contains("ogg") -> "ogg"
    lower.contains("aac") -> "aac"
    else -> "m4a"
  }
}

@Stable
class VoiceNoteAudioController(
  private val context: Context,
  private val onSaveRecordedNote: (task: ProjectTask, mimeType: String, base64: String, durationMs: Long) -> Unit,
  private val onFeedback: (String) -> Unit,
  private val requestMicPermission: (ProjectTask) -> Unit,
) {
  var recordingTask by mutableStateOf<ProjectTask?>(null)
    private set
  var recordingElapsedSec by mutableLongStateOf(0L)
    internal set
  var playingNoteId by mutableStateOf<String?>(null)
    private set

  private var mediaRecorder: MediaRecorder? = null
  private var recordingFile: File? = null
  private var recordingStartedAtMillis: Long = 0L

  private var mediaPlayer: MediaPlayer? = null
  private var playbackTempFile: File? = null

  fun onRecordRequested(task: ProjectTask) {
    if (recordingTask?.id == task.id) {
      stopAndSaveRecording()
      return
    }
    if (recordingTask != null) {
      onFeedback("Termina o cancela la grabación activa primero.")
      return
    }
    val granted = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED
    if (granted) {
      startRecordingWithPermission(task)
    } else {
      requestMicPermission(task)
    }
  }

  fun startRecordingWithPermission(task: ProjectTask) {
    stopPlayback()
    releaseRecorderOnly()
    runCatching {
      val outFile = File(context.cacheDir, "hoist_vn_${System.currentTimeMillis()}.m4a")
      val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
      } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
      }
      recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
      recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
      recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      recorder.setAudioSamplingRate(16000)
      recorder.setAudioEncodingBitRate(24000)
      recorder.setAudioChannels(1)
      recorder.setMaxDuration(90_000)
      recorder.setOutputFile(outFile.absolutePath)
      recorder.prepare()
      recorder.start()
      mediaRecorder = recorder
      recordingFile = outFile
      recordingStartedAtMillis = System.currentTimeMillis()
      recordingElapsedSec = 0L
      recordingTask = task
    }.onFailure { err ->
      releaseRecorderOnly()
      recordingTask = null
      onFeedback("No se pudo iniciar la grabación: ${err.localizedMessage ?: "micrófono no disponible"}")
    }
  }

  fun stopAndSaveRecording() {
    val task = recordingTask ?: return
    val file = recordingFile
    val recorder = mediaRecorder
    val elapsedMs = (System.currentTimeMillis() - recordingStartedAtMillis).coerceAtLeast(500L)
    mediaRecorder = null
    recordingFile = null
    recordingTask = null
    recordingElapsedSec = 0L

    runCatching {
      recorder?.stop()
    }
    runCatching {
      recorder?.release()
    }

    if (file == null || !file.exists() || file.length() < 64L) {
      file?.delete()
      onFeedback("La grabación fue demasiado corta o vacía.")
      return
    }

    runCatching {
      val bytes = file.readBytes()
      file.delete()
      val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
      if (base64.length > MAX_VOICE_NOTE_BASE64_LENGTH) {
        onFeedback("La nota de voz supera el tamaño máximo permitido (intenta un audio más corto).")
      } else if (base64.length < 16) {
        onFeedback("No se pudo codificar la nota de voz.")
      } else {
        onSaveRecordedNote(task, "audio/mp4", base64, elapsedMs)
      }
    }.onFailure { err ->
      file.delete()
      onFeedback("Error procesando audio: ${err.localizedMessage ?: "desconocido"}")
    }
  }

  fun cancelRecording() {
    val file = recordingFile
    val recorder = mediaRecorder
    mediaRecorder = null
    recordingFile = null
    recordingTask = null
    recordingElapsedSec = 0L
    runCatching { recorder?.stop() }
    runCatching { recorder?.release() }
    file?.delete()
  }

  fun togglePlay(note: TaskVoiceNote) {
    if (playingNoteId == note.id) {
      stopPlayback()
      return
    }
    stopPlayback()
    if (note.audioBase64.isBlank()) {
      onFeedback("Audio vacío o no disponible.")
      return
    }
    runCatching {
      val bytes = Base64.decode(note.audioBase64, Base64.DEFAULT)
      val ext = fileExtensionForAudioMime(note.mimeType)
      val temp = File(context.cacheDir, "play_vn_${note.id}.$ext")
      temp.writeBytes(bytes)
      val player = MediaPlayer()
      player.setDataSource(temp.absolutePath)
      player.setOnCompletionListener {
        stopPlayback()
      }
      player.setOnErrorListener { _, _, _ ->
        stopPlayback()
        onFeedback("No se pudo reproducir esta nota de voz en este dispositivo.")
        true
      }
      player.prepare()
      player.start()
      mediaPlayer = player
      playbackTempFile = temp
      playingNoteId = note.id
    }.onFailure { err ->
      stopPlayback()
      onFeedback("No se pudo reproducir el audio: ${err.localizedMessage ?: "formato incompatible"}")
    }
  }

  fun stopPlayback() {
    playingNoteId = null
    runCatching { mediaPlayer?.stop() }
    runCatching { mediaPlayer?.release() }
    mediaPlayer = null
    playbackTempFile?.delete()
    playbackTempFile = null
  }

  private fun releaseRecorderOnly() {
    runCatching { mediaRecorder?.release() }
    mediaRecorder = null
    recordingFile?.delete()
    recordingFile = null
  }

  fun releaseAll() {
    cancelRecording()
    stopPlayback()
  }
}

@Composable
fun rememberVoiceNoteAudioController(
  onSaveRecordedNote: (task: ProjectTask, mimeType: String, base64: String, durationMs: Long) -> Unit,
  onFeedback: (String) -> Unit,
): VoiceNoteAudioController {
  val context = LocalContext.current.applicationContext
  var pendingTaskForPermission by remember { mutableStateOf<ProjectTask?>(null) }

  var controllerRef by remember { mutableStateOf<VoiceNoteAudioController?>(null) }

  val micPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    val targetTask = pendingTaskForPermission
    pendingTaskForPermission = null
    if (granted && targetTask != null) {
      controllerRef?.startRecordingWithPermission(targetTask)
    } else if (!granted) {
      onFeedback("Permiso de micrófono denegado. Actívalo para grabar notas de voz.")
    }
  }

  val controller = remember(context) {
    VoiceNoteAudioController(
      context = context,
      onSaveRecordedNote = onSaveRecordedNote,
      onFeedback = onFeedback,
      requestMicPermission = { task ->
        pendingTaskForPermission = task
        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
      },
    )
  }
  controllerRef = controller

  val activeTaskId = controller.recordingTask?.id
  LaunchedEffect(activeTaskId) {
    if (activeTaskId == null) return@LaunchedEffect
    var secs = 0L
    while (controller.recordingTask?.id == activeTaskId) {
      delay(1000L)
      secs += 1L
      controller.recordingElapsedSec = secs
      if (secs >= MAX_VOICE_NOTE_SECONDS) {
        controller.stopAndSaveRecording()
        break
      }
    }
  }

  DisposableEffect(controller) {
    onDispose {
      controller.releaseAll()
    }
  }

  return controller
}

@Composable
fun HoistVoiceNotesSection(
  task: ProjectTask,
  voiceNotes: List<TaskVoiceNote>,
  canEdit: Boolean,
  currentUserEmail: String,
  canModerateNotes: Boolean,
  playingNoteId: String?,
  isRecordingThisTask: Boolean,
  recordingElapsedSec: Long,
  isSaving: Boolean,
  accentColor: Color,
  onToggleRecord: () -> Unit,
  onCancelRecord: () -> Unit,
  onTogglePlay: (TaskVoiceNote) -> Unit,
  onRequestDeleteNote: (TaskVoiceNote) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!canEdit && voiceNotes.isEmpty()) return

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .testTag("hoist_voice_notes_${task.id}"),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(
      width = 1.dp,
      color = if (isRecordingThisTask) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = "Notas de voz",
            tint = if (isRecordingThisTask) MaterialTheme.colorScheme.error else accentColor,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = if (voiceNotes.isEmpty()) "Notas de voz" else "Notas de voz (${voiceNotes.size})",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        if (canEdit) {
          if (isRecordingThisTask) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Grabando ${formatVoiceNoteDuration(recordingElapsedSec * 1000L)}",
                style = MonoMetricStyle.copy(
                  fontSize = 11.5.sp,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.error,
                ),
              )
              Button(
                onClick = onToggleRecord,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                  .height(34.dp)
                  .testTag("hoist_voice_stop_btn_${task.id}"),
                shape = RoundedCornerShape(8.dp),
              ) {
                Icon(Icons.Rounded.Stop, contentDescription = "Detener y guardar", modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Guardar", fontSize = 11.5.sp)
              }
              IconButton(
                onClick = onCancelRecord,
                modifier = Modifier
                  .size(34.dp)
                  .testTag("hoist_voice_cancel_btn_${task.id}"),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancelar grabación", modifier = Modifier.size(16.dp))
              }
            }
          } else {
            FilledTonalButton(
              onClick = onToggleRecord,
              enabled = !isSaving,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
              modifier = Modifier
                .height(34.dp)
                .testTag("hoist_voice_record_btn_${task.id}"),
              shape = RoundedCornerShape(8.dp),
            ) {
              Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(15.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Grabar voz", fontSize = 11.5.sp)
            }
          }
        }
      }

      if (voiceNotes.isEmpty() && !isRecordingThisTask) {
        Text(
          text = "Graba un audio corto visible para todo el personal asignado al proyecto.",
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      voiceNotes.forEach { note ->
        val isPlaying = playingNoteId == note.id
        val canDeleteThis = canModerateNotes || note.authorEmail.equals(currentUserEmail, ignoreCase = true)
        Surface(
          color = if (isPlaying) accentColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, if (isPlaying) accentColor else MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("hoist_voice_note_item_${note.id}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            IconButton(
              onClick = { onTogglePlay(note) },
              modifier = Modifier
                .size(48.dp)
                .testTag("hoist_voice_play_btn_${note.id}"),
            ) {
              Icon(
                imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Detener audio" else "Reproducir nota de voz",
                tint = if (isPlaying) accentColor else MaterialTheme.colorScheme.primary,
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                if (isPlaying) {
                  Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(14.dp),
                  )
                }
                Text(
                  text = note.authorName.ifBlank { note.authorEmail.substringBefore("@").ifBlank { "Técnico" } },
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(
                text = "${formatVoiceNoteDuration(note.durationMs)} · ${formatVoiceNoteTimestamp(note.createdAtMillis)}",
                style = MonoMetricStyle.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
            if (canDeleteThis) {
              IconButton(
                onClick = { onRequestDeleteNote(note) },
                modifier = Modifier
                  .size(48.dp)
                  .testTag("hoist_voice_delete_btn_${note.id}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.DeleteOutline,
                  contentDescription = "Eliminar nota de voz",
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}
