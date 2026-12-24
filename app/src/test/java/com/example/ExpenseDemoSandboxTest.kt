package com.example

import com.example.data.ExpenseDispatchOutbox
import com.example.model.ExpenseDemoReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseDemoSandboxTest {

  @Test
  fun fullEightStepLifecycleUpdatesIsolatedDemoWalletAndPreservesRemainder() {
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

    // Step 3: Sent to Finance
    val finId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = true)
    assertTrue(finId.startsWith("TEST-ANT-"))
    state = ExpenseDemoReducer.markAdvanceSentToFinance(state, dispatchId = finId)
    assertEquals(4, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 4: Finance signs (3rd sig) and sends to Accounting
    state = ExpenseDemoReducer.financeApproveAdvance(state)
    val accId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = true)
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

    // Step 7: Supervisor approves -> debits $110,000, preserves $40,000 remainder
    state = ExpenseDemoReducer.supervisorApproveAndDebitReport(state)
    assertEquals(40000.0, state.wallet.balanceClp, 0.01)
    assertEquals(110000.0, state.wallet.totalDebitedClp, 0.01)
    assertEquals(110000.0, state.report?.appliedFromWallet ?: 0.0, 0.01)
    assertEquals(40000.0, state.report?.remainingWalletBalance ?: 0.0, 0.01)
    assertEquals(0.0, state.report?.reimbursableDifference ?: -1.0, 0.01)
    assertEquals(8, ExpenseDemoReducer.computeCurrentStep(state))

    // Step 8: Mark final report email sent
    val rendId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = false)
    assertTrue(rendId.startsWith("TEST-REND-"))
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
