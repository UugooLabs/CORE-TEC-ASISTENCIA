package com.example.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.model.CloudExpenseReceiptPhoto
import com.example.model.ExpenseReceiptPhoto
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class StampedReceiptPhotoResult(
  val photo: ExpenseReceiptPhoto,
  val savedToGallery: Boolean,
)

object ExpensePhotoHelper {

  private const val MAX_LONG_EDGE_PX = 1600
  private const val JPEG_QUALITY = 72
  private const val GALLERY_SUBDIR = "AvanceWTG_Rendiciones"
  private const val PERMANENT_PHOTOS_DIR = "expense_photos"

  fun permanentPhotosDir(context: Context): File =
    File(context.filesDir, PERMANENT_PHOTOS_DIR).apply { mkdirs() }

  fun createTempCameraUri(context: Context): Pair<File, Uri> {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val tempFile = File(exportsDir, "cam_capture_${System.currentTimeMillis()}.jpg")
    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      tempFile,
    )
    return tempFile to uri
  }

  fun stampAndSaveReceiptPhoto(
    context: Context,
    sourceUri: Uri,
    itemNumber: Int,
    reportSlug: String = "",
    tempCameraFileToDelete: File? = null,
  ): Result<StampedReceiptPhotoResult> = runCatching {
    val safeNumber = itemNumber.coerceIn(1, 999)
    val decoded = decodeScaledAndOrientedBitmap(context, sourceUri)
      ?: error("No se pudo leer la imagen seleccionada.")

    val stamped = stampCorrelativeCornerBadge(decoded, safeNumber)
    if (stamped !== decoded) {
      decoded.recycle()
    }

    val photosDir = permanentPhotosDir(context)
    val safeSlug = reportSlug
      .trim()
      .lowercase(Locale.ROOT)
      .replace(Regex("[^a-z0-9_-]"), "_")
      .trim('_')
      .take(24)
    val ts = System.currentTimeMillis()
    val fileName = buildString {
      append("Comprobante_N")
      append(safeNumber)
      if (safeSlug.isNotBlank()) {
        append('_')
        append(safeSlug)
      }
      append('_')
      append(ts % 100_000L)
      append(".jpg")
    }
    val storedFile = File(photosDir, fileName)
    FileOutputStream(storedFile).use { out ->
      stamped.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
    }

    val savedToGallery = saveImageFileToGallery(context, storedFile, fileName)
    stamped.recycle()
    if (tempCameraFileToDelete != null && tempCameraFileToDelete.exists()) {
      runCatching { tempCameraFileToDelete.delete() }
    }

    StampedReceiptPhotoResult(
      photo = ExpenseReceiptPhoto(
        itemNumber = safeNumber,
        filePath = storedFile.absolutePath,
        fileName = fileName,
        capturedAtMillis = ts,
      ),
      savedToGallery = savedToGallery,
    )
  }

  fun encodePhotoFileToCloudBase64(
    file: File,
    maxBase64Chars: Int = 650_000,
  ): String? = runCatching {
    if (!file.exists() || file.length() <= 0L) return@runCatching null
    val rawBytes = file.readBytes()
    val direct = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
    if (direct.length <= maxBase64Chars) return@runCatching direct

    val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
    try {
      var targetBmp = bmp
      val longest = max(bmp.width, bmp.height)
      if (longest > MAX_LONG_EDGE_PX) {
        val ratio = MAX_LONG_EDGE_PX.toFloat() / longest.toFloat()
        targetBmp = Bitmap.createScaledBitmap(
          bmp,
          max(1, (bmp.width * ratio).roundToInt()),
          max(1, (bmp.height * ratio).roundToInt()),
          true,
        )
      }
      for (quality in listOf(JPEG_QUALITY, 64, 52, 42)) {
        val baos = ByteArrayOutputStream()
        targetBmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        if (encoded.length <= maxBase64Chars) {
          if (targetBmp !== bmp) targetBmp.recycle()
          return@runCatching encoded
        }
      }
      if (targetBmp !== bmp) targetBmp.recycle()
      null
    } finally {
      bmp.recycle()
    }
  }.getOrNull()

  fun materializeCloudPhotoToFilesDir(
    context: Context,
    cloudPhoto: CloudExpenseReceiptPhoto,
  ): ExpenseReceiptPhoto? = runCatching {
    val cleanId = cloudPhoto.id.trim()
    if (cleanId.isBlank() || cloudPhoto.imageBase64.length < 20) return@runCatching null
    val bytes = Base64.decode(cloudPhoto.imageBase64, Base64.DEFAULT)
    if (bytes.isEmpty()) return@runCatching null
    val photosDir = permanentPhotosDir(context)
    val safeName = cloudPhoto.fileName
      .trim()
      .replace(Regex("[^A-Za-z0-9._-]"), "_")
      .ifBlank { "Comprobante_N${cloudPhoto.itemNumber}.jpg" }
      .take(120)
    val targetName = if (safeName.endsWith(".jpg", ignoreCase = true) || safeName.endsWith(".jpeg", ignoreCase = true)) {
      safeName
    } else {
      "$safeName.jpg"
    }
    val targetFile = File(photosDir, "${cleanId.take(24)}_$targetName")
    if (!targetFile.exists() || targetFile.length() == 0L) {
      FileOutputStream(targetFile).use { out ->
        out.write(bytes)
      }
    }
    ExpenseReceiptPhoto(
      id = cleanId,
      itemNumber = cloudPhoto.itemNumber.coerceIn(1, 999),
      filePath = targetFile.absolutePath,
      fileName = cloudPhoto.fileName.ifBlank { targetName },
      capturedAtMillis = cloudPhoto.capturedAtMillis,
    )
  }.getOrNull()

  fun encodeProofUriToDataUrl(
    context: Context,
    sourceUri: Uri,
    maxLongEdge: Int = 1000,
    maxChars: Int = 350_000,
  ): Result<String> = runCatching {
    val decoded = decodeScaledAndOrientedBitmap(context, sourceUri)
      ?: error("No se pudo leer la imagen del comprobante.")
    try {
      var candidateEdge = maxLongEdge.coerceIn(480, 1400)
      for (attempt in 0 until 4) {
        val longest = max(decoded.width, decoded.height).coerceAtLeast(1)
        val scaled = if (longest > candidateEdge) {
          val ratio = candidateEdge.toFloat() / longest.toFloat()
          Bitmap.createScaledBitmap(
            decoded,
            max(1, (decoded.width * ratio).roundToInt()),
            max(1, (decoded.height * ratio).roundToInt()),
            true,
          )
        } else {
          decoded
        }
        try {
          for (q in listOf(72, 62, 50)) {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, q, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            val dataUrl = "data:image/jpeg;base64,$b64"
            if (dataUrl.length <= maxChars || (attempt == 3 && q == 50)) {
              return@runCatching dataUrl
            }
          }
        } finally {
          if (scaled !== decoded) scaled.recycle()
        }
        candidateEdge = (candidateEdge * 0.78f).roundToInt().coerceAtLeast(360)
      }
      error("No se pudo comprimir el comprobante por debajo del límite de Firestore.")
    } finally {
      decoded.recycle()
    }
  }

  fun decodeDataUrlImageBytes(dataUrl: String?): ByteArray? {
    val raw = dataUrl?.trim().orEmpty()
    if (!raw.startsWith("data:image/", ignoreCase = true)) return null
    val b64 = raw.substringAfter("base64,", "").trim()
    if (b64.isEmpty()) return null
    return runCatching { Base64.decode(b64, Base64.DEFAULT) }
      .getOrNull()
      ?.takeIf { it.size > 16 }
  }

  fun stampCorrelativeCornerBadge(source: Bitmap, number: Int): Bitmap {
    val safeNumber = number.coerceIn(1, 999)
    val mutable = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
      source
    } else {
      source.copy(Bitmap.Config.ARGB_8888, true) ?: Bitmap.createBitmap(
        max(1, source.width),
        max(1, source.height),
        Bitmap.Config.ARGB_8888,
      ).also { fallback ->
        Canvas(fallback).drawBitmap(source, 0f, 0f, null)
      }
    }
    val canvas = Canvas(mutable)
    val w = mutable.width.toFloat().coerceAtLeast(1f)
    val h = mutable.height.toFloat().coerceAtLeast(1f)
    val minDim = min(w, h)

    val label = "#$safeNumber"
    var textSize = (minDim * 0.082f).coerceIn(16f, 104f)
    textSize = min(textSize, max(14f, h * 0.28f))
    textSize = min(textSize, max(14f, w * 0.22f))

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      this.textSize = textSize
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    var textWidth = textPaint.measureText(label)
    var fm = textPaint.fontMetrics
    var textHeight = fm.descent - fm.ascent
    var padX = textSize * 0.52f
    var padY = textSize * 0.28f
    val rawMargin = (minDim * 0.03f).coerceIn(8f, 40f)
    val margin = min(rawMargin, min(w * 0.06f, h * 0.08f))

    var badgeWidth = textWidth + padX * 2f
    if (badgeWidth + margin * 2f > w * 0.45f && textSize > 14f) {
      val shrink = (w * 0.42f) / badgeWidth.coerceAtLeast(1f)
      textSize = (textSize * shrink).coerceAtLeast(12f)
      textPaint.textSize = textSize
      textWidth = textPaint.measureText(label)
      fm = textPaint.fontMetrics
      textHeight = fm.descent - fm.ascent
      padX = textSize * 0.52f
      padY = textSize * 0.28f
      badgeWidth = textWidth + padX * 2f
    }
    val badgeHeight = textHeight + padY * 2f

    val left = (w - margin - badgeWidth).coerceAtLeast(margin)
    val top = min(margin, (h - badgeHeight - 4f).coerceAtLeast(4f))
    val right = (left + badgeWidth).coerceAtMost(w - 2f)
    val bottom = (top + badgeHeight).coerceAtMost(h - 2f)
    val rect = RectF(left, top, right, bottom)
    val radius = (badgeHeight * 0.32f).coerceAtMost(min(rect.width(), rect.height()) / 2f)

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(95, 0, 0, 0)
      style = Paint.Style.FILL
    }
    val offset = max(2f, textSize * 0.08f)
    canvas.drawRoundRect(
      RectF(left + offset, top + offset, right + offset, bottom + offset),
      radius,
      radius,
      shadowPaint,
    )

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(27, 54, 93) // #1B365D matching Rendición navy header
      style = Paint.Style.FILL
    }
    canvas.drawRoundRect(rect, radius, radius, bgPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      style = Paint.Style.STROKE
      strokeWidth = max(2f, textSize * 0.075f)
    }
    canvas.drawRoundRect(rect, radius, radius, borderPaint)

    val baselineY = top + padY - fm.ascent
    canvas.drawText(label, left + padX, baselineY, textPaint)
    return mutable
  }

  private fun decodeScaledAndOrientedBitmap(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver

    // Primary path (API 28+): ImageDecoder handles HEIC/HEIF/WebP/JPEG/PNG and EXIF rotation in a single read
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val decodedP = runCatching {
        val source = ImageDecoder.createSource(resolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          decoder.isMutableRequired = true
          val srcW = info.size.width
          val srcH = info.size.height
          if (srcW > 0 && srcH > 0) {
            val longest = max(srcW, srcH)
            if (longest > MAX_LONG_EDGE_PX) {
              val scale = MAX_LONG_EDGE_PX.toFloat() / longest.toFloat()
              decoder.setTargetSize(
                max(1, (srcW * scale).roundToInt()),
                max(1, (srcH * scale).roundToInt()),
              )
            }
          }
        }
      }.getOrNull()
      if (decodedP != null) return scaleBitmapToMaxBounds(decodedP)
    }

    // Fallback path: copy stream ONCE to a temp file so single-use Photo Picker / FileProvider URIs never fail
    val tempCopy = File(
      File(context.cacheDir, "exports").apply { mkdirs() },
      "decode_tmp_${System.currentTimeMillis()}",
    )
    return try {
      val copied = runCatching {
        resolver.openInputStream(uri)?.use { input ->
          FileOutputStream(tempCopy).use { out ->
            input.copyTo(out)
          }
          true
        } ?: false
      }.getOrElse { false }
      if (!copied || !tempCopy.exists() || tempCopy.length() <= 0L) return null

      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(tempCopy.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

      var sampleSize = 1
      while (max(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_LONG_EDGE_PX * 2) {
        sampleSize *= 2
      }

      val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize.coerceAtLeast(1)
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val rawBitmap = BitmapFactory.decodeFile(tempCopy.absolutePath, decodeOpts) ?: return null

      val orientation = runCatching {
        ExifInterface(tempCopy.absolutePath).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
      }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

      val matrix = Matrix()
      val needsTransform = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> {
          matrix.postRotate(90f); true
        }
        ExifInterface.ORIENTATION_ROTATE_180 -> {
          matrix.postRotate(180f); true
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> {
          matrix.postRotate(270f); true
        }
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> {
          matrix.preScale(-1f, 1f); true
        }
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
          matrix.preScale(1f, -1f); true
        }
        else -> false
      }

      val oriented = if (needsTransform) {
        Bitmap.createBitmap(
          rawBitmap,
          0,
          0,
          rawBitmap.width,
          rawBitmap.height,
          matrix,
          true,
        ).also {
          if (it !== rawBitmap) rawBitmap.recycle()
        }
      } else {
        rawBitmap
      }
      scaleBitmapToMaxBounds(oriented)
    } finally {
      if (tempCopy.exists()) {
        runCatching { tempCopy.delete() }
      }
    }
  }

  private fun scaleBitmapToMaxBounds(bitmap: Bitmap): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return bitmap
    val longest = max(w, h)
    if (longest <= MAX_LONG_EDGE_PX) return bitmap
    val scale = MAX_LONG_EDGE_PX.toFloat() / longest.toFloat()
    val targetW = max(1, (w * scale).roundToInt())
    val targetH = max(1, (h * scale).roundToInt())
    val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    if (scaled !== bitmap) bitmap.recycle()
    return scaled
  }

  private fun saveImageFileToGallery(
    context: Context,
    storedFile: File,
    fileName: String,
  ): Boolean = runCatching {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(
          MediaStore.Images.Media.RELATIVE_PATH,
          "${Environment.DIRECTORY_PICTURES}/$GALLERY_SUBDIR",
        )
        put(MediaStore.Images.Media.IS_PENDING, 1)
      }
      val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: return@runCatching false
      resolver.openOutputStream(uri)?.use { out ->
        storedFile.inputStream().use { input -> input.copyTo(out) }
      }
      values.clear()
      values.put(MediaStore.Images.Media.IS_PENDING, 0)
      resolver.update(uri, values, null, null)
      true
    } else {
      @Suppress("DEPRECATION")
      val picturesRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
      val targetDir = File(picturesRoot, GALLERY_SUBDIR).apply { mkdirs() }
      val targetFile = File(targetDir, fileName)
      storedFile.copyTo(targetFile, overwrite = true)
      MediaScannerConnection.scanFile(
        context,
        arrayOf(targetFile.absolutePath),
        arrayOf("image/jpeg"),
        null,
      )
      true
    }
  }.getOrElse { false }

  fun existingPhotoFiles(photos: List<ExpenseReceiptPhoto>): List<File> =
    photos
      .sortedWith(compareBy<ExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis })
      .mapNotNull { photo ->
        val path = photo.filePath.trim()
        if (path.isBlank()) null else File(path).takeIf { it.exists() && it.length() > 0L }
      }
}
