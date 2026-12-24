import {
  computeExpenseReportTotals,
  computeWalletApplication,
  currentTodayDateKey,
  formatClpCurrency,
  formatDemoRendicionNumber,
  isExpenseItemFutureMonth,
  normalizeEmail,
  normalizeExpenseMonthPeriod,
  resolveRendicionYearFromIso,
} from './models.js';
import { stampCorrelativeCornerBadgeOnCanvas } from './outbox-dispatch.js';

export const DEMO_SANDBOX_STORAGE_KEY = 'avance_wtg_expense_demo_sandbox_v1';

const FALLBACK_TINY_PNG_DATA_URL =
  'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';

export function generateDemoDispatchId(docType = 'RENDICION', now = new Date()) {
  const prefix = String(docType || '').toUpperCase() === 'ANTICIPO' ? 'TEST-ANT' : 'TEST-REND';
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let rand = '';
  for (let i = 0; i < 4; i++) {
    rand += chars[Math.floor(Math.random() * chars.length)];
  }
  return `${prefix}-${y}${m}${d}-${rand}`;
}

export function createEmptyDemoState({
  userEmail = '',
  userName = '',
  workerRut = '',
  workerRole = 'Administrador Platinum',
  defaultProjectName = 'Proyecto Demo CORE-TEC',
} = {}) {
  const cleanEmail = normalizeEmail(userEmail);
  return {
    version: 3,
    testEmail: cleanEmail,
    workerName: String(userName || cleanEmail.split('@')[0] || 'Usuario Demo').trim(),
    workerRut: String(workerRut || '12.345.678-9').trim(),
    workerRole: String(workerRole || 'Administrador Platinum').trim(),
    defaultProjectName: String(defaultProjectName || 'Proyecto Demo CORE-TEC').trim(),
    wallet: {
      balanceClp: 0,
      totalCreditedClp: 0,
      totalDebitedClp: 0,
      transactions: [],
    },
    advance: null,
    report: null,
    photos: [],
    dispatchLogs: [],
    rejectionNotices: [],
    demoRendicionSeqByYear: {},
  };
}

export function loadDemoSandboxState(defaults = {}) {
  const base = createEmptyDemoState(defaults);
  if (typeof localStorage === 'undefined') return base;
  try {
    const raw = localStorage.getItem(DEMO_SANDBOX_STORAGE_KEY);
    if (!raw) return base;
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object') return base;
    let normalizedReport = parsed.report || null;
    if (normalizedReport) {
      if (normalizedReport.authStatus === 'PENDIENTE') {
        normalizedReport = { ...normalizedReport, authStatus: 'PENDIENTE_SUPERVISOR' };
      } else if (normalizedReport.authStatus === 'APROBADA') {
        normalizedReport = { ...normalizedReport, authStatus: 'ARCHIVADA_CERRADA' };
      } else if (normalizedReport.authStatus === 'RECHAZADA') {
        normalizedReport = { ...normalizedReport, authStatus: 'RECHAZADA_SUPERVISOR' };
      } else if (normalizedReport.authStatus === 'CONTABILIZADA_APROBADA') {
        normalizedReport = { ...normalizedReport, authStatus: 'ARCHIVADA_CERRADA' };
      } else if (normalizedReport.authStatus === 'DEVOLUCION_ENVIADA_A_FINANZAS') {
        normalizedReport = {
          ...normalizedReport,
          authStatus: 'PENDIENTE_ARCHIVO',
          returnStatus: 'DEVOLUCION_ENVIADA',
          accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
        };
      }
    }
    return {
      ...base,
      ...parsed,
      report: normalizedReport,
      testEmail: normalizeEmail(parsed.testEmail || base.testEmail),
      wallet: {
        ...base.wallet,
        ...(parsed.wallet || {}),
        transactions: Array.isArray(parsed.wallet?.transactions) ? parsed.wallet.transactions : [],
      },
      photos: Array.isArray(parsed.photos) ? parsed.photos : [],
      dispatchLogs: Array.isArray(parsed.dispatchLogs) ? parsed.dispatchLogs : [],
      rejectionNotices: Array.isArray(parsed.rejectionNotices) ? parsed.rejectionNotices : [],
      demoRendicionSeqByYear:
        parsed.demoRendicionSeqByYear && typeof parsed.demoRendicionSeqByYear === 'object'
          ? parsed.demoRendicionSeqByYear
          : {},
    };
  } catch {
    return base;
  }
}

export function saveDemoSandboxState(demoState) {
  if (typeof localStorage === 'undefined') return;
  try {
    const toStore = {
      ...demoState,
      photos: (Array.isArray(demoState?.photos) ? demoState.photos : []).slice(0, 8),
      dispatchLogs: (Array.isArray(demoState?.dispatchLogs) ? demoState.dispatchLogs : []).slice(0, 20),
      rejectionNotices: (Array.isArray(demoState?.rejectionNotices) ? demoState.rejectionNotices : []).slice(0, 10),
    };
    localStorage.setItem(DEMO_SANDBOX_STORAGE_KEY, JSON.stringify(toStore));
  } catch {
    // Ignore storage quota errors if large user photos were attached
  }
}

export function clearDemoSandboxState(defaults = {}) {
  const fresh = createEmptyDemoState(defaults);
  if (typeof localStorage !== 'undefined') {
    try {
      localStorage.removeItem(DEMO_SANDBOX_STORAGE_KEY);
    } catch {}
  }
  return fresh;
}

/**
 * 10-step ADM-PR-02 Sandbox Tracker:
 * 1..5 = Anticipo (ADM-FO-06 v02):
 *   1: Crear anticipo | 2: Sup. V°B° | 3: Mail Finanzas | 4: Finanzas + Mail Contab. | 5: Contab. Transferencia (+$)
 * 6..10 = Rendición (ADM-PR-02 / ADM-FO-04 v02):
 *   6: Boletas + Fotos | 7: Sup. V°B° | 8: Contabilidad Conforme + DEMO-REN | 9: Finanzas (-$ + Liquidación) | 10: Contabilidad Archivo y Cierre
 */
export function computeCurrentDemoStep(demoState) {
  const adv = demoState?.advance;
  const rep = demoState?.report;
  const repStatus = String(rep?.authStatus || '');

  const resolveReportStep = () => {
    if (!rep || repStatus === 'BORRADOR' || repStatus.startsWith('RECHAZADA')) return 6;
    if (repStatus === 'PENDIENTE_SUPERVISOR' || repStatus === 'APROBADA_SUPERVISOR_POR_ENVIAR') return 7;
    if (repStatus === 'PENDIENTE_CONTABILIDAD' || repStatus === 'CONFORME_CONTABILIDAD_POR_ENVIAR') return 8;
    if (
      repStatus === 'PENDIENTE_FINANZAS' ||
      repStatus === 'PENDIENTE_DEVOLUCION_TRABAJADOR' ||
      repStatus === 'APROBADA_FINANZAS_POR_ENVIAR'
    ) {
      return 9;
    }
    if (repStatus === 'PENDIENTE_ARCHIVO' || repStatus === 'ARCHIVADA_CERRADA') return 10;
    return 6;
  };

  if (!adv || String(adv.status || '').startsWith('RECHAZADA_')) {
    if (rep) return resolveReportStep();
    if ((demoState?.wallet?.balanceClp || 0) > 0) return 6;
    return 1;
  }
  if (adv.status === 'PENDIENTE_SUPERVISOR') return 2;
  if (adv.status === 'APROBADA_SUPERVISOR_POR_ENVIAR') return 3;
  if (adv.status === 'ENVIADA_A_FINANZAS' || adv.status === 'APROBADA_FINANZAS_POR_ENVIAR') return 4;
  if (adv.status === 'ENVIADA_A_CONTABILIDAD') return 5;
  return resolveReportStep();
}

export function createDemoAdvance(demoState, {
  amount = 150000,
  reason = 'Peajes, combustible y alimentación en terreno (Demo)',
  projectName = '',
  workerName = '',
  workerRut = '',
  workerRole = '',
  requesterSignatureDataUrl = '',
  testEmail = '',
  bankName = 'Banco de Chile (Demo)',
  bankAccountType = 'Cuenta Vista / RUT',
  bankAccountNumber = '12345678',
} = {}) {
  const cleanEmail = normalizeEmail(testEmail || demoState.testEmail);
  const cleanAmount = Math.max(1000, Math.round(Number(amount) || 0));
  const now = Date.now();
  const today = currentTodayDateKey();
  const adv = {
    id: `demo_adv_${now}`,
    requesterUid: 'demo_platinum_uid',
    requesterEmail: cleanEmail,
    workerEmail: cleanEmail,
    requesterName: String(workerName || demoState.workerName || 'Usuario Demo').trim(),
    workerName: String(workerName || demoState.workerName || 'Usuario Demo').trim(),
    requesterRut: String(workerRut || demoState.workerRut || '12.345.678-9').trim(),
    workerRut: String(workerRut || demoState.workerRut || '12.345.678-9').trim(),
    requesterRole: String(workerRole || demoState.workerRole || 'Administrador Platinum').trim(),
    workerRole: String(workerRole || demoState.workerRole || 'Administrador Platinum').trim(),
    projectId: 'demo_project',
    projectName: String(projectName || demoState.defaultProjectName || 'Proyecto Demo CORE-TEC').trim(),
    amount: cleanAmount,
    reason: String(reason || '').trim() || 'Anticipo operacional de prueba',
    status: 'PENDIENTE_SUPERVISOR',
    requesterSignatureDataUrl: requesterSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
    workerSignatureDataUrl: requesterSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
    approverEmail: cleanEmail,
    approverName: `${String(workerName || demoState.workerName || 'Supervisor').trim()} (Rol Supervisor Demo)`,
    approverSignatureDataUrl: '',
    supervisorApprovedDateIso: '',
    supervisorResolvedDateIso: '',
    sentToFinanceAtMillis: 0,
    financeDispatchId: '',
    financeHeadEmail: cleanEmail,
    financeHeadName: 'Jefa de Finanzas (Rol Demo)',
    financeSignatureDataUrl: '',
    financeApprovedDateIso: '',
    financeResolvedDateIso: '',
    sentToAccountingAtMillis: 0,
    accountingDispatchId: '',
    accountingHeadEmail: cleanEmail,
    accountingHeadName: 'Jefa de Contabilidad (Rol Demo)',
    accountingSignatureDataUrl: '',
    accountingResolvedDateIso: '',
    transferReceiptDataUrl: '',
    transferDateIso: '',
    transferNote: '',
    bankName,
    bankAccountType,
    bankAccountNumber,
    walletCredited: false,
    rejectionComment: '',
    requestedAtMillis: now,
    requestedDateIso: today,
    periodStartIso: today,
    submissionDate: today,
  };
  return {
    ...demoState,
    testEmail: cleanEmail,
    advance: adv,
  };
}

export function supervisorApproveDemoAdvance(demoState, { approverSignatureDataUrl = '' } = {}) {
  if (!demoState?.advance || demoState.advance.status !== 'PENDIENTE_SUPERVISOR') return demoState;
  const today = currentTodayDateKey();
  return {
    ...demoState,
    advance: {
      ...demoState.advance,
      status: 'APROBADA_SUPERVISOR_POR_ENVIAR',
      approverSignatureDataUrl: approverSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      supervisorApprovedDateIso: today,
      supervisorResolvedDateIso: today,
      rejectionComment: '',
    },
  };
}

export function rejectDemoAdvanceAtStage(demoState, { stage = 'SUPERVISOR', comment = '' } = {}) {
  if (!demoState?.advance) return demoState;
  const stageUpper = String(stage || 'SUPERVISOR').toUpperCase();
  const nextStatus =
    stageUpper === 'CONTABILIDAD'
      ? 'RECHAZADA_CONTABILIDAD'
      : stageUpper === 'FINANZAS'
        ? 'RECHAZADA_FINANZAS'
        : 'RECHAZADA_SUPERVISOR';
  const cleanComment = String(comment || '').trim() || `Rechazado en etapa ${stageUpper} (prueba demo)`;
  const notice = {
    id: `rej_${Date.now()}`,
    stage: `ANTICIPO_${stageUpper}`,
    comment: cleanComment,
    chainEmails: [demoState.testEmail, 'Supervisor (Demo)', 'Finanzas (Demo)', 'Contabilidad (Demo)'].filter(Boolean),
    timestampMillis: Date.now(),
  };
  return {
    ...demoState,
    advance: {
      ...demoState.advance,
      status: nextStatus,
      rejectionComment: cleanComment,
    },
    rejectionNotices: [notice, ...(demoState.rejectionNotices || [])],
  };
}

export function markDemoAdvanceSentToFinance(demoState, dispatchId = '') {
  if (!demoState?.advance) return demoState;
  return {
    ...demoState,
    advance: {
      ...demoState.advance,
      status: 'ENVIADA_A_FINANZAS',
      sentToFinanceAtMillis: Date.now(),
      financeDispatchId: dispatchId || demoState.advance.financeDispatchId || 'SKIP-EMAIL',
    },
  };
}

export function financeApproveDemoAdvance(
  demoState,
  {
    transferReceiptDataUrl = '',
    transferDateIso = '',
    transferNote = '',
  } = {}
) {
  if (!demoState?.advance || demoState.advance.status !== 'ENVIADA_A_FINANZAS') return demoState;
  if (demoState.advance.walletCredited) return demoState;
  const amount = Math.max(0, Number(demoState.advance.amount) || 0);
  const newBalance = (Number(demoState.wallet?.balanceClp) || 0) + amount;
  const today = String(transferDateIso || '').trim() || currentTodayDateKey();
  const cleanNote = String(transferNote || '').trim() || 'Depósito transferido y abonado por Finanzas (Demo)';
  const proofUrl = String(transferReceiptDataUrl || '').trim() || buildSampleTransferReceiptDataUrl({
    title: 'COMPROBANTE DEPÓSITO ANTICIPO FINANZAS (DEMO)',
    amount,
    dateIso: today,
    note: cleanNote,
  });
  const tx = {
    id: `demo_cred_${Date.now()}`,
    type: 'ANTICIPO_APROBADO',
    amountClp: amount,
    balanceAfterClp: newBalance,
    referenceId: demoState.advance.id,
    projectName: demoState.advance.projectName,
    note: `Anticipo depositado por Finanzas (Demo): ${demoState.advance.reason}`,
    actorEmail: demoState.testEmail,
    createdAtMillis: Date.now(),
  };
  return {
    ...demoState,
    wallet: {
      balanceClp: newBalance,
      totalCreditedClp: (Number(demoState.wallet?.totalCreditedClp) || 0) + amount,
      totalDebitedClp: Number(demoState.wallet?.totalDebitedClp) || 0,
      transactions: [tx, ...(demoState.wallet?.transactions || [])],
    },
    advance: {
      ...demoState.advance,
      status: 'APROBADA_FINANZAS_POR_ENVIAR',
      financeSignatureDataUrl: '',
      financeApprovedDateIso: today,
      financeResolvedDateIso: today,
      transferReceiptDataUrl: proofUrl,
      transferDateIso: today,
      transferNote: cleanNote,
      walletCredited: true,
      rejectionComment: '',
    },
  };
}

export function markDemoAdvanceSentToAccounting(demoState, dispatchId = '') {
  if (!demoState?.advance) return demoState;
  return {
    ...demoState,
    advance: {
      ...demoState.advance,
      status: 'ENVIADA_A_CONTABILIDAD',
      sentToAccountingAtMillis: Date.now(),
      accountingDispatchId: dispatchId || demoState.advance.accountingDispatchId || 'SKIP-EMAIL',
    },
  };
}

export function accountingApproveAndCreditDemoAdvance(
  demoState,
  {
    accountingSignatureDataUrl = '',
    todayIso = '',
  } = {}
) {
  const adv = demoState?.advance;
  if (!adv || adv.status !== 'ENVIADA_A_CONTABILIDAD') return demoState;
  if (!adv.walletCredited || !adv.transferReceiptDataUrl) return demoState;
  const resolvedToday = String(todayIso || '').trim() || currentTodayDateKey();
  return {
    ...demoState,
    advance: {
      ...adv,
      status: 'CONTABILIZADA_APROBADA',
      accountingSignatureDataUrl: accountingSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      accountingResolvedDateIso: resolvedToday,
    },
  };
}

export function rewindDemoAdvanceStep(demoState) {
  const adv = demoState?.advance;
  if (!adv) return demoState;
  const st = String(adv.status || '');

  if (st === 'CONTABILIZADA_APROBADA') {
    return {
      ...demoState,
      advance: {
        ...adv,
        status: 'ENVIADA_A_CONTABILIDAD',
        accountingSignatureDataUrl: '',
        accountingResolvedDateIso: '',
      },
    };
  }
  if (st === 'ENVIADA_A_CONTABILIDAD') {
    return {
      ...demoState,
      advance: {
        ...adv,
        status: 'APROBADA_FINANZAS_POR_ENVIAR',
        sentToAccountingAtMillis: 0,
        accountingDispatchId: '',
      },
    };
  }
  if (st === 'APROBADA_FINANZAS_POR_ENVIAR') {
    const revertAmt = adv.walletCredited ? Math.max(0, Number(adv.amount) || 0) : 0;
    const nextBalance = Math.max(0, (Number(demoState.wallet?.balanceClp) || 0) - revertAmt);
    const nextCredited = Math.max(0, (Number(demoState.wallet?.totalCreditedClp) || 0) - revertAmt);
    const nextTxs = (demoState.wallet?.transactions || []).filter(
      (tx) => !(tx.referenceId === adv.id && tx.type === 'ANTICIPO_APROBADO')
    );
    return {
      ...demoState,
      wallet: {
        ...demoState.wallet,
        balanceClp: nextBalance,
        totalCreditedClp: nextCredited,
        transactions: nextTxs,
      },
      advance: {
        ...adv,
        status: 'ENVIADA_A_FINANZAS',
        financeSignatureDataUrl: '',
        financeApprovedDateIso: '',
        financeResolvedDateIso: '',
        transferReceiptDataUrl: '',
        transferDateIso: '',
        transferNote: '',
        walletCredited: false,
      },
    };
  }
  if (st === 'ENVIADA_A_FINANZAS') {
    return {
      ...demoState,
      advance: {
        ...adv,
        status: 'APROBADA_SUPERVISOR_POR_ENVIAR',
        sentToFinanceAtMillis: 0,
        financeDispatchId: '',
      },
    };
  }
  if (st === 'APROBADA_SUPERVISOR_POR_ENVIAR') {
    return {
      ...demoState,
      advance: {
        ...adv,
        status: 'PENDIENTE_SUPERVISOR',
        approverSignatureDataUrl: '',
        supervisorApprovedDateIso: '',
        supervisorResolvedDateIso: '',
      },
    };
  }
  return {
    ...demoState,
    advance: null,
  };
}

export function buildDefaultDemoExpenseItems(dateIso = currentTodayDateKey()) {
  return [
    {
      id: 'demo_item_1',
      date: dateIso,
      docType: 'Boleta',
      documentType: 'Boleta',
      docNumber: '458921',
      vendor: 'Copec Ruta 5 Norte',
      supplier: 'Copec Ruta 5 Norte',
      category: 'Combustible',
      description: 'Carga diésel camioneta faena (Demo)',
      amount: 65000,
      hasReceipt: true,
      isSwornDeclaration: false,
    },
    {
      id: 'demo_item_2',
      date: dateIso,
      docType: 'Boleta',
      documentType: 'Boleta',
      docNumber: '112840',
      vendor: 'Restaurant El Parque',
      supplier: 'Restaurant El Parque',
      category: 'Alimentación',
      description: 'Colación cuadrilla terreno (Demo)',
      amount: 45000,
      hasReceipt: true,
      isSwornDeclaration: false,
    },
  ];
}

export function upsertDemoReport(demoState, {
  projectName = '',
  items = [],
  photos = null,
  periodMonth = '',
  periodFrom = '',
  periodTo = '',
  workerName = '',
  workerRut = '',
  workerRole = '',
  workerSignatureDataUrl = '',
} = {}) {
  const today = currentTodayDateKey();
  const cleanItems = (Array.isArray(items) ? items : []).map((it, idx) => {
    const hasRec = it.hasReceipt !== false;
    return {
      id: it.id || `demo_item_${Date.now()}_${idx + 1}`,
      date: it.date || today,
      docType: it.docType || it.documentType || 'Boleta',
      documentType: it.docType || it.documentType || 'Boleta',
      docNumber: String(it.docNumber || '').trim(),
      vendor: String(it.vendor || it.supplier || '').trim() || `Comercio Demo #${idx + 1}`,
      supplier: String(it.vendor || it.supplier || '').trim() || `Comercio Demo #${idx + 1}`,
      category: it.category || 'Otros',
      description: String(it.description || '').trim(),
      amount: Math.max(0, Math.round(Number(it.amount) || 0)),
      hasReceipt: hasRec,
      isSwornDeclaration: Boolean(it.isSwornDeclaration) || !hasRec,
    };
  });
  const walletBalance = Number(demoState.wallet?.balanceClp) || 0;
  const total = cleanItems.reduce((acc, it) => acc + it.amount, 0);
  const walletApp = computeWalletApplication(walletBalance, total);
  const prev = demoState.report || {};
  const targetYm = String(
    periodMonth ||
      (periodFrom ? String(periodFrom).slice(0, 7) : '') ||
      (prev.periodFrom ? String(prev.periodFrom).slice(0, 7) : '') ||
      today.slice(0, 7)
  ).slice(0, 7);
  const monthBounds = normalizeExpenseMonthPeriod(targetYm);
  const rep = {
    id: prev.id || `demo_rep_${Date.now()}`,
    userEmail: demoState.testEmail,
    workerEmail: demoState.testEmail,
    workerName: String(workerName || demoState.workerName || 'Usuario Demo').trim(),
    workerRut: String(workerRut || demoState.workerRut || '12.345.678-9').trim(),
    workerRole: String(workerRole || demoState.workerRole || 'Administrador Platinum').trim(),
    projectName: String(projectName || demoState.advance?.projectName || demoState.defaultProjectName || 'Proyecto Demo CORE-TEC').trim(),
    periodFrom: monthBounds.periodFrom,
    periodTo: monthBounds.periodTo,
    submissionDate: today,
    advanceAmount: walletBalance,
    appliedFromWallet: walletApp.appliedFromWallet,
    remainingWalletBalance: walletApp.remainingWalletBalance,
    reimbursableDifference: walletApp.reimbursableDifference,
    includeSignature: true,
    workerSignatureDataUrl: workerSignatureDataUrl || prev.workerSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
    approverSignatureDataUrl: prev.approverSignatureDataUrl || '',
    approverName: `${String(workerName || demoState.workerName || 'Supervisor').trim()} (Rol Supervisor Demo)`,
    approverEmail: demoState.testEmail,
    resolvedDateIso: prev.resolvedDateIso || '',
    accountingStatus: prev.accountingStatus || '',
    accountingHeadName: prev.accountingHeadName || 'Jefa de Contabilidad (Rol Demo)',
    accountingSignatureDataUrl: prev.accountingSignatureDataUrl || '',
    accountingResolvedDateIso: prev.accountingResolvedDateIso || '',
    sentToAccountingAtMillis: Number(prev.sentToAccountingAtMillis) || 0,
    accountingDispatchId: prev.accountingDispatchId || '',
    financeStatus: prev.financeStatus || '',
    financeHeadName: prev.financeHeadName || 'Jefa de Finanzas (Rol Demo)',
    financeSignatureDataUrl: '',
    financeApprovedDateIso: prev.financeApprovedDateIso || '',
    financeResolvedDateIso: prev.financeResolvedDateIso || '',
    sentToFinanceAtMillis: Number(prev.sentToFinanceAtMillis) || 0,
    financeDispatchId: prev.financeDispatchId || '',
    settlementType: prev.settlementType || '',
    returnStatus: prev.returnStatus || '',
    returnRequestedAmount: Number(prev.returnRequestedAmount) || 0,
    returnWorkerSignatureDataUrl: prev.returnWorkerSignatureDataUrl || '',
    returnReceiptDataUrl: prev.returnReceiptDataUrl || '',
    returnDateIso: prev.returnDateIso || '',
    reimbursementAmount: Number(prev.reimbursementAmount) || 0,
    reimbursementReceiptDataUrl: prev.reimbursementReceiptDataUrl || '',
    reimbursementDateIso: prev.reimbursementDateIso || '',
    accountingArchiveStatus: prev.accountingArchiveStatus || '',
    sentToArchiveAtMillis: Number(prev.sentToArchiveAtMillis) || 0,
    archiveDispatchId: prev.archiveDispatchId || '',
    authStatus: prev.authStatus === 'ARCHIVADA_CERRADA' ? 'ARCHIVADA_CERRADA' : prev.authStatus || 'BORRADOR',
    walletDebited: Boolean(prev.walletDebited),
    debitedAmount: Number(prev.debitedAmount) || 0,
    sentStatus: prev.sentStatus || 'NONE',
    dispatchId: prev.dispatchId || '',
    sentAtMillis: Number(prev.sentAtMillis) || 0,
    rejectionComment: prev.rejectionComment || '',
    rendicionNumber: prev.rendicionNumber || '',
    items: cleanItems,
  };
  const totals = computeExpenseReportTotals(rep);
  rep.computedTotal = totals.totalAmount;
  rep.differenceAmount = totals.differenceAmount;
  rep.differenceLabel = totals.differenceLabel;
  return {
    ...demoState,
    ...(Array.isArray(photos) ? { photos } : {}),
    report: rep,
  };
}

export function startNewDemoReportKeepingWallet(demoState) {
  return {
    ...demoState,
    report: null,
    photos: [],
  };
}

// Etapa 1 -> Etapa 2 (Trabajador firma, asigna DEMO-REN-AAAA-NNN y envía a Supervisor; bloquea meses futuros y exige >= 1 foto por ítem)
export function submitDemoReportForApproval(demoState) {
  const rep = demoState?.report;
  if (!rep || !Array.isArray(rep.items) || rep.items.length === 0) return demoState;
  const photosCount = Array.isArray(demoState.photos) ? demoState.photos.length : 0;
  if (photosCount < rep.items.length) return demoState;
  if (rep.items.some((it) => isExpenseItemFutureMonth(it.date, rep.periodFrom, rep.periodTo))) {
    return demoState;
  }
  const yearNum = resolveRendicionYearFromIso(rep.periodFrom || rep.submissionDate || currentTodayDateKey());
  const yearKey = String(yearNum);
  const prevSeqMap =
    demoState.demoRendicionSeqByYear && typeof demoState.demoRendicionSeqByYear === 'object'
      ? { ...demoState.demoRendicionSeqByYear }
      : {};
  let assignedDemoNumber = String(rep.rendicionNumber || '').trim();
  if (!assignedDemoNumber) {
    const nextSeq = Math.max(0, Math.round(Number(prevSeqMap[yearKey]) || 0)) + 1;
    prevSeqMap[yearKey] = nextSeq;
    assignedDemoNumber = formatDemoRendicionNumber(yearNum, nextSeq);
  }
  return {
    ...demoState,
    demoRendicionSeqByYear: prevSeqMap,
    report: {
      ...rep,
      rendicionNumber: assignedDemoNumber,
      authStatus: 'PENDIENTE_SUPERVISOR',
      rejectionComment: '',
    },
  };
}

// Etapa 2: Supervisor V°B° (NO descuenta billetera)
export function supervisorApproveDemoReport(demoState, { approverSignatureDataUrl = '' } = {}) {
  if (!demoState?.report || demoState.report.authStatus !== 'PENDIENTE_SUPERVISOR') return demoState;
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'APROBADA_SUPERVISOR_POR_ENVIAR',
      approverSignatureDataUrl: approverSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      resolvedDateIso: currentTodayDateKey(),
      rejectionComment: '',
    },
  };
}

// Etapa 2 -> Etapa 5 (Supervisor envía a Contabilidad)
export function markDemoReportSentToAccounting(demoState, dispatchId = '') {
  if (!demoState?.report) return demoState;
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'PENDIENTE_CONTABILIDAD',
      accountingStatus: 'PENDIENTE_CONTABILIDAD',
      sentToAccountingAtMillis: Date.now(),
      accountingDispatchId: dispatchId || demoState.report.accountingDispatchId || 'SKIP-EMAIL',
      dispatchId: dispatchId || demoState.report.dispatchId || 'SKIP-EMAIL',
    },
  };
}

// Etapa 5: Contabilidad revisa respaldos/DJ, estampa 3ª firma y deriva a Finanzas (SIN descontar billetera todavía)
export function accountingApproveDemoReport(
  demoState,
  { todayIso = '', resolvedDateIso = '', accountingSignatureDataUrl = '' } = {}
) {
  if (!demoState?.report || demoState.report.authStatus !== 'PENDIENTE_CONTABILIDAD') return demoState;
  const resolvedDate = String(todayIso || resolvedDateIso || '').trim() || currentTodayDateKey();
  const yearNum = resolveRendicionYearFromIso(demoState.report.periodFrom || resolvedDate);
  const yearKey = String(yearNum);
  const prevSeqMap =
    demoState.demoRendicionSeqByYear && typeof demoState.demoRendicionSeqByYear === 'object'
      ? { ...demoState.demoRendicionSeqByYear }
      : {};
  let assignedDemoNumber = String(demoState.report.rendicionNumber || '').trim();
  if (!assignedDemoNumber) {
    const nextSeq = Math.max(0, Math.round(Number(prevSeqMap[yearKey]) || 0)) + 1;
    prevSeqMap[yearKey] = nextSeq;
    assignedDemoNumber = formatDemoRendicionNumber(yearNum, nextSeq);
  }
  return {
    ...demoState,
    demoRendicionSeqByYear: prevSeqMap,
    report: {
      ...demoState.report,
      authStatus: 'CONFORME_CONTABILIDAD_POR_ENVIAR',
      accountingStatus: 'CONFORME_CONTABILIDAD',
      accountingSignatureDataUrl: accountingSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      accountingResolvedDateIso: resolvedDate,
      rendicionNumber: assignedDemoNumber,
      rejectionComment: '',
    },
  };
}

// Etapa 5 -> Etapa 6 (Contabilidad envía a Finanzas)
export function markDemoReportSentToFinance(demoState, dispatchId = '') {
  if (!demoState?.report) return demoState;
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'PENDIENTE_FINANZAS',
      financeStatus: 'PENDIENTE_FINANZAS',
      sentToFinanceAtMillis: Date.now(),
      financeDispatchId: dispatchId || demoState.report.financeDispatchId || 'SKIP-EMAIL',
      dispatchId: dispatchId || demoState.report.dispatchId || 'SKIP-EMAIL',
    },
  };
}

// Etapas 6-7: Finanzas firma, APRUEBA FINAL, DESCUENTA BILLETERA y resuelve liquidación (REEMBOLSO / DEVOLUCION / MANTENER_EN_BILLETERA / SIN_DIFERENCIA)
export function financeApproveAndDebitDemoReport(
  demoState,
  {
    financeSignatureDataUrl = '',
    underSpendChoice = 'MANTENER_EN_BILLETERA', // 'DEVOLUCION' | 'MANTENER_EN_BILLETERA'
    reimbursementReceiptDataUrl = '',
    reimbursementDateIso = '',
    todayIso = '',
  } = {}
) {
  const rep = demoState?.report;
  if (!rep || rep.authStatus !== 'PENDIENTE_FINANZAS') return demoState;
  if (rep.walletDebited) return demoState;

  const resolvedDate = String(todayIso || '').trim() || currentTodayDateKey();
  const total = (rep.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
  const currentBalance = Number(demoState.wallet?.balanceClp) || 0;
  const walletApp = computeWalletApplication(currentBalance, total);
  const debit = walletApp.appliedFromWallet;
  const newBalance = walletApp.remainingWalletBalance;

  let settlementType = 'SIN_DIFERENCIA';
  let returnStatus = '';
  let returnRequestedAmount = 0;
  let reimbReceipt = '';
  let reimbDate = '';
  let reimbAmount = 0;
  let nextAuthStatus = 'APROBADA_FINANZAS_POR_ENVIAR';
  let nextArchiveStatus = 'PENDIENTE_ARCHIVO';

  if (walletApp.reimbursableDifference > 0) {
    settlementType = 'REEMBOLSO';
    reimbAmount = walletApp.reimbursableDifference;
    reimbDate = String(reimbursementDateIso || '').trim() || resolvedDate;
    reimbReceipt = String(reimbursementReceiptDataUrl || '').trim() || buildSampleTransferReceiptDataUrl({
      title: 'COMPROBANTE REEMBOLSO FINANZAS (DEMO)',
      amount: reimbAmount,
      dateIso: reimbDate,
      note: `Reembolso al trabajador · ${rep.rendicionNumber || rep.id}`,
    });
  } else if (walletApp.remainingWalletBalance > 0) {
    if (String(underSpendChoice).toUpperCase() === 'DEVOLUCION') {
      settlementType = 'DEVOLUCION';
      returnStatus = 'PENDIENTE_TRABAJADOR';
      returnRequestedAmount = walletApp.remainingWalletBalance;
      nextAuthStatus = 'PENDIENTE_DEVOLUCION_TRABAJADOR';
      nextArchiveStatus = '';
    } else {
      settlementType = 'MANTENER_EN_BILLETERA';
      returnStatus = 'MANTENIDO_EN_BILLETERA';
    }
  }

  const newTransactions = [...(demoState.wallet?.transactions || [])];
  if (debit > 0) {
    newTransactions.unshift({
      id: `demo_deb_${Date.now()}`,
      type: 'RENDICION_APROBADA',
      amountClp: debit,
      balanceAfterClp: newBalance,
      referenceId: rep.id,
      projectName: rep.projectName,
      note: `Descuento aprobado por Finanzas ${rep.rendicionNumber || ''} (Demo · ${rep.items.length} doc.)`.trim(),
      actorEmail: demoState.testEmail,
      createdAtMillis: Date.now(),
    });
  }

  return {
    ...demoState,
    wallet: {
      balanceClp: newBalance,
      totalCreditedClp: Number(demoState.wallet?.totalCreditedClp) || 0,
      totalDebitedClp: (Number(demoState.wallet?.totalDebitedClp) || 0) + debit,
      transactions: newTransactions,
    },
    report: {
      ...rep,
      authStatus: nextAuthStatus,
      financeStatus: 'APROBADA_FINANZAS',
      financeSignatureDataUrl: '',
      financeApprovedDateIso: resolvedDate,
      financeResolvedDateIso: resolvedDate,
      walletDebited: true,
      debitedAmount: debit,
      appliedFromWallet: debit,
      remainingWalletBalance: newBalance,
      reimbursableDifference: walletApp.reimbursableDifference,
      settlementType,
      returnStatus,
      returnRequestedAmount,
      reimbursementAmount: reimbAmount,
      reimbursementReceiptDataUrl: reimbReceipt,
      reimbursementDateIso: reimbDate,
      accountingArchiveStatus: nextArchiveStatus,
      rejectionComment: '',
    },
  };
}

// Etapa 7 (solo DEVOLUCION): Trabajador firma + adjunta comprobante y pasa DIRECTO a Contabilidad Archivo (con copia Finanzas)
export function submitDemoReturnProof(
  demoState,
  {
    returnWorkerSignatureDataUrl = '',
    returnReceiptDataUrl = '',
    returnDateIso = '',
  } = {}
) {
  const rep = demoState?.report;
  if (!rep || rep.authStatus !== 'PENDIENTE_DEVOLUCION_TRABAJADOR') return demoState;
  const dateIso = String(returnDateIso || '').trim() || currentTodayDateKey();
  const receipt = String(returnReceiptDataUrl || '').trim() || buildSampleTransferReceiptDataUrl({
    title: 'COMPROBANTE DEVOLUCION SALDO (DEMO)',
    amount: rep.returnRequestedAmount || rep.remainingWalletBalance || 0,
    dateIso,
    note: `Devolución saldo trabajador · ${rep.rendicionNumber || rep.id}`,
  });
  return {
    ...demoState,
    report: {
      ...rep,
      authStatus: 'PENDIENTE_ARCHIVO',
      returnStatus: 'DEVOLUCION_ENVIADA',
      accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
      returnWorkerSignatureDataUrl: returnWorkerSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      returnReceiptDataUrl: receipt,
      returnDateIso: dateIso,
    },
  };
}

// Etapa 7 -> 8: Finanzas envía paquete PDF a Contabilidad para Archivo y Cierre
export function markDemoReportSentToArchive(demoState, dispatchId = '') {
  const rep = demoState?.report;
  if (!rep) return demoState;
  return {
    ...demoState,
    report: {
      ...rep,
      authStatus: 'PENDIENTE_ARCHIVO',
      accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
      sentToArchiveAtMillis: Date.now(),
      archiveDispatchId: dispatchId || rep.archiveDispatchId || 'SKIP-EMAIL',
      dispatchId: dispatchId || rep.dispatchId || 'SKIP-EMAIL',
    },
  };
}

// Etapa 8: Contabilidad archiva y cierra
export function accountingArchiveAndCloseDemoReport(demoState) {
  const rep = demoState?.report;
  if (!rep || rep.authStatus !== 'PENDIENTE_ARCHIVO') return demoState;
  return {
    ...demoState,
    report: {
      ...rep,
      authStatus: 'ARCHIVADA_CERRADA',
      accountingArchiveStatus: 'ARCHIVADA_CERRADA',
      sentStatus:
        rep.archiveDispatchId && rep.archiveDispatchId !== 'SKIP-EMAIL' ? 'ENVIADO' : rep.sentStatus,
    },
  };
}

export function rejectDemoReportAtStage(demoState, { stage = 'SUPERVISOR', comment = '' } = {}) {
  if (!demoState?.report) return demoState;
  const stageUpper = String(stage || 'SUPERVISOR').toUpperCase();
  const nextStatus =
    stageUpper === 'CONTABILIDAD'
      ? 'RECHAZADA_CONTABILIDAD'
      : stageUpper === 'FINANZAS'
        ? 'RECHAZADA_FINANZAS'
        : 'RECHAZADA_SUPERVISOR';
  const cleanComment = String(comment || '').trim() || `Rendición observada/rechazada en ${stageUpper} (prueba demo)`;
  const chainByStage =
    stageUpper === 'FINANZAS'
      ? [demoState.testEmail, 'Supervisor (Demo)', 'Contabilidad (Demo)', 'Finanzas (Demo)']
      : stageUpper === 'CONTABILIDAD'
        ? [demoState.testEmail, 'Supervisor (Demo)', 'Contabilidad (Demo)']
        : [demoState.testEmail, 'Supervisor (Demo)'];
  const notice = {
    id: `rej_rep_${Date.now()}`,
    stage: `RENDICION_${stageUpper}`,
    comment: cleanComment,
    chainEmails: chainByStage.filter(Boolean),
    timestampMillis: Date.now(),
  };
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: nextStatus,
      accountingStatus: stageUpper === 'CONTABILIDAD' ? 'RECHAZADA_CONTABILIDAD' : demoState.report.accountingStatus,
      financeStatus: stageUpper === 'FINANZAS' ? 'RECHAZADA_FINANZAS' : demoState.report.financeStatus,
      rejectionComment: cleanComment,
    },
    rejectionNotices: [notice, ...(demoState.rejectionNotices || [])],
  };
}

function revertWalletDebitInDemo(demoState, rep) {
  const revertDebit = rep.walletDebited ? Math.max(0, Number(rep.debitedAmount) || 0) : 0;
  const nextBalance = (Number(demoState.wallet?.balanceClp) || 0) + revertDebit;
  const nextDebited = Math.max(0, (Number(demoState.wallet?.totalDebitedClp) || 0) - revertDebit);
  const nextTxs = (demoState.wallet?.transactions || []).filter(
    (tx) => !(tx.referenceId === rep.id && tx.type === 'RENDICION_APROBADA')
  );
  return {
    wallet: {
      ...demoState.wallet,
      balanceClp: nextBalance,
      totalDebitedClp: nextDebited,
      transactions: nextTxs,
    },
    report: {
      ...rep,
      authStatus: 'PENDIENTE_FINANZAS',
      financeStatus: 'PENDIENTE_FINANZAS',
      financeSignatureDataUrl: '',
      financeApprovedDateIso: '',
      financeResolvedDateIso: '',
      walletDebited: false,
      debitedAmount: 0,
      settlementType: '',
      returnStatus: '',
      returnRequestedAmount: 0,
      returnWorkerSignatureDataUrl: '',
      returnReceiptDataUrl: '',
      returnDateIso: '',
      reimbursementAmount: 0,
      reimbursementReceiptDataUrl: '',
      reimbursementDateIso: '',
      accountingArchiveStatus: '',
      sentToArchiveAtMillis: 0,
      archiveDispatchId: '',
    },
  };
}

export function rewindDemoReportStep(demoState) {
  const rep = demoState?.report;
  if (!rep) return demoState;
  const st = String(rep.authStatus || '');

  if (st === 'ARCHIVADA_CERRADA') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'PENDIENTE_ARCHIVO',
        accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
      },
    };
  }
  if (st === 'PENDIENTE_ARCHIVO') {
    if (rep.settlementType === 'DEVOLUCION' && rep.returnStatus === 'DEVOLUCION_ENVIADA') {
      return {
        ...demoState,
        report: {
          ...rep,
          authStatus: 'PENDIENTE_DEVOLUCION_TRABAJADOR',
          returnStatus: 'PENDIENTE_TRABAJADOR',
          accountingArchiveStatus: '',
          returnWorkerSignatureDataUrl: '',
          returnReceiptDataUrl: '',
          returnDateIso: '',
        },
      };
    }
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'APROBADA_FINANZAS_POR_ENVIAR',
        sentToArchiveAtMillis: 0,
        archiveDispatchId: '',
      },
    };
  }
  if (st === 'APROBADA_FINANZAS_POR_ENVIAR') {
    const reverted = revertWalletDebitInDemo(demoState, rep);
    return { ...demoState, ...reverted };
  }
  if (st === 'PENDIENTE_DEVOLUCION_TRABAJADOR') {
    const reverted = revertWalletDebitInDemo(demoState, rep);
    return { ...demoState, ...reverted };
  }
  if (st === 'PENDIENTE_FINANZAS') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'CONFORME_CONTABILIDAD_POR_ENVIAR',
        financeStatus: '',
        sentToFinanceAtMillis: 0,
        financeDispatchId: '',
      },
    };
  }
  if (st === 'CONFORME_CONTABILIDAD_POR_ENVIAR') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'PENDIENTE_CONTABILIDAD',
        accountingStatus: 'PENDIENTE_CONTABILIDAD',
        accountingSignatureDataUrl: '',
        accountingResolvedDateIso: '',
      },
    };
  }
  if (st === 'PENDIENTE_CONTABILIDAD') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'APROBADA_SUPERVISOR_POR_ENVIAR',
        accountingStatus: '',
        sentToAccountingAtMillis: 0,
        accountingDispatchId: '',
      },
    };
  }
  if (st === 'APROBADA_SUPERVISOR_POR_ENVIAR') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'PENDIENTE_SUPERVISOR',
        approverSignatureDataUrl: '',
        resolvedDateIso: '',
      },
    };
  }
  const nextSeqMap =
    demoState.demoRendicionSeqByYear && typeof demoState.demoRendicionSeqByYear === 'object'
      ? { ...demoState.demoRendicionSeqByYear }
      : {};
  const m = /^DEMO-REN-(\d{4})-(\d+)$/.exec(String(rep.rendicionNumber || '').trim());
  if (m) {
    const yKey = m[1];
    const issuedSeq = Number(m[2]);
    if (Number(nextSeqMap[yKey]) === issuedSeq) {
      nextSeqMap[yKey] = Math.max(0, issuedSeq - 1);
    }
  }
  return {
    ...demoState,
    demoRendicionSeqByYear: nextSeqMap,
    report: {
      ...rep,
      authStatus: 'BORRADOR',
      rendicionNumber: '',
      rejectionComment: '',
    },
  };
}

export function jumpToDemoStep(demoState, targetStep) {
  const safeTarget = Math.max(1, Math.min(10, Number(targetStep) || 1));
  let cur = demoState;
  for (let guard = 0; guard < 24; guard++) {
    const currentStep = computeCurrentDemoStep(cur);
    if (currentStep <= safeTarget) break;
    if (safeTarget <= 5) {
      if (cur.report) {
        while (cur.report && cur.report.walletDebited) {
          cur = rewindDemoReportStep(cur);
        }
        cur = { ...cur, report: null };
        continue;
      }
      if (cur.advance) {
        cur = rewindDemoAdvanceStep(cur);
        continue;
      }
      break;
    } else {
      if (cur.report && cur.report.authStatus !== 'BORRADOR') {
        cur = rewindDemoReportStep(cur);
        continue;
      }
      break;
    }
  }
  return cur;
}

export function recordDemoDispatchLog(demoState, entry) {
  if (!entry || !entry.idRendicion) return demoState;
  const existing = Array.isArray(demoState.dispatchLogs) ? demoState.dispatchLogs : [];
  const filtered = existing.filter((it) => it.idRendicion !== entry.idRendicion);
  const nextLogs = [entry, ...filtered].slice(0, 20);
  let nextState = {
    ...demoState,
    dispatchLogs: nextLogs,
  };
  if (entry.ok && entry.docType === 'ANTICIPO' && entry.advanceStage === 'finance' && nextState.advance?.status === 'APROBADA_SUPERVISOR_POR_ENVIAR') {
    nextState = markDemoAdvanceSentToFinance(nextState, entry.idRendicion);
  } else if (entry.ok && entry.docType === 'ANTICIPO' && entry.advanceStage === 'accounting' && nextState.advance?.status === 'APROBADA_FINANZAS_POR_ENVIAR') {
    nextState = markDemoAdvanceSentToAccounting(nextState, entry.idRendicion);
  } else if (entry.ok && entry.docType === 'RENDICION' && nextState.report) {
    const st = nextState.report.authStatus;
    if (st === 'APROBADA_SUPERVISOR_POR_ENVIAR') {
      nextState = markDemoReportSentToAccounting(nextState, entry.idRendicion);
    } else if (st === 'CONFORME_CONTABILIDAD_POR_ENVIAR') {
      nextState = markDemoReportSentToFinance(nextState, entry.idRendicion);
    } else if (st === 'APROBADA_FINANZAS_POR_ENVIAR') {
      nextState = markDemoReportSentToArchive(nextState, entry.idRendicion);
    }
    nextState = {
      ...nextState,
      report: {
        ...nextState.report,
        sentStatus: 'ENVIADO',
        dispatchId: entry.idRendicion,
        sentAtMillis: entry.timestampMillis || Date.now(),
      },
    };
  }
  return nextState;
}

export function buildSampleSignatureDataUrl(signerLabel = 'Firma Demo') {
  if (typeof document === 'undefined') return FALLBACK_TINY_PNG_DATA_URL;
  try {
    const canvas = document.createElement('canvas');
    canvas.width = 420;
    canvas.height = 140;
    const ctx = canvas.getContext('2d');
    if (!ctx) return FALLBACK_TINY_PNG_DATA_URL;
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.strokeStyle = '#1b4332';
    ctx.lineWidth = 3.2;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.beginPath();
    ctx.moveTo(32, 92);
    ctx.bezierCurveTo(68, 28, 95, 110, 145, 58);
    ctx.bezierCurveTo(185, 18, 208, 108, 255, 62);
    ctx.bezierCurveTo(290, 32, 330, 88, 385, 52);
    ctx.stroke();
    ctx.beginPath();
    ctx.moveTo(45, 108);
    ctx.quadraticCurveTo(210, 96, 370, 106);
    ctx.lineWidth = 1.6;
    ctx.stroke();
    ctx.fillStyle = '#0f3a25';
    ctx.font = '600 13px sans-serif';
    ctx.fillText(`${String(signerLabel || 'Firma Demo').slice(0, 38)} · DEMO`, 36, 130);
    return canvas.toDataURL('image/png');
  } catch {
    return FALLBACK_TINY_PNG_DATA_URL;
  }
}

export function buildSampleTransferReceiptDataUrl({
  title = 'COMPROBANTE TRANSFERENCIA BANCARIA (DEMO)',
  amount = 150000,
  dateIso = currentTodayDateKey(),
  note = 'Transferencia electrónica verificada',
} = {}) {
  if (typeof document === 'undefined') return FALLBACK_TINY_PNG_DATA_URL;
  try {
    const canvas = document.createElement('canvas');
    canvas.width = 720;
    canvas.height = 420;
    const ctx = canvas.getContext('2d');
    if (!ctx) return FALLBACK_TINY_PNG_DATA_URL;
    ctx.fillStyle = '#f8fafc';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = '#ffffff';
    ctx.strokeStyle = '#2e6b3e';
    ctx.lineWidth = 3;
    ctx.fillRect(28, 24, 664, 372);
    ctx.strokeRect(28, 24, 664, 372);
    ctx.fillStyle = '#2e6b3e';
    ctx.fillRect(28, 24, 664, 52);
    ctx.fillStyle = '#ffffff';
    ctx.font = 'bold 20px sans-serif';
    ctx.fillText(String(title).slice(0, 48), 48, 57);
    ctx.fillStyle = '#111827';
    ctx.font = 'bold 34px monospace';
    ctx.fillText(`MONTO: ${formatClpCurrency(amount)}`, 48, 138);
    ctx.fillStyle = '#334155';
    ctx.font = '18px sans-serif';
    ctx.fillText(`Fecha operación: ${dateIso}`, 48, 192);
    ctx.fillText(`Detalle: ${String(note || '').slice(0, 52)}`, 48, 232);
    ctx.fillStyle = '#15803d';
    ctx.font = 'bold 18px sans-serif';
    ctx.fillText('ESTADO: TRANSFERENCIA EXITOSA · MODO TEST CORE-TEC', 48, 304);
    ctx.fillStyle = '#64748b';
    ctx.font = '14px sans-serif';
    ctx.fillText('Comprobante simulado para validación PDF ADM-PR-02 (sin validez bancaria)', 48, 356);
    return canvas.toDataURL('image/jpeg', 0.78);
  } catch {
    return FALLBACK_TINY_PNG_DATA_URL;
  }
}

export async function buildSampleReceiptPhotoJpeg({
  itemNumber = 1,
  vendor = 'Comercio Demo',
  category = 'Combustible',
  amount = 65000,
  dateIso = currentTodayDateKey(),
  docNumber = '458921',
} = {}) {
  const fileName = `Comprobante_Demo_N${itemNumber}.jpg`;
  if (typeof document === 'undefined') {
    const fakeB64 = FALLBACK_TINY_PNG_DATA_URL.split(',')[1];
    return {
      id: `demo_photo_${itemNumber}_${Date.now()}`,
      itemNumber,
      fileName,
      base64: fakeB64,
      previewUrl: FALLBACK_TINY_PNG_DATA_URL,
      sizeBytes: 120,
      isSample: true,
    };
  }
  const canvas = document.createElement('canvas');
  canvas.width = 760;
  canvas.height = 520;
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = '#f8faf8';
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  ctx.fillStyle = '#ffffff';
  ctx.strokeStyle = '#cbd5e1';
  ctx.lineWidth = 2;
  ctx.fillRect(50, 32, 660, 456);
  ctx.strokeRect(50, 32, 660, 456);

  ctx.fillStyle = '#fef3c7';
  ctx.fillRect(51, 33, 658, 42);
  ctx.fillStyle = '#92400e';
  ctx.font = 'bold 18px sans-serif';
  ctx.fillText('BOLETA ELECTRÓNICA DE PRUEBA · MODO TEST CORE-TEC', 74, 60);

  ctx.fillStyle = '#0f3a25';
  ctx.font = 'bold 28px sans-serif';
  ctx.fillText(String(vendor || 'Comercio Demo').slice(0, 32), 80, 128);

  ctx.fillStyle = '#475569';
  ctx.font = '18px monospace';
  ctx.fillText(`Documento N°: ${docNumber || '000123'}`, 80, 172);
  ctx.fillText(`Fecha emisión: ${dateIso}`, 80, 206);
  ctx.fillText(`Categoría: ${category}`, 80, 240);
  ctx.fillText(`Ítem rendición: #${itemNumber}`, 80, 274);

  ctx.strokeStyle = '#e2e8f0';
  ctx.beginPath();
  ctx.moveTo(80, 304);
  ctx.lineTo(680, 304);
  ctx.stroke();

  ctx.fillStyle = '#111827';
  ctx.font = 'bold 34px monospace';
  ctx.fillText(`TOTAL CLP: ${formatClpCurrency(amount)}`, 80, 364);

  ctx.fillStyle = '#64748b';
  ctx.font = '15px sans-serif';
  ctx.fillText('Imagen generada automáticamente (JPEG 0.72) para embeber en PDF Documentos.', 80, 434);
  ctx.fillText('Sin validez tributaria · Sandbox Platinum', 80, 460);

  stampCorrelativeCornerBadgeOnCanvas(ctx, canvas.width, canvas.height, itemNumber);

  const dataUrl = canvas.toDataURL('image/jpeg', 0.72);
  const b64 = dataUrl.split(',')[1] || '';
  const sizeBytes = Math.round((b64.length * 3) / 4);
  return {
    id: `demo_photo_${itemNumber}_${Date.now()}`,
    itemNumber,
    fileName,
    base64: b64,
    previewUrl: dataUrl,
    sizeBytes,
    isSample: true,
  };
}
