import {
  EXPENSE_CATEGORIES,
  EXPENSE_DOCUMENT_TYPES,
  computeWalletApplication,
  currentTodayDateKey,
  formatClpCurrency,
  normalizeEmail,
  normalizeExpenseReportItem,
} from './models.js';
import {
  accountingApproveAndCreditDemoAdvance,
  accountingApproveAndDebitDemoReport,
  buildDefaultDemoExpenseItems,
  buildSampleReceiptPhotoJpeg,
  buildSampleSignatureDataUrl,
  clearDemoSandboxState,
  computeCurrentDemoStep,
  createDemoAdvance,
  financeApproveDemoAdvance,
  financeApproveDemoReport,
  generateDemoDispatchId,
  jumpToDemoStep,
  loadDemoSandboxState,
  markDemoAdvanceSentToAccounting,
  markDemoAdvanceSentToFinance,
  markDemoReportSentToAccounting,
  markDemoReportSentToFinance,
  recordDemoDispatchLog,
  rejectDemoAdvanceAtStage,
  rejectDemoReportAtStage,
  rewindDemoAdvanceStep,
  rewindDemoReportStep,
  saveDemoSandboxState,
  startNewDemoReportKeepingWallet,
  submitDemoReportForApproval,
  supervisorApproveDemoAdvance,
  supervisorApproveDemoReport,
  upsertDemoReport,
} from './expense-demo.js';
import { buildExpenseAdvanceExcelFile, downloadExpenseAdvanceExcelBlob } from './expense-advance-excel.js';
import { buildExpenseReportExcelFile, defaultExpenseReportFileName } from './expense-report-excel.js';
import {
  OFFLINE_SAVED_NOTICE,
  clearDemoOutboxItems,
  compressImageFileToJpeg,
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
        <label for="demo-rej-reason">Motivo del rechazo (se notificará a toda la cadena)</label>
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

function openDemoRealisticItemModal(state, setState, existingItem = null) {
  const init = existingItem || normalizeExpenseReportItem({
    date: currentTodayDateKey(),
    docType: 'Boleta',
    docNumber: '',
    vendor: '',
    category: 'Alimentación',
    description: '',
    amount: 0,
    hasReceipt: true,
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
      <div class="field" style="margin-bottom:0;">
        <label for="demo-it-docnum">N° de documento (opcional · columna oculta D en Excel)</label>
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
        <span>¿Adjunta respaldo? (boleta o factura)</span>
      </label>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="demo-it-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="demo-it-save">${existingItem ? 'Guardar cambios' : 'Agregar documento'}</button>
      </div>
    </div>
  `;

  openModal(existingItem ? 'Editar documento (Demo)' : 'Agregar documento (Demo)', bodyHtml, (body, close) => {
    body.querySelector('#demo-it-cancel')?.addEventListener('click', close);
    body.querySelector('#demo-it-save')?.addEventListener('click', () => {
      const amount = Number(String(body.querySelector('#demo-it-amount')?.value || '').replace(/[^0-9]/g, '')) || 0;
      const vendor = body.querySelector('#demo-it-vendor')?.value.trim() || '';
      const description = body.querySelector('#demo-it-desc')?.value.trim() || '';
      if (amount <= 0 && !vendor && !description) {
        return showToast('Ingresa un monto o detalle del gasto');
      }
      const nextItem = normalizeExpenseReportItem({
        id: existingItem ? existingItem.id : `demo_manual_${Date.now()}`,
        date: body.querySelector('#demo-it-date')?.value || currentTodayDateKey(),
        docType: body.querySelector('#demo-it-doctype')?.value || 'Boleta',
        docNumber: body.querySelector('#demo-it-docnum')?.value.trim() || '',
        vendor: vendor || 'Comercio Demo',
        category: body.querySelector('#demo-it-cat')?.value || 'Otros',
        description,
        amount,
        hasReceipt: Boolean(body.querySelector('#demo-it-receipt')?.checked),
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
    APROBADA_SUPERVISOR_POR_ENVIAR: { label: 'Paso 3 · Listo p/ enviar a Finanzas', cls: 'badge-blue' },
    ENVIADA_A_FINANZAS: { label: 'Paso 4 · En Bandeja Finanzas', cls: 'badge-blue' },
    APROBADA_FINANZAS_POR_ENVIAR: { label: 'Paso 4b · Listo p/ enviar a Contabilidad', cls: 'badge-blue' },
    ENVIADA_A_CONTABILIDAD: { label: 'Paso 5 · En Bandeja Contabilidad', cls: 'badge-blue' },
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
    BORRADOR: { label: 'Paso 6 · Borrador (editable)', cls: 'badge-gray' },
    PENDIENTE_SUPERVISOR: { label: 'Paso 7 · Revisión Supervisor', cls: 'badge-amber' },
    APROBADA_SUPERVISOR_POR_ENVIAR: { label: 'Paso 7b · Enviar a Finanzas', cls: 'badge-blue' },
    ENVIADA_A_FINANZAS: { label: 'Paso 8 · Revisión Finanzas', cls: 'badge-blue' },
    APROBADA_FINANZAS_POR_ENVIAR: { label: 'Paso 8b · Enviar a Contabilidad', cls: 'badge-blue' },
    ENVIADA_A_CONTABILIDAD: { label: 'Paso 9 · Revisión Contabilidad', cls: 'badge-blue' },
    CONTABILIZADA_APROBADA: { label: '✅ Contabilizada y Descontada', cls: 'badge-green' },
    RECHAZADA_SUPERVISOR: { label: '❌ Rechazada por Supervisor', cls: 'badge-red' },
    RECHAZADA_FINANZAS: { label: '❌ Rechazada por Finanzas', cls: 'badge-red' },
    RECHAZADA_CONTABILIDAD: { label: '❌ Rechazada por Contabilidad', cls: 'badge-red' },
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
    { n: 4, label: '4. Fin. Ant.' },
    { n: 5, label: '5. Cont. (+$)' },
    { n: 6, label: '6. Boletas' },
    { n: 7, label: '7. Sup. Rend.' },
    { n: 8, label: '8. Fin. Rend.' },
    { n: 9, label: '9. Cont. (-$)' },
  ];

  const repTotal = rep ? (rep.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0) : 0;
  const liveWalletApp = computeWalletApplication(wallet.balanceClp || 0, repTotal);
  const repIsFinal = rep?.authStatus === 'CONTABILIZADA_APROBADA';
  const repCanEditItems = !rep || rep.authStatus === 'BORRADOR' || String(rep.authStatus || '').startsWith('RECHAZADA_');

  return `
    <div class="exp-demo-wrap" data-demo-root="1">
      <div class="exp-demo-banner">
        <div class="exp-demo-banner-head">
          <span class="exp-demo-pill">🧪 MODO TEST · SOLO PLATINUM</span>
          <button type="button" class="btn btn-danger btn-sm" data-demo-action="reset-sandbox">↺ Reiniciar Demo ($0)</button>
        </div>
        <p class="exp-demo-banner-desc">
          Simulador integral en 1 usuario con <strong>cadena completa (Trabajador → Supervisor → Finanzas → Contabilidad)</strong>, retroceso libre de pasos y opción de saltar correos. Los correos reales van SOLO a tu correo de prueba con prefijo <code>[PRUEBA DEMO]</code>.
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

      <!-- 9-step clickable tracker (tap completed steps to jump back) -->
      <div class="exp-demo-stepper" role="navigation" aria-label="Progreso de prueba (toca un paso anterior para volver)">
        ${steps
          .map((s) => {
            const done = s.n < currentStep || (s.n === 9 && repIsFinal);
            const active = s.n === currentStep && !done;
            const clickable = done;
            return `<button type="button" class="exp-demo-step-pill ${done ? 'is-done' : active ? 'is-active' : ''}" ${
              clickable ? `data-demo-jump-step="${s.n}" title="Volver al paso ${s.n}"` : 'disabled'
            }>${done ? '↩ ' : ''}${esc(s.label)}</button>`;
          })
          .join('')}
      </div>
      <div class="muted" style="font-size:11.5px;margin-top:-6px;padding:0 4px;">
        💡 Toca cualquier paso completado (verde) arriba o usa <strong>↩️ Paso anterior</strong> para regresar y probar rechazos u otras variables sin perder tu sesión.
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
            : `<div class="muted" style="font-size:12px;color:rgba(255,255,255,0.82);margin-top:6px;">Saldo inicial $0. Completa el Bloque A hasta Contabilidad (Paso 5) para abonar fondos demo.</div>`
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

      <!-- BLOQUE A: ANTICIPO 4 ETAPAS (Pasos 1-5) -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h3>Bloque A · Ruta de Anticipo (Pasos 1 al 5)</h3>
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
            ${adv ? buildDemoAdvanceStatusBadge(adv.status) : '<span class="badge badge-gray">Paso 1 · Crear solicitud</span>'}
            ${
              adv
                ? `<button type="button" class="btn btn-secondary btn-sm" data-demo-action="adv-rewind">↩️ Paso anterior</button>`
                : ''
            }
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
                  Firmas: Trabajador ✅ · Supervisor ${adv.approverSignatureDataUrl ? '✅' : '⏳'} · Finanzas ${adv.financeSignatureDataUrl ? '✅' : '⏳'} · Contabilidad ${adv.walletCredited ? '✅' : '⏳'}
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
                      <button type="button" class="btn btn-primary" data-demo-action="adv-send-finance">📧 3. Enviar correo a Finanzas (Excel 2 firmas)</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="adv-skip-finance-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-download-excel">📄 Ver Excel</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'ENVIADA_A_FINANZAS'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-fin-approve">✍️ 4a. Firmar Finanzas (3ª firma)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-fin-quick">⚡ Firmar rápido</button>
                      <button type="button" class="btn btn-danger" data-demo-action="adv-reject-fin">✕ Rechazar (Finanzas)</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'APROBADA_FINANZAS_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-send-accounting">📧 4b. Enviar correo a Contabilidad (Excel 3 firmas)</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="adv-skip-accounting-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="adv-download-excel">📄 Ver Excel 3 firmas</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'ENVIADA_A_CONTABILIDAD'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="adv-acc-approve">💰 5. Contabilizar y Abonar +${esc(formatClpCurrency(adv.amount))}</button>
                      <button type="button" class="btn btn-danger" data-demo-action="adv-reject-acc">✕ Rechazar (Contabilidad)</button>
                    `
                    : ''
                }
                ${
                  adv.status === 'CONTABILIZADA_APROBADA'
                    ? `
                      <div class="muted" style="font-size:12.5px;width:100%;">
                        ✅ Anticipo contabilizado y abonado en tu Billetera Demo. Continúa en el Bloque B (o usa <strong>↩️ Paso anterior</strong> para revertir el abono y probar otra ruta).
                      </div>
                      <button type="button" class="btn btn-tonal btn-sm" data-demo-action="adv-download-excel">📄 Descargar Excel Anticipo</button>
                    `
                    : ''
                }
              </div>
            `
        }
      </div>

      <!-- BLOQUE B: RENDICIÓN COMPLETA 4 ROLES (Pasos 6-9) -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h3>Bloque B · Rendición Completa (Pasos 6 al 9)</h3>
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
            ${rep ? buildDemoReportStatusBadge(rep.authStatus) : '<span class="badge badge-gray">Paso 6 · Sin boletas</span>'}
            ${
              rep && rep.authStatus !== 'BORRADOR'
                ? `<button type="button" class="btn btn-secondary btn-sm" data-demo-action="rep-rewind">↩️ Paso anterior</button>`
                : ''
            }
          </div>
        </div>

        ${
          rep && String(rep.authStatus || '').startsWith('RECHAZADA_')
            ? `<div class="exp-demo-stage-callout" style="border-color:var(--error);background:rgba(220,38,38,0.08);">
                <strong style="color:var(--error);">❌ Rendición rechazada (${esc(rep.authStatus.replace('RECHAZADA_', ''))})</strong>
                <div style="font-size:12px;">Motivo: ${esc(rep.rejectionComment || 'Sin detalle')}</div>
                <div class="muted" style="font-size:11.5px;">No se aplicó ningún descuento a tu Billetera Demo. Edita los documentos abajo y vuelve a enviar a Supervisor.</div>
              </div>`
            : ''
        }

        ${
          repCanEditItems
            ? `<div class="exp-demo-actions">
                <button type="button" class="btn btn-primary" data-demo-action="rep-load-sample">🧾 6. Cargar 2 boletas + 2 fotos ejemplo</button>
                <button type="button" class="btn btn-secondary" data-demo-action="rep-add-manual">+ Documento realista</button>
                <label class="btn btn-tonal" style="cursor:pointer;">
                  📷 Foto real (1200px 0.72)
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
                  .map(
                    (it, idx) => `
                  <div class="exp-demo-item-row">
                    <div style="min-width:0;flex:1;">
                      <strong>#${idx + 1} ${esc(it.vendor)}</strong> · ${esc(it.docType)} ${esc(it.docNumber || 'S/N')}
                      <div class="muted" style="font-size:11.5px;">${esc(it.date)} · ${esc(it.category)} · ${esc(it.description || 'Sin descripción')} ${it.hasReceipt ? '· 📎 Respaldo' : '· Sin respaldo'}</div>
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
                  </div>`
                  )
                  .join('')}
              </div>

              <div class="exp-demo-wallet-preview">
                <div><strong>Total rendido:</strong> ${esc(formatClpCurrency(repTotal))} · <strong>Saldo Billetera Demo actual:</strong> ${esc(formatClpCurrency(wallet.balanceClp || 0))}</div>
                ${
                  rep.walletDebited
                    ? `<div>✅ Descuento aplicado por Contabilidad: <strong>-${esc(formatClpCurrency(rep.debitedAmount))}</strong> · Remanente en billetera: <strong>${esc(formatClpCurrency(rep.remainingWalletBalance))}</strong>${
                        rep.reimbursableDifference > 0
                          ? ` · A reembolsar al trabajador: <strong>${esc(formatClpCurrency(rep.reimbursableDifference))}</strong>`
                          : ''
                      }</div>`
                    : `<div>⏳ <em>El descuento NO se aplica hasta aprobación de Contabilidad (Paso 9).</em> Proyección: se descontarán <strong>${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))}</strong>, quedarán <strong>${esc(formatClpCurrency(liveWalletApp.remainingWalletBalance))}</strong>${
                        liveWalletApp.reimbursableDifference > 0
                          ? ` y faltará reembolsar <strong>${esc(formatClpCurrency(liveWalletApp.reimbursableDifference))}</strong>`
                          : ''
                      }.</div>`
                }
                <div class="muted" style="font-size:11.5px;">
                  Firmas rendición: Trabajador ${rep.workerSignatureDataUrl ? '✅' : '⏳'} · Supervisor ${rep.approverSignatureDataUrl ? '✅' : '⏳'} · Finanzas ${rep.financeSignatureDataUrl ? '✅' : '⏳'} · Contabilidad ${rep.walletDebited ? '✅' : '⏳'}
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
                      <button type="button" class="btn btn-primary" data-demo-action="rep-submit-sign">✍️ 6b. Firmar y Enviar a Supervisor</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-submit-quick">⚡ Enviar con firma rápida</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'PENDIENTE_SUPERVISOR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-sup-approve">✍️ 7a. Aprobar y Firmar (Supervisor · sin descontar aún)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-sup-quick">⚡ Aprobar rápido</button>
                      <button type="button" class="btn btn-danger" data-demo-action="rep-reject-sup">✕ Rechazar (Supervisor)</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'APROBADA_SUPERVISOR_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-finance">📧 7b. Enviar correo a Finanzas (Excel + ${photos.length} foto/s)</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-skip-finance-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-excel">📄 Ver Excel</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'ENVIADA_A_FINANZAS'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-fin-approve">✍️ 8a. Firmar Finanzas (3ª firma · sin descontar aún)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-fin-quick">⚡ Firmar rápido</button>
                      <button type="button" class="btn btn-danger" data-demo-action="rep-reject-fin">✕ Rechazar (Finanzas)</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'APROBADA_FINANZAS_POR_ENVIAR'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-accounting">📧 8b. Enviar correo a Contabilidad (Excel + ${photos.length} foto/s)</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-skip-accounting-email">⏭️ Saltar correo y avanzar</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-excel">📄 Ver Excel</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'ENVIADA_A_CONTABILIDAD'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-acc-approve">💰 9. Contabilizar y Aplicar Descuento (-${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))})</button>
                      <button type="button" class="btn btn-danger" data-demo-action="rep-reject-acc">✕ Rechazar (Contabilidad)</button>
                    `
                    : ''
                }
                ${
                  rep.authStatus === 'CONTABILIZADA_APROBADA'
                    ? `
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-final">📧 Reenviar correo final (Excel + ${photos.length} foto/s)</button>
                      <button type="button" class="btn btn-tonal" data-demo-action="rep-download-excel">📄 Descargar Excel</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-start-another">➕ Nueva rendición con saldo restante (${esc(formatClpCurrency(wallet.balanceClp || 0))})</button>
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
        <div class="muted" style="font-size:12px;">Endpoint activo: <code>/api/send-rendicion</code></div>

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

  // Stepper click-to-rewind
  demoRoot.querySelectorAll('[data-demo-jump-step]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const target = Number(btn.dataset.demoJumpStep || 1);
      updateDemoState(state, setState, (d) => jumpToDemoStep(d, target));
      showToast(`Volviste al Paso ${target} (saldos Demo sincronizados)`);
    });
  });

  // Edit / Delete individual items in Bloque B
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
      for (const file of files.slice(0, 6)) {
        try {
          const compressed = await compressImageFileToJpeg(file);
          const idx = nextPhotos.length + 1;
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
      showToast(`${files.length} foto(s) comprimida(s) y adjuntada(s) al Demo`);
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

  async function sendDemoAdvanceEmail(stage, demo) {
    const recipient = normalizeEmail(demoRoot.querySelector('#demo-test-email')?.value || demo.testEmail);
    if (!recipient || !recipient.includes('@')) {
      showToast('Configura un correo destino de prueba válido');
      return;
    }
    const adv = demo.advance;
    if (!adv) return;
    const dispatchId = generateDemoDispatchId('ANTICIPO');
    const bundle = buildExpenseAdvanceExcelFile(adv);
    const stageLabel = stage === 'accounting' ? 'Contabilidad (3 firmas)' : 'Finanzas (2 firmas)';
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
      asunto: `[PRUEBA DEMO] [${dispatchId}] Solicitud de Anticipo (${stageLabel}) - ${adv.requesterName} - ${adv.projectName}`,
      resumen: {
        montoTotal: adv.amount,
        motivo: adv.reason,
        proyecto: adv.projectName,
        etapa: stageLabel,
        isDemo: true,
      },
      excelFileName: `DEMO_${stage}_${bundle.fileName}`,
      excelBlob: bundle.blob,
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
      showToast(`Enviando correo real ${dispatchId} vía Vercel + Resend…`);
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
    const bundle = buildExpenseReportExcelFile(rep, {
      signatureDataUrl: rep.workerSignatureDataUrl,
      supervisorSignatureDataUrl: rep.approverSignatureDataUrl,
      authorizationStatus: rep.authStatus,
      authorizationDateIso: rep.resolvedDateIso || currentTodayDateKey(),
      approverName: rep.approverName,
    });
    const photoPayloads = (demo.photos || []).map((ph) => {
      const bin = atob(ph.base64 || '');
      const bytes = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
      return {
        fileName: ph.fileName,
        blob: new Blob([bytes], { type: 'image/jpeg' }),
        sizeBytes: bytes.length,
      };
    });
    const stageLabel =
      stage === 'finance'
        ? 'Finanzas'
        : stage === 'accounting'
          ? 'Contabilidad'
          : 'Comprobante Final';
    await enqueueDispatchItem({
      idRendicion: dispatchId,
      docType: 'RENDICION',
      advanceStage: stage === 'final' ? '' : stage,
      sourceRecordId: rep.id,
      isDemo: true,
      requesterUid: state.userUid || 'demo',
      nombreTrabajador: rep.workerName,
      correoTrabajador: recipient,
      proyecto: rep.projectName,
      correoDestino: recipient,
      ccEmails: recipient,
      asunto: `[PRUEBA DEMO] [${dispatchId}] Rendición de cuentas (${stageLabel}) - ${rep.workerName} - ${rep.projectName}`,
      resumen: {
        montoTotal: (rep.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0),
        anticipoAplicado: rep.appliedFromWallet || 0,
        saldoRestanteBilletera: rep.remainingWalletBalance || 0,
        montoAReembolsar: rep.reimbursableDifference || 0,
        cantidadDocumentos: (rep.items || []).length,
        cantidadFotos: photoPayloads.length,
        etapa: stageLabel,
        detalle: (rep.items || []).map((it) => ({
          fecha: it.date,
          tipoDoc: it.docType,
          nroDoc: it.docNumber,
          proveedor: it.vendor,
          categoria: it.category,
          descripcion: it.description,
          monto: it.amount,
        })),
        isDemo: true,
      },
      excelFileName: `DEMO_${stage}_${defaultExpenseReportFileName(rep)}`,
      excelBlob: bundle.blob,
      fotos: photoPayloads,
    });

    updateDemoState(state, setState, (d) => {
      if (stage === 'finance') return markDemoReportSentToFinance(d, dispatchId);
      if (stage === 'accounting') return markDemoReportSentToAccounting(d, dispatchId);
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
      showToast(`Enviando rendición real ${dispatchId} (${photoPayloads.length} foto/s)…`);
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
        return openDemoSignatureModal('Firma Solicitante (Demo)', 'Dibuja la firma del trabajador para el anticipo.', demo.workerName, finish);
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

      if (act === 'adv-fin-approve' || act === 'adv-fin-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => financeApproveDemoAdvance(d, { financeSignatureDataUrl: sigUrl }));
          showToast('3ª firma (Finanzas) estampada.');
        };
        if (act === 'adv-fin-quick') return finish(buildSampleSignatureDataUrl('Jefa Finanzas Demo'));
        return openDemoSignatureModal('Firma Jefa de Finanzas (3ª firma)', 'Dibuja la firma de Finanzas.', 'Jefa Finanzas Demo', finish);
      }

      if (act === 'adv-send-accounting') return sendDemoAdvanceEmail('accounting', demo);
      if (act === 'adv-skip-accounting-email') {
        updateDemoState(state, setState, (d) => markDemoAdvanceSentToAccounting(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: avanzaste a Bandeja de Contabilidad (Paso 5)');
      }

      if (act === 'adv-acc-approve') {
        updateDemoState(state, setState, (d) => accountingApproveAndCreditDemoAdvance(d));
        return showToast(`Anticipo contabilizado: +${formatClpCurrency(demo.advance?.amount || 0)} en Billetera Demo`);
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

      if (act === 'adv-download-excel' && demo.advance) {
        const bundle = buildExpenseAdvanceExcelFile(demo.advance);
        return downloadExpenseAdvanceExcelBlob(bundle.blob, `DEMO_${bundle.fileName}`);
      }

      // --- BLOQUE B ---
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

      if (act === 'rep-add-manual') {
        return openDemoRealisticItemModal(state, setState, null);
      }

      if (act === 'rep-submit-sign' || act === 'rep-submit-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => {
            const upserted = upsertDemoReport(d, { items: d.report?.items || [], workerSignatureDataUrl: sigUrl });
            return submitDemoReportForApproval(upserted);
          });
          showToast('Rendición enviada a revisión del Supervisor (Paso 7)');
        };
        if (act === 'rep-submit-quick') return finish(buildSampleSignatureDataUrl(demo.workerName));
        return openDemoSignatureModal('Firma Trabajador (Rendición)', 'Dibuja tu firma para la planilla de rendición.', demo.workerName, finish);
      }

      if (act === 'rep-sup-approve' || act === 'rep-sup-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => supervisorApproveDemoReport(d, { approverSignatureDataUrl: sigUrl }));
          showToast('Supervisor aprobó (sin descontar aún). Sigue Finanzas.');
        };
        if (act === 'rep-sup-quick') return finish(buildSampleSignatureDataUrl('Supervisor Demo'));
        return openDemoSignatureModal('Firma Supervisor (Rendición)', 'Dibuja la firma del supervisor.', 'Supervisor Demo', finish);
      }

      if (act === 'rep-send-finance') return sendDemoReportEmail('finance', demo);
      if (act === 'rep-skip-finance-email') {
        updateDemoState(state, setState, (d) => markDemoReportSentToFinance(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: rendición pasada a Finanzas (Paso 8)');
      }

      if (act === 'rep-fin-approve' || act === 'rep-fin-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => financeApproveDemoReport(d, { financeSignatureDataUrl: sigUrl }));
          showToast('Finanzas firmó (3ª firma, sin descontar aún). Sigue Contabilidad.');
        };
        if (act === 'rep-fin-quick') return finish(buildSampleSignatureDataUrl('Jefa Finanzas Demo'));
        return openDemoSignatureModal('Firma Jefa de Finanzas (Rendición)', 'Dibuja la firma de Finanzas.', 'Jefa Finanzas Demo', finish);
      }

      if (act === 'rep-send-accounting') return sendDemoReportEmail('accounting', demo);
      if (act === 'rep-skip-accounting-email') {
        updateDemoState(state, setState, (d) => markDemoReportSentToAccounting(d, 'SKIP-EMAIL'));
        return showToast('Correo omitido: rendición pasada a Contabilidad (Paso 9)');
      }

      if (act === 'rep-acc-approve') {
        const next = updateDemoState(state, setState, (d) => accountingApproveAndDebitDemoReport(d));
        return showToast(
          `Contabilidad aprobó: -${formatClpCurrency(next.report?.debitedAmount || 0)} descontado de tu Billetera Demo`
        );
      }

      if (act === 'rep-reject-sup' || act === 'rep-reject-fin' || act === 'rep-reject-acc') {
        const stage = act === 'rep-reject-acc' ? 'CONTABILIDAD' : act === 'rep-reject-fin' ? 'FINANZAS' : 'SUPERVISOR';
        return openDemoRejectionReasonModal(
          `Rechazar Rendición (${stage})`,
          `Boleta ilegible o monto observado en ${stage}`,
          (comment) => {
            updateDemoState(state, setState, (d) => rejectDemoReportAtStage(d, { stage, comment }));
            showToast(`Rendición rechazada en ${stage} (sin descuento en billetera)`);
          }
        );
      }

      if (act === 'rep-send-final') return sendDemoReportEmail('final', demo);

      if (act === 'rep-start-another') {
        updateDemoState(state, setState, (d) => startNewDemoReportKeepingWallet(d));
        return showToast('Listo para crear una nueva rendición usando tu saldo remanente');
      }

      if (act === 'rep-download-excel' && demo.report) {
        const rep = demo.report;
        const bundle = buildExpenseReportExcelFile(rep, {
          signatureDataUrl: rep.workerSignatureDataUrl,
          supervisorSignatureDataUrl: rep.approverSignatureDataUrl,
          authorizationStatus: rep.authStatus,
          authorizationDateIso: rep.resolvedDateIso || currentTodayDateKey(),
          approverName: rep.approverName,
        });
        return downloadExpenseAdvanceExcelBlob(bundle.blob, `DEMO_${defaultExpenseReportFileName(rep)}`);
      }
    });
  });
}
