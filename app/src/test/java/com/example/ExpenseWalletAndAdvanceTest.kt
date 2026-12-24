package com.example

import com.example.export.ExpenseAdvanceExcelExporter
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseWallet
import com.example.model.ExpenseWalletTransaction
import com.example.model.ExpenseWalletTransactionType
import com.example.model.WorkspaceExpenseSettings
import com.example.model.buildAdvanceChainEmails
import com.example.model.buildAdvanceToAccountingEmailBody
import com.example.model.buildAdvanceToAccountingEmailSubject
import com.example.model.buildAdvanceToFinanceEmailBody
import com.example.model.buildAdvanceToFinanceEmailSubject
import com.example.model.computeWalletApplication
import com.example.model.countPendingExpenseTabBadges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseWalletAndAdvanceTest {

  private val samplePngDataUrl =
    "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="

  @Test
  fun settings_specialTrayRolesRetainAccessWhenGeneralExpensesDisabled() {
    val settings = WorkspaceExpenseSettings(
      expenseSectionEnabled = false,
      financeHeadEmail = "Eyubith.Solano@Core-Tec.cl",
      accountingHeadEmail = "Jocelyn.Nunez@Core-Tec.cl",
    )
    assertTrue(settings.isFinanceHead("eyubith.solano@core-tec.cl"))
    assertTrue(settings.isAccountingHead("JOCELYN.NUNEZ@CORE-TEC.CL"))
    assertTrue(settings.isSpecialExpenseTrayUser("eyubith.solano@core-tec.cl"))
    assertFalse(settings.canAccessExpenseModuleFor("tecnico@core-tec.cl"))
    assertTrue(settings.canAccessExpenseModuleFor("eyubith.solano@core-tec.cl"))
    assertTrue(settings.canAccessExpenseModuleFor("jocelyn.nunez@core-tec.cl"))
  }

  @Test
  fun walletApplication_keepsRemainingBalanceOrComputesReimbursement() {
    val wallet = ExpenseWallet(id = "u1", userId = "u1", userEmail = "tech@core-tec.cl", balanceClp = 0.0)
    assertEquals(0.0, wallet.balanceClp, 0.001)

    val surplus = computeWalletApplication(walletBalance = 100_000.0, reportTotal = 65_000.0)
    assertEquals(65_000.0, surplus.appliedFromWallet, 0.001)
    assertEquals(35_000.0, surplus.remainingWalletBalance, 0.001)
    assertEquals(0.0, surplus.reimbursableDifference, 0.001)

    val reimburse = computeWalletApplication(walletBalance = 40_000.0, reportTotal = 75_000.0)
    assertEquals(40_000.0, reimburse.appliedFromWallet, 0.001)
    assertEquals(0.0, reimburse.remainingWalletBalance, 0.001)
    assertEquals(35_000.0, reimburse.reimbursableDifference, 0.001)

    val tx = ExpenseWalletTransaction(
      id = "deb_1",
      type = ExpenseWalletTransactionType.RENDICION_APROBADA.name,
      amountClp = 65_000.0,
      balanceAfterClp = 35_000.0,
    )
    assertEquals(ExpenseWalletTransactionType.RENDICION_APROBADA, tx.resolvedType)
  }

  @Test
  fun advanceChain_rejectionFlags_andBadgeCountsWorkAcrossStages() {
    val settings = WorkspaceExpenseSettings(
      financeHeadEmail = "eyubith.solano@core-tec.cl",
      accountingHeadEmail = "jocelyn.nunez@core-tec.cl",
    )
    val chain = buildAdvanceChainEmails(
      "Tech@Core-Tec.cl",
      "sup@core-tec.cl",
      "EYUBITH.SOLANO@CORE-TEC.CL",
      "jocelyn.nunez@core-tec.cl",
      "sup@core-tec.cl",
    )
    assertEquals(
      listOf("tech@core-tec.cl", "sup@core-tec.cl", "eyubith.solano@core-tec.cl", "jocelyn.nunez@core-tec.cl"),
      chain,
    )

    assertTrue(ExpenseAdvanceStatus.RECHAZADA_SUPERVISOR.isRejected)
    assertTrue(ExpenseAdvanceStatus.RECHAZADA_FINANZAS.isRejected)
    assertTrue(ExpenseAdvanceStatus.RECHAZADA_CONTABILIDAD.isRejected)
    assertTrue(ExpenseAdvanceStatus.CONTABILIZADA_APROBADA.isFinalApproved)
    assertFalse(ExpenseAdvanceStatus.CONTABILIZADA_APROBADA.isInTransit)

    val advFinance = ExpenseAdvanceRequest(
      id = "adv1",
      requesterEmail = "tech@core-tec.cl",
      approverEmail = "sup@core-tec.cl",
      financeHeadEmail = "eyubith.solano@core-tec.cl",
      accountingHeadEmail = "jocelyn.nunez@core-tec.cl",
      status = ExpenseAdvanceStatus.ENVIADA_A_FINANZAS.name,
      amount = 150_000.0,
      reason = "Alojamiento",
      projectName = "Talinay Oriente",
    )
    val advRejected = ExpenseAdvanceRequest(
      id = "adv2",
      requesterEmail = "tech@core-tec.cl",
      approverEmail = "sup@core-tec.cl",
      status = ExpenseAdvanceStatus.RECHAZADA_FINANZAS.name,
      unreadRejectionForEmails = listOf("tech@core-tec.cl", "sup@core-tec.cl"),
    )
    val pendingReportAuth = ExpenseAuthorizationRequest(
      id = "auth1",
      reportId = "rep1",
      approverEmail = "sup@core-tec.cl",
      status = ExpenseAuthorizationStatus.PENDIENTE.name,
    )

    assertEquals(
      1,
      countPendingExpenseTabBadges("eyubith.solano@core-tec.cl", settings, listOf(pendingReportAuth), listOf(advFinance, advRejected)),
    )
    assertEquals(
      2, // 1 pending report auth + 1 unread advance rejection
      countPendingExpenseTabBadges("sup@core-tec.cl", settings, listOf(pendingReportAuth), listOf(advFinance, advRejected)),
    )
    assertEquals(
      1, // 1 unread rejection
      countPendingExpenseTabBadges("tech@core-tec.cl", settings, listOf(pendingReportAuth), listOf(advFinance, advRejected)),
    )
  }

  @Test
  fun advanceExcelExporter_buildsValidXlsxWithThreeEmbeddedSignatures() {
    val adv = ExpenseAdvanceRequest(
      id = "adv_998877",
      requesterEmail = "tech@core-tec.cl",
      requesterName = "Juan Pérez",
      requesterRut = "12.345.678-9",
      requesterRole = "Técnico",
      projectName = "Cururos Polipasto",
      amount = 120_000.0,
      reason = "Combustible y peajes",
      status = ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR.name,
      requesterSignatureDataUrl = samplePngDataUrl,
      approverEmail = "sup@core-tec.cl",
      approverName = "Carlos Sup",
      approverSignatureDataUrl = samplePngDataUrl,
      supervisorResolvedDateIso = "2026-12-20",
      financeHeadEmail = "eyubith.solano@core-tec.cl",
      financeHeadName = "Eyubith Solano",
      financeSignatureDataUrl = samplePngDataUrl,
      financeResolvedDateIso = "2026-12-20",
      accountingHeadEmail = "jocelyn.nunez@core-tec.cl",
      requestedAtMillis = 1_766_200_000_000L,
    )

    assertEquals("ADM-FO-06_Anticipo_Juan_P_rez_adv998877.xlsx", ExpenseAdvanceExcelExporter.defaultExportFileName(adv))
    assertEquals(
      "Anticipo_Juan_Perez_2026-12_firmas.pdf",
      com.example.export.ExpensePdfExporter.buildAnticipoPdfFileName(adv),
    )
    assertTrue(buildAdvanceToFinanceEmailSubject(adv).contains("Anticipo · A Finanzas"))
    assertTrue(buildAdvanceToFinanceEmailBody(adv).contains("Combustible y peajes"))
    assertTrue(buildAdvanceToAccountingEmailSubject(adv).contains("Anticipo · A Contabilidad (3ra Firma)"))
    assertTrue(buildAdvanceToAccountingEmailBody(adv).contains("3ra firma de cierre contable"))

    val bytes = ExpenseAdvanceExcelExporter.buildWorkbookBytes(adv)
    assertTrue(bytes.size > 1000)
    assertEquals('P'.code.toByte(), bytes[0])
    assertEquals('K'.code.toByte(), bytes[1])

    val entries = linkedMapOf<String, ByteArray>()
    java.util.zip.ZipInputStream(bytes.inputStream()).use { zis ->
      while (true) {
        val entry = zis.nextEntry ?: break
        entries[entry.name] = zis.readBytes()
        zis.closeEntry()
      }
    }
    val sheetXml = entries["xl/worksheets/sheet1.xml"]?.toString(Charsets.UTF_8).orEmpty()
    assertTrue(sheetXml.contains("SOLICITUD DE ANTICIPO DE GASTOS"))
    assertTrue(sheetXml.contains("Cururos Polipasto"))
    assertTrue(sheetXml.contains("Combustible y peajes"))
    assertTrue("xl/media/image1.png" in entries)
    assertTrue("xl/media/image2.png" in entries)
    assertTrue("xl/media/image3.png" in entries)
  }
}
