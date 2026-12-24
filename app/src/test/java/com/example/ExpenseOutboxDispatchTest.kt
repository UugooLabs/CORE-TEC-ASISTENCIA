package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ExpenseDispatchOutbox
import com.example.model.CLIENT_STORAGE_THRESHOLD_BYTES
import com.example.model.EmailDispatchServerRecord
import com.example.model.EmailDispatchStatus
import com.example.model.OFFLINE_DISPATCH_SAVED_NOTICE
import com.example.model.OutboxDispatchItem
import com.example.model.OutboxPhotoEntry
import com.example.model.formatDispatchDateTimeExact
import com.example.model.generateUniqueDispatchId
import com.example.model.resolveEffectiveDispatchDisplay
import com.example.model.shouldUseStorageFallback
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExpenseOutboxDispatchTest {

  @Test
  fun generateUniqueDispatchId_matchesExpectedFormats() {
    val fixedCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 20, 14, 30, 0)
    }
    val rendId = generateUniqueDispatchId("RENDICION", fixedCal.timeInMillis)
    val antId = generateUniqueDispatchId("ANTICIPO", fixedCal.timeInMillis)

    assertTrue(rendId.matches(Regex("^REND-20261220-[0-9A-Z]{4}$")))
    assertTrue(antId.matches(Regex("^ANT-20261220-[0-9A-Z]{4}$")))
  }

  @Test
  fun shouldUseStorageFallback_respectsThresholdAndFormatsTimestamp() {
    assertEquals(2_300_000L, CLIENT_STORAGE_THRESHOLD_BYTES)
    assertFalse(shouldUseStorageFallback(0L))
    assertFalse(shouldUseStorageFallback(2_300_000L))
    assertTrue(shouldUseStorageFallback(2_300_001L))
    assertEquals(3_000_000L, ExpenseDispatchOutbox.INLINE_STORAGE_404_FALLBACK_MAX_BYTES)
    assertTrue(ExpenseDispatchOutbox.canInlineFallbackOnStorage404(2_500_000L))
    assertTrue(ExpenseDispatchOutbox.canInlineFallbackOnStorage404(3_000_000L))
    assertFalse(ExpenseDispatchOutbox.canInlineFallbackOnStorage404(3_000_001L))

    val fixedCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 20, 9, 7, 0)
    }
    assertEquals("20/12/2026 09:07", formatDispatchDateTimeExact(fixedCal.timeInMillis))
    assertEquals("", formatDispatchDateTimeExact(0L))
  }

  @Test
  fun resolveEffectiveDispatchDisplay_prioritizesOutboxThenServerThenLegacy() {
    val cal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 20, 16, 45, 0)
    }
    val queued = resolveEffectiveDispatchDisplay(
      sourceRecordId = "rep_1",
      docType = "RENDICION",
      outboxItems = listOf(
        OutboxDispatchItem(
          idRendicion = "REND-20261220-ABCD",
          docType = "RENDICION",
          sourceRecordId = "rep_1",
          correoDestino = "finanzas@core-tec.cl",
          correoTrabajador = "tech@core-tec.cl",
          estado = EmailDispatchStatus.EN_COLA,
          updatedAtMillis = 100L,
        ),
      ),
    )
    assertEquals(EmailDispatchStatus.EN_COLA, queued.status)
    assertEquals("En cola (sin señal)", queued.badgeText)
    assertEquals(OFFLINE_DISPATCH_SAVED_NOTICE, queued.detailText)

    val sending = resolveEffectiveDispatchDisplay(
      sourceRecordId = "rep_1",
      docType = "RENDICION",
      outboxItems = listOf(
        OutboxDispatchItem(
          idRendicion = "REND-20261220-ABCD",
          docType = "RENDICION",
          sourceRecordId = "rep_1",
          estado = EmailDispatchStatus.ENVIANDO,
          updatedAtMillis = 200L,
        ),
      ),
    )
    assertEquals(EmailDispatchStatus.ENVIANDO, sending.status)
    assertEquals("Enviando...", sending.badgeText)

    val errored = resolveEffectiveDispatchDisplay(
      sourceRecordId = "rep_1",
      docType = "RENDICION",
      outboxItems = listOf(
        OutboxDispatchItem(
          idRendicion = "REND-20261220-ABCD",
          docType = "RENDICION",
          sourceRecordId = "rep_1",
          estado = EmailDispatchStatus.ERROR,
          errorMessage = "Timeout Resend",
          updatedAtMillis = 300L,
        ),
      ),
    )
    assertEquals(EmailDispatchStatus.ERROR, errored.status)
    assertEquals("Error de envío", errored.badgeText)
    assertEquals("Timeout Resend", errored.detailText)

    val sent = resolveEffectiveDispatchDisplay(
      sourceRecordId = "adv_1",
      docType = "ANTICIPO",
      advanceStage = "finance",
      outboxItems = emptyList(),
      serverDispatches = listOf(
        EmailDispatchServerRecord(
          id = "ANT-20261220-1234",
          idRendicion = "ANT-20261220-1234",
          docType = "ANTICIPO",
          advanceStage = "finance",
          sourceRecordId = "adv_1",
          correoDestino = "eyubith.solano@core-tec.cl",
          correoTrabajador = "sup@core-tec.cl",
          estado = "ENVIADO",
          fechaEnvioMillis = cal.timeInMillis,
        ),
      ),
    )
    assertEquals(EmailDispatchStatus.ENVIADO, sent.status)
    assertEquals("Enviado · 20/12/2026 16:45", sent.badgeText)

    val legacy = resolveEffectiveDispatchDisplay(
      sourceRecordId = "rep_old",
      docType = "RENDICION",
      legacySentAtMillis = cal.timeInMillis,
      legacySentToEmail = "legacy@core-tec.cl",
    )
    assertEquals(EmailDispatchStatus.ENVIADO, legacy.status)
    assertEquals("Enviado · 20/12/2026 16:45", legacy.badgeText)
  }

  @Test
  fun outboxQueuePersistence_enqueueCopiesFiles_andResponseParsingWorkDeterministically() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempRoot = Files.createTempDirectory("outbox_test_").toFile()
    try {
      val item = OutboxDispatchItem(
        idRendicion = "REND-20261220-CAFE",
        docType = "RENDICION",
        advanceStage = "",
        sourceRecordId = "rep_99",
        requesterUid = "uid_1",
        nombreTrabajador = "Juan Pérez",
        correoTrabajador = "tech@core-tec.cl",
        proyecto = "Cururos",
        correoDestino = "finanzas@core-tec.cl",
        ccEmails = "sup@core-tec.cl",
        asunto = "[REND-20261220-CAFE] Rendición",
        resumenJson = "{\"totalAmount\":50000}",
        excelFileName = "Rendicion.xlsx",
        excelPath = File(tempRoot, "Rendicion.xlsx").absolutePath,
        excelSizeBytes = 1234L,
        fotos = listOf(
          OutboxPhotoEntry(
            fileName = "Comprobante_N1.jpg",
            localPath = File(tempRoot, "Comprobante_N1.jpg").absolutePath,
            sizeBytes = 4321L,
          ),
        ),
        estado = EmailDispatchStatus.EN_COLA,
        errorMessage = "",
        createdAtMillis = 1_766_200_000_000L,
        updatedAtMillis = 1_766_200_000_000L,
      )
      ExpenseDispatchOutbox.saveQueueToDisk(tempRoot, listOf(item))
      val reloaded = ExpenseDispatchOutbox.loadQueueFromDisk(tempRoot)
      assertEquals(1, reloaded.size)
      assertEquals("REND-20261220-CAFE", reloaded.first().idRendicion)
      assertEquals(1, reloaded.first().fotos.size)
      assertEquals(EmailDispatchStatus.EN_COLA, reloaded.first().estado)

      // Enqueue copies files into filesDir/outbox_rendiciones/<id>
      val srcExcel = File(tempRoot, "src.xlsx").apply { writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)) }
      val srcPhoto = File(tempRoot, "boleta1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
      val enqueued = runBlocking {
        ExpenseDispatchOutbox.enqueue(
          context = context,
          idRendicion = "REND-20261220-LIVE",
          docType = "RENDICION",
          advanceStage = "",
          sourceRecordId = "rep_live",
          requesterUid = "uid_1",
          nombreTrabajador = "Juan Pérez",
          correoTrabajador = "tech@core-tec.cl",
          proyecto = "Cururos",
          correoDestino = "finanzas@core-tec.cl",
          ccEmails = "",
          asunto = "[REND-20261220-LIVE] Rendición",
          resumenJson = "{}",
          excelSourceFile = srcExcel,
          photoSourceFiles = listOf(srcPhoto),
        )
      }
      assertTrue(File(enqueued.excelPath).exists())
      assertEquals(1, enqueued.fotos.size)
      assertTrue(File(enqueued.fotos.first().localPath).exists())

      val okRes = ExpenseDispatchOutbox.parseSendResponse(
        200,
        """{"ok":true,"idRendicion":"REND-20261220-CAFE"}""",
      )
      assertTrue(okRes.isSuccess)
      assertEquals("REND-20261220-CAFE", okRes.getOrNull())

      val failRes = ExpenseDispatchOutbox.parseSendResponse(
        500,
        """{"ok":false,"error":"Falta RESEND_API_KEY"}""",
      )
      assertTrue(failRes.isFailure)
      assertEquals("Falta RESEND_API_KEY", failRes.exceptionOrNull()?.message)

      assertEquals("", ExpenseDispatchOutbox.resolveConfiguredApiBaseUrl(""))
      assertEquals("", ExpenseDispatchOutbox.resolveConfiguredApiBaseUrl("https://tu-proyecto.vercel.app"))
      assertEquals(
        "https://avance-wtg.vercel.app",
        ExpenseDispatchOutbox.resolveConfiguredApiBaseUrl("https://avance-wtg.vercel.app/"),
      )
    } finally {
      tempRoot.deleteRecursively()
      ExpenseDispatchOutbox.outboxRootDir(context).deleteRecursively()
    }
  }
}
