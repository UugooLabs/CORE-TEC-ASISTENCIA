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
    version: 1,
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
    return {
      ...base,
      ...parsed,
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
      // Keep photos compact in localStorage; keep max 6 demo photos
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
  if (!adv || adv.status === 'RECHAZADA_SUPERVISOR' || adv.status === 'RECHAZADA_FINANZAS' || adv.status === 'RECHAZADA_CONTABILIDAD') {
    if (rep && rep.sentStatus === 'ENVIADO') return 8;
    if (rep && rep.authStatus === 'APROBADA') return 8;
    if (rep && rep.authStatus === 'PENDIENTE') return 7;
    if ((demoState?.wallet?.balanceClp || 0) > 0 || rep) return 6;
    return 1;
  }
  if (adv.status === 'PENDIENTE_SUPERVISOR') return 2;
  if (adv.status === 'APROBADA_SUPERVISOR_POR_ENVIAR') return 3;
  if (adv.status === 'ENVIADA_A_FINANZAS') return 4;
  if (adv.status === 'APROBADA_FINANZAS_POR_ENVIAR') return 4;
  if (adv.status === 'ENVIADA_A_CONTABILIDAD') return 5;
  // Advance credited (CONTABILIZADA_APROBADA)
  if (!rep || rep.authStatus === 'BORRADOR' || rep.authStatus === 'RECHAZADA') return 6;
  if (rep.authStatus === 'PENDIENTE') return 7;
  return 8;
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
    stage: stageUpper,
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
      financeDispatchId: dispatchId || demoState.advance.financeDispatchId || '',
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
      accountingDispatchId: dispatchId || demoState.advance.accountingDispatchId || '',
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
    id: it.id || `demo_item_${idx + 1}`,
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
    authStatus: prev.authStatus === 'APROBADA' ? 'APROBADA' : prev.authStatus || 'BORRADOR',
    walletDebited: Boolean(prev.walletDebited),
    debitedAmount: Number(prev.debitedAmount) || 0,
    sentStatus: prev.sentStatus || 'NONE',
    dispatchId: prev.dispatchId || '',
    sentAtMillis: Number(prev.sentAtMillis) || 0,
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

export function submitDemoReportForApproval(demoState) {
  if (!demoState?.report || !Array.isArray(demoState.report.items) || demoState.report.items.length === 0) {
    return demoState;
  }
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'PENDIENTE',
      rejectionComment: '',
    },
  };
}

export function supervisorApproveAndDebitDemoReport(demoState, { approverSignatureDataUrl = '' } = {}) {
  if (!demoState?.report || demoState.report.authStatus !== 'PENDIENTE') return demoState;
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
      note: `Descuento por rendición aprobada (Demo · ${demoState.report.items.length} doc.)`,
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
      authStatus: 'APROBADA',
      approverSignatureDataUrl: approverSignatureDataUrl || FALLBACK_TINY_PNG_DATA_URL,
      resolvedDateIso: currentTodayDateKey(),
      walletDebited: true,
      debitedAmount: debit,
      appliedFromWallet: debit,
      remainingWalletBalance: newBalance,
      reimbursableDifference: walletApp.reimbursableDifference,
    },
  };
}

export function supervisorRejectDemoReport(demoState, { comment = '' } = {}) {
  if (!demoState?.report) return demoState;
  const cleanComment = String(comment || '').trim() || 'Boleta ilegible o monto observado (prueba demo)';
  const notice = {
    id: `rej_rep_${Date.now()}`,
    stage: 'RENDICION_SUPERVISOR',
    comment: cleanComment,
    chainEmails: [demoState.testEmail, 'Supervisor (Demo)'].filter(Boolean),
    timestampMillis: Date.now(),
  };
  return {
    ...demoState,
    report: {
      ...demoState.report,
      authStatus: 'RECHAZADA',
      rejectionComment: cleanComment,
    },
    rejectionNotices: [notice, ...(demoState.rejectionNotices || [])],
  };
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

  // Paper receipt card
  ctx.fillStyle = '#ffffff';
  ctx.strokeStyle = '#cbd5e1';
  ctx.lineWidth = 2;
  ctx.fillRect(50, 32, 660, 456);
  ctx.strokeRect(50, 32, 660, 456);

  // Top amber demo strip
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
