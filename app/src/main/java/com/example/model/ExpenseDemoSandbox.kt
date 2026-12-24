package com.example.model

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

private const val DEMO_FALLBACK_TINY_PNG =
  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="

data class DemoWalletTx(
  val id: String,
  val type: String, // ANTICIPO_APROBADO | RENDICION_APROBADA
  val amountClp: Double,
  val balanceAfterClp: Double,
  val referenceId: String,
  val projectName: String,
  val note: String,
  val actorEmail: String,
  val createdAtMillis: Long,
)

data class DemoWalletState(
  val balanceClp: Double = 0.0,
  val totalCreditedClp: Double = 0.0,
  val totalDebitedClp: Double = 0.0,
  val transactions: List<DemoWalletTx> = emptyList(),
)

data class DemoAdvanceState(
  val id: String,
  val requesterEmail: String,
  val requesterName: String,
  val requesterRut: String,
  val requesterRole: String,
  val projectName: String,
  val amount: Double,
  val reason: String,
  val status: String, // PENDIENTE_SUPERVISOR | APROBADA_SUPERVISOR_POR_ENVIAR | ENVIADA_A_FINANZAS | APROBADA_FINANZAS_POR_ENVIAR | ENVIADA_A_CONTABILIDAD | CONTABILIZADA_APROBADA | RECHAZADA_*
  val requesterSignatureDataUrl: String,
  val approverName: String,
  val approverSignatureDataUrl: String = "",
  val supervisorApprovedDateIso: String = "",
  val sentToFinanceAtMillis: Long = 0L,
  val financeDispatchId: String = "",
  val financeHeadName: String = "Jefa de Finanzas (Rol Demo)",
  val financeSignatureDataUrl: String = "",
  val financeApprovedDateIso: String = "",
  val sentToAccountingAtMillis: Long = 0L,
  val accountingDispatchId: String = "",
  val accountingHeadName: String = "Jefa de Contabilidad (Rol Demo)",
  val accountingResolvedDateIso: String = "",
  val walletCredited: Boolean = false,
  val rejectionComment: String = "",
  val requestedAtMillis: Long = System.currentTimeMillis(),
) {
  fun toExpenseAdvanceRequest(testEmail: String): ExpenseAdvanceRequest {
    val cleanEmail = testEmail.trim().lowercase(Locale.ROOT)
    return ExpenseAdvanceRequest(
      id = id,
      requesterUid = "demo_platinum_uid",
      requesterEmail = cleanEmail,
      requesterName = requesterName,
      requesterRut = requesterRut,
      requesterRole = requesterRole,
      projectId = "demo_project",
      projectName = projectName,
      amount = amount,
      reason = reason,
      status = status,
      requesterSignatureDataUrl = requesterSignatureDataUrl,
      approverEmail = cleanEmail,
      approverName = approverName,
      approverSignatureDataUrl = approverSignatureDataUrl,
      supervisorResolvedDateIso = supervisorApprovedDateIso,
      sentToFinanceAtMillis = sentToFinanceAtMillis,
      financeHeadEmail = cleanEmail,
      financeHeadName = financeHeadName,
      financeSignatureDataUrl = financeSignatureDataUrl,
      financeResolvedDateIso = financeApprovedDateIso,
      sentToAccountingAtMillis = sentToAccountingAtMillis,
      accountingHeadEmail = cleanEmail,
      accountingHeadName = accountingHeadName,
      accountingResolvedDateIso = accountingResolvedDateIso,
      walletCredited = walletCredited,
      rejectionComment = rejectionComment,
      requestedAtMillis = requestedAtMillis,
    )
  }
}

data class DemoReportState(
  val id: String,
  val userEmail: String,
  val workerName: String,
  val workerRut: String,
  val workerRole: String,
  val projectName: String,
  val periodFrom: String,
  val periodTo: String,
  val submissionDate: String,
  val advanceAmount: Double,
  val appliedFromWallet: Double,
  val remainingWalletBalance: Double,
  val reimbursableDifference: Double,
  val workerSignatureDataUrl: String,
  val approverName: String,
  val approverSignatureDataUrl: String = "",
  val resolvedDateIso: String = "",
  val sentToFinanceAtMillis: Long = 0L,
  val financeDispatchId: String = "",
  val financeHeadName: String = "Jefa de Finanzas (Rol Demo)",
  val financeSignatureDataUrl: String = "",
  val financeApprovedDateIso: String = "",
  val sentToAccountingAtMillis: Long = 0L,
  val accountingDispatchId: String = "",
  val accountingHeadName: String = "Jefa de Contabilidad (Rol Demo)",
  val accountingResolvedDateIso: String = "",
  // BORRADOR | PENDIENTE_SUPERVISOR | APROBADA_SUPERVISOR_POR_ENVIAR | ENVIADA_A_FINANZAS | APROBADA_FINANZAS_POR_ENVIAR | ENVIADA_A_CONTABILIDAD | CONTABILIZADA_APROBADA | RECHAZADA_*
  val authStatus: String = "BORRADOR",
  val walletDebited: Boolean = false,
  val debitedAmount: Double = 0.0,
  val sentStatus: String = "NONE", // NONE | EN_COLA | ENVIADO | ERROR
  val dispatchId: String = "",
  val sentAtMillis: Long = 0L,
  val rejectionComment: String = "",
  val items: List<ExpenseReportItem> = emptyList(),
) {
  val totalAmount: Double
    get() = items.sumOf { it.amount }

  fun toExpenseReport(): ExpenseReport = ExpenseReport(
    id = id,
    userId = "demo_platinum_uid",
    userEmail = userEmail,
    workerName = workerName,
    workerRut = workerRut,
    workerRole = workerRole,
    projectName = projectName,
    periodFrom = periodFrom,
    periodTo = periodTo,
    submissionDate = submissionDate,
    advanceAmount = advanceAmount,
    includeSignature = true,
    status = if (sentStatus == "ENVIADO" || authStatus == "CONTABILIZADA_APROBADA") {
      ExpenseReportStatus.ENVIADA.name
    } else {
      ExpenseReportStatus.BORRADOR.name
    },
    items = items,
  )
}

data class DemoReceiptPhoto(
  val id: String,
  val itemNumber: Int,
  val fileName: String,
  val localPath: String,
  val sizeBytes: Long = 0L,
  val isSample: Boolean = true,
)

data class DemoRejectionNotice(
  val id: String,
  val stage: String,
  val comment: String,
  val chainEmails: List<String>,
  val timestampMillis: Long,
)

data class ExpenseDemoState(
  val testEmail: String = "",
  val workerName: String = "Usuario Demo",
  val workerRut: String = "12.345.678-9",
  val workerRole: String = "Administrador Platinum",
  val defaultProjectName: String = "Proyecto Demo CORE-TEC",
  val wallet: DemoWalletState = DemoWalletState(),
  val advance: DemoAdvanceState? = null,
  val report: DemoReportState? = null,
  val photos: List<DemoReceiptPhoto> = emptyList(),
  val rejectionNotices: List<DemoRejectionNotice> = emptyList(),
)

object ExpenseDemoReducer {

  fun generateDemoDispatchId(isAdvance: Boolean, nowMillis: Long = System.currentTimeMillis()): String {
    val prefix = if (isAdvance) "TEST-ANT" else "TEST-REND"
    val datePart = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMillis))
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val rand = buildString {
      repeat(4) {
        append(alphabet[(Math.random() * alphabet.length).toInt().coerceIn(0, alphabet.lastIndex)])
      }
    }
    return "$prefix-$datePart-$rand"
  }

  fun createEmpty(
    userEmail: String = "",
    userName: String = "",
    workerRut: String = "",
    workerRole: String = "Administrador Platinum",
    defaultProjectName: String = "Proyecto Demo CORE-TEC",
  ): ExpenseDemoState {
    val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
    return ExpenseDemoState(
      testEmail = cleanEmail,
      workerName = userName.trim().ifBlank { cleanEmail.substringBefore('@').ifBlank { "Usuario Demo" } },
      workerRut = workerRut.trim().ifBlank { "12.345.678-9" },
      workerRole = workerRole.trim().ifBlank { "Administrador Platinum" },
      defaultProjectName = defaultProjectName.trim().ifBlank { "Proyecto Demo CORE-TEC" },
    )
  }

  fun computeCurrentStep(state: ExpenseDemoState): Int {
    val adv = state.advance
    val rep = state.report

    fun resolveReportStep(): Int {
      val r = rep ?: return 6
      return when {
        r.authStatus == "BORRADOR" || r.authStatus.startsWith("RECHAZADA") -> 6
        r.authStatus == "PENDIENTE_SUPERVISOR" || r.authStatus == "APROBADA_SUPERVISOR_POR_ENVIAR" -> 7
        r.authStatus == "ENVIADA_A_FINANZAS" || r.authStatus == "APROBADA_FINANZAS_POR_ENVIAR" -> 8
        r.authStatus == "ENVIADA_A_CONTABILIDAD" || r.authStatus == "CONTABILIZADA_APROBADA" -> 9
        else -> 6
      }
    }

    if (adv == null || adv.status.startsWith("RECHAZADA_")) {
      if (rep != null) return resolveReportStep()
      if (state.wallet.balanceClp > 0.0) return 6
      return 1
    }
    return when (adv.status) {
      "PENDIENTE_SUPERVISOR" -> 2
      "APROBADA_SUPERVISOR_POR_ENVIAR" -> 3
      "ENVIADA_A_FINANZAS", "APROBADA_FINANZAS_POR_ENVIAR" -> 4
      "ENVIADA_A_CONTABILIDAD" -> 5
      else -> resolveReportStep()
    }
  }

  fun createDemoAdvance(
    state: ExpenseDemoState,
    amount: Double = 150000.0,
    reason: String = "Peajes, combustible y alimentación en terreno (Demo)",
    projectName: String = "",
    requesterSignatureDataUrl: String = "",
    testEmail: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val cleanEmail = testEmail.trim().lowercase(Locale.ROOT).ifBlank { state.testEmail }
    val cleanAmount = amount.roundToInt().coerceAtLeast(1000).toDouble()
    val adv = DemoAdvanceState(
      id = "demo_adv_$nowMillis",
      requesterEmail = cleanEmail,
      requesterName = state.workerName,
      requesterRut = state.workerRut,
      requesterRole = state.workerRole,
      projectName = projectName.trim().ifBlank { state.defaultProjectName },
      amount = cleanAmount,
      reason = reason.trim().ifBlank { "Anticipo operacional de prueba" },
      status = "PENDIENTE_SUPERVISOR",
      requesterSignatureDataUrl = requesterSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
      approverName = "${state.workerName} (Rol Supervisor Demo)",
      requestedAtMillis = nowMillis,
    )
    return state.copy(testEmail = cleanEmail, advance = adv)
  }

  fun supervisorApproveAdvance(
    state: ExpenseDemoState,
    approverSignatureDataUrl: String = "",
    todayIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    if (adv.status != "PENDIENTE_SUPERVISOR") return state
    return state.copy(
      advance = adv.copy(
        status = "APROBADA_SUPERVISOR_POR_ENVIAR",
        approverSignatureDataUrl = approverSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
        supervisorApprovedDateIso = todayIso,
        rejectionComment = "",
      ),
    )
  }

  fun rejectAdvanceAtStage(
    state: ExpenseDemoState,
    stage: String,
    comment: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    val stageUpper = stage.trim().uppercase(Locale.ROOT)
    val nextStatus = when (stageUpper) {
      "CONTABILIDAD" -> "RECHAZADA_CONTABILIDAD"
      "FINANZAS" -> "RECHAZADA_FINANZAS"
      else -> "RECHAZADA_SUPERVISOR"
    }
    val cleanComment = comment.trim().ifBlank { "Rechazado en etapa $stageUpper (prueba demo)" }
    val notice = DemoRejectionNotice(
      id = "rej_$nowMillis",
      stage = "ANTICIPO_$stageUpper",
      comment = cleanComment,
      chainEmails = listOf(state.testEmail, "Supervisor (Demo)", "Finanzas (Demo)", "Contabilidad (Demo)").filter { it.isNotBlank() },
      timestampMillis = nowMillis,
    )
    return state.copy(
      advance = adv.copy(status = nextStatus, rejectionComment = cleanComment),
      rejectionNotices = (listOf(notice) + state.rejectionNotices).take(10),
    )
  }

  fun markAdvanceSentToFinance(
    state: ExpenseDemoState,
    dispatchId: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    return state.copy(
      advance = adv.copy(
        status = "ENVIADA_A_FINANZAS",
        sentToFinanceAtMillis = nowMillis,
        financeDispatchId = dispatchId.ifBlank { adv.financeDispatchId.ifBlank { "SKIP-EMAIL" } },
      ),
    )
  }

  fun financeApproveAdvance(
    state: ExpenseDemoState,
    financeSignatureDataUrl: String = "",
    todayIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    if (adv.status != "ENVIADA_A_FINANZAS") return state
    return state.copy(
      advance = adv.copy(
        status = "APROBADA_FINANZAS_POR_ENVIAR",
        financeSignatureDataUrl = financeSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
        financeApprovedDateIso = todayIso,
        rejectionComment = "",
      ),
    )
  }

  fun markAdvanceSentToAccounting(
    state: ExpenseDemoState,
    dispatchId: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    return state.copy(
      advance = adv.copy(
        status = "ENVIADA_A_CONTABILIDAD",
        sentToAccountingAtMillis = nowMillis,
        accountingDispatchId = dispatchId.ifBlank { adv.accountingDispatchId.ifBlank { "SKIP-EMAIL" } },
      ),
    )
  }

  fun accountingApproveAndCredit(
    state: ExpenseDemoState,
    todayIso: String = currentTodayDateKey(),
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    if (adv.status != "ENVIADA_A_CONTABILIDAD" || adv.walletCredited) return state
    val amount = adv.amount.coerceAtLeast(0.0)
    val newBalance = state.wallet.balanceClp + amount
    val tx = DemoWalletTx(
      id = "demo_cred_$nowMillis",
      type = "ANTICIPO_APROBADO",
      amountClp = amount,
      balanceAfterClp = newBalance,
      referenceId = adv.id,
      projectName = adv.projectName,
      note = "Anticipo contabilizado (Demo): ${adv.reason}",
      actorEmail = state.testEmail,
      createdAtMillis = nowMillis,
    )
    return state.copy(
      wallet = state.wallet.copy(
        balanceClp = newBalance,
        totalCreditedClp = state.wallet.totalCreditedClp + amount,
        transactions = listOf(tx) + state.wallet.transactions,
      ),
      advance = adv.copy(
        status = "CONTABILIZADA_APROBADA",
        accountingResolvedDateIso = todayIso,
        walletCredited = true,
      ),
    )
  }

  fun rewindAdvanceStep(state: ExpenseDemoState): ExpenseDemoState {
    val adv = state.advance ?: return state
    return when (adv.status) {
      "CONTABILIZADA_APROBADA" -> {
        val revertAmt = if (adv.walletCredited) adv.amount.coerceAtLeast(0.0) else 0.0
        state.copy(
          wallet = state.wallet.copy(
            balanceClp = (state.wallet.balanceClp - revertAmt).coerceAtLeast(0.0),
            totalCreditedClp = (state.wallet.totalCreditedClp - revertAmt).coerceAtLeast(0.0),
            transactions = state.wallet.transactions.filterNot {
              it.referenceId == adv.id && it.type == "ANTICIPO_APROBADO"
            },
          ),
          advance = adv.copy(
            status = "ENVIADA_A_CONTABILIDAD",
            accountingResolvedDateIso = "",
            walletCredited = false,
          ),
        )
      }
      "ENVIADA_A_CONTABILIDAD" -> state.copy(
        advance = adv.copy(
          status = "APROBADA_FINANZAS_POR_ENVIAR",
          sentToAccountingAtMillis = 0L,
          accountingDispatchId = "",
        ),
      )
      "APROBADA_FINANZAS_POR_ENVIAR" -> state.copy(
        advance = adv.copy(
          status = "ENVIADA_A_FINANZAS",
          financeSignatureDataUrl = "",
          financeApprovedDateIso = "",
        ),
      )
      "ENVIADA_A_FINANZAS" -> state.copy(
        advance = adv.copy(
          status = "APROBADA_SUPERVISOR_POR_ENVIAR",
          sentToFinanceAtMillis = 0L,
          financeDispatchId = "",
        ),
      )
      "APROBADA_SUPERVISOR_POR_ENVIAR" -> state.copy(
        advance = adv.copy(
          status = "PENDIENTE_SUPERVISOR",
          approverSignatureDataUrl = "",
          supervisorApprovedDateIso = "",
        ),
      )
      else -> state.copy(advance = null)
    }
  }

  fun buildDefaultDemoItems(todayIso: String = currentTodayDateKey()): List<ExpenseReportItem> = listOf(
    ExpenseReportItem(
      id = "demo_item_1",
      date = todayIso,
      docType = "Boleta",
      docNumber = "458921",
      vendor = "Copec Ruta 5 Norte",
      category = ExpenseCategory.COMBUSTIBLE.label,
      description = "Carga diésel camioneta faena (Demo)",
      amount = 65000.0,
      hasReceipt = true,
    ),
    ExpenseReportItem(
      id = "demo_item_2",
      date = todayIso,
      docType = "Boleta",
      docNumber = "112840",
      vendor = "Restaurant El Parque",
      category = ExpenseCategory.ALIMENTACION.label,
      description = "Colación cuadrilla terreno (Demo)",
      amount = 45000.0,
      hasReceipt = true,
    ),
  )

  fun upsertDemoReport(
    state: ExpenseDemoState,
    items: List<ExpenseReportItem>,
    projectName: String = "",
    workerSignatureDataUrl: String = "",
    todayIso: String = currentTodayDateKey(),
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val total = items.sumOf { it.amount }
    val walletApp = computeWalletApplication(state.wallet.balanceClp, total)
    val prev = state.report
    val nextReport = DemoReportState(
      id = prev?.id ?: "demo_rep_$nowMillis",
      userEmail = state.testEmail,
      workerName = state.workerName,
      workerRut = state.workerRut,
      workerRole = state.workerRole,
      projectName = projectName.trim().ifBlank { state.advance?.projectName ?: state.defaultProjectName },
      periodFrom = prev?.periodFrom ?: todayIso,
      periodTo = prev?.periodTo ?: todayIso,
      submissionDate = todayIso,
      advanceAmount = state.wallet.balanceClp,
      appliedFromWallet = walletApp.appliedFromWallet,
      remainingWalletBalance = walletApp.remainingWalletBalance,
      reimbursableDifference = walletApp.reimbursableDifference,
      workerSignatureDataUrl = workerSignatureDataUrl.ifBlank { prev?.workerSignatureDataUrl ?: DEMO_FALLBACK_TINY_PNG },
      approverName = "${state.workerName} (Rol Supervisor Demo)",
      approverSignatureDataUrl = prev?.approverSignatureDataUrl.orEmpty(),
      resolvedDateIso = prev?.resolvedDateIso.orEmpty(),
      sentToFinanceAtMillis = prev?.sentToFinanceAtMillis ?: 0L,
      financeDispatchId = prev?.financeDispatchId.orEmpty(),
      financeHeadName = prev?.financeHeadName ?: "Jefa de Finanzas (Rol Demo)",
      financeSignatureDataUrl = prev?.financeSignatureDataUrl.orEmpty(),
      financeApprovedDateIso = prev?.financeApprovedDateIso.orEmpty(),
      sentToAccountingAtMillis = prev?.sentToAccountingAtMillis ?: 0L,
      accountingDispatchId = prev?.accountingDispatchId.orEmpty(),
      accountingHeadName = prev?.accountingHeadName ?: "Jefa de Contabilidad (Rol Demo)",
      accountingResolvedDateIso = prev?.accountingResolvedDateIso.orEmpty(),
      authStatus = if (prev?.authStatus == "CONTABILIZADA_APROBADA") "CONTABILIZADA_APROBADA" else prev?.authStatus ?: "BORRADOR",
      walletDebited = prev?.walletDebited ?: false,
      debitedAmount = prev?.debitedAmount ?: 0.0,
      sentStatus = prev?.sentStatus ?: "NONE",
      dispatchId = prev?.dispatchId.orEmpty(),
      sentAtMillis = prev?.sentAtMillis ?: 0L,
      rejectionComment = prev?.rejectionComment.orEmpty(),
      items = items,
    )
    return state.copy(report = nextReport)
  }

  fun startNewReportKeepingWallet(state: ExpenseDemoState): ExpenseDemoState =
    state.copy(report = null, photos = emptyList())

  fun submitReportForApproval(state: ExpenseDemoState): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.items.isEmpty()) return state
    return state.copy(report = rep.copy(authStatus = "PENDIENTE_SUPERVISOR", rejectionComment = ""))
  }

  fun supervisorApproveReport(
    state: ExpenseDemoState,
    approverSignatureDataUrl: String = "",
    todayIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "PENDIENTE_SUPERVISOR") return state
    return state.copy(
      report = rep.copy(
        authStatus = "APROBADA_SUPERVISOR_POR_ENVIAR",
        approverSignatureDataUrl = approverSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
        resolvedDateIso = todayIso,
        rejectionComment = "",
      ),
    )
  }

  fun markReportSentToFinance(
    state: ExpenseDemoState,
    dispatchId: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    val cleanId = dispatchId.ifBlank { rep.financeDispatchId.ifBlank { "SKIP-EMAIL" } }
    return state.copy(
      report = rep.copy(
        authStatus = "ENVIADA_A_FINANZAS",
        sentToFinanceAtMillis = nowMillis,
        financeDispatchId = cleanId,
        dispatchId = cleanId,
      ),
    )
  }

  fun financeApproveReport(
    state: ExpenseDemoState,
    financeSignatureDataUrl: String = "",
    todayIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "ENVIADA_A_FINANZAS") return state
    return state.copy(
      report = rep.copy(
        authStatus = "APROBADA_FINANZAS_POR_ENVIAR",
        financeSignatureDataUrl = financeSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
        financeApprovedDateIso = todayIso,
        rejectionComment = "",
      ),
    )
  }

  fun markReportSentToAccounting(
    state: ExpenseDemoState,
    dispatchId: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    val cleanId = dispatchId.ifBlank { rep.accountingDispatchId.ifBlank { "SKIP-EMAIL" } }
    return state.copy(
      report = rep.copy(
        authStatus = "ENVIADA_A_CONTABILIDAD",
        sentToAccountingAtMillis = nowMillis,
        accountingDispatchId = cleanId,
        dispatchId = cleanId,
      ),
    )
  }

  fun accountingApproveAndDebitReport(
    state: ExpenseDemoState,
    todayIso: String = currentTodayDateKey(),
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "ENVIADA_A_CONTABILIDAD" || rep.walletDebited) return state
    val total = rep.totalAmount
    val walletApp = computeWalletApplication(state.wallet.balanceClp, total)
    val debit = walletApp.appliedFromWallet
    val newBalance = walletApp.remainingWalletBalance
    val nextTx = if (debit > 0.0) {
      listOf(
        DemoWalletTx(
          id = "demo_deb_$nowMillis",
          type = "RENDICION_APROBADA",
          amountClp = debit,
          balanceAfterClp = newBalance,
          referenceId = rep.id,
          projectName = rep.projectName,
          note = "Descuento contabilizado por rendición (Demo · ${rep.items.size} doc.)",
          actorEmail = state.testEmail,
          createdAtMillis = nowMillis,
        ),
      ) + state.wallet.transactions
    } else {
      state.wallet.transactions
    }
    return state.copy(
      wallet = state.wallet.copy(
        balanceClp = newBalance,
        totalDebitedClp = state.wallet.totalDebitedClp + debit,
        transactions = nextTx,
      ),
      report = rep.copy(
        authStatus = "CONTABILIZADA_APROBADA",
        accountingResolvedDateIso = todayIso,
        walletDebited = true,
        debitedAmount = debit,
        appliedFromWallet = debit,
        remainingWalletBalance = newBalance,
        reimbursableDifference = walletApp.reimbursableDifference,
      ),
    )
  }

  fun rejectReportAtStage(
    state: ExpenseDemoState,
    stage: String,
    comment: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    val stageUpper = stage.trim().uppercase(Locale.ROOT)
    val nextStatus = when (stageUpper) {
      "CONTABILIDAD" -> "RECHAZADA_CONTABILIDAD"
      "FINANZAS" -> "RECHAZADA_FINANZAS"
      else -> "RECHAZADA_SUPERVISOR"
    }
    val cleanComment = comment.trim().ifBlank { "Rendición observada/rechazada en $stageUpper (prueba demo)" }
    val chain = when (stageUpper) {
      "CONTABILIDAD" -> listOf(state.testEmail, "Supervisor (Demo)", "Finanzas (Demo)", "Contabilidad (Demo)")
      "FINANZAS" -> listOf(state.testEmail, "Supervisor (Demo)", "Finanzas (Demo)")
      else -> listOf(state.testEmail, "Supervisor (Demo)")
    }.filter { it.isNotBlank() }
    val notice = DemoRejectionNotice(
      id = "rej_rep_$nowMillis",
      stage = "RENDICION_$stageUpper",
      comment = cleanComment,
      chainEmails = chain,
      timestampMillis = nowMillis,
    )
    return state.copy(
      report = rep.copy(authStatus = nextStatus, rejectionComment = cleanComment),
      rejectionNotices = (listOf(notice) + state.rejectionNotices).take(10),
    )
  }

  fun rewindReportStep(state: ExpenseDemoState): ExpenseDemoState {
    val rep = state.report ?: return state
    return when (rep.authStatus) {
      "CONTABILIZADA_APROBADA" -> {
        val revertDebit = if (rep.walletDebited) rep.debitedAmount.coerceAtLeast(0.0) else 0.0
        state.copy(
          wallet = state.wallet.copy(
            balanceClp = state.wallet.balanceClp + revertDebit,
            totalDebitedClp = (state.wallet.totalDebitedClp - revertDebit).coerceAtLeast(0.0),
            transactions = state.wallet.transactions.filterNot {
              it.referenceId == rep.id && it.type == "RENDICION_APROBADA"
            },
          ),
          report = rep.copy(
            authStatus = "ENVIADA_A_CONTABILIDAD",
            accountingResolvedDateIso = "",
            walletDebited = false,
            debitedAmount = 0.0,
          ),
        )
      }
      "ENVIADA_A_CONTABILIDAD" -> state.copy(
        report = rep.copy(
          authStatus = "APROBADA_FINANZAS_POR_ENVIAR",
          sentToAccountingAtMillis = 0L,
          accountingDispatchId = "",
        ),
      )
      "APROBADA_FINANZAS_POR_ENVIAR" -> state.copy(
        report = rep.copy(
          authStatus = "ENVIADA_A_FINANZAS",
          financeSignatureDataUrl = "",
          financeApprovedDateIso = "",
        ),
      )
      "ENVIADA_A_FINANZAS" -> state.copy(
        report = rep.copy(
          authStatus = "APROBADA_SUPERVISOR_POR_ENVIAR",
          sentToFinanceAtMillis = 0L,
          financeDispatchId = "",
        ),
      )
      "APROBADA_SUPERVISOR_POR_ENVIAR" -> state.copy(
        report = rep.copy(
          authStatus = "PENDIENTE_SUPERVISOR",
          approverSignatureDataUrl = "",
          resolvedDateIso = "",
        ),
      )
      else -> state.copy(
        report = rep.copy(authStatus = "BORRADOR", rejectionComment = ""),
      )
    }
  }

  fun jumpToStep(state: ExpenseDemoState, targetStep: Int): ExpenseDemoState {
    val safeTarget = targetStep.coerceIn(1, 9)
    var cur = state
    repeat(18) {
      if (computeCurrentStep(cur) <= safeTarget) return cur
      if (safeTarget <= 5) {
        if (cur.report != null) {
          if (cur.report?.walletDebited == true) {
            cur = rewindReportStep(cur)
          }
          cur = cur.copy(report = null)
        } else if (cur.advance != null) {
          cur = rewindAdvanceStep(cur)
        } else {
          return cur
        }
      } else {
        if (cur.report != null && cur.report?.authStatus != "BORRADOR") {
          cur = rewindReportStep(cur)
        } else {
          return cur
        }
      }
    }
    return cur
  }

  fun markReportSent(
    state: ExpenseDemoState,
    dispatchId: String,
    sentStatus: String = "ENVIADO",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    return state.copy(
      report = rep.copy(
        sentStatus = sentStatus,
        dispatchId = dispatchId,
        sentAtMillis = if (sentStatus == "ENVIADO") nowMillis else rep.sentAtMillis,
      ),
    )
  }
}

object ExpenseDemoAssets {

  fun buildSampleSignatureDataUrl(signerLabel: String): String = runCatching {
    val bmp = Bitmap.createBitmap(420, 140, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#1B4332")
      style = Paint.Style.STROKE
      strokeWidth = 4f
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
    val path = Path().apply {
      moveTo(32f, 92f)
      cubicTo(68f, 28f, 95f, 110f, 145f, 58f)
      cubicTo(185f, 18f, 208f, 108f, 255f, 62f)
      cubicTo(290f, 32f, 330f, 88f, 385f, 52f)
    }
    canvas.drawPath(path, strokePaint)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#0F3A25")
      textSize = 16f
      isFakeBoldText = true
    }
    canvas.drawText("${signerLabel.take(36)} · DEMO", 36f, 128f, textPaint)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    "data:image/png;base64,${Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)}"
  }.getOrDefault(DEMO_FALLBACK_TINY_PNG)

  fun createSampleReceiptJpegFile(
    context: Context,
    itemNumber: Int,
    vendor: String,
    category: String,
    amount: Double,
    dateIso: String,
    docNumber: String,
  ): DemoReceiptPhoto {
    val dir = File(context.filesDir, "expense_demo_photos").apply { mkdirs() }
    val fileName = "Comprobante_Demo_N$itemNumber.jpg"
    val file = File(dir, "${System.currentTimeMillis()}_$fileName")
    val bmp = Bitmap.createBitmap(760, 520, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.parseColor("#F8FAF8"))

    val cardBg = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
    val border = Paint().apply { color = Color.parseColor("#CBD5E1"); style = Paint.Style.STROKE; strokeWidth = 3f }
    canvas.drawRect(44f, 28f, 716f, 492f, cardBg)
    canvas.drawRect(44f, 28f, 716f, 492f, border)

    val stripBg = Paint().apply { color = Color.parseColor("#FEF3C7") }
    canvas.drawRect(46f, 30f, 714f, 74f, stripBg)

    val bannerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#92400E")
      textSize = 18f
      isFakeBoldText = true
    }
    canvas.drawText("BOLETA ELECTRÓNICA DE PRUEBA · MODO TEST CORE-TEC", 68f, 59f, bannerText)

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#0F3A25")
      textSize = 30f
      isFakeBoldText = true
    }
    canvas.drawText(vendor.take(32), 72f, 130f, titlePaint)

    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#475569")
      textSize = 20f
    }
    canvas.drawText("Documento N°: ${docNumber.ifBlank { "000123" }}", 72f, 176f, bodyPaint)
    canvas.drawText("Fecha emisión: $dateIso", 72f, 210f, bodyPaint)
    canvas.drawText("Categoría: $category", 72f, 244f, bodyPaint)
    canvas.drawText("Ítem rendición: #$itemNumber", 72f, 278f, bodyPaint)

    val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#111827")
      textSize = 34f
      isFakeBoldText = true
    }
    canvas.drawText("TOTAL CLP: ${formatClpCurrency(amount)}", 72f, 360f, totalPaint)

    val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#64748B")
      textSize = 15f
    }
    canvas.drawText("JPEG comprimido (calidad 0.72) para validar envío real Resend · Sin validez tributaria", 72f, 444f, footPaint)

    FileOutputStream(file).use { fos ->
      bmp.compress(Bitmap.CompressFormat.JPEG, 72, fos)
    }
    bmp.recycle()
    return DemoReceiptPhoto(
      id = "demo_photo_${itemNumber}_${System.currentTimeMillis()}",
      itemNumber = itemNumber,
      fileName = fileName,
      localPath = file.absolutePath,
      sizeBytes = file.length(),
      isSample = true,
    )
  }
}

object ExpenseDemoStorage {
  private const val FILE_NAME = "expense_demo_sandbox_v1.json"

  fun clearFiles(context: Context) {
    runCatching { File(context.filesDir, FILE_NAME).delete() }
    runCatching { File(context.filesDir, "expense_demo_photos").deleteRecursively() }
  }

  fun save(context: Context, state: ExpenseDemoState) {
    runCatching {
      val root = JSONObject().apply {
        put("testEmail", state.testEmail)
        put("workerName", state.workerName)
        put("workerRut", state.workerRut)
        put("workerRole", state.workerRole)
        put("defaultProjectName", state.defaultProjectName)
        put("wallet", JSONObject().apply {
          put("balanceClp", state.wallet.balanceClp)
          put("totalCreditedClp", state.wallet.totalCreditedClp)
          put("totalDebitedClp", state.wallet.totalDebitedClp)
          put("transactions", JSONArray().apply {
            state.wallet.transactions.forEach { tx ->
              put(JSONObject().apply {
                put("id", tx.id)
                put("type", tx.type)
                put("amountClp", tx.amountClp)
                put("balanceAfterClp", tx.balanceAfterClp)
                put("referenceId", tx.referenceId)
                put("projectName", tx.projectName)
                put("note", tx.note)
                put("actorEmail", tx.actorEmail)
                put("createdAtMillis", tx.createdAtMillis)
              })
            }
          })
        })
        state.advance?.let { adv ->
          put("advance", JSONObject().apply {
            put("id", adv.id)
            put("requesterEmail", adv.requesterEmail)
            put("requesterName", adv.requesterName)
            put("requesterRut", adv.requesterRut)
            put("requesterRole", adv.requesterRole)
            put("projectName", adv.projectName)
            put("amount", adv.amount)
            put("reason", adv.reason)
            put("status", adv.status)
            put("requesterSignatureDataUrl", adv.requesterSignatureDataUrl)
            put("approverName", adv.approverName)
            put("approverSignatureDataUrl", adv.approverSignatureDataUrl)
            put("supervisorApprovedDateIso", adv.supervisorApprovedDateIso)
            put("sentToFinanceAtMillis", adv.sentToFinanceAtMillis)
            put("financeDispatchId", adv.financeDispatchId)
            put("financeHeadName", adv.financeHeadName)
            put("financeSignatureDataUrl", adv.financeSignatureDataUrl)
            put("financeApprovedDateIso", adv.financeApprovedDateIso)
            put("sentToAccountingAtMillis", adv.sentToAccountingAtMillis)
            put("accountingDispatchId", adv.accountingDispatchId)
            put("accountingHeadName", adv.accountingHeadName)
            put("accountingResolvedDateIso", adv.accountingResolvedDateIso)
            put("walletCredited", adv.walletCredited)
            put("rejectionComment", adv.rejectionComment)
            put("requestedAtMillis", adv.requestedAtMillis)
          })
        }
        state.report?.let { rep ->
          put("report", JSONObject().apply {
            put("id", rep.id)
            put("userEmail", rep.userEmail)
            put("workerName", rep.workerName)
            put("workerRut", rep.workerRut)
            put("workerRole", rep.workerRole)
            put("projectName", rep.projectName)
            put("periodFrom", rep.periodFrom)
            put("periodTo", rep.periodTo)
            put("submissionDate", rep.submissionDate)
            put("advanceAmount", rep.advanceAmount)
            put("appliedFromWallet", rep.appliedFromWallet)
            put("remainingWalletBalance", rep.remainingWalletBalance)
            put("reimbursableDifference", rep.reimbursableDifference)
            put("workerSignatureDataUrl", rep.workerSignatureDataUrl)
            put("approverName", rep.approverName)
            put("approverSignatureDataUrl", rep.approverSignatureDataUrl)
            put("resolvedDateIso", rep.resolvedDateIso)
            put("sentToFinanceAtMillis", rep.sentToFinanceAtMillis)
            put("financeDispatchId", rep.financeDispatchId)
            put("financeHeadName", rep.financeHeadName)
            put("financeSignatureDataUrl", rep.financeSignatureDataUrl)
            put("financeApprovedDateIso", rep.financeApprovedDateIso)
            put("sentToAccountingAtMillis", rep.sentToAccountingAtMillis)
            put("accountingDispatchId", rep.accountingDispatchId)
            put("accountingHeadName", rep.accountingHeadName)
            put("accountingResolvedDateIso", rep.accountingResolvedDateIso)
            put("authStatus", rep.authStatus)
            put("walletDebited", rep.walletDebited)
            put("debitedAmount", rep.debitedAmount)
            put("sentStatus", rep.sentStatus)
            put("dispatchId", rep.dispatchId)
            put("sentAtMillis", rep.sentAtMillis)
            put("rejectionComment", rep.rejectionComment)
            put("items", JSONArray().apply {
              rep.items.forEach { it ->
                put(JSONObject().apply {
                  put("id", it.id)
                  put("date", it.date)
                  put("docType", it.docType)
                  put("docNumber", it.docNumber)
                  put("vendor", it.vendor)
                  put("category", it.category)
                  put("description", it.description)
                  put("amount", it.amount)
                  put("hasReceipt", it.hasReceipt)
                })
              }
            })
          })
        }
        put("photos", JSONArray().apply {
          state.photos.forEach { ph ->
            put(JSONObject().apply {
              put("id", ph.id)
              put("itemNumber", ph.itemNumber)
              put("fileName", ph.fileName)
              put("localPath", ph.localPath)
              put("sizeBytes", ph.sizeBytes)
              put("isSample", ph.isSample)
            })
          }
        })
        put("rejectionNotices", JSONArray().apply {
          state.rejectionNotices.forEach { n ->
            put(JSONObject().apply {
              put("id", n.id)
              put("stage", n.stage)
              put("comment", n.comment)
              put("chainEmails", JSONArray(n.chainEmails))
              put("timestampMillis", n.timestampMillis)
            })
          }
        })
      }
      File(context.filesDir, FILE_NAME).writeText(root.toString())
    }
  }

  fun load(context: Context, fallback: ExpenseDemoState): ExpenseDemoState = runCatching {
    val file = File(context.filesDir, FILE_NAME)
    if (!file.exists()) return fallback
    val root = JSONObject(file.readText())
    val wObj = root.optJSONObject("wallet")
    val txArr = wObj?.optJSONArray("transactions") ?: JSONArray()
    val txs = buildList {
      for (i in 0 until txArr.length()) {
        val o = txArr.optJSONObject(i) ?: continue
        add(
          DemoWalletTx(
            id = o.optString("id"),
            type = o.optString("type"),
            amountClp = o.optDouble("amountClp", 0.0),
            balanceAfterClp = o.optDouble("balanceAfterClp", 0.0),
            referenceId = o.optString("referenceId"),
            projectName = o.optString("projectName"),
            note = o.optString("note"),
            actorEmail = o.optString("actorEmail"),
            createdAtMillis = o.optLong("createdAtMillis", 0L),
          ),
        )
      }
    }
    val advObj = root.optJSONObject("advance")
    val adv = advObj?.let { o ->
      DemoAdvanceState(
        id = o.optString("id"),
        requesterEmail = o.optString("requesterEmail"),
        requesterName = o.optString("requesterName"),
        requesterRut = o.optString("requesterRut"),
        requesterRole = o.optString("requesterRole"),
        projectName = o.optString("projectName"),
        amount = o.optDouble("amount", 0.0),
        reason = o.optString("reason"),
        status = o.optString("status"),
        requesterSignatureDataUrl = o.optString("requesterSignatureDataUrl"),
        approverName = o.optString("approverName"),
        approverSignatureDataUrl = o.optString("approverSignatureDataUrl"),
        supervisorApprovedDateIso = o.optString("supervisorApprovedDateIso"),
        sentToFinanceAtMillis = o.optLong("sentToFinanceAtMillis", 0L),
        financeDispatchId = o.optString("financeDispatchId"),
        financeHeadName = o.optString("financeHeadName", "Jefa de Finanzas (Rol Demo)"),
        financeSignatureDataUrl = o.optString("financeSignatureDataUrl"),
        financeApprovedDateIso = o.optString("financeApprovedDateIso"),
        sentToAccountingAtMillis = o.optLong("sentToAccountingAtMillis", 0L),
        accountingDispatchId = o.optString("accountingDispatchId"),
        accountingHeadName = o.optString("accountingHeadName", "Jefa de Contabilidad (Rol Demo)"),
        accountingResolvedDateIso = o.optString("accountingResolvedDateIso"),
        walletCredited = o.optBoolean("walletCredited", false),
        rejectionComment = o.optString("rejectionComment"),
        requestedAtMillis = o.optLong("requestedAtMillis", 0L),
      )
    }
    val repObj = root.optJSONObject("report")
    val rep = repObj?.let { o ->
      val itemsArr = o.optJSONArray("items") ?: JSONArray()
      val items = buildList {
        for (i in 0 until itemsArr.length()) {
          val io = itemsArr.optJSONObject(i) ?: continue
          add(
            ExpenseReportItem(
              id = io.optString("id"),
              date = io.optString("date"),
              docType = io.optString("docType", "Boleta"),
              docNumber = io.optString("docNumber"),
              vendor = io.optString("vendor"),
              category = io.optString("category", ExpenseCategory.OTROS.label),
              description = io.optString("description"),
              amount = io.optDouble("amount", 0.0),
              hasReceipt = io.optBoolean("hasReceipt", true),
            ),
          )
        }
      }
      val rawAuth = o.optString("authStatus", "BORRADOR")
      val normalizedAuth = when (rawAuth) {
        "PENDIENTE" -> "PENDIENTE_SUPERVISOR"
        "APROBADA" -> "CONTABILIZADA_APROBADA"
        "RECHAZADA" -> "RECHAZADA_SUPERVISOR"
        else -> rawAuth
      }
      DemoReportState(
        id = o.optString("id"),
        userEmail = o.optString("userEmail"),
        workerName = o.optString("workerName"),
        workerRut = o.optString("workerRut"),
        workerRole = o.optString("workerRole"),
        projectName = o.optString("projectName"),
        periodFrom = o.optString("periodFrom"),
        periodTo = o.optString("periodTo"),
        submissionDate = o.optString("submissionDate"),
        advanceAmount = o.optDouble("advanceAmount", 0.0),
        appliedFromWallet = o.optDouble("appliedFromWallet", 0.0),
        remainingWalletBalance = o.optDouble("remainingWalletBalance", 0.0),
        reimbursableDifference = o.optDouble("reimbursableDifference", 0.0),
        workerSignatureDataUrl = o.optString("workerSignatureDataUrl"),
        approverName = o.optString("approverName"),
        approverSignatureDataUrl = o.optString("approverSignatureDataUrl"),
        resolvedDateIso = o.optString("resolvedDateIso"),
        sentToFinanceAtMillis = o.optLong("sentToFinanceAtMillis", 0L),
        financeDispatchId = o.optString("financeDispatchId"),
        financeHeadName = o.optString("financeHeadName", "Jefa de Finanzas (Rol Demo)"),
        financeSignatureDataUrl = o.optString("financeSignatureDataUrl"),
        financeApprovedDateIso = o.optString("financeApprovedDateIso"),
        sentToAccountingAtMillis = o.optLong("sentToAccountingAtMillis", 0L),
        accountingDispatchId = o.optString("accountingDispatchId"),
        accountingHeadName = o.optString("accountingHeadName", "Jefa de Contabilidad (Rol Demo)"),
        accountingResolvedDateIso = o.optString("accountingResolvedDateIso"),
        authStatus = normalizedAuth,
        walletDebited = o.optBoolean("walletDebited", false),
        debitedAmount = o.optDouble("debitedAmount", 0.0),
        sentStatus = o.optString("sentStatus", "NONE"),
        dispatchId = o.optString("dispatchId"),
        sentAtMillis = o.optLong("sentAtMillis", 0L),
        rejectionComment = o.optString("rejectionComment"),
        items = items,
      )
    }
    val photosArr = root.optJSONArray("photos") ?: JSONArray()
    val photos = buildList {
      for (i in 0 until photosArr.length()) {
        val po = photosArr.optJSONObject(i) ?: continue
        val path = po.optString("localPath")
        if (path.isNotBlank() && File(path).exists()) {
          add(
            DemoReceiptPhoto(
              id = po.optString("id"),
              itemNumber = po.optInt("itemNumber", 1),
              fileName = po.optString("fileName"),
              localPath = path,
              sizeBytes = po.optLong("sizeBytes", File(path).length()),
              isSample = po.optBoolean("isSample", true),
            ),
          )
        }
      }
    }
    val rejArr = root.optJSONArray("rejectionNotices") ?: JSONArray()
    val rejs = buildList {
      for (i in 0 until rejArr.length()) {
        val ro = rejArr.optJSONObject(i) ?: continue
        val emailsArr = ro.optJSONArray("chainEmails") ?: JSONArray()
        val emails = buildList {
          for (j in 0 until emailsArr.length()) add(emailsArr.optString(j))
        }
        add(
          DemoRejectionNotice(
            id = ro.optString("id"),
            stage = ro.optString("stage"),
            comment = ro.optString("comment"),
            chainEmails = emails,
            timestampMillis = ro.optLong("timestampMillis", 0L),
          ),
        )
      }
    }
    ExpenseDemoState(
      testEmail = root.optString("testEmail", fallback.testEmail).ifBlank { fallback.testEmail },
      workerName = root.optString("workerName", fallback.workerName),
      workerRut = root.optString("workerRut", fallback.workerRut),
      workerRole = root.optString("workerRole", fallback.workerRole),
      defaultProjectName = root.optString("defaultProjectName", fallback.defaultProjectName),
      wallet = DemoWalletState(
        balanceClp = wObj?.optDouble("balanceClp", 0.0) ?: 0.0,
        totalCreditedClp = wObj?.optDouble("totalCreditedClp", 0.0) ?: 0.0,
        totalDebitedClp = wObj?.optDouble("totalDebitedClp", 0.0) ?: 0.0,
        transactions = txs,
      ),
      advance = adv,
      report = rep,
      photos = photos,
      rejectionNotices = rejs,
    )
  }.getOrDefault(fallback)
}
