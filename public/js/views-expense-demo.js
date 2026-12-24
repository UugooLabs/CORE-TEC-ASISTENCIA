import {
  EXPENSE_CATEGORIES,
  EXPENSE_DOCUMENT_TYPES,
  EXPENSE_MONTH_CLASSIFICATION,
  classifyExpenseItemMonth,
  computeWalletApplication,
  currentTodayDateKey,
  formatClpCurrency,
  formatExpensePeriodMonthLabel,
  normalizeEmail,
  normalizeExpenseMonthPeriod,
  normalizeExpenseReportItem,
} from './models.js';
import {
  accountingApproveAndCreditDemoAdvance,
  accountingApproveDemoReport,
  accountingArchiveAndCloseDemoReport,
  buildDefaultDemoExpenseItems,
  buildSampleReceiptPhotoJpeg,
  buildSampleSignatureDataUrl,
  buildSampleTransferReceiptDataUrl,
  clearDemoSandboxState,
  computeCurrentDemoStep,
  createDemoAdvance,
  financeApproveAndDebitDemoReport,
  financeApproveDemoAdvance,
  generateDemoDispatchId,
  jumpToDemoStep,
  loadDemoSandboxState,
  markDemoAdvanceSentToAccounting,
  markDemoAdvanceSentToFinance,
  markDemoReportSentToAccounting,
  markDemoReportSentToArchive,
  markDemoReportSentToFinance,
  recordDemoDispatchLog,
  rejectDemoAdvanceAtStage,
  rejectDemoReportAtStage,
  rewindDemoAdvanceStep,
  rewindDemoReportStep,
  saveDemoSandboxState,
  startNewDemoReportKeepingWallet,
  submitDemoReportForApproval,
  submitDemoReturnProof,
  supervisorApproveDemoAdvance,
  supervisorApproveDemoReport,
  upsertDemoReport,
} from './expense-demo.js';
import {
  buildAnticipoFirmasPdfBlob,
  buildMonthlyArchivePdfPackage,
  buildRendicionPdfPackage,
} from './expense-pdf.js';
import { shareOrDownloadPdfBundles } from './views-expense-advances.js';
import {
  OFFLINE_SAVED_NOTICE,
  clearDemoOutboxItems,
  compressImageFileToJpeg,
  compressProofFileToDataUrl,
  enqueueDispatchItem,
  isSimulatedOfflineMode,
  setSimulatedOfflineMode,
  subscribeDispatchResults,
} from './outbox-dispatch.js';
import { esc, openModal, showToast } from './ui-helpers.js';

let unsubscribeDemoResults = null;

function getDemoDefaults(state) {
  const realProjects = (state.projects || []).filter((p) => !p.deleted && !String(p.id || '').startsWith('standalone_'));
  const defaultProj = realProjects[0]?.name || 'Parque Cururos (Demo)';
  const profile = state.userExpenseProfile || {};
  return {
    userEmail: state.userEmail || '',
    userName: profile.workerName || state.userName || '',
    workerRut: profile.workerRut || '12.345.678-9',
    workerRole: profile.workerRole || 'Administrador Platinum',
    defaultProjectName: defaultProj,
  };
}

export function ensureDemoStateLoaded(state) {
  if (state.expenseDemoSandbox && typeof state.expenseDemoSandbox === 'object') {
    return state.expenseDemoSandbox;
  }
  const loaded = loadDemoSandboxState(getDemoDefaults(state));
  state.expenseDemoSandbox = loaded;
  return loaded;
}

function updateDemoState(state, setState, updater) {
  const cur = ensureDemoStateLoaded(state);
  const next = typeof updater === 'function' ? updater(cur) : updater;
  saveDemoSandboxState(next);
  setState({ expenseDemoSandbox: next });
  return next;
}

function formatDemoTime(ms) {
  if (!ms) return '';
  const d = new Date(Number(ms));
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleTimeString('es-CL', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
}

function openDemoSignatureModal(title, subtitle, defaultSignerLabel, onConfirm) {
  const bodyHtml = `
    <div class="list-stack">
      <div class="muted" style="font-size:12.5px;">${esc(subtitle)}</div>
      <div class="exp-sig-canvas-wrap">
        <canvas id="demo-sig-canvas" width="560" height="190"></canvas>
      </div>
      <div class="row-between" style="gap:8px;flex-wrap:wrap;">
        <button type="button" class="btn btn-secondary btn-sm" id="demo-sig-clear">🧹 Limpiar</button>
        <button type="button" class="btn btn-tonal btn-sm" id="demo-sig-sample">⚡ Usar firma rápida demo</button>
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="demo-sig-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="demo-sig-save">Confirmar firma</button>
      </div>
    </div>
  `;
  openModal(title, bodyHtml, (body, close) => {
    const canvas = body.querySelector('#demo-sig-canvas');
    const ctx = canvas.getContext('2d');
    ctx.strokeStyle = '#1b4332';
    ctx.lineWidth = 3.2;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    let drawing = false;
    let hasStroke = false;

    const getPos = (e) => {
      const rect = canvas.getBoundingClientRect();
      const pt = e.touches ? e.touches[0] : e;
      return {
        x: ((pt.clientX - rect.left) / Math.max(1, rect.width)) * canvas.width,
        y: ((pt.clientY - rect.top) / Math.max(1, rect.height)) * canvas.height,
      };
    };

    const start = (e) => {
      e.preventDefault();
      drawing = true;
      const p = getPos(e);
      ctx.beginPath();
      ctx.moveTo(p.x, p.y);
    };
    const move = (e) => {
      if (!drawing) return;
      e.preventDefault();
      hasStroke = true;
      const p = getPos(e);
      ctx.lineTo(p.x, p.y);
      ctx.stroke();
    };
    const stop = () => {
      drawing = false;
    };

    canvas.addEventListener('pointerdown', start);
    canvas.addEventListener('pointermove', move);
    window.addEventListener('pointerup', stop, { once: false });
    canvas.addEventListener('touchstart', start, { passive: false });
    canvas.addEventListener('touchmove', move, { passive: false });
    canvas.addEventListener('touchend', stop);

    body.querySelector('#demo-sig-clear')?.addEventListener('click', () => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      hasStroke = false;
    });
    body.querySelector('#demo-sig-sample')?.addEventListener('click', () => {
      close();
      onConfirm(buildSampleSignatureDataUrl(defaultSignerLabel));
    });
    body.querySelector('#demo-sig-cancel')?.addEventListener('click', close);
    body.querySelector('#demo-sig-save')?.addEventListener('click', () => {
      const dataUrl = hasStroke ? canvas.toDataURL('image/png') : buildSampleSignatureDataUrl(defaultSignerLabel);
      close();
      onConfirm(dataUrl);
    });
  });
}

function openDemoRejectionReasonModal(title, placeholder, onConfirm) {
  const bodyHtml = `
    <div class="list-stack">
      <div class="field" style="margin-bottom:0;">
        <label for="demo-rej-reason">Motivo de rechazo / observación (se notifica en cadena)</label>
        <input type="text" class="input" id="demo-rej-reason" maxlength="200" placeholder="${esc(placeholder)}" />
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="demo-rej-cancel">Cancelar</button>
        <button type="button" class="btn btn-danger" style="flex:1;" id="demo-rej-confirm">Confirmar rechazo</button>
      </div>
    </div>
  `;
  openModal(title, bodyHtml, (body, close) => {
    body.querySelector('#demo-rej-cancel')?.addEventListener('click', close);
    body.querySelector('#demo-rej-confirm')?.addEventListener('click', () => {
      const comment = body.querySelector('#demo-rej-reason')?.value.trim() || placeholder;
      close();
      onConfirm(comment);
    });
  });
}

function openDemoTransferProofModal({
  title,
  subtitle,
  amount,
  defaultNote,
  onConfirm,
}) {
  const today = currentTodayDateKey();
  let selectedProofDataUrl = '';
  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="muted" style="font-size:12.5px;">${esc(subtitle)}</div>
      <div class="exp-grid-2">
        <div class="field" style="margin-bottom:0;">
          <label for="demo-tr-date">Fecha operación</label>
          <input type="date" class="input" id="demo-tr-date" value="${esc(today)}" />
        </div>
        <div class="field" style="margin-bottom:0;">
          <label>Monto</label>
          <div class="input" style="background:var(--surface-variant);font-weight:700;">${esc(formatClpCurrency(amount))}</div>
        </div>
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="demo-tr-note">Observación / Referencia</label>
        <input type="text" class="input" id="demo-tr-note" value="${esc(defaultNote)}" maxlength="160" />
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap;align-items:center;">
        <label class="btn btn-tonal btn-sm" style="cursor:pointer;">
          📷 Adjuntar comprobante real
          <input type="file" id="demo-tr-file" accept="image/*" style="display:none;" />
        </label>
        <button type="button" class="btn btn-secondary btn-sm" id="demo-tr-sample">⚡ Generar comprobante demo</button>
      </div>
      <div id="demo-tr-preview" class="muted" style="font-size:12px;">Sin imagen cargada aún (puedes usar el comprobante demo automático).</div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="demo-tr-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="demo-tr-save">Confirmar y adjuntar PDF</button>
      </div>
    </div>
  `;
  openModal(title, bodyHtml, (body, close) => {
    const previewEl = body.querySelector('#demo-tr-preview');
    const fileInput = body.querySelector('#demo-tr-file');

    const showPreview = (url, label) => {
      selectedProofDataUrl = url;
      if (previewEl) {
        previewEl.innerHTML = `
          <div style="display:flex;align-items:center;gap:8px;">
            <img src="${esc(url)}" alt="Comprobante" style="width:76px;height:52px;object-fit:cover;border-radius:8px;border:1px solid var(--outline);" />
            <span style="color:var(--primary);font-weight:700;">✅ ${esc(label)}</span>
          </div>
        `;
      }
    };

    fileInput?.addEventListener('change', async () => {
      const f = fileInput.files?.[0];
      if (!f) return;
      try {
        const res = await compressProofFileToDataUrl(f);
        if (res.dataUrl) showPreview(res.dataUrl, `Comprobante real comprimido (${Math.max(1, Math.round(res.sizeBytes / 1024))} KB)`);
      } catch (err) {
        showToast(err?.message || 'Error al comprimir imagen');
      }
    });

    body.querySelector('#demo-tr-sample')?.addEventListener('click', () => {
      const dateIso = body.querySelector('#demo-tr-date')?.value || today;
      const note = body.querySelector('#demo-tr-note')?.value.trim() || defaultNote;
      const sample = buildSampleTransferReceiptDataUrl({ title, amount, dateIso, note });
      showPreview(sample, 'Comprobante bancario demo generado');
    });

    body.querySelector('#demo-tr-cancel')?.addEventListener('click', close);
    body.querySelector('#demo-tr-save')?.addEventListener('click', () => {
      const dateIso = body.querySelector('#demo-tr-date')?.value || today;
      const note = body.querySelector('#demo-tr-note')?.value.trim() || defaultNote;
      const finalUrl =
        selectedProofDataUrl || buildSampleTransferReceiptDataUrl({ title, amount, dateIso, note });
      close();
      onConfirm({ dataUrl: finalUrl, dateIso, note });
    });
  });
}

function openDemoRealisticItemModal(state, setState, existingItem = null) {
  const demo = ensureDemoStateLoaded(state);
  const pFrom = demo.report?.periodFrom || currentTodayDateKey();
  const pTo = demo.report?.periodTo || currentTodayDateKey();
  const init = existingItem || normalizeExpenseReportItem({
    date: currentTodayDateKey(),
    docType: 'Boleta',
    docNumber: '',
    vendor: '',
    category: 'Alimentación',
    description: '',
    amount: 0,
    hasReceipt: true,
    isSwornDeclaration: false,
  });

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="exp-grid-2">
        <div class="field" style="margin-bottom:0;">
          <label for="demo-it-date">Fecha</label>
          <input type="date" class="input" id="demo-it-date" value="${esc(init.date || currentTodayDateKey())}" />
        </div>
        <div class="field" style="margin-bottom:0;">
          <label for="demo-it-doctype">Tipo de documento</label>
          <select class="select" id="demo-it-doctype">
            ${EXPENSE_DOCUMENT_TYPES.map(
              (t) => `<option value="${esc(t)}" ${init.docType === t ? 'selected' : ''}>${esc(t)}</option>`
            ).join('')}
          </select>
        </div>
      </div>
      <div id="demo-it-cycle-warn" class="badge badge-amber" style="display:none;width:fit-content;">
        * Mes anterior (atraso): quedará resaltado en la planilla ADM-FO-04.
      </div>
      <div id="demo-it-future-block" class="badge badge-red" style="display:none;width:fit-content;">
        🚫 Mes futuro bloqueado: no se permiten boletas posteriores al mes rendido (${esc(pFrom)} a ${esc(pTo)})
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="demo-it-docnum">N° de documento</label>
        <input type="text" class="input" id="demo-it-docnum" value="${esc(init.docNumber)}" maxlength="40" placeholder="Ej. 123456" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="demo-it-vendor">Proveedor / Comercio</label>
        <input type="text" class="input" id="demo-it-vendor" value="${esc(init.vendor)}" maxlength="100" placeholder="Ej. Copec Ruta 5 Sur" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="demo-it-cat">Categoría</label>
        <select class="select" id="demo-it-cat">
          ${EXPENSE_CATEGORIES.map(
            (c) => `<option value="${esc(c)}" ${init.category === c ? 'selected' : ''}>${esc(c)}</option>`
          ).join('')}
        </select>
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="demo-it-desc">Descripción / Motivo del gasto</label>
        <input type="text" class="input" id="demo-it-desc" value="${esc(init.description)}" maxlength="200" placeholder="Ej. Carga de combustible vehículo terreno" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="demo-it-amount">Monto ($)</label>
        <input type="number" inputmode="numeric" min="0" step="1" class="input" id="demo-it-amount" value="${
          init.amount > 0 ? Math.round(init.amount) : ''
        }" placeholder="Ej. 45000" />
      </div>
      <label class="exp-toggle-card">
        <input type="checkbox" id="demo-it-receipt" ${init.hasReceipt ? 'checked' : ''} />
        <span>¿Adjunta boleta o factura tributaria?</span>
      </label>
      <div id="demo-it-dj-box" class="exp-demo-stage-callout" style="display:${init.hasReceipt ? 'none' : 'block'};border-color:#d97706;background:rgba(245,158,11,0.12);">
        <strong style="color:#b45309;">⚠️ Sin boleta = Requiere Declaración Jurada (DJ)</strong>
        <div class="muted" style="font-size:11.5px;">Deberás adjuntar igualmente la foto de la Declaración Jurada firmada. Contabilidad aprobará o rechazará la DJ en Etapa 5.</div>
        <label style="display:flex;align-items:center;gap:6px;margin-top:6px;font-size:12px;font-weight:700;">
          <input type="checkbox" id="demo-it-dj-confirm" ${init.isSwornDeclaration || !init.hasReceipt ? 'checked' : ''} />
          <span>Marcar ítem con Declaración Jurada (DJ)</span>
        </label>
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="demo-it-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="demo-it-save">${existingItem ? 'Guardar cambios' : 'Agregar documento'}</button>
      </div>
    </div>
  `;

  openModal(existingItem ? 'Editar documento (Demo)' : 'Agregar documento (Demo)', bodyHtml, (body, close) => {
    const dateInput = body.querySelector('#demo-it-date');
    const warnEl = body.querySelector('#demo-it-cycle-warn');
    const futureEl = body.querySelector('#demo-it-future-block');
    const saveBtn = body.querySelector('#demo-it-save');
    const receiptChk = body.querySelector('#demo-it-receipt');
    const djBox = body.querySelector('#demo-it-dj-box');
    const djConfirm = body.querySelector('#demo-it-dj-confirm');

    const updateWarn = () => {
      const cls = classifyExpenseItemMonth(dateInput?.value || '', pFrom, pTo);
      if (warnEl) warnEl.style.display = cls === EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED ? 'inline-flex' : 'none';
      const isFuture = cls === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED;
      if (futureEl) futureEl.style.display = isFuture ? 'inline-flex' : 'none';
      if (saveBtn) saveBtn.disabled = isFuture;
    };
    updateWarn();
    dateInput?.addEventListener('change', updateWarn);

    receiptChk?.addEventListener('change', () => {
      const hasR = Boolean(receiptChk.checked);
      if (djBox) djBox.style.display = hasR ? 'none' : 'block';
      if (djConfirm) djConfirm.checked = !hasR;
      const docSel = body.querySelector('#demo-it-doctype');
      if (!hasR && docSel) docSel.value = 'Declaración Jurada';
    });

    body.querySelector('#demo-it-cancel')?.addEventListener('click', close);
    saveBtn?.addEventListener('click', () => {
      if (classifyExpenseItemMonth(dateInput?.value || '', pFrom, pTo) === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED) {
        return showToast('No se permiten boletas de meses posteriores al mes rendido');
      }
      const amount = Number(String(body.querySelector('#demo-it-amount')?.value || '').replace(/[^0-9]/g, '')) || 0;
      const vendor = body.querySelector('#demo-it-vendor')?.value.trim() || '';
      const description = body.querySelector('#demo-it-desc')?.value.trim() || '';
      if (amount <= 0 && !vendor && !description) {
        return showToast('Ingresa un monto o detalle del gasto');
      }
      const hasReceipt = Boolean(receiptChk?.checked);
      const isSwornDeclaration = !hasReceipt || Boolean(djConfirm?.checked);
      const nextItem = normalizeExpenseReportItem({
        id: existingItem ? existingItem.id : `demo_manual_${Date.now()}`,
        date: dateInput?.value || currentTodayDateKey(),
        docType: body.querySelector('#demo-it-doctype')?.value || (hasReceipt ? 'Boleta' : 'Declaración Jurada'),
        docNumber: body.querySelector('#demo-it-docnum')?.value.trim() || '',
        vendor: vendor || 'Comercio Demo',
        category: body.querySelector('#demo-it-cat')?.value || 'Otros',
        description,
        amount,
        hasReceipt,
        isSwornDeclaration,
      });
      updateDemoState(state, setState, (d) => {
        const prevItems = d.report?.items || [];
        const updatedItems = existingItem
          ? prevItems.map((x) => (x.id === nextItem.id ? nextItem : x))
          : [...prevItems, nextItem];
        return upsertDemoReport(d, { items: updatedItems });
      });
      close();
      showToast(existingItem ? 'Documento actualizado en el Demo' : 'Documento agregado al Demo');
    });
  });
}

function buildDemoAdvanceStatusBadge(status) {
  const map = {
    PENDIENTE_SUPERVISOR: { label: 'Paso 2 · Pendiente Supervisor', cls: 'badge-amber' },
    APROBADA_SUPERVISOR_POR_ENVIAR: { label: 'Paso 3 · Listo p/ enviar PDF a Finanzas', cls: 'badge-blue' },
    ENVIADA_A_FINANZAS: { label: 'Paso 4 · Finanzas (Depósito + Abono)', cls: 'badge-blue' },
    APROBADA_FINANZAS_POR_ENVIAR: { label: 'Paso 4b · Abonado · Enviar a Contabilidad', cls: 'badge-blue' },
    ENVIADA_A_CONTABILIDAD: { label: 'Paso 5 · Contabilidad (3ª Firma)', cls: 'badge-blue' },
    CONTABILIZADA_APROBADA: { label: '✅ Contabilizado y Abonado', cls: 'badge-green' },
    RECHAZADA_SUPERVISOR: { label: '❌ Rechazado por Supervisor', cls: 'badge-red' },
    RECHAZADA_FINANZAS: { label: '❌ Rechazado por Finanzas', cls: 'badge-red' },
    RECHAZADA_CONTABILIDAD: { label: '❌ Rechazado por Contabilidad', cls: 'badge-red' },
  };
  const info = map[status] || { label: 'Sin anticipo activo', cls: 'badge-gray' };
  return `<span class="badge ${info.cls}">${esc(info.label)}</span>`;
}

function buildDemoReportStatusBadge(status) {
  const map = {
    BORRADOR: { label: 'Paso 6 · Borrador (Etapa 1)', cls: 'badge-gray' },
    PENDIENTE_SUPERVISOR: { label: 'Paso 7 · Revisión Supervisor (Etapa 2)', cls: 'badge-amber' },
    APROBADA_SUPERVISOR_POR_ENVIAR: { label: 'Paso 7b · Enviar PDF a Contabilidad', cls: 'badge-blue' },
    PENDIENTE_CONTABILIDAD: { label: 'Paso 8 · Contabilidad (3ª Firma · Et. 5)', cls: 'badge-blue' },
    CONFORME_CONTABILIDAD_POR_ENVIAR: { label: 'Paso 8b · Enviar a Finanzas', cls: 'badge-blue' },
    PENDIENTE_FINANZAS: { label: 'Paso 9 · Revisión Finanzas (Depósito/Liq.)', cls: 'badge-blue' },
    PENDIENTE_DEVOLUCION_TRABAJADOR: { label: 'Paso 9b · Devolución Trabajador (directo a Contab.)', cls: 'badge-amber' },
    APROBADA_FINANZAS_POR_ENVIAR: { label: 'Paso 9c · Enviar Archivo Mensual a Contab.', cls: 'badge-blue' },
    PENDIENTE_ARCHIVO: { label: 'Paso 10 · Archivo Contabilidad (Etapa 8)', cls: 'badge-blue' },
    ARCHIVADA_CERRADA: { label: '✅ Archivada y Cerrada (Etapa 8)', cls: 'badge-green' },
    RECHAZADA_SUPERVISOR: { label: '❌ Rechazada por Supervisor', cls: 'badge-red' },
    RECHAZADA_CONTABILIDAD: { label: '❌ Rechazada por Contabilidad', cls: 'badge-red' },
    RECHAZADA_FINANZAS: { label: '❌ Rechazada por Finanzas', cls: 'badge-red' },
  };
  const info = map[status] || { label: 'Sin rendición', cls: 'badge-gray' };
  return `<span class="badge ${info.cls}">${esc(info.label)}</span>`;
}

export function renderExpenseDemoSandboxHtml(state) {
  const demo = ensureDemoStateLoaded(state);
  const currentStep = computeCurrentDemoStep(demo);
  const simOffline = isSimulatedOfflineMode();
  const adv = demo.advance;
  const rep = demo.report;
  const wallet = demo.wallet || { balanceClp: 0, totalCreditedClp: 0, totalDebitedClp: 0, transactions: [] };
  const photos = Array.isArray(demo.photos) ? demo.photos : [];
  const logs = Array.isArray(demo.dispatchLogs) ? demo.dispatchLogs : [];
  const rejections = Array.isArray(demo.rejectionNotices) ? demo.rejectionNotices : [];
  const outboxDemo = (state.outboxDispatches || []).filter((it) =>
    String(it.idRendicion || '').toUpperCase().startsWith('TEST-')
  );

  const steps = [
    { n: 1, label: '1. Anticipo' },
    { n: 2, label: '2. Sup. Ant.' },
    { n: 3, label: '3. Mail Fin.' },
    { n: 4, label: '4. Fin. (+$)' },
    { n: 5, label: '5. Contab. 3ª' },
    { n: 6, label: '6. Mes + N°' },
    { n: 7, label: '7. Sup. V°B°' },
    { n: 8, label: '8. Contab. 3ª' },
    { n: 9, label: '9. Fin. (-$)' },
    { n: 10, label: '10. Archivo' },
  ];

  const repTotal = rep ? (rep.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0) : 0;
  const liveWalletApp = computeWalletApplication(wallet.balanceClp || 0, repTotal);
  const repIsFinal = rep?.authStatus === 'ARCHIVADA_CERRADA';
  const repCanEditItems = !rep || rep.authStatus === 'BORRADOR' || String(rep.authStatus || '').startsWith('RECHAZADA_');
  const repItemCount = rep?.items?.length || 0;
  const hasRequiredPhotos = repItemCount > 0 && photos.length >= repItemCount;
  const swornCount = (rep?.items || []).filter((it) => it.isSwornDeclaration || !it.hasReceipt).length;
  const delayedCount = (rep?.items || []).filter(
    (it) =>
      classifyExpenseItemMonth(it.date, rep?.periodFrom, rep?.periodTo) ===
      EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED
  ).length;
  const futureCount = (rep?.items || []).filter(
    (it) =>
      classifyExpenseItemMonth(it.date, rep?.periodFrom, rep?.periodTo) ===
      EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED
  ).length;
  const repPeriodMonth = String((rep?.periodFrom || currentTodayDateKey()).slice(0, 7));

  return `
    <div class="exp-demo-wrap" data-demo-root="1">
      <div class="exp-demo-banner">
        <div class="exp-demo-banner-head">
          <span class="exp-demo-pill">🧪 MODO TEST ADM-PR-02 · 100% PDF</span>
          <button type="button" class="btn btn-danger btn-sm" data-demo-action="reset-sandbox">↺ Reiniciar Demo ($0)</button>
        </div>
        <p class="exp-demo-banner-desc">
          Simulador completo según <strong>ADM-PR-02 (Trabajador asigna N° REN → Supervisor V°B° → Contabilidad 3ª firma → Finanzas Depósito/Descuento → Archivo Mensual Contabilidad)</strong>, con PDFs nativos CORE-TEC y tarjetón por etapa.
        </p>
        <div class="exp-demo-config-row">
          <div class="exp-demo-field">
            <label for="demo-test-email">Correo destino de prueba (editable)</label>
            <div class="exp-demo-email-group">
              <input type="email" id="demo-test-email" class="input" value="${esc(demo.testEmail)}" placeholder="tu.correo@ejemplo.com" />
              <button type="button" class="btn btn-secondary btn-sm" data-demo-action="save-test-email">Guardar</button>
            </div>
          </div>
          <label class="exp-demo-offline-toggle">
            <input type="checkbox" id="demo-sim-offline" ${simOffline ? 'checked' : ''} />
            <span>📡 Simular sin señal (probar cola Offline Outbox)</span>
          </label>
        </div>
      </div>

      <!-- 10-step clickable tracker (tap completed steps to jump back) -->
      <div class="exp-demo-stepper" role="navigation" aria-label="Progreso ADM-PR-02 (toca un paso anterior para volver)">
        ${steps
          .map((s) => {
            const done = s.n < currentStep || (s.n === 10 && repIsFinal);
            const active = s.n === currentStep && !done;
            return `<button type="button" class="exp-demo-step-pill ${done ? 'is-done' : active ? 'is-active' : ''}" ${
              done ? `data-demo-jump-step="${s.n}" title="Volver al paso ${s.n}"` : 'disabled'
            }>${done ? '↩ ' : ''}${esc(s.label)}</button>`;
          })
          .join('')}
      </div>
      <div class="muted" style="font-size:11.5px;margin-top:-6px;padding:0 4px;">
        💡 Toca cualquier paso completado (verde) o usa <strong>↩️ Paso anterior</strong> para revertir saldos/correlativo y probar rechazos, DJ o devoluciones.
      </div>

      <!-- Isolated Demo Wallet -->
      <div class="exp-demo-wallet-card">
        <div class="exp-demo-wallet-top">
          <div>
            <div class="exp-demo-wallet-kicker">BILLETERA DEMO (AISLADA DE PRODUCCIÓN)</div>
            <div class="exp-demo-wallet-balance">${esc(formatClpCurrency(wallet.balanceClp || 0))}</div>
          </div>
          <span class="exp-hero-pill">🧪 Sandbox</span>
        </div>
        <div class="exp-demo-wallet-meta">
          <span>Abonado: <strong>${esc(formatClpCurrency(wallet.totalCreditedClp || 0))}</strong></span>
          <span>Descontado: <strong>${esc(formatClpCurrency(wallet.totalDebitedClp || 0))}</strong></span>
          <span>Movimientos: <strong>${wallet.transactions.length}</strong></span>
        </div>
        ${
          wallet.transactions.length > 0
            ? `<div class="exp-demo-ledger">
                ${wallet.transactions
                  .slice(0, 6)
                  .map(
                    (tx) => `
                  <div class="exp-demo-ledger-row">
                    <span>${tx.type === 'ANTICIPO_APROBADO' ? '➕' : '➖'} ${esc(tx.note)}</span>
                    <strong class="${tx.type === 'ANTICIPO_APROBADO' ? 'is-credit' : 'is-debit'}">
                      ${tx.type === 'ANTICIPO_APROBADO' ? '+' : '-'}${esc(formatClpCurrency(tx.amountClp))}
                    </strong>
                  </div>`
                  )
                  .join('')}
              </div>`
            : `<div class="muted" style="font-size:12px;color:rgba(255,255,255,0.82);margin-top:6px;">Saldo inicial $0. En Paso 4 Finanzas adjunta el depósito bancario y abona automáticamente tu Billetera Demo.</div>`
        }
      </div>

      ${
        rejections.length > 0
          ? `<div class="card exp-section-card" style="border-color:var(--error);background:rgba(220,38,38,0.06);">
              <div class="row-between" style="margin-bottom:6px;">
                <strong style="color:var(--error);">🔔 Notificaciones de rechazo en cadena (${rejections.length})</strong>
                <button type="button" class="btn btn-secondary btn-sm" data-demo-action="clear-rejections">Limpiar</button>
              </div>
              ${rejections
                .slice(0, 4)
                .map(
                  (r) => `
                <div style="font-size:12px;padding:6px 0;border-top:1px solid var(--outline-variant);">
                  <strong>${esc(r.stage)}:</strong> ${esc(r.comment)}
                  <div class="muted" style="font-size:11px;">Notificados: ${esc((r.chainEmails || []).join(', '))}</div>
                </div>`
                )
                .join('')}
            </div>`
          : ''
      }

      <!-- BLOQUE A: ANTICIPO ADM-FO-06 v02 (Pasos 1-5) -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h3>Bloque A · Anticipo ADM-FO-06 v02 (Pasos 1 al 5)</h3>
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
            ${adv ? buildDemoAdvanceStatusBadge(adv.status) : '<span class="badge badge-gray">Paso 1 · Crear solicitud</span>'}
            ${adv ? `<button type="button" class="btn btn-secondary btn-sm" data-demo-action="adv-rewind">↩️ Paso anterior</button>` : ''}
          </div>
        </div>

        ${
          !adv || String(adv.status || '').startsWith('RECHAZADA_')
            ? `
              <div class="exp-demo-form-grid">
                <div class="exp-demo-field">
                  <label for="demo-adv-amount">Monto anticipo (CLP)</label>
                  <input type="number" id="demo-adv-amount" class="input" value="${esc(adv?.amount || 150000)}" min="1000" step="1000" />
                </div>
                <div class="exp-demo-field">
                  <label for="demo-adv-project">Proyecto / Parque</label>
                  <input type="text" id="demo-adv-project" class="input" value="${esc(adv?.projectName || demo.defaultProjectName)}" />
                </div>
              </div>
              <div class="exp-demo-field">
                <label for="demo-adv-reason">Motivo operacional</label>
                <input type="text" id="demo-adv-reason" class="input" value="${esc(adv?.reason || 'Peajes, combustible y alimentación en terreno (Demo)')}" />
              </div>
              <div class="exp-demo-actions">
                <button type="button" class="btn btn-primary" data-demo-action="adv-create-sign">✍️ 1. Firmar y Crear Anticipo</button>
                <button type="button" class="btn btn-tonal" data-demo-action="adv-create-quick">⚡ Crear con firma rápida</button>
              </div>
            `
            : `
              <div class="exp-demo-stage-callout">
                <div><strong>${esc(formatClpCurrency(adv.amount))}</strong> · ${esc(adv.projectName)}</div>
                <div class="muted">${esc(adv.reason)}</div>
                <div class="muted" style="font-size:11.5px;">
                  Firmas: Trabajador ✅ · Sup. V°B° ${adv.approverSignatureDataUrl ? '✅' : '⏳'} · Contabilidad (3ª firma) ${adv.accountingSignatureDataUrl ? '✅' : '⏳'} · Depósito Finanzas ${adv.transferReceiptDataUrl ? '✅' : '⏳'}
                </div>
              </div>
              <div class="exp-demo-actions">
                ${
                  adv.status === 'PENDIENTE_SUPERVISOR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-sup-approve">✍️ 2. Aprobar y Firmar (Supervisor)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-sup-quick">⚡ Aprobar rápido</button>
                      <button type="button" class="btn btn-danger" data-demo-action="adv-reject-sup">✕ Rechazar (Supervisor)</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'APROBADA_SUPERVISOR_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-send-finance">📧 3. Enviar PDF a Finanzas</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="adv-skip-finance-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-download-pdf">📄 Ver PDF ADM-FO-06</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'ENVIADA_A_FINANZAS'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-fin-approve">💰 4a. Adjuntar Depósito y Abonar +${esc(formatClpCurrency(adv.amount))}</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-fin-quick">⚡ Aprobar c/ depósito demo</button>
                      <button type="button" class="btn btn-danger" data-demo-action="adv-reject-fin">✕ Rechazar (Finanzas)</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'APROBADA_FINANZAS_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-send-accounting">📧 4b. Enviar PDF + Depósito a Contabilidad</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="adv-skip-accounting-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-download-pdf">📄 Ver PDF ADM-FO-06</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'ENVIADA_A_CONTABILIDAD'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-acc-approve">✍️ 5. Estampar 3ª Firma Contabilidad</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-acc-quick">⚡ Firmar rápido Contab.</button>
                      <button type="button" class="btn btn-danger" data-demo-action="adv-reject-acc">✕ Rechazar (Contabilidad)</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'CONTABILIZADA_APROBADA'
                    ? `
                      <div class="muted" style="font-size:12.5px;width:100%;">
                        ✅ Anticipo depositado por Finanzas, abonado a tu Billetera Demo y cerrado con la 3ª firma de Contabilidad.
                      </div>
                      <button type="button" class="btn btn-tonal btn-sm" data-demo-action="adv-download-pdf">📄 Descargar PDF ADM-FO-06</button>
                    `
                    : ''
                }
              </div>
            `
        }
      </div>

      <!-- BLOQUE B: RENDICIÓN COMPLETA ADM-PR-02 (Pasos 6-10) -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h3>Bloque B · Rendición ADM-PR-02 (Pasos 6 al 10)</h3>
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
            ${rep ? buildDemoReportStatusBadge(rep.authStatus) : '<span class="badge badge-gray">Paso 6 · Sin boletas</span>'}
            ${rep && rep.authStatus !== 'BORRADOR' ? `<button type="button" class="btn btn-secondary btn-sm" data-demo-action="rep-rewind">↩️ Paso anterior</button>` : ''}
          </div>
        </div>

        ${
          rep && String(rep.authStatus || '').startsWith('RECHAZADA_')
            ? `<div class="exp-demo-stage-callout" style="border-color:var(--error);background:rgba(220,38,38,0.08);">
                <strong style="color:var(--error);">❌ Rendición rechazada (${esc(rep.authStatus.replace('RECHAZADA_', ''))})</strong>
                <div style="font-size:12px;">Motivo: ${esc(rep.rejectionComment || 'Sin detalle')}</div>
                <div class="muted" style="font-size:11.5px;">No se aplicó ningún descuento en tu Billetera Demo. Edita los documentos y vuelve a enviar.</div>
              </div>`
            : ''
        }

        <div class="exp-demo-config-row" style="margin-top:4px;margin-bottom:8px;">
          <div class="exp-demo-field">
            <label for="demo-rep-month">Mes completo de rendición (ADM-FO-04)</label>
            <input type="month" id="demo-rep-month" class="input" value="${esc(repPeriodMonth)}" ${repCanEditItems ? '' : 'disabled'} />
          </div>
          <div class="muted" style="font-size:11.5px;align-self:end;padding-bottom:6px;">
            Período bloqueado: <strong>${esc(formatExpensePeriodMonthLabel(repPeriodMonth))}</strong> (${esc(rep?.periodFrom || `${repPeriodMonth}-01`)} al ${esc(rep?.periodTo || '')})
          </div>
        </div>

        ${
          repCanEditItems
            ? `<div class="exp-demo-actions">
                <button type="button" class="btn btn-primary" data-demo-action="rep-load-sample">🧾 6. Cargar 2 boletas + 2 fotos ejemplo</button>
                <button type="button" class="btn btn-secondary" data-demo-action="rep-add-manual">+ Documento realista / DJ</button>
                <label class="btn btn-tonal" style="cursor:pointer;">
                  📷 Foto real (JPEG 0.72)
                  <input type="file" id="demo-real-photo-input" accept="image/*" multiple style="display:none;" />
                </label>
              </div>`
            : ''
        }

        ${
          rep && (rep.items || []).length > 0
            ? `
              <div class="exp-demo-items-list">
                ${rep.items
                  .map((it, idx) => {
                    const monthCls = classifyExpenseItemMonth(it.date, rep.periodFrom, rep.periodTo);
                    const isDelayed = monthCls === EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED;
                    const isFuture = monthCls === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED;
                    const highlightErr = isDelayed || isFuture;
                    const isDj = Boolean(it.isSwornDeclaration) || !it.hasReceipt;
                    return `
                  <div class="exp-demo-item-row" style="${highlightErr ? 'border-color:var(--error);background:rgba(220,38,38,0.04);' : ''}">
                    <div style="min-width:0;flex:1;">
                      <strong>#${idx + 1} ${esc(it.vendor)}</strong> · ${esc(it.docType)} ${esc(it.docNumber || 'S/N')}
                      ${isDj ? '<span class="badge badge-amber" style="margin-left:4px;">DJ Sin Boleta</span>' : ''}
                      ${isDelayed ? '<span class="badge badge-red" style="margin-left:4px;">* Mes anterior (atraso)</span>' : ''}
                      ${isFuture ? '<span class="badge badge-red" style="margin-left:4px;">🚫 Mes futuro bloqueado</span>' : ''}
                      <div class="muted" style="font-size:11.5px;">${esc(it.date)} · ${esc(it.category)} · ${esc(it.description || 'Sin descripción')}</div>
                    </div>
                    <div style="display:flex;align-items:center;gap:6px;flex-shrink:0;">
                      <strong>${esc(formatClpCurrency(it.amount))}</strong>
                      ${
                        repCanEditItems
                          ? `<button type="button" class="icon-btn exp-icon-btn-44" data-demo-edit-item="${esc(it.id)}" aria-label="Editar documento">✏️</button>
                             <button type="button" class="icon-btn exp-icon-btn-44" data-demo-del-item="${esc(it.id)}" aria-label="Eliminar documento">🗑️</button>`
                          : ''
                      }
                    </div>
                  </div>`;
                  })
                  .join('')}
              </div>

              ${
                futureCount > 0
                  ? `<div class="exp-demo-stage-callout" style="border-color:var(--error);background:rgba(220,38,38,0.1);">
                      <strong style="color:var(--error);">🚫 ${futureCount} boleta(s) de mes futuro bloqueadas</strong>
                      <div class="muted" style="font-size:11.5px;">Solo se permiten boletas de ${esc(formatExpensePeriodMonthLabel(repPeriodMonth))} o meses anteriores con marca de atraso.</div>
                    </div>`
                  : ''
              }

              ${
                repCanEditItems && !hasRequiredPhotos
                  ? `<div class="exp-demo-stage-callout" style="border-color:#d97706;background:rgba(245,158,11,0.12);">
                      <strong style="color:#b45309;">📷 Fotos obligatorias (${photos.length}/${repItemCount})</strong>
                      <div class="muted" style="font-size:11.5px;">Todo ítem o Declaración Jurada exige comprobante fotográfico adjunto antes de enviar.</div>
                      <button type="button" class="btn btn-tonal btn-sm" style="margin-top:6px;" data-demo-action="rep-autofill-photos">⚡ Completar fotos ejemplo faltantes</button>
                    </div>`
                  : ''
              }

              <div class="exp-demo-wallet-preview">
                <div><strong>Total rendido:</strong> ${esc(formatClpCurrency(repTotal))} · <strong>Saldo Billetera Demo:</strong> ${esc(formatClpCurrency(wallet.balanceClp || 0))}</div>
                ${
                  swornCount > 0 || delayedCount > 0
                    ? `<div style="font-size:11.5px;color:#b45309;">Alertas para Contabilidad: ${swornCount} Declaración(es) Jurada(s) · ${delayedCount} mes anterior (atraso)</div>`
                    : ''
                }
                ${
                  rep.rendicionNumber
                    ? `<div>🏷️ <strong>N° Rendición Demo (asignado al enviar):</strong> <span class="badge badge-green">${esc(rep.rendicionNumber)}</span> <span class="muted" style="font-size:11px;">(aislado, no consume REN-AAAA-NNN real)</span></div>`
                    : `<div>⏳ <em>El correlativo <code>DEMO-REN-AAAA-NNN</code> se asigna automáticamente en Paso 6 cuando envías la rendición.</em></div>`
                }
                ${
                  rep.walletDebited
                    ? `<div>✅ Descuento aplicado por Finanzas (Etapa 6): <strong>-${esc(formatClpCurrency(rep.debitedAmount))}</strong> · Remanente: <strong>${esc(formatClpCurrency(rep.remainingWalletBalance))}</strong>${
                        rep.settlementType ? ` · Liquidación: <strong>${esc(rep.settlementType)}</strong>` : ''
                      }${rep.returnStatus ? ` (${esc(rep.returnStatus)})` : ''}</div>`
                    : `<div>⏳ <em>El descuento en billetera lo ejecuta Jefa de Finanzas en Paso 9 (Etapa 6).</em> Proyección: descuento <strong>${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))}</strong>, remanente <strong>${esc(formatClpCurrency(liveWalletApp.remainingWalletBalance))}</strong>${
                        liveWalletApp.reimbursableDifference > 0
                          ? `, a reembolsar <strong>${esc(formatClpCurrency(liveWalletApp.reimbursableDifference))}</strong>`
                          : ''
                      }.</div>`
                }
                <div class="muted" style="font-size:11.5px;">
                  Cadena ADM-PR-02: Trabajador ${rep.workerSignatureDataUrl ? '✅' : '⏳'} → Sup. V°B° ${rep.approverSignatureDataUrl ? '✅' : '⏳'} → Contab. (3ª firma) ${rep.accountingSignatureDataUrl ? '✅' : '⏳'} → Finanzas (Aprob./Depósito) ${rep.financeStatus === 'APROBADA_FINANZAS' ? '✅' : '⏳'} → Archivo ${rep.accountingArchiveStatus === 'ARCHIVADA_CERRADA' ? '✅' : '⏳'}
                </div>
              </div>
            `
            : `<div class="muted" style="font-size:12.5px;">Carga las 2 boletas de ejemplo o agrega documentos con el formulario realista para iniciar la rendición.</div>`
        }

        ${
          photos.length > 0
            ? `<div class="exp-demo-photos-strip">
                ${photos
                  .map(
                    (ph) => `
                  <div class="exp-demo-photo-chip">
                    <img src="${esc(ph.previewUrl)}" alt="${esc(ph.fileName)}" />
                    <div class="exp-demo-photo-chip-meta">
                      <span>#${ph.itemNumber} · ${Math.max(1, Math.round((ph.sizeBytes || 0) / 1024))} KB</span>
                      ${
                        repCanEditItems
                          ? `<button type="button" class="icon-btn" data-demo-remove-photo="${esc(ph.id)}" aria-label="Quitar foto">✕</button>`
                          : ''
                      }
                    </div>
                  </div>`
                  )
                  .join('')}
              </div>`
            : ''
        }

        ${
          rep && (rep.items || []).length > 0
            ? `<div class="exp-demo-actions">
                ${
                  repCanEditItems
                    ? `
                      <button type="button" class="btn btn-primary" ${hasRequiredPhotos && futureCount === 0 ? '' : 'disabled'} data-demo-action="rep-submit-sign">✍️ 6b. Firmar, Asignar N° y Enviar</button>
                      <button type="button" class="btn btn-tonal" ${hasRequiredPhotos && futureCount === 0 ? '' : 'disabled'} data-demo-action="rep-submit-quick">⚡ Enviar con firma rápida</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'PENDIENTE_SUPERVISOR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-sup-approve">✍️ 7a. Firmar V°B° Supervisor (sin descontar)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-sup-quick">⚡ Aprobar rápido</button>
                      <button type="button" class="btn btn-danger" data-demo-action="rep-reject-sup">✕ Rechazar (Supervisor)</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'APROBADA_SUPERVISOR_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-accounting">📧 7b. Enviar PDFs a Contabilidad</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-skip-accounting-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-pdf">📄 Ver PDFs</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'PENDIENTE_CONTABILIDAD'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-acc-approve">✍️ 8a. 3ª Firma Contabilidad Conforme</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-acc-quick">⚡ Firmar rápido Contab.</button>
                      <button type="button" class="btn btn-danger" data-demo-action="rep-reject-acc">✕ Rechazar (Contabilidad)</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'CONFORME_CONTABILIDAD_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-finance">📧 8b. Enviar PDFs (3 firmas) a Finanzas</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-skip-finance-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-pdf">📄 Ver PDFs (${esc(rep.rendicionNumber)})</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'PENDIENTE_FINANZAS'
                    ? `
                      ${
                        liveWalletApp.reimbursableDifference > 0
                          ? `
                            <button type="button" class="btn btn-primary" data-demo-action="rep-fin-approve-reimb">💳 9. Aprobar Finanzas + Adjuntar Reembolso (-${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))})</button>
                            <button type="button" class="btn btn-tonal" data-demo-action="rep-fin-quick-reimb">⚡ Aprobar c/ comprobante demo</button>
                          `
                          : liveWalletApp.remainingWalletBalance > 0
                            ? `
                              <button type="button" class="btn btn-primary" data-demo-action="rep-fin-approve-keep">💰 9a. Aprobar y Mantener Saldo en Billetera (-${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))})</button>
                              <button type="button" class="btn btn-tonal" data-demo-action="rep-fin-approve-return">🔁 9b. Aprobar y Exigir Devolución (${esc(formatClpCurrency(liveWalletApp.remainingWalletBalance))})</button>
                            `
                            : `
                              <button type="button" class="btn btn-primary" data-demo-action="rep-fin-approve-exact">💰 9. Aprobar Finanzas y Descontar (-${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))})</button>
                            `
                      }
                      <button type="button" class="btn btn-danger" data-demo-action="rep-reject-fin">✕ Rechazar (Finanzas)</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'PENDIENTE_DEVOLUCION_TRABAJADOR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-worker-return-proof">✍️ 9c. Devolución + Comprobante (directo a Contab.)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-worker-return-quick">⚡ Devolución rápida + correo</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'APROBADA_FINANZAS_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-archive">📧 9d. Enviar Archivo Mensual PDF a Contabilidad</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-skip-archive-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-pdf">📄 Descargar Paquete PDF</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'PENDIENTE_ARCHIVO'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-acc-archive">🗂️ 10. Archivar y Cerrar Rendición (Contabilidad Etapa 8)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-pdf">📄 Ver Paquete PDF</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'ARCHIVADA_CERRADA'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-final">📧 Reenviar paquete mensual PDF</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-pdf">📄 Descargar Paquete PDF</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-start-another">➕ Nueva rendición con saldo (${esc(formatClpCurrency(wallet.balanceClp || 0))})</button>
                    `
                    : ''
                }
              </div>`
            : ''
        }
      </div>

      <!-- LIVE DIAGNOSTIC LOG -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h3>📡 Diagnóstico Vercel + Resend</h3>
          ${
            outboxDemo.length > 0
              ? `<button type="button" class="btn btn-secondary btn-sm" data-demo-action="retry-outbox">🔄 Procesar cola (${outboxDemo.length})</button>`
              : ''
          }
        </div>
        <div class="muted" style="font-size:12px;">Endpoint activo: <code>/api/send-rendicion</code> (adjuntos 100% PDF)</div>

        ${
          outboxDemo.length > 0
            ? `<div class="exp-demo-outbox-inline">
                ${outboxDemo
                  .map(
                    (it) => `
                  <div style="font-size:12px;">
                    <strong>${esc(it.idRendicion)}</strong> →
                    <span class="badge ${
                      it.estado === 'ERROR' ? 'badge-red' : it.estado === 'ENVIANDO' ? 'badge-blue' : 'badge-amber'
                    }">${esc(it.estado === 'EN_COLA' ? 'En cola (sin señal)' : it.estado)}</span>
                    ${it.errorMessage ? `<span style="color:var(--error);"> · ${esc(it.errorMessage)}</span>` : ''}
                  </div>`
                  )
                  .join('')}
              </div>`
            : ''
        }

        ${
          logs.length > 0
            ? `<div class="exp-demo-logs">
                ${logs
                  .map(
                    (l) => `
                  <div class="exp-demo-log-row ${l.ok ? 'is-ok' : 'is-err'}">
                    <div>
                      <strong>${l.ok ? '✅' : '❌'} ${esc(l.idRendicion)}</strong> · HTTP ${esc(l.httpStatus || 0)} · ${esc(formatDemoTime(l.timestampMillis))}
                    </div>
                    <div class="muted" style="font-size:11.5px;">
                      ${
                        l.ok
                          ? `Resend ID: <code>${esc(l.resendEmailId || 'OK')}</code> · Modo: ${esc(l.attachmentMode || 'DIRECT')} · ${Math.max(1, Math.round((Number(l.totalDecodedBytes) || 0) / 1024))} KB`
                          : esc(l.error || 'Error al despachar')
                      }
                    </div>
                  </div>`
                  )
                  .join('')}
              </div>`
            : `<div class="muted" style="font-size:12px;">Aún no se han ejecutado envíos de prueba en esta sesión.</div>`
        }
      </div>
    </div>
  `;
}

export function bindExpenseDemoEvents(root, state, setState) {
  if (!unsubscribeDemoResults) {
    unsubscribeDemoResults = subscribeDispatchResults((evt) => {
      if (!evt?.idRendicion || !String(evt.idRendicion).toUpperCase().startsWith('TEST-')) return;
      updateDemoState(state, setState, (d) => recordDemoDispatchLog(d, evt));
    });
  }

  const demoRoot = root.querySelector('[data-demo-root]');
  if (!demoRoot) return;

  const triggerQueue = () => {
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('avance:process-email-outbox'));
    }
  };

  demoRoot.querySelectorAll('[data-demo-jump-step]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const target = Number(btn.dataset.demoJumpStep || 1);
      updateDemoState(state, setState, (d) => jumpToDemoStep(d, target));
      showToast(`Volviste al Paso ${target} (saldos Demo y correlativo sincronizados)`);
    });
  });

  demoRoot.querySelectorAll('[data-demo-edit-item]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const itemId = btn.dataset.demoEditItem;
      const cur = ensureDemoStateLoaded(state);
      const found = (cur.report?.items || []).find((x) => x.id === itemId);
      if (found) openDemoRealisticItemModal(state, setState, found);
    });
  });

  demoRoot.querySelectorAll('[data-demo-del-item]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const itemId = btn.dataset.demoDelItem;
      updateDemoState(state, setState, (d) => {
        const remaining = (d.report?.items || []).filter((x) => x.id !== itemId);
        return upsertDemoReport(d, { items: remaining });
      });
      showToast('Documento eliminado del Demo');
    });
  });

  const simOfflineChk = demoRoot.querySelector('#demo-sim-offline');
  if (simOfflineChk) {
    simOfflineChk.addEventListener('change', () => {
      const checked = Boolean(simOfflineChk.checked);
      setSimulatedOfflineMode(checked);
      if (checked) {
        showToast('Modo sin señal simulado ACTIVADO: los envíos quedarán en cola');
      } else {
        showToast('Señal restaurada: procesando cola pendiente automáticamente…');
        triggerQueue();
      }
      setState({ _demoRefreshTick: Date.now() });
    });
  }

  const realPhotoInput = demoRoot.querySelector('#demo-real-photo-input');
  if (realPhotoInput) {
    realPhotoInput.addEventListener('change', async () => {
      const files = Array.from(realPhotoInput.files || []);
      if (files.length === 0) return;
      const cur = ensureDemoStateLoaded(state);
      const nextPhotos = [...(cur.photos || [])];
      for (const file of files.slice(0, 8)) {
        try {
          const idx = nextPhotos.length + 1;
          const compressed = await compressImageFileToJpeg(file, { itemNumber: idx });
          const b64 = await new Promise((resolve) => {
            const reader = new FileReader();
            reader.onload = () => resolve(String(reader.result || ''));
            reader.onerror = () => resolve('');
            reader.readAsDataURL(compressed.blob);
          });
          nextPhotos.push({
            id: `demo_real_${Date.now()}_${idx}`,
            itemNumber: idx,
            fileName: `Comprobante_Real_N${idx}.jpg`,
            base64: b64.split(',')[1] || '',
            previewUrl: b64,
            sizeBytes: compressed.blob.size,
            isSample: false,
          });
        } catch (err) {
          showToast(err?.message || 'No se pudo comprimir la foto');
        }
      }
      updateDemoState(state, setState, (d) => ({ ...d, photos: nextPhotos }));
      showToast(`${files.length} foto(s) comprimida(s) para PDF Documentos`);
    });
  }

  demoRoot.querySelectorAll('[data-demo-remove-photo]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const pid = btn.dataset.demoRemovePhoto;
      updateDemoState(state, setState, (d) => ({
        ...d,
        photos: (d.photos || []).filter((p) => p.id !== pid),
      }));
    });
  });

  const monthInput = demoRoot.querySelector('#demo-rep-month');
  if (monthInput) {
    monthInput.addEventListener('change', () => {
      const ym = String(monthInput.value || '').trim();
      if (!/^\d{4}-\d{2}$/.test(ym)) return;
      updateDemoState(state, setState, (d) =>
        upsertDemoReport(d, { items: d.report?.items || [], periodMonth: ym })
      );
      showToast(`Mes de rendición fijado en ${formatExpensePeriodMonthLabel(ym)}`);
    });
  }

  function buildDemoReportAuthPayload(rep) {
    return {
      status: rep.authStatus || '',
      accountingStatus: rep.accountingStatus || '',
      financeStatus: rep.financeStatus || '',
      rendicionNumber: rep.rendicionNumber || '',
      approverName: rep.approverName || '',
      approverEmail: rep.approverEmail || '',
      approverSignatureDataUrl: rep.approverSignatureDataUrl || '',
      resolvedDateIso: rep.resolvedDateIso || '',
      accountingHeadName: rep.accountingHeadName || '',
      accountingSignatureDataUrl: rep.accountingSignatureDataUrl || '',
      accountingResolvedDateIso: rep.accountingResolvedDateIso || '',
      financeHeadName: rep.financeHeadName || '',
      financeSignatureDataUrl: '',
      financeResolvedDateIso: rep.financeResolvedDateIso || rep.financeApprovedDateIso || '',
      settlementType: rep.settlementType || '',
      returnStatus: rep.returnStatus || '',
      returnRequestedAmount: rep.returnRequestedAmount || 0,
      returnWorkerSignatureDataUrl: rep.returnWorkerSignatureDataUrl || '',
      returnReceiptDataUrl: rep.returnReceiptDataUrl || '',
      returnDateIso: rep.returnDateIso || '',
      reimbursementAmount: rep.reimbursementAmount || 0,
      reimbursementReceiptDataUrl: rep.reimbursementReceiptDataUrl || '',
      reimbursementDateIso: rep.reimbursementDateIso || '',
      accountingArchiveStatus: rep.accountingArchiveStatus || '',
      resolutionComment: rep.rejectionComment || '',
    };
  }

  async function buildDemoReportPdfs(demo) {
    const rep = demo.report;
    if (!rep) return [];
    const authPayload = buildDemoReportAuthPayload(rep);
    return buildRendicionPdfPackage({
      report: rep,
      authorization: authPayload,
      photos: demo.photos || [],
      signatureDataUrl: rep.workerSignatureDataUrl || '',
      supervisorSignatureDataUrl: rep.approverSignatureDataUrl || '',
      accountingSignatureDataUrl: rep.accountingSignatureDataUrl || '',
      financeSignatureDataUrl: '',
      isDemo: true,
    });
  }

  async function sendDemoAdvanceEmail(stage, demo) {
    const recipient = normalizeEmail(demoRoot.querySelector('#demo-test-email')?.value || demo.testEmail);
    if (!recipient || !recipient.includes('@')) {
      showToast('Configura un correo destino de prueba válido');
      return;
    }
    const adv = demo.advance;
    if (!adv) return;
    const dispatchId = generateDemoDispatchId('ANTICIPO');
    const pdfBundle = await buildAnticipoFirmasPdfBlob({ advance: adv, isDemo: true });
    const stageLabel =
      stage === 'accounting'
        ? 'Contabilidad (Depósito Finanzas · Pendiente 3ª firma)'
        : 'Finanzas (2 firmas · V°B° Supervisor)';
    await enqueueDispatchItem({
      idRendicion: dispatchId,
      docType: 'ANTICIPO',
      advanceStage: stage,
      sourceRecordId: adv.id,
      isDemo: true,
      requesterUid: state.userUid || 'demo',
      nombreTrabajador: adv.requesterName,
      correoTrabajador: recipient,
      proyecto: adv.projectName,
      correoDestino: recipient,
      ccEmails: recipient,
      asunto: `[PRUEBA DEMO] [${dispatchId}] Solicitud de Anticipo PDF (${stageLabel}) - ${adv.requesterName} - ${adv.projectName}`,
      resumen: {
        amount: adv.amount,
        totalAmount: adv.amount,
        reason: adv.reason,
        submissionDate: adv.requestedDateIso || currentTodayDateKey(),
        workerRut: adv.requesterRut || demo.workerRut || '',
        workerRole: adv.requesterRole || demo.workerRole || '',
        customMessage: `Etapa Demo ADM-FO-06: ${stageLabel} · Proyecto ${adv.projectName}`,
        montoTotal: adv.amount,
        motivo: adv.reason,
        proyecto: adv.projectName,
        etapa: stageLabel,
        isDemo: true,
      },
      pdfs: [pdfBundle],
      fotos: [],
    });

    updateDemoState(state, setState, (d) =>
      stage === 'accounting'
        ? markDemoAdvanceSentToAccounting(d, dispatchId)
        : markDemoAdvanceSentToFinance(d, dispatchId)
    );

    if (isSimulatedOfflineMode() || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
      showToast(OFFLINE_SAVED_NOTICE);
    } else {
      showToast(`Enviando PDF Anticipo ${dispatchId} vía Vercel + Resend…`);
      triggerQueue();
    }
  }

  async function sendDemoReportEmail(stage, demo) {
    const recipient = normalizeEmail(demoRoot.querySelector('#demo-test-email')?.value || demo.testEmail);
    if (!recipient || !recipient.includes('@')) {
      showToast('Configura un correo destino de prueba válido');
      return;
    }
    const rep = demo.report;
    if (!rep) return;
    const dispatchId = generateDemoDispatchId('RENDICION');
    const canonicalStageMap = {
      accounting: 'accounting_conform',
      finance: 'finance_review',
      worker_return: 'worker_return',
      archive: 'accounting_archive',
      final: 'accounting_archive',
    };
    const canonicalStage = canonicalStageMap[stage] || stage || 'supervisor_vb';
    let pdfs = await buildDemoReportPdfs(demo);
    if (canonicalStage === 'accounting_archive' || canonicalStage === 'worker_return') {
      const authPayload = buildDemoReportAuthPayload(rep);
      pdfs = await buildMonthlyArchivePdfPackage({
        primaryReport: rep,
        primaryAuth: authPayload,
        primaryPdfFiles: pdfs,
        allAuthorizations: [],
        allAdvances: demo.advance ? [demo.advance] : [],
        photosByReportId: { [rep.id]: demo.photos || [] },
        signatureDataUrl: rep.workerSignatureDataUrl || '',
        isDemo: true,
      });
    }
    const stageLabel =
      canonicalStage === 'accounting_conform'
        ? 'Contabilidad (Etapa 5 · 3ª firma)'
        : canonicalStage === 'finance_review'
          ? 'Finanzas (Etapa 6 · 3 firmas)'
          : canonicalStage === 'worker_return'
            ? 'Devolución Completada → Archivo Contabilidad (CC Finanzas)'
            : 'Archivo Mensual Contabilidad (Etapa 8)';
    const repTotal = (rep.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
    const effectiveAdvance =
      Number(rep.advanceAmount) > 0
        ? Number(rep.advanceAmount)
        : Number(rep.appliedFromWallet) > 0
          ? Number(rep.appliedFromWallet)
          : Number(demo.wallet?.balanceClp || 0);
    const diffAmount = repTotal - effectiveAdvance;
    const diffLabel =
      diffAmount > 0.5
        ? 'Saldo a reembolsar al trabajador'
        : diffAmount < -0.5
          ? 'Saldo a devolver / remanente en billetera'
          : 'Sin diferencia';
    const canonicalItems = (rep.items || []).map((it) => ({
      date: it.date || '',
      docType: it.docType || 'Boleta',
      docNumber: it.docNumber || '',
      vendor: it.vendor || '',
      category: it.category || '',
      description: it.description || '',
      amount: Number(it.amount) || 0,
    }));
    await enqueueDispatchItem({
      idRendicion: dispatchId,
      docType: 'RENDICION',
      rendicionStage: canonicalStage,
      sourceRecordId: rep.id,
      isDemo: true,
      requesterUid: state.userUid || 'demo',
      nombreTrabajador: rep.workerName,
      correoTrabajador: recipient,
      proyecto: rep.projectName,
      correoDestino: recipient,
      ccEmails: recipient,
      asunto: `[PRUEBA DEMO] [${rep.rendicionNumber || dispatchId}] ${stageLabel} · ${rep.projectName}`,
      resumen: {
        rendicionNumber: rep.rendicionNumber || '',
        workerRut: rep.workerRut || demo.workerRut || '',
        workerRole: rep.workerRole || demo.workerRole || '',
        periodFrom: rep.periodFrom || currentTodayDateKey(),
        periodTo: rep.periodTo || currentTodayDateKey(),
        submissionDate: rep.submissionDate || currentTodayDateKey(),
        totalAmount: repTotal,
        advanceAmount: effectiveAdvance,
        differenceAmount: diffAmount,
        differenceLabel: diffLabel,
        itemCount: canonicalItems.length,
        items: canonicalItems,
        customMessage: `Etapa Demo ADM-PR-02: ${stageLabel} · ${pdfs.length} PDF(s) adjunto(s).`,
        montoTotal: repTotal,
        anticipoAplicado: effectiveAdvance,
        saldoRestanteBilletera: rep.remainingWalletBalance || 0,
        montoAReembolsar: rep.reimbursableDifference || 0,
        cantidadDocumentos: canonicalItems.length,
        cantidadFotos: (demo.photos || []).length,
        etapa: stageLabel,
        isDemo: true,
      },
      pdfs,
      fotos: [],
    });

    updateDemoState(state, setState, (d) => {
      if (stage === 'accounting') return markDemoReportSentToAccounting(d, dispatchId);
      if (stage === 'finance') return markDemoReportSentToFinance(d, dispatchId);
      if (stage === 'archive' || stage === 'worker_return') return markDemoReportSentToArchive(d, dispatchId);
      return {
        ...d,
        report: {
          ...d.report,
          sentStatus: isSimulatedOfflineMode() ? 'EN_COLA' : 'ENVIADO',
          dispatchId,
        },
      };
    });

    if (isSimulatedOfflineMode() || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
      showToast(OFFLINE_SAVED_NOTICE);
    } else {
      showToast(`Enviando rendición ${dispatchId} (${pdfs.length} PDFs)…`);
      triggerQueue();
    }
  }

  demoRoot.querySelectorAll('[data-demo-action]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const act = btn.dataset.demoAction;
      const demo = ensureDemoStateLoaded(state);

      if (act === 'save-test-email') {
        const clean = normalizeEmail(demoRoot.querySelector('#demo-test-email')?.value || '');
        if (!clean || !clean.includes('@')) return showToast('Ingresa un correo válido');
        updateDemoState(state, setState, (d) => ({ ...d, testEmail: clean }));
        return showToast(`Correo de prueba actualizado: ${clean}`);
      }

      if (act === 'reset-sandbox') {
        setSimulatedOfflineMode(false);
        await clearDemoOutboxItems().catch(() => {});
        const fresh = clearDemoSandboxState(getDemoDefaults(state));
        setState({ expenseDemoSandbox: fresh });
        return showToast('Sandbox Demo y cola de prueba reiniciados a $0');
      }

      if (act === 'clear-rejections') {
        return updateDemoState(state, setState, (d) => ({ ...d, rejectionNotices: [] }));
      }

      if (act === 'retry-outbox') {
        if (isSimulatedOfflineMode()) return showToast('Desactiva "Simular sin señal" para despachar la cola');
        showToast('Procesando cola de envío…');
        return triggerQueue();
      }

      // --- BLOQUE A ---
      if (act === 'adv-rewind') {
        updateDemoState(state, setState, (d) => rewindDemoAdvanceStep(d));
        return showToast('Retrocediste 1 paso en Bloque A');
      }

      if (act === 'adv-create-sign' || act === 'adv-create-quick') {
        const amount = Number(demoRoot.querySelector('#demo-adv-amount')?.value || 150000);
        const projectName = String(demoRoot.querySelector('#demo-adv-project')?.value || demo.defaultProjectName).trim();
        const reason = String(demoRoot.querySelector('#demo-adv-reason')?.value || '').trim();
        const testEmail = normalizeEmail(demoRoot.querySelector('#demo-test-email')?.value || demo.testEmail);
        if (!testEmail || !testEmail.includes('@')) return showToast('Configura un correo de prueba válido');
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) =>
            createDemoAdvance(d, { amount, projectName, reason, requesterSignatureDataUrl: sigUrl, testEmail })
          );
          showToast('Anticipo creado. Continúa en Paso 2 (Supervisor).');
        };
        if (act === 'adv-create-quick') return finish(buildSampleSignatureDataUrl(demo.workerName));
        return openDemoSignatureModal('Firma Solicitante (Demo)', 'Dibuja la firma del trabajador para ADM-FO-06.', demo.workerName, finish);
      }

      if (act === 'adv-sup-approve' || act === 'adv-sup-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => supervisorApproveDemoAdvance(d, { approverSignatureDataUrl: sigUrl }));
          showToast('Aprobado por Supervisor (2 firmas).');
        };
        if (act === 'adv-sup-quick') return finish(buildSampleSignatureDataUrl('Supervisor Demo'));
        return openDemoSignatureModal('Firma Supervisor (2ª firma)', 'Dibuja la firma del supervisor.', 'Supervisor Demo', finish);
      }

      if (act === 'adv-send-finance') return sendDemoAdvanceEmail('finance', demo);
      if (act === 'adv-skip-finance-email') {
        updateDemoState(state, setState, (d) => markDemoAdvanceSentToFinance(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: avanzaste a Bandeja de Finanzas (Paso 4)');
      }

      if (act === 'adv-fin-quick' && demo.advance) {
        updateDemoState(state, setState, (d) => financeApproveDemoAdvance(d));
        return showToast(`Depósito Finanzas aprobado (+${formatClpCurrency(demo.advance.amount || 0)} abonado en Billetera Demo)`);
      }
      if (act === 'adv-fin-approve' && demo.advance) {
        return openDemoTransferProofModal({
          title: 'Comprobante de Depósito Finanzas (Demo)',
          subtitle: 'Finanzas no firma el PDF: adjunta el comprobante bancario del depósito para abonar la Billetera Demo y derivar a Contabilidad.',
          amount: demo.advance.amount,
          defaultNote: `Transferencia anticipo ${demo.advance.projectName}`,
          onConfirm: ({ dataUrl, dateIso, note }) => {
            updateDemoState(state, setState, (d) =>
              financeApproveDemoAdvance(d, {
                transferReceiptDataUrl: dataUrl,
                transferDateIso: dateIso,
                transferNote: note,
              })
            );
            showToast(`Depósito guardado y abonado (+${formatClpCurrency(demo.advance.amount)} en Billetera Demo)`);
          },
        });
      }

      if (act === 'adv-send-accounting') return sendDemoAdvanceEmail('accounting', demo);
      if (act === 'adv-skip-accounting-email') {
        updateDemoState(state, setState, (d) => markDemoAdvanceSentToAccounting(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: avanzaste a Contabilidad (Paso 5)');
      }

      if (act === 'adv-acc-approve' || act === 'adv-acc-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) =>
            accountingApproveAndCreditDemoAdvance(d, { accountingSignatureDataUrl: sigUrl })
          );
          showToast('3ª firma de Contabilidad estampada. Anticipo contabilizado y cerrado.');
        };
        if (act === 'adv-acc-quick') return finish(buildSampleSignatureDataUrl('Jefa Contabilidad Demo'));
        return openDemoSignatureModal(
          '3ª Firma Contabilidad (ADM-FO-06)',
          'Estampa la firma de recepción y cierre de Contabilidad.',
          'Jefa Contabilidad Demo',
          finish
        );
      }

      if (act === 'adv-reject-sup' || act === 'adv-reject-fin' || act === 'adv-reject-acc') {
        const stage = act === 'adv-reject-acc' ? 'CONTABILIDAD' : act === 'adv-reject-fin' ? 'FINANZAS' : 'SUPERVISOR';
        return openDemoRejectionReasonModal(
          `Rechazar Anticipo (${stage})`,
          `Monto o motivo observado en ${stage}`,
          (comment) => {
            updateDemoState(state, setState, (d) => rejectDemoAdvanceAtStage(d, { stage, comment }));
            showToast(`Rechazo en ${stage} notificado a toda la cadena`);
          }
        );
      }

      if (act === 'adv-download-pdf' && demo.advance) {
        const pdfBundle = await buildAnticipoFirmasPdfBlob({ advance: demo.advance, isDemo: true });
        return shareOrDownloadPdfBundles([pdfBundle]);
      }

      // --- BLOQUE B (ADM-PR-02) ---
      if (act === 'rep-rewind') {
        updateDemoState(state, setState, (d) => rewindDemoReportStep(d));
        return showToast('Retrocediste 1 paso en Bloque B');
      }

      if (act === 'rep-load-sample') {
        const today = currentTodayDateKey();
        const items = buildDefaultDemoExpenseItems(today);
        const samplePhotos = [];
        for (let i = 0; i < items.length; i++) {
          samplePhotos.push(
            await buildSampleReceiptPhotoJpeg({
              itemNumber: i + 1,
              vendor: items[i].vendor,
              category: items[i].category,
              amount: items[i].amount,
              dateIso: items[i].date,
              docNumber: items[i].docNumber,
            })
          );
        }
        updateDemoState(state, setState, (d) => ({
          ...upsertDemoReport(d, { items }),
          photos: samplePhotos,
        }));
        return showToast('2 boletas + 2 fotos JPEG (0.72) cargadas');
      }

      if (act === 'rep-autofill-photos' && demo.report) {
        const items = demo.report.items || [];
        const existing = [...(demo.photos || [])];
        for (let i = existing.length; i < items.length; i++) {
          const it = items[i];
          existing.push(
            await buildSampleReceiptPhotoJpeg({
              itemNumber: i + 1,
              vendor: it.vendor,
              category: it.category,
              amount: it.amount,
              dateIso: it.date,
              docNumber: it.docNumber,
            })
          );
        }
        updateDemoState(state, setState, (d) => ({ ...d, photos: existing }));
        return showToast('Fotos faltantes generadas para cumplir requisito ADM-PR-02');
      }

      if (act === 'rep-add-manual') {
        return openDemoRealisticItemModal(state, setState, null);
      }

      if (act === 'rep-submit-sign' || act === 'rep-submit-quick') {
        const itemsCount = demo.report?.items?.length || 0;
        const photosCount = demo.photos?.length || 0;
        if (itemsCount === 0 || photosCount < itemsCount) {
          return showToast('Adjunta al menos 1 fotografía por documento antes de enviar');
        }
        const hasFuture = (demo.report?.items || []).some(
          (it) =>
            classifyExpenseItemMonth(it.date, demo.report?.periodFrom, demo.report?.periodTo) ===
            EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED
        );
        if (hasFuture) {
          return showToast('No se permiten boletas de meses posteriores al mes rendido');
        }
        const finish = (sigUrl) => {
          const next = updateDemoState(state, setState, (d) => {
            const upserted = upsertDemoReport(d, { items: d.report?.items || [], workerSignatureDataUrl: sigUrl });
            return submitDemoReportForApproval(upserted);
          });
          showToast(
            `Rendición ${next.report?.rendicionNumber || ''} enviada a V°B° Supervisor (Paso 7)`
          );
        };
        if (act === 'rep-submit-quick') return finish(buildSampleSignatureDataUrl(demo.workerName));
        return openDemoSignatureModal('Firma Trabajador (Rendición)', 'Dibuja tu firma para ADM-FO-04 v02.', demo.workerName, finish);
      }

      if (act === 'rep-sup-approve' || act === 'rep-sup-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => supervisorApproveDemoReport(d, { approverSignatureDataUrl: sigUrl }));
          showToast('Supervisor V°B° firmado (sin descontar aún). Sigue Contabilidad.');
        };
        if (act === 'rep-sup-quick') return finish(buildSampleSignatureDataUrl('Supervisor Demo'));
        return openDemoSignatureModal('Firma Supervisor V°B°', 'Dibuja la firma del supervisor.', 'Supervisor Demo', finish);
      }

      if (act === 'rep-send-accounting') return sendDemoReportEmail('accounting', demo);
      if (act === 'rep-skip-accounting-email') {
        updateDemoState(state, setState, (d) => markDemoReportSentToAccounting(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: pasó a Bandeja Contabilidad (Paso 8 · Etapa 5)');
      }

      if (act === 'rep-acc-approve' || act === 'rep-acc-quick') {
        const finish = (sigUrl) => {
          const next = updateDemoState(state, setState, (d) =>
            accountingApproveDemoReport(d, { accountingSignatureDataUrl: sigUrl })
          );
          showToast(
            `Contabilidad Conforme (3ª firma) · ${next.report?.rendicionNumber || 'DEMO-REN'} listo para Finanzas`
          );
        };
        if (act === 'rep-acc-quick') return finish(buildSampleSignatureDataUrl('Jefa Contabilidad Demo'));
        return openDemoSignatureModal(
          '3ª Firma Contabilidad (ADM-FO-04)',
          'Estampa la firma de recepción conforme de Contabilidad (Etapa 5).',
          'Jefa Contabilidad Demo',
          finish
        );
      }

      if (act === 'rep-send-finance') return sendDemoReportEmail('finance', demo);
      if (act === 'rep-skip-finance-email') {
        updateDemoState(state, setState, (d) => markDemoReportSentToFinance(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: pasó a Jefa de Finanzas (Paso 9 · Etapa 6)');
      }

      if (act === 'rep-fin-quick-reimb' || act === 'rep-fin-approve-exact' || act === 'rep-fin-approve-keep' || act === 'rep-fin-approve-return') {
        const choice = act === 'rep-fin-approve-return' ? 'DEVOLUCION' : 'MANTENER_EN_BILLETERA';
        const next = updateDemoState(state, setState, (d) =>
          financeApproveAndDebitDemoReport(d, {
            underSpendChoice: choice,
          })
        );
        return showToast(
          `Finanzas aprobó (-${formatClpCurrency(next.report?.debitedAmount || 0)}) · ${next.report?.settlementType || 'OK'}`
        );
      }

      if (act === 'rep-fin-approve-reimb' && demo.report) {
        const total = (demo.report.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
        const diff = Math.max(0, total - (Number(demo.wallet?.balanceClp) || 0));
        return openDemoTransferProofModal({
          title: 'Comprobante Reembolso Finanzas (Demo)',
          subtitle: 'Finanzas no firma el PDF: adjunta comprobante bancario del reembolso al trabajador para generar _reembolso.pdf y descontar billetera.',
          amount: diff,
          defaultNote: `Reembolso ${demo.report.rendicionNumber || demo.report.id}`,
          onConfirm: ({ dataUrl, dateIso }) => {
            const next = updateDemoState(state, setState, (d) =>
              financeApproveAndDebitDemoReport(d, {
                reimbursementReceiptDataUrl: dataUrl,
                reimbursementDateIso: dateIso,
              })
            );
            showToast(`Finanzas aprobó con Reembolso (-${formatClpCurrency(next.report?.debitedAmount || 0)})`);
          },
        });
      }

      if (act === 'rep-worker-return-quick') {
        const next = updateDemoState(state, setState, (d) =>
          submitDemoReturnProof(d, {
            returnWorkerSignatureDataUrl: buildSampleSignatureDataUrl(demo.workerName),
          })
        );
        await sendDemoReportEmail('worker_return', next);
        return showToast('Devolución firmada + comprobante enviado directo a Contabilidad (CC Finanzas)');
      }

      if (act === 'rep-worker-return-proof' && demo.report) {
        const retAmt = demo.report.returnRequestedAmount || demo.report.remainingWalletBalance || 0;
        return openDemoTransferProofModal({
          title: 'Comprobante Devolución Trabajador (Demo)',
          subtitle: 'Adjunta comprobante de transferencia del saldo devuelto para enviar directo a Archivo Contabilidad (CC Finanzas).',
          amount: retAmt,
          defaultNote: `Devolución saldo ${demo.report.rendicionNumber || ''}`,
          onConfirm: ({ dataUrl, dateIso }) => {
            openDemoSignatureModal('Firma Devolución Trabajador', 'Firma el formulario de devolución ADM-PR-02.', demo.workerName, async (sigUrl) => {
              const next = updateDemoState(state, setState, (d) =>
                submitDemoReturnProof(d, {
                  returnWorkerSignatureDataUrl: sigUrl,
                  returnReceiptDataUrl: dataUrl,
                  returnDateIso: dateIso,
                })
              );
              await sendDemoReportEmail('worker_return', next);
              showToast('Devolución firmada y enviada directo a Archivo Contabilidad (CC Finanzas)');
            });
          },
        });
      }

      if (act === 'rep-send-archive') return sendDemoReportEmail('archive', demo);
      if (act === 'rep-skip-archive-email') {
        updateDemoState(state, setState, (d) => markDemoReportSentToArchive(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: en Bandeja Contabilidad Archivo (Paso 10 · Etapa 8)');
      }

      if (act === 'rep-acc-archive') {
        updateDemoState(state, setState, (d) => accountingArchiveAndCloseDemoReport(d));
        return showToast('✅ Rendición Archivada y Cerrada (Etapa 8 ADM-PR-02)');
      }

      if (act === 'rep-reject-sup' || act === 'rep-reject-fin' || act === 'rep-reject-acc') {
        const stage = act === 'rep-reject-acc' ? 'CONTABILIDAD' : act === 'rep-reject-fin' ? 'FINANZAS' : 'SUPERVISOR';
        return openDemoRejectionReasonModal(
          `Rechazar Rendición (${stage})`,
          `Boleta ilegible o DJ rechazada en ${stage}`,
          (comment) => {
            updateDemoState(state, setState, (d) => rejectDemoReportAtStage(d, { stage, comment }));
            showToast(`Rendición rechazada en ${stage} (sin descuento en billetera)`);
          }
        );
      }

      if (act === 'rep-send-final') return sendDemoReportEmail('final', demo);

      if (act === 'rep-start-another') {
        updateDemoState(state, setState, (d) => startNewDemoReportKeepingWallet(d));
        return showToast('Listo para nueva rendición usando el saldo remanente');
      }

      if (act === 'rep-download-pdf' && demo.report) {
        const pdfs = await buildDemoReportPdfs(demo);
        return shareOrDownloadPdfBundles(pdfs);
      }
    });
  });
}
