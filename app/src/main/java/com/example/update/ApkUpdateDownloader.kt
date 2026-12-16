package com.example.update

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

data class InstalledAppPackageInfo(
  val versionCode: Int,
  val versionName: String,
  val lastUpdateTimeMillis: Long,
)

fun readInstalledAppPackageInfo(context: Context): InstalledAppPackageInfo {
  val fallback = InstalledAppPackageInfo(
    versionCode = BuildConfig.VERSION_CODE,
    versionName = BuildConfig.VERSION_NAME,
    lastUpdateTimeMillis = 0L,
  )
  return runCatching {
    val pm = context.packageManager
    val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
    } else {
      @Suppress("DEPRECATION")
      pm.getPackageInfo(context.packageName, 0)
    }
    InstalledAppPackageInfo(
      versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo).toInt(),
      versionName = pkgInfo.versionName?.trim()?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME,
      lastUpdateTimeMillis = pkgInfo.lastUpdateTime,
    )
  }.getOrDefault(fallback)
}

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
  data class Completed(
    val file: File,
    val downloadsUri: Uri? = null,
    val versionName: String = "",
    val releaseKey: String = "",
    val archiveVersionCode: Int? = null,
    val archiveVersionName: String = "",
    val packageMismatch: Boolean = false,
  ) : ApkDownloadState
  data class Failed(val message: String) : ApkDownloadState {
    val reason: String
      get() = message
  }
}

object ApkUpdateDownloader {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _state = MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle)
  val state: StateFlow<ApkDownloadState> = _state.asStateFlow()

  private var downloadJob: Job? = null

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .followRedirects(true)
      .followSslRedirects(true)
      .connectTimeout(30, TimeUnit.SECONDS)
      .readTimeout(120, TimeUnit.SECONDS)
      .writeTimeout(60, TimeUnit.SECONDS)
      .build()
  }

  /**
   * Normalizes common GitHub / Dropbox / Google Drive sharing URLs so direct binary download works
   * reliably inside OkHttp without HTML wrapper pages when possible.
   */
  fun normalizeDirectDownloadUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true)) return trimmed
    return when {
      // github.com/owner/repo/blob/ref/path.apk -> github.com/owner/repo/raw/ref/path.apk
      trimmed.contains("github.com/", ignoreCase = true) && trimmed.contains("/blob/", ignoreCase = true) -> {
        trimmed.replaceFirst("/blob/", "/raw/")
      }
      // dropbox.com/...dl=0 -> dl=1
      trimmed.contains("dropbox.com/", ignoreCase = true) && trimmed.contains("dl=0", ignoreCase = true) -> {
        trimmed.replace("dl=0", "dl=1", ignoreCase = true)
      }
      // drive.google.com/file/d/<ID>/view... -> drive.google.com/uc?export=download&id=<ID>
      trimmed.contains("drive.google.com/file/d/", ignoreCase = true) -> {
        val after = trimmed.substringAfter("drive.google.com/file/d/")
        val fileId = after.substringBefore("/").substringBefore("?").trim()
        if (fileId.isNotBlank()) "https://drive.google.com/uc?export=download&id=$fileId" else trimmed
      }
      else -> trimmed
    }
  }

  fun startDownload(
    context: Context,
    url: String,
    versionName: String,
    releaseKey: String = "",
  ) {
    val cleanUrl = normalizeDirectDownloadUrl(url)
    if (!cleanUrl.startsWith("https://") || cleanUrl.any(Char::isWhitespace)) {
      _state.value = ApkDownloadState.Failed("Enlace de descarga inválido")
      return
    }
    if (_state.value is ApkDownloadState.Downloading && downloadJob?.isActive == true) {
      return
    }

    val appCtx = context.applicationContext
    val safeVer = versionName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "nueva" }
    val updatesDir = File(appCtx.cacheDir, "updates").apply { mkdirs() }
    val fileName = "Avance_WTG_v$safeVer.apk"
    val partFile = File(updatesDir, "$fileName.part")
    val destFile = File(updatesDir, fileName)

    downloadJob?.cancel()
    _state.value = ApkDownloadState.Downloading(
      progress = null,
      downloadedBytes = 0L,
      totalBytes = -1L,
    )

    downloadJob = scope.launch {
      try {
        // Clean older cached APKs to avoid filling cache
        updatesDir.listFiles()?.forEach { old ->
          if (old.name != partFile.name && old.name != destFile.name) {
            runCatching { old.delete() }
          }
        }
        if (partFile.exists()) runCatching { partFile.delete() }
        if (destFile.exists()) runCatching { destFile.delete() }

        val request = Request.Builder()
          .url(cleanUrl)
          .cacheControl(CacheControl.FORCE_NETWORK)
          .header("Cache-Control", "no-cache, no-store")
          .header("Pragma", "no-cache")
          .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AvanceWTG-Updater")
          .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
          .get()
          .build()

        client.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            throw IllegalStateException("El servidor respondió HTTP ${response.code}.")
          }
          val body = response.body ?: throw IllegalStateException("El servidor devolvió una respuesta vacía.")
          val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
          if (contentType.contains("text/html")) {
            throw IllegalStateException("El enlace devolvió una página web en vez del APK directo.")
          }

          val totalBytes = body.contentLength()
          val stream = body.byteStream()
          val buffer = ByteArray(32 * 1024)
          var downloadedBytes = 0L
          var headerChecked = false
          var lastEmitAt = 0L

          FileOutputStream(partFile).use { out ->
            while (isActive) {
              val read = stream.read(buffer)
              if (read == -1) break
              if (read == 0) continue

              if (!headerChecked) {
                headerChecked = true
                // Standard APK files are ZIP archives starting with 'P''K' (0x50, 0x4B)
                if (read < 2 || buffer[0] != 0x50.toByte() || buffer[1] != 0x4B.toByte()) {
                  throw IllegalStateException("El archivo descargado no es un paquete APK válido.")
                }
              }

              out.write(buffer, 0, read)
              downloadedBytes += read

              val now = System.currentTimeMillis()
              if (now - lastEmitAt >= 120L) {
                lastEmitAt = now
                val progress = if (totalBytes > 0L) {
                  (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                  null
                }
                _state.value = ApkDownloadState.Downloading(
                  progress = progress,
                  downloadedBytes = downloadedBytes,
                  totalBytes = totalBytes,
                )
              }
            }
            out.flush()
          }

          if (!isActive) {
            runCatching { partFile.delete() }
            return@launch
          }
          if (downloadedBytes < 1024L) {
            runCatching { partFile.delete() }
            throw IllegalStateException("La descarga quedó incompleta ($downloadedBytes bytes).")
          }
          if (totalBytes > 0L && downloadedBytes < totalBytes) {
            runCatching { partFile.delete() }
            throw IllegalStateException("Descarga interrumpida antes de completarse.")
          }

          if (!partFile.renameTo(destFile)) {
            partFile.copyTo(destFile, overwrite = true)
            runCatching { partFile.delete() }
          }

          val archiveInfo = runCatching {
            val pm = appCtx.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              pm.getPackageArchiveInfo(destFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
            } else {
              @Suppress("DEPRECATION")
              pm.getPackageArchiveInfo(destFile.absolutePath, 0)
            }
          }.getOrNull()
          val archiveVersionCode = archiveInfo?.let { PackageInfoCompat.getLongVersionCode(it).toInt() }
          val archiveVersionName = archiveInfo?.versionName?.trim().orEmpty()
          val packageMismatch = archiveInfo != null && archiveInfo.packageName != appCtx.packageName

          val downloadsUri = runCatching {
            copyApkSilentlyToDownloads(appCtx, destFile, fileName)
          }.getOrNull()

          _state.value = ApkDownloadState.Completed(
            file = destFile,
            downloadsUri = downloadsUri,
            versionName = safeVer,
            releaseKey = releaseKey,
            archiveVersionCode = archiveVersionCode,
            archiveVersionName = archiveVersionName,
            packageMismatch = packageMismatch,
          )

          if (!packageMismatch) {
            withContext(Dispatchers.Main) {
              installApk(appCtx, destFile)
            }
          }
        }
      } catch (ce: CancellationException) {
        runCatching { partFile.delete() }
        throw ce
      } catch (e: Exception) {
        runCatching { partFile.delete() }
        _state.value = ApkDownloadState.Failed(
          e.localizedMessage ?: "No se pudo completar la descarga dentro de la app",
        )
      }
    }
  }

  /**
   * Copies the completed APK silently into the system Downloads collection on Android 10+ (API 29+)
   * without showing a folder picker or requesting legacy storage permissions.
   */
  private fun copyApkSilentlyToDownloads(
    context: Context,
    sourceFile: File,
    fileName: String,
  ): Uri? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val resolver = context.contentResolver
    val values = ContentValues().apply {
      put(MediaStore.Downloads.DISPLAY_NAME, fileName)
      put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
      put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
      put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
    return try {
      resolver.openOutputStream(itemUri)?.use { out ->
        sourceFile.inputStream().use { input ->
          input.copyTo(out)
        }
      } ?: run {
        resolver.delete(itemUri, null, null)
        return null
      }
      val finalizeValues = ContentValues().apply {
        put(MediaStore.Downloads.IS_PENDING, 0)
      }
      resolver.update(itemUri, finalizeValues, null, null)
      itemUri
    } catch (_: Exception) {
      runCatching { resolver.delete(itemUri, null, null) }
      null
    }
  }

  fun installApk(context: Context, file: File): Boolean {
    if (!file.exists()) {
      Toast.makeText(context, "Archivo APK no encontrado. Descárgalo nuevamente.", Toast.LENGTH_SHORT).show()
      return false
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      !context.packageManager.canRequestPackageInstalls()
    ) {
      Toast.makeText(
        context,
        "Activa 'Instalar apps desconocidas' para Avance WTG y luego toca Instalar.",
        Toast.LENGTH_LONG,
      ).show()
      val settingsIntent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
      ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      runCatching { context.startActivity(settingsIntent) }
      return false
    }

    return runCatching {
      val apkUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
      )
      val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(installIntent)
      true
    }.onFailure {
      Toast.makeText(context, "No se pudo abrir el instalador automáticamente.", Toast.LENGTH_SHORT).show()
    }.getOrDefault(false)
  }

  fun reset() {
    downloadJob?.cancel()
    downloadJob = null
    _state.value = ApkDownloadState.Idle
  }

  fun clearCachedUpdates(context: Context) {
    runCatching {
      val updatesDir = File(context.applicationContext.cacheDir, "updates")
      if (updatesDir.exists()) {
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
      }
    }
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
}

fun formatApkBytesMb(bytes: Long): String {
  if (bytes <= 0L) return "0.0 MB"
  val mb = bytes.toDouble() / (1024.0 * 1024.0)
  return String.format(Locale.US, "%.1f MB", mb)
}
