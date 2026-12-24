import {
  EXPENSE_CATEGORIES,
  EXPENSE_DOCUMENT_TYPES,
  EXPENSE_MONTH_CLASSIFICATION,
  buildExpenseReportEmailBody,
  buildExpenseReportEmailSubject,
  checkAdvanceEligibility,
  classifyExpenseItemMonth,
  computeExpenseReportTotals,
  computeWalletApplication,
  currentTodayDateKey,
  deduplicateExpenseAuthorizations,
  extractExpensePeriodMonth,
  formatClpCurrency,
  formatExpensePeriodMonthLabel,
  formatIsoDateToDashDdMmYyyy,
  isAccountingConformingStatus,
  isAccountingHeadUser,
  isExpenseItemFutureMonth,
  isExpenseSectionVisibleForUser,
  isFinanceHeadUser,
  isOwnerHeadUser,
  normalizeEmail,
  normalizeExpenseMonthPeriod,
  normalizeExpenseReport,
  normalizeExpenseReportItem,
  normalizeWorkspaceExpenseSettings,
  resolveEffectiveAuthorizationForReport,
  resolveExpenseSuperiorCandidates,
  resolveWorkerProfileForIdentity,
} from './models.js';
import {
  acknowledgeAdvanceRejection,
  deleteExpenseReceiptPhotoFromCloud,
  deleteExpenseReport,
  ensureZeroExpenseWalletInitialized,
  isDeviceOnline,
  loadExpenseReceiptPhotosForReport,
  resolveExpenseAuthorization,
  saveExpenseReceiptPhotoToCloud,
  saveExpenseReport,
  saveUserExpenseProfile,
  sendExpenseAuthorizationRequest,
  submitAuthorizationReturnProof,
  updateWorkspaceExpenseSettings,
} from './repository.js';
import {
  buildMonthlyArchivePdfPackage,
  buildRendicionPdfPackage,
} from './expense-pdf.js';
import {
  buildAuthPdfPackage,
  exportAdvancePdfBundle,
  openAccountingArchiveModal,
  openAccountingRendicionReviewModal,
  openAdvanceRequestModal,
  openAdvanceReviewModal,
  openDirectSendAdvanceModal,
  openFinanceRendicionReviewModal,
  openWalletLedgerModal,
  renderAccountingTrayHtml,
  renderChainRejectionBannersHtml,
  renderFinanceTrayHtml,
  renderMyAdvancesListHtml,
  renderRendicionLifecycleChipsHtml,
  renderSupervisorAdvanceTrayHtml,
  renderWalletHeroCardHtml,
  shareOrDownloadPdfBundles,
} from './views-expense-advances.js';
import {
  OFFLINE_SAVED_NOTICE,
  compressProofFileToDataUrl,
  enqueueDispatchItem,
  generateUniqueDispatchId,
  idbGetAllOutboxItems,
  renderDispatchStatusHtml,
  resolveEffectiveDispatchDisplay,
  stampCorrelativeCornerBadgeOnCanvas,
} from './outbox-dispatch.js';
import {
  renderExpenseDemoSandboxHtml,
  bindExpenseDemoEvents,
} from './views-expense-demo.js';
import { isIosSafari, isIosStandalone } from './firebase-config.js';
import { esc, openModal, openOverlayAlert, showToast } from './ui-helpers.js';

let initializedWalletUid = '';

const EXPENSE_PHOTO_IDB_NAME = 'avance_wtg_expense_photos_v1';
const EXPENSE_PHOTO_IDB_STORE = 'reportPhotos';
const hydratingExpensePhotoReportIds = new Set();
const hydratedExpensePhotoDoneKeys = new Set();
let lastHydratedExpensePhotoUid = '';

function isIosDevice() {
  if (isIosSafari() || isIosStandalone()) return true;
  if (typeof navigator === 'undefined') return false;
  const ua = navigator.userAgent || '';
  return /iPad|iPhone|iPod/i.test(ua) || (ua.includes('Macintosh') && (navigator.maxTouchPoints || 0) > 1);
}

function canShareFilesWithNavigator(files) {
  if (typeof navigator === 'undefined') return false;
  if (typeof navigator.share !== 'function' || typeof navigator.canShare !== 'function') return false;
  const valid = (Array.isArray(files) ? files : []).filter(Boolean);
  if (valid.length === 0) return false;
  try {
    return !!navigator.canShare({ files: valid });
  } catch {
    return false;
  }
}

function openExpensePhotoDb() {
  return new Promise((resolve) => {
    if (typeof indexedDB === 'undefined') return resolve(null);
    try {
      const req = indexedDB.open(EXPENSE_PHOTO_IDB_NAME, 1);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(EXPENSE_PHOTO_IDB_STORE)) {
          db.createObjectStore(EXPENSE_PHOTO_IDB_STORE);
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
}

async function idbReadReportPhotos(reportKey) {
  const cleanKey = String(reportKey || '').trim();
  if (!cleanKey) return [];
  const db = await openExpensePhotoDb();
  if (!db) return [];
  return new Promise((resolve) => {
    try {
      const tx = db.transaction(EXPENSE_PHOTO_IDB_STORE, 'readonly');
      const req = tx.objectStore(EXPENSE_PHOTO_IDB_STORE).get(cleanKey);
      req.onsuccess = () => resolve(Array.isArray(req.result) ? req.result : []);
      req.onerror = () => resolve([]);
    } catch {
      resolve([]);
    }
  });
}

async function idbWriteReportPhotos(reportKey, photos = []) {
  const cleanKey = String(reportKey || '').trim();
  if (!cleanKey) return;
  const db = await openExpensePhotoDb();
  if (!db) return;
  const serialized = (Array.isArray(photos) ? photos : [])
    .filter((p) => p && (p.imageBase64 || p.previewUrl))
    .map((p) => ({
      id: p.id,
      itemNumber: p.itemNumber,
      fileName: p.fileName,
      imageBase64: p.imageBase64 || '',
      previewUrl: p.previewUrl || '',
      capturedAtMillis: p.capturedAtMillis || 0,
    }));
  await new Promise((resolve) => {
    try {
      const tx = db.transaction(EXPENSE_PHOTO_IDB_STORE, 'readwrite');
      const store = tx.objectStore(EXPENSE_PHOTO_IDB_STORE);
      if (serialized.length === 0) store.delete(cleanKey);
      else store.put(serialized, cleanKey);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    } catch {
      resolve();
    }
  });
}

function base64ToJpegFile(base64, fileName) {
  if (!base64 || typeof atob !== 'function') return null;
  try {
    const clean = base64.replace(/^data:image\/[a-zA-Z+]+;base64,/, '');
    const bin = atob(clean);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i += 1) {
      bytes[i] = bin.charCodeAt(i);
    }
    const blob = new Blob([bytes], { type: 'image/jpeg' });
    return typeof File !== 'undefined'
      ? new File([blob], fileName || 'Comprobante.jpg', { type: 'image/jpeg' })
      : blob;
  } catch {
    return null;
  }
}

function materializeStoredPhoto(raw) {
  if (!raw) return null;
  const imageBase64 = String(raw.imageBase64 || '').trim();
  const previewUrl =
    raw.previewUrl ||
    (imageBase64 ? `data:image/jpeg;base64,${imageBase64}` : '');
  const file =
    raw.file ||
    (imageBase64 ? base64ToJpegFile(imageBase64, raw.fileName) : null) ||
    (previewUrl ? base64ToJpegFile(previewUrl, raw.fileName) : null);
  return {
    id: String(raw.id || `ph_${Date.now()}`),
    itemNumber: Math.max(1, Math.min(999, Math.round(Number(raw.itemNumber) || 1))),
    fileName: String(raw.fileName || `Comprobante_N${raw.itemNumber || 1}.jpg`),
    imageBase64,
    previewUrl,
    file,
    capturedAtMillis: Number(raw.capturedAtMillis) || 0,
    downloadedToDevice: !!raw.downloadedToDevice,
  };
}

async function syncReportPhotosFromStorageAndCloud(
  state,
  setState,
  reportKey,
  { isCloudReport = false, force = false } = {}
) {
  const cleanKey = String(reportKey || '').trim();
  const uid = String(state?.userUid || '');
  if (uid !== lastHydratedExpensePhotoUid) {
    lastHydratedExpensePhotoUid = uid;
    hydratedExpensePhotoDoneKeys.clear();
  }
  if (!cleanKey || hydratingExpensePhotoReportIds.has(cleanKey)) return;
  if (!force && hydratedExpensePhotoDoneKeys.has(cleanKey)) return;
  hydratingExpensePhotoReportIds.add(cleanKey);
  try {
    const [idbList, cloudList] = await Promise.all([
      idbReadReportPhotos(cleanKey),
      isCloudReport ? loadExpenseReceiptPhotosForReport(cleanKey).catch(() => []) : Promise.resolve([]),
    ]);
    const existingMem = state.expenseReceiptPhotosByReport?.[cleanKey] || [];
    const mergedMap = new Map();
    for (const item of [...existingMem, ...idbList, ...cloudList]) {
      const mat = materializeStoredPhoto(item);
      if (!mat) continue;
      const prev = mergedMap.get(mat.id);
      if (!prev || (!prev.imageBase64 && mat.imageBase64) || (!prev.file && mat.file)) {
        mergedMap.set(mat.id, mat);
      }
    }
    const merged = Array.from(mergedMap.values()).sort(
      (a, b) => (a.itemNumber - b.itemNumber) || (a.capturedAtMillis - b.capturedAtMillis)
    );
    hydratedExpensePhotoDoneKeys.add(cleanKey);
    if (merged.length > 0) {
      await idbWriteReportPhotos(cleanKey, merged);
      if (isCloudReport) {
        const cloudIds = new Set(cloudList.map((c) => c.id));
        for (const ph of merged) {
          if (!cloudIds.has(ph.id) && ph.imageBase64) {
            saveExpenseReceiptPhotoToCloud(cleanKey, ph, ph.imageBase64).catch(() => {});
          }
        }
      }
      const changed =
        merged.length !== existingMem.length ||
        merged.some((m, i) => existingMem[i]?.id !== m.id || (!existingMem[i]?.file && m.file));
      if (changed) {
        setState({
          expenseReceiptPhotosByReport: {
            ...(state.expenseReceiptPhotosByReport || {}),
            [cleanKey]: merged,
          },
        });
      }
    }
  } finally {
    hydratingExpensePhotoReportIds.delete(cleanKey);
  }
}

function parseClpAmount(raw) {
  const cleaned = String(raw || '').replace(/[^\d]/g, '');
  const n = Number(cleaned);
  return Number.isFinite(n) ? Math.max(0, Math.min(1_000_000_000, n)) : 0;
}

function activeProjectsOf(state) {
  return (state.projects || []).filter((p) => !p.deleted);
}

function activePhotoKeyFor(state, report) {
  if (report?.id) return report.id;
  return state.expenseDraftPhotoSessionId || 'draft_default';
}

function getReportPhotos(state, report) {
  const key = activePhotoKeyFor(state, report);
  const arr = state.expenseReceiptPhotosByReport?.[key];
  return Array.isArray(arr)
    ? [...arr].sort((a, b) => (a.itemNumber - b.itemNumber) || (a.capturedAtMillis - b.capturedAtMillis))
    : [];
}

function authStatusLabel(status) {
  switch (String(status || '').toUpperCase()) {
    case 'APROBADA':
      return 'Aprobada';
    case 'OBSERVADA':
      return 'Observada';
    case 'RECHAZADA':
      return 'Rechazada';
    default:
      return 'Pendiente';
  }
}

function authBadgeHtml(status) {
  const up = String(status || '').toUpperCase();
  const cls =
    up === 'APROBADA'
      ? 'badge-green'
      : up === 'RECHAZADA'
        ? 'badge-red'
        : 'badge-amber';
  return `<span class="badge ${cls}">V°B° ${esc(authStatusLabel(up))}</span>`;
}

function triggerFileDownload(blobOrFile, fileName) {
  if (typeof document === 'undefined' || !blobOrFile) return;
  const url = URL.createObjectURL(blobOrFile);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName || blobOrFile.name || 'archivo';
  a.rel = 'noopener';
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 6000);
}

async function decodeImageForCanvas(file) {
  if (typeof createImageBitmap === 'function') {
    try {
      const bmp = await createImageBitmap(file, { imageOrientation: 'from-image' });
      return {
        width: bmp.width,
        height: bmp.height,
        draw: (ctx, w, h) => ctx.drawImage(bmp, 0, 0, w, h),
        cleanup: () => bmp.close?.(),
      };
    } catch {
      try {
        const bmp = await createImageBitmap(file);
        return {
          width: bmp.width,
          height: bmp.height,
          draw: (ctx, w, h) => ctx.drawImage(bmp, 0, 0, w, h),
          cleanup: () => bmp.close?.(),
        };
      } catch {
        // Fallback to HTMLImageElement below
      }
    }
  }

  let objectUrl = '';
  try {
    if (typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function') {
      objectUrl = URL.createObjectURL(file);
      const img = await new Promise((resolve, reject) => {
        const el = new Image();
        el.onload = () => resolve(el);
        el.onerror = () => reject(new Error('Formato de imagen no compatible'));
        el.src = objectUrl;
      });
      if (typeof img.decode === 'function') {
        try { await img.decode(); } catch {}
      }
      return {
        width: img.naturalWidth || img.width,
        height: img.naturalHeight || img.height,
        draw: (ctx, w, h) => ctx.drawImage(img, 0, 0, w, h),
        cleanup: () => {
          if (objectUrl) {
            try { URL.revokeObjectURL(objectUrl); } catch {}
          }
        },
      };
    }
  } catch {
    if (objectUrl) {
      try { URL.revokeObjectURL(objectUrl); } catch {}
    }
  }

  const dataUrl = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error('No se pudo leer la imagen'));
    reader.readAsDataURL(file);
  });
  const imgEl = await new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error('Formato de imagen inválido'));
    img.src = dataUrl;
  });
  return {
    width: imgEl.naturalWidth || imgEl.width,
    height: imgEl.naturalHeight || imgEl.height,
    draw: (ctx, w, h) => ctx.drawImage(imgEl, 0, 0, w, h),
    cleanup: () => {},
  };
}

async function stampReceiptPhotoCornerBadge(file, itemNumber, reportSlug = '') {
  const safeNumber = Math.max(1, Math.min(999, Math.round(Number(itemNumber) || 1)));
  const decoded = await decodeImageForCanvas(file);

  let blob = null;
  let previewUrl = '';
  let imageBase64 = '';
  try {
    const safeW = Math.max(1, decoded.width || 800);
    const safeH = Math.max(1, decoded.height || 600);
    const scale = Math.min(1, 1600 / Math.max(safeW, safeH));
    const w = Math.max(1, Math.round(safeW * scale));
    const h = Math.max(1, Math.round(safeH * scale));

    const canvas = document.createElement('canvas');
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, w, h);
    decoded.draw(ctx, w, h);

    // Stamp upper-right correlative badge "#N" safely for portrait, landscape, square & panoramic images
    stampCorrelativeCornerBadgeOnCanvas(ctx, w, h, safeNumber);

    blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.72));
    if (!blob) throw new Error('No se pudo generar el comprobante etiquetado.');

    // Produce bounded base64 <= 650k chars so permanent Firestore backup + IndexedDB never fail
    for (const q of [0.72, 0.60, 0.50]) {
      const candidateDataUrl = canvas.toDataURL('image/jpeg', q);
      const b64 = candidateDataUrl.replace(/^data:image\/jpeg;base64,/, '');
      if (b64.length <= 650000) {
        imageBase64 = b64;
        break;
      }
    }
    if (!imageBase64) {
      const midCanvas = document.createElement('canvas');
      const midScale = Math.min(1, 1000 / Math.max(w, h));
      midCanvas.width = Math.max(200, Math.round(w * midScale));
      midCanvas.height = Math.max(200, Math.round(h * midScale));
      midCanvas.getContext('2d').drawImage(canvas, 0, 0, midCanvas.width, midCanvas.height);
      imageBase64 = midCanvas.toDataURL('image/jpeg', 0.68).replace(/^data:image\/jpeg;base64,/, '');
    }

    // Compact thumbnail preview for fast low-RAM rendering on iPhone
    const thumbMax = 480;
    const thumbScale = Math.min(1, thumbMax / Math.max(w, h));
    const thumbCanvas = document.createElement('canvas');
    thumbCanvas.width = Math.max(120, Math.round(w * thumbScale));
    thumbCanvas.height = Math.max(120, Math.round(h * thumbScale));
    thumbCanvas.getContext('2d').drawImage(canvas, 0, 0, thumbCanvas.width, thumbCanvas.height);
    previewUrl = thumbCanvas.toDataURL('image/jpeg', 0.72);
  } finally {
    decoded.cleanup?.();
  }

  const safeSlug = String(reportSlug || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9_-]/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 24);
  const ts = Date.now();
  const fileName = `Comprobante_N${safeNumber}${safeSlug ? `_${safeSlug}` : ''}_${String(ts).slice(-5)}.jpg`;
  const stampedFile = typeof File !== 'undefined' ? new File([blob], fileName, { type: 'image/jpeg' }) : blob;

  return {
    id: `ph_${ts}_${Math.random().toString(36).slice(2, 7)}`,
    itemNumber: safeNumber,
    fileName,
    file: stampedFile,
    previewUrl,
    imageBase64,
    capturedAtMillis: ts,
    downloadedToDevice: false,
  };
}

function makeFreshDraft(state) {
  const today = currentTodayDateKey();
  const monthBounds = normalizeExpenseMonthPeriod(today.slice(0, 7));
  const profile = state.userExpenseProfile || {};
  const workerFicha = resolveWorkerProfileForIdentity(
    state.workerProfiles || [],
    state.userEmail,
    state.userDisplayName
  );
  const firstProj = activeProjectsOf(state)[0] || null;
  return normalizeExpenseReport({
    id: '',
    userId: state.userUid || '',
    userEmail: state.userEmail || '',
    workerName:
      profile.workerName ||
      workerFicha?.displayName ||
      state.userDisplayName ||
      String(state.userEmail || '').split('@')[0],
    workerRut: profile.workerRut || '',
    workerRole:
      profile.workerRole ||
      ({
        ADMIN: 'Administrativo',
        OWNER: 'Administrativo',
        SUPERVISOR: 'Supervisor',
        BODEGUERO: 'Bodeguero',
        EDITOR: 'Técnico',
        VIEWER: 'Invitado',
      }[workerFicha?.role] || ''),
    projectId: firstProj?.id || '',
    projectName: firstProj?.name || '',
    periodFrom: monthBounds.periodFrom,
    periodTo: monthBounds.periodTo,
    submissionDate: today,
    advanceAmount: Math.max(0, Number(state.expenseWallet?.balanceClp) || 0),
    items: [],
    includeSignature: !!profile.signatureDataUrl,
    status: 'BORRADOR',
  });
}


function attachSignatureCanvasHandlers(canvas, { onStrokeStart, onStrokesChange }) {
  const ctx = canvas.getContext('2d');
  const strokes = [];
  let active = null;

  function pointFromPointer(ev) {
    const rect = canvas.getBoundingClientRect();
    const scaleX = canvas.width / Math.max(1, rect.width);
    const scaleY = canvas.height / Math.max(1, rect.height);
    return {
      x: (ev.clientX - rect.left) * scaleX,
      y: (ev.clientY - rect.top) * scaleY,
    };
  }

  function renderAll(withGuide = false) {
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    if (withGuide) {
      ctx.save();
      ctx.strokeStyle = '#cbd5e1';
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(24, canvas.height * 0.78);
      ctx.lineTo(canvas.width - 24, canvas.height * 0.78);
      ctx.stroke();
      ctx.restore();
    }
    ctx.save();
    ctx.strokeStyle = '#0b2545';
    ctx.fillStyle = '#0b2545';
    ctx.lineWidth = 5;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    const all = active ? [...strokes, active] : strokes;
    for (const pts of all) {
      if (!pts || pts.length === 0) continue;
      if (pts.length === 1) {
        ctx.beginPath();
        ctx.arc(pts[0].x, pts[0].y, 2.8, 0, Math.PI * 2);
        ctx.fill();
      } else {
        ctx.beginPath();
        ctx.moveTo(pts[0].x, pts[0].y);
        for (let i = 1; i < pts.length; i += 1) {
          const prev = pts[i - 1];
          const cur = pts[i];
          ctx.quadraticCurveTo(prev.x, prev.y, (prev.x + cur.x) / 2, (prev.y + cur.y) / 2);
        }
        ctx.lineTo(pts[pts.length - 1].x, pts[pts.length - 1].y);
        ctx.stroke();
      }
    }
    ctx.restore();
    onStrokesChange?.(strokes.length);
  }

  // Prevent iOS Safari bounce/scroll while drawing on signature canvas
  canvas.addEventListener('touchstart', (ev) => ev.preventDefault(), { passive: false });
  canvas.addEventListener('touchmove', (ev) => ev.preventDefault(), { passive: false });

  canvas.addEventListener('pointerdown', (ev) => {
    ev.preventDefault();
    try { canvas.setPointerCapture?.(ev.pointerId); } catch {}
    onStrokeStart?.();
    active = [pointFromPointer(ev)];
    renderAll();
  });
  canvas.addEventListener('pointermove', (ev) => {
    if (!active) return;
    ev.preventDefault();
    active.push(pointFromPointer(ev));
    renderAll();
  });
  const finishStroke = () => {
    if (active && active.length > 0) {
      strokes.push(active);
      active = null;
      renderAll();
    }
  };
  canvas.addEventListener('pointerup', finishStroke);
  canvas.addEventListener('pointercancel', finishStroke);

  return {
    strokes,
    clear: () => {
      strokes.length = 0;
      active = null;
      renderAll();
    },
    undo: () => {
      strokes.pop();
      renderAll();
    },
    redraw: (withGuide = false) => renderAll(withGuide),
  };
}

export function renderExpenseReportsView(state) {
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  const settings = normalizeWorkspaceExpenseSettings(state.workspaceExpenseSettings);
  const profile = state.userExpenseProfile || {};
  const hasSig = !!profile.signatureDataUrl;
  const editing = state.editingExpenseReport || null;
  const savedReports = state.expenseReports || [];
  const authorizations = deduplicateExpenseAuthorizations(state.expenseAuthorizations || []);
  const advances = state.expenseAdvances || [];
  const wallet = state.expenseWallet || { balanceClp: 0, totalCreditedClp: 0, totalDebitedClp: 0 };
  const selfEmail = normalizeEmail(state.userEmail);
  const selfUid = String(state.userUid || '');
  const ios = isIosDevice();
  const isFinanceHead = isFinanceHeadUser(settings, selfEmail);
  const isAccountingHead = isAccountingHeadUser(settings, selfEmail);
  const isOwnerHead = isOwnerHeadUser(settings, selfEmail);
  const isSectionVisibleForSelf = isExpenseSectionVisibleForUser(settings, selfEmail);
  const isRootNavTab = state.activeTab === 'expenses';

  const incomingAuthorizations = authorizations
    .filter((a) => normalizeEmail(a.approverEmail) === selfEmail)
    .sort((a, b) => {
      const aPend = a.status === 'PENDIENTE' ? 0 : 1;
      const bPend = b.status === 'PENDIENTE' ? 0 : 1;
      if (aPend !== bPend) return aPend - bPend;
      return Math.max(b.resolvedAtMillis || 0, b.requestedAtMillis || 0) -
        Math.max(a.resolvedAtMillis || 0, a.requestedAtMillis || 0);
    });

  const mySubmittedAdvances = advances.filter(
    (a) => a.requesterUid === selfUid || normalizeEmail(a.requesterEmail) === selfEmail
  );
  const myPendingReturnAuths = authorizations.filter(
    (a) =>
      (a.requesterUid === selfUid || normalizeEmail(a.requesterEmail) === selfEmail) &&
      a.settlementType === 'DEVOLUCION' &&
      a.returnStatus === 'PENDIENTE_TRABAJADOR'
  );
  const incomingSupervisorAdvances = advances.filter(
    (a) => normalizeEmail(a.approverEmail) === selfEmail
  );
  const financeTrayAdvances =
    isFinanceHead || isPlatinum
      ? advances.filter((a) =>
          [
            'ENVIADA_A_FINANZAS',
            'APROBADA_FINANZAS_POR_ENVIAR',
            'ENVIADA_A_CONTABILIDAD',
            'CONTABILIZADA_APROBADA',
            'RECHAZADA_FINANZAS',
            'RECHAZADA_CONTABILIDAD',
          ].includes(a.status)
        )
      : [];
  const financeTrayRendiciones =
    isFinanceHead || isPlatinum
      ? authorizations.filter(
          (a) =>
            a.status === 'APROBADA' &&
            (isAccountingConformingStatus(a.accountingStatus) ||
              Boolean(a.financeStatus) ||
              a.returnStatus === 'DEVOLUCION_ENVIADA')
        )
      : [];
  const accountingTrayAdvances =
    isAccountingHead || isPlatinum
      ? advances.filter((a) =>
          [
            'ENVIADA_A_CONTABILIDAD',
            'CONTABILIZADA_APROBADA',
            'RECHAZADA_CONTABILIDAD',
          ].includes(a.status)
        )
      : [];
  const accountingTrayRendiciones =
    isAccountingHead || isPlatinum
      ? authorizations
          .filter((a) => a.status === 'APROBADA')
          .sort((a, b) => {
            const aPend =
              !isAccountingConformingStatus(a.accountingStatus) &&
              a.accountingStatus !== 'RECHAZADA_CONTABILIDAD' &&
              a.accountingStatus !== 'OBSERVADA_CONTABILIDAD'
                ? 0
                : 1;
            const bPend =
              !isAccountingConformingStatus(b.accountingStatus) &&
              b.accountingStatus !== 'RECHAZADA_CONTABILIDAD' &&
              b.accountingStatus !== 'OBSERVADA_CONTABILIDAD'
                ? 0
                : 1;
            if (aPend !== bPend) return aPend - bPend;
            return Math.max(b.accountingApprovedAtMillis || 0, b.resolvedAtMillis || 0, b.requestedAtMillis || 0) -
              Math.max(a.accountingApprovedAtMillis || 0, a.resolvedAtMillis || 0, a.requestedAtMillis || 0);
          })
      : [];

  if (!editing) {
    const supPendCount =
      incomingAuthorizations.filter((a) => a.status === 'PENDIENTE').length +
      incomingSupervisorAdvances.filter(
        (a) => a.status === 'PENDIENTE_SUPERVISOR' || a.status === 'APROBADA_SUPERVISOR_POR_ENVIAR'
      ).length;
    const finPendCount =
      financeTrayAdvances.filter(
        (a) => a.status === 'ENVIADA_A_FINANZAS' || a.status === 'APROBADA_FINANZAS_POR_ENVIAR'
      ).length +
      financeTrayRendiciones.filter(
        (r) => !r.financeStatus || r.financeStatus === 'PENDIENTE_FINANZAS'
      ).length;
    const accPendCount =
      accountingTrayAdvances.filter((a) => a.status === 'ENVIADA_A_CONTABILIDAD').length +
      accountingTrayRendiciones.filter(
        (r) =>
          !isAccountingConformingStatus(r.accountingStatus) &&
          r.accountingStatus !== 'RECHAZADA_CONTABILIDAD' &&
          r.accountingStatus !== 'OBSERVADA_CONTABILIDAD'
      ).length +
      accountingTrayRendiciones.filter(
        (r) => r.financeStatus === 'APROBADA_FINANZAS' && r.accountingArchiveStatus === 'PENDIENTE_ARCHIVO'
      ).length;
    const inTransitCount = mySubmittedAdvances.filter(
      (a) => a.status !== 'CONTABILIZADA_APROBADA'
    ).length;
    const advanceEligibility = checkAdvanceEligibility({
      userEmail: selfEmail,
      userUid: selfUid,
      advances,
      authorizations,
      walletBalance: wallet.balanceClp || 0,
    });

    const tabs = [];
    if (isSectionVisibleForSelf || isPlatinum) {
      tabs.push({ id: 'wallet', label: 'Billetera y Gastos', badge: 0 });
    }
    if (incomingSupervisorAdvances.length > 0 || incomingAuthorizations.length > 0 || isPlatinum) {
      tabs.push({ id: 'supervisor', label: 'Por Revisar', badge: supPendCount });
    }
    if (isFinanceHead || isPlatinum) {
      tabs.push({ id: 'finance', label: 'Finanzas', badge: finPendCount });
    }
    if (isAccountingHead || isPlatinum) {
      tabs.push({ id: 'accounting', label: 'Contabilidad', badge: accPendCount });
    }
    if (isPlatinum) {
      tabs.push({ id: 'demo', label: '🧪 Modo Test', badge: 0 });
    }
    if (tabs.length === 0) {
      tabs.push({ id: 'wallet', label: 'Billetera y Gastos', badge: 0 });
    }

    const defaultTabId = isAccountingHead
      ? 'accounting'
      : isFinanceHead
        ? 'finance'
        : tabs[0].id;
    const activeSubTab = tabs.some((t) => t.id === state.expenseSubTab)
      ? state.expenseSubTab
      : defaultTabId;

    return `
      <div class="exp-page">
        <div class="exp-topbar">
          ${
            isRootNavTab
              ? `<span class="exp-topbar-spacer"></span>`
              : `<button type="button" class="btn btn-secondary btn-sm" data-exp-action="close-view">← Volver</button>`
          }
          <div class="exp-topbar-title">
            <h2>${isFinanceHead || isAccountingHead ? 'Bandeja y Gastos' : 'Billetera y Gastos'}</h2>
            <div class="exp-topbar-sub">Saldo ${esc(formatClpCurrency(wallet.balanceClp || 0))} · ${savedReports.length} rendición(es)</div>
          </div>
          ${
            isPlatinum
              ? `<button type="button" class="icon-btn exp-icon-btn-44" data-exp-action="open-platinum-settings" aria-label="Configuración de rendiciones" title="Configuración de rendiciones">⚙️</button>`
              : `<span class="exp-topbar-spacer"></span>`
          }
        </div>

        ${renderChainRejectionBannersHtml(advances, selfEmail)}

        ${
          tabs.length > 1
            ? `<div class="exp-subtabs-bar" role="tablist">
                ${tabs
                  .map(
                    (t) => `
                    <button type="button" role="tab" aria-selected="${activeSubTab === t.id ? 'true' : 'false'}" class="exp-subtab-pill ${activeSubTab === t.id ? 'is-active' : ''}" data-exp-subtab="${t.id}">
                      <span>${esc(t.label)}</span>
                      ${t.badge > 0 ? `<span class="exp-subtab-badge">${t.badge}</span>` : ''}
                    </button>`
                  )
                  .join('')}
              </div>`
            : ''
        }

        ${
          activeSubTab === 'demo' && isPlatinum
            ? renderExpenseDemoSandboxHtml(state)
            : activeSubTab === 'supervisor'
              ? renderSupervisorAdvanceTrayHtml(incomingSupervisorAdvances, incomingAuthorizations, state)
              : activeSubTab === 'finance'
                ? renderFinanceTrayHtml(financeTrayAdvances, financeTrayRendiciones, state)
                : activeSubTab === 'accounting'
                  ? renderAccountingTrayHtml(accountingTrayAdvances, accountingTrayRendiciones)
                  : `
                  ${renderWalletHeroCardHtml(wallet, inTransitCount, advanceEligibility)}

                  ${
                    myPendingReturnAuths.length > 0
                      ? `<div class="list-stack">
                          ${myPendingReturnAuths
                            .map(
                              (retAuth) => `
                              <div class="card exp-section-card" style="border:1.5px solid var(--error);background:rgba(220,38,38,0.06);">
                                <div class="row-between" style="gap:8px;align-items:flex-start;">
                                  <div style="min-width:0;flex:1;">
                                    <div style="font-weight:800;font-size:14px;color:var(--error);">🏦 Devolución de saldo solicitada por Finanzas</div>
                                    <div style="font-weight:800;font-size:15.5px;margin-top:3px;">${esc(formatClpCurrency(retAuth.settlementAmount || 0))} · ${esc(retAuth.rendicionNumber || retAuth.projectName || 'Rendición')}</div>
                                    <div class="muted" style="font-size:12px;margin-top:3px;">${esc(retAuth.financeComment || 'Debes transferir el saldo restante a CORE-TEC y adjuntar comprobante + firma.')}</div>
                                  </div>
                                </div>
                                <button type="button" class="btn btn-primary btn-block" style="margin-top:10px;" data-exp-action="submit-worker-return" data-auth-id="${esc(retAuth.id)}">✍️ Firmar y adjuntar comprobante de devolución</button>
                              </div>`
                            )
                            .join('')}
                        </div>`
                      : ''
                  }

                  <div class="card exp-section-card">
                    <div class="exp-section-head">
                      <div class="exp-section-title-group">
                        <span class="exp-step-icon">✍️</span>
                        <div>
                          <div class="section-title">${hasSig ? 'Firma guardada' : 'Sin firma guardada'}</div>
                          <div class="muted" style="font-size:12px;">${
                            hasSig
                              ? 'Se usará en anticipos y sobre "Firma del trabajador" en tus rendiciones.'
                              : 'Dibuja y guarda tu firma una vez para tus solicitudes y planillas.'
                          }</div>
                        </div>
                      </div>
                      <button type="button" class="btn btn-tonal btn-sm" data-exp-action="open-signature">${
                        hasSig ? 'Cambiar' : 'Firmar'
                      }</button>
                    </div>
                    ${
                      hasSig
                        ? `<div class="exp-sig-preview-box">
                            <img src="${esc(profile.signatureDataUrl)}" alt="Firma del trabajador" />
                          </div>`
                        : ''
                    }
                    ${
                      settings.defaultRecipientEmail || isPlatinum
                        ? `<div style="margin-top:12px;padding-top:12px;border-top:1px solid var(--outline-variant);" class="row-between">
                            <div style="min-width:0;flex:1;">
                              <div class="muted" style="font-size:11px;">Correo destino por defecto</div>
                              <div style="font-weight:700;font-size:13px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(
                                settings.defaultRecipientEmail || 'Sin configurar (toca Configurar)'
                              )}</div>
                            </div>
                            ${
                              isPlatinum
                                ? `<button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-platinum-settings">Configurar</button>`
                                : ''
                            }
                          </div>`
                        : ''
                    }
                  </div>

                  ${renderMyAdvancesListHtml(mySubmittedAdvances)}

                  <button type="button" class="btn btn-primary btn-block" data-exp-action="new-report">+ Nueva rendición de gastos</button>

                  ${
                    savedReports.length === 0
                      ? `<div class="card exp-section-card" style="padding:26px 18px;text-align:center;">
                          <div style="font-size:36px;margin-bottom:8px;">🧾</div>
                          <div style="font-weight:800;font-size:16px;">Aún no tienes rendiciones</div>
                          <div class="muted" style="font-size:13px;margin-top:6px;">Crea una nueva rendición para solicitar V°B°, generar los PDF oficiales ADM-FO-04 con firmas y compilar tus boletas numeradas.</div>
                        </div>`
                      : `<div class="section-header" style="margin:4px 2px 0;">
                           <div class="section-title">Mis rendiciones</div>
                           <span class="badge badge-green">${savedReports.length}</span>
                         </div>
                         <div class="list-stack">
                           ${savedReports
                             .map((rep) => {
                               const totals = computeExpenseReportTotals(rep);
                               const linkedAuth = resolveEffectiveAuthorizationForReport(rep, authorizations);
                               const photos = getReportPhotos(state, rep);
                               const disp = resolveEffectiveDispatchDisplay({
                                 sourceRecordId: rep.id,
                                 docType: 'RENDICION',
                                 outboxItems: state.outboxDispatches || [],
                                 serverDispatches: state.serverEmailDispatches || [],
                                 legacySentAtMillis: rep.sentAtMillis,
                                 legacyStatus: rep.status,
                               });
                               const title = rep.projectName || rep.workerName || 'Rendición sin proyecto';
                               const metaParts = [
                                 formatIsoDateToDashDdMmYyyy(rep.submissionDate),
                                 `${totals.itemCount} doc(s)`,
                                 photos.length > 0 ? `${photos.length} foto(s)` : '',
                                 rep.sentToEmail ? `Para ${rep.sentToEmail}` : '',
                               ].filter(Boolean);
                               return `
                                 <div class="card exp-report-card">
                                   <div class="row-between" style="gap:10px;align-items:center;">
                                     <div class="exp-report-body" data-exp-action="open-report" data-report-id="${esc(rep.id)}">
                                       <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                                         <span style="font-weight:800;font-size:15px;">${esc(title)}</span>
                                         ${disp.status === 'NONE' && !linkedAuth ? `<span class="badge badge-amber">Borrador</span>` : ''}
                                         ${linkedAuth ? `${authBadgeHtml(linkedAuth.status)}${renderRendicionLifecycleChipsHtml(linkedAuth)}` : ''}
                                       </div>
                                       <div class="muted" style="font-size:12px;margin-top:3px;">${esc(metaParts.join(' · '))}</div>
                                       <div class="exp-report-amount">${esc(formatClpCurrency(totals.totalAmount))}</div>
                                     </div>
                                     <button type="button" class="btn btn-danger exp-icon-btn-44" data-exp-action="delete-report" data-report-id="${esc(
                                       rep.id
                                     )}" aria-label="Eliminar rendición" title="Eliminar rendición">🗑️</button>
                                   </div>
                                   ${renderDispatchStatusHtml(disp)}
                                 </div>`;
                             })
                             .join('')}
                         </div>`
                  }
                `
        }
      </div>
    `;
  }

  const effectiveAuth = resolveEffectiveAuthorizationForReport(editing, authorizations);
  const isApprovedAndDebited =
    effectiveAuth?.financeStatus === 'APROBADA_FINANZAS' && !!effectiveAuth?.walletDebited;
  const walletBalanceNow = Math.max(0, Number(wallet.balanceClp) || 0);
  const autoAdvanceAmount = isApprovedAndDebited
    ? Math.max(0, Number(editing.advanceAmount) || 0)
    : walletBalanceNow;
  if (!isApprovedAndDebited && editing.advanceAmount !== autoAdvanceAmount) {
    editing.advanceAmount = autoAdvanceAmount;
  }
  const totals = computeExpenseReportTotals(editing);
  const walletApp = computeWalletApplication(autoAdvanceAmount, totals.totalAmount);
  const activeProjects = activeProjectsOf(state);
  const selectedProj =
    activeProjects.find((p) => p.id === editing.projectId) ||
    activeProjects.find((p) => p.name.toLowerCase() === String(editing.projectName || '').toLowerCase()) ||
    null;
  const superiorResolution = resolveExpenseSuperiorCandidates({
    currentUserEmail: state.userEmail,
    currentUserUid: state.userUid,
    effectiveRole: state.capabilities?.activePreview?.simulatedRole || null,
    effectiveAdminTier: state.capabilities?.effectiveAdminTier || null,
    isBodegueroEffective: !!state.capabilities?.isBodegueroEffective,
    selectedProject: selectedProj,
    allProjects: activeProjects,
    workerProfiles: state.workerProfiles || [],
    workspaceAdminsConfig: state.workspaceAdmins || null,
    expenseSettings: settings,
  });
  const chosenSuperiorEmail =
    normalizeEmail(state.expenseSelectedSuperiorEmail || editing.approverEmail || '') ||
    superiorResolution.candidates[0]?.email ||
    '';
  const reportPhotos = getReportPhotos(state, editing);
  const maxCorrelative = Math.max(editing.items.length, 1) + 1;
  const selectedCorrelative = Math.max(
    1,
    Math.min(maxCorrelative, Number(state.expenseSelectedPhotoItemNumber) || (reportPhotos.length + 1))
  );

  return `
    <div class="exp-page">
      <div class="exp-topbar">
        <button type="button" class="btn btn-secondary btn-sm" data-exp-action="back-to-list">← Lista</button>
        <div class="exp-topbar-title">
          <h2>Planilla de Rendición</h2>
          <div class="exp-topbar-sub">${esc(editing.projectName || 'Nuevo borrador')}</div>
        </div>
        ${
          isPlatinum
            ? `<button type="button" class="icon-btn exp-icon-btn-44" data-exp-action="open-platinum-settings" aria-label="Configuración de rendiciones" title="Configuración de rendiciones">⚙️</button>`
            : `<span class="exp-topbar-spacer"></span>`
        }
      </div>

      <div class="exp-hero">
        <div class="exp-hero-top">
          <div>
            <div class="exp-hero-kicker">Total rendido</div>
            <div class="exp-hero-amount">${esc(formatClpCurrency(totals.totalAmount))}</div>
          </div>
          <span class="exp-hero-pill">${
            effectiveAuth?.rendicionNumber || editing.rendicionNumber
              ? `N° ${esc(effectiveAuth?.rendicionNumber || editing.rendicionNumber)} · `
              : ''
          }🧾 ${totals.itemCount} doc(s)</span>
        </div>
        <div class="exp-hero-metrics">
          <div class="exp-hero-metric-box">
            <div class="exp-hero-metric-label">Anticipo entregado</div>
            <div class="exp-hero-metric-val" data-exp-hero-advance>${esc(formatClpCurrency(totals.advanceAmount))}</div>
          </div>
          <div class="exp-hero-metric-box">
            <div class="exp-hero-metric-label" data-exp-hero-diff-label>${esc(totals.differenceLabel)}</div>
            <div class="exp-hero-metric-val" data-exp-hero-diff-val>${esc(formatClpCurrency(Math.abs(totals.differenceAmount)))}</div>
          </div>
        </div>
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">1</span>
            <div class="section-title">Datos de la rendición</div>
          </div>
        </div>
        <div class="list-stack">
          <div class="field">
            <label for="exp-f-workerName">Nombre del trabajador</label>
            <input id="exp-f-workerName" type="text" class="input" data-exp-field="workerName" value="${esc(editing.workerName)}" maxlength="100" placeholder="Nombre y apellido" />
          </div>
          <div class="exp-grid-2">
            <div class="field">
              <label for="exp-f-workerRut">RUT</label>
              <input id="exp-f-workerRut" type="text" class="input" data-exp-field="workerRut" value="${esc(editing.workerRut)}" maxlength="24" placeholder="12.345.678-9" />
            </div>
            <div class="field">
              <label for="exp-f-workerRole">Cargo</label>
              <input id="exp-f-workerRole" type="text" class="input" data-exp-field="workerRole" value="${esc(editing.workerRole)}" maxlength="80" placeholder="Técnico / Supervisor" />
            </div>
          </div>
          ${
            activeProjects.length > 0
              ? `<div>
                  <div class="muted" style="font-size:11.5px;font-weight:700;margin-bottom:6px;">Proyecto rápido</div>
                  <div class="chips-scroll">
                    ${activeProjects
                      .slice(0, 12)
                      .map((p) => {
                        const sel = editing.projectId === p.id || editing.projectName === p.name;
                        return `<button type="button" class="chip ${sel ? 'selected' : ''}" data-exp-action="pick-project" data-project-id="${esc(
                          p.id
                        )}" data-project-name="${esc(p.name)}">${esc(p.name)}</button>`;
                      })
                      .join('')}
                  </div>
                </div>`
              : ''
          }
          <div class="field">
            <label for="exp-f-projectName">Proyecto / Centro de costo</label>
            <input id="exp-f-projectName" type="text" class="input" data-exp-field="projectName" value="${esc(editing.projectName)}" maxlength="120" placeholder="Ej. Parque Eólico" />
          </div>
          ${(() => {
            const activePeriodMonth =
              extractExpensePeriodMonth(editing.periodFrom, editing.periodTo) ||
              normalizeExpenseMonthPeriod().yearMonth;
            return `
              <div class="exp-grid-2">
                <div class="field">
                  <label for="exp-f-periodMonth">Mes de rendición (mes completo)</label>
                  <input id="exp-f-periodMonth" type="month" class="input" data-exp-field="periodMonth" value="${esc(activePeriodMonth)}" />
                  <div class="muted" style="font-size:11px;margin-top:4px;">${esc(formatExpensePeriodMonthLabel(activePeriodMonth))} · Bloquea boletas de meses futuros; meses anteriores quedan resaltados por atraso.</div>
                </div>
                <div class="field">
                  <label for="exp-f-submissionDate">Fecha de rendición</label>
                  <input id="exp-f-submissionDate" type="date" class="input" data-exp-field="submissionDate" value="${esc(editing.submissionDate)}" />
                </div>
              </div>`;
          })()}
          <div class="wallet-auto-apply-card">
            <div class="row-between" style="gap:8px;">
              <div>
                <div style="font-weight:800;font-size:13px;">💼 Aplicación automática de Billetera</div>
                <div class="muted" style="font-size:11.5px;">${
                  isApprovedAndDebited
                    ? 'Rendición aprobada: saldo descontado de tu billetera.'
                    : 'Se carga automáticamente desde tu saldo disponible y se descuenta solo al aprobar.'
                }</div>
              </div>
              <strong style="font-size:14.5px;color:var(--primary);">${esc(formatClpCurrency(walletApp.walletBalanceBefore))}</strong>
            </div>
            <div class="wallet-auto-apply-rows">
              <div><span>Descuento proyectado:</span><strong>${esc(formatClpCurrency(walletApp.appliedFromWallet))}</strong></div>
              <div>
                <span>${walletApp.reimbursableDifference > 0 ? 'A reembolsar al trabajador:' : 'Saldo restante en billetera:'}</span>
                <strong>${esc(formatClpCurrency(walletApp.reimbursableDifference > 0 ? walletApp.reimbursableDifference : walletApp.remainingWalletBalance))}</strong>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">2</span>
            <div>
              <div class="section-title">Boletas y documentos (${editing.items.length})</div>
              <div class="muted" style="font-size:11.5px;">${
                settings.showDocNumberInForm === false
                  ? 'N° de documento oculto en formulario (se conserva en PDF ADM-FO-04)'
                  : 'N° de documento se incluye en la planilla PDF ADM-FO-04 v02'
              }</div>
            </div>
          </div>
          <button type="button" class="btn btn-primary btn-sm" data-exp-action="add-item">+ Agregar</button>
        </div>
        ${
          editing.items.some((it) => isExpenseItemFutureMonth(it.date, editing.periodFrom, editing.periodTo))
            ? `<div class="banner banner-rejected" style="font-size:12px;margin-bottom:10px;">
                🚫 Tienes boletas con fecha posterior al mes rendido (${esc(formatExpensePeriodMonthLabel(extractExpensePeriodMonth(editing.periodFrom, editing.periodTo)))}). Corrige la fecha o el mes antes de enviar.
              </div>`
            : ''
        }
        ${
          editing.items.length === 0
            ? `<div class="muted" style="padding:16px;text-align:center;border:1.5px dashed var(--outline);border-radius:14px;">Aún no hay documentos. Toca "+ Agregar" para registrar tu primer gasto.</div>`
            : `<div class="list-stack">
                ${editing.items
                  .map((it, idx) => {
                    const monthCls = classifyExpenseItemMonth(it.date, editing.periodFrom, editing.periodTo);
                    const isDelayed = monthCls === EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED;
                    const isFuture = monthCls === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED;
                    const highlightErr = isDelayed || isFuture;
                    const isDj = Boolean(it.isSwornDeclaration) || !it.hasReceipt;
                    const dateFormatted = formatIsoDateToDashDdMmYyyy(it.date);
                    return `
                      <div class="exp-item-card" style="${highlightErr ? 'border-color:var(--error);background:rgba(220,38,38,0.04);' : ''}">
                        <div class="exp-item-num">#${idx + 1}</div>
                        <div style="min-width:0;flex:1;">
                          <div style="font-weight:800;font-size:14px;line-height:1.25;">${esc(
                            it.vendor || it.description || it.docType
                          )}</div>
                          <div class="muted" style="font-size:11.5px;margin-top:2px;">
                            <span style="${highlightErr ? 'color:var(--error);font-weight:800;' : ''}">${esc(dateFormatted)}</span>
                            ${it.docType ? ` · ${esc(it.docType)}` : ''}
                            ${it.docNumber ? ` · N° ${esc(it.docNumber)}` : ''}
                          </div>
                          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;margin-top:5px;">
                            <span class="badge badge-green">${esc(it.category)}</span>
                            <span class="badge ${it.hasReceipt ? 'badge-oficina' : 'badge-amber'}">${
                              isDj ? 'Sin boleta · Decl. Jurada' : 'Con respaldo'
                            }</span>
                            ${isDelayed ? `<span class="badge badge-red">* Mes anterior (atraso)</span>` : ''}
                            ${isFuture ? `<span class="badge badge-red">🚫 Mes futuro bloqueado</span>` : ''}
                          </div>
                          ${it.description ? `<div style="font-size:12.5px;margin-top:5px;color:var(--text-muted);">${esc(it.description)}</div>` : ''}
                          <div class="exp-item-amount" style="margin-top:6px;">${esc(formatClpCurrency(it.amount))}</div>
                        </div>
                        <div style="display:flex;flex-direction:column;gap:6px;">
                          <button type="button" class="btn btn-secondary exp-icon-btn-44" data-exp-action="edit-item" data-item-id="${esc(
                            it.id
                          )}" aria-label="Editar documento" title="Editar">✏️</button>
                          <button type="button" class="btn btn-danger exp-icon-btn-44" data-exp-action="delete-item" data-item-id="${esc(
                            it.id
                          )}" aria-label="Quitar documento" title="Quitar">🗑️</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">3</span>
            <div class="section-title">Resumen por categoría</div>
          </div>
        </div>
        <div class="exp-cat-list">
          ${EXPENSE_CATEGORIES.map((cat) => {
            const val = totals.categoryTotals[cat] || 0;
            const pct = totals.totalAmount > 0 ? Math.round((val / totals.totalAmount) * 100) : 0;
            return `<div class="exp-cat-row">
              <div class="exp-cat-row-head">
                <span class="${val > 0 ? '' : 'muted'}" style="font-weight:${val > 0 ? '700' : '500'};">${esc(cat)}</span>
                <span style="font-weight:${val > 0 ? '800' : '500'};font-variant-numeric:tabular-nums;color:${val > 0 ? 'var(--primary)' : 'var(--text-muted)'};">${esc(
                  formatClpCurrency(val)
                )}</span>
              </div>
              ${
                val > 0
                  ? `<div class="exp-cat-bar-track"><div class="exp-cat-bar-fill" style="width:${Math.max(4, pct)}%;"></div></div>`
                  : ''
              }
            </div>`;
          }).join('')}
        </div>
        <div class="exp-reconcile-banner">
          <span>✔ Cuadra con el total rendido</span>
          <span>${esc(formatClpCurrency(totals.totalAmount))}</span>
        </div>
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">4</span>
            <div class="section-title">Firma del trabajador</div>
          </div>
          ${
            hasSig
              ? `<label style="display:flex;align-items:center;gap:7px;font-size:12.5px;font-weight:700;cursor:pointer;min-height:36px;">
                  <input type="checkbox" data-exp-field="includeSignature" ${editing.includeSignature ? 'checked' : ''} style="width:18px;height:18px;accent-color:var(--primary);" />
                  Incluir
                </label>`
              : ''
          }
        </div>
        ${
          hasSig
            ? `<div class="exp-sig-preview-box">
                <img src="${esc(profile.signatureDataUrl)}" alt="Firma del trabajador" />
              </div>
              <div class="exp-grid-2" style="margin-top:10px;">
                <button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-signature">✍️ Cambiar firma</button>
                <button type="button" class="btn btn-danger btn-sm" data-exp-action="clear-signature">Quitar firma</button>
              </div>`
            : `<div class="muted" style="font-size:12.5px;margin-bottom:10px;">Dibuja y guarda tu firma para incrustarla automáticamente en el PDF ADM-FO-04.</div>
               <button type="button" class="btn btn-tonal btn-block" data-exp-action="open-signature">✍️ Dibujar y guardar firma</button>`
        }
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">5</span>
            <div class="section-title">Autorización y flujo ADM-PR-02</div>
          </div>
          ${effectiveAuth ? authBadgeHtml(effectiveAuth.status) : ''}
        </div>
        ${
          effectiveAuth
            ? `<div class="exp-auth-status-box">
                <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;margin-bottom:4px;">
                  ${renderRendicionLifecycleChipsHtml(effectiveAuth)}
                </div>
                <div style="font-size:13px;font-weight:800;">${esc(
                  effectiveAuth.approverName || effectiveAuth.approverEmail
                )} <span class="muted" style="font-weight:600;">(${esc(effectiveAuth.approverRole || 'Superior')})</span></div>
                ${
                  effectiveAuth.resolvedDateIso
                    ? `<div style="font-size:12px;color:var(--primary);font-weight:700;margin-top:3px;">Fecha V°B° Supervisor: ${esc(
                        formatIsoDateToDashDdMmYyyy(effectiveAuth.resolvedDateIso)
                      )}</div>`
                    : ''
                }
                ${
                  effectiveAuth.resolutionComment
                    ? `<div style="font-size:12.5px;color:var(--error);font-weight:600;margin-top:4px;">Obs. Supervisor: ${esc(
                        effectiveAuth.resolutionComment
                      )}</div>`
                    : ''
                }
                ${
                  effectiveAuth.accountingComment
                    ? `<div style="font-size:12px;color:var(--error);font-weight:600;margin-top:3px;">Obs. Contabilidad: ${esc(
                        effectiveAuth.accountingComment
                      )}</div>`
                    : ''
                }
                ${
                  effectiveAuth.financeComment
                    ? `<div style="font-size:12px;color:var(--error);font-weight:600;margin-top:3px;">Obs. Finanzas: ${esc(
                        effectiveAuth.financeComment
                      )}</div>`
                    : ''
                }
                ${
                  effectiveAuth.approverSignatureDataUrl
                    ? `<div class="exp-sig-preview-box" style="margin-top:8px;height:66px;">
                        <img src="${esc(effectiveAuth.approverSignatureDataUrl)}" alt="Firma V°B° Supervisor" />
                      </div>`
                    : ''
                }
              </div>`
            : ''
        }
        ${(() => {
          const isRejectedOrObserved =
            effectiveAuth &&
            (['OBSERVADA', 'RECHAZADA'].includes(String(effectiveAuth.status || '').toUpperCase()) ||
              ['OBSERVADA_CONTABILIDAD', 'RECHAZADA_CONTABILIDAD'].includes(String(effectiveAuth.accountingStatus || '').toUpperCase()) ||
              ['OBSERVADA_FINANZAS', 'RECHAZADA_FINANZAS'].includes(String(effectiveAuth.financeStatus || '').toUpperCase()));
          if (effectiveAuth?.status === 'APROBADA' && !isRejectedOrObserved) return '';
          return `
                ${
                  superiorResolution.usedAdminFallback && superiorResolution.candidates.length > 0
                    ? `<div class="muted" style="font-size:11.5px;margin-bottom:8px;">Este proyecto no tiene Supervisor asignado; se muestran Encargados de Operaciones disponibles.</div>`
                    : ''
                }
                ${
                  superiorResolution.candidates.length === 0
                    ? `<div class="muted" style="font-size:12.5px;">No hay otros superiores disponibles para seleccionar (no puedes seleccionarte a ti mismo).</div>`
                    : `<div class="muted" style="font-size:12px;margin-bottom:8px;">${
                        superiorResolution.isWorkerOrWarehouse
                          ? 'Selecciona a tu supervisor o superior para solicitar firma V°B° (luego pasa a Contabilidad y Finanzas):'
                          : 'Selecciona a tu jefatura según Sección 5 ADM-PR-02:'
                      }</div>
                       <div class="chips-row" style="margin-bottom:12px;">
                         ${superiorResolution.candidates
                           .map((cand) => {
                             const sel = normalizeEmail(cand.email) === chosenSuperiorEmail;
                             return `<button type="button" class="chip ${sel ? 'selected' : ''}" data-exp-action="select-superior" data-sup-email="${esc(
                               cand.email
                             )}">${esc(cand.displayName)} · ${esc(cand.roleLabel)}</button>`;
                           })
                           .join('')}
                       </div>
                       <button type="button" class="btn btn-tonal btn-block" data-exp-action="request-authorization" data-sup-email="${esc(
                         chosenSuperiorEmail
                       )}">🛡️ ${effectiveAuth ? 'Reenviar solicitud de autorización' : 'Enviar solicitud de autorización'}</button>`
                }
              `;
        })()}
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">6</span>
            <div>
              <div class="section-title">Comprobantes obligatorios</div>
              <div class="muted" style="font-size:11.5px;">Obligatorio 1 imagen por ítem (boleta o Declaración Jurada) · se compilan en PDF Documentos</div>
            </div>
          </div>
          ${
            reportPhotos.length > 0
              ? `<span class="badge ${reportPhotos.length >= editing.items.length ? 'badge-green' : 'badge-amber'}">${reportPhotos.length}/${Math.max(1, editing.items.length)} foto(s)</span>`
              : ''
          }
        </div>
        ${
          editing.items.length > 0 && reportPhotos.length < editing.items.length
            ? `<div class="banner banner-rejected" style="font-size:12px;margin-bottom:10px;">
                ⚠️ Faltan comprobantes por adjuntar (${reportPhotos.length}/${editing.items.length}). Toda transacción debe incluir su imagen de respaldo antes de enviar.
              </div>`
            : ''
        }
        <div class="muted" style="font-size:11.5px;font-weight:700;margin-bottom:6px;">Correlativo en PDF Documentos para la próxima foto:</div>
        <div class="chips-scroll" style="margin-bottom:10px;">
          ${Array.from({ length: Math.min(30, maxCorrelative) }, (_, i) => i + 1)
            .map((num) => {
              const matching = editing.items[num - 1];
              const lbl = matching
                ? `#${num} · ${(matching.vendor || matching.docType || '').slice(0, 12)}`
                : `#${num}`;
              return `<button type="button" class="chip ${selectedCorrelative === num ? 'selected' : ''}" data-exp-action="select-photo-num" data-photo-num="${num}">${esc(
                lbl
              )}</button>`;
            })
            .join('')}
        </div>
        <div class="exp-photo-actions-grid">
          <label class="exp-photo-trigger-btn">
            📷 Tomar foto #${selectedCorrelative}
            <input type="file" accept="image/*" capture="environment" data-exp-photo-input="camera" data-photo-num="${selectedCorrelative}" class="exp-sr-file-input" />
          </label>
          <label class="exp-photo-trigger-btn secondary">
            🖼️ Galería #${selectedCorrelative}
            <input type="file" accept="image/*" data-exp-photo-input="gallery" data-photo-num="${selectedCorrelative}" class="exp-sr-file-input" />
          </label>
        </div>
        ${
          ios
            ? `<div class="muted" style="font-size:11.5px;margin-top:8px;">En iPhone: usa <strong>📥 Fotos</strong> en cada comprobante si deseas guardarlo en tu carrete, o genera el paquete PDF al final.</div>`
            : ''
        }
        ${
          reportPhotos.length > 0
            ? `<div class="exp-photo-grid">
                ${reportPhotos
                  .map(
                    (ph) => `
                    <div class="exp-photo-card">
                      <div class="exp-photo-thumb-wrap">
                        <img src="${esc(ph.previewUrl)}" alt="Foto #${ph.itemNumber}" />
                        <span class="exp-photo-corner-badge">#${ph.itemNumber}</span>
                      </div>
                      <div class="exp-photo-card-footer">
                        <div class="exp-photo-card-meta">Documento #${ph.itemNumber}</div>
                        <div class="exp-photo-card-btns">
                          <button type="button" class="btn btn-secondary btn-sm" style="flex:1;min-height:40px;" data-exp-action="save-photo" data-photo-id="${esc(
                            ph.id
                          )}" title="${ios ? 'Guardar en Fotos de iPhone' : 'Descargar foto'}">${
                      ios ? '📥 Fotos' : '📥 Guardar'
                    }</button>
                          <button type="button" class="btn btn-danger exp-icon-btn-44" data-exp-action="delete-photo" data-photo-id="${esc(
                            ph.id
                          )}" aria-label="Quitar foto" title="Quitar foto">🗑️</button>
                        </div>
                      </div>
                    </div>`
                  )
                  .join('')}
              </div>`
            : ''
        }
      </div>

      <div class="card exp-actions-card">
        ${
          settings.defaultRecipientEmail
            ? `<div class="muted" style="font-size:12px;margin-bottom:10px;">Destino por defecto: <strong>${esc(
                settings.defaultRecipientEmail
              )}</strong></div>`
            : ''
        }
        ${(() => {
          const disp = editing.id
            ? resolveEffectiveDispatchDisplay({
                sourceRecordId: editing.id,
                docType: 'RENDICION',
                outboxItems: state.outboxDispatches || [],
                serverDispatches: state.serverEmailDispatches || [],
                legacySentAtMillis: editing.sentAtMillis,
                legacyStatus: editing.status,
              })
            : { status: 'NONE' };
          const locked = disp.status === 'ENVIANDO' || disp.status === 'EN_COLA';
          return `
            ${renderDispatchStatusHtml(disp)}
            <div class="exp-grid-2" style="margin-top:${disp.status !== 'NONE' ? '10px' : '0'};margin-bottom:8px;">
              <button type="button" class="btn btn-secondary" data-exp-action="save-draft">💾 Guardar</button>
              <button type="button" class="btn btn-tonal" data-exp-action="export-pdf">📄 ${
                ios ? 'PDFs / Compartir' : 'Generar PDFs'
              }</button>
            </div>
            <button type="button" class="btn btn-primary btn-block" data-exp-action="send-email" ${
              locked ? 'disabled' : ''
            }>${
              disp.status === 'ENVIANDO'
                ? 'Enviando rendición PDF...'
                : disp.status === 'EN_COLA'
                  ? 'En cola (sin señal)'
                  : `✉️ Enviar rendición PDF${
                      reportPhotos.length > 0 ? ` (Firmas + ${reportPhotos.length} doc.)` : ''
                    }`
            }</button>
          `;
        })()}
      </div>
    </div>
  `;
}

function openSignaturePadModal(state, setState) {
  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="muted" style="font-size:12.5px;">Dibuja tu firma dentro del recuadro. Se guardará para insertarse automáticamente en los PDF ADM-FO-04 y ADM-FO-06.</div>
      <div class="exp-sig-canvas-wrap">
        <canvas id="exp-sig-canvas" width="560" height="200"></canvas>
      </div>
      <div class="exp-grid-2">
        <button type="button" class="btn btn-secondary btn-sm" id="exp-sig-undo">↩️ Deshacer</button>
        <button type="button" class="btn btn-secondary btn-sm" id="exp-sig-clear">🗑️ Limpiar</button>
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="exp-sig-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="exp-sig-save" disabled>Guardar firma</button>
      </div>
    </div>
  `;

  openModal('✍️ Firma del trabajador', bodyHtml, (body, close) => {
    const canvas = body.querySelector('#exp-sig-canvas');
    const saveBtn = body.querySelector('#exp-sig-save');
    const pad = attachSignatureCanvasHandlers(canvas, {
      onStrokesChange: (count) => {
        saveBtn.disabled = count === 0;
      },
    });
    pad.redraw(true);

    body.querySelector('#exp-sig-undo')?.addEventListener('click', () => {
      pad.undo();
      pad.redraw(true);
    });
    body.querySelector('#exp-sig-clear')?.addEventListener('click', () => {
      pad.clear();
      pad.redraw(true);
    });
    body.querySelector('#exp-sig-cancel')?.addEventListener('click', close);

    saveBtn.addEventListener('click', async () => {
      if (pad.strokes.length === 0) return;
      pad.redraw(false);
      const dataUrl = canvas.toDataURL('image/png');
      pad.redraw(true);
      saveBtn.disabled = true;
      try {
        const prof = state.userExpenseProfile || {};
        const ed = state.editingExpenseReport || null;
        await saveUserExpenseProfile({
          workerName: ed?.workerName || prof.workerName || '',
          workerRut: ed?.workerRut || prof.workerRut || '',
          workerRole: ed?.workerRole || prof.workerRole || '',
          signatureDataUrl: dataUrl,
        });
        if (ed) {
          setState({
            editingExpenseReport: { ...ed, includeSignature: true },
          });
        }
        showToast('Firma guardada correctamente');
        close();
      } catch (err) {
        saveBtn.disabled = false;
        showToast(err?.message || 'No se pudo guardar la firma');
      }
    });
  });
}

function openAuthorizationReviewModal(state, auth) {
  if (!auth) return;
  const savedSig = state.userExpenseProfile?.signatureDataUrl || '';
  let currentSig = auth.approverSignatureDataUrl || savedSig || '';
  const initialStatus = auth.status === 'PENDIENTE' ? 'APROBADA' : auth.status;
  const todayFormatted = formatIsoDateToDashDdMmYyyy(currentTodayDateKey());

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="card-subtle">
        <div style="font-weight:800;font-size:14.5px;">${esc(auth.requesterName || auth.requesterEmail)}</div>
        ${auth.projectName ? `<div class="muted" style="font-size:12px;margin-top:2px;">Proyecto: ${esc(auth.projectName)}</div>` : ''}
        <div style="font-weight:800;font-size:13.5px;color:var(--primary);margin-top:4px;">${auth.itemCount} doc(s) · Total ${esc(
          formatClpCurrency(auth.totalAmount)
        )}</div>
      </div>
      ${
        Array.isArray(auth.items) && auth.items.length > 0
          ? `<div class="card-subtle" style="max-height:140px;overflow-y:auto;">
              ${auth.items
                .slice(0, 12)
                .map(
                  (it, idx) => `
                  <div class="row-between" style="font-size:12px;padding:3px 0;">
                    <span>#${idx + 1} ${esc(it.vendor || it.category)}</span>
                    <strong>${esc(formatClpCurrency(it.amount))}</strong>
                  </div>`
                )
                .join('')}
            </div>`
          : ''
      }
      <div class="field" style="margin-bottom:0;">
        <label for="exp-auth-status">Resolución (fecha automática: ${esc(todayFormatted)})</label>
        <select class="select" id="exp-auth-status">
          <option value="APROBADA" ${initialStatus === 'APROBADA' ? 'selected' : ''}>Aprobada</option>
          <option value="OBSERVADA" ${initialStatus === 'OBSERVADA' ? 'selected' : ''}>Observada</option>
          <option value="RECHAZADA" ${initialStatus === 'RECHAZADA' ? 'selected' : ''}>Rechazada</option>
        </select>
      </div>
      <div class="field" style="margin-bottom:0;">
        <label id="exp-auth-comment-label" for="exp-auth-comment">Comentario ${
          initialStatus === 'APROBADA' ? '(opcional)' : '(obligatorio)'
        }</label>
        <textarea class="textarea" id="exp-auth-comment" rows="2" maxlength="400" placeholder="Ej. Falta boleta #3 o monto verificado">${esc(
          auth.resolutionComment || ''
        )}</textarea>
      </div>
      <div>
        <div style="font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:6px;">Firma de V°B° Supervisor (dibuja o usa tu firma guardada)</div>
        <div class="exp-sig-canvas-wrap">
          <canvas id="exp-auth-sig-canvas" width="560" height="170"></canvas>
        </div>
        <div class="exp-grid-2" style="margin-top:8px;">
          <button type="button" class="btn btn-secondary btn-sm" id="exp-auth-sig-clear">🗑️ Limpiar firma</button>
          ${
            savedSig
              ? `<button type="button" class="btn btn-tonal btn-sm" id="exp-auth-sig-use-saved">✍️ Usar mi firma</button>`
              : `<span></span>`
          }
        </div>
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="exp-auth-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="exp-auth-submit">Firmar y guardar</button>
      </div>
    </div>
  `;

  openModal('🛡️ Autorizar rendición', bodyHtml, (body, close) => {
    const statusSel = body.querySelector('#exp-auth-status');
    const commentLbl = body.querySelector('#exp-auth-comment-label');
    const commentEl = body.querySelector('#exp-auth-comment');
    statusSel.addEventListener('change', () => {
      const st = statusSel.value;
      commentLbl.textContent =
        st === 'APROBADA' ? 'Comentario (opcional)' : 'Comentario / observación (obligatorio)';
    });

    const canvas = body.querySelector('#exp-auth-sig-canvas');
    const ctx = canvas.getContext('2d');
    let hasDrawnNew = false;

    const pad = attachSignatureCanvasHandlers(canvas, {
      onStrokeStart: () => {
        hasDrawnNew = true;
      },
    });

    function drawSavedIfPresent() {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      if (!currentSig) return;
      const img = new Image();
      img.onload = () => {
        ctx.clearRect(0, 0, canvas.width, canvas.height);
        const scale = Math.min(canvas.width / img.width, canvas.height / img.height);
        const dw = img.width * scale;
        const dh = img.height * scale;
        ctx.drawImage(img, (canvas.width - dw) / 2, (canvas.height - dh) / 2, dw, dh);
      };
      img.src = currentSig;
    }

    if (currentSig) {
      drawSavedIfPresent();
    }

    body.querySelector('#exp-auth-sig-clear')?.addEventListener('click', () => {
      hasDrawnNew = false;
      currentSig = '';
      pad.clear();
    });
    body.querySelector('#exp-auth-sig-use-saved')?.addEventListener('click', () => {
      pad.strokes.length = 0;
      hasDrawnNew = false;
      currentSig = savedSig;
      drawSavedIfPresent();
    });
    body.querySelector('#exp-auth-cancel')?.addEventListener('click', close);

    const submitBtn = body.querySelector('#exp-auth-submit');
    submitBtn?.addEventListener('click', async () => {
      const st = statusSel.value;
      const comment = commentEl.value.trim();
      if ((st === 'OBSERVADA' || st === 'RECHAZADA') && !comment) {
        return showToast('Ingresa un comentario al observar o rechazar');
      }
      const finalSig =
        hasDrawnNew && pad.strokes.length > 0 ? canvas.toDataURL('image/png') : currentSig;
      if (!finalSig || !finalSig.startsWith('data:image/png;base64,')) {
        return showToast('Dibuja o selecciona tu firma para autorizar');
      }
      submitBtn.disabled = true;
      try {
        const prof = state.userExpenseProfile || {};
        await resolveExpenseAuthorization(auth.id, {
          status: st,
          approverSignatureDataUrl: finalSig,
          resolutionComment: comment,
          approverName: prof.workerName || state.userDisplayName || state.userEmail,
          approverRole: prof.workerRole || state.capabilities?.statusLabel || 'Supervisor',
        });
        showToast('Autorización registrada con firma y fecha automática');
        close();
      } catch (err) {
        submitBtn.disabled = false;
        showToast(err?.message || 'No se pudo guardar la autorización');
      }
    });
  });
}

function openExpenseItemModal(state, setState, existingItem = null) {
  const editing = state.editingExpenseReport;
  if (!editing) return;
  const settings = state.workspaceExpenseSettings || {};
  const showDocNumField = settings.showDocNumberInForm !== false;
  const periodMonth =
    extractExpensePeriodMonth(editing.periodFrom, editing.periodTo) ||
    normalizeExpenseMonthPeriod().yearMonth;
  const periodLabel = formatExpensePeriodMonthLabel(periodMonth);
  const init = existingItem || normalizeExpenseReportItem({
    date: editing.submissionDate || currentTodayDateKey(),
    docType: 'Boleta',
    category: 'Alimentación',
    hasReceipt: true,
    isSwornDeclaration: false,
  });
  const initCls = classifyExpenseItemMonth(init.date, editing.periodFrom, editing.periodTo);

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="exp-grid-2">
        <div class="field" style="margin-bottom:0;">
          <label for="exp-it-date">Fecha</label>
          <input type="date" class="input" id="exp-it-date" value="${esc(init.date || currentTodayDateKey())}" />
        </div>
        <div class="field" style="margin-bottom:0;">
          <label for="exp-it-doctype">Tipo de documento</label>
          <select class="select" id="exp-it-doctype">
            ${EXPENSE_DOCUMENT_TYPES.map(
              (t) => `<option value="${esc(t)}" ${init.docType === t ? 'selected' : ''}>${esc(t)}</option>`
            ).join('')}
          </select>
        </div>
      </div>
      <div id="exp-it-cycle-warn" class="banner banner-rejected" style="font-size:11.5px;display:${
        initCls === EXPENSE_MONTH_CLASSIFICATION.IN_MONTH ? 'none' : ''
      };">
        ${
          initCls === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED
            ? `🚫 No puedes ingresar boletas de meses posteriores al mes rendido (${esc(periodLabel)}).`
            : `⚠️ Boleta de mes anterior (atraso) respecto a ${esc(periodLabel)}: aparecerá destacada en rojo en la planilla.`
        }
      </div>
      ${
        showDocNumField || init.docNumber
          ? `<div class="field" style="margin-bottom:0;">
              <label for="exp-it-docnum">N° de documento (opcional · ADM-FO-04)</label>
              <input type="text" class="input" id="exp-it-docnum" value="${esc(init.docNumber)}" maxlength="40" placeholder="Ej. 123456" />
            </div>`
          : ''
      }
      <div class="field" style="margin-bottom:0;">
        <label for="exp-it-vendor">Proveedor / Comercio</label>
        <input type="text" class="input" id="exp-it-vendor" value="${esc(init.vendor)}" maxlength="100" placeholder="Ej. Copec Ruta 5 Sur" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-it-cat">Categoría</label>
        <select class="select" id="exp-it-cat">
          ${EXPENSE_CATEGORIES.map(
            (c) => `<option value="${esc(c)}" ${init.category === c ? 'selected' : ''}>${esc(c)}</option>`
          ).join('')}
        </select>
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-it-desc">Descripción / Motivo del gasto</label>
        <input type="text" class="input" id="exp-it-desc" value="${esc(init.description)}" maxlength="200" placeholder="Ej. Carga de combustible vehículo terreno" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-it-amount">Monto ($)</label>
        <input type="number" inputmode="numeric" min="0" step="1" class="input" id="exp-it-amount" value="${
          init.amount > 0 ? Math.round(init.amount) : ''
        }" placeholder="Ej. 45000" />
      </div>
      <label class="exp-toggle-card">
        <input type="checkbox" id="exp-it-receipt" ${init.hasReceipt ? 'checked' : ''} />
        <span>Con boleta / factura tributaria (desmarcar si es "Sin boleta")</span>
      </label>
      <div id="exp-it-dj-box" class="banner" style="font-size:12px;background:rgba(245,158,11,0.14);border-color:rgba(217,119,6,0.45);display:${
        !init.hasReceipt ? '' : 'none'
      };">
        <div style="font-weight:800;">⚠️ Sin boleta · Declaración Jurada requerida</div>
        <div style="margin-top:3px;">Debes subir la foto/PDF de tu Declaración Jurada firmada en la sección "Comprobantes obligatorios". Contabilidad aprobará o rechazará este respaldo.</div>
        <label style="display:flex;align-items:flex-start;gap:8px;margin-top:8px;font-weight:700;cursor:pointer;">
          <input type="checkbox" id="exp-it-dj-confirm" ${init.isSwornDeclaration || !init.hasReceipt ? 'checked' : ''} style="margin-top:2px;" />
          <span>Confirmo que adjunto Declaración Jurada por pérdida/sin boleta</span>
        </label>
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="exp-it-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="exp-it-save" ${
          initCls === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED ? 'disabled' : ''
        }>${existingItem ? 'Guardar' : 'Agregar'}</button>
      </div>
    </div>
  `;

  openModal(existingItem ? 'Editar documento' : 'Agregar documento', bodyHtml, (body, close) => {
    const dateInput = body.querySelector('#exp-it-date');
    const cycleWarn = body.querySelector('#exp-it-cycle-warn');
    const saveBtn = body.querySelector('#exp-it-save');
    const refreshMonthState = () => {
      const cls = classifyExpenseItemMonth(dateInput?.value || '', editing.periodFrom, editing.periodTo);
      const isFuture = cls === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED;
      const isDelayed = cls === EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED;
      if (cycleWarn) {
        cycleWarn.style.display = isFuture || isDelayed ? '' : 'none';
        cycleWarn.textContent = isFuture
          ? `🚫 No puedes ingresar boletas de meses posteriores al mes rendido (${periodLabel}).`
          : `⚠️ Boleta de mes anterior (atraso) respecto a ${periodLabel}: aparecerá destacada en rojo en la planilla.`;
      }
      if (saveBtn) saveBtn.disabled = isFuture;
    };
    dateInput?.addEventListener('change', refreshMonthState);
    dateInput?.addEventListener('input', refreshMonthState);

    const receiptCb = body.querySelector('#exp-it-receipt');
    const djBox = body.querySelector('#exp-it-dj-box');
    const djConfirmCb = body.querySelector('#exp-it-dj-confirm');
    const docTypeSel = body.querySelector('#exp-it-doctype');
    receiptCb?.addEventListener('change', () => {
      const noReceipt = !receiptCb.checked;
      if (djBox) djBox.style.display = noReceipt ? '' : 'none';
      if (noReceipt && docTypeSel && docTypeSel.value === 'Boleta') {
        docTypeSel.value = 'Sin boleta (Declaración Jurada)';
      }
    });

    body.querySelector('#exp-it-cancel')?.addEventListener('click', close);
    saveBtn?.addEventListener('click', () => {
      if (
        classifyExpenseItemMonth(dateInput?.value || '', editing.periodFrom, editing.periodTo) ===
        EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED
      ) {
        return showToast(`No se permiten boletas de un mes posterior a ${periodLabel}`);
      }
      const amount = parseClpAmount(body.querySelector('#exp-it-amount').value);
      const vendor = body.querySelector('#exp-it-vendor').value.trim();
      const description = body.querySelector('#exp-it-desc').value.trim();
      if (amount <= 0 && !vendor && !description) {
        return showToast('Ingresa un monto o detalle del gasto');
      }
      const hasRec = !!receiptCb?.checked;
      if (!hasRec && !djConfirmCb?.checked) {
        return showToast('Debes confirmar el respaldo con Declaración Jurada cuando marcas "Sin boleta"');
      }
      const docNumEl = body.querySelector('#exp-it-docnum');
      const nextItem = normalizeExpenseReportItem({
        id: init.id,
        date: dateInput.value,
        docType: docTypeSel.value,
        docNumber: docNumEl ? docNumEl.value : init.docNumber || '',
        vendor,
        category: body.querySelector('#exp-it-cat').value,
        description,
        amount,
        hasReceipt: hasRec,
        isSwornDeclaration: !hasRec,
      });
      const nextItems = existingItem
        ? editing.items.map((x) => (x.id === nextItem.id ? nextItem : x))
        : [...editing.items, nextItem];
      setState({
        editingExpenseReport: normalizeExpenseReport({ ...editing, items: nextItems }, editing.id),
      });
      close();
    });
  });
}

function openPlatinumSettingsModal(state) {
  const cur = normalizeWorkspaceExpenseSettings(state.workspaceExpenseSettings);
  const showDocChecked = cur.showDocNumberInForm !== false;
  const adminSuggestions = (state.workerProfiles || [])
    .filter((wp) => {
      const em = normalizeEmail(wp?.email);
      const role = String(wp?.role || '').toUpperCase();
      return em && em.includes('@') && (role === 'ADMIN' || role === 'OWNER');
    })
    .sort((a, b) => String(a.displayName || a.email).localeCompare(String(b.displayName || b.email)));

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="muted" style="font-size:12.5px;">Exclusivo Administrativo Platinum. Configura destinatarios, campos del formulario y jerarquía corporativa (Sección 5 ADM-PR-02).</div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-cfg-to">Correo destino por defecto (Rendiciones)</label>
        <input type="email" class="input" id="exp-cfg-to" value="${esc(cur.defaultRecipientEmail || '')}" maxlength="160" placeholder="rendiciones@empresa.cl" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-cfg-fin">Correo Jefa de Finanzas (Bandeja Especial)</label>
        <input type="email" class="input" id="exp-cfg-fin" value="${esc(cur.financeHeadEmail || '')}" maxlength="120" placeholder="eyubith.solano@core-tec.cl" />
        ${
          adminSuggestions.length > 0
            ? `<div class="chips-scroll" style="margin-top:6px;">
                ${adminSuggestions
                  .slice(0, 8)
                  .map(
                    (wp) =>
                      `<button type="button" class="chip" data-cfg-pick-fin="${esc(normalizeEmail(wp.email))}">${esc(
                        wp.displayName || wp.email
                      )}</button>`
                  )
                  .join('')}
              </div>`
            : ''
        }
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-cfg-acc">Correo Jefa de Contabilidad (Bandeja Especial)</label>
        <input type="email" class="input" id="exp-cfg-acc" value="${esc(cur.accountingHeadEmail || '')}" maxlength="120" placeholder="jocelyn.nunez@core-tec.cl" />
        ${
          adminSuggestions.length > 0
            ? `<div class="chips-scroll" style="margin-top:6px;">
                ${adminSuggestions
                  .slice(0, 8)
                  .map(
                    (wp) =>
                      `<button type="button" class="chip" data-cfg-pick-acc="${esc(normalizeEmail(wp.email))}">${esc(
                        wp.displayName || wp.email
                      )}</button>`
                  )
                  .join('')}
              </div>`
            : ''
        }
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-cfg-owner">Correo Jefe / Dueño (Sección 5 · aprueba a Finanzas y Enc. Operaciones)</label>
        <input type="email" class="input" id="exp-cfg-owner" value="${esc(cur.ownerHeadEmail || '')}" maxlength="120" placeholder="gerencia@core-tec.cl" />
        ${
          adminSuggestions.length > 0
            ? `<div class="chips-scroll" style="margin-top:6px;">
                ${adminSuggestions
                  .slice(0, 8)
                  .map(
                    (wp) =>
                      `<button type="button" class="chip" data-cfg-pick-owner="${esc(normalizeEmail(wp.email))}">${esc(
                        wp.displayName || wp.email
                      )}</button>`
                  )
                  .join('')}
              </div>`
            : ''
        }
      </div>
      <label class="exp-toggle-card">
        <input type="checkbox" id="exp-cfg-show-docnum" ${showDocChecked ? 'checked' : ''} />
        <span>
          Mostrar N° de boleta / documento en formulario
          <span class="muted" style="display:block;font-weight:500;font-size:11.5px;margin-top:2px;">Si se desactiva, solo se oculta del formulario; el formato PDF ADM-FO-04 conserva su columna.</span>
        </span>
      </label>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-cfg-cc">CC por defecto (opcional)</label>
        <input type="text" class="input" id="exp-cfg-cc" value="${esc(cur.defaultCcEmails || '')}" maxlength="240" placeholder="finanzas@empresa.cl" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-cfg-prefix">Prefijo del asunto</label>
        <input type="text" class="input" id="exp-cfg-prefix" value="${esc(cur.defaultSubjectPrefix || 'Rendición de Gastos')}" maxlength="100" />
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="exp-cfg-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="exp-cfg-save">Guardar</button>
      </div>
    </div>
  `;

  openModal('⚙️ Configuración de rendiciones', bodyHtml, (body, close) => {
    const finInput = body.querySelector('#exp-cfg-fin');
    const accInput = body.querySelector('#exp-cfg-acc');
    const ownerInput = body.querySelector('#exp-cfg-owner');
    body.querySelectorAll('[data-cfg-pick-fin]').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (finInput) finInput.value = btn.dataset.cfgPickFin || '';
      });
    });
    body.querySelectorAll('[data-cfg-pick-acc]').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (accInput) accInput.value = btn.dataset.cfgPickAcc || '';
      });
    });
    body.querySelectorAll('[data-cfg-pick-owner]').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (ownerInput) ownerInput.value = btn.dataset.cfgPickOwner || '';
      });
    });
    body.querySelector('#exp-cfg-cancel')?.addEventListener('click', close);
    const saveBtn = body.querySelector('#exp-cfg-save');
    saveBtn?.addEventListener('click', async () => {
      saveBtn.disabled = true;
      try {
        await updateWorkspaceExpenseSettings(
          {
            ...cur,
            defaultRecipientEmail: body.querySelector('#exp-cfg-to').value.trim(),
            defaultCcEmails: body.querySelector('#exp-cfg-cc').value.trim(),
            defaultSubjectPrefix: body.querySelector('#exp-cfg-prefix').value.trim(),
            showDocNumberInForm: !!body.querySelector('#exp-cfg-show-docnum').checked,
            financeHeadEmail: normalizeEmail(finInput?.value || ''),
            accountingHeadEmail: normalizeEmail(accInput?.value || ''),
            ownerHeadEmail: normalizeEmail(ownerInput?.value || ''),
          },
          activeProjectsOf(state)
        );
        showToast('Configuración de rendiciones y bandejas guardada');
        close();
      } catch (err) {
        saveBtn.disabled = false;
        showToast(err?.message || 'No se pudo guardar la configuración');
      }
    });
  });
}

function openWorkerReturnModal(state, auth, { onSuccessSendEmail = null } = {}) {
  if (!auth) return;
  const savedSig = state.userExpenseProfile?.signatureDataUrl || '';
  let currentSig = auth.returnWorkerSignatureDataUrl || savedSig || '';
  let receiptDataUrl = auth.returnReceiptDataUrl || '';

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="card-subtle" style="border:1px solid rgba(220,38,38,0.4);">
        <div style="font-weight:800;font-size:14px;color:var(--error);">🏦 Devolución de saldo · ${esc(auth.rendicionNumber || 'Rendición')}</div>
        <div style="font-weight:800;font-size:16px;margin-top:3px;">Monto a devolver: ${esc(formatClpCurrency(auth.settlementAmount || 0))}</div>
        <div class="muted" style="font-size:12px;margin-top:2px;">${esc(auth.projectName || 'General')} · ${esc(auth.financeComment || 'Transferir saldo restante a CORE-TEC')}</div>
        <div class="muted" style="font-size:11.5px;margin-top:4px;">Pasará directo a <strong>Contabilidad</strong> para archivo mensual con copia CC a <strong>Finanzas</strong>.</div>
      </div>

      <div>
        <label class="exp-photo-trigger-btn secondary" style="width:100%;">
          🖼️ Adjuntar comprobante bancario de devolución *
          <input type="file" accept="image/*" id="ret-proof-file" class="exp-sr-file-input" />
        </label>
        <div id="ret-proof-preview" class="muted" style="font-size:11.5px;margin-top:6px;">
          ${receiptDataUrl ? '✓ Comprobante adjunto listo' : 'Sin comprobante adjunto aún (obligatorio)'}
        </div>
      </div>

      <div>
        <div style="font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:6px;">Tu firma de respaldo (Trabajador)</div>
        <div class="exp-sig-canvas-wrap">
          <canvas id="ret-sig-canvas" width="560" height="160"></canvas>
        </div>
        <div class="exp-grid-2" style="margin-top:8px;">
          <button type="button" class="btn btn-secondary btn-sm" id="ret-sig-clear">🗑️ Limpiar</button>
          ${savedSig ? `<button type="button" class="btn btn-tonal btn-sm" id="ret-sig-saved">✍️ Usar mi firma</button>` : `<span></span>`}
        </div>
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="ret-comment">Nota / número de operación (opcional)</label>
        <input type="text" class="input" id="ret-comment" maxlength="300" placeholder="Ej. Transferencia realizada desde cuenta personal" />
      </div>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="ret-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="ret-submit">Enviar directo a Contabilidad (CC Finanzas)</button>
      </div>
    </div>
  `;

  openModal('🏦 Comprobante de Devolución · Etapa 7', bodyHtml, (body, close) => {
    const fileEl = body.querySelector('#ret-proof-file');
    const prevEl = body.querySelector('#ret-proof-preview');
    fileEl?.addEventListener('change', async () => {
      const f = fileEl.files?.[0];
      fileEl.value = '';
      if (!f) return;
      try {
        const res = await compressProofFileToDataUrl(f);
        receiptDataUrl = res.dataUrl;
        if (prevEl) {
          prevEl.innerHTML = `<div style="color:var(--primary);font-weight:700;">✓ Comprobante adjunto (${Math.round(res.sizeBytes / 1024)} KB)</div><img src="${esc(receiptDataUrl)}" alt="Comprobante devolución" style="max-height:90px;border-radius:8px;margin-top:4px;" />`;
        }
      } catch (err) {
        showToast(err?.message || 'No se pudo procesar el comprobante');
      }
    });

    const canvas = body.querySelector('#ret-sig-canvas');
    const ctx = canvas.getContext('2d');
    let hasDrawnNew = false;
    const pad = attachSignatureCanvasHandlers(canvas, {
      onStrokeStart: () => {
        hasDrawnNew = true;
      },
    });
    const drawCur = () => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      if (!currentSig) return;
      const img = new Image();
      img.onload = () => {
        ctx.clearRect(0, 0, canvas.width, canvas.height);
        const scale = Math.min(canvas.width / img.width, canvas.height / img.height);
        const dw = img.width * scale;
        const dh = img.height * scale;
        ctx.drawImage(img, (canvas.width - dw) / 2, (canvas.height - dh) / 2, dw, dh);
      };
      img.src = currentSig;
    };
    if (currentSig) drawCur();
    body.querySelector('#ret-sig-clear')?.addEventListener('click', () => {
      hasDrawnNew = false;
      currentSig = '';
      pad.clear();
    });
    body.querySelector('#ret-sig-saved')?.addEventListener('click', () => {
      pad.strokes.length = 0;
      hasDrawnNew = false;
      currentSig = savedSig;
      drawCur();
    });

    body.querySelector('#ret-cancel')?.addEventListener('click', close);
    const submitBtn = body.querySelector('#ret-submit');
    submitBtn?.addEventListener('click', async () => {
      if (!receiptDataUrl) return showToast('Debes adjuntar el comprobante bancario de devolución');
      const finalSig =
        hasDrawnNew && pad.strokes.length > 0 ? canvas.toDataURL('image/png') : currentSig;
      if (!finalSig || !finalSig.startsWith('data:image/png;base64,')) {
        return showToast('Dibuja o usa tu firma para respaldar la devolución');
      }
      const comment = body.querySelector('#ret-comment')?.value.trim() || '';
      submitBtn.disabled = true;
      try {
        await submitAuthorizationReturnProof(auth.id, {
          workerSignatureDataUrl: finalSig,
          returnReceiptDataUrl: receiptDataUrl,
          comment,
        });
        showToast('Devolución registrada · envía el paquete mensual PDF a Contabilidad (CC Finanzas)');
        close();
        if (typeof onSuccessSendEmail === 'function') {
          const updatedAuth = {
            ...auth,
            returnStatus: 'DEVOLUCION_ENVIADA',
            accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
            returnWorkerSignatureDataUrl: finalSig,
            returnReceiptDataUrl: receiptDataUrl,
            returnSubmittedAtMillis: Date.now(),
            returnComment: comment,
          };
          await onSuccessSendEmail(updatedAuth);
        }
      } catch (err) {
        submitBtn.disabled = false;
        showToast(err?.message || 'No se pudo enviar la devolución');
      }
    });
  });
}

async function resolvePhotosForAuthorization(state, auth) {
  if (!auth?.reportId) return [];
  const inMem = state.expenseReceiptPhotosByReport?.[auth.reportId];
  if (Array.isArray(inMem) && inMem.length > 0) {
    return inMem.map(materializeStoredPhoto).filter(Boolean);
  }
  const fromIdb = await idbReadReportPhotos(auth.reportId);
  if (Array.isArray(fromIdb) && fromIdb.length > 0) {
    return fromIdb.map(materializeStoredPhoto).filter(Boolean);
  }
  try {
    const cloud = await loadExpenseReceiptPhotosForReport(auth.reportId);
    return cloud.map(materializeStoredPhoto).filter(Boolean);
  } catch {
    return [];
  }
}

async function openSendArchiveRendicionModal(state, setState, auth, { mode = 'accounting_archive' } = {}) {
  if (!auth) return;
  const isWorkerReturn = mode === 'worker_return';
  const settings = normalizeWorkspaceExpenseSettings(state.workspaceExpenseSettings);
  const linkedRep = (state.expenseReports || []).find((r) => r.id === auth.reportId) || null;
  const photos = await resolvePhotosForAuthorization(state, auth);
  const repObj = {
    ...(linkedRep || {}),
    id: auth.reportId || linkedRep?.id || '',
    userId: auth.requesterUid || linkedRep?.userId || '',
    userEmail: auth.requesterEmail || linkedRep?.userEmail || '',
    workerName: linkedRep?.workerName || auth.requesterName || auth.requesterEmail,
    workerRut: linkedRep?.workerRut || '',
    workerRole: linkedRep?.workerRole || auth.requesterRole || '',
    projectName: auth.projectName || linkedRep?.projectName || '',
    periodFrom: auth.periodFrom || linkedRep?.periodFrom || '',
    periodTo: auth.periodTo || linkedRep?.periodTo || '',
    submissionDate: auth.submissionDate || linkedRep?.submissionDate || '',
    advanceAmount: auth.advanceAmountSnapshot ?? linkedRep?.advanceAmount ?? 0,
    rendicionNumber: auth.rendicionNumber || linkedRep?.rendicionNumber || '',
    items: (linkedRep?.items?.length ? linkedRep.items : auth.items) || [],
  };

  const workerSig = linkedRep?.includeSignature ? state.userExpenseProfile?.signatureDataUrl || '' : '';
  const basePdfBundles = await buildAuthPdfPackage(auth, {
    workerSig,
    reportOverride: repObj,
    photos,
  });
  const pdfBundles = await buildMonthlyArchivePdfPackage({
    primaryReport: repObj,
    primaryAuth: auth,
    primaryPdfFiles: basePdfBundles,
    allAuthorizations: state.expenseAuthorizations || [],
    allAdvances: state.expenseAdvances || [],
    photosByReportId: state.expenseReceiptPhotosByReport || {},
    loadPhotosForReport: (reportId) => resolvePhotosForAuthorization(state, { reportId }),
    signatureDataUrl: workerSig,
  });
  const totalBytes = pdfBundles.reduce((acc, p) => acc + (Number(p?.sizeBytes || p?.blob?.size) || 0), 0);
  const totalMbLabel = `${(totalBytes / (1024 * 1024)).toFixed(2)} MB`;
  const initTo = settings.accountingHeadEmail || auth.accountingHeadEmail || settings.defaultRecipientEmail || '';
  const ccSet = new Set(
    [
      isWorkerReturn ? settings.financeHeadEmail || auth.financeHeadEmail || '' : '',
      settings.defaultCcEmails,
      auth.requesterEmail,
    ]
      .flatMap((v) => String(v || '').split(/[;,]/))
      .map((e) => normalizeEmail(e))
      .filter((e) => e && e.includes('@') && e !== normalizeEmail(initTo))
  );
  const initCc = Array.from(ccSet).join(', ');
  const initSubj = buildExpenseReportEmailSubject(
    repObj,
    isWorkerReturn ? 'Devolución Completada → Archivo Contable' : 'Archivo Mensual Contabilidad',
    auth.rendicionNumber || 'ADM-PR-02'
  );
  const initBody = buildExpenseReportEmailBody(repObj);

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="exp-ios-share-banner">
        <div style="font-weight:800;font-size:13px;">📄 Paquete mensual completo (${pdfBundles.length} PDFs · ${esc(totalMbLabel)})</div>
        <div style="font-size:11.5px;margin-top:3px;">${pdfBundles.map((b) => esc(b.fileName)).join(' · ')}</div>
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="arch-mail-to">Para (Contabilidad · Etapa 8)</label>
        <input type="email" class="input" id="arch-mail-to" value="${esc(initTo)}" placeholder="jocelyn.nunez@core-tec.cl" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="arch-mail-cc">${isWorkerReturn ? 'CC (Finanzas y copia trabajador)' : 'CC'}</label>
        <input type="text" class="input" id="arch-mail-cc" value="${esc(initCc)}" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="arch-mail-subj">Asunto</label>
        <input type="text" class="input" id="arch-mail-subj" value="${esc(initSubj)}" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="arch-mail-body">Detalle</label>
        <textarea class="textarea" id="arch-mail-body" rows="3">${esc(initBody)}</textarea>
      </div>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="arch-mail-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="arch-mail-send">✉️ Enviar PDFs mensuales a Contabilidad</button>
      </div>
    </div>
  `;

  openModal(
    isWorkerReturn ? '✉️ Enviar devolución y archivo mensual PDF' : '✉️ Enviar paquete mensual PDF a Contabilidad',
    bodyHtml,
    (body, close) => {
      body.querySelector('#arch-mail-cancel')?.addEventListener('click', close);
      const sendBtn = body.querySelector('#arch-mail-send');
      sendBtn?.addEventListener('click', async () => {
        const to = body.querySelector('#arch-mail-to')?.value.trim() || '';
        const cc = body.querySelector('#arch-mail-cc')?.value.trim() || '';
        const subject = body.querySelector('#arch-mail-subj')?.value.trim() || '';
        const msgBody = body.querySelector('#arch-mail-body')?.value.trim() || '';
        if (!to || !to.includes('@')) return showToast('Ingresa un correo válido para Contabilidad');
        const totals = computeExpenseReportTotals(repObj);
        sendBtn.disabled = true;
        try {
          const dispatchId = generateUniqueDispatchId('RENDICION');
          await enqueueDispatchItem({
            idRendicion: dispatchId,
            docType: 'RENDICION',
            rendicionStage: isWorkerReturn ? 'worker_return' : 'accounting_archive',
            sourceRecordId: auth.reportId || auth.id,
            requesterUid: state.userUid || '',
            nombreTrabajador: repObj.workerName,
            correoTrabajador: normalizeEmail(state.userEmail),
            proyecto: repObj.projectName || 'General',
            correoDestino: to,
            ccEmails: cc,
            asunto: subject,
            resumen: {
              rendicionNumber: auth.rendicionNumber || '',
              workerRut: repObj.workerRut || '',
              workerRole: repObj.workerRole || '',
              periodFrom: repObj.periodFrom || '',
              periodTo: repObj.periodTo || '',
              submissionDate: repObj.submissionDate || '',
              advanceAmount: totals.advanceAmount,
              totalAmount: totals.totalAmount,
              differenceAmount: totals.differenceAmount,
              differenceLabel: totals.differenceLabel,
              itemCount: totals.itemCount,
              items: (repObj.items || []).slice(0, 60),
              customMessage: msgBody,
              message: msgBody,
            },
            pdfs: pdfBundles.map((b) => ({ fileName: b.fileName, blob: b.blob })),
            fotos: [],
          });
          setState({ outboxDispatches: await idbGetAllOutboxItems() });
          close();
          if (!isDeviceOnline()) {
            showToast(OFFLINE_SAVED_NOTICE);
          } else {
            showToast(`Enviando paquete mensual PDF ${dispatchId} a Contabilidad…`);
            window.dispatchEvent(new CustomEvent('avance:process-email-outbox'));
          }
        } catch (err) {
          sendBtn.disabled = false;
          showToast(err?.message || 'No se pudo enviar el paquete PDF');
        }
      });
    }
  );
}

async function persistDraftWithProfile(state, setState, report, { silent = false } = {}) {
  const prevPhotoKey = activePhotoKeyFor(state, report);
  const wasNew = !report.id;
  const prof = state.userExpenseProfile || {};
  if (
    report.workerName !== (prof.workerName || '') ||
    report.workerRut !== (prof.workerRut || '') ||
    report.workerRole !== (prof.workerRole || '')
  ) {
    try {
      await saveUserExpenseProfile({
        workerName: report.workerName,
        workerRut: report.workerRut,
        workerRole: report.workerRole,
        signatureDataUrl: prof.signatureDataUrl || '',
      });
    } catch {}
  }
  const savedId = await saveExpenseReport(report);
  const updated = normalizeExpenseReport({ ...report, id: savedId }, savedId);
  const nextPatch = { editingExpenseReport: updated };
  if (wasNew && savedId && prevPhotoKey !== savedId) {
    const existingMem = state.expenseReceiptPhotosByReport?.[prevPhotoKey];
    const draftPhotos =
      Array.isArray(existingMem) && existingMem.length > 0
        ? existingMem
        : await idbReadReportPhotos(prevPhotoKey);
    if (Array.isArray(draftPhotos) && draftPhotos.length > 0) {
      const materialized = draftPhotos.map(materializeStoredPhoto).filter(Boolean);
      const nextMap = { ...(state.expenseReceiptPhotosByReport || {}) };
      nextMap[savedId] = [...(nextMap[savedId] || []), ...materialized];
      delete nextMap[prevPhotoKey];
      nextPatch.expenseReceiptPhotosByReport = nextMap;
      await idbWriteReportPhotos(prevPhotoKey, []);
      await idbWriteReportPhotos(savedId, nextMap[savedId]);
      for (const ph of materialized) {
        if (ph.imageBase64) {
          saveExpenseReceiptPhotoToCloud(savedId, ph, ph.imageBase64).catch(() => {});
        }
      }
    }
  } else if (savedId) {
    const currentPhotos = state.expenseReceiptPhotosByReport?.[savedId] || [];
    for (const ph of currentPhotos) {
      if (ph.imageBase64) {
        saveExpenseReceiptPhotoToCloud(savedId, ph, ph.imageBase64).catch(() => {});
      }
    }
  }
  setState(nextPatch);
  if (!silent) showToast('Rendición guardada');
  return updated;
}

async function openDirectSendRendicionModal(state, setState, report) {
  const settings = state.workspaceExpenseSettings || {};
  const sigUrl = report.includeSignature ? state.userExpenseProfile?.signatureDataUrl || '' : '';
  const effectiveAuth = resolveEffectiveAuthorizationForReport(report, state.expenseAuthorizations || []);
  const photos = getReportPhotos(state, report).map(materializeStoredPhoto).filter(Boolean);
  if ((report.items || []).length === 0) {
    return showToast('Agrega al menos un gasto antes de enviar.');
  }
  if ((report.items || []).some((it) => isExpenseItemFutureMonth(it.date, report.periodFrom, report.periodTo))) {
    return showToast('No puedes incluir boletas de un mes posterior al mes rendido.');
  }
  if (photos.length < (report.items || []).length) {
    return showToast(`Debes adjuntar 1 imagen por cada ítem (${photos.length}/${report.items.length}) antes de enviar.`);
  }

  const effectiveRendicionNumber = String(
    effectiveAuth?.rendicionNumber || report.rendicionNumber || ''
  ).trim();
  const reportWithNumber = effectiveRendicionNumber
    ? { ...report, rendicionNumber: effectiveRendicionNumber }
    : report;

  const basePdfBundles = await buildRendicionPdfPackage({
    report: reportWithNumber,
    authorization: effectiveAuth,
    photos,
    signatureDataUrl: sigUrl,
    supervisorSignatureDataUrl: effectiveAuth?.approverSignatureDataUrl || '',
    accountingSignatureDataUrl: effectiveAuth?.accountingSignatureDataUrl || '',
    financeSignatureDataUrl: '',
  });
  const canonicalStage =
    effectiveAuth?.returnStatus === 'DEVOLUCION_ENVIADA'
      ? 'worker_return'
      : effectiveAuth?.accountingArchiveStatus === 'PENDIENTE_ARCHIVO' ||
          effectiveAuth?.accountingArchiveStatus === 'ARCHIVADA_CERRADA' ||
          effectiveAuth?.financeStatus === 'APROBADA_FINANZAS'
        ? 'accounting_archive'
        : isAccountingConformingStatus(effectiveAuth?.accountingStatus)
          ? 'finance_review'
          : effectiveAuth?.status === 'APROBADA'
            ? 'accounting_conform'
            : 'supervisor_vb';
  const pdfBundles =
    canonicalStage === 'accounting_archive' || canonicalStage === 'worker_return'
      ? await buildMonthlyArchivePdfPackage({
          primaryReport: reportWithNumber,
          primaryAuth: effectiveAuth,
          primaryPdfFiles: basePdfBundles,
          allAuthorizations: state.expenseAuthorizations || [],
          allAdvances: state.expenseAdvances || [],
          photosByReportId: state.expenseReceiptPhotosByReport || {},
          loadPhotosForReport: (reportId) => resolvePhotosForAuthorization(state, { reportId }),
          signatureDataUrl: sigUrl,
        })
      : basePdfBundles;
  const totals = computeExpenseReportTotals(reportWithNumber);
  const totalBytes = pdfBundles.reduce((acc, p) => acc + (Number(p?.sizeBytes || p?.blob?.size) || 0), 0);
  const totalMbLabel = `${(totalBytes / (1024 * 1024)).toFixed(2)} MB`;

  const initTo = settings.defaultRecipientEmail || report.sentToEmail || '';
  const initCc = settings.defaultCcEmails || '';
  const initSubj = buildExpenseReportEmailSubject(reportWithNumber, settings.defaultSubjectPrefix);
  const initBody = buildExpenseReportEmailBody(reportWithNumber);
  const workerEmail = normalizeEmail(state.userEmail);

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="exp-ios-share-banner">
        <div style="font-weight:800;font-size:13px;">📄 ${pdfBundles.map((b) => esc(b.fileName)).join(' + ')} (${esc(totalMbLabel)})</div>
        <div style="font-size:12px;margin-top:2px;">${totals.itemCount} doc(s) · ${esc(formatClpCurrency(totals.totalAmount))} · ${
          sigUrl ? 'Con firma' : 'Sin firma'
        }</div>
        <div style="font-size:11.5px;opacity:0.92;margin-top:4px;">
          Envío 100% en PDF sin salir de la app · Copia CC a <strong>${esc(workerEmail)}</strong>. Si estás sin señal, saldrá apenas vuelva internet.
        </div>
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-to">Para (Destino)</label>
        <input type="email" class="input" id="exp-mail-to" value="${esc(initTo)}" placeholder="finanzas@empresa.cl" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-cc">CC adicional (opcional)</label>
        <input type="text" class="input" id="exp-mail-cc" value="${esc(initCc)}" placeholder="supervisor@empresa.cl" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-subject">Asunto</label>
        <input type="text" class="input" id="exp-mail-subject" value="${esc(initSubj)}" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-body">Observación / Detalle</label>
        <textarea class="textarea" id="exp-mail-body" rows="3">${esc(initBody)}</textarea>
      </div>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="exp-mail-close">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="exp-mail-send-direct">✉️ Enviar rendición PDF</button>
      </div>
    </div>
  `;

  openModal('✉️ Enviar rendición PDF ADM-FO-04', bodyHtml, (body, close) => {
    body.querySelector('#exp-mail-close')?.addEventListener('click', close);
    const sendBtn = body.querySelector('#exp-mail-send-direct');
    sendBtn?.addEventListener('click', async () => {
      const to = body.querySelector('#exp-mail-to').value.trim();
      const cc = body.querySelector('#exp-mail-cc').value.trim();
      const subject = body.querySelector('#exp-mail-subject').value.trim();
      const msgBody = body.querySelector('#exp-mail-body').value.trim();
      if (!to || !to.includes('@')) {
        return showToast('Ingresa un correo destino válido');
      }
      sendBtn.disabled = true;
      try {
        const savedReport = await persistDraftWithProfile(
          state,
          setState,
          { ...report, sentToEmail: to },
          { silent: true }
        );
        const dispatchId = generateUniqueDispatchId('RENDICION');
        await enqueueDispatchItem({
          idRendicion: dispatchId,
          docType: 'RENDICION',
          rendicionStage: canonicalStage,
          sourceRecordId: savedReport.id,
          requesterUid: state.userUid || '',
          nombreTrabajador: savedReport.workerName || state.userDisplayName || workerEmail,
          correoTrabajador: workerEmail,
          proyecto: savedReport.projectName || 'General',
          correoDestino: to,
          ccEmails: cc,
          asunto: subject,
          resumen: {
            rendicionNumber: effectiveRendicionNumber,
            workerRut: savedReport.workerRut || '',
            workerRole: savedReport.workerRole || '',
            periodFrom: savedReport.periodFrom || '',
            periodTo: savedReport.periodTo || '',
            submissionDate: savedReport.submissionDate || '',
            advanceAmount: totals.advanceAmount,
            totalAmount: totals.totalAmount,
            differenceAmount: totals.differenceAmount,
            differenceLabel: totals.differenceLabel,
            itemCount: totals.itemCount,
            items: (savedReport.items || []).slice(0, 60),
            customMessage: msgBody,
            message: msgBody,
          },
          pdfs: pdfBundles.map((b) => ({ fileName: b.fileName, blob: b.blob })),
          fotos: [],
        });
        const items = await idbGetAllOutboxItems();
        setState({ outboxDispatches: items });
        close();
        if (!isDeviceOnline()) {
          showToast(OFFLINE_SAVED_NOTICE);
        } else {
          showToast(`Enviando rendición PDF ${dispatchId} en segundo plano…`);
          if (typeof window !== 'undefined') {
            window.dispatchEvent(new CustomEvent('avance:process-email-outbox'));
          }
        }
      } catch (err) {
        sendBtn.disabled = false;
        showToast(err?.message || 'No se pudo preparar el envío de la rendición');
      }
    });
  });
}

export function bindExpenseReportsEvents(root, state, setState) {
  // Hydrate persistent photos & initialize $0 wallet safely without blocking render
  queueMicrotask(() => {
    if (state.userUid && state.userEmail && initializedWalletUid !== state.userUid) {
      initializedWalletUid = state.userUid;
      ensureZeroExpenseWalletInitialized(state.userUid, state.userEmail).catch(() => {});
    }
    const activeRep = state.editingExpenseReport;
    if (activeRep?.id) {
      if (!(activeRep.id in (state.expenseReceiptPhotosByReport || {}))) {
        syncReportPhotosFromStorageAndCloud(state, setState, activeRep.id, { isCloudReport: true });
      }
    } else if (!activeRep) {
      for (const rep of (state.expenseReports || []).slice(0, 15)) {
        if (rep?.id && !(rep.id in (state.expenseReceiptPhotosByReport || {}))) {
          syncReportPhotosFromStorageAndCloud(state, setState, rep.id, { isCloudReport: true });
        }
      }
    }
  });

  root.querySelectorAll('[data-exp-subtab]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const sub = btn.dataset.expSubtab || 'wallet';
      setState({ expenseSubTab: sub });
    });
  });

  if (state.capabilities?.isPlatinumEffective) {
    bindExpenseDemoEvents(root, state, setState);
  }

  root.querySelectorAll('[data-dispatch-retry]').forEach((btn) => {
    btn.addEventListener('click', () => {
      if (!isDeviceOnline()) {
        showToast(OFFLINE_SAVED_NOTICE);
        return;
      }
      showToast('Reintentando envío en segundo plano…');
      if (typeof window !== 'undefined') {
        window.dispatchEvent(new CustomEvent('avance:process-email-outbox'));
      }
    });
  });

  root.querySelectorAll('[data-adv-action]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const act = btn.dataset.advAction;
      const advId = btn.dataset.advId || '';
      const adv = (state.expenseAdvances || []).find((a) => a.id === advId) || null;
      if (act === 'open-new-advance') {
        openAdvanceRequestModal(state, setState, null);
      } else if (act === 'resubmit-advance' && adv) {
        openAdvanceRequestModal(state, setState, adv);
      } else if (act === 'open-wallet-ledger') {
        openWalletLedgerModal(state.expenseWallet, state.expenseWalletTransactions || []);
      } else if (act === 'ack-rejection' && advId) {
        try {
          await acknowledgeAdvanceRejection(advId);
          showToast('Notificación marcada como leída');
        } catch (err) {
          showToast(err?.message || 'No se pudo marcar como leída');
        }
      } else if (act === 'review-sup-advance' && adv) {
        openAdvanceReviewModal('supervisor', state, adv, setState);
      } else if (act === 'send-to-finance' && adv) {
        openDirectSendAdvanceModal('finance', state, setState, adv);
      } else if (act === 'review-fin-advance' && adv) {
        openAdvanceReviewModal('finance', state, adv, setState);
      } else if (act === 'send-to-accounting' && adv) {
        openDirectSendAdvanceModal('accounting', state, setState, adv);
      } else if (act === 'review-acc-advance' && adv) {
        openAdvanceReviewModal('accounting', state, adv, setState);
      } else if (act === 'export-advance-pdf' && adv) {
        await exportAdvancePdfBundle(adv);
        showToast('PDF ADM-FO-06 de anticipo generado');
      }
    });
  });

  root.querySelectorAll('[data-exp-field]').forEach((el) => {
    const field = el.dataset.expField;
    const eventName =
      el.type === 'checkbox' || el.type === 'date' || el.type === 'month' ? 'change' : 'input';
    el.addEventListener(eventName, () => {
      const cur = state.editingExpenseReport;
      if (!cur) return;
      if (field === 'periodMonth') {
        const bounds = normalizeExpenseMonthPeriod(el.value);
        cur.periodFrom = bounds.periodFrom;
        cur.periodTo = bounds.periodTo;
        setState({ editingExpenseReport: normalizeExpenseReport(cur, cur.id) });
        return;
      }
      let val;
      if (el.type === 'checkbox') {
        val = el.checked;
      } else if (field === 'advanceAmount') {
        val = parseClpAmount(el.value);
      } else {
        val = el.value;
      }
      cur[field] = val;
      if (field === 'advanceAmount') {
        // Update Hero KPI DOM in-place so typing never triggers re-render or dismisses mobile keyboard!
        const totals = computeExpenseReportTotals(cur);
        const advEl = root.querySelector('[data-exp-hero-advance]');
        const diffLblEl = root.querySelector('[data-exp-hero-diff-label]');
        const diffValEl = root.querySelector('[data-exp-hero-diff-val]');
        if (advEl) advEl.textContent = formatClpCurrency(totals.advanceAmount);
        if (diffLblEl) diffLblEl.textContent = totals.differenceLabel;
        if (diffValEl) diffValEl.textContent = formatClpCurrency(Math.abs(totals.differenceAmount));
      } else if (field === 'includeSignature') {
        setState({ editingExpenseReport: normalizeExpenseReport(cur, cur.id) });
      }
    });
  });

  root.querySelectorAll('[data-exp-photo-input]').forEach((inputEl) => {
    inputEl.addEventListener('change', async () => {
      const file = inputEl.files?.[0];
      inputEl.value = '';
      const cur = state.editingExpenseReport;
      if (!file || !cur) return;
      const itemNum = Math.max(1, Number(inputEl.dataset.photoNum) || 1);
      try {
        const stamped = await stampReceiptPhotoCornerBadge(
          file,
          itemNum,
          cur.projectName || cur.workerName || ''
        );
        const key = activePhotoKeyFor(state, cur);
        const existing = state.expenseReceiptPhotosByReport?.[key] || [];
        const updated = [...existing, stamped];
        const nextNum = Math.min(Math.max(cur.items.length + 1, itemNum + 1), itemNum + 1);
        await idbWriteReportPhotos(key, updated);
        if (cur.id && stamped.imageBase64) {
          saveExpenseReceiptPhotoToCloud(cur.id, stamped, stamped.imageBase64).catch(() => {});
        }
        setState({
          expenseReceiptPhotosByReport: {
            ...(state.expenseReceiptPhotosByReport || {}),
            [key]: updated,
          },
          expenseSelectedPhotoItemNumber: nextNum,
        });
        showToast(
          `Foto #${stamped.itemNumber} numerada y guardada en la rendición`
        );
      } catch (err) {
        showToast(err?.message || 'No se pudo procesar la foto');
      }
    });
  });

  root.querySelectorAll('[data-exp-action]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const action = btn.dataset.expAction;
      if (action === 'close-view') {
        setState({ showExpenseReportsView: false, editingExpenseReport: null });
      } else if (action === 'back-to-list') {
        setState({ editingExpenseReport: null });
      } else if (action === 'new-report') {
        setState({
          editingExpenseReport: makeFreshDraft(state),
          expenseDraftPhotoSessionId: `draft_${Date.now().toString(36)}`,
          expenseSelectedPhotoItemNumber: 1,
          expenseSelectedSuperiorEmail: '',
        });
      } else if (action === 'open-report') {
        const id = btn.dataset.reportId;
        const found = (state.expenseReports || []).find((r) => r.id === id);
        if (found) {
          const photos = state.expenseReceiptPhotosByReport?.[found.id] || [];
          setState({
            editingExpenseReport: normalizeExpenseReport(found, found.id),
            expenseSelectedSuperiorEmail: found.approverEmail || '',
            expenseSelectedPhotoItemNumber: Math.max(1, photos.length + 1),
          });
          syncReportPhotosFromStorageAndCloud(state, setState, found.id, { isCloudReport: true, force: true });
        }
      } else if (action === 'review-auth') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) openAuthorizationReviewModal(state, found);
      } else if (action === 'review-acc-rendicion') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) openAccountingRendicionReviewModal(state, found);
      } else if (action === 'review-fin-rendicion') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) {
          openFinanceRendicionReviewModal(state, setState, found, {
            onSuccessSendEmail: (updatedAuth) => openSendArchiveRendicionModal(state, setState, updatedAuth),
          });
        }
      } else if (action === 'submit-worker-return') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) {
          openWorkerReturnModal(state, found, {
            onSuccessSendEmail: (updatedAuth) =>
              openSendArchiveRendicionModal(state, setState, updatedAuth, { mode: 'worker_return' }),
          });
        }
      } else if (action === 'send-rendicion-archive-email') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) await openSendArchiveRendicionModal(state, setState, found);
      } else if (action === 'archive-acc-rendicion') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) {
          openAccountingArchiveModal(state, found, {
            onDownloadPdfs: async (authObj) => {
              const photos = await resolvePhotosForAuthorization(state, authObj);
              const linkedRep = (state.expenseReports || []).find((r) => r.id === authObj.reportId) || null;
              const bundles = await buildAuthPdfPackage(authObj, { reportOverride: linkedRep, photos });
              await shareOrDownloadPdfBundles(bundles);
            },
          });
        }
      } else if (action === 'download-auth-pdfs') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) {
          const photos = await resolvePhotosForAuthorization(state, found);
          const linkedRep = (state.expenseReports || []).find((r) => r.id === found.reportId) || null;
          const bundles = await buildAuthPdfPackage(found, { reportOverride: linkedRep, photos });
          await shareOrDownloadPdfBundles(bundles);
          showToast(`${bundles.length} PDF(s) generados`);
        }
      } else if (action === 'delete-report') {
        const id = btn.dataset.reportId;
        const target = (state.expenseReports || []).find((r) => r.id === id);
        if (!id) return;
        const label = target?.projectName || target?.workerName || 'esta rendición';
        openOverlayAlert({
          title: 'Eliminar rendición',
          message: `¿Seguro que deseas eliminar "${label}"? Esta acción no se puede deshacer.`,
          confirmLabel: 'Eliminar',
          cancelLabel: 'Cancelar',
          onConfirm: async ({ closeAlert, setBusy }) => {
            setBusy(true, 'Eliminando…');
            try {
              await deleteExpenseReport(id);
              await idbWriteReportPhotos(id, []);
              const nextMap = { ...(state.expenseReceiptPhotosByReport || {}) };
              delete nextMap[id];
              setState({ expenseReceiptPhotosByReport: nextMap });
              showToast('Rendición eliminada');
              closeAlert();
            } catch (err) {
              setBusy(false, 'Eliminar');
              showToast(err?.message || 'No se pudo eliminar');
            }
          },
        });
      } else if (action === 'open-signature') {
        openSignaturePadModal(state, setState);
      } else if (action === 'clear-signature') {
        try {
          const prof = state.userExpenseProfile || {};
          const ed = state.editingExpenseReport || null;
          await saveUserExpenseProfile({
            workerName: ed?.workerName || prof.workerName || '',
            workerRut: ed?.workerRut || prof.workerRut || '',
            workerRole: ed?.workerRole || prof.workerRole || '',
            signatureDataUrl: '',
          });
          if (ed) setState({ editingExpenseReport: { ...ed, includeSignature: false } });
          showToast('Firma eliminada');
        } catch (err) {
          showToast(err?.message || 'No se pudo quitar la firma');
        }
      } else if (action === 'open-platinum-settings') {
        if (!state.capabilities?.isPlatinumEffective) {
          return showToast('Solo Administrativo Platinum puede configurar estas opciones');
        }
        openPlatinumSettingsModal(state);
      } else if (action === 'pick-project') {
        const cur = state.editingExpenseReport;
        if (!cur) return;
        setState({
          editingExpenseReport: normalizeExpenseReport(
            {
              ...cur,
              projectId: btn.dataset.projectId || '',
              projectName: btn.dataset.projectName || '',
            },
            cur.id
          ),
        });
      } else if (action === 'select-superior') {
        setState({ expenseSelectedSuperiorEmail: normalizeEmail(btn.dataset.supEmail || '') });
      } else if (action === 'request-authorization') {
        const cur = state.editingExpenseReport;
        const supEmail = normalizeEmail(btn.dataset.supEmail || '');
        if (!cur || !supEmail) return;
        const photos = getReportPhotos(state, cur);
        if ((cur.items || []).length === 0) {
          return showToast('Agrega al menos un gasto antes de solicitar autorización');
        }
        if ((cur.items || []).some((it) => isExpenseItemFutureMonth(it.date, cur.periodFrom, cur.periodTo))) {
          return showToast('No puedes incluir boletas de un mes posterior al mes rendido.');
        }
        if (photos.length < (cur.items || []).length) {
          return showToast(`Debes adjuntar 1 imagen de respaldo por cada ítem (${photos.length}/${cur.items.length})`);
        }
        const activeProjects = activeProjectsOf(state);
        const selProj =
          activeProjects.find((p) => p.id === cur.projectId) ||
          activeProjects.find((p) => p.name.toLowerCase() === String(cur.projectName || '').toLowerCase()) ||
          null;
        const res = resolveExpenseSuperiorCandidates({
          currentUserEmail: state.userEmail,
          currentUserUid: state.userUid,
          effectiveRole: state.capabilities?.activePreview?.simulatedRole || null,
          effectiveAdminTier: state.capabilities?.effectiveAdminTier || null,
          isBodegueroEffective: !!state.capabilities?.isBodegueroEffective,
          selectedProject: selProj,
          allProjects: activeProjects,
          workerProfiles: state.workerProfiles || [],
          workspaceAdminsConfig: state.workspaceAdmins || null,
          expenseSettings: state.workspaceExpenseSettings || null,
        });
        const cand = res.candidates.find((c) => normalizeEmail(c.email) === supEmail);
        if (!cand) return showToast('Superior no válido o no disponible');
        try {
          const saved = await persistDraftWithProfile(state, setState, cur, { silent: true });
          const savedPhotos = getReportPhotos(state, saved);
          const created = await sendExpenseAuthorizationRequest(saved, {
            approverEmail: cand.email,
            approverName: cand.displayName,
            approverRole: cand.roleLabel,
            photoCount: savedPhotos.length,
          });
          setState({
            editingExpenseReport: normalizeExpenseReport(
              {
                ...saved,
                authorizationId: created.id,
                approverEmail: created.approverEmail,
                rendicionNumber: created.rendicionNumber || saved.rendicionNumber || '',
              },
              saved.id
            ),
          });
          showToast(`Solicitud ${created.rendicionNumber || ''} enviada a ${cand.displayName}`);
        } catch (err) {
          showToast(err?.message || 'No se pudo enviar la solicitud');
        }
      } else if (action === 'select-photo-num') {
        const num = Math.max(1, Number(btn.dataset.photoNum) || 1);
        setState({ expenseSelectedPhotoItemNumber: num });
      } else if (action === 'save-photo') {
        const cur = state.editingExpenseReport;
        const photoId = btn.dataset.photoId;
        if (!cur || !photoId) return;
        const key = activePhotoKeyFor(state, cur);
        const rawPh = (state.expenseReceiptPhotosByReport?.[key] || []).find((p) => p.id === photoId);
        const ph = materializeStoredPhoto(rawPh);
        if (!ph?.file) return;
        // Synchronous user-gesture call so iOS Share Sheet ("Guardar imagen" -> Apple Fotos) works cleanly
        if (isIosDevice() && canShareFilesWithNavigator([ph.file])) {
          try {
            await navigator.share({
              files: [ph.file],
              title: ph.fileName,
            });
            return;
          } catch (err) {
            if (err?.name === 'AbortError') return;
          }
        }
        triggerFileDownload(ph.file, ph.fileName);
        showToast(`Foto #${ph.itemNumber} descargada`);
      } else if (action === 'delete-photo') {
        const cur = state.editingExpenseReport;
        const photoId = btn.dataset.photoId;
        if (!cur || !photoId) return;
        const key = activePhotoKeyFor(state, cur);
        const existing = state.expenseReceiptPhotosByReport?.[key] || [];
        const remaining = existing.filter((p) => p.id !== photoId);
        await idbWriteReportPhotos(key, remaining);
        if (cur.id) {
          deleteExpenseReceiptPhotoFromCloud(cur.id, photoId).catch(() => {});
        }
        setState({
          expenseReceiptPhotosByReport: {
            ...(state.expenseReceiptPhotosByReport || {}),
            [key]: remaining,
          },
        });
      } else if (action === 'add-item') {
        openExpenseItemModal(state, setState, null);
      } else if (action === 'edit-item') {
        const itemId = btn.dataset.itemId;
        const found = (state.editingExpenseReport?.items || []).find((it) => it.id === itemId);
        if (found) openExpenseItemModal(state, setState, found);
      } else if (action === 'delete-item') {
        const cur = state.editingExpenseReport;
        const itemId = btn.dataset.itemId;
        if (!cur || !itemId) return;
        setState({
          editingExpenseReport: normalizeExpenseReport(
            { ...cur, items: cur.items.filter((it) => it.id !== itemId) },
            cur.id
          ),
        });
      } else if (action === 'save-draft') {
        const cur = state.editingExpenseReport;
        if (!cur) return;
        try {
          await persistDraftWithProfile(state, setState, cur);
        } catch (err) {
          showToast(err?.message || 'No se pudo guardar');
        }
      } else if (action === 'export-pdf') {
        const cur = state.editingExpenseReport;
        if (!cur) return;
        const sigUrl = cur.includeSignature ? state.userExpenseProfile?.signatureDataUrl || '' : '';
        const effectiveAuth = resolveEffectiveAuthorizationForReport(cur, state.expenseAuthorizations || []);
        const photos = getReportPhotos(state, cur).map(materializeStoredPhoto).filter(Boolean);
        const bundles = await buildRendicionPdfPackage({
          report: cur,
          authorization: effectiveAuth,
          photos,
          signatureDataUrl: sigUrl,
          supervisorSignatureDataUrl: effectiveAuth?.approverSignatureDataUrl || '',
          accountingSignatureDataUrl: effectiveAuth?.accountingSignatureDataUrl || '',
          financeSignatureDataUrl: '',
        });
        await shareOrDownloadPdfBundles(bundles);
        showToast(`${bundles.length} PDF(s) oficiales generados`);
        persistDraftWithProfile(state, setState, cur, { silent: true }).catch(() => {});
      } else if (action === 'send-email') {
        const cur = state.editingExpenseReport;
        if (!cur) return;
        const snapshot = normalizeExpenseReport(cur, cur.id);
        await openDirectSendRendicionModal(state, setState, snapshot);
      }
    });
  });
}
