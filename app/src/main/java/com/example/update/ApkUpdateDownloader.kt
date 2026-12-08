package com.example.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface ApkDownloadState {
  data object Idle : ApkDownloadState
  data class Downloading(
    val progress: Float?,
    val downloadedBytes: Long,
    val totalBytes: Long,
  ) : ApkDownloadState {
    val progressPercent: Int?
      get() = progress?.let { (it * 100f).toInt().coerceIn(0, 100) }
  }
  data class Completed(val downloadId: Long) : ApkDownloadState
  data class Failed(val message: String) : ApkDownloadState {
    val reason: String
      get() = message
  }
}

object ApkUpdateDownloader {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _state = MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle)
  val state: StateFlow<ApkDownloadState> = _state.asStateFlow()

  private var pollJob: Job? = null
  private var activeDownloadId: Long = -1L

  fun startDownload(
    context: Context,
    url: String,
    versionName: String,
  ) {
    val cleanUrl = url.trim()
    if (!cleanUrl.startsWith("https://") || cleanUrl.any(Char::isWhitespace)) {
      _state.value = ApkDownloadState.Failed("Enlace de descarga inválido")
      return
    }
    if (_state.value is ApkDownloadState.Downloading && activeDownloadId > 0L) {
      return
    }
    val appCtx = context.applicationContext
    val manager = appCtx.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
    if (manager == null) {
      _state.value = ApkDownloadState.Failed("Gestor de descargas no disponible")
      openInBrowser(context, cleanUrl)
      return
    }

    runCatching {
      val cleanVersion = versionName.trim().ifBlank { "nueva" }
      val request = DownloadManager.Request(Uri.parse(cleanUrl))
        .setTitle("Avance WTG v$cleanVersion")
        .setDescription("Descargando actualización APK")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setMimeType("application/vnd.android.package-archive")
        .setAllowedOverMetered(true)
        .setAllowedOverRoaming(true)

      val downloadId = manager.enqueue(request)
      activeDownloadId = downloadId
      _state.value = ApkDownloadState.Downloading(
        progress = null,
        downloadedBytes = 0L,
        totalBytes = -1L,
      )
      startPolling(manager, downloadId)
    }.onFailure { err ->
      _state.value = ApkDownloadState.Failed(
        err.localizedMessage ?: "No se pudo iniciar la descarga dentro de la app",
      )
    }
  }

  fun reset() {
    pollJob?.cancel()
    pollJob = null
    activeDownloadId = -1L
    _state.value = ApkDownloadState.Idle
  }

  fun openDownloads(context: Context) {
    val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
      Toast.makeText(context, "Abre la app Descargas / Archivos para completar.", Toast.LENGTH_SHORT).show()
    }
  }

  fun openInBrowser(context: Context, url: String) {
    val clean = url.trim()
    if (!clean.startsWith("https://")) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
      Toast.makeText(context, "No se pudo abrir el enlace de descarga", Toast.LENGTH_SHORT).show()
    }
  }

  private fun startPolling(manager: DownloadManager, downloadId: Long) {
    pollJob?.cancel()
    pollJob = scope.launch {
      while (isActive) {
        val query = DownloadManager.Query().setFilterById(downloadId)
        val cursor = runCatching { manager.query(query) }.getOrNull()
        var shouldStop = false
        cursor?.use { c ->
          if (!c.moveToFirst()) {
            _state.value = ApkDownloadState.Failed("Descarga cancelada o no encontrada")
            shouldStop = true
          } else {
            val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val downloadedIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val reasonIdx = c.getColumnIndex(DownloadManager.COLUMN_REASON)

            val status = if (statusIdx >= 0) c.getInt(statusIdx) else DownloadManager.STATUS_RUNNING
            val downloaded = if (downloadedIdx >= 0) c.getLong(downloadedIdx).coerceAtLeast(0L) else 0L
            val total = if (totalIdx >= 0) c.getLong(totalIdx) else -1L
            val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null

            when (status) {
              DownloadManager.STATUS_SUCCESSFUL -> {
                _state.value = ApkDownloadState.Completed(downloadId)
                shouldStop = true
              }
              DownloadManager.STATUS_FAILED -> {
                val reason = if (reasonIdx >= 0) c.getInt(reasonIdx) else -1
                _state.value = ApkDownloadState.Failed("Error al descargar (código $reason)")
                shouldStop = true
              }
              else -> {
                _state.value = ApkDownloadState.Downloading(
                  progress = progress,
                  downloadedBytes = downloaded,
                  totalBytes = total,
                )
              }
            }
          }
        }
        if (shouldStop) {
          activeDownloadId = -1L
          break
        }
        delay(350L)
      }
    }
  }
}

fun formatApkBytesMb(bytes: Long): String {
  if (bytes <= 0L) return "0.0 MB"
  val mb = bytes.toDouble() / (1024.0 * 1024.0)
  return String.format(java.util.Locale.US, "%.1f MB", mb)
}
