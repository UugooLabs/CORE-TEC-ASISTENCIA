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

  private const val MAX_DIM_PX = 1600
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
      stamped.compress(Bitmap.CompressFormat.JPEG, 90, out)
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
      val maxDim = max(bmp.width, bmp.height)
      if (maxDim > 1280) {
        val ratio = 1280f / maxDim.toFloat()
        targetBmp = Bitmap.createScaledBitmap(
          bmp,
          max(1, (bmp.width * ratio).roundToInt()),
          max(1, (bmp.height * ratio).roundToInt()),
          true,
        )
      }
      for (quality in listOf(80, 68, 54, 42)) {
        val baos = ByteArrayOutputStream()
        targetBmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        if (encoded.length <= maxBase64Chars) return@runCatching encoded
      }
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

  fun stampCorrelativeCornerBadge(source: Bitmap, number: Int): Bitmap {
    val mutable = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
      source
    } else {
      source.copy(Bitmap.Config.ARGB_8888, true)
    }
    val canvas = Canvas(mutable)
    val w = mutable.width.toFloat()
    val h = mutable.height.toFloat()
    val minDim = min(w, h).coerceAtLeast(240f)

    val label = "#$number"
    val textSize = (minDim * 0.072f).coerceIn(32f, 110f)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      this.textSize = textSize
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val textWidth = textPaint.measureText(label)
    val fm = textPaint.fontMetrics
    val textHeight = fm.descent - fm.ascent

    val padX = textSize * 0.55f
    val padY = textSize * 0.30f
    val margin = (minDim * 0.03f).coerceIn(14f, 44f)

    val badgeWidth = textWidth + padX * 2f
    val badgeHeight = textHeight + padY * 2f
    val left = (w - margin - badgeWidth).coerceAtLeast(margin)
    val top = margin
    val right = left + badgeWidth
    val bottom = top + badgeHeight
    val rect = RectF(left, top, right, bottom)
    val radius = badgeHeight * 0.32f

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(95, 0, 0, 0)
      style = Paint.Style.FILL
    }
    val offset = max(3f, textSize * 0.08f)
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
      strokeWidth = max(3f, textSize * 0.075f)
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
          val maxSide = max(info.size.width, info.size.height)
          if (maxSide > MAX_DIM_PX && maxSide > 0) {
            val scale = MAX_DIM_PX.toFloat() / maxSide.toFloat()
            val tw = max(1, (info.size.width * scale).roundToInt())
            val th = max(1, (info.size.height * scale).roundToInt())
            decoder.setTargetSize(tw, th)
          }
        }
      }.getOrNull()
      if (decodedP != null) return decodedP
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
      while (
        (bounds.outWidth / sampleSize) > MAX_DIM_PX ||
        (bounds.outHeight / sampleSize) > MAX_DIM_PX
      ) {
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
      when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        else -> return rawBitmap
      }

      val rotated = Bitmap.createBitmap(
        rawBitmap,
        0,
        0,
        rawBitmap.width,
        rawBitmap.height,
        matrix,
        true,
      )
      if (rotated !== rawBitmap) {
        rawBitmap.recycle()
      }
      rotated
    } finally {
      if (tempCopy.exists()) {
        runCatching { tempCopy.delete() }
      }
    }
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
