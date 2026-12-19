package com.example.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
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
import androidx.core.content.FileProvider
import com.example.model.ExpenseReceiptPhoto
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class StampedReceiptPhotoResult(
  val photo: ExpenseReceiptPhoto,
  val savedToGallery: Boolean,
)

object ExpensePhotoHelper {

  private const val MAX_DIM_PX = 1600
  private const val GALLERY_SUBDIR = "AvanceWTG_Rendiciones"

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

    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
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
    val cacheFile = File(exportsDir, fileName)
    FileOutputStream(cacheFile).use { out ->
      stamped.compress(Bitmap.CompressFormat.JPEG, 90, out)
    }

    val savedToGallery = saveImageFileToGallery(context, cacheFile, fileName)
    stamped.recycle()
    if (tempCameraFileToDelete != null && tempCameraFileToDelete.exists()) {
      runCatching { tempCameraFileToDelete.delete() }
    }

    StampedReceiptPhotoResult(
      photo = ExpenseReceiptPhoto(
        itemNumber = safeNumber,
        filePath = cacheFile.absolutePath,
        fileName = fileName,
        capturedAtMillis = ts,
      ),
      savedToGallery = savedToGallery,
    )
  }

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
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, bounds)
    } ?: return null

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
    val rawBitmap = resolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, decodeOpts)
    } ?: return null

    val orientation = runCatching {
      resolver.openInputStream(uri)?.use { stream ->
        ExifInterface(stream).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
      }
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
    return rotated
  }

  private fun saveImageFileToGallery(
    context: Context,
    cacheFile: File,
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
        cacheFile.inputStream().use { input -> input.copyTo(out) }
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
      cacheFile.copyTo(targetFile, overwrite = true)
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
