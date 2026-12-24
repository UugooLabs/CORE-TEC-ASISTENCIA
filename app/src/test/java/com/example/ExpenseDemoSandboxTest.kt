package com.example

import com.example.data.ExpenseDispatchOutbox
import com.example.export.ExpensePdfExporter
import com.example.model.AdminTier
import com.example.model.CollaboratorRole
import com.example.model.DemoReceiptPhoto
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseDemoReducer
import com.example.model.ExpenseReport
import com.example.model.Project
import com.example.model.WorkerProfile
import com.example.model.WorkspaceAdminsConfig
import com.example.model.WorkspaceExpenseSettings
import com.example.model.checkAdvanceEligibility
import com.example.model.formatDemoRendicionNumber
import com.example.model.formatRendicionNumber
import com.example.model.isExpenseItemOutOfCycle
import com.example.model.resolveExpenseSuperiorCandidates
import com.example.model.resolveRendicionYearFromIso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseDemoSandboxTest {

  private fun dummyPhotos(count: Int): List<DemoReceiptPhoto> =
    (1..count).map { idx ->
      DemoReceiptPhoto(
        id = "demo_photo_$idx",
        itemNumber = idx,
        fileName = "Comprobante_Demo_N$idx.jpg",
        localPath = "/tmp/demo_photo_$idx.jpg",
        sizeBytes = 1024L,
      )
    }

  @Test
  fun fullTenStepAdmPr02LifecycleDebitsAtFinanceAndSupportsReturnAndRewind() {
    var state = ExpenseDemoReducer.createEmpty(
      userEmail = "platinum@core-tec.cl",
      userName = "Admin Platinum",
      defaultProjectName = "Cururos",
    )
    assertEquals(0.0, state.wallet.balanceClp, 0.01)
    assertEquals(1, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 1: Worker requests $150,000 advance
    state = ExpenseDemoReducer.createDemoAdvance(
      state = state,
      amount = 150000.0,
      reason = "Peajes y combustible demo",
      projectName = "Cururos",
    )
    assertEquals(2, ExpenseDemoReducer.computeCurrentStep(state))

    // Verify rejection simulation notifies chain and does not credit wallet
    val rejected = ExpenseDemoReducer.rejectAdvanceAtStage(state, "SUPERVISOR", "Revisar monto")
    assertEquals("RECHAZADA_SUPERVISOR", rejected.advance?.status)
    assertEquals(1, rejected.rejectionNotices.size)
    assertEquals(0.0, rejected.wallet.balanceClp, 0.01)

    // Step 2: Supervisor signs (2nd sig)
    state = ExpenseDemoReducer.supervisorApproveAdvance(state)
    assertEquals(3, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 3: Skip email to Finance
    state = ExpenseDemoReducer.markAdvanceSentToFinance(state, dispatchId = "SKIP-EMAIL")
    assertEquals("SKIP-EMAIL", state.advance?.financeDispatchId)
    assertEquals(4, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 4: Finance attaches bank deposit proof (no signature) & credits +$150,000 to Demo Wallet
    state = ExpenseDemoReducer.financeApproveAdvance(
      state = state,
      transferReceiptDataUrl = "data:image/jpeg;base64,PROOFTEST",
      transferDateIso = "2026-12-23",
      transferNote = "TEF 9911",
    )
    assertEquals(150000.0, state.wallet.balanceClp, 0.01)
    assertEquals(150000.0, state.wallet.totalCreditedClp, 0.01)
    assertEquals("data:image/jpeg;base64,PROOFTEST", state.advance?.transferReceiptDataUrl)
    val accId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = true)
    assertTrue(accId.startsWith("TEST-ANT-"))
    state = ExpenseDemoReducer.markAdvanceSentToAccounting(state, dispatchId = accId)
    assertEquals(5, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 5: Accounting reviews deposit proof & stamps 3rd signature
    state = ExpenseDemoReducer.accountingApproveAndCredit(
      state = state,
      todayIso = "2026-12-23",
    )
    assertEquals("CONTABILIZADA_APROBADA", state.advance?.status)
    assertTrue(state.advance?.accountingSignatureDataUrl?.isNotBlank() == true)
    assertEquals(6, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 6: Load 2 default sample items ($65,000 + $45,000 = $110,000)
    val items = ExpenseDemoReducer.buildDefaultDemoItems("2026-12-23")
    assertEquals(2, items.size)
    state = ExpenseDemoReducer.upsertDemoReport(state, items = items, todayIso = "2026-12-23")

    // Guard: cannot submit without mandatory backing photos (photos.size < items.size)
    val blockedSubmit = ExpenseDemoReducer.submitReportForApproval(state)
    assertEquals("BORRADOR", blockedSubmit.report?.authStatus)

    state = state.copy(photos = dummyPhotos(items.size))
    state = ExpenseDemoReducer.submitReportForApproval(state)
    assertEquals("PENDIENTE_SUPERVISOR", state.report?.authStatus)
    assertEquals(7, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 7: Supervisor V°B° (2nd sig) -> MUST NOT debit Demo Wallet yet
    state = ExpenseDemoReducer.supervisorApproveReport(state)
    assertEquals("APROBADA_SUPERVISOR_POR_ENVIAR", state.report?.authStatus)
    assertEquals(150000.0, state.wallet.balanceClp, 0.01)
    assertEquals(false, state.report?.walletDebited)

    // Supervisor sends PDFs to Contabilidad -> Step 8
    val rendId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = false)
    assertTrue(rendId.startsWith("TEST-REND-"))
    state = ExpenseDemoReducer.markReportSentToAccounting(state, dispatchId = rendId)
    assertEquals("PENDIENTE_CONTABILIDAD", state.report?.authStatus)
    assertEquals(8, ExpenseDemoReducer.computeCurrentStep(state))

    // Test rejection at Contabilidad -> notifies chain, leaves wallet untouched
    val rejectedAcc = ExpenseDemoReducer.rejectReportAtStage(state, "CONTABILIDAD", "Falta DJ")
    assertEquals("RECHAZADA_CONTABILIDAD", rejectedAcc.report?.authStatus)
    assertEquals(150000.0, rejectedAcc.wallet.balanceClp, 0.01)
    assertEquals(3, rejectedAcc.rejectionNotices.first().chainEmails.size)

    // Step 8: Contabilidad reviews & assigns DEMO-REN-2026-001 (STILL NO debit)
    state = ExpenseDemoReducer.accountingApproveReport(state, todayIso = "2026-12-23")
    assertEquals("CONFORME_CONTABILIDAD_POR_ENVIAR", state.report?.authStatus)
    assertEquals("CONFORME_CONTABILIDAD", state.report?.accountingStatus)
    assertEquals("DEMO-REN-2026-001", state.report?.rendicionNumber)
    assertEquals(150000.0, state.wallet.balanceClp, 0.01)
    assertEquals(false, state.report?.walletDebited)

    // Contabilidad sends to Finanzas -> Step 9
    state = ExpenseDemoReducer.markReportSentToFinance(state, dispatchId = "SKIP-EMAIL")
    assertEquals("PENDIENTE_FINANZAS", state.report?.authStatus)
    assertEquals(9, ExpenseDemoReducer.computeCurrentStep(state))

    // Test rejection at Finanzas -> 4-role chain notice, zero wallet debit
    val rejectedFin = ExpenseDemoReducer.rejectReportAtStage(state, "FINANZAS", "Boleta sin folio")
    assertEquals("RECHAZADA_FINANZAS", rejectedFin.report?.authStatus)
    assertEquals(150000.0, rejectedFin.wallet.balanceClp, 0.01)
    assertEquals(4, rejectedFin.rejectionNotices.first().chainEmails.size)

    // Step 9 (Variant A - DEVOLUCION): Finanzas approves ($110k spent vs $150k -> $40k excess) & demands return
    state = ExpenseDemoReducer.financeApproveAndDebitReport(
      state = state,
      underSpendChoice = "DEVOLUCION",
      todayIso = "2026-12-23",
    )
    assertEquals("PENDIENTE_DEVOLUCION_TRABAJADOR", state.report?.authStatus)
    assertEquals("DEVOLUCION", state.report?.settlementType)
    assertEquals("PENDIENTE_TRABAJADOR", state.report?.returnStatus)
    assertEquals(40000.0, state.report?.returnRequestedAmount ?: 0.0, 0.01)
    assertEquals(true, state.report?.walletDebited)
    assertEquals(40000.0, state.wallet.balanceClp, 0.01)
    assertEquals(110000.0, state.wallet.totalDebitedClp, 0.01)

    // Worker signs & uploads return transfer proof -> passes DIRECTLY to Contabilidad Archivo (PENDIENTE_ARCHIVO)
    state = ExpenseDemoReducer.submitDemoReturnProof(
      state = state,
      returnReceiptDataUrl = "data:image/jpeg;base64,RETURNPROOF",
      returnDateIso = "2026-12-24",
    )
    assertEquals("PENDIENTE_ARCHIVO", state.report?.authStatus)
    assertEquals("DEVOLUCION_ENVIADA", state.report?.returnStatus)
    assertEquals("PENDIENTE_ARCHIVO", state.report?.accountingArchiveStatus)

    // Step 9 -> Step 10: Send PDF package to Contabilidad Archivo
    state = ExpenseDemoReducer.markReportSentToArchive(state, dispatchId = rendId)
    assertEquals("PENDIENTE_ARCHIVO", state.report?.authStatus)
    assertEquals(10, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 10: Contabilidad archives & closes
    state = ExpenseDemoReducer.accountingArchiveAndCloseReport(state)
    assertEquals("ARCHIVADA_CERRADA", state.report?.authStatus)
    assertEquals("ARCHIVADA_CERRADA", state.report?.accountingArchiveStatus)
    assertEquals("ENVIADO", state.report?.sentStatus)

    // Rewind from Step 10 back to PENDIENTE_FINANZAS reverts wallet debit cleanly
    var rewound = ExpenseDemoReducer.rewindReportStep(state) // -> PENDIENTE_ARCHIVO
    assertEquals("PENDIENTE_ARCHIVO", rewound.report?.authStatus)
    rewound = ExpenseDemoReducer.rewindReportStep(rewound) // -> PENDIENTE_DEVOLUCION_TRABAJADOR
    assertEquals("PENDIENTE_DEVOLUCION_TRABAJADOR", rewound.report?.authStatus)
    rewound = ExpenseDemoReducer.rewindReportStep(rewound) // -> PENDIENTE_FINANZAS (reverts debit)
    assertEquals("PENDIENTE_FINANZAS", rewound.report?.authStatus)
    assertEquals(false, rewound.report?.walletDebited)
    assertEquals(150000.0, rewound.wallet.balanceClp, 0.01)
    assertEquals(0.0, rewound.wallet.totalDebitedClp, 0.01)

    // Jump back to Step 2 reverts both report and advance credit back to $0
    val jumpedTo2 = ExpenseDemoReducer.jumpToStep(state, 2)
    assertEquals(2, ExpenseDemoReducer.computeCurrentStep(jumpedTo2))
    assertEquals(0.0, jumpedTo2.wallet.balanceClp, 0.01)
    assertEquals(0.0, jumpedTo2.wallet.totalCreditedClp, 0.01)
    assertEquals(null, jumpedTo2.report)

    // Variant B - MANTENER_EN_BILLETERA keeps remaining $40,000 in wallet and starts new cycle cleanly
    val mantState = ExpenseDemoReducer.financeApproveAndDebitReport(
      state = rewound,
      underSpendChoice = "MANTENER_EN_BILLETERA",
      todayIso = "2026-12-23",
    )
    assertEquals("APROBADA_FINANZAS_POR_ENVIAR", mantState.report?.authStatus)
    assertEquals("MANTENER_EN_BILLETERA", mantState.report?.settlementType)
    assertEquals("MANTENIDO_EN_BILLETERA", mantState.report?.returnStatus)
    val nextCycle = ExpenseDemoReducer.startNewReportKeepingWallet(mantState)
    assertEquals(40000.0, nextCycle.wallet.balanceClp, 0.01)
    assertEquals(null, nextCycle.report)
  }

  @Test
  fun configuredVercelApiUrlResolvesCleanly() {
    assertEquals(
      "https://core-tec-avances.vercel.app",
      ExpenseDispatchOutbox.resolveConfiguredApiBaseUrl("https://core-tec-avances.vercel.app/"),
    )
    assertEquals(
      "",
      ExpenseDispatchOutbox.resolveConfiguredApiBaseUrl("https://tu-proyecto.vercel.app"),
    )
  }

  @Test
  fun correlativeNumberingYearRolloverOutOfCycleAndPdfFileNaming() {
    assertEquals("REN-2026-001", formatRendicionNumber(2026, 1))
    assertEquals("REN-2026-002", formatRendicionNumber(2026, 2))
    assertEquals("REN-2027-001", formatRendicionNumber(2027, 1))
    assertEquals("DEMO-REN-2026-001", formatDemoRendicionNumber(2026, 1))
    assertEquals("DEMO-REN-2027-001", formatDemoRendicionNumber(2027, 1))
    assertEquals(2027, resolveRendicionYearFromIso("2027-01-04"))

    assertFalse(isExpenseItemOutOfCycle("2026-12-15", "2026-12-01", "2026-12-31"))
    assertTrue(isExpenseItemOutOfCycle("2026-11-29", "2026-12-01", "2026-12-31"))
    assertTrue(isExpenseItemOutOfCycle("2027-01-02", "2026-12-01", "2026-12-31"))

    var d = ExpenseDemoReducer.createEmpty(
      userEmail = "platinum@core-tec.cl",
      userName = "Admin Platinum",
      defaultProjectName = "Cururos",
    )
    d = ExpenseDemoReducer.createDemoAdvance(d, amount = 200000.0, reason = "Demo", projectName = "Cururos")
    d = ExpenseDemoReducer.supervisorApproveAdvance(d)
    d = ExpenseDemoReducer.markAdvanceSentToFinance(d, "SKIP-EMAIL")
    d = ExpenseDemoReducer.financeApproveAdvance(d)
    d = ExpenseDemoReducer.markAdvanceSentToAccounting(d, "SKIP-EMAIL")
    d = ExpenseDemoReducer.accountingApproveAndCredit(d)

    fun runReportThroughAccounting(stateIn: com.example.model.ExpenseDemoState, dateIso: String): com.example.model.ExpenseDemoState {
      val items = ExpenseDemoReducer.buildDefaultDemoItems(dateIso)
      var s = ExpenseDemoReducer.upsertDemoReport(state = stateIn, items = items, todayIso = dateIso)
        .copy(photos = dummyPhotos(items.size))
      s = ExpenseDemoReducer.submitReportForApproval(s, todayIso = dateIso)
      val assignedAtSubmit = s.report?.rendicionNumber.orEmpty()
      assertTrue(assignedAtSubmit.startsWith("DEMO-REN-"))
      s = ExpenseDemoReducer.supervisorApproveReport(s, todayIso = dateIso)
      assertEquals(assignedAtSubmit, s.report?.rendicionNumber ?: "")
      s = ExpenseDemoReducer.markReportSentToAccounting(s, "SKIP-EMAIL")
      assertEquals(assignedAtSubmit, s.report?.rendicionNumber ?: "")
      return ExpenseDemoReducer.accountingApproveReport(s, todayIso = dateIso)
    }

    d = runReportThroughAccounting(d, "2026-12-24")
    assertEquals("DEMO-REN-2026-001", d.report?.rendicionNumber)
    assertEquals(1, d.demoRendicionSeqByYear["2026"])

    // Rewind all the way back to BORRADOR clears DEMO-REN-2026-001 & restores demo counter cleanly
    var rw = ExpenseDemoReducer.rewindReportStep(d) // -> PENDIENTE_CONTABILIDAD
    assertEquals("DEMO-REN-2026-001", rw.report?.rendicionNumber)
    rw = ExpenseDemoReducer.rewindReportStep(rw) // -> APROBADA_SUPERVISOR_POR_ENVIAR
    rw = ExpenseDemoReducer.rewindReportStep(rw) // -> PENDIENTE_SUPERVISOR
    rw = ExpenseDemoReducer.rewindReportStep(rw) // -> BORRADOR
    assertEquals("BORRADOR", rw.report?.authStatus)
    assertEquals("", rw.report?.rendicionNumber)
    assertEquals(0, rw.demoRendicionSeqByYear["2026"])

    // Second 2026 demo report -> DEMO-REN-2026-002
    var d2 = ExpenseDemoReducer.startNewReportKeepingWallet(d)
    d2 = runReportThroughAccounting(d2, "2026-12-30")
    assertEquals("DEMO-REN-2026-002", d2.report?.rendicionNumber)

    // Year rollover -> DEMO-REN-2027-001
    var d3 = ExpenseDemoReducer.startNewReportKeepingWallet(d2)
    d3 = runReportThroughAccounting(d3, "2027-01-03")
    assertEquals("DEMO-REN-2027-001", d3.report?.rendicionNumber)

    // PDF naming conventions (ADM-PR-02 100% PDF)
    val report = ExpenseReport(
      id = "rep_01",
      workerName = "Víctor Hugo",
      userEmail = "victor@core-tec.cl",
      periodFrom = "2026-12-01",
      periodTo = "2026-12-24",
      rendicionNumber = "REN-2026-001",
    )
    assertEquals("Rendicion_Victor_Hugo_2026-12_firmas.pdf", ExpensePdfExporter.buildRendicionPdfFileName(report, "firmas"))
    assertEquals("Rendicion_Victor_Hugo_2026-12_documentos.pdf", ExpensePdfExporter.buildRendicionPdfFileName(report, "documentos"))
    assertEquals("Rendicion_Victor_Hugo_2026-12_devolucion.pdf", ExpensePdfExporter.buildRendicionPdfFileName(report, "devolucion"))
    assertEquals("Rendicion_Victor_Hugo_2026-12_reembolso.pdf", ExpensePdfExporter.buildRendicionPdfFileName(report, "reembolso"))
    assertEquals(
      "DEMO_Rendicion_Victor_Hugo_2026-12_firmas.pdf",
      ExpensePdfExporter.buildRendicionPdfFileName(report, "firmas", isDemoOverride = true),
    )

    val adv = ExpenseAdvanceRequest(
      id = "adv_01",
      requesterName = "Ana Muñoz",
      requesterEmail = "ana@core-tec.cl",
      transferDateIso = "2026-12-20",
      status = ExpenseAdvanceStatus.CONTABILIZADA_APROBADA.name,
    )
    assertEquals("Anticipo_Ana_Munoz_2026-12_firmas.pdf", ExpensePdfExporter.buildAnticipoPdfFileName(adv))
    assertEquals("DEMO_Anticipo_Ana_Munoz_2026-12_firmas.pdf", ExpensePdfExporter.buildAnticipoPdfFileName(adv, isDemoOverride = true))
  }

  @Test
  fun section5HierarchyAndSection12AdvanceEligibilityRules() {
    val settings = WorkspaceExpenseSettings(
      financeHeadEmail = "eyubith.solano@core-tec.cl",
      accountingHeadEmail = "jocelyn.nunez@core-tec.cl",
      ownerHeadEmail = "dueno@core-tec.cl",
    )
    val project = Project(
      id = "p1",
      name = "Cururos",
      ownerEmail = "dueno@core-tec.cl",
      supervisorEmails = listOf("sup@core-tec.cl"),
      adminEmails = listOf("ops@core-tec.cl"),
      adminTiers = mapOf("ops@core-tec.cl" to AdminTier.PLATINUM.name),
    )
    val profiles = listOf(
      WorkerProfile(email = "sup@core-tec.cl", displayName = "Supervisor Uno", role = CollaboratorRole.SUPERVISOR.name),
      WorkerProfile(email = "ops@core-tec.cl", displayName = "Ops Manager", role = CollaboratorRole.ADMIN.name, adminTier = AdminTier.PLATINUM.name),
      WorkerProfile(email = "dueno@core-tec.cl", displayName = "Jefe Dueño", role = CollaboratorRole.OWNER.name),
      WorkerProfile(email = "eyubith.solano@core-tec.cl", displayName = "Jefa Finanzas", role = CollaboratorRole.ADMIN.name, adminTier = AdminTier.CORPORATE.name),
    )
    val cfg = WorkspaceAdminsConfig(platinumEmails = listOf("ops@core-tec.cl"))

    // 1. Supervisor -> Ops manager (Encargado de Operaciones)
    val supRes = resolveExpenseSuperiorCandidates(
      currentUserEmail = "sup@core-tec.cl",
      currentUserUid = "u_sup",
      effectiveRole = CollaboratorRole.SUPERVISOR,
      effectiveAdminTier = null,
      isBodegueroEffective = false,
      selectedProject = project,
      allProjects = listOf(project),
      workerProfiles = profiles,
      workspaceAdminsConfig = cfg,
      expenseSettings = settings,
    )
    assertTrue(supRes.candidates.any { it.email == "ops@core-tec.cl" })

    // 2. Encargado de Operaciones / Finanzas -> ownerHeadEmail first
    val opsRes = resolveExpenseSuperiorCandidates(
      currentUserEmail = "ops@core-tec.cl",
      currentUserUid = "u_ops",
      effectiveRole = CollaboratorRole.ADMIN,
      effectiveAdminTier = AdminTier.PLATINUM,
      isBodegueroEffective = false,
      selectedProject = project,
      allProjects = listOf(project),
      workerProfiles = profiles,
      workspaceAdminsConfig = cfg,
      expenseSettings = settings,
    )
    assertEquals("dueno@core-tec.cl", opsRes.candidates.firstOrNull()?.email)

    // 3. ownerHeadEmail -> financeHeadEmail first
    val ownerRes = resolveExpenseSuperiorCandidates(
      currentUserEmail = "dueno@core-tec.cl",
      currentUserUid = "u_owner",
      effectiveRole = CollaboratorRole.OWNER,
      effectiveAdminTier = AdminTier.PLATINUM,
      isBodegueroEffective = false,
      selectedProject = project,
      allProjects = listOf(project),
      workerProfiles = profiles,
      workspaceAdminsConfig = cfg,
      expenseSettings = settings,
    )
    assertEquals("eyubith.solano@core-tec.cl", ownerRes.candidates.firstOrNull()?.email)

    // Section 12: > 2 unsettled advances blocks new advance
    val twoAdvances = listOf(
      ExpenseAdvanceRequest(id = "a1", requesterEmail = "tech@core-tec.cl", status = ExpenseAdvanceStatus.PENDIENTE_SUPERVISOR.name, amount = 50000.0),
      ExpenseAdvanceRequest(id = "a2", requesterEmail = "tech@core-tec.cl", status = ExpenseAdvanceStatus.ENVIADA_A_FINANZAS.name, amount = 50000.0),
    )
    assertTrue(checkAdvanceEligibility("tech@core-tec.cl", "u_tech", twoAdvances, emptyList()).allowed)

    val threeAdvances = twoAdvances + ExpenseAdvanceRequest(
      id = "a3",
      requesterEmail = "tech@core-tec.cl",
      status = ExpenseAdvanceStatus.CONTABILIZADA_APROBADA.name,
      amount = 50000.0,
    )
    val blocked3 = checkAdvanceEligibility("tech@core-tec.cl", "u_tech", threeAdvances, emptyList(), walletBalance = 50000.0)
    assertFalse(blocked3.allowed)
    assertEquals(3, blocked3.unsettledAdvanceCount)

    // Section 12: pending DEVOLUCION blocks new advance even with 0 advances
    val pendingReturnAuth = listOf(
      ExpenseAuthorizationRequest(
        id = "auth_ret",
        reportId = "rep_ret",
        requesterEmail = "tech@core-tec.cl",
        settlementType = "DEVOLUCION",
        returnStatus = "PENDIENTE_TRABAJADOR",
      ),
    )
    val blockedRet = checkAdvanceEligibility("tech@core-tec.cl", "u_tech", emptyList(), pendingReturnAuth)
    assertFalse(blockedRet.allowed)
    assertEquals(1, blockedRet.pendingReturnCount)
  }
}
