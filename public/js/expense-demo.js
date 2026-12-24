import {
  computeExpenseReportTotals,
  computeWalletApplication,
  currentTodayDateKey,
  formatClpCurrency,
  normalizeEmail,
} from './models.js';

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
    version: 2,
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
    // Normalize legacy report statuses from v1
    let normalizedReport = parsed.report || null;
    if (normalizedReport) {
      if (normalizedReport.authStatus === 'PENDIENTE') {
        normalizedReport = { ...normalizedReport, authStatus: 'PENDIENTE_SUPERVISOR' };
      } else if (normalizedReport.authStatus === 'APROBADA') {
        normalizedReport = { ...normalizedReport, authStatus: 'CONTABILIZADA_APROBADA' };
      } else if (normalizedReport.authStatus === 'RECHAZADA') {
        normalizedReport = { ...normalizedReport, authStatus: 'RECHAZADA_SUPERVISOR' };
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
      photos: (Array.isArray(demoState?.photos) ? demoState.photos : []).slice(0, 6),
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

export function computeCurrentDemoStep(demoState) {
  const adv = demoState?.advance;
  const rep = demoState?.report;
  const repStatus = String(rep?.authStatus || '');

  const resolveReportStep = () => {
    if (!rep || repStatus === 'BORRADOR' || repStatus.startsWith('RECHAZADA')) return 6;
    if (repStatus === 'PENDIENTE_SUPERVISOR' || repStatus === 'APROBADA_SUPERVISOR_POR_ENVIAR') return 7;
    if (repStatus === 'ENVIADA_A_FINANZAS' || repStatus === 'APROBADA_FINANZAS_POR_ENVIAR') return 8;
    if (repStatus === 'ENVIADA_A_CONTABILIDAD' || repStatus === 'CONTABILIZADA_APROBADA') return 9;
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
} = {}) {
  const cleanEmail = normalizeEmail(testEmail || demoState.testEmail);
  const cleanAmount = Math.max(1000, Math.round(Number(amount) || 0));
  const now = Date.now();
  const today = currentTodayDateKey();
  const adv = {
    id: `demo_adv_${now}`,
    requesterUid: 'demo_platinum_uid',
    requesterEmail: cleanEmail,
    requesterName: String(workerName || demoState.workerName || 'Usuario Demo').trim(),
    requesterRut: String(workerRut || demoState.workerRut || '12.345.678-9').trim(),
    requesterRole: String(workerRole || demoState.workerRole || 'Administrador Platinum').trim(),
    projectId: 'demo_project',
    projectName: String(projectName || demoState.defaultProjectName || 'Proyecto Demo CORE-TEC').trim(),
    amount: cleanAmount,
    reason: String(reason || '').trim() || 'Anticipo operacional de prueba',
    status: 'PENDIENTE_SUPERVISOR',
    requesterSignatureDataUrl: requesterSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
    approverEmail: cleanEmail,
    approverName: `${String(workerName || demoState.workerName || 'Supervisor').trim()} (Rol Supervisor Demo)`,
    approverSignatureDataUrl: '',
    supervisorApprovedDateIso: '',
    sentToFinanceAtMillis: 0,
    financeDispatchId: '',
    financeHeadEmail: cleanEmail,
    financeHeadName: 'Jefa de Finanzas (Rol Demo)',
    financeSignatureDataUrl: '',
    financeApprovedDateIso: '',
    sentToAccountingAtMillis: 0,
    accountingDispatchId: '',
    accountingHeadEmail: cleanEmail,
    accountingHeadName: 'Jefa de Contabilidad (Rol Demo)',
    accountingResolvedDateIso: '',
    walletCredited: false,
    rejectionComment: '',
    requestedAtMillis: now,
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
  return {
    ...demoState,
    advance: {
      ...demoState.advance,
      status: 'APROBADA_SUPERVISOR_POR_ENVIAR',
      approverSignatureDataUrl: approverSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      supervisorApprovedDateIso: currentTodayDateKey(),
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

export function financeApproveDemoAdvance(demoState, { financeSignatureDataUrl = '' } = {}) {
  if (!demoState?.advance || demoState.advance.status !== 'ENVIADA_A_FINANZAS') return demoState;
  return {
    ...demoState,
    advance: {
      ...demoState.advance,
      status: 'APROBADA_FINANZAS_POR_ENVIAR',
      financeSignatureDataUrl: financeSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      financeApprovedDateIso: currentTodayDateKey(),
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

export function accountingApproveAndCreditDemoAdvance(demoState) {
  if (!demoState?.advance || demoState.advance.status !== 'ENVIADA_A_CONTABILIDAD') return demoState;
  if (demoState.advance.walletCredited) return demoState;
  const amount = Math.max(0, Number(demoState.advance.amount) || 0);
  const newBalance = (Number(demoState.wallet?.balanceClp) || 0) + amount;
  const tx = {
    id: `demo_cred_${Date.now()}`,
    type: 'ANTICIPO_APROBADO',
    amountClp: amount,
    balanceAfterClp: newBalance,
    referenceId: demoState.advance.id,
    projectName: demoState.advance.projectName,
    note: `Anticipo contabilizado (Demo): ${demoState.advance.reason}`,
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
      status: 'CONTABILIZADA_APROBADA',
      accountingResolvedDateIso: currentTodayDateKey(),
      walletCredited: true,
    },
  };
}

export function rewindDemoAdvanceStep(demoState) {
  const adv = demoState?.advance;
  if (!adv) return demoState;
  const st = String(adv.status || '');

  if (st === 'CONTABILIZADA_APROBADA') {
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
        status: 'ENVIADA_A_CONTABILIDAD',
        accountingResolvedDateIso: '',
        walletCredited: false,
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
    return {
      ...demoState,
      advance: {
        ...adv,
        status: 'ENVIADA_A_FINANZAS',
        financeSignatureDataUrl: '',
        financeApprovedDateIso: '',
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
      docNumber: '458921',
      vendor: 'Copec Ruta 5 Norte',
      category: 'Combustible',
      description: 'Carga diésel camioneta faena (Demo)',
      amount: 65000,
      hasReceipt: true,
    },
    {
      id: 'demo_item_2',
      date: dateIso,
      docType: 'Boleta',
      docNumber: '112840',
      vendor: 'Restaurant El Parque',
      category: 'Alimentación',
      description: 'Colación cuadrilla terreno (Demo)',
      amount: 45000,
      hasReceipt: true,
    },
  ];
}

export function upsertDemoReport(demoState, {
  projectName = '',
  items = [],
  workerName = '',
  workerRut = '',
  workerRole = '',
  workerSignatureDataUrl = '',
} = {}) {
  const today = currentTodayDateKey();
  const cleanItems = (Array.isArray(items) ? items : []).map((it, idx) => ({
    id: it.id || `demo_item_${Date.now()}_${idx + 1}`,
    date: it.date || today,
    docType: it.docType || 'Boleta',
    docNumber: String(it.docNumber || '').trim(),
    vendor: String(it.vendor || '').trim() || `Comercio Demo #${idx + 1}`,
    category: it.category || 'Otros',
    description: String(it.description || '').trim(),
    amount: Math.max(0, Math.round(Number(it.amount) || 0)),
    hasReceipt: it.hasReceipt !== false,
  }));
  const walletBalance = Number(demoState.wallet?.balanceClp) || 0;
  const total = cleanItems.reduce((acc, it) => acc + it.amount, 0);
  const walletApp = computeWalletApplication(walletBalance, total);
  const prev = demoState.report || {};
  const rep = {
    id: prev.id || `demo_rep_${Date.now()}`,
    userEmail: demoState.testEmail,
    workerName: String(workerName || demoState.workerName || 'Usuario Demo').trim(),
    workerRut: String(workerRut || demoState.workerRut || '12.345.678-9').trim(),
    workerRole: String(workerRole || demoState.workerRole || 'Administrador Platinum').trim(),
    projectName: String(projectName || demoState.advance?.projectName || demoState.defaultProjectName || 'Proyecto Demo CORE-TEC').trim(),
    periodFrom: prev.periodFrom || today,
    periodTo: prev.periodTo || today,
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
    sentToFinanceAtMillis: Number(prev.sentToFinanceAtMillis) || 0,
    financeDispatchId: prev.financeDispatchId || '',
    financeHeadName: prev.financeHeadName || 'Jefa de Finanzas (Rol Demo)',
    financeSignatureDataUrl: prev.financeSignatureDataUrl || '',
    financeApprovedDateIso: prev.financeApprovedDateIso || '',
    sentToAccountingAtMillis: Number(prev.sentToAccountingAtMillis) || 0,
    accountingDispatchId: prev.accountingDispatchId || '',
    accountingHeadName: prev.accountingHeadName || 'Jefa de Contabilidad (Rol Demo)',
    accountingResolvedDateIso: prev.accountingResolvedDateIso || '',
    authStatus: prev.authStatus === 'CONTABILIZADA_APROBADA' ? 'CONTABILIZADA_APROBADA' : prev.authStatus || 'BORRADOR',
    walletDebited: Boolean(prev.walletDebited),
    debitedAmount: Number(prev.debitedAmount) || 0,
    sentStatus: prev.sentStatus || 'NONE',
    dispatchId: prev.dispatchId || '',
    sentAtMillis: Number(prev.sentAtMillis) || 0,
    rejectionComment: prev.rejectionComment || '',
    items: cleanItems,
  };
  const totals = computeExpenseReportTotals(rep);
  rep.computedTotal = totals.totalAmount;
  rep.differenceAmount = totals.differenceAmount;
  rep.differenceLabel = totals.differenceLabel;
  return {
    ...demoState,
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

export function submitDemoReportForApproval(demoState) {
  if (!demoState?.report || !Array.isArray(demoState.report.items) || demoState.report.items.length === 0) {
    return demoState;
  }
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'PENDIENTE_SUPERVISOR',
      rejectionComment: '',
    },
  };
}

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

export function markDemoReportSentToFinance(demoState, dispatchId = '') {
  if (!demoState?.report) return demoState;
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'ENVIADA_A_FINANZAS',
      sentToFinanceAtMillis: Date.now(),
      financeDispatchId: dispatchId || demoState.report.financeDispatchId || 'SKIP-EMAIL',
      dispatchId: dispatchId || demoState.report.dispatchId || 'SKIP-EMAIL',
    },
  };
}

export function financeApproveDemoReport(demoState, { financeSignatureDataUrl = '' } = {}) {
  if (!demoState?.report || demoState.report.authStatus !== 'ENVIADA_A_FINANZAS') return demoState;
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'APROBADA_FINANZAS_POR_ENVIAR',
      financeSignatureDataUrl: financeSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      financeApprovedDateIso: currentTodayDateKey(),
      rejectionComment: '',
    },
  };
}

export function markDemoReportSentToAccounting(demoState, dispatchId = '') {
  if (!demoState?.report) return demoState;
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'ENVIADA_A_CONTABILIDAD',
      sentToAccountingAtMillis: Date.now(),
      accountingDispatchId: dispatchId || demoState.report.accountingDispatchId || 'SKIP-EMAIL',
      dispatchId: dispatchId || demoState.report.dispatchId || 'SKIP-EMAIL',
    },
  };
}

export function accountingApproveAndDebitDemoReport(demoState) {
  if (!demoState?.report || demoState.report.authStatus !== 'ENVIADA_A_CONTABILIDAD') return demoState;
  if (demoState.report.walletDebited) return demoState;
  const total = (demoState.report.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
  const currentBalance = Number(demoState.wallet?.balanceClp) || 0;
  const walletApp = computeWalletApplication(currentBalance, total);
  const debit = walletApp.appliedFromWallet;
  const newBalance = walletApp.remainingWalletBalance;

  const newTransactions = [...(demoState.wallet?.transactions || [])];
  if (debit > 0) {
    newTransactions.unshift({
      id: `demo_deb_${Date.now()}`,
      type: 'RENDICION_APROBADA',
      amountClp: debit,
      balanceAfterClp: newBalance,
      referenceId: demoState.report.id,
      projectName: demoState.report.projectName,
      note: `Descuento contabilizado por rendición (Demo · ${demoState.report.items.length} doc.)`,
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
      ...demoState.report,
      authStatus: 'CONTABILIZADA_APROBADA',
      accountingResolvedDateIso: currentTodayDateKey(),
      walletDebited: true,
      debitedAmount: debit,
      appliedFromWallet: debit,
      remainingWalletBalance: newBalance,
      reimbursableDifference: walletApp.reimbursableDifference,
      sentStatus: demoState.report.accountingDispatchId && demoState.report.accountingDispatchId !== 'SKIP-EMAIL' ? 'ENVIADO' : demoState.report.sentStatus,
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
  const cleanComment = String(comment || '').trim() || `Rendición rechazada en ${stageUpper} (boleta observada · prueba demo)`;
  const chainByStage =
    stageUpper === 'CONTABILIDAD'
      ? [demoState.testEmail, 'Supervisor (Demo)', 'Finanzas (Demo)', 'Contabilidad (Demo)']
      : stageUpper === 'FINANZAS'
        ? [demoState.testEmail, 'Supervisor (Demo)', 'Finanzas (Demo)']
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
      rejectionComment: cleanComment,
    },
    rejectionNotices: [notice, ...(demoState.rejectionNotices || [])],
  };
}

export function rewindDemoReportStep(demoState) {
  const rep = demoState?.report;
  if (!rep) return demoState;
  const st = String(rep.authStatus || '');

  if (st === 'CONTABILIZADA_APROBADA') {
    const revertDebit = rep.walletDebited ? Math.max(0, Number(rep.debitedAmount) || 0) : 0;
    const nextBalance = (Number(demoState.wallet?.balanceClp) || 0) + revertDebit;
    const nextDebited = Math.max(0, (Number(demoState.wallet?.totalDebitedClp) || 0) - revertDebit);
    const nextTxs = (demoState.wallet?.transactions || []).filter(
      (tx) => !(tx.referenceId === rep.id && tx.type === 'RENDICION_APROBADA')
    );
    return {
      ...demoState,
      wallet: {
        ...demoState.wallet,
        balanceClp: nextBalance,
        totalDebitedClp: nextDebited,
        transactions: nextTxs,
      },
      report: {
        ...rep,
        authStatus: 'ENVIADA_A_CONTABILIDAD',
        accountingResolvedDateIso: '',
        walletDebited: false,
        debitedAmount: 0,
      },
    };
  }
  if (st === 'ENVIADA_A_CONTABILIDAD') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'APROBADA_FINANZAS_POR_ENVIAR',
        sentToAccountingAtMillis: 0,
        accountingDispatchId: '',
      },
    };
  }
  if (st === 'APROBADA_FINANZAS_POR_ENVIAR') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'ENVIADA_A_FINANZAS',
        financeSignatureDataUrl: '',
        financeApprovedDateIso: '',
      },
    };
  }
  if (st === 'ENVIADA_A_FINANZAS') {
    return {
      ...demoState,
      report: {
        ...rep,
        authStatus: 'APROBADA_SUPERVISOR_POR_ENVIAR',
        sentToFinanceAtMillis: 0,
        financeDispatchId: '',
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
  return {
    ...demoState,
    report: {
      ...rep,
      authStatus: 'BORRADOR',
      rejectionComment: '',
    },
  };
}

export function jumpToDemoStep(demoState, targetStep) {
  const safeTarget = Math.max(1, Math.min(9, Number(targetStep) || 1));
  let cur = demoState;
  for (let guard = 0; guard < 18; guard++) {
    const currentStep = computeCurrentDemoStep(cur);
    if (currentStep <= safeTarget) break;
    if (safeTarget <= 5) {
      if (cur.report) {
        if (cur.report.walletDebited) {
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

// Backward-compatible aliases
export const supervisorApproveAndDebitDemoReport = accountingApproveAndDebitDemoReport;
export const supervisorRejectDemoReport = (demoState, opts = {}) =>
  rejectDemoReportAtStage(demoState, { stage: 'SUPERVISOR', comment: opts.comment || '' });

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
    if (entry.advanceStage === 'finance' && nextState.report.authStatus === 'APROBADA_SUPERVISOR_POR_ENVIAR') {
      nextState = markDemoReportSentToFinance(nextState, entry.idRendicion);
    } else if (entry.advanceStage === 'accounting' && nextState.report.authStatus === 'APROBADA_FINANZAS_POR_ENVIAR') {
      nextState = markDemoReportSentToAccounting(nextState, entry.idRendicion);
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
  ctx.fillText('Imagen generada automáticamente (JPEG 0.72) para verificar compresión y envío Resend.', 80, 434);
  ctx.fillText('Sin validez tributaria · Sandbox Platinum', 80, 460);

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
