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
  val financeApprovedDateIso: String = "",
  val sentToAccountingAtMillis: Long = 0L,
  val accountingDispatchId: String = "",
  val accountingHeadName: String = "Jefa de Contabilidad (Rol Demo)",
  val accountingSignatureDataUrl: String = "",
  val accountingResolvedDateIso: String = "",
  val transferReceiptDataUrl: String = "",
  val transferDateIso: String = "",
  val transferNote: String = "",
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
      financeResolvedDateIso = financeApprovedDateIso,
      sentToAccountingAtMillis = sentToAccountingAtMillis,
      accountingHeadEmail = cleanEmail,
      accountingHeadName = accountingHeadName,
      accountingSignatureDataUrl = accountingSignatureDataUrl,
      accountingResolvedDateIso = accountingResolvedDateIso,
      transferReceiptDataUrl = transferReceiptDataUrl,
      transferDateIso = transferDateIso,
      transferNote = transferNote,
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
  val accountingStatus: String = "",
  val accountingHeadName: String = "Jefa de Contabilidad (Rol Demo)",
  val accountingSignatureDataUrl: String = "",
  val accountingResolvedDateIso: String = "",
  val sentToAccountingAtMillis: Long = 0L,
  val accountingDispatchId: String = "",
  val financeStatus: String = "",
  val financeHeadName: String = "Jefa de Finanzas (Rol Demo)",
  val financeApprovedDateIso: String = "",
  val sentToFinanceAtMillis: Long = 0L,
  val financeDispatchId: String = "",
  val settlementType: String = "", // SIN_DIFERENCIA | REEMBOLSO | DEVOLUCION | MANTENER_EN_BILLETERA
  val returnStatus: String = "", // "" | PENDIENTE_TRABAJADOR | DEVOLUCION_ENVIADA | DEVOLUCION_VALIDADA | MANTENIDO_EN_BILLETERA
  val returnRequestedAmount: Double = 0.0,
  val returnWorkerSignatureDataUrl: String = "",
  val returnReceiptDataUrl: String = "",
  val returnDateIso: String = "",
  val reimbursementAmount: Double = 0.0,
  val reimbursementReceiptDataUrl: String = "",
  val reimbursementDateIso: String = "",
  val accountingArchiveStatus: String = "", // "" | PENDIENTE_ARCHIVO | ARCHIVADA_CERRADA
  val sentToArchiveAtMillis: Long = 0L,
  val archiveDispatchId: String = "",
  // ADM-PR-02 state machine:
  // BORRADOR | PENDIENTE_SUPERVISOR | APROBADA_SUPERVISOR_POR_ENVIAR |
  // PENDIENTE_CONTABILIDAD | CONFORME_CONTABILIDAD_POR_ENVIAR |
  // PENDIENTE_FINANZAS | PENDIENTE_DEVOLUCION_TRABAJADOR | DEVOLUCION_ENVIADA_A_FINANZAS | APROBADA_FINANZAS_POR_ENVIAR |
  // PENDIENTE_ARCHIVO | ARCHIVADA_CERRADA | RECHAZADA_*
  val authStatus: String = "BORRADOR",
  val walletDebited: Boolean = false,
  val debitedAmount: Double = 0.0,
  val sentStatus: String = "NONE", // NONE | EN_COLA | ENVIADO | ERROR
  val dispatchId: String = "",
  val sentAtMillis: Long = 0L,
  val rejectionComment: String = "",
  val rendicionNumber: String = "",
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
    rendicionNumber = rendicionNumber,
    status = if (sentStatus == "ENVIADO" || authStatus == "ARCHIVADA_CERRADA") {
      ExpenseReportStatus.ENVIADA.name
    } else {
      ExpenseReportStatus.BORRADOR.name
    },
    items = items,
  )

  fun toExpenseAuthorizationRequest(): ExpenseAuthorizationRequest {
    val supStatus = when {
      authStatus == "RECHAZADA_SUPERVISOR" -> ExpenseAuthorizationStatus.RECHAZADA.name
      authStatus == "PENDIENTE_SUPERVISOR" || authStatus == "BORRADOR" -> ExpenseAuthorizationStatus.PENDIENTE.name
      else -> ExpenseAuthorizationStatus.APROBADA.name
    }
    return ExpenseAuthorizationRequest(
      id = "auth_$id",
      reportId = id,
      requesterUid = "demo_platinum_uid",
      requesterEmail = userEmail,
      requesterName = workerName,
      requesterRole = workerRole,
      projectId = "demo_project",
      projectName = projectName,
      periodFrom = periodFrom,
      periodTo = periodTo,
      submissionDate = submissionDate,
      totalAmount = totalAmount,
      advanceAmountSnapshot = advanceAmount,
      itemCount = items.size,
      items = items,
      approverEmail = userEmail,
      approverName = approverName,
      status = supStatus,
      approverSignatureDataUrl = approverSignatureDataUrl,
      resolvedDateIso = resolvedDateIso,
      resolutionComment = rejectionComment,
      walletDebited = walletDebited,
      debitedAmount = debitedAmount,
      rendicionNumber = rendicionNumber,
      accountingStatus = accountingStatus,
      accountingHeadName = accountingHeadName,
      accountingSignatureDataUrl = accountingSignatureDataUrl,
      accountingResolvedDateIso = accountingResolvedDateIso,
      financeStatus = financeStatus,
      financeHeadName = financeHeadName,
      financeResolvedDateIso = financeApprovedDateIso,
      settlementType = settlementType,
      settlementAmount = if (reimbursementAmount > 0.0) reimbursementAmount else returnRequestedAmount,
      reimbursementReceiptDataUrl = reimbursementReceiptDataUrl,
      reimbursementAmount = reimbursementAmount,
      reimbursementDateIso = reimbursementDateIso,
      returnStatus = returnStatus,
      returnWorkerSignatureDataUrl = returnWorkerSignatureDataUrl,
      returnReceiptDataUrl = returnReceiptDataUrl,
      accountingArchiveStatus = accountingArchiveStatus,
    )
  }
}

data class DemoReceiptPhoto(
  val id: String,
  val itemNumber: Int,
  val fileName: String,
  val localPath: String,
  val sizeBytes: Long = 0L,
  val isSample: Boolean = true,
) {
  fun toExpenseReceiptPhoto(): ExpenseReceiptPhoto = ExpenseReceiptPhoto(
    id = id,
    itemNumber = itemNumber,
    filePath = localPath,
    fileName = fileName,
  )
}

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
  val demoRendicionSeqByYear: Map<String, Int> = emptyMap(),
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
        r.authStatus == "PENDIENTE_CONTABILIDAD" || r.authStatus == "CONFORME_CONTABILIDAD_POR_ENVIAR" -> 8
        r.authStatus == "PENDIENTE_FINANZAS" ||
          r.authStatus == "PENDIENTE_DEVOLUCION_TRABAJADOR" ||
          r.authStatus == "DEVOLUCION_ENVIADA_A_FINANZAS" ||
          r.authStatus == "APROBADA_FINANZAS_POR_ENVIAR" -> 9
        r.authStatus == "PENDIENTE_ARCHIVO" || r.authStatus == "ARCHIVADA_CERRADA" -> 10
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

  // Etapa 3 (Finanzas NO firma): sube comprobante de depósito y abona Billetera Demo de inmediato
  fun financeApproveAdvance(
    state: ExpenseDemoState,
    transferReceiptDataUrl: String = "",
    transferDateIso: String = currentTodayDateKey(),
    transferNote: String = "Transferencia bancaria acreditada en Billetera Demo",
    todayIso: String = currentTodayDateKey(),
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    if (adv.status != "ENVIADA_A_FINANZAS") return state
    val effDate = transferDateIso.trim().ifBlank { todayIso }
    val effNote = transferNote.trim().ifBlank { "Transferencia bancaria acreditada en Billetera Demo" }
    val amount = adv.amount.coerceAtLeast(0.0)
    val proofUrl = transferReceiptDataUrl.trim().ifBlank {
      ExpenseDemoAssets.buildSampleTransferReceiptDataUrl(
        title = "COMPROBANTE DEPOSITO ANTICIPO FINANZAS (DEMO)",
        amount = amount,
        dateIso = effDate,
        note = effNote,
      )
    }
    val shouldCredit = !adv.walletCredited
    val newBalance = if (shouldCredit) state.wallet.balanceClp + amount else state.wallet.balanceClp
    val nextTx = if (shouldCredit) {
      listOf(
        DemoWalletTx(
          id = "demo_cred_$nowMillis",
          type = "ANTICIPO_APROBADO",
          amountClp = amount,
          balanceAfterClp = newBalance,
          referenceId = adv.id,
          projectName = adv.projectName,
          note = "Anticipo depositado por Finanzas (Demo): ${adv.reason}",
          actorEmail = state.testEmail,
          createdAtMillis = nowMillis,
        ),
      ) + state.wallet.transactions
    } else {
      state.wallet.transactions
    }
    return state.copy(
      wallet = if (shouldCredit) {
        state.wallet.copy(
          balanceClp = newBalance,
          totalCreditedClp = state.wallet.totalCreditedClp + amount,
          transactions = nextTx,
        )
      } else {
        state.wallet
      },
      advance = adv.copy(
        status = "APROBADA_FINANZAS_POR_ENVIAR",
        financeApprovedDateIso = effDate,
        transferReceiptDataUrl = proofUrl,
        transferDateIso = effDate,
        transferNote = effNote,
        walletCredited = true,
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

  // Etapa 4 (Contabilidad): revisa comprobante de Finanzas y estampa la 3ra firma
  fun accountingApproveAndCredit(
    state: ExpenseDemoState,
    accountingSignatureDataUrl: String = "",
    todayIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val adv = state.advance ?: return state
    if (adv.status != "ENVIADA_A_CONTABILIDAD") return state
    val effDate = todayIso.trim().ifBlank { currentTodayDateKey() }
    return state.copy(
      advance = adv.copy(
        status = "CONTABILIZADA_APROBADA",
        accountingSignatureDataUrl = accountingSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
        accountingResolvedDateIso = effDate,
        rejectionComment = "",
      ),
    )
  }

  fun rewindAdvanceStep(state: ExpenseDemoState): ExpenseDemoState {
    val adv = state.advance ?: return state
    return when (adv.status) {
      "CONTABILIZADA_APROBADA" -> state.copy(
        advance = adv.copy(
          status = "ENVIADA_A_CONTABILIDAD",
          accountingSignatureDataUrl = "",
          accountingResolvedDateIso = "",
        ),
      )
      "ENVIADA_A_CONTABILIDAD" -> state.copy(
        advance = adv.copy(
          status = "APROBADA_FINANZAS_POR_ENVIAR",
          sentToAccountingAtMillis = 0L,
          accountingDispatchId = "",
        ),
      )
      "APROBADA_FINANZAS_POR_ENVIAR" -> {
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
            status = "ENVIADA_A_FINANZAS",
            financeApprovedDateIso = "",
            transferReceiptDataUrl = "",
            transferDateIso = "",
            transferNote = "",
            walletCredited = false,
          ),
        )
      }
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
      isSwornDeclaration = false,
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
      isSwornDeclaration = false,
    ),
  )

  fun upsertDemoReport(
    state: ExpenseDemoState,
    items: List<ExpenseReportItem>,
    projectName: String = "",
    workerSignatureDataUrl: String = "",
    periodMonthOverride: String = "",
    todayIso: String = currentTodayDateKey(),
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val total = items.sumOf { it.amount }
    val walletApp = computeWalletApplication(state.wallet.balanceClp, total)
    val prev = state.report
    val targetMonth = periodMonthOverride.trim().take(7).ifBlank {
      prev?.let { extractExpensePeriodMonth(it.periodFrom, it.periodTo) }.orEmpty().ifBlank { todayIso.take(7) }
    }
    val (pFrom, pTo) = normalizeExpenseMonthPeriod(targetMonth)
    val nextReport = DemoReportState(
      id = prev?.id ?: "demo_rep_$nowMillis",
      userEmail = state.testEmail,
      workerName = state.workerName,
      workerRut = state.workerRut,
      workerRole = state.workerRole,
      projectName = projectName.trim().ifBlank { state.advance?.projectName ?: state.defaultProjectName },
      periodFrom = pFrom,
      periodTo = pTo,
      submissionDate = todayIso,
      advanceAmount = state.wallet.balanceClp,
      appliedFromWallet = walletApp.appliedFromWallet,
      remainingWalletBalance = walletApp.remainingWalletBalance,
      reimbursableDifference = walletApp.reimbursableDifference,
      workerSignatureDataUrl = workerSignatureDataUrl.ifBlank { prev?.workerSignatureDataUrl ?: DEMO_FALLBACK_TINY_PNG },
      approverName = "${state.workerName} (Rol Supervisor Demo)",
      approverSignatureDataUrl = prev?.approverSignatureDataUrl.orEmpty(),
      resolvedDateIso = prev?.resolvedDateIso.orEmpty(),
      accountingStatus = prev?.accountingStatus.orEmpty(),
      accountingHeadName = prev?.accountingHeadName ?: "Jefa de Contabilidad (Rol Demo)",
      accountingSignatureDataUrl = prev?.accountingSignatureDataUrl.orEmpty(),
      accountingResolvedDateIso = prev?.accountingResolvedDateIso.orEmpty(),
      sentToAccountingAtMillis = prev?.sentToAccountingAtMillis ?: 0L,
      accountingDispatchId = prev?.accountingDispatchId.orEmpty(),
      financeStatus = prev?.financeStatus.orEmpty(),
      financeHeadName = prev?.financeHeadName ?: "Jefa de Finanzas (Rol Demo)",
      financeApprovedDateIso = prev?.financeApprovedDateIso.orEmpty(),
      sentToFinanceAtMillis = prev?.sentToFinanceAtMillis ?: 0L,
      financeDispatchId = prev?.financeDispatchId.orEmpty(),
      settlementType = prev?.settlementType.orEmpty(),
      returnStatus = prev?.returnStatus.orEmpty(),
      returnRequestedAmount = prev?.returnRequestedAmount ?: 0.0,
      returnWorkerSignatureDataUrl = prev?.returnWorkerSignatureDataUrl.orEmpty(),
      returnReceiptDataUrl = prev?.returnReceiptDataUrl.orEmpty(),
      returnDateIso = prev?.returnDateIso.orEmpty(),
      reimbursementAmount = prev?.reimbursementAmount ?: 0.0,
      reimbursementReceiptDataUrl = prev?.reimbursementReceiptDataUrl.orEmpty(),
      reimbursementDateIso = prev?.reimbursementDateIso.orEmpty(),
      accountingArchiveStatus = prev?.accountingArchiveStatus.orEmpty(),
      sentToArchiveAtMillis = prev?.sentToArchiveAtMillis ?: 0L,
      archiveDispatchId = prev?.archiveDispatchId.orEmpty(),
      authStatus = if (prev?.authStatus == "ARCHIVADA_CERRADA") "ARCHIVADA_CERRADA" else prev?.authStatus ?: "BORRADOR",
      walletDebited = prev?.walletDebited ?: false,
      debitedAmount = prev?.debitedAmount ?: 0.0,
      sentStatus = prev?.sentStatus ?: "NONE",
      dispatchId = prev?.dispatchId.orEmpty(),
      sentAtMillis = prev?.sentAtMillis ?: 0L,
      rejectionComment = prev?.rejectionComment.orEmpty(),
      rendicionNumber = prev?.rendicionNumber.orEmpty(),
      items = items,
    )
    return state.copy(report = nextReport)
  }

  fun startNewReportKeepingWallet(state: ExpenseDemoState): ExpenseDemoState =
    state.copy(report = null, photos = emptyList())

  // Trabajador envía: asigna correlativo aislado DEMO-REN-AAAA-NNN inmediatamente (respeta mes entero)
  fun submitReportForApproval(
    state: ExpenseDemoState,
    todayIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.items.isEmpty()) return state
    if (state.photos.size < rep.items.size) return state
    if (rep.items.any {
        classifyExpenseItemMonth(it.date, rep.periodFrom, rep.periodTo) == ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
      }
    ) {
      return state
    }
    val refDate = rep.submissionDate.trim().ifBlank { todayIso }
    val yearNum = resolveRendicionYearFromIso(refDate)
    val yearKey = yearNum.toString()
    val nextSeqMap = state.demoRendicionSeqByYear.toMutableMap()
    val assignedDemoNumber = rep.rendicionNumber.trim().ifBlank {
      val nextSeq = (nextSeqMap[yearKey] ?: 0).coerceAtLeast(0) + 1
      nextSeqMap[yearKey] = nextSeq
      formatDemoRendicionNumber(yearNum, nextSeq)
    }
    return state.copy(
      demoRendicionSeqByYear = nextSeqMap.toMap(),
      report = rep.copy(
        authStatus = "PENDIENTE_SUPERVISOR",
        rendicionNumber = assignedDemoNumber,
        rejectionComment = "",
      ),
    )
  }

  // Etapa 2: Supervisor V°B° (NO descuenta billetera)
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

  // Etapa 2 -> Etapa 5 (Supervisor envía a Contabilidad)
  fun markReportSentToAccounting(
    state: ExpenseDemoState,
    dispatchId: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    val cleanId = dispatchId.ifBlank { rep.accountingDispatchId.ifBlank { "SKIP-EMAIL" } }
    return state.copy(
      report = rep.copy(
        authStatus = "PENDIENTE_CONTABILIDAD",
        accountingStatus = "PENDIENTE_CONTABILIDAD",
        sentToAccountingAtMillis = nowMillis,
        accountingDispatchId = cleanId,
        dispatchId = cleanId,
      ),
    )
  }

  // Etapa 5: Contabilidad revisa respaldos/DJ y estampa la 3ra firma (SIN descontar billetera todavía)
  fun accountingApproveReport(
    state: ExpenseDemoState,
    accountingSignatureDataUrl: String = "",
    todayIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "PENDIENTE_CONTABILIDAD") return state
    val resolvedDate = todayIso.trim().ifBlank { currentTodayDateKey() }
    val yearNum = resolveRendicionYearFromIso(resolvedDate)
    val yearKey = yearNum.toString()
    val nextSeqMap = state.demoRendicionSeqByYear.toMutableMap()
    val assignedDemoNumber = rep.rendicionNumber.trim().ifBlank {
      val nextSeq = (nextSeqMap[yearKey] ?: 0).coerceAtLeast(0) + 1
      nextSeqMap[yearKey] = nextSeq
      formatDemoRendicionNumber(yearNum, nextSeq)
    }
    return state.copy(
      demoRendicionSeqByYear = nextSeqMap.toMap(),
      report = rep.copy(
        authStatus = "CONFORME_CONTABILIDAD_POR_ENVIAR",
        accountingStatus = "CONFORME_CONTABILIDAD",
        accountingSignatureDataUrl = accountingSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
        accountingResolvedDateIso = resolvedDate,
        rendicionNumber = assignedDemoNumber,
        rejectionComment = "",
      ),
    )
  }

  // Etapa 5 -> Etapa 6 (Contabilidad envía a Finanzas)
  fun markReportSentToFinance(
    state: ExpenseDemoState,
    dispatchId: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    val cleanId = dispatchId.ifBlank { rep.financeDispatchId.ifBlank { "SKIP-EMAIL" } }
    return state.copy(
      report = rep.copy(
        authStatus = "PENDIENTE_FINANZAS",
        financeStatus = "PENDIENTE_FINANZAS",
        sentToFinanceAtMillis = nowMillis,
        financeDispatchId = cleanId,
        dispatchId = cleanId,
      ),
    )
  }

  // Etapas 6-7: Finanzas revisa, APRUEBA (sin firma), DESCUENTA BILLETERA y resuelve liquidación
  fun financeApproveAndDebitReport(
    state: ExpenseDemoState,
    underSpendChoice: String = "MANTENER_EN_BILLETERA", // DEVOLUCION | MANTENER_EN_BILLETERA
    reimbursementReceiptDataUrl: String = "",
    reimbursementDateIso: String = currentTodayDateKey(),
    todayIso: String = currentTodayDateKey(),
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "PENDIENTE_FINANZAS" || rep.walletDebited) return state
    val resolvedDate = todayIso.trim().ifBlank { currentTodayDateKey() }
    val walletApp = computeWalletApplication(state.wallet.balanceClp, rep.totalAmount)
    val debit = walletApp.appliedFromWallet
    val newBalance = walletApp.remainingWalletBalance

    var settlementType = "SIN_DIFERENCIA"
    var returnStatus = ""
    var returnRequestedAmount = 0.0
    var reimbReceipt = ""
    var reimbDate = ""
    var reimbAmount = 0.0
    var nextAuthStatus = "APROBADA_FINANZAS_POR_ENVIAR"
    var nextArchiveStatus = "PENDIENTE_ARCHIVO"

    if (walletApp.reimbursableDifference > 0.0) {
      settlementType = "REEMBOLSO"
      reimbAmount = walletApp.reimbursableDifference
      reimbDate = reimbursementDateIso.trim().ifBlank { resolvedDate }
      reimbReceipt = reimbursementReceiptDataUrl.trim().ifBlank {
        ExpenseDemoAssets.buildSampleTransferReceiptDataUrl(
          title = "COMPROBANTE REEMBOLSO FINANZAS (DEMO)",
          amount = reimbAmount,
          dateIso = reimbDate,
          note = "Reembolso trabajador · ${rep.rendicionNumber.ifBlank { rep.id }}",
        )
      }
    } else if (walletApp.remainingWalletBalance > 0.0) {
      if (underSpendChoice.equals("DEVOLUCION", ignoreCase = true)) {
        settlementType = "DEVOLUCION"
        returnStatus = "PENDIENTE_TRABAJADOR"
        returnRequestedAmount = walletApp.remainingWalletBalance
        nextAuthStatus = "PENDIENTE_DEVOLUCION_TRABAJADOR"
        nextArchiveStatus = ""
      } else {
        settlementType = "MANTENER_EN_BILLETERA"
        returnStatus = "MANTENIDO_EN_BILLETERA"
      }
    }

    val nextTx = if (debit > 0.0) {
      listOf(
        DemoWalletTx(
          id = "demo_deb_$nowMillis",
          type = "RENDICION_APROBADA",
          amountClp = debit,
          balanceAfterClp = newBalance,
          referenceId = rep.id,
          projectName = rep.projectName,
          note = "Descuento aprobado Finanzas ${rep.rendicionNumber} (Demo · ${rep.items.size} doc.)".trim(),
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
        authStatus = nextAuthStatus,
        financeStatus = "APROBADA_FINANZAS",
        financeApprovedDateIso = resolvedDate,
        walletDebited = true,
        debitedAmount = debit,
        appliedFromWallet = debit,
        remainingWalletBalance = newBalance,
        reimbursableDifference = walletApp.reimbursableDifference,
        settlementType = settlementType,
        returnStatus = returnStatus,
        returnRequestedAmount = returnRequestedAmount,
        reimbursementAmount = reimbAmount,
        reimbursementReceiptDataUrl = reimbReceipt,
        reimbursementDateIso = reimbDate,
        accountingArchiveStatus = nextArchiveStatus,
        rejectionComment = "",
      ),
    )
  }

  // Etapa 7 (solo DEVOLUCION): Trabajador firma + adjunta comprobante y pasa DIRECTO a Archivo Contabilidad (c/c Finanzas)
  fun submitDemoReturnProof(
    state: ExpenseDemoState,
    returnWorkerSignatureDataUrl: String = "",
    returnReceiptDataUrl: String = "",
    returnDateIso: String = currentTodayDateKey(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "PENDIENTE_DEVOLUCION_TRABAJADOR") return state
    val effDate = returnDateIso.trim().ifBlank { currentTodayDateKey() }
    val effReceipt = returnReceiptDataUrl.trim().ifBlank {
      ExpenseDemoAssets.buildSampleTransferReceiptDataUrl(
        title = "COMPROBANTE DEVOLUCION SALDO (DEMO)",
        amount = if (rep.returnRequestedAmount > 0.0) rep.returnRequestedAmount else rep.remainingWalletBalance,
        dateIso = effDate,
        note = "Devolución saldo trabajador · ${rep.rendicionNumber.ifBlank { rep.id }}",
      )
    }
    return state.copy(
      report = rep.copy(
        authStatus = "PENDIENTE_ARCHIVO",
        returnStatus = "DEVOLUCION_ENVIADA",
        accountingArchiveStatus = "PENDIENTE_ARCHIVO",
        returnWorkerSignatureDataUrl = returnWorkerSignatureDataUrl.ifBlank { DEMO_FALLBACK_TINY_PNG },
        returnReceiptDataUrl = effReceipt,
        returnDateIso = effDate,
      ),
    )
  }

  fun financeValidateDemoReturn(state: ExpenseDemoState): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "DEVOLUCION_ENVIADA_A_FINANZAS") return state
    return state.copy(
      report = rep.copy(
        authStatus = "APROBADA_FINANZAS_POR_ENVIAR",
        returnStatus = "DEVOLUCION_VALIDADA",
        accountingArchiveStatus = "PENDIENTE_ARCHIVO",
      ),
    )
  }

  // Etapa 7 -> 8: Finanzas envía paquete PDF a Contabilidad Archivo
  fun markReportSentToArchive(
    state: ExpenseDemoState,
    dispatchId: String = "",
    nowMillis: Long = System.currentTimeMillis(),
  ): ExpenseDemoState {
    val rep = state.report ?: return state
    val cleanId = dispatchId.ifBlank { rep.archiveDispatchId.ifBlank { "SKIP-EMAIL" } }
    return state.copy(
      report = rep.copy(
        authStatus = "PENDIENTE_ARCHIVO",
        accountingArchiveStatus = "PENDIENTE_ARCHIVO",
        sentToArchiveAtMillis = nowMillis,
        archiveDispatchId = cleanId,
        dispatchId = cleanId,
      ),
    )
  }

  // Etapa 8: Contabilidad archiva y cierra
  fun accountingArchiveAndCloseReport(state: ExpenseDemoState): ExpenseDemoState {
    val rep = state.report ?: return state
    if (rep.authStatus != "PENDIENTE_ARCHIVO") return state
    return state.copy(
      report = rep.copy(
        authStatus = "ARCHIVADA_CERRADA",
        accountingArchiveStatus = "ARCHIVADA_CERRADA",
        sentStatus = if (rep.archiveDispatchId.isNotBlank() && rep.archiveDispatchId != "SKIP-EMAIL") "ENVIADO" else rep.sentStatus,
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
      "FINANZAS" -> listOf(state.testEmail, "Supervisor (Demo)", "Contabilidad (Demo)", "Finanzas (Demo)")
      "CONTABILIDAD" -> listOf(state.testEmail, "Supervisor (Demo)", "Contabilidad (Demo)")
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
      report = rep.copy(
        authStatus = nextStatus,
        accountingStatus = if (stageUpper == "CONTABILIDAD") "RECHAZADA_CONTABILIDAD" else rep.accountingStatus,
        financeStatus = if (stageUpper == "FINANZAS") "RECHAZADA_FINANZAS" else rep.financeStatus,
        rejectionComment = cleanComment,
      ),
      rejectionNotices = (listOf(notice) + state.rejectionNotices).take(10),
    )
  }

  private fun revertWalletDebit(state: ExpenseDemoState, rep: DemoReportState): ExpenseDemoState {
    val revertDebit = if (rep.walletDebited) rep.debitedAmount.coerceAtLeast(0.0) else 0.0
    return state.copy(
      wallet = state.wallet.copy(
        balanceClp = state.wallet.balanceClp + revertDebit,
        totalDebitedClp = (state.wallet.totalDebitedClp - revertDebit).coerceAtLeast(0.0),
        transactions = state.wallet.transactions.filterNot {
          it.referenceId == rep.id && it.type == "RENDICION_APROBADA"
        },
      ),
      report = rep.copy(
        authStatus = "PENDIENTE_FINANZAS",
        financeStatus = "PENDIENTE_FINANZAS",
        financeApprovedDateIso = "",
        walletDebited = false,
        debitedAmount = 0.0,
        settlementType = "",
        returnStatus = "",
        returnRequestedAmount = 0.0,
        returnWorkerSignatureDataUrl = "",
        returnReceiptDataUrl = "",
        returnDateIso = "",
        reimbursementAmount = 0.0,
        reimbursementReceiptDataUrl = "",
        reimbursementDateIso = "",
        accountingArchiveStatus = "",
        sentToArchiveAtMillis = 0L,
        archiveDispatchId = "",
      ),
    )
  }

  fun rewindReportStep(state: ExpenseDemoState): ExpenseDemoState {
    val rep = state.report ?: return state
    return when (rep.authStatus) {
      "ARCHIVADA_CERRADA" -> state.copy(
        report = rep.copy(
          authStatus = "PENDIENTE_ARCHIVO",
          accountingArchiveStatus = "PENDIENTE_ARCHIVO",
        ),
      )
      "PENDIENTE_ARCHIVO" -> {
        if (rep.settlementType == "DEVOLUCION" && rep.returnStatus == "DEVOLUCION_ENVIADA") {
          state.copy(
            report = rep.copy(
              authStatus = "PENDIENTE_DEVOLUCION_TRABAJADOR",
              returnStatus = "PENDIENTE_TRABAJADOR",
              returnWorkerSignatureDataUrl = "",
              returnReceiptDataUrl = "",
              returnDateIso = "",
              accountingArchiveStatus = "",
              sentToArchiveAtMillis = 0L,
              archiveDispatchId = "",
            ),
          )
        } else {
          state.copy(
            report = rep.copy(
              authStatus = "APROBADA_FINANZAS_POR_ENVIAR",
              sentToArchiveAtMillis = 0L,
              archiveDispatchId = "",
            ),
          )
        }
      }
      "APROBADA_FINANZAS_POR_ENVIAR" -> {
        if (rep.settlementType == "DEVOLUCION") {
          state.copy(
            report = rep.copy(
              authStatus = "PENDIENTE_DEVOLUCION_TRABAJADOR",
              returnStatus = "PENDIENTE_TRABAJADOR",
              accountingArchiveStatus = "",
            ),
          )
        } else {
          revertWalletDebit(state, rep)
        }
      }
      "DEVOLUCION_ENVIADA_A_FINANZAS" -> state.copy(
        report = rep.copy(
          authStatus = "PENDIENTE_DEVOLUCION_TRABAJADOR",
          returnStatus = "PENDIENTE_TRABAJADOR",
          returnWorkerSignatureDataUrl = "",
          returnReceiptDataUrl = "",
          returnDateIso = "",
        ),
      )
      "PENDIENTE_DEVOLUCION_TRABAJADOR" -> revertWalletDebit(state, rep)
      "PENDIENTE_FINANZAS" -> state.copy(
        report = rep.copy(
          authStatus = "CONFORME_CONTABILIDAD_POR_ENVIAR",
          financeStatus = "",
          sentToFinanceAtMillis = 0L,
          financeDispatchId = "",
        ),
      )
      "CONFORME_CONTABILIDAD_POR_ENVIAR" -> state.copy(
        report = rep.copy(
          authStatus = "PENDIENTE_CONTABILIDAD",
          accountingStatus = "PENDIENTE_CONTABILIDAD",
          accountingSignatureDataUrl = "",
          accountingResolvedDateIso = "",
        ),
      )
      "PENDIENTE_CONTABILIDAD" -> state.copy(
        report = rep.copy(
          authStatus = "APROBADA_SUPERVISOR_POR_ENVIAR",
          accountingStatus = "",
          sentToAccountingAtMillis = 0L,
          accountingDispatchId = "",
        ),
      )
      "APROBADA_SUPERVISOR_POR_ENVIAR" -> state.copy(
        report = rep.copy(
          authStatus = "PENDIENTE_SUPERVISOR",
          approverSignatureDataUrl = "",
          resolvedDateIso = "",
        ),
      )
      else -> {
        val nextSeqMap = state.demoRendicionSeqByYear.toMutableMap()
        val match = Regex("^DEMO-REN-(\\d{4})-(\\d+)$").matchEntire(rep.rendicionNumber.trim())
        if (match != null) {
          val yKey = match.groupValues[1]
          val issuedSeq = match.groupValues[2].toIntOrNull() ?: 0
          if (nextSeqMap[yKey] == issuedSeq) {
            nextSeqMap[yKey] = (issuedSeq - 1).coerceAtLeast(0)
          }
        }
        state.copy(
          demoRendicionSeqByYear = nextSeqMap.toMap(),
          report = rep.copy(
            authStatus = "BORRADOR",
            rendicionNumber = "",
            rejectionComment = "",
          ),
        )
      }
    }
  }

  fun jumpToStep(state: ExpenseDemoState, targetStep: Int): ExpenseDemoState {
    val safeTarget = targetStep.coerceIn(1, 10)
    var cur = state
    repeat(24) {
      if (computeCurrentStep(cur) <= safeTarget) return cur
      if (safeTarget <= 5) {
        if (cur.report != null) {
          while (cur.report?.walletDebited == true) {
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

  fun buildSampleTransferReceiptDataUrl(
    title: String = "COMPROBANTE TRANSFERENCIA BANCARIA (DEMO)",
    amount: Double = 150000.0,
    dateIso: String = currentTodayDateKey(),
    note: String = "Transferencia verificada",
  ): String = runCatching {
    val bmp = Bitmap.createBitmap(720, 420, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.parseColor("#F8FAFC"))
    val cardBg = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
    val border = Paint().apply { color = Color.parseColor("#2E6B3E"); style = Paint.Style.STROKE; strokeWidth = 4f }
    val headBg = Paint().apply { color = Color.parseColor("#2E6B3E"); style = Paint.Style.FILL }
    canvas.drawRect(28f, 24f, 692f, 396f, cardBg)
    canvas.drawRect(28f, 24f, 692f, 396f, border)
    canvas.drawRect(28f, 24f, 692f, 76f, headBg)
    val headText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 20f; isFakeBoldText = true }
    canvas.drawText(title.take(48), 46f, 57f, headText)
    val amtText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#111827"); textSize = 34f; isFakeBoldText = true }
    canvas.drawText("MONTO: ${formatClpCurrency(amount)}", 46f, 138f, amtText)
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334155"); textSize = 18f }
    canvas.drawText("Fecha operación: $dateIso", 46f, 192f, bodyPaint)
    canvas.drawText("Detalle: ${note.take(50)}", 46f, 232f, bodyPaint)
    val okPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#15803D"); textSize = 18f; isFakeBoldText = true }
    canvas.drawText("ESTADO: TRANSFERENCIA EXITOSA · MODO TEST CORE-TEC", 46f, 304f, okPaint)
    val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 14f }
    canvas.drawText("Comprobante simulado para validación PDF ADM-PR-02 (sin validez bancaria)", 46f, 356f, footPaint)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
    bmp.recycle()
    "data:image/jpeg;base64,${Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)}"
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
    canvas.drawText("JPEG comprimido (calidad 0.72) para embeber en PDF Documentos · Sin validez tributaria", 72f, 444f, footPaint)

    val stamped = com.example.export.ExpensePhotoHelper.stampCorrelativeCornerBadge(bmp, itemNumber)
    FileOutputStream(file).use { fos ->
      stamped.compress(Bitmap.CompressFormat.JPEG, 72, fos)
    }
    if (stamped !== bmp) stamped.recycle()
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
            put("financeApprovedDateIso", adv.financeApprovedDateIso)
            put("sentToAccountingAtMillis", adv.sentToAccountingAtMillis)
            put("accountingDispatchId", adv.accountingDispatchId)
            put("accountingHeadName", adv.accountingHeadName)
            put("accountingSignatureDataUrl", adv.accountingSignatureDataUrl)
            put("accountingResolvedDateIso", adv.accountingResolvedDateIso)
            put("transferReceiptDataUrl", adv.transferReceiptDataUrl)
            put("transferDateIso", adv.transferDateIso)
            put("transferNote", adv.transferNote)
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
            put("accountingStatus", rep.accountingStatus)
            put("accountingHeadName", rep.accountingHeadName)
            put("accountingSignatureDataUrl", rep.accountingSignatureDataUrl)
            put("accountingResolvedDateIso", rep.accountingResolvedDateIso)
            put("sentToAccountingAtMillis", rep.sentToAccountingAtMillis)
            put("accountingDispatchId", rep.accountingDispatchId)
            put("financeStatus", rep.financeStatus)
            put("financeHeadName", rep.financeHeadName)
            put("financeApprovedDateIso", rep.financeApprovedDateIso)
            put("sentToFinanceAtMillis", rep.sentToFinanceAtMillis)
            put("financeDispatchId", rep.financeDispatchId)
            put("settlementType", rep.settlementType)
            put("returnStatus", rep.returnStatus)
            put("returnRequestedAmount", rep.returnRequestedAmount)
            put("returnWorkerSignatureDataUrl", rep.returnWorkerSignatureDataUrl)
            put("returnReceiptDataUrl", rep.returnReceiptDataUrl)
            put("returnDateIso", rep.returnDateIso)
            put("reimbursementAmount", rep.reimbursementAmount)
            put("reimbursementReceiptDataUrl", rep.reimbursementReceiptDataUrl)
            put("reimbursementDateIso", rep.reimbursementDateIso)
            put("accountingArchiveStatus", rep.accountingArchiveStatus)
            put("sentToArchiveAtMillis", rep.sentToArchiveAtMillis)
            put("archiveDispatchId", rep.archiveDispatchId)
            put("authStatus", rep.authStatus)
            put("walletDebited", rep.walletDebited)
            put("debitedAmount", rep.debitedAmount)
            put("sentStatus", rep.sentStatus)
            put("dispatchId", rep.dispatchId)
            put("sentAtMillis", rep.sentAtMillis)
            put("rejectionComment", rep.rejectionComment)
            put("rendicionNumber", rep.rendicionNumber)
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
                  put("isSwornDeclaration", it.isSwornDeclaration)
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
        put("demoRendicionSeqByYear", JSONObject().apply {
          state.demoRendicionSeqByYear.forEach { (k, v) -> put(k, v) }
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
        financeApprovedDateIso = o.optString("financeApprovedDateIso"),
        sentToAccountingAtMillis = o.optLong("sentToAccountingAtMillis", 0L),
        accountingDispatchId = o.optString("accountingDispatchId"),
        accountingHeadName = o.optString("accountingHeadName", "Jefa de Contabilidad (Rol Demo)"),
        accountingSignatureDataUrl = o.optString("accountingSignatureDataUrl"),
        accountingResolvedDateIso = o.optString("accountingResolvedDateIso"),
        transferReceiptDataUrl = o.optString("transferReceiptDataUrl"),
        transferDateIso = o.optString("transferDateIso"),
        transferNote = o.optString("transferNote"),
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
          val hasRec = io.optBoolean("hasReceipt", true)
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
              hasReceipt = hasRec,
              isSwornDeclaration = io.optBoolean("isSwornDeclaration", !hasRec),
            ),
          )
        }
      }
      val rawAuth = o.optString("authStatus", "BORRADOR")
      val normalizedAuth = when (rawAuth) {
        "PENDIENTE" -> "PENDIENTE_SUPERVISOR"
        "APROBADA", "CONTABILIZADA_APROBADA" -> "ARCHIVADA_CERRADA"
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
        accountingStatus = o.optString("accountingStatus"),
        accountingHeadName = o.optString("accountingHeadName", "Jefa de Contabilidad (Rol Demo)"),
        accountingSignatureDataUrl = o.optString("accountingSignatureDataUrl"),
        accountingResolvedDateIso = o.optString("accountingResolvedDateIso"),
        sentToAccountingAtMillis = o.optLong("sentToAccountingAtMillis", 0L),
        accountingDispatchId = o.optString("accountingDispatchId"),
        financeStatus = o.optString("financeStatus"),
        financeHeadName = o.optString("financeHeadName", "Jefa de Finanzas (Rol Demo)"),
        financeApprovedDateIso = o.optString("financeApprovedDateIso"),
        sentToFinanceAtMillis = o.optLong("sentToFinanceAtMillis", 0L),
        financeDispatchId = o.optString("financeDispatchId"),
        settlementType = o.optString("settlementType"),
        returnStatus = o.optString("returnStatus"),
        returnRequestedAmount = o.optDouble("returnRequestedAmount", 0.0),
        returnWorkerSignatureDataUrl = o.optString("returnWorkerSignatureDataUrl"),
        returnReceiptDataUrl = o.optString("returnReceiptDataUrl"),
        returnDateIso = o.optString("returnDateIso"),
        reimbursementAmount = o.optDouble("reimbursementAmount", 0.0),
        reimbursementReceiptDataUrl = o.optString("reimbursementReceiptDataUrl"),
        reimbursementDateIso = o.optString("reimbursementDateIso"),
        accountingArchiveStatus = o.optString("accountingArchiveStatus"),
        sentToArchiveAtMillis = o.optLong("sentToArchiveAtMillis", 0L),
        archiveDispatchId = o.optString("archiveDispatchId"),
        authStatus = normalizedAuth,
        walletDebited = o.optBoolean("walletDebited", false),
        debitedAmount = o.optDouble("debitedAmount", 0.0),
        sentStatus = o.optString("sentStatus", "NONE"),
        dispatchId = o.optString("dispatchId"),
        sentAtMillis = o.optLong("sentAtMillis", 0L),
        rejectionComment = o.optString("rejectionComment"),
        rendicionNumber = o.optString("rendicionNumber"),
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
    val seqObj = root.optJSONObject("demoRendicionSeqByYear")
    val seqMap = buildMap {
      if (seqObj != null) {
        val keys = seqObj.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          put(k, seqObj.optInt(k, 0).coerceAtLeast(0))
        }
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
      demoRendicionSeqByYear = seqMap,
    )
  }.getOrDefault(fallback)
}
