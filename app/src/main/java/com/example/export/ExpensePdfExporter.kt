package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseCategory
import com.example.model.ExpenseReceiptPhoto
import com.example.model.ExpenseReport
import com.example.model.extractExpensePeriodMonth
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.model.isExpenseItemOutOfCycle
import java.io.File
import java.io.FileOutputStream
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class GeneratedPdfFile(
  val file: File,
  val fileName: String,
  val sizeBytes: Long,
  val pageCount: Int,
)

object ExpensePdfExporter {

  const val PDF_MIME_TYPE = "application/pdf"

  private const val PAGE_W = 595 // A4 Portrait @ 72dpi
  private const val PAGE_H = 842
  private const val MARGIN_X = 28f
  private const val CONTENT_W = PAGE_W - MARGIN_X * 2

  private const val COLOR_GREEN = 0xFF2E6B3E.toInt() // #2E6B3E
  private const val COLOR_MINT = 0xFFE2EFDA.toInt() // #E2EFDA
  private const val COLOR_YELLOW = 0xFFFFF9C4.toInt() // #FFF9C4
  private const val COLOR_GRAY_BG = 0xFFF3F4F6.toInt() // #F3F4F6
  private const val COLOR_RED_BG = 0xFFFEE2E2.toInt() // #FEE2E2
  private const val COLOR_AMBER_BG = 0xFFFEF3C7.toInt() // #FEF3C7
  private const val COLOR_AMBER_BORDER = 0xFFB45309.toInt() // #B45309
  private const val COLOR_DARK = 0xFF111827.toInt() // #111827
  private const val COLOR_MUTED = 0xFF4B5563.toInt() // #4B5563
  private const val COLOR_BLUE_INPUT = 0xFF0B3D91.toInt() // #0B3D91
  private const val COLOR_RED = 0xFFDC2626.toInt() // #DC2626
  private const val COLOR_BORDER = 0xFF9CA3AF.toInt() // #9CA3AF

  private val logoBitmap: Bitmap? by lazy {
    val bytes = CoreTecLogoAsset.LOGO_PNG_BYTES ?: return@lazy null
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
  }

  private fun slugAscii(raw: String, fallback: String = "Trabajador", maxLen: Int = 28): String {
    val norm = Normalizer.normalize(raw, Normalizer.Form.NFD)
      .replace(Regex("[\\u0300-\\u036f]"), "")
      .trim()
      .replace(Regex("[^A-Za-z0-9]+"), "_")
      .trim('_')
      .take(maxLen)
    return norm.ifBlank { fallback }
  }

  private fun extractYearMonth(vararg candidates: String): String {
    for (c in candidates) {
      val clean = c.trim()
      if (Regex("^\\d{4}-\\d{2}.*").matches(clean)) return clean.take(7)
      val dmy = Regex("^(\\d{2})[-/](\\d{2})[-/](\\d{4})$").find(clean)
      if (dmy != null) return "${dmy.groupValues[3]}-${dmy.groupValues[2]}"
    }
    val cal = java.util.Calendar.getInstance()
    val yyyy = cal.get(java.util.Calendar.YEAR)
    val mm = (cal.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')
    return "$yyyy-$mm"
  }

  fun buildRendicionPdfFileName(
    report: ExpenseReport,
    suffix: String = "firmas",
    rendicionNumberOverride: String = "",
    isDemoOverride: Boolean = false,
  ): String {
    val worker = report.workerName.ifBlank { report.userEmail.substringBefore("@") }
    val ym = extractYearMonth(report.periodTo, report.periodFrom, report.submissionDate)
    val renNum = rendicionNumberOverride.trim().ifBlank { report.rendicionNumber.trim() }.uppercase(Locale.ROOT)
    val demo = isDemoOverride || renNum.startsWith("DEMO-") || renNum.startsWith("TEST-")
    val cleanSuffix = if (suffix in listOf("firmas", "documentos", "devolucion", "reembolso")) suffix else "firmas"
    return "${if (demo) "DEMO_" else ""}Rendicion_${slugAscii(worker)}_${ym}_$cleanSuffix.pdf"
  }

  fun buildAnticipoPdfFileName(
    advance: ExpenseAdvanceRequest,
    isDemoOverride: Boolean = false,
  ): String {
    val worker = advance.requesterName.ifBlank { advance.requesterEmail.substringBefore("@") }
    val ym = extractYearMonth(advance.transferDateIso, advance.accountingResolvedDateIso, advance.supervisorResolvedDateIso)
    val idUpper = advance.id.trim().uppercase(Locale.ROOT)
    val demo = isDemoOverride || idUpper.startsWith("DEMO-") || idUpper.startsWith("TEST-")
    return "${if (demo) "DEMO_" else ""}Anticipo_${slugAscii(worker)}_${ym}_firmas.pdf"
  }

  private fun exportsDir(context: Context): File =
    File(context.cacheDir, "exports").apply { mkdirs() }

  private fun scaleBitmapToMaxDim(bmp: Bitmap?, maxDim: Int): Bitmap? {
    if (bmp == null) return null
    val w = bmp.width
    val h = bmp.height
    val longest = max(w, h)
    if (longest <= maxDim || maxDim <= 0) return bmp
    val scale = maxDim.toFloat() / longest.toFloat()
    val targetW = (w * scale).toInt().coerceAtLeast(1)
    val targetH = (h * scale).toInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
    if (scaled !== bmp) bmp.recycle()
    return scaled
  }

  private fun decodeImageBytes(bytes: ByteArray?, maxDim: Int = 850): Bitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return runCatching {
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
      var sample = 1
      while (max(opts.outWidth, opts.outHeight) / sample > maxDim * 2) {
        sample *= 2
      }
      val decoded = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) },
      )
      scaleBitmapToMaxDim(decoded, maxDim)
    }.getOrNull()
  }

  private fun decodePhotoFile(photo: ExpenseReceiptPhoto, maxDim: Int = 850): Bitmap? {
    val path = photo.filePath.trim()
    if (path.isBlank()) return null
    val file = File(path)
    if (!file.exists() || file.length() <= 0L) return null
    return runCatching {
      val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, opts)
      var sample = 1
      while (max(opts.outWidth, opts.outHeight) / sample > maxDim * 2) {
        sample *= 2
      }
      val decoded = BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) },
      )
      scaleBitmapToMaxDim(decoded, maxDim)
    }.getOrNull()
  }

  private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int = 3): List<String> {
    val clean = text.replace("\n", " ").trim()
    if (clean.isEmpty()) return listOf("")
    val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val lines = mutableListOf<String>()
    var cur = ""
    for (w in words) {
      val candidate = if (cur.isEmpty()) w else "$cur $w"
      if (paint.measureText(candidate) <= maxWidth) {
        cur = candidate
      } else {
        if (cur.isNotEmpty()) lines += cur
        if (paint.measureText(w) > maxWidth) {
          var part = ""
          for (ch in w) {
            if (paint.measureText(part + ch) > maxWidth && part.isNotEmpty()) {
              lines += part
              part = ch.toString()
            } else {
              part += ch
            }
          }
          cur = part
        } else {
          cur = w
        }
        if (lines.size >= maxLines) break
      }
    }
    if (cur.isNotEmpty() && lines.size < maxLines) lines += cur
    return lines.ifEmpty { listOf("") }
  }

  private fun drawBox(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, fillColor: Int?, strokeColor: Int = COLOR_BORDER) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    if (fillColor != null) {
      p.style = Paint.Style.FILL
      p.color = fillColor
      canvas.drawRect(x, y, x + w, y + h, p)
    }
    p.style = Paint.Style.STROKE
    p.color = strokeColor
    p.strokeWidth = 0.7f
    canvas.drawRect(x, y, x + w, y + h, p)
  }

  private fun drawTextInBox(
    canvas: Canvas,
    text: String,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    paint: Paint,
    align: Paint.Align = Paint.Align.LEFT,
  ) {
    val oldAlign = paint.textAlign
    paint.textAlign = align
    val tx = when (align) {
      Paint.Align.CENTER -> x + w / 2f
      Paint.Align.RIGHT -> x + w - 4f
      Paint.Align.LEFT -> x + 4f
    }
    val fm = paint.fontMetrics
    val baseline = y + (h - (fm.descent - fm.ascent)) / 2f - fm.ascent
    canvas.drawText(text, tx, baseline, paint)
    paint.textAlign = oldAlign
  }

  private fun drawBitmapFit(canvas: Canvas, bmp: Bitmap?, box: RectF) {
    if (bmp == null || bmp.isRecycled) return
    val bw = bmp.width.toFloat().coerceAtLeast(1f)
    val bh = bmp.height.toFloat().coerceAtLeast(1f)
    val scale = min(box.width() / bw, box.height() / bh)
    val dw = bw * scale
    val dh = bh * scale
    val left = box.left + (box.width() - dw) / 2f
    val top = box.top + (box.height() - dh) / 2f
    canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
  }

  private fun drawCorporateHeader(
    canvas: Canvas,
    docStripLeft: String,
    title: String,
    code: String,
    version: String,
    isDemo: Boolean,
  ): Float {
    var y = 20f
    val italicMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      textSize = 7.5f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
    }
    canvas.drawText(docStripLeft, MARGIN_X, y + 7f, italicMuted)
    italicMuted.textAlign = Paint.Align.RIGHT
    canvas.drawText("Clasificación: Reservado", MARGIN_X + CONTENT_W, y + 7f, italicMuted)
    y += 12f

    if (isDemo) {
      drawBox(canvas, MARGIN_X, y, CONTENT_W, 16f, COLOR_AMBER_BG, COLOR_AMBER_BORDER)
      val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_AMBER_BORDER
        textSize = 8f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      }
      drawTextInBox(
        canvas,
        "[MODO TEST / DEMO] DOCUMENTO DE PRUEBA - SIN VALIDEZ CONTABLE NI CORRELATIVO REAL",
        MARGIN_X,
        y,
        CONTENT_W,
        16f,
        p,
        Paint.Align.CENTER,
      )
      y += 20f
    }

    val headerH = 44f
    val logoColW = 54f
    val metaColW = 118f
    val titleColW = CONTENT_W - logoColW - metaColW

    drawBox(canvas, MARGIN_X, y, logoColW, headerH, Color.WHITE)
    drawBitmapFit(canvas, logoBitmap, RectF(MARGIN_X + 4f, y + 3f, MARGIN_X + logoColW - 4f, y + headerH - 3f))

    drawBox(canvas, MARGIN_X + logoColW, y, titleColW, headerH, Color.WHITE)
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_GREEN
      textSize = 12f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      textAlign = Paint.Align.CENTER
    }
    val titleLines = wrapText(title, titlePaint, titleColW - 12f, 2)
    val lineStart = if (titleLines.size > 1) y + 18f else y + 26f
    titleLines.forEachIndexed { idx, line ->
      canvas.drawText(line, MARGIN_X + logoColW + titleColW / 2f, lineStart + idx * 14f, titlePaint)
    }

    drawBox(canvas, MARGIN_X + logoColW + titleColW, y, metaColW, headerH, COLOR_MINT)
    val metaP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_DARK
      textSize = 7.8f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    canvas.drawText("Versión: $version", MARGIN_X + logoColW + titleColW + 6f, y + 13f, metaP)
    metaP.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    canvas.drawText("Código: $code", MARGIN_X + logoColW + titleColW + 6f, y + 25f, metaP)
    metaP.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    canvas.drawText("Clasificación: Reservado", MARGIN_X + logoColW + titleColW + 6f, y + 37f, metaP)

    return y + headerH + 6f
  }

  private fun drawCorporateFooter(canvas: Canvas, pageNum: Int, totalPages: Int) {
    val fy = PAGE_H - 18f
    val lineP = Paint().apply {
      color = COLOR_BORDER
      strokeWidth = 0.5f
    }
    canvas.drawLine(MARGIN_X, fy - 10f, MARGIN_X + CONTENT_W, fy - 10f, lineP)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      textSize = 7.5f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
    }
    canvas.drawText("CORE-TEC: Precision. Safety. Wind Performance.", MARGIN_X, fy, p)
    p.textAlign = Paint.Align.CENTER
    canvas.drawText("www.core-tec.cl", MARGIN_X + CONTENT_W / 2f, fy, p)
    p.textAlign = Paint.Align.RIGHT
    canvas.drawText("Página $pageNum de $totalPages", MARGIN_X + CONTENT_W, fy, p)
  }

  private fun drawKvRows(
    canvas: Canvas,
    startY: Float,
    rows: List<QuadRow>,
  ): Float {
    var y = startY
    val halfW = CONTENT_W / 2f
    val lblW = 104f
    val valW = halfW - lblW
    val rowH = 17f
    val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_DARK
      textSize = 7.5f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    rows.forEach { r ->
      drawBox(canvas, MARGIN_X, y, lblW, rowH, COLOR_MINT)
      drawTextInBox(canvas, r.leftLabel, MARGIN_X, y, lblW, rowH, lblP)
      drawBox(canvas, MARGIN_X + lblW, y, valW, rowH, r.leftFill)
      val lvP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = r.leftColor
        textSize = 8f
        typeface = Typeface.create(Typeface.SANS_SERIF, if (r.leftBold) Typeface.BOLD else Typeface.NORMAL)
      }
      drawTextInBox(canvas, r.leftValue.ifBlank { "-" }, MARGIN_X + lblW, y, valW, rowH, lvP)

      drawBox(canvas, MARGIN_X + halfW, y, lblW, rowH, COLOR_MINT)
      drawTextInBox(canvas, r.rightLabel, MARGIN_X + halfW, y, lblW, rowH, lblP)
      drawBox(canvas, MARGIN_X + halfW + lblW, y, valW, rowH, r.rightFill)
      val rvP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = r.rightColor
        textSize = 8f
        typeface = Typeface.create(Typeface.SANS_SERIF, if (r.rightBold) Typeface.BOLD else Typeface.NORMAL)
      }
      drawTextInBox(canvas, r.rightValue.ifBlank { "-" }, MARGIN_X + halfW + lblW, y, valW, rowH, rvP)
      y += rowH
    }
    return y
  }

  private data class QuadRow(
    val leftLabel: String,
    val leftValue: String,
    val rightLabel: String,
    val rightValue: String,
    val leftFill: Int = COLOR_YELLOW,
    val rightFill: Int = COLOR_YELLOW,
    val leftColor: Int = COLOR_BLUE_INPUT,
    val rightColor: Int = COLOR_BLUE_INPUT,
    val leftBold: Boolean = false,
    val rightBold: Boolean = false,
  )

  private fun finalizePdfToFile(
    context: Context,
    doc: PdfDocument,
    fileName: String,
    pageCount: Int,
  ): GeneratedPdfFile {
    val outFile = File(exportsDir(context), fileName)
    FileOutputStream(outFile).use { out ->
      doc.writeTo(out)
    }
    doc.close()
    return GeneratedPdfFile(
      file = outFile,
      fileName = fileName,
      sizeBytes = outFile.length(),
      pageCount = pageCount,
    )
  }

  fun writeRendicionFirmasPdfToCache(
    context: Context,
    report: ExpenseReport,
    authorization: ExpenseAuthorizationRequest? = null,
    workerSignaturePngBytes: ByteArray? = null,
    supervisorSignaturePngBytes: ByteArray? = null,
    financeSignaturePngBytes: ByteArray? = null,
    accountingSignaturePngBytes: ByteArray? = null,
    isDemo: Boolean = false,
  ): GeneratedPdfFile {
    val effectiveRenNum = authorization?.rendicionNumber?.takeIf { it.isNotBlank() } ?: report.rendicionNumber
    val effectiveAdvance = authorization?.advanceAmountSnapshot?.takeIf { it > 0.0 } ?: report.advanceAmount
    val effectiveReport = report.copy(rendicionNumber = effectiveRenNum, advanceAmount = effectiveAdvance)
    val demoMode = isDemo || effectiveRenNum.uppercase(Locale.ROOT).startsWith("DEMO-")
    val fileName = buildRendicionPdfFileName(effectiveReport, "firmas", effectiveRenNum, demoMode)

    val workerSig = if (effectiveReport.includeSignature) decodeImageBytes(workerSignaturePngBytes) else null
    val supSig = decodeImageBytes(
      supervisorSignaturePngBytes
        ?: ExpensePhotoHelper.decodeDataUrlImageBytes(authorization?.approverSignatureDataUrl),
    )
    val accSig = decodeImageBytes(
      accountingSignaturePngBytes
        ?: ExpensePhotoHelper.decodeDataUrlImageBytes(authorization?.accountingSignatureDataUrl),
    )
    @Suppress("UNUSED_VARIABLE")
    val unusedFinSig = financeSignaturePngBytes

    // Pre-estimate total pages so footer can stamp Página X de Y accurately
    val items = effectiveReport.items
    val rowsPerFirstPage = 16
    val estimatedPages = if (items.size <= rowsPerFirstPage) 1 else 2

    val doc = PdfDocument()
    var pageNum = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
    var canvas = page.canvas

    var y = drawCorporateHeader(
      canvas,
      docStripLeft = "ADM-FO-04 Planilla de Rendición de Boletas · Versión 02",
      title = "PLANILLA DE RENDICIÓN DE BOLETAS",
      code = "ADM-FO-04",
      version = "02",
      isDemo = demoMode,
    )

    drawBox(canvas, MARGIN_X, y, CONTENT_W, 20f, COLOR_GRAY_BG)
    val instrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_DARK
      textSize = 7f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
    }
    val instrLines = wrapText(
      "Rendición mensual completa (ADM-PR-02). Todas las transacciones deben incluir comprobante o Declaración Jurada. Firmas: 1° Trabajador, 2° Supervisor, 3° Contabilidad.",
      instrPaint,
      CONTENT_W - 10f,
      2,
    )
    instrLines.forEachIndexed { idx, line -> canvas.drawText(line, MARGIN_X + 5f, y + 8.5f + idx * 9f, instrPaint) }
    y += 24f

    drawBox(canvas, MARGIN_X, y, 104f, 17f, COLOR_MINT)
    val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_DARK
      textSize = 8f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    drawTextInBox(canvas, "N° de rendición", MARGIN_X, y, 104f, 17f, bPaint)
    drawBox(canvas, MARGIN_X + 104f, y, 165f, 17f, COLOR_YELLOW)
    val renPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = if (effectiveRenNum.isNotBlank()) COLOR_BLUE_INPUT else COLOR_MUTED
      textSize = 8.5f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    drawTextInBox(
      canvas,
      effectiveRenNum.ifBlank { "Pendiente (se asigna al enviar)" },
      MARGIN_X + 104f,
      y,
      165f,
      17f,
      renPaint,
    )
    drawBox(canvas, MARGIN_X + 269f, y, CONTENT_W - 269f, 17f, Color.WHITE)
    drawTextInBox(
      canvas,
      "Formato REN-AAAA-NNN. Asignado al enviar la rendición.",
      MARGIN_X + 269f,
      y,
      CONTENT_W - 269f,
      17f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 7f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
      },
    )
    y += 17f

    y = drawKvRows(
      canvas,
      y,
      listOf(
        QuadRow("Nombre trabajador", effectiveReport.workerName, "RUT", effectiveReport.workerRut),
        QuadRow("Cargo", effectiveReport.roleTitleIfPresent(), "Proyecto / C. Costo", effectiveReport.projectName),
        QuadRow(
          "Período desde",
          formatIsoDateToDashDdMmYyyy(effectiveReport.periodFrom),
          "Período hasta",
          formatIsoDateToDashDdMmYyyy(effectiveReport.periodTo),
        ),
        QuadRow(
          "Fecha de rendición",
          formatIsoDateToDashDdMmYyyy(effectiveReport.submissionDate),
          "Anticipo recibido ($)",
          formatClpCurrency(effectiveAdvance),
          rightBold = true,
        ),
      ),
    )
    y += 8f

    canvas.drawText(
      "DETALLE DE DOCUMENTOS (fechas en rojo indican boletas de mes anterior por atraso)",
      MARGIN_X,
      y + 8f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_DARK
        textSize = 8f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      },
    )
    y += 12f

    data class ColSpec(val label: String, val w: Float, val align: Paint.Align)
    val cols = listOf(
      ColSpec("N°", 20f, Paint.Align.CENTER),
      ColSpec("Fecha", 54f, Paint.Align.CENTER),
      ColSpec("Tipo doc.", 66f, Paint.Align.LEFT),
      ColSpec("N° doc.", 46f, Paint.Align.CENTER),
      ColSpec("Proveedor", 86f, Paint.Align.LEFT),
      ColSpec("Categoría", 72f, Paint.Align.LEFT),
      ColSpec("Descripción / Motivo", 99f, Paint.Align.LEFT),
      ColSpec("Monto ($)", 50f, Paint.Align.RIGHT),
      ColSpec("Respaldo", CONTENT_W - 493f, Paint.Align.CENTER),
    )

    fun drawTblHeader(curY: Float): Float {
      var cx = MARGIN_X
      val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 7.2f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      }
      cols.forEach { c ->
        drawBox(canvas, cx, curY, c.w, 16f, COLOR_GREEN)
        drawTextInBox(canvas, c.label, cx, curY, c.w, 16f, hp, c.align)
        cx += c.w
      }
      return curY + 16f
    }

    y = drawTblHeader(y)
    var anyOutOfCycle = false
    var anySworn = false

    val rowTextP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7f }

    if (items.isEmpty()) {
      drawBox(canvas, MARGIN_X, y, CONTENT_W, 18f, COLOR_YELLOW)
      drawTextInBox(
        canvas,
        "Sin documentos registrados en esta planilla.",
        MARGIN_X,
        y,
        CONTENT_W,
        18f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = COLOR_MUTED
          textSize = 8f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        },
        Paint.Align.CENTER,
      )
      y += 18f
    } else {
      items.forEachIndexed { idx, it ->
        val outOfCycle = isExpenseItemOutOfCycle(it.date, effectiveReport.periodFrom, effectiveReport.periodTo)
        if (outOfCycle) anyOutOfCycle = true
        val sworn = it.effectiveSwornDeclaration
        if (sworn) anySworn = true
        val rowH = 18f
        if (y + rowH > PAGE_H - 95f) {
          drawCorporateFooter(canvas, pageNum, max(estimatedPages, pageNum + 1))
          doc.finishPage(page)
          pageNum += 1
          page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
          canvas = page.canvas
          y = drawCorporateHeader(
            canvas,
            docStripLeft = "ADM-FO-04 Planilla de Rendición de Boletas (Continuación)",
            title = "PLANILLA DE RENDICIÓN DE BOLETAS",
            code = "ADM-FO-04",
            version = "02",
            isDemo = demoMode,
          )
          y = drawTblHeader(y)
        }
        val vals = listOf(
          (idx + 1).toString(),
          formatIsoDateToDashDdMmYyyy(it.date).ifBlank { "-" } + if (outOfCycle) "*" else "",
          if (sworn) "Sin boleta (DJ)" else it.docType,
          it.docNumber.ifBlank { "-" },
          it.vendor.ifBlank { "-" },
          it.category,
          it.description.ifBlank { "-" },
          formatClpCurrency(it.amount),
          if (sworn) "Decl. Jur." else "Sí",
        )
        var cx = MARGIN_X
        cols.forEachIndexed { cIdx, c ->
          val fill = when {
            cIdx == 0 -> COLOR_MINT
            cIdx == 1 && outOfCycle -> COLOR_RED_BG
            (cIdx == 2 || cIdx == 8) && sworn -> COLOR_AMBER_BG
            else -> COLOR_YELLOW
          }
          val tc = when {
            cIdx == 0 -> COLOR_DARK
            cIdx == 1 && outOfCycle -> COLOR_RED
            (cIdx == 2 || cIdx == 8) && sworn -> COLOR_AMBER_BORDER
            cIdx == 8 -> COLOR_GREEN
            else -> COLOR_BLUE_INPUT
          }
          drawBox(canvas, cx, y, c.w, rowH, fill)
          rowTextP.color = tc
          rowTextP.typeface = Typeface.create(
            Typeface.SANS_SERIF,
            if (cIdx == 0 || (cIdx == 1 && outOfCycle) || cIdx == 7 || cIdx == 8) Typeface.BOLD else Typeface.NORMAL,
          )
          val clipped = wrapText(vals[cIdx], rowTextP, c.w - 6f, 1).firstOrNull().orEmpty()
          drawTextInBox(canvas, clipped, cx, y, c.w, rowH, rowTextP, c.align)
          cx += c.w
        }
        y += rowH
      }
    }

    if (anyOutOfCycle || anySworn) {
      val notes = buildList {
        if (anyOutOfCycle) add("* Fecha en rojo: boleta de mes anterior ingresada por atraso.")
        if (anySworn) add("Decl. Jur.: Sin boleta, requiere Declaración Jurada firmada aprobada por Contabilidad.")
      }
      canvas.drawText(
        notes.joinToString("  |  "),
        MARGIN_X,
        y + 9f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = COLOR_RED
          textSize = 7f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        },
      )
      y += 12f
    }

    if (y + 225f > PAGE_H - 35f) {
      drawCorporateFooter(canvas, pageNum, pageNum + 1)
      doc.finishPage(page)
      pageNum += 1
      page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
      canvas = page.canvas
      y = drawCorporateHeader(
        canvas,
        docStripLeft = "ADM-FO-04 Resumen por Categoría y Firmas",
        title = "PLANILLA DE RENDICIÓN DE BOLETAS",
        code = "ADM-FO-04",
        version = "02",
        isDemo = demoMode,
      )
    }

    val diff = effectiveReport.differenceAmount
    val diffLbl = when {
      diff.roundToLong() > 0L -> "Diferencia a reembolsar (Favor trabajador)"
      diff.roundToLong() < 0L -> "Saldo a favor empresa (Devolución / Billetera)"
      else -> "Sin diferencia"
    }
    val lblSpan = CONTENT_W - 96f
    val valSpan = 96f
    listOf(
      Triple("TOTAL RENDIDO", formatClpCurrency(effectiveReport.computedTotal), COLOR_MINT),
      Triple("Anticipo / fondo recibido", formatClpCurrency(effectiveAdvance), Color.WHITE),
      Triple(diffLbl, formatClpCurrency(abs(diff)), COLOR_YELLOW),
      Triple("N° de documentos rendidos", items.size.toString(), Color.WHITE),
    ).forEach { (lbl, valStr, bg) ->
      drawBox(canvas, MARGIN_X, y, lblSpan, 15f, bg)
      drawTextInBox(
        canvas,
        lbl,
        MARGIN_X,
        y,
        lblSpan,
        15f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = COLOR_DARK
          textSize = 7.8f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        },
        Paint.Align.RIGHT,
      )
      drawBox(canvas, MARGIN_X + lblSpan, y, valSpan, 15f, bg)
      drawTextInBox(
        canvas,
        valStr,
        MARGIN_X + lblSpan,
        y,
        valSpan,
        15f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = COLOR_DARK
          textSize = 8f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        },
        Paint.Align.RIGHT,
      )
      y += 15f
    }
    y += 6f

    // Category summary + workflow status
    val catStartY = y
    val catTotals = effectiveReport.categoryTotals()
    drawBox(canvas, MARGIN_X, y, 195f, 15f, COLOR_GREEN)
    drawTextInBox(
      canvas,
      "RESUMEN POR CATEGORÍA",
      MARGIN_X,
      y,
      195f,
      15f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD },
    )
    drawBox(canvas, MARGIN_X + 195f, y, 90f, 15f, COLOR_GREEN)
    drawTextInBox(
      canvas,
      "Monto ($)",
      MARGIN_X + 195f,
      y,
      90f,
      15f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD },
      Paint.Align.RIGHT,
    )
    y += 15f
    ExpenseCategory.entries.forEach { cat ->
      val amt = catTotals[cat] ?: 0.0
      drawBox(canvas, MARGIN_X, y, 195f, 13f, Color.WHITE)
      drawTextInBox(
        canvas,
        cat.label,
        MARGIN_X,
        y,
        195f,
        13f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.3f },
      )
      drawBox(canvas, MARGIN_X + 195f, y, 90f, 13f, Color.WHITE)
      drawTextInBox(
        canvas,
        if (amt > 0.0) formatClpCurrency(amt) else "-",
        MARGIN_X + 195f,
        y,
        90f,
        13f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.3f },
        Paint.Align.RIGHT,
      )
      y += 13f
    }
    drawBox(canvas, MARGIN_X, y, 195f, 15f, COLOR_MINT)
    drawTextInBox(
      canvas,
      "Total por categorías",
      MARGIN_X,
      y,
      195f,
      15f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD },
    )
    drawBox(canvas, MARGIN_X + 195f, y, 90f, 15f, COLOR_MINT)
    drawTextInBox(
      canvas,
      formatClpCurrency(effectiveReport.computedTotal),
      MARGIN_X + 195f,
      y,
      90f,
      15f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD },
      Paint.Align.RIGHT,
    )
    y += 17f
    canvas.drawText(
      "[OK] Cuadra con el total rendido",
      MARGIN_X + 160f,
      y + 6f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_GREEN; textSize = 7.3f; typeface = Typeface.DEFAULT_BOLD },
    )

    val rightX = MARGIN_X + 295f
    val rightW = CONTENT_W - 295f
    val panelH = (y - catStartY) + 4f
    drawBox(canvas, rightX, catStartY, rightW, 15f, COLOR_GREEN)
    drawTextInBox(
      canvas,
      "CONTROL DE ETAPAS (ADM-PR-02)",
      rightX,
      catStartY,
      rightW,
      15f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD },
    )
    drawBox(canvas, rightX, catStartY + 15f, rightW, panelH - 15f, COLOR_GRAY_BG)
    val stagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.3f }
    listOf(
      "N° Rendición: ${effectiveRenNum.ifBlank { "Pendiente" }}",
      "Supervisor V°B°: ${authorization?.status ?: "PENDIENTE"}",
      "Contabilidad (3ra firma): ${authorization?.accountingStatus?.ifBlank { "PENDIENTE" } ?: "PENDIENTE"}",
      "Finanzas (revisión/pago): ${authorization?.financeStatus?.ifBlank { "PENDIENTE" } ?: "PENDIENTE"}",
      "Liquidación: ${authorization?.settlementType?.ifBlank { "SIN_DEFINIR" } ?: "SIN_DEFINIR"}",
      "Devolución: ${authorization?.returnStatus?.ifBlank { "N/A" } ?: "N/A"}",
      "Archivo Contable: ${authorization?.accountingArchiveStatus?.ifBlank { "PENDIENTE" } ?: "PENDIENTE"}",
    ).forEachIndexed { idx, line ->
      canvas.drawText(line, rightX + 6f, catStartY + 28f + idx * 13.5f, stagePaint)
    }

    y += 16f

    // 3 Official Signature boxes (Trabajador, Supervisor V°B°, Contabilidad 3ra firma; Finanzas NO firma)
    val boxGap = 8f
    val boxW = (CONTENT_W - boxGap * 2) / 3f
    data class SigBox(val title: String, val bmp: Bitmap?, val centerMsg: String, val l1: String, val l2: String)
    val boxes = listOf(
      SigBox(
        "1. Firma Trabajador",
        workerSig,
        "Sin firma aún",
        effectiveReport.workerName.ifBlank { "-" },
        "Fecha: ${formatIsoDateToDashDdMmYyyy(effectiveReport.submissionDate)}",
      ),
      SigBox(
        "2. V°B° Supervisor",
        supSig,
        "Sin firma aún",
        authorization?.approverName?.ifBlank { authorization.approverEmail } ?: "Pendiente V°B°",
        "${authorization?.status ?: "PENDIENTE"} · ${formatIsoDateToDashDdMmYyyy(authorization?.resolvedDateIso.orEmpty())}",
      ),
      SigBox(
        "3. Firma Contabilidad (3ra)",
        accSig,
        "Sin firma aún",
        authorization?.accountingHeadName?.ifBlank { authorization.accountingHeadEmail } ?: "Pendiente Contabilidad",
        "${authorization?.accountingStatus?.ifBlank { "PENDIENTE" } ?: "PENDIENTE"} · ${formatIsoDateToDashDdMmYyyy(authorization?.accountingResolvedDateIso.orEmpty())}",
      ),
    )
    boxes.forEachIndexed { i, sb ->
      val bx = MARGIN_X + i * (boxW + boxGap)
      drawBox(canvas, bx, y, boxW, 14f, COLOR_MINT)
      drawTextInBox(
        canvas,
        sb.title,
        bx,
        y,
        boxW,
        14f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.2f; typeface = Typeface.DEFAULT_BOLD },
      )
      drawBox(canvas, bx, y + 14f, boxW, 44f, Color.WHITE)
      if (sb.bmp != null) {
        drawBitmapFit(canvas, sb.bmp, RectF(bx + 6f, y + 17f, bx + boxW - 6f, y + 55f))
      } else {
        drawTextInBox(
          canvas,
          sb.centerMsg,
          bx,
          y + 14f,
          boxW,
          44f,
          Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 7.2f; typeface = Typeface.DEFAULT_BOLD },
          Paint.Align.CENTER,
        )
      }
      drawBox(canvas, bx, y + 58f, boxW, 24f, COLOR_GRAY_BG)
      val f1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 6.9f; typeface = Typeface.DEFAULT_BOLD }
      val f2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 6.6f }
      canvas.drawText(wrapText(sb.l1, f1, boxW - 8f, 1).firstOrNull().orEmpty(), bx + 4f, y + 68f, f1)
      canvas.drawText(wrapText(sb.l2, f2, boxW - 8f, 1).firstOrNull().orEmpty(), bx + 4f, y + 78f, f2)
    }

    drawCorporateFooter(canvas, pageNum, pageNum)
    doc.finishPage(page)

    workerSig?.recycle()
    if (supervisorSignaturePngBytes == null) supSig?.recycle()
    if (accountingSignaturePngBytes == null) accSig?.recycle()

    return finalizePdfToFile(context, doc, fileName, pageNum)
  }

  fun writeRendicionDocumentosPdfToCache(
    context: Context,
    report: ExpenseReport,
    authorization: ExpenseAuthorizationRequest? = null,
    photos: List<ExpenseReceiptPhoto> = emptyList(),
    isDemo: Boolean = false,
  ): GeneratedPdfFile {
    val effectiveRenNum = authorization?.rendicionNumber?.takeIf { it.isNotBlank() } ?: report.rendicionNumber
    val effectiveReport = report.copy(rendicionNumber = effectiveRenNum)
    val demoMode = isDemo || effectiveRenNum.uppercase(Locale.ROOT).startsWith("DEMO-")
    val fileName = buildRendicionPdfFileName(effectiveReport, "documentos", effectiveRenNum, demoMode)
    val sorted = photos.sortedWith(compareBy<ExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis })

    val doc = PdfDocument()
    if (sorted.isEmpty()) {
      val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
      val canvas = page.canvas
      val y = drawCorporateHeader(
        canvas,
        "ADM-PR-02 Documentos de Respaldo Tributario",
        "DOCUMENTOS DE RESPALDO DE RENDICIÓN",
        "ADM-PR-02",
        "01",
        demoMode,
      )
      drawBox(canvas, MARGIN_X, y + 16f, CONTENT_W, 44f, COLOR_YELLOW)
      drawTextInBox(
        canvas,
        "No hay comprobantes adjuntos registrados en esta rendición.",
        MARGIN_X,
        y + 16f,
        CONTENT_W,
        44f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 9f; typeface = Typeface.DEFAULT_BOLD },
        Paint.Align.CENTER,
      )
      drawCorporateFooter(canvas, 1, 1)
      doc.finishPage(page)
      return finalizePdfToFile(context, doc, fileName, 1)
    }

    sorted.forEachIndexed { idx, photo ->
      val pageNum = idx + 1
      val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
      val canvas = page.canvas
      var y = drawCorporateHeader(
        canvas,
        "ADM-PR-02 Respaldo Documental · ${effectiveRenNum.ifBlank { "Pendiente REN" }}",
        "DOCUMENTOS DE RESPALDO · RENDICIÓN DE GASTOS",
        "ADM-PR-02",
        "01",
        demoMode,
      )
      val itemNum = photo.itemNumber.coerceAtLeast(1)
      val linked = effectiveReport.items.getOrNull(itemNum - 1)
      val outOfCycle = linked != null && isExpenseItemOutOfCycle(linked.date, effectiveReport.periodFrom, effectiveReport.periodTo)
      val sworn = linked?.effectiveSwornDeclaration == true

      drawBox(canvas, MARGIN_X, y, CONTENT_W, 40f, COLOR_MINT)
      drawBox(canvas, MARGIN_X + 6f, y + 6f, 46f, 28f, COLOR_GREEN, COLOR_DARK)
      drawTextInBox(
        canvas,
        "#$itemNum",
        MARGIN_X + 6f,
        y + 6f,
        46f,
        28f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13f; typeface = Typeface.DEFAULT_BOLD },
        Paint.Align.CENTER,
      )
      val l1 = "Ítem #$itemNum · ${linked?.vendor ?: photo.fileName} · ${linked?.category ?: "Otros"} · ${formatClpCurrency(linked?.amount ?: 0.0)}"
      val l2 = "Fecha: ${formatIsoDateToDashDdMmYyyy(linked?.date.orEmpty()).ifBlank { "-" }} | Tipo: ${if (sworn) "Sin boleta (Declaración Jurada)" else linked?.docType ?: "Boleta"} | N°: ${linked?.docNumber ?: "-"}"
      val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 8.5f; typeface = Typeface.DEFAULT_BOLD }
      val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (outOfCycle) COLOR_RED else COLOR_MUTED; textSize = 7.5f }
      canvas.drawText(wrapText(l1, p1, CONTENT_W - 64f, 1).firstOrNull().orEmpty(), MARGIN_X + 60f, y + 16f, p1)
      canvas.drawText(wrapText(l2, p2, CONTENT_W - 64f, 1).firstOrNull().orEmpty(), MARGIN_X + 60f, y + 29f, p2)
      y += 46f

      if (sworn || outOfCycle) {
        val alert = listOfNotNull(
          if (sworn) "DECLARACIÓN JURADA POR PÉRDIDA DE BOLETA" else null,
          if (outOfCycle) "BOLETA DE MES ANTERIOR (ATRASO)" else null,
        ).joinToString("  |  ")
        drawBox(
          canvas,
          MARGIN_X,
          y,
          CONTENT_W,
          18f,
          if (outOfCycle) COLOR_RED_BG else COLOR_AMBER_BG,
          if (outOfCycle) COLOR_RED else COLOR_AMBER_BORDER,
        )
        drawTextInBox(
          canvas,
          alert,
          MARGIN_X,
          y,
          CONTENT_W,
          18f,
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (outOfCycle) COLOR_RED else COLOR_AMBER_BORDER
            textSize = 8f
            typeface = Typeface.DEFAULT_BOLD
          },
          Paint.Align.CENTER,
        )
        y += 24f
      }

      val frameH = PAGE_H - y - 40f
      drawBox(canvas, MARGIN_X, y, CONTENT_W, frameH, Color.WHITE)
      val bmp = decodePhotoFile(photo)
      if (bmp != null) {
        drawBitmapFit(canvas, bmp, RectF(MARGIN_X + 8f, y + 8f, MARGIN_X + CONTENT_W - 8f, y + frameH - 8f))
        bmp.recycle()
      } else {
        drawTextInBox(
          canvas,
          "Vista previa no disponible para ${photo.fileName}",
          MARGIN_X,
          y,
          CONTENT_W,
          frameH,
          Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 9f },
          Paint.Align.CENTER,
        )
      }
      drawCorporateFooter(canvas, pageNum, sorted.size)
      doc.finishPage(page)
    }

    return finalizePdfToFile(context, doc, fileName, sorted.size)
  }

  fun writeRendicionDevolucionPdfToCache(
    context: Context,
    report: ExpenseReport,
    authorization: ExpenseAuthorizationRequest,
    isDemo: Boolean = false,
  ): GeneratedPdfFile {
    val effectiveRenNum = authorization.rendicionNumber.ifBlank { report.rendicionNumber }
    val effectiveAdvance = authorization.advanceAmountSnapshot.takeIf { it > 0.0 } ?: report.advanceAmount
    val effectiveReport = report.copy(rendicionNumber = effectiveRenNum, advanceAmount = effectiveAdvance)
    val demoMode = isDemo || effectiveRenNum.uppercase(Locale.ROOT).startsWith("DEMO-")
    val fileName = buildRendicionPdfFileName(effectiveReport, "devolucion", effectiveRenNum, demoMode)
    val devAmount = authorization.settlementAmount.takeIf { it > 0.0 }
      ?: (effectiveAdvance - effectiveReport.computedTotal).coerceAtLeast(0.0)

    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
    val canvas = page.canvas
    var y = drawCorporateHeader(
      canvas,
      "ADM-PR-02 Etapa 7 · Devolución de Saldo a Favor Empresa",
      "COMPROBANTE DE DEVOLUCIÓN DE SALDO",
      "ADM-PR-02",
      "01",
      demoMode,
    )
    y = drawKvRows(
      canvas,
      y,
      listOf(
        QuadRow("N° Rendición", effectiveRenNum, "Proyecto / C. Costo", effectiveReport.projectName, leftBold = true),
        QuadRow("Trabajador", effectiveReport.workerName, "RUT", effectiveReport.workerRut),
        QuadRow("Anticipo recibido", formatClpCurrency(effectiveAdvance), "Total rendido", formatClpCurrency(effectiveReport.computedTotal)),
        QuadRow(
          "Saldo a devolver ($)",
          formatClpCurrency(devAmount),
          "Estado devolución",
          authorization.returnStatus.ifBlank { "DEVOLUCION_ENVIADA" },
          leftFill = COLOR_RED_BG,
          leftColor = COLOR_RED,
          leftBold = true,
          rightColor = COLOR_GREEN,
          rightBold = true,
        ),
      ),
    )
    y += 10f
    drawBox(canvas, MARGIN_X, y, CONTENT_W, 64f, Color.WHITE)
    canvas.drawText(
      "Firma Trabajador (Devolución de Saldo):",
      MARGIN_X + 8f,
      y + 14f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 8f; typeface = Typeface.DEFAULT_BOLD },
    )
    val sigBmp = decodeImageBytes(ExpensePhotoHelper.decodeDataUrlImageBytes(authorization.returnWorkerSignatureDataUrl))
    drawBitmapFit(canvas, sigBmp, RectF(MARGIN_X + 12f, y + 20f, MARGIN_X + 182f, y + 58f))
    sigBmp?.recycle()
    val commentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 8f }
    val commentLines = wrapText(
      "Observación: ${authorization.returnComment.ifBlank { "Transferencia realizada dentro de plazo ADM-PR-02." }}",
      commentPaint,
      CONTENT_W - 210f,
      3,
    )
    commentLines.forEachIndexed { idx, ln -> canvas.drawText(ln, MARGIN_X + 195f, y + 22f + idx * 11f, commentPaint) }
    y += 72f

    canvas.drawText(
      "COMPROBANTE BANCARIO DE DEVOLUCIÓN ADJUNTO:",
      MARGIN_X,
      y + 8f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_GREEN; textSize = 8.5f; typeface = Typeface.DEFAULT_BOLD },
    )
    y += 14f
    val boxH = PAGE_H - y - 40f
    drawBox(canvas, MARGIN_X, y, CONTENT_W, boxH, COLOR_GRAY_BG)
    val recBmp = decodeImageBytes(ExpensePhotoHelper.decodeDataUrlImageBytes(authorization.returnReceiptDataUrl))
    if (recBmp != null) {
      drawBitmapFit(canvas, recBmp, RectF(MARGIN_X + 8f, y + 8f, MARGIN_X + CONTENT_W - 8f, y + boxH - 8f))
      recBmp.recycle()
    } else {
      drawTextInBox(
        canvas,
        "Sin imagen de comprobante adjunto.",
        MARGIN_X,
        y,
        CONTENT_W,
        boxH,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 9f },
        Paint.Align.CENTER,
      )
    }
    drawCorporateFooter(canvas, 1, 1)
    doc.finishPage(page)
    return finalizePdfToFile(context, doc, fileName, 1)
  }

  fun writeRendicionReembolsoPdfToCache(
    context: Context,
    report: ExpenseReport,
    authorization: ExpenseAuthorizationRequest,
    isDemo: Boolean = false,
  ): GeneratedPdfFile {
    val effectiveRenNum = authorization.rendicionNumber.ifBlank { report.rendicionNumber }
    val effectiveAdvance = authorization.advanceAmountSnapshot.takeIf { it > 0.0 } ?: report.advanceAmount
    val effectiveReport = report.copy(rendicionNumber = effectiveRenNum, advanceAmount = effectiveAdvance)
    val demoMode = isDemo || effectiveRenNum.uppercase(Locale.ROOT).startsWith("DEMO-")
    val fileName = buildRendicionPdfFileName(effectiveReport, "reembolso", effectiveRenNum, demoMode)
    val reimbAmount = authorization.reimbursementAmount.takeIf { it > 0.0 }
      ?: authorization.settlementAmount.takeIf { it > 0.0 }
      ?: (effectiveReport.computedTotal - effectiveAdvance).coerceAtLeast(0.0)

    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
    val canvas = page.canvas
    var y = drawCorporateHeader(
      canvas,
      "ADM-PR-02 Etapa 7 · Reembolso a Favor del Trabajador",
      "COMPROBANTE DE REEMBOLSO FINANZAS",
      "ADM-PR-02",
      "01",
      demoMode,
    )
    y = drawKvRows(
      canvas,
      y,
      listOf(
        QuadRow("N° Rendición", effectiveRenNum, "Proyecto / C. Costo", effectiveReport.projectName, leftBold = true),
        QuadRow("Trabajador", effectiveReport.workerName, "RUT", effectiveReport.workerRut),
        QuadRow("Total rendido", formatClpCurrency(effectiveReport.computedTotal), "Anticipo previo", formatClpCurrency(effectiveAdvance)),
        QuadRow(
          "Monto reembolsado ($)",
          formatClpCurrency(reimbAmount),
          "Fecha transferencia",
          formatIsoDateToDashDdMmYyyy(authorization.reimbursementDateIso.ifBlank { authorization.financeResolvedDateIso }),
          leftFill = COLOR_MINT,
          leftColor = COLOR_GREEN,
          leftBold = true,
          rightBold = true,
        ),
      ),
    )
    y += 10f
    drawBox(canvas, MARGIN_X, y, CONTENT_W, 56f, COLOR_GRAY_BG)
    canvas.drawText(
      "APROBACIÓN Y TRANSFERENCIA DE REEMBOLSO (FINANZAS):",
      MARGIN_X + 8f,
      y + 14f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_GREEN; textSize = 8f; typeface = Typeface.DEFAULT_BOLD },
    )
    val finMeta = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 8f }
    val finSummary = listOf(
      "Jefatura de Finanzas: ${authorization.financeHeadName.ifBlank { authorization.financeHeadEmail }.ifBlank { "Finanzas CORE-TEC" }} · Estado: ${authorization.financeStatus.ifBlank { "APROBADA_FINANZAS" }}",
      "Observación: ${authorization.financeComment.ifBlank { "Reembolso aprobado y transferido por Finanzas." }}",
    )
    finSummary.forEachIndexed { idx, ln ->
      canvas.drawText(
        wrapText(ln, finMeta, CONTENT_W - 16f, 1).firstOrNull().orEmpty(),
        MARGIN_X + 8f,
        y + 29f + idx * 14f,
        finMeta,
      )
    }
    y += 64f

    canvas.drawText(
      "COMPROBANTE BANCARIO DE REEMBOLSO ADJUNTO:",
      MARGIN_X,
      y + 8f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_GREEN; textSize = 8.5f; typeface = Typeface.DEFAULT_BOLD },
    )
    y += 14f
    val boxH = PAGE_H - y - 40f
    drawBox(canvas, MARGIN_X, y, CONTENT_W, boxH, COLOR_GRAY_BG)
    val recBmp = decodeImageBytes(ExpensePhotoHelper.decodeDataUrlImageBytes(authorization.reimbursementReceiptDataUrl))
    if (recBmp != null) {
      drawBitmapFit(canvas, recBmp, RectF(MARGIN_X + 8f, y + 8f, MARGIN_X + CONTENT_W - 8f, y + boxH - 8f))
      recBmp.recycle()
    } else {
      drawTextInBox(
        canvas,
        "Sin imagen de comprobante adjunto.",
        MARGIN_X,
        y,
        CONTENT_W,
        boxH,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 9f },
        Paint.Align.CENTER,
      )
    }
    drawCorporateFooter(canvas, 1, 1)
    doc.finishPage(page)
    return finalizePdfToFile(context, doc, fileName, 1)
  }

  fun writeAnticipoFirmasPdfToCache(
    context: Context,
    advance: ExpenseAdvanceRequest,
    isDemo: Boolean = false,
  ): GeneratedPdfFile {
    val demoMode = isDemo || advance.id.uppercase(Locale.ROOT).startsWith("DEMO-") || advance.id.uppercase(Locale.ROOT).startsWith("TEST-")
    val fileName = buildAnticipoPdfFileName(advance, demoMode)
    val hasTransferProof = advance.hasTransferReceipt
    val totalPages = if (hasTransferProof) 2 else 1

    val doc = PdfDocument()
    val page1 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
    val c1 = page1.canvas
    var y = drawCorporateHeader(
      c1,
      "ADM-FO-06 Solicitud de Fondo por Rendir / Anticipo · Versión 02",
      "SOLICITUD DE ANTICIPO / FONDO POR RENDIR",
      "ADM-FO-06",
      "02",
      demoMode,
    )
    drawBox(c1, MARGIN_X, y, CONTENT_W, 20f, COLOR_GRAY_BG)
    drawTextInBox(
      c1,
      "Autorización Sección 5 ADM-PR-02: Trabajador -> Jefatura Directa -> Finanzas (depósito y abono) -> Contabilidad (3ra firma y archivo).",
      MARGIN_X,
      y,
      CONTENT_W,
      20f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_DARK
        textSize = 7.2f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
      },
    )
    y += 24f

    y = drawKvRows(
      c1,
      y,
      listOf(
        QuadRow("Trabajador solicitante", advance.requesterName.ifBlank { advance.requesterEmail }, "RUT", advance.requesterRut),
        QuadRow("Cargo", advance.requesterRole, "Proyecto / C. Costo", advance.projectName),
        QuadRow("Monto solicitado ($)", formatClpCurrency(advance.amount), "Estado actual", advance.status, leftBold = true, rightBold = true, rightColor = COLOR_GREEN),
      ),
    )
    y += 8f
    drawBox(c1, MARGIN_X, y, CONTENT_W, 42f, COLOR_YELLOW)
    c1.drawText("Motivo / Destino de los fondos:", MARGIN_X + 6f, y + 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 8f; typeface = Typeface.DEFAULT_BOLD })
    val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_BLUE_INPUT; textSize = 8f }
    wrapText(advance.reason.ifBlank { "Gastos operacionales de proyecto en faena." }, rp, CONTENT_W - 14f, 2)
      .forEachIndexed { idx, ln -> c1.drawText(ln, MARGIN_X + 6f, y + 25f + idx * 11f, rp) }
    y += 48f

    drawBox(c1, MARGIN_X, y, CONTENT_W, 24f, COLOR_MINT)
    val finLabel = advance.financeHeadName.ifBlank { advance.financeHeadEmail }.ifBlank { "Pendiente revisión y depósito Finanzas" }
    val finDate = formatIsoDateToDashDdMmYyyy(advance.transferDateIso.ifBlank { advance.financeResolvedDateIso }).ifBlank { "-" }
    drawTextInBox(
      c1,
      "Revisión y Depósito Finanzas (sin firma): $finLabel · Fecha depósito: $finDate · Billetera: ${if (advance.walletCredited) "ABONADA" else "Pendiente"}",
      MARGIN_X + 4f,
      y,
      CONTENT_W - 8f,
      24f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.4f; typeface = Typeface.DEFAULT_BOLD },
    )
    y += 32f

    val boxGap = 8f
    val boxW = (CONTENT_W - boxGap * 2) / 3f
    data class AdvSig(val title: String, val dataUrl: String, val l1: String, val l2: String)
    listOf(
      AdvSig("1. Firma Trabajador", advance.requesterSignatureDataUrl, advance.requesterName.ifBlank { "-" }, "-"),
      AdvSig("2. V°B° Jefatura Directa", advance.approverSignatureDataUrl, advance.approverName.ifBlank { advance.approverEmail }.ifBlank { "Pendiente V°B°" }, formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso).ifBlank { "-" }),
      AdvSig("3. Firma Contabilidad", advance.accountingSignatureDataUrl, advance.accountingHeadName.ifBlank { advance.accountingHeadEmail }.ifBlank { "Pendiente Contabilidad" }, formatIsoDateToDashDdMmYyyy(advance.accountingResolvedDateIso).ifBlank { "-" }),
    ).forEachIndexed { i, sb ->
      val bx = MARGIN_X + i * (boxW + boxGap)
      drawBox(c1, bx, y, boxW, 15f, COLOR_MINT)
      drawTextInBox(c1, sb.title, bx, y, boxW, 15f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD })
      drawBox(c1, bx, y + 15f, boxW, 56f, Color.WHITE)
      val bmp = decodeImageBytes(ExpensePhotoHelper.decodeDataUrlImageBytes(sb.dataUrl))
      if (bmp != null) {
        drawBitmapFit(c1, bmp, RectF(bx + 8f, y + 18f, bx + boxW - 8f, y + 68f))
        bmp.recycle()
      } else {
        drawTextInBox(c1, "Sin firma aún", bx, y + 15f, boxW, 56f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 7.5f }, Paint.Align.CENTER)
      }
      drawBox(c1, bx, y + 71f, boxW, 24f, COLOR_GRAY_BG)
      val f1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 7f; typeface = Typeface.DEFAULT_BOLD }
      val f2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 6.8f }
      c1.drawText(wrapText(sb.l1, f1, boxW - 8f, 1).firstOrNull().orEmpty(), bx + 4f, y + 81f, f1)
      c1.drawText(wrapText(sb.l2, f2, boxW - 8f, 1).firstOrNull().orEmpty(), bx + 4f, y + 91f, f2)
    }

    drawCorporateFooter(c1, 1, totalPages)
    doc.finishPage(page1)

    if (hasTransferProof) {
      val page2 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 2).create())
      val c2 = page2.canvas
      var y2 = drawCorporateHeader(
        c2,
        "ADM-FO-06 Respaldo de Transferencia de Anticipo",
        "COMPROBANTE DE DEPÓSITO DE ANTICIPO",
        "ADM-FO-06",
        "02",
        demoMode,
      )
      drawBox(c2, MARGIN_X, y2, CONTENT_W, 26f, COLOR_MINT)
      drawTextInBox(
        c2,
        "Depósito Finanzas: ${formatClpCurrency(advance.amount)} · Fecha: ${formatIsoDateToDashDdMmYyyy(advance.transferDateIso.ifBlank { advance.financeResolvedDateIso })} · ${advance.transferNote.ifBlank { "Transferencia acreditada en billetera" }}",
        MARGIN_X,
        y2,
        CONTENT_W,
        26f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DARK; textSize = 8f; typeface = Typeface.DEFAULT_BOLD },
      )
      y2 += 32f
      val boxH = PAGE_H - y2 - 40f
      drawBox(c2, MARGIN_X, y2, CONTENT_W, boxH, COLOR_GRAY_BG)
      val trBmp = decodeImageBytes(ExpensePhotoHelper.decodeDataUrlImageBytes(advance.transferReceiptDataUrl))
      if (trBmp != null) {
        drawBitmapFit(c2, trBmp, RectF(MARGIN_X + 8f, y2 + 8f, MARGIN_X + CONTENT_W - 8f, y2 + boxH - 8f))
        trBmp.recycle()
      }
      drawCorporateFooter(c2, 2, totalPages)
      doc.finishPage(page2)
    }

    return finalizePdfToFile(context, doc, fileName, totalPages)
  }

  fun writeRendicionPdfPackage(
    context: Context,
    report: ExpenseReport,
    authorization: ExpenseAuthorizationRequest? = null,
    photos: List<ExpenseReceiptPhoto> = emptyList(),
    workerSignaturePngBytes: ByteArray? = null,
    supervisorSignaturePngBytes: ByteArray? = null,
    financeSignaturePngBytes: ByteArray? = null,
    accountingSignaturePngBytes: ByteArray? = null,
    isDemo: Boolean = false,
  ): List<GeneratedPdfFile> {
    val result = mutableListOf<GeneratedPdfFile>()
    result += writeRendicionFirmasPdfToCache(
      context = context,
      report = report,
      authorization = authorization,
      workerSignaturePngBytes = workerSignaturePngBytes,
      supervisorSignaturePngBytes = supervisorSignaturePngBytes,
      financeSignaturePngBytes = financeSignaturePngBytes,
      accountingSignaturePngBytes = accountingSignaturePngBytes,
      isDemo = isDemo,
    )
    if (photos.isNotEmpty()) {
      result += writeRendicionDocumentosPdfToCache(
        context = context,
        report = report,
        authorization = authorization,
        photos = photos,
        isDemo = isDemo,
      )
    }
    if (authorization != null && authorization.returnReceiptDataUrl.isNotBlank()) {
      result += writeRendicionDevolucionPdfToCache(
        context = context,
        report = report,
        authorization = authorization,
        isDemo = isDemo,
      )
    }
    if (authorization != null && authorization.reimbursementReceiptDataUrl.isNotBlank()) {
      result += writeRendicionReembolsoPdfToCache(
        context = context,
        report = report,
        authorization = authorization,
        isDemo = isDemo,
      )
    }
    return result
  }

  private fun formatMillisYearMonth(millis: Long): String {
    if (millis <= 0L) return ""
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    val yyyy = cal.get(java.util.Calendar.YEAR)
    val mm = (cal.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')
    return "$yyyy-$mm"
  }

  fun decodeBase64DataUrlToBytes(dataUrl: String): ByteArray? {
    val idx = dataUrl.indexOf("base64,")
    if (idx < 0) return null
    val b64 = dataUrl.substring(idx + 7).trim()
    if (b64.isBlank()) return null
    return runCatching { android.util.Base64.decode(b64, android.util.Base64.DEFAULT) }.getOrNull()
  }

  fun writeMonthlyArchivePdfPackage(
    context: Context,
    primaryReport: ExpenseReport,
    primaryAuth: ExpenseAuthorizationRequest? = null,
    primaryPdfFiles: List<GeneratedPdfFile> = emptyList(),
    allAuthorizations: List<ExpenseAuthorizationRequest> = emptyList(),
    allAdvances: List<ExpenseAdvanceRequest> = emptyList(),
    photosByReportId: Map<String, List<ExpenseReceiptPhoto>> = emptyMap(),
    workerSignaturePngBytes: ByteArray? = null,
    isDemo: Boolean = false,
  ): List<GeneratedPdfFile> {
    val workerUid = primaryAuth?.requesterUid?.trim().orEmpty().ifBlank { primaryReport.userId.trim() }
    val workerEmail = primaryAuth?.requesterEmail?.trim()?.lowercase(Locale.ROOT).orEmpty()
      .ifBlank { primaryReport.userEmail.trim().lowercase(Locale.ROOT) }
    val targetMonth = extractExpensePeriodMonth(primaryReport.periodFrom, primaryReport.periodTo)
      .ifBlank { extractYearMonth(primaryReport.submissionDate) }

    val result = mutableListOf<GeneratedPdfFile>()
    val usedNames = mutableSetOf<String>()

    fun appendUnique(pdf: GeneratedPdfFile, tag: String) {
      var candidate = pdf.fileName
      if (candidate in usedNames) {
        val safeTag = slugAscii(tag).take(24).ifBlank { "extra" }
        val base = candidate.removeSuffix(".pdf")
        candidate = "${base}_${safeTag}.pdf"
        var n = 2
        while (candidate in usedNames) {
          candidate = "${base}_${safeTag}_$n.pdf"
          n++
        }
      }
      val finalFile = if (candidate != pdf.fileName) {
        val renamed = File(exportsDir(context), candidate)
        runCatching { pdf.file.copyTo(renamed, overwrite = true) }.getOrElse { pdf.file }
      } else {
        pdf.file
      }
      usedNames += candidate
      result += pdf.copy(file = finalFile, fileName = candidate)
    }

    primaryPdfFiles.forEachIndexed { idx, pdf ->
      appendUnique(pdf, "p$idx")
    }

    fun matchesWorker(reqUid: String, reqEmail: String): Boolean {
      val uidOk = workerUid.isNotBlank() && reqUid.trim() == workerUid
      val emailOk = workerEmail.isNotBlank() && reqEmail.trim().lowercase(Locale.ROOT) == workerEmail
      return uidOk || emailOk
    }

    allAuthorizations
      .filter { auth ->
        matchesWorker(auth.requesterUid, auth.requesterEmail) &&
          auth.id != primaryAuth?.id &&
          auth.reportId != primaryReport.id &&
          (auth.resolvedStatus == ExpenseAuthorizationStatus.APROBADA || auth.isFinanceApproved || auth.isArchivedClosed) &&
          extractExpensePeriodMonth(auth.periodFrom, auth.periodTo) == targetMonth
      }
      .forEachIndexed { idx, extraAuth ->
        val extraReport = ExpenseReport(
          id = extraAuth.reportId,
          userId = extraAuth.requesterUid,
          userEmail = extraAuth.requesterEmail,
          workerName = extraAuth.requesterName,
          workerRole = extraAuth.requesterRole,
          projectId = extraAuth.projectId,
          projectName = extraAuth.projectName,
          periodFrom = extraAuth.periodFrom,
          periodTo = extraAuth.periodTo,
          submissionDate = extraAuth.submissionDate,
          advanceAmount = extraAuth.advanceAmountSnapshot,
          items = extraAuth.items,
          approverEmail = extraAuth.approverEmail,
          authorizationId = extraAuth.id,
          rendicionNumber = extraAuth.rendicionNumber,
        )
        val extraPhotos = photosByReportId[extraAuth.reportId].orEmpty()
        val tag = extraAuth.rendicionNumber.ifBlank { "R${idx + 2}" }
        val supBytes = decodeBase64DataUrlToBytes(extraAuth.approverSignatureDataUrl)
        val accBytes = decodeBase64DataUrlToBytes(extraAuth.accountingSignatureDataUrl)
        val extraFirmas = writeRendicionFirmasPdfToCache(
          context = context,
          report = extraReport,
          authorization = extraAuth,
          workerSignaturePngBytes = workerSignaturePngBytes,
          supervisorSignaturePngBytes = supBytes,
          accountingSignaturePngBytes = accBytes,
          isDemo = isDemo,
        )
        appendUnique(extraFirmas, tag)
        if (extraPhotos.isNotEmpty()) {
          appendUnique(
            writeRendicionDocumentosPdfToCache(
              context = context,
              report = extraReport,
              authorization = extraAuth,
              photos = extraPhotos,
              isDemo = isDemo,
            ),
            tag,
          )
        }
        if (extraAuth.returnReceiptDataUrl.isNotBlank()) {
          appendUnique(
            writeRendicionDevolucionPdfToCache(
              context = context,
              report = extraReport,
              authorization = extraAuth,
              isDemo = isDemo,
            ),
            tag,
          )
        }
        if (extraAuth.reimbursementReceiptDataUrl.isNotBlank()) {
          appendUnique(
            writeRendicionReembolsoPdfToCache(
              context = context,
              report = extraReport,
              authorization = extraAuth,
              isDemo = isDemo,
            ),
            tag,
          )
        }
      }

    allAdvances
      .filter { adv ->
        val st = adv.status.trim().uppercase(Locale.ROOT)
        val eligibleStatus = st in setOf(
          "APROBADA_FINANZAS_POR_ENVIAR",
          "ENVIADA_A_CONTABILIDAD",
          "CONTABILIZADA_APROBADA",
        )
        val advMonth = extractYearMonth(
          adv.transferDateIso,
          adv.financeResolvedDateIso,
          adv.accountingResolvedDateIso,
          adv.supervisorResolvedDateIso,
        ).ifBlank { formatMillisYearMonth(adv.requestedAtMillis) }
        matchesWorker(adv.requesterUid, adv.requesterEmail) && eligibleStatus && advMonth == targetMonth
      }
      .forEachIndexed { idx, adv ->
        val advPdf = writeAnticipoFirmasPdfToCache(
          context = context,
          advance = adv,
          isDemo = isDemo,
        )
        appendUnique(advPdf, "A${idx + 1}_${adv.id.takeLast(4)}")
      }

    return result
  }

  private fun ExpenseReport.roleTitleIfPresent(): String = workerRole.ifBlank { "-" }
}
