package com.example

import com.example.data.ExpenseDispatchOutbox
import com.example.model.ExpenseDemoReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseDemoSandboxTest {

  @Test
  fun fullNineStepLifecycleDebitsOnlyAtAccountingAndSupportsRewindAndRejections() {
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

    // Step 3: Skip email to Finance (verifies SKIP-EMAIL path)
    state = ExpenseDemoReducer.markAdvanceSentToFinance(state, dispatchId = "SKIP-EMAIL")
    assertEquals("SKIP-EMAIL", state.advance?.financeDispatchId)
    assertEquals(4, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 4: Finance signs (3rd sig) and sends to Accounting
    state = ExpenseDemoReducer.financeApproveAdvance(state)
    val accId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = true)
    assertTrue(accId.startsWith("TEST-ANT-"))
    state = ExpenseDemoReducer.markAdvanceSentToAccounting(state, dispatchId = accId)
    assertEquals(5, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 5: Accounting approves and credits +$150,000 to Demo Wallet
    state = ExpenseDemoReducer.accountingApproveAndCredit(state)
    assertEquals(150000.0, state.wallet.balanceClp, 0.01)
    assertEquals(150000.0, state.wallet.totalCreditedClp, 0.01)
    assertEquals(6, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 6: Load 2 default sample items ($65,000 + $45,000 = $110,000) & submit
    val items = ExpenseDemoReducer.buildDefaultDemoItems("2026-12-23")
    assertEquals(2, items.size)
    state = ExpenseDemoReducer.upsertDemoReport(state, items = items, todayIso = "2026-12-23")
    state = ExpenseDemoReducer.submitReportForApproval(state)
    assertEquals(7, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 7: Supervisor approves (2nd sig) -> MUST NOT debit Demo Wallet yet
    state = ExpenseDemoReducer.supervisorApproveReport(state)
    assertEquals("APROBADA_SUPERVISOR_POR_ENVIAR", state.report?.authStatus)
    assertEquals(150000.0, state.wallet.balanceClp, 0.01)
    assertEquals(false, state.report?.walletDebited)

    // Skip email to Finanzas -> Step 8
    state = ExpenseDemoReducer.markReportSentToFinance(state, dispatchId = "SKIP-EMAIL")
    assertEquals("ENVIADA_A_FINANZAS", state.report?.authStatus)
    assertEquals(8, ExpenseDemoReducer.computeCurrentStep(state))

    // Test rejection at Finanzas -> notifies chain, leaves wallet untouched
    val rejectedFin = ExpenseDemoReducer.rejectReportAtStage(state, "FINANZAS", "Boleta sin folio")
    assertEquals("RECHAZADA_FINANZAS", rejectedFin.report?.authStatus)
    assertEquals(150000.0, rejectedFin.wallet.balanceClp, 0.01)
    assertEquals("RENDICION_FINANZAS", rejectedFin.rejectionNotices.first().stage)

    // Step 8: Finanzas approves (3rd sig) -> STILL MUST NOT debit Demo Wallet
    state = ExpenseDemoReducer.financeApproveReport(state)
    assertEquals("APROBADA_FINANZAS_POR_ENVIAR", state.report?.authStatus)
    assertEquals(150000.0, state.wallet.balanceClp, 0.01)
    assertEquals(false, state.report?.walletDebited)

    // Send/Skip to Contabilidad -> Step 9
    val rendId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = false)
    assertTrue(rendId.startsWith("TEST-REND-"))
    state = ExpenseDemoReducer.markReportSentToAccounting(state, dispatchId = rendId)
    assertEquals("ENVIADA_A_CONTABILIDAD", state.report?.authStatus)
    assertEquals(9, ExpenseDemoReducer.computeCurrentStep(state))

    // Test rejection at Contabilidad -> 4-role chain notice, zero wallet debit
    val rejectedAcc = ExpenseDemoReducer.rejectReportAtStage(state, "CONTABILIDAD", "Falta foto respaldo")
    assertEquals("RECHAZADA_CONTABILIDAD", rejectedAcc.report?.authStatus)
    assertEquals(150000.0, rejectedAcc.wallet.balanceClp, 0.01)
    assertEquals(4, rejectedAcc.rejectionNotices.first().chainEmails.size)

    // Step 9: Contabilidad approves -> ONLY NOW debits $110,000, preserves $40,000 remainder
    state = ExpenseDemoReducer.accountingApproveAndDebitReport(state)
    assertEquals("CONTABILIZADA_APROBADA", state.report?.authStatus)
    assertEquals(40000.0, state.wallet.balanceClp, 0.01)
    assertEquals(110000.0, state.wallet.totalDebitedClp, 0.01)
    assertEquals(true, state.report?.walletDebited)
    assertEquals(110000.0, state.report?.appliedFromWallet ?: 0.0, 0.01)
    assertEquals(40000.0, state.report?.remainingWalletBalance ?: 0.0, 0.01)
    assertEquals(0.0, state.report?.reimbursableDifference ?: -1.0, 0.01)
    assertEquals(9, ExpenseDemoReducer.computeCurrentStep(state))

    // Rewind 1 step restores $150,000 cleanly
    val rewoundReport = ExpenseDemoReducer.rewindReportStep(state)
    assertEquals("ENVIADA_A_CONTABILIDAD", rewoundReport.report?.authStatus)
    assertEquals(150000.0, rewoundReport.wallet.balanceClp, 0.01)
    assertEquals(0.0, rewoundReport.wallet.totalDebitedClp, 0.01)
    assertEquals(false, rewoundReport.report?.walletDebited)

    // Jump back to Step 2 reverts both report debit and advance credit back to $0
    val jumpedTo2 = ExpenseDemoReducer.jumpToStep(state, 2)
    assertEquals(2, ExpenseDemoReducer.computeCurrentStep(jumpedTo2))
    assertEquals(0.0, jumpedTo2.wallet.balanceClp, 0.01)
    assertEquals(0.0, jumpedTo2.wallet.totalCreditedClp, 0.01)
    assertEquals(null, jumpedTo2.report)

    // Start new report cycle preserving $40,000 remainder
    val nextCycle = ExpenseDemoReducer.startNewReportKeepingWallet(state)
    assertEquals(40000.0, nextCycle.wallet.balanceClp, 0.01)
    assertEquals(null, nextCycle.report)

    // Mark final report email sent
    state = ExpenseDemoReducer.markReportSent(state, dispatchId = rendId, sentStatus = "ENVIADO")
    assertEquals("ENVIADO", state.report?.sentStatus)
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
}
