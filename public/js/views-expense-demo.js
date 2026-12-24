import {
  EXPENSE_CATEGORIES,
  computeWalletApplication,
  currentTodayDateKey,
  formatClpCurrency,
  normalizeEmail,
} from './models.js';
import {
  accountingApproveAndCreditDemoAdvance,
  buildDefaultDemoExpenseItems,
  buildSampleReceiptPhotoJpeg,
  buildSampleSignatureDataUrl,
  clearDemoSandboxState,
  computeCurrentDemoStep,
  createDemoAdvance,
  financeApproveDemoAdvance,
  generateDemoDispatchId,
  loadDemoSandboxState,
  recordDemoDispatchLog,
  rejectDemoAdvanceAtStage,
  saveDemoSandboxState,
  submitDemoReportForApproval,
  supervisorApproveAndDebitDemoReport,
  supervisorApproveDemoAdvance,
  supervisorRejectDemoReport,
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
  if (!state.expenseDemoSandbox) {
    state.expenseDemoSandbox = loadDemoSandboxState(getDemoDefaults(state));
  }
  return state.expenseDemoSandbox;
}

function updateDemoState(state, setState, updater) {
  const current = ensureDemoStateLoaded(state);
  const next = typeof updater === 'function' ? updater(current) : updater;
  saveDemoSandboxState(next);
  setState({ expenseDemoSandbox: next });
  return next;
}

function base64ToBlobSafe(b64, mime = 'image/jpeg') {
  const clean = String(b64 || '').replace(/^data:[^;]+;base64,/, '');
  const bin = atob(clean);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return new Blob([bytes], { type: mime });
}

function formatTimeShort(ms) {
  if (!ms) return '';
  const d = new Date(ms);
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(d.getDate())}/${pad(d.getMonth() + 1)} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}

function openDemoSignatureModal(title, signerLabel, onSigned) {
  const { close, el } = openModal(`
    <div class="modal-head">
      <h3>${esc(title)}</h3>
      <button type="button" class="icon-btn" data-close aria-label="Cerrar">✕</button>
    </div>
    <div class="modal-body" style="display:grid;gap:12px;">
      <p style="margin:0;font-size:13px;color:var(--text-muted);">
        Dibuja una firma táctil o usa la firma demo automática para continuar sin cambiar de cuenta.
      </p>
      <div style="border:1.5px dashed var(--border);border-radius:12px;background:#ffffff;overflow:hidden;touch-action:none;">
        <canvas id="demo-sig-canvas" width="460" height="170" style="width:100%;height:170px;display:block;cursor:crosshair;"></canvas>
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap;justify-content:space-between;">
        <button type="button" class="btn btn-secondary btn-sm" id="demo-sig-clear">Limpiar</button>
        <button type="button" class="btn btn-secondary btn-sm" id="demo-sig-quick">✨ Firma demo rápida</button>
      </div>
    </div>
    <div class="modal-foot">
      <button type="button" class="btn btn-secondary" data-close>Cancelar</button>
      <button type="button" class="btn btn-primary" id="demo-sig-save">Confirmar firma</button>
    </div>
  `);

  const canvas = el.querySelector('#demo-sig-canvas');
  const ctx = canvas.getContext('2d');
  ctx.strokeStyle = '#1b4332';
  ctx.lineWidth = 3;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  let drawing = false;
  let hasStroke = false;

  const getPos = (evt) => {
    const rect = canvas.getBoundingClientRect();
    const clientX = evt.touches ? evt.touches[0].clientX : evt.clientX;
    const clientY = evt.touches ? evt.touches[0].clientY : evt.clientY;
    return {
      x: ((clientX - rect.left) / rect.width) * canvas.width,
      y: ((clientY - rect.top) / rect.height) * canvas.height,
    };
  };

  const start = (e) => {
    e.preventDefault();
    drawing = true;
    hasStroke = true;
    const p = getPos(e);
    ctx.beginPath();
    ctx.moveTo(p.x, p.y);
  };
  const move = (e) => {
    if (!drawing) return;
    e.preventDefault();
    const p = getPos(e);
    ctx.lineTo(p.x, p.y);
    ctx.stroke();
  };
  const end = () => {
    drawing = false;
  };

  canvas.addEventListener('pointerdown', start);
  canvas.addEventListener('pointermove', move);
  canvas.addEventListener('pointerup', end);
  canvas.addEventListener('pointerleave', end);

  el.querySelector('#demo-sig-clear').addEventListener('click', () => {
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    hasStroke = false;
  });

  el.querySelector('#demo-sig-quick').addEventListener('click', () => {
    const dataUrl = buildSampleSignatureDataUrl(signerLabel);
    close();
    onSigned(dataUrl);
  });

  el.querySelector('#demo-sig-save').addEventListener('click', () => {
    const dataUrl = hasStroke ? canvas.toDataURL('image/png') : buildSampleSignatureDataUrl(signerLabel);
    close();
    onSigned(dataUrl);
  });
}

function renderDemoStepTrackerHtml(currentStep) {
  const steps = [
    { n: 1, label: '1. Anticipo' },
    { n: 2, label: '2. Sup.' },
    { n: 3, label: '3. Mail Fin.' },
    { n: 4, label: '4. Finanzas' },
    { n: 5, label: '5. Contab.' },
    { n: 6, label: '6. Rendición' },
    { n: 7, label: '7. Aprob.' },
    { n: 8, label: '8. Mail Final' },
  ];
  return `
    <div class="exp-demo-stepper" aria-label="Progreso simulación">
      ${steps
        .map((s) => {
          const cls = s.n < currentStep ? 'is-done' : s.n === currentStep ? 'is-active' : '';
          return `<span class="exp-demo-step-pill ${cls}">${s.n < currentStep ? '✓ ' : ''}${esc(s.label)}</span>`;
        })
        .join('')}
    </div>
  `;
}

function renderDemoOutboxStatusFor(state, docType, advanceStage = '') {
  const items = (state.outboxDispatches || []).filter(
    (it) =>
      (it.isDemo || String(it.idRendicion || '').toUpperCase().startsWith('TEST-')) &&
      String(it.docType || '').toUpperCase() === docType &&
      (!advanceStage || String(it.advanceStage || '').toLowerCase() === advanceStage)
  );
  if (items.length === 0) return '';
  const latest = items[0];
  const badgeCls =
    latest.estado === 'ERROR'
      ? 'badge-red'
      : latest.estado === 'ENVIANDO'
        ? 'badge-blue'
        : 'badge-amber';
  const label =
    latest.estado === 'ERROR'
      ? `Error de envío: ${latest.errorMessage || 'Revisar'}`
      : latest.estado === 'ENVIANDO'
        ? 'Enviando por Vercel + Resend…'
        : 'En cola (sin señal)';
  return `
    <div class="exp-demo-outbox-inline">
      <span class="badge ${badgeCls}">${esc(label)}</span>
      <code style="font-size:11px;">${esc(latest.idRendicion)}</code>
      ${
        latest.estado === 'ERROR' || latest.estado === 'EN_COLA'
          ? `<button type="button" class="btn btn-secondary btn-xs" data-demo-action="retry-outbox">Reintentar</button>`
          : ''
      }
    </div>
  `;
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
  const realProjects = (state.projects || []).filter((p) => !p.deleted && !String(p.id || '').startsWith('standalone_'));
  const repTotal = rep ? (rep.items || []).reduce((acc, it) => acc + (Number(it.amount) || 0), 0) : 0;
  const liveWalletApp = computeWalletApplication(wallet.balanceClp || 0, repTotal);

  return `
    <div class="exp-demo-wrap">
      <div class="exp-demo-banner">
        <div class="exp-demo-banner-head">
          <div>
            <span class="exp-demo-pill">🧪 MODO TEST · SOLO PLATINUM</span>
            <h3 style="margin:6px 0 2px;font-size:16px;">Simulador End-to-End (Anticipo → Billetera → Rendición)</h3>
            <p style="margin:0;font-size:12.5px;opacity:0.9;">
              Datos y Billetera 100% aislados de producción. Los correos, Excels y fotos sí se envían <strong>de verdad</strong> por Vercel + Resend al correo de prueba configurado abajo.
            </p>
          </div>
          <button type="button" class="btn btn-secondary btn-sm" data-demo-action="reset-sandbox">🔄 Reiniciar Demo ($0)</button>
        </div>

        <div class="exp-demo-config-row">
          <label class="exp-demo-field">
            <span>Correo destino de prueba (recibe todos los roles + CC)</span>
            <div style="display:flex;gap:8px;align-items:center;">
              <input type="email" id="demo-test-email" class="input" value="${esc(demo.testEmail)}" placeholder="tu-correo@gmail.com" />
              <button type="button" class="btn btn-secondary btn-sm" data-demo-action="save-test-email">Guardar</button>
            </div>
          </label>
          <label class="exp-demo-offline-toggle">
            <input type="checkbox" id="demo-sim-offline" ${simOffline ? 'checked' : ''} />
            <span><strong>Simular sin señal (Offline-First)</strong><br/><small>Encola en IndexedDB y envía automáticamente al desactivar</small></span>
          </label>
        </div>
      </div>

      ${renderDemoStepTrackerHtml(currentStep)}

      ${
        rejections.length > 0
          ? `<div class="exp-demo-card is-reject">
              <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
                <strong>🔔 Notificación de rechazo en cadena (${rejections.length})</strong>
                <button type="button" class="btn btn-secondary btn-xs" data-demo-action="clear-rejections">Limpiar</button>
              </div>
              ${rejections
                .slice(0, 3)
                .map(
                  (rj) => `
                  <div style="margin-top:6px;font-size:12.5px;">
                    <span class="badge badge-red">${esc(rj.stage)}</span>
                    <span>${esc(rj.comment)}</span>
                    <div style="font-size:11.5px;color:var(--text-muted);">Notificados: ${esc((rj.chainEmails || []).join(' → '))}</div>
                  </div>`
                )
                .join('')}
            </div>`
          : ''
      }

      <!-- BILLETERA DEMO -->
      <div class="exp-demo-wallet-card">
        <div class="exp-demo-wallet-top">
          <div>
            <div class="exp-demo-wallet-label">💳 BILLETERA DEMO AISLADA</div>
            <div class="exp-demo-wallet-balance">${esc(formatClpCurrency(wallet.balanceClp || 0))}</div>
          </div>
          <div class="exp-demo-wallet-stats">
            <div><span>Abonado</span><strong>+${esc(formatClpCurrency(wallet.totalCreditedClp || 0))}</strong></div>
            <div><span>Descontado</span><strong>-${esc(formatClpCurrency(wallet.totalDebitedClp || 0))}</strong></div>
          </div>
        </div>
        ${
          wallet.transactions.length > 0
            ? `<div class="exp-demo-ledger">
                <div style="font-size:12px;font-weight:700;margin-bottom:4px;">Movimientos Demo (${wallet.transactions.length})</div>
                ${wallet.transactions
                  .slice(0, 5)
                  .map(
                    (tx) => `
                    <div class="exp-demo-ledger-row">
                      <div>
                        <span class="badge ${tx.type === 'ANTICIPO_APROBADO' ? 'badge-green' : 'badge-amber'}">${tx.type === 'ANTICIPO_APROBADO' ? 'Abono Anticipo' : 'Descuento Rendición'}</span>
                        <span style="font-size:12px;">${esc(tx.projectName || '')}</span>
                      </div>
                      <div style="text-align:right;font-size:12.5px;">
                        <strong>${tx.type === 'ANTICIPO_APROBADO' ? '+' : '-'}${esc(formatClpCurrency(tx.amountClp))}</strong>
                        <span style="color:var(--text-muted);"> → Saldo ${esc(formatClpCurrency(tx.balanceAfterClp))}</span>
                      </div>
                    </div>`
                  )
                  .join('')}
              </div>`
            : `<div style="font-size:12px;opacity:0.85;margin-top:8px;">Saldo inicial $0 · Completa el flujo de Anticipo (Pasos 1–5) para acreditar saldo demo.</div>`
        }
      </div>

      <!-- BLOQUE A: ANTICIPO 4 ETAPAS -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h4>Bloque A · Solicitud de Anticipo (Pasos 1 a 5)</h4>
          ${adv ? `<span class="badge ${adv.status === 'CONTABILIZADA_APROBADA' ? 'badge-green' : adv.status.startsWith('RECHAZADA_') ? 'badge-red' : 'badge-amber'}">${esc(adv.status.replace(/_/g, ' '))}</span>` : `<span class="badge">Listo para iniciar</span>`}
        </div>

        ${
          !adv || adv.status.startsWith('RECHAZADA_')
            ? `
              <div class="exp-demo-form-grid">
                <label class="exp-demo-field">
                  <span>Monto anticipo (CLP)</span>
                  <input type="number" id="demo-adv-amount" class="input" value="${adv?.amount || 150000}" min="1000" step="1000" />
                </label>
                <label class="exp-demo-field">
                  <span>Proyecto</span>
                  <input type="text" id="demo-adv-project" class="input" list="demo-projects-datalist" value="${esc(adv?.projectName || demo.defaultProjectName)}" />
                  <datalist id="demo-projects-datalist">
                    ${realProjects.map((p) => `<option value="${esc(p.name)}"></option>`).join('')}
                  </datalist>
                </label>
                <label class="exp-demo-field" style="grid-column:1/-1;">
                  <span>Motivo del anticipo</span>
                  <input type="text" id="demo-adv-reason" class="input" value="${esc(adv?.reason || 'Peajes, combustible y colación faena (Prueba Demo)')}" />
                </label>
              </div>
              <div class="exp-demo-actions">
                <button type="button" class="btn btn-primary" data-demo-action="adv-create-sign">✍️ Paso 1: Firmar y Crear Anticipo (Rol Trabajador)</button>
                <button type="button" class="btn btn-secondary" data-demo-action="adv-create-quick">⚡ Crear con firma demo rápida</button>
              </div>
            `
            : `
              <div class="exp-demo-summary-box">
                <div><strong>${esc(formatClpCurrency(adv.amount))}</strong> · ${esc(adv.projectName)}</div>
                <div style="font-size:12.5px;color:var(--text-muted);">${esc(adv.reason)}</div>
                <div style="font-size:12px;margin-top:4px;">
                  Firmas: Trabajador ${adv.requesterSignatureDataUrl ? '✅' : '⏳'} · Supervisor ${adv.approverSignatureDataUrl ? '✅' : '⏳'} · Finanzas ${adv.financeSignatureDataUrl ? '✅' : '⏳'}
                </div>
              </div>

              ${
                adv.status === 'PENDIENTE_SUPERVISOR'
                  ? `
                    <div class="exp-demo-stage-callout"><strong>Paso 2 · Bandeja Supervisor (Demo):</strong> Revisa el anticipo y estampa la 2ª firma o prueba el rechazo.</div>
                    <div class="exp-demo-actions">
                      <button type="button" class="btn btn-primary" data-demo-action="adv-sup-approve-sign">✍️ Firmar y Aprobar (Supervisor)</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="adv-sup-approve-quick">⚡ Aprobar con firma rápida</button>
                      <button type="button" class="btn btn-danger btn-sm" data-demo-action="adv-reject" data-demo-stage="SUPERVISOR">❌ Probar rechazo</button>
                    </div>`
                  : ''
              }

              ${
                adv.status === 'APROBADA_SUPERVISOR_POR_ENVIAR'
                  ? `
                    <div class="exp-demo-stage-callout"><strong>Paso 3 · Envío real a Finanzas:</strong> Genera Excel con doble firma y despacha correo real vía Vercel + Resend a <code>${esc(demo.testEmail)}</code>.</div>
                    ${renderDemoOutboxStatusFor(state, 'ANTICIPO', 'finance')}
                    <div class="exp-demo-actions">
                      <button type="button" class="btn btn-primary" data-demo-action="adv-send-finance">📧 Enviar correo real a Finanzas (Excel 2 firmas)</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-demo-action="adv-download-excel">⬇️ Descargar Excel</button>
                    </div>`
                  : ''
              }

              ${
                adv.status === 'ENVIADA_A_FINANZAS'
                  ? `
                    <div class="exp-demo-stage-callout"><strong>Paso 4A · Bandeja Jefa de Finanzas (Demo):</strong> El correo llegó a tu bandeja. Ahora firma como Jefa de Finanzas (3ª firma).</div>
                    <div class="exp-demo-actions">
                      <button type="button" class="btn btn-primary" data-demo-action="adv-fin-approve-sign">✍️ Firmar como Finanzas (3ª firma)</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="adv-fin-approve-quick">⚡ Firmar rápido</button>
                      <button type="button" class="btn btn-danger btn-sm" data-demo-action="adv-reject" data-demo-stage="FINANZAS">❌ Probar rechazo</button>
                    </div>`
                  : ''
              }

              ${
                adv.status === 'APROBADA_FINANZAS_POR_ENVIAR'
                  ? `
                    <div class="exp-demo-stage-callout"><strong>Paso 4B · Envío real a Contabilidad:</strong> Genera Excel con 3 firmas y despacha correo real vía Vercel + Resend a <code>${esc(demo.testEmail)}</code>.</div>
                    ${renderDemoOutboxStatusFor(state, 'ANTICIPO', 'accounting')}
                    <div class="exp-demo-actions">
                      <button type="button" class="btn btn-primary" data-demo-action="adv-send-accounting">📧 Enviar correo real a Contabilidad (Excel 3 firmas)</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-demo-action="adv-download-excel">⬇️ Descargar Excel (3 firmas)</button>
                    </div>`
                  : ''
              }

              ${
                adv.status === 'ENVIADA_A_CONTABILIDAD'
                  ? `
                    <div class="exp-demo-stage-callout"><strong>Paso 5 · Bandeja Jefa de Contabilidad (Demo):</strong> Al contabilizar, se acreditarán <strong>${esc(formatClpCurrency(adv.amount))}</strong> en tu Billetera Demo.</div>
                    <div class="exp-demo-actions">
                      <button type="button" class="btn btn-primary" data-demo-action="adv-acc-approve">✅ Contabilizar y Acreditar en Billetera Demo</button>
                      <button type="button" class="btn btn-danger btn-sm" data-demo-action="adv-reject" data-demo-stage="CONTABILIDAD">❌ Probar rechazo</button>
                    </div>`
                  : ''
              }

              ${
                adv.status === 'CONTABILIZADA_APROBADA'
                  ? `
                    <div class="exp-demo-actions">
                      <span class="badge badge-green">✅ Anticipo contabilizado y acreditado en Billetera Demo</span>
                      <button type="button" class="btn btn-secondary btn-sm" data-demo-action="adv-download-excel">⬇️ Excel final (3 firmas)</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-demo-action="adv-new-cycle">+ Nuevo anticipo demo</button>
                    </div>`
                  : ''
              }
            `
        }
      </div>

      <!-- BLOQUE B: RENDICIÓN DE GASTOS + FOTOS + BILLETERA DEMO -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h4>Bloque B · Rendición de Gastos, Fotos y Correo Real (Pasos 6 a 8)</h4>
          ${rep ? `<span class="badge ${rep.sentStatus === 'ENVIADO' ? 'badge-green' : rep.authStatus === 'APROBADA' ? 'badge-blue' : rep.authStatus === 'RECHAZADA' ? 'badge-red' : 'badge-amber'}">${esc(rep.sentStatus === 'ENVIADO' ? 'ENVIADA' : rep.authStatus)}</span>` : `<span class="badge">Sin rendición aún</span>`}
        </div>

        ${
          !rep || rep.authStatus === 'BORRADOR' || rep.authStatus === 'RECHAZADA'
            ? `
              <div class="exp-demo-stage-callout">
                <strong>Paso 6 · Cargar boletas y fotos (Rol Trabajador):</strong> Usa el botón rápido para crear 2 boletas + 2 fotos comprimidas, o adjunta fotos reales desde tu equipo/cámara.
              </div>
              <div class="exp-demo-actions" style="margin-bottom:10px;">
                <button type="button" class="btn btn-primary btn-sm" data-demo-action="rep-seed-sample">✨ Cargar 2 boletas demo + 2 fotos</button>
                <button type="button" class="btn btn-secondary btn-sm" data-demo-action="rep-add-item">+ Agregar boleta manual</button>
                <label class="btn btn-secondary btn-sm" style="cursor:pointer;display:inline-flex;align-items:center;gap:4px;">
                  📷 Adjuntar foto real
                  <input type="file" id="demo-real-photo-input" accept="image/*" multiple style="display:none;" />
                </label>
              </div>

              ${
                rep && rep.items.length > 0
                  ? `
                    <div class="exp-demo-items-list">
                      ${rep.items
                        .map(
                          (it, idx) => `
                          <div class="exp-demo-item-row">
                            <div>
                              <strong>#${idx + 1} ${esc(it.vendor)}</strong>
                              <div style="font-size:12px;color:var(--text-muted);">${esc(it.category)} · ${esc(it.docType)} ${esc(it.docNumber || '')} · ${esc(it.date)}</div>
                            </div>
                            <div style="display:flex;align-items:center;gap:8px;">
                              <strong>${esc(formatClpCurrency(it.amount))}</strong>
                              <button type="button" class="icon-btn" data-demo-action="rep-remove-item" data-item-id="${esc(it.id)}" aria-label="Quitar ítem">🗑️</button>
                            </div>
                          </div>`
                        )
                        .join('')}
                    </div>

                    <div class="exp-demo-wallet-preview">
                      <div><span>Total rendido:</span><strong>${esc(formatClpCurrency(repTotal))}</strong></div>
                      <div><span>Se descuenta de Billetera Demo:</span><strong>-${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))}</strong></div>
                      <div><span>Saldo que quedará en Billetera:</span><strong>${esc(formatClpCurrency(liveWalletApp.remainingWalletBalance))}</strong></div>
                      ${
                        liveWalletApp.reimbursableDifference > 0
                          ? `<div><span>Saldo a reembolsar al trabajador:</span><strong style="color:#b45309;">${esc(formatClpCurrency(liveWalletApp.reimbursableDifference))}</strong></div>`
                          : ''
                      }
                    </div>
                  `
                  : `<p style="font-size:12.5px;color:var(--text-muted);margin:4px 0 8px;">Agrega boletas de prueba o manuales para continuar al Paso 7.</p>`
              }

              ${
                photos.length > 0
                  ? `<div class="exp-demo-photos-strip">
                      ${photos
                        .map(
                          (ph) => `
                          <div class="exp-demo-photo-chip">
                            <img src="${ph.previewUrl}" alt="${esc(ph.fileName)}" />
                            <div class="exp-demo-photo-meta">
                              <span>${esc(ph.fileName)}</span>
                              <small>${Math.max(1, Math.round((ph.sizeBytes || 0) / 1024))} KB ${ph.isSample ? '· Demo' : '· Real 0.72'}</small>
                            </div>
                            <button type="button" class="icon-btn" data-demo-action="rep-remove-photo" data-photo-id="${esc(ph.id)}" aria-label="Quitar foto">✕</button>
                          </div>`
                        )
                        .join('')}
                    </div>`
                  : ''
              }

              ${
                rep && rep.items.length > 0
                  ? `<div class="exp-demo-actions" style="margin-top:10px;">
                      <button type="button" class="btn btn-primary" data-demo-action="rep-submit-approval">✍️ Firmar y Enviar a Autorización (Supervisor Demo)</button>
                    </div>`
                  : ''
              }
            `
            : `
              <div class="exp-demo-summary-box">
                <div><strong>${esc(rep.projectName)}</strong> · ${rep.items.length} documento(s) · <strong>${esc(formatClpCurrency(repTotal))}</strong></div>
                <div style="font-size:12px;color:var(--text-muted);">
                  Fotos adjuntas: ${photos.length} (${Math.round(photos.reduce((s, p) => s + (p.sizeBytes || 0), 0) / 1024)} KB) ·
                  ${rep.walletDebited ? `Descontado de Billetera Demo: -${esc(formatClpCurrency(rep.debitedAmount))}` : `Por descontar al aprobar: -${esc(formatClpCurrency(liveWalletApp.appliedFromWallet))}`}
                </div>
              </div>

              ${
                rep.authStatus === 'PENDIENTE'
                  ? `
                    <div class="exp-demo-stage-callout"><strong>Paso 7 · Autorización del Supervisor (Demo):</strong> Al aprobar se descuenta automáticamente de tu Billetera Demo y se genera el Excel oficial con 2 firmas.</div>
                    <div class="exp-demo-actions">
                      <button type="button" class="btn btn-primary" data-demo-action="rep-sup-approve-sign">✍️ Firmar y Aprobar (Descuenta Billetera)</button>
                      <button type="button" class="btn btn-secondary" data-demo-action="rep-sup-approve-quick">⚡ Aprobar con firma rápida</button>
                      <button type="button" class="btn btn-danger btn-sm" data-demo-action="rep-sup-reject">❌ Probar rechazo</button>
                    </div>`
                  : ''
              }

              ${
                rep.authStatus === 'APROBADA'
                  ? `
                    <div class="exp-demo-stage-callout">
                      <strong>Paso 8 · Envío real de Rendición (Excel + ${photos.length} foto(s) + CC):</strong>
                      Despacha en segundo plano por Vercel + Resend a <code>${esc(demo.testEmail)}</code>.
                    </div>
                    ${renderDemoOutboxStatusFor(state, 'RENDICION')}
                    <div class="exp-demo-actions">
                      <button type="button" class="btn btn-primary" data-demo-action="rep-send-email">📧 Enviar Rendición real (Excel + Fotos + CC)</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-demo-action="rep-download-excel">⬇️ Descargar Excel Rendición</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-demo-action="rep-new-cycle">+ Nueva rendición con saldo restante</button>
                    </div>`
                  : ''
              }
            `
        }
      </div>

      <!-- PANEL DE DIAGNÓSTICO RESEND / VERCEL -->
      <div class="exp-demo-card">
        <div class="exp-demo-card-head">
          <h4>📡 Diagnóstico en vivo · Vercel + Resend (${logs.length})</h4>
          <button type="button" class="btn btn-secondary btn-xs" data-demo-action="retry-outbox">🔄 Procesar Cola Outbox</button>
        </div>
        ${
          logs.length === 0
            ? `<p style="margin:6px 0 0;font-size:12.5px;color:var(--text-muted);">Aún no se han despachado correos de prueba. Ejecuta el Paso 3, 4B u 8 para ver aquí el HTTP status, <code>resendEmailId</code> y modo de adjuntos.</p>`
            : `<div class="exp-demo-logs">
                ${logs
                  .map(
                    (lg) => `
                    <div class="exp-demo-log-row">
                      <div style="display:flex;justify-content:space-between;gap:8px;flex-wrap:wrap;">
                        <span>
                          <span class="badge ${lg.ok ? 'badge-green' : 'badge-red'}">${lg.ok ? `HTTP ${lg.httpStatus || 200} OK` : `ERROR ${lg.httpStatus || ''}`}</span>
                          <strong>${esc(lg.docType)}${lg.advanceStage ? ` (${esc(lg.advanceStage)})` : ''}</strong> · <code>${esc(lg.idRendicion)}</code>
                        </span>
                        <small style="color:var(--text-muted);">${esc(formatTimeShort(lg.timestampMillis))}</small>
                      </div>
                      <div style="font-size:12px;color:var(--text-muted);margin-top:3px;">
                        Para: <code>${esc(lg.correoDestino)}</code>
                        ${lg.resendEmailId ? ` · Resend ID: <code>${esc(lg.resendEmailId)}</code>` : ''}
                        ${lg.attachmentMode ? ` · Modo: <strong>${esc(lg.attachmentMode)}</strong>` : ''}
                        ${lg.totalDecodedBytes ? ` · ${Math.max(1, Math.round(lg.totalDecodedBytes / 1024))} KB` : ''}
                      </div>
                      ${lg.error ? `<div style="font-size:12px;color:#dc2626;margin-top:2px;">${esc(lg.error)}</div>` : ''}
                    </div>`
                  )
                  .join('')}
              </div>`
        }
      </div>
    </div>
  `;
}

export function bindExpenseDemoEvents(root, state, setState) {
  if (!unsubscribeDemoResults) {
    unsubscribeDemoResults = subscribeDispatchResults((evt) => {
      if (!evt?.isDemo) return;
      const cur = ensureDemoStateLoaded(state);
      const next = recordDemoDispatchLog(cur, {
        idRendicion: evt.idRendicion,
        docType: evt.docType,
        advanceStage: evt.advanceStage,
        correoDestino: evt.correoDestino,
        ok: evt.ok,
        httpStatus: evt.httpStatus,
        resendEmailId: evt.resendEmailId,
        attachmentMode: evt.attachmentMode,
        totalDecodedBytes: evt.totalDecodedBytes,
        error: evt.error,
        timestampMillis: evt.fechaEnvioMillis || Date.now(),
      });
      saveDemoSandboxState(next);
      setState({ expenseDemoSandbox: next });
    });
  }

  const triggerQueue = () => {
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('avance:process-email-outbox'));
    }
  };

  const simOfflineEl = root.querySelector('#demo-sim-offline');
  if (simOfflineEl) {
    simOfflineEl.addEventListener('change', () => {
      const enabled = Boolean(simOfflineEl.checked);
      setSimulatedOfflineMode(enabled);
      if (enabled) {
        showToast('Modo sin señal simulado ACTIVADO: los envíos quedarán en cola IndexedDB');
      } else {
        showToast('Señal restaurada: procesando cola pendiente automáticamente…');
        triggerQueue();
      }
      setState({ _demoRefreshTick: Date.now() });
    });
  }

  const realPhotoInput = root.querySelector('#demo-real-photo-input');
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

  root.querySelectorAll('[data-demo-action]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const act = btn.dataset.demoAction;
      const demo = ensureDemoStateLoaded(state);

      if (act === 'save-test-email') {
        const input = root.querySelector('#demo-test-email');
        const clean = normalizeEmail(input?.value || '');
        if (!clean || !clean.includes('@')) {
          showToast('Ingresa un correo electrónico válido para las pruebas');
          return;
        }
        updateDemoState(state, setState, (d) => ({ ...d, testEmail: clean }));
        showToast(`Correo de prueba actualizado: ${clean}`);
        return;
      }

      if (act === 'reset-sandbox') {
        setSimulatedOfflineMode(false);
        await clearDemoOutboxItems().catch(() => {});
        const fresh = clearDemoSandboxState(getDemoDefaults(state));
        setState({ expenseDemoSandbox: fresh });
        showToast('Sandbox Demo y cola de prueba reiniciados a $0');
        return;
      }

      if (act === 'clear-rejections') {
        updateDemoState(state, setState, (d) => ({ ...d, rejectionNotices: [] }));
        return;
      }

      if (act === 'retry-outbox') {
        if (isSimulatedOfflineMode()) {
          showToast('Desactiva "Simular sin señal" para despachar la cola');
          return;
        }
        showToast('Procesando cola de envío…');
        triggerQueue();
        return;
      }

      if (act === 'adv-create-sign' || act === 'adv-create-quick') {
        const amount = Number(root.querySelector('#demo-adv-amount')?.value || 150000);
        const projectName = String(root.querySelector('#demo-adv-project')?.value || demo.defaultProjectName).trim();
        const reason = String(root.querySelector('#demo-adv-reason')?.value || '').trim();
        const testEmail = normalizeEmail(root.querySelector('#demo-test-email')?.value || demo.testEmail);
        if (!testEmail || !testEmail.includes('@')) {
          showToast('Configura primero un correo destino de prueba válido');
          return;
        }
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) =>
            createDemoAdvance(d, {
              amount,
              projectName,
              reason,
              requesterSignatureDataUrl: sigUrl,
              testEmail,
            })
          );
          showToast('Paso 1 listo · Ahora revisa como Supervisor (Paso 2)');
        };
        if (act === 'adv-create-quick') {
          finish(buildSampleSignatureDataUrl(demo.workerName));
        } else {
          openDemoSignatureModal('Firma del Trabajador (Demo)', demo.workerName, finish);
        }
        return;
      }

      if (act === 'adv-sup-approve-sign' || act === 'adv-sup-approve-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => supervisorApproveDemoAdvance(d, { approverSignatureDataUrl: sigUrl }));
          showToast('Paso 2 aprobado · Ahora envía el correo real a Finanzas (Paso 3)');
        };
        if (act === 'adv-sup-approve-quick') {
          finish(buildSampleSignatureDataUrl('Supervisor Demo'));
        } else {
          openDemoSignatureModal('Firma del Supervisor (Demo)', 'Supervisor Demo', finish);
        }
        return;
      }

      if (act === 'adv-reject') {
        const stage = btn.dataset.demoStage || 'SUPERVISOR';
        updateDemoState(state, setState, (d) => rejectDemoAdvanceAtStage(d, { stage }));
        showToast(`Rechazo simulado en ${stage}: toda la cadena notificada`);
        return;
      }

      if (act === 'adv-download-excel' && demo.advance) {
        downloadExpenseAdvanceExcelBlob(demo.advance);
        showToast('Excel de Anticipo Demo descargado');
        return;
      }

      if ((act === 'adv-send-finance' || act === 'adv-send-accounting') && demo.advance) {
        const stage = act === 'adv-send-finance' ? 'finance' : 'accounting';
        const targetEmail = normalizeEmail(root.querySelector('#demo-test-email')?.value || demo.testEmail);
        if (!targetEmail || !targetEmail.includes('@')) {
          showToast('Configura un correo destino de prueba válido');
          return;
        }
        try {
          const excel = buildExpenseAdvanceExcelFile({
            ...demo.advance,
            financeHeadEmail: targetEmail,
            accountingHeadEmail: targetEmail,
          });
          const idRendicion = generateDemoDispatchId('ANTICIPO');
          await enqueueDispatchItem({
            idRendicion,
            docType: 'ANTICIPO',
            advanceStage: stage,
            sourceRecordId: demo.advance.id,
            isDemo: true,
            requesterUid: state.userUid || '',
            nombreTrabajador: demo.advance.requesterName,
            correoTrabajador: targetEmail,
            proyecto: demo.advance.projectName,
            correoDestino: targetEmail,
            ccEmails: targetEmail,
            asunto: `[PRUEBA DEMO] Solicitud de Anticipo (${stage === 'finance' ? 'Aprobado Supervisor → Finanzas' : 'Aprobado Finanzas → Contabilidad'}) - ${demo.advance.requesterName}`,
            resumen: {
              workerRut: demo.advance.requesterRut,
              workerRole: demo.advance.requesterRole,
              amount: demo.advance.amount,
              reason: demo.advance.reason,
              customMessage: `Correo real generado desde Modo Test Platinum (${stage === 'finance' ? '2 firmas' : '3 firmas'}).`,
            },
            excelFileName: excel.fileName,
            excelBlob: excel.blob,
            fotos: [],
          });
          if (isSimulatedOfflineMode() || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
            showToast(OFFLINE_SAVED_NOTICE);
            setState({ _demoRefreshTick: Date.now() });
          } else {
            showToast(`Enviando correo real (${idRendicion}) a ${targetEmail}…`);
            triggerQueue();
          }
        } catch (err) {
          showToast(err?.message || 'Error al preparar correo de anticipo demo');
        }
        return;
      }

      if (act === 'adv-fin-approve-sign' || act === 'adv-fin-approve-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) => financeApproveDemoAdvance(d, { financeSignatureDataUrl: sigUrl }));
          showToast('3ª firma estampada · Ahora envía el correo real a Contabilidad');
        };
        if (act === 'adv-fin-approve-quick') {
          finish(buildSampleSignatureDataUrl('Jefa de Finanzas Demo'));
        } else {
          openDemoSignatureModal('Firma Jefa de Finanzas (3ª firma Demo)', 'Jefa de Finanzas Demo', finish);
        }
        return;
      }

      if (act === 'adv-acc-approve') {
        updateDemoState(state, setState, (d) => accountingApproveAndCreditDemoAdvance(d));
        showToast('¡Anticipo contabilizado! Saldo acreditado en tu Billetera Demo');
        return;
      }

      if (act === 'adv-new-cycle') {
        updateDemoState(state, setState, (d) => ({ ...d, advance: null }));
        return;
      }

      if (act === 'rep-seed-sample') {
        const items = buildDefaultDemoExpenseItems(currentTodayDateKey());
        const ph1 = await buildSampleReceiptPhotoJpeg({
          itemNumber: 1,
          vendor: items[0].vendor,
          category: items[0].category,
          amount: items[0].amount,
          dateIso: items[0].date,
          docNumber: items[0].docNumber,
        });
        const ph2 = await buildSampleReceiptPhotoJpeg({
          itemNumber: 2,
          vendor: items[1].vendor,
          category: items[1].category,
          amount: items[1].amount,
          dateIso: items[1].date,
          docNumber: items[1].docNumber,
        });
        updateDemoState(state, setState, (d) => {
          const next = upsertDemoReport(d, { items });
          return { ...next, photos: [ph1, ph2] };
        });
        showToast('2 boletas demo + 2 fotos comprobantes listas');
        return;
      }

      if (act === 'rep-add-item') {
        const { close, el } = openModal(`
          <div class="modal-head">
            <h3>Agregar boleta Demo</h3>
            <button type="button" class="icon-btn" data-close aria-label="Cerrar">✕</button>
          </div>
          <div class="modal-body" style="display:grid;gap:10px;">
            <label class="exp-demo-field"><span>Comercio / Proveedor</span><input type="text" id="di-vendor" class="input" value="Estación Shell" /></label>
            <label class="exp-demo-field"><span>Categoría</span>
              <select id="di-cat" class="input">
                ${EXPENSE_CATEGORIES.map((c) => `<option value="${esc(c)}">${esc(c)}</option>`).join('')}
              </select>
            </label>
            <label class="exp-demo-field"><span>Monto CLP</span><input type="number" id="di-amount" class="input" value="25000" min="100" step="500" /></label>
            <label class="exp-demo-field"><span>Descripción</span><input type="text" id="di-desc" class="input" value="Gasto operacional de prueba" /></label>
          </div>
          <div class="modal-foot">
            <button type="button" class="btn btn-secondary" data-close>Cancelar</button>
            <button type="button" class="btn btn-primary" id="di-save">Agregar</button>
          </div>
        `);
        el.querySelector('#di-save').addEventListener('click', () => {
          const newItem = {
            id: `demo_it_${Date.now()}`,
            date: currentTodayDateKey(),
            docType: 'Boleta',
            docNumber: String(Math.floor(100000 + Math.random() * 899999)),
            vendor: String(el.querySelector('#di-vendor')?.value || 'Comercio Demo').trim(),
            category: String(el.querySelector('#di-cat')?.value || 'Otros'),
            description: String(el.querySelector('#di-desc')?.value || '').trim(),
            amount: Math.max(100, Math.round(Number(el.querySelector('#di-amount')?.value || 0))),
            hasReceipt: true,
          };
          updateDemoState(state, setState, (d) =>
            upsertDemoReport(d, { items: [...(d.report?.items || []), newItem] })
          );
          close();
        });
        return;
      }

      if (act === 'rep-remove-item') {
        const itemId = btn.dataset.itemId || '';
        updateDemoState(state, setState, (d) =>
          upsertDemoReport(d, { items: (d.report?.items || []).filter((it) => it.id !== itemId) })
        );
        return;
      }

      if (act === 'rep-remove-photo') {
        const photoId = btn.dataset.photoId || '';
        updateDemoState(state, setState, (d) => ({
          ...d,
          photos: (d.photos || []).filter((p) => p.id !== photoId),
        }));
        return;
      }

      if (act === 'rep-submit-approval' && demo.report) {
        openDemoSignatureModal('Firma del Trabajador en Rendición (Demo)', demo.workerName, (sigUrl) => {
          updateDemoState(state, setState, (d) => {
            const withSig = upsertDemoReport(d, { items: d.report?.items || [], workerSignatureDataUrl: sigUrl });
            return submitDemoReportForApproval(withSig);
          });
          showToast('Rendición enviada a autorización (Paso 7)');
        });
        return;
      }

      if (act === 'rep-sup-approve-sign' || act === 'rep-sup-approve-quick') {
        const finish = (sigUrl) => {
          updateDemoState(state, setState, (d) =>
            supervisorApproveAndDebitDemoReport(d, { approverSignatureDataUrl: sigUrl })
          );
          showToast('Rendición aprobada · Saldo descontado de Billetera Demo (Paso 8 listo)');
        };
        if (act === 'rep-sup-approve-quick') {
          finish(buildSampleSignatureDataUrl('Supervisor Demo'));
        } else {
          openDemoSignatureModal('Firma del Supervisor en Rendición (Demo)', 'Supervisor Demo', finish);
        }
        return;
      }

      if (act === 'rep-sup-reject') {
        updateDemoState(state, setState, (d) => supervisorRejectDemoReport(d, {}));
        showToast('Rechazo de rendición simulado');
        return;
      }

      if (act === 'rep-download-excel' && demo.report) {
        const fakeAuth = demo.report.approverSignatureDataUrl
          ? {
              status: 'APROBADA',
              approverName: demo.report.approverName,
              approverSignatureDataUrl: demo.report.approverSignatureDataUrl,
              resolvedDateIso: demo.report.resolvedDateIso || currentTodayDateKey(),
            }
          : null;
        const built = buildExpenseReportExcelFile(demo.report, demo.report.workerSignatureDataUrl, fakeAuth);
        const url = URL.createObjectURL(built.blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = built.fileName || defaultExpenseReportFileName(demo.report);
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 4000);
        showToast('Excel de Rendición Demo descargado');
        return;
      }

      if (act === 'rep-send-email' && demo.report) {
        const targetEmail = normalizeEmail(root.querySelector('#demo-test-email')?.value || demo.testEmail);
        if (!targetEmail || !targetEmail.includes('@')) {
          showToast('Configura un correo destino de prueba válido');
          return;
        }
        try {
          const fakeAuth = demo.report.approverSignatureDataUrl
            ? {
                status: 'APROBADA',
                approverName: demo.report.approverName,
                approverSignatureDataUrl: demo.report.approverSignatureDataUrl,
                resolvedDateIso: demo.report.resolvedDateIso || currentTodayDateKey(),
              }
            : null;
          const built = buildExpenseReportExcelFile(demo.report, demo.report.workerSignatureDataUrl, fakeAuth);
          const photoBlobs = (demo.photos || []).map((ph, idx) => ({
            fileName: ph.fileName || `Comprobante_Demo_N${idx + 1}.jpg`,
            blob: base64ToBlobSafe(ph.base64 || ph.previewUrl, 'image/jpeg'),
          }));
          const idRendicion = generateDemoDispatchId('RENDICION');
          await enqueueDispatchItem({
            idRendicion,
            docType: 'RENDICION',
            sourceRecordId: demo.report.id,
            isDemo: true,
            requesterUid: state.userUid || '',
            nombreTrabajador: demo.report.workerName,
            correoTrabajador: targetEmail,
            proyecto: demo.report.projectName,
            correoDestino: targetEmail,
            ccEmails: targetEmail,
            asunto: `[PRUEBA DEMO] Rendición de Gastos - ${demo.report.workerName} - ${demo.report.projectName}`,
            resumen: {
              workerRut: demo.report.workerRut,
              workerRole: demo.report.workerRole,
              periodFrom: demo.report.periodFrom,
              periodTo: demo.report.periodTo,
              submissionDate: demo.report.submissionDate,
              totalAmount: demo.report.computedTotal || (demo.report.items || []).reduce((s, i) => s + i.amount, 0),
              itemCount: (demo.report.items || []).length,
              advanceAmount: demo.report.advanceAmount,
              differenceAmount: demo.report.reimbursableDifference || 0,
              differenceLabel:
                (demo.report.reimbursableDifference || 0) > 0
                  ? 'Saldo a reembolsar al trabajador'
                  : 'Saldo restante en Billetera Demo',
              items: demo.report.items || [],
              customMessage: `Correo real de rendición generado en Modo Test Platinum con ${photoBlobs.length} comprobante(s) y Excel oficial.`,
            },
            excelFileName: built.fileName,
            excelBlob: built.blob,
            fotos: photoBlobs,
          });
          if (isSimulatedOfflineMode() || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
            showToast(OFFLINE_SAVED_NOTICE);
            setState({ _demoRefreshTick: Date.now() });
          } else {
            showToast(`Enviando rendición real (${idRendicion}) con ${photoBlobs.length} foto(s) a ${targetEmail}…`);
            triggerQueue();
          }
        } catch (err) {
          showToast(err?.message || 'Error al enviar rendición demo');
        }
        return;
      }

      if (act === 'rep-new-cycle') {
        updateDemoState(state, setState, (d) => ({ ...d, report: null, photos: [] }));
        showToast('Listo para cargar una nueva rendición contra tu saldo restante en Billetera Demo');
      }
    });
  });
}
