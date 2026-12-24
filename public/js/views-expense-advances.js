import {
  EXPENSE_ADVANCE_STATUS_LABELS,
  buildAdvanceToAccountingEmailBody,
  buildAdvanceToAccountingEmailSubject,
  buildAdvanceToFinanceEmailBody,
  buildAdvanceToFinanceEmailSubject,
  currentTodayDateKey,
  formatClpCurrency,
  formatIsoDateToDashDdMmYyyy,
  isAdvanceRejectedStatus,
  normalizeEmail,
  resolveExpenseSuperiorCandidates,
  resolveWorkerProfileForIdentity,
} from './models.js';
import {
  acknowledgeAdvanceRejection,
  finalizeAdvanceAsAccounting,
  isDeviceOnline,
  resolveAdvanceAsFinance,
  resolveAdvanceAsSupervisor,
  saveUserExpenseProfile,
  submitOrResubmitExpenseAdvance,
} from './repository.js';
import {
  buildExpenseAdvanceExcelFile,
  defaultExpenseAdvanceFileName,
} from './expense-advance-excel.js';
import {
  OFFLINE_SAVED_NOTICE,
  enqueueDispatchItem,
  generateUniqueDispatchId,
  idbGetAllOutboxItems,
  renderDispatchStatusHtml,
  resolveEffectiveDispatchDisplay,
} from './outbox-dispatch.js';
import { isIosSafari, isIosStandalone } from './firebase-config.js';
import { esc, openModal, showToast } from './ui-helpers.js';

function isIosDevice() {
  if (isIosSafari() || isIosStandalone()) return true;
  if (typeof navigator === 'undefined') return false;
  const ua = navigator.userAgent || '';
  return /iPad|iPhone|iPod/i.test(ua) || (ua.includes('Macintosh') && (navigator.maxTouchPoints || 0) > 1);
}

function activeProjectsOf(state) {
  return (state.projects || []).filter((p) => !p.deleted);
}

function parseClpAmount(raw) {
  const cleaned = String(raw || '').replace(/[^\d]/g, '');
  const n = Number(cleaned);
  return Number.isFinite(n) ? Math.max(0, Math.min(1_000_000_000, n)) : 0;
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

function attachAdvanceSignaturePad(canvas, { onStrokeStart, onStrokesChange }) {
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

function advanceStatusPillHtml(status) {
  const st = String(status || '').toUpperCase();
  const label = EXPENSE_ADVANCE_STATUS_LABELS[st] || st;
  const cls =
    st === 'CONTABILIZADA_APROBADA'
      ? 'is-approved'
      : isAdvanceRejectedStatus(st)
        ? 'is-rejected'
        : st.startsWith('APROBADA_')
          ? 'is-action'
          : 'is-pending';
  return `<span class="adv-status-pill ${cls}">${esc(label)}</span>`;
}

function advanceStepProgressHtml(adv) {
  const st = String(adv?.status || '').toUpperCase();
  const rej = isAdvanceRejectedStatus(st);
  const done1 = true;
  const done2 = [
    'APROBADA_SUPERVISOR_POR_ENVIAR',
    'ENVIADA_A_FINANZAS',
    'APROBADA_FINANZAS_POR_ENVIAR',
    'ENVIADA_A_CONTABILIDAD',
    'CONTABILIZADA_APROBADA',
  ].includes(st) || (rej && st !== 'RECHAZADA_SUPERVISOR');
  const done3 = [
    'APROBADA_FINANZAS_POR_ENVIAR',
    'ENVIADA_A_CONTABILIDAD',
    'CONTABILIZADA_APROBADA',
  ].includes(st) || st === 'RECHAZADA_CONTABILIDAD';
  const done4 = st === 'CONTABILIZADA_APROBADA';

  const failStep =
    st === 'RECHAZADA_SUPERVISOR'
      ? 2
      : st === 'RECHAZADA_FINANZAS'
        ? 3
        : st === 'RECHAZADA_CONTABILIDAD'
          ? 4
          : 0;

  const steps = [
    { num: 1, label: 'Solicitado', done: done1, fail: false },
    { num: 2, label: 'Supervisor', done: done2, fail: failStep === 2 },
    { num: 3, label: 'Finanzas', done: done3, fail: failStep === 3 },
    { num: 4, label: 'Contab.', done: done4, fail: failStep === 4 },
  ];

  return `
    <div class="adv-stepper" aria-label="Progreso del anticipo">
      ${steps
        .map(
          (s) => `
          <div class="adv-step ${s.done ? 'is-done' : ''} ${s.fail ? 'is-fail' : ''}">
            <span class="adv-step-dot">${s.fail ? '!' : s.done ? '✓' : s.num}</span>
            <span class="adv-step-lbl">${esc(s.label)}</span>
          </div>`
        )
        .join('')}
    </div>
  `;
}

export function renderWalletHeroCardHtml(wallet = null, inTransitCount = 0) {
  const w = wallet || {};
  const balance = Math.max(0, Number(w.balanceClp) || 0);
  const credited = Math.max(0, Number(w.totalCreditedClp) || 0);
  const debited = Math.max(0, Number(w.totalDebitedClp) || 0);

  return `
    <div class="wallet-hero-card">
      <div class="wallet-hero-top">
        <div>
          <div class="wallet-hero-kicker">💼 Mi Billetera Operacional</div>
          <div class="wallet-hero-balance">${esc(formatClpCurrency(balance))}</div>
        </div>
        ${
          inTransitCount > 0
            ? `<span class="wallet-transit-pill">${inTransitCount} en trámite</span>`
            : `<span class="wallet-transit-pill">Disponible</span>`
        }
      </div>
      <div class="wallet-hero-stats">
        <div class="wallet-stat-box">
          <span>Anticipos abonados</span>
          <strong>${esc(formatClpCurrency(credited))}</strong>
        </div>
        <div class="wallet-stat-box">
          <span>Rendido descontado</span>
          <strong>${esc(formatClpCurrency(debited))}</strong>
        </div>
      </div>
      <div class="wallet-hero-actions">
        <button type="button" class="btn btn-primary btn-sm" style="flex:1;background:#ffffff;color:#0f3a25;" data-adv-action="open-new-advance">+ Solicitar anticipo</button>
        <button type="button" class="btn btn-secondary btn-sm" style="background:rgba(255,255,255,0.16);color:#ffffff;border-color:rgba(255,255,255,0.28);" data-adv-action="open-wallet-ledger">Historial</button>
      </div>
    </div>
  `;
}

export function renderChainRejectionBannersHtml(advances = [], userEmail = '') {
  const cleanEmail = normalizeEmail(userEmail);
  if (!cleanEmail) return '';
  const unread = (advances || []).filter(
    (adv) =>
      isAdvanceRejectedStatus(adv.status) &&
      (adv.unreadRejectionForEmails || []).some((e) => normalizeEmail(e) === cleanEmail)
  );
  if (unread.length === 0) return '';

  return `
    <div class="list-stack">
      ${unread
        .map(
          (adv) => `
          <div class="adv-rejection-banner" role="alert">
            <div style="display:flex;align-items:flex-start;justify-content:space-between;gap:8px;">
              <div style="min-width:0;flex:1;">
                <div style="font-weight:800;font-size:13.5px;">
                  ⚠️ Anticipo rechazado por ${esc(adv.rejectedByRole || 'Aprobador')}
                </div>
                <div style="font-size:12.5px;font-weight:700;margin-top:2px;">
                  ${esc(adv.requesterName || adv.requesterEmail)} · ${esc(formatClpCurrency(adv.amount))}${adv.projectName ? ` · ${esc(adv.projectName)}` : ''}
                </div>
                ${
                  adv.rejectionComment
                    ? `<div style="font-size:12px;margin-top:4px;opacity:0.95;">Motivo: "${esc(adv.rejectionComment)}"</div>`
                    : ''
                }
              </div>
              <button type="button" class="btn btn-secondary btn-sm" data-adv-action="ack-rejection" data-adv-id="${esc(adv.id)}">Entendido</button>
            </div>
          </div>`
        )
        .join('')}
    </div>
  `;
}

export function renderMyAdvancesListHtml(advances = []) {
  if (!Array.isArray(advances) || advances.length === 0) return '';
  return `
    <div class="card exp-section-card">
      <div class="exp-section-head" style="margin-bottom:8px;">
        <div class="exp-section-title-group">
          <span class="exp-step-icon">💳</span>
          <div>
            <div class="section-title">Mis solicitudes de anticipo (${advances.length})</div>
            <div class="muted" style="font-size:11.5px;">Seguimiento: Supervisor → Finanzas → Contabilidad → Billetera</div>
          </div>
        </div>
      </div>
      <div class="list-stack">
        ${advances
          .map((adv) => {
            const rejected = isAdvanceRejectedStatus(adv.status);
            const dt = adv.requestedAtMillis
              ? formatIsoDateToDashDdMmYyyy(currentTodayDateKey(new Date(adv.requestedAtMillis)))
              : '';
            return `
              <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:8px;">
                <div class="row-between" style="gap:8px;align-items:flex-start;">
                  <div style="min-width:0;flex:1;">
                    <div style="font-weight:800;font-size:15px;color:var(--primary);">${esc(formatClpCurrency(adv.amount))}</div>
                    <div style="font-weight:700;font-size:13px;margin-top:1px;">${esc(adv.projectName || 'General / Operacional')}</div>
                    <div class="muted" style="font-size:12px;margin-top:2px;">${esc(adv.reason)}${dt ? ` · ${esc(dt)}` : ''}</div>
                  </div>
                  ${advanceStatusPillHtml(adv.status)}
                </div>
                ${advanceStepProgressHtml(adv)}
                ${
                  rejected && adv.rejectionComment
                    ? `<div style="font-size:12px;color:var(--error);font-weight:700;padding:6px 8px;border-radius:10px;background:rgba(220,38,38,0.08);">
                        ${esc(adv.rejectedByRole || 'Rechazo')}: ${esc(adv.rejectionComment)}
                      </div>`
                    : ''
                }
                <div style="display:flex;gap:8px;flex-wrap:wrap;">
                  ${
                    rejected
                      ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="resubmit-advance" data-adv-id="${esc(adv.id)}">✏️ Corregir y reenviar</button>`
                      : ''
                  }
                  <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-excel" data-adv-id="${esc(adv.id)}">📊 Excel</button>
                </div>
              </div>`;
          })
          .join('')}
      </div>
    </div>
  `;
}

function authBadgeHtml(status) {
  const up = String(status || '').toUpperCase();
  const cls =
    up === 'APROBADA'
      ? 'badge-green'
      : up === 'RECHAZADA'
        ? 'badge-red'
        : 'badge-amber';
  const lbl =
    up === 'APROBADA'
      ? 'Aprobada'
      : up === 'OBSERVADA'
        ? 'Observada'
        : up === 'RECHAZADA'
          ? 'Rechazada'
          : 'Pendiente';
  return `<span class="badge ${cls}">V°B° ${esc(lbl)}</span>`;
}

export function renderSupervisorAdvanceTrayHtml(advances = [], incomingAuths = [], state = {}) {
  const hasAdv = advances.length > 0;
  const hasAuth = incomingAuths.length > 0;
  const pendAdvCount = advances.filter(
    (a) => a.status === 'PENDIENTE_SUPERVISOR' || a.status === 'APROBADA_SUPERVISOR_POR_ENVIAR'
  ).length;
  const pendAuthCount = incomingAuths.filter((a) => a.status === 'PENDIENTE').length;

  return `
    <div class="list-stack">
      <div class="card exp-inbox-card ${pendAdvCount > 0 ? 'has-pending' : ''}">
        <div class="exp-section-head" style="margin-bottom:10px;">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">💸</span>
            <div>
              <div class="section-title">Solicitudes de anticipo por revisar</div>
              <div class="muted" style="font-size:11.5px;">Firma el V°B° y envía directo a Jefatura de Finanzas desde la app</div>
            </div>
          </div>
          <span class="badge ${pendAdvCount > 0 ? 'badge-amber' : 'badge-green'}">${pendAdvCount} pend.</span>
        </div>
        ${
          !hasAdv
            ? `<div class="muted" style="font-size:13px;padding:12px;text-align:center;">No tienes solicitudes de anticipo asignadas.</div>`
            : `<div class="list-stack">
                ${advances
                  .map((adv) => {
                    const st = adv.status;
                    const disp = resolveEffectiveDispatchDisplay({
                      sourceRecordId: adv.id,
                      docType: 'ANTICIPO',
                      advanceStage: 'finance',
                      outboxItems: state?.outboxDispatches || [],
                      serverDispatches: state?.serverEmailDispatches || [],
                    });
                    return `
                      <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:8px;">
                        <div class="row-between" style="gap:8px;align-items:flex-start;">
                          <div style="min-width:0;flex:1;">
                            <div style="font-weight:800;font-size:14px;">${esc(adv.requesterName || adv.requesterEmail)}</div>
                            <div style="font-weight:800;font-size:14.5px;color:var(--primary);margin-top:2px;">${esc(formatClpCurrency(adv.amount))} · ${esc(adv.projectName || 'General')}</div>
                            <div class="muted" style="font-size:12px;margin-top:2px;">${esc(adv.reason)}</div>
                          </div>
                          ${advanceStatusPillHtml(st)}
                        </div>
                        ${advanceStepProgressHtml(adv)}
                        ${renderDispatchStatusHtml(disp)}
                        <div style="display:flex;gap:8px;flex-wrap:wrap;">
                          ${
                            st === 'PENDIENTE_SUPERVISOR'
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="review-sup-advance" data-adv-id="${esc(adv.id)}">✍️ Revisar y firmar</button>`
                              : ''
                          }
                          ${
                            st === 'APROBADA_SUPERVISOR_POR_ENVIAR' && disp.status !== 'ENVIANDO' && disp.status !== 'EN_COLA'
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="send-to-finance" data-adv-id="${esc(adv.id)}">✉️ Enviar Excel a Finanzas</button>`
                              : ''
                          }
                          <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-excel" data-adv-id="${esc(adv.id)}">📊 Excel</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <div class="card exp-inbox-card ${pendAuthCount > 0 ? 'has-pending' : ''}">
        <div class="exp-section-head" style="margin-bottom:10px;">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">🛡️</span>
            <div>
              <div class="section-title">Rendiciones de gastos por autorizar</div>
              <div class="muted" style="font-size:11.5px;">Al aprobar, el gasto se descuenta de la billetera del trabajador</div>
            </div>
          </div>
          <span class="badge ${pendAuthCount > 0 ? 'badge-amber' : 'badge-green'}">${pendAuthCount} pend.</span>
        </div>
        ${
          !hasAuth
            ? `<div class="muted" style="font-size:13px;padding:12px;text-align:center;">Sin rendiciones pendientes de revisión.</div>`
            : `<div class="list-stack">
                ${incomingAuths
                  .slice(0, 20)
                  .map((auth) => {
                    const isPend = auth.status === 'PENDIENTE';
                    const sub = [
                      auth.projectName,
                      `${auth.itemCount} doc(s)`,
                      formatClpCurrency(auth.totalAmount),
                    ]
                      .filter(Boolean)
                      .join(' · ');
                    return `
                      <div class="exp-auth-row-card">
                        <div style="min-width:0;flex:1;">
                          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                            <strong style="font-size:13.5px;">${esc(auth.requesterName || auth.requesterEmail)}</strong>
                            ${authBadgeHtml(auth.status)}
                          </div>
                          <div class="muted" style="font-size:12px;margin-top:2px;">${esc(sub)}</div>
                          ${
                            auth.walletDebited
                              ? `<div style="font-size:11px;color:var(--primary);font-weight:700;margin-top:2px;">Billetera descontada: ${esc(formatClpCurrency(auth.debitedAmount))}</div>`
                              : ''
                          }
                        </div>
                        <button type="button" class="btn ${isPend ? 'btn-primary' : 'btn-secondary'} btn-sm" data-exp-action="review-auth" data-auth-id="${esc(auth.id)}">${isPend ? 'Revisar' : 'Ver'}</button>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>
    </div>
  `;
}

export function renderFinanceTrayHtml(advances = [], state = {}) {
  const pendCount = advances.filter(
    (a) => a.status === 'ENVIADA_A_FINANZAS' || a.status === 'APROBADA_FINANZAS_POR_ENVIAR'
  ).length;

  return `
    <div class="card exp-inbox-card ${pendCount > 0 ? 'has-pending' : ''}">
      <div class="exp-section-head" style="margin-bottom:10px;">
        <div class="exp-section-title-group">
          <span class="exp-step-icon">🏛️</span>
          <div>
            <div class="section-title">Bandeja Especial · Jefatura de Finanzas</div>
            <div class="muted" style="font-size:11.5px;">Revisa solicitudes con firma Trabajador + Supervisor, firma y deriva directo a Contabilidad</div>
          </div>
        </div>
        <span class="badge ${pendCount > 0 ? 'badge-amber' : 'badge-green'}">${pendCount} pend.</span>
      </div>
      ${
        advances.length === 0
          ? `<div class="muted" style="font-size:13px;padding:16px;text-align:center;">No hay solicitudes de anticipo en tu bandeja de Finanzas.</div>`
          : `<div class="list-stack">
              ${advances
                .map((adv) => {
                  const st = adv.status;
                  const disp = resolveEffectiveDispatchDisplay({
                    sourceRecordId: adv.id,
                    docType: 'ANTICIPO',
                    advanceStage: 'accounting',
                    outboxItems: state?.outboxDispatches || [],
                    serverDispatches: state?.serverEmailDispatches || [],
                  });
                  return `
                    <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:8px;">
                      <div class="row-between" style="gap:8px;align-items:flex-start;">
                        <div style="min-width:0;flex:1;">
                          <div style="font-weight:800;font-size:14px;">${esc(adv.requesterName || adv.requesterEmail)}</div>
                          <div style="font-weight:800;font-size:15px;color:var(--primary);margin-top:2px;">${esc(formatClpCurrency(adv.amount))} · ${esc(adv.projectName || 'General')}</div>
                          <div class="muted" style="font-size:12px;margin-top:2px;">${esc(adv.reason)}</div>
                          <div class="muted" style="font-size:11.5px;margin-top:3px;">V°B° Sup.: ${esc(adv.approverName || adv.approverEmail)} (${esc(formatIsoDateToDashDdMmYyyy(adv.supervisorResolvedDateIso))})</div>
                        </div>
                        ${advanceStatusPillHtml(st)}
                      </div>
                      ${advanceStepProgressHtml(adv)}
                      ${renderDispatchStatusHtml(disp)}
                      <div style="display:flex;gap:8px;flex-wrap:wrap;">
                        ${
                          st === 'ENVIADA_A_FINANZAS'
                            ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="review-fin-advance" data-adv-id="${esc(adv.id)}">✍️ Firmar y aprobar Finanzas</button>`
                            : ''
                        }
                        ${
                          st === 'APROBADA_FINANZAS_POR_ENVIAR' && disp.status !== 'ENVIANDO' && disp.status !== 'EN_COLA'
                            ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="send-to-accounting" data-adv-id="${esc(adv.id)}">✉️ Enviar a Contabilidad</button>`
                            : ''
                        }
                        <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-excel" data-adv-id="${esc(adv.id)}">📊 Excel</button>
                      </div>
                    </div>`;
                })
                .join('')}
            </div>`
      }
    </div>
  `;
}

export function renderAccountingTrayHtml(advances = []) {
  const pendCount = advances.filter((a) => a.status === 'ENVIADA_A_CONTABILIDAD').length;

  return `
    <div class="card exp-inbox-card ${pendCount > 0 ? 'has-pending' : ''}">
      <div class="exp-section-head" style="margin-bottom:10px;">
        <div class="exp-section-title-group">
          <span class="exp-step-icon">📒</span>
          <div>
            <div class="section-title">Bandeja Especial · Jefatura de Contabilidad</div>
            <div class="muted" style="font-size:11.5px;">Acredita el saldo en la billetera del trabajador tras validar las 3 firmas</div>
          </div>
        </div>
        <span class="badge ${pendCount > 0 ? 'badge-amber' : 'badge-green'}">${pendCount} pend.</span>
      </div>
      ${
        advances.length === 0
          ? `<div class="muted" style="font-size:13px;padding:16px;text-align:center;">No hay solicitudes pendientes en Contabilidad.</div>`
          : `<div class="list-stack">
              ${advances
                .map((adv) => {
                  const st = adv.status;
                  return `
                    <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:8px;">
                      <div class="row-between" style="gap:8px;align-items:flex-start;">
                        <div style="min-width:0;flex:1;">
                          <div style="font-weight:800;font-size:14px;">${esc(adv.requesterName || adv.requesterEmail)}</div>
                          <div style="font-weight:800;font-size:15px;color:var(--primary);margin-top:2px;">${esc(formatClpCurrency(adv.amount))} · ${esc(adv.projectName || 'General')}</div>
                          <div class="muted" style="font-size:12px;margin-top:2px;">${esc(adv.reason)}</div>
                          <div class="muted" style="font-size:11.5px;margin-top:3px;">Finanzas: ${esc(adv.financeHeadName || adv.financeHeadEmail)} (${esc(formatIsoDateToDashDdMmYyyy(adv.financeResolvedDateIso))})</div>
                        </div>
                        ${advanceStatusPillHtml(st)}
                      </div>
                      ${advanceStepProgressHtml(adv)}
                      <div style="display:flex;gap:8px;flex-wrap:wrap;">
                        ${
                          st === 'ENVIADA_A_CONTABILIDAD'
                            ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="review-acc-advance" data-adv-id="${esc(adv.id)}">💰 Aprobar y abonar saldo</button>`
                            : ''
                        }
                        <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-excel" data-adv-id="${esc(adv.id)}">📊 Excel</button>
                      </div>
                    </div>`;
                })
                .join('')}
            </div>`
      }
    </div>
  `;
}

export function openWalletLedgerModal(wallet = null, transactions = []) {
  const bal = Math.max(0, Number(wallet?.balanceClp) || 0);
  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="card-subtle row-between">
        <span style="font-weight:700;">Saldo actual disponible</span>
        <strong style="font-size:17px;color:var(--primary);">${esc(formatClpCurrency(bal))}</strong>
      </div>
      ${
        !transactions || transactions.length === 0
          ? `<div class="muted" style="padding:18px;text-align:center;">Aún no registras abonos ni descuentos en tu billetera.</div>`
          : `<div class="list-stack" style="max-height:340px;overflow-y:auto;">
              ${transactions
                .map((tx) => {
                  const isCredit = tx.type === 'ANTICIPO_APROBADO';
                  const dt = tx.createdAtMillis
                    ? formatIsoDateToDashDdMmYyyy(currentTodayDateKey(new Date(tx.createdAtMillis)))
                    : '';
                  return `
                    <div class="exp-auth-row-card">
                      <div style="min-width:0;flex:1;">
                        <div style="font-weight:800;font-size:13px;">${isCredit ? '➕ Anticipo abonado' : '➖ Rendición aprobada'}</div>
                        <div class="muted" style="font-size:11.5px;margin-top:2px;">${esc([tx.projectName, tx.note, dt].filter(Boolean).join(' · '))}</div>
                        <div class="muted" style="font-size:11px;margin-top:2px;">Saldo posterior: ${esc(formatClpCurrency(tx.balanceAfterClp))}</div>
                      </div>
                      <strong style="font-size:14px;color:${isCredit ? 'var(--primary)' : 'var(--error)'};">
                        ${isCredit ? '+' : '-'}${esc(formatClpCurrency(tx.amountClp))}
                      </strong>
                    </div>`;
                })
                .join('')}
            </div>`
      }
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-primary btn-block" id="wallet-ledger-close">Cerrar</button>
      </div>
    </div>
  `;
  openModal('📜 Historial de Billetera', bodyHtml, (body, close) => {
    body.querySelector('#wallet-ledger-close')?.addEventListener('click', close);
  });
}

export function openAdvanceRequestModal(state, setState, initialAdvance = null) {
  const activeProjects = activeProjectsOf(state);
  const initProj = initialAdvance?.projectId
    ? activeProjects.find((p) => p.id === initialAdvance.projectId) || null
    : activeProjects[0] || null;
  let selectedProjId = initialAdvance?.projectId || initProj?.id || '';
  let selectedProjName = initialAdvance?.projectName || initProj?.name || '';
  let selectedSupEmail = normalizeEmail(initialAdvance?.approverEmail || '');

  const savedSig = state.userExpenseProfile?.signatureDataUrl || '';
  let currentSig = initialAdvance?.requesterSignatureDataUrl || savedSig || '';

  const getSuperiors = (projObj) =>
    resolveExpenseSuperiorCandidates({
      currentUserEmail: state.userEmail,
      currentUserUid: state.userUid,
      effectiveRole: state.capabilities?.activePreview?.simulatedRole || null,
      effectiveAdminTier: state.capabilities?.effectiveAdminTier || null,
      isBodegueroEffective: !!state.capabilities?.isBodegueroEffective,
      selectedProject: projObj,
      allProjects: activeProjects,
      workerProfiles: state.workerProfiles || [],
      workspaceAdminsConfig: state.workspaceAdmins || null,
    });

  const initSupRes = getSuperiors(initProj);
  if (!selectedSupEmail || !initSupRes.candidates.some((c) => normalizeEmail(c.email) === selectedSupEmail)) {
    selectedSupEmail = initSupRes.candidates[0]?.email || '';
  }

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      ${
        initialAdvance
          ? `<div class="banner banner-rejected" style="font-size:12px;">
              <strong>Reenvío tras rechazo:</strong> ${esc(initialAdvance.rejectedByRole || '')} · ${esc(initialAdvance.rejectionComment || '')}
            </div>`
          : ''
      }
      <div class="field" style="margin-bottom:0;">
        <label for="adv-req-amount">Monto del anticipo ($ CLP)</label>
        <input type="number" inputmode="numeric" min="1" step="1" class="input" id="adv-req-amount" value="${
          initialAdvance?.amount > 0 ? Math.round(initialAdvance.amount) : ''
        }" placeholder="Ej. 150000" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="adv-req-reason">Motivo del anticipo</label>
        <textarea class="textarea" id="adv-req-reason" rows="2" maxlength="500" placeholder="Ej. Compra de repuestos urgentes, combustible y alimentación en parque">${esc(initialAdvance?.reason || '')}</textarea>
      </div>
      <div>
        <div class="muted" style="font-size:11.5px;font-weight:700;margin-bottom:6px;">Proyecto</div>
        <div class="chips-scroll" id="adv-proj-chips">
          ${activeProjects
            .map(
              (p) => `<button type="button" class="chip ${selectedProjId === p.id ? 'selected' : ''}" data-adv-proj-id="${esc(p.id)}" data-adv-proj-name="${esc(p.name)}">${esc(p.name)}</button>`
            )
            .join('')}
        </div>
        <input type="text" class="input" style="margin-top:6px;" id="adv-req-projname" value="${esc(selectedProjName)}" maxlength="120" placeholder="Nombre del proyecto o centro de costo" />
      </div>
      <div>
        <div class="muted" style="font-size:11.5px;font-weight:700;margin-bottom:6px;">Supervisor o superior que autoriza (excluye tu cuenta)</div>
        <div class="chips-row" id="adv-sup-chips"></div>
        <div class="muted" id="adv-sup-note" style="font-size:11.5px;margin-top:4px;"></div>
      </div>
      <div>
        <div style="font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:6px;">Tu firma de solicitante</div>
        <div class="exp-sig-canvas-wrap">
          <canvas id="adv-req-sig-canvas" width="560" height="170"></canvas>
        </div>
        <div class="exp-grid-2" style="margin-top:8px;">
          <button type="button" class="btn btn-secondary btn-sm" id="adv-req-sig-clear">🗑️ Limpiar firma</button>
          ${
            savedSig
              ? `<button type="button" class="btn btn-tonal btn-sm" id="adv-req-sig-saved">✍️ Usar mi firma</button>`
              : `<span></span>`
          }
        </div>
      </div>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="adv-req-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="adv-req-submit">${initialAdvance ? 'Reenviar solicitud' : 'Enviar solicitud'}</button>
      </div>
    </div>
  `;

  openModal(initialAdvance ? '✏️ Corregir solicitud de anticipo' : '💸 Solicitar anticipo', bodyHtml, (body, close) => {
    const supChipsEl = body.querySelector('#adv-sup-chips');
    const supNoteEl = body.querySelector('#adv-sup-note');
    const projInputEl = body.querySelector('#adv-req-projname');

    function renderSuperiorChips() {
      const projObj =
        activeProjects.find((p) => p.id === selectedProjId) ||
        activeProjects.find((p) => p.name.toLowerCase() === String(projInputEl.value || '').trim().toLowerCase()) ||
        null;
      const supRes = getSuperiors(projObj);
      if (supRes.candidates.length === 0) {
        selectedSupEmail = '';
        supChipsEl.innerHTML = '';
        supNoteEl.textContent = 'No hay otro supervisor o administrativo disponible para autorizar.';
        return;
      }
      if (!supRes.candidates.some((c) => normalizeEmail(c.email) === selectedSupEmail)) {
        selectedSupEmail = supRes.candidates[0].email;
      }
      supNoteEl.textContent = supRes.usedAdminFallback
        ? 'Proyecto sin supervisor asignado: se muestran Administrativos de respaldo.'
        : '';
      supChipsEl.innerHTML = supRes.candidates
        .map(
          (c) =>
            `<button type="button" class="chip ${normalizeEmail(c.email) === selectedSupEmail ? 'selected' : ''}" data-pick-sup="${esc(c.email)}">${esc(c.displayName)} · ${esc(c.roleLabel)}</button>`
        )
        .join('');
      supChipsEl.querySelectorAll('[data-pick-sup]').forEach((chip) => {
        chip.addEventListener('click', () => {
          selectedSupEmail = normalizeEmail(chip.dataset.pickSup || '');
          renderSuperiorChips();
        });
      });
    }

    renderSuperiorChips();

    body.querySelectorAll('[data-adv-proj-id]').forEach((btn) => {
      btn.addEventListener('click', () => {
        selectedProjId = btn.dataset.advProjId || '';
        selectedProjName = btn.dataset.advProjName || '';
        projInputEl.value = selectedProjName;
        body.querySelectorAll('[data-adv-proj-id]').forEach((b) => {
          b.classList.toggle('selected', b.dataset.advProjId === selectedProjId);
        });
        renderSuperiorChips();
      });
    });

    projInputEl?.addEventListener('input', () => {
      selectedProjName = projInputEl.value;
      const match = activeProjects.find((p) => p.name.toLowerCase() === selectedProjName.trim().toLowerCase());
      selectedProjId = match?.id || '';
      renderSuperiorChips();
    });

    const canvas = body.querySelector('#adv-req-sig-canvas');
    const ctx = canvas.getContext('2d');
    let hasDrawnNew = false;
    const pad = attachAdvanceSignaturePad(canvas, {
      onStrokeStart: () => {
        hasDrawnNew = true;
      },
    });

    function drawCurrentSig() {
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
    if (currentSig) drawCurrentSig();

    body.querySelector('#adv-req-sig-clear')?.addEventListener('click', () => {
      hasDrawnNew = false;
      currentSig = '';
      pad.clear();
    });
    body.querySelector('#adv-req-sig-saved')?.addEventListener('click', () => {
      pad.strokes.length = 0;
      hasDrawnNew = false;
      currentSig = savedSig;
      drawCurrentSig();
    });
    body.querySelector('#adv-req-cancel')?.addEventListener('click', close);

    const submitBtn = body.querySelector('#adv-req-submit');
    submitBtn?.addEventListener('click', async () => {
      const amt = parseClpAmount(body.querySelector('#adv-req-amount').value);
      const reason = body.querySelector('#adv-req-reason').value.trim();
      const finalProjName = projInputEl.value.trim();
      const finalSig =
        hasDrawnNew && pad.strokes.length > 0 ? canvas.toDataURL('image/png') : currentSig;

      if (amt <= 0) return showToast('Ingresa un monto mayor a $0');
      if (!reason) return showToast('Ingresa el motivo del anticipo');
      if (!selectedSupEmail) return showToast('Selecciona un supervisor o superior');
      if (!finalSig || !finalSig.startsWith('data:image/png;base64,')) {
        return showToast('Dibuja o usa tu firma para enviar el anticipo');
      }

      const projObj = activeProjects.find((p) => p.id === selectedProjId) || null;
      const supCand = getSuperiors(projObj).candidates.find((c) => normalizeEmail(c.email) === selectedSupEmail);
      const prof = state.userExpenseProfile || {};
      const workerFicha = resolveWorkerProfileForIdentity(
        state.workerProfiles || [],
        state.userEmail,
        state.userDisplayName
      );
      const settings = state.workspaceExpenseSettings || {};

      submitBtn.disabled = true;
      try {
        if (!savedSig && finalSig) {
          saveUserExpenseProfile({
            workerName: prof.workerName || workerFicha?.displayName || state.userDisplayName || '',
            workerRut: prof.workerRut || '',
            workerRole: prof.workerRole || state.capabilities?.statusLabel || '',
            signatureDataUrl: finalSig,
          }).catch(() => {});
        }
        await submitOrResubmitExpenseAdvance({
          existingAdvanceId: initialAdvance?.id || '',
          requesterName: prof.workerName || workerFicha?.displayName || state.userDisplayName || state.userEmail,
          requesterRut: prof.workerRut || '',
          requesterRole: prof.workerRole || state.capabilities?.statusLabel || '',
          projectId: selectedProjId,
          projectName: finalProjName || 'General / Operacional',
          amount: amt,
          reason,
          requesterSignatureDataUrl: finalSig,
          approverEmail: selectedSupEmail,
          approverName: supCand?.displayName || selectedSupEmail,
          approverRole: supCand?.roleLabel || 'Supervisor',
          financeHeadEmail: settings.financeHeadEmail || '',
          accountingHeadEmail: settings.accountingHeadEmail || '',
        });
        showToast(initialAdvance ? 'Solicitud corregida y reenviada' : 'Solicitud de anticipo enviada');
        close();
      } catch (err) {
        submitBtn.disabled = false;
        showToast(err?.message || 'No se pudo enviar la solicitud');
      }
    });
  });
}

export function openAdvanceReviewModal(mode, state, advance, setState = null) {
  if (!advance) return;
  const isAccounting = mode === 'accounting';
  const isFinance = mode === 'finance';
  const savedSig = state.userExpenseProfile?.signatureDataUrl || '';
  let currentSig = savedSig || '';
  const todayFormatted = formatIsoDateToDashDdMmYyyy(currentTodayDateKey());

  const title = isAccounting
    ? '💰 Aprobar y abonar saldo'
    : isFinance
      ? '🏛️ Revisión Jefatura de Finanzas'
      : '🛡️ Revisión Supervisor / Superior';

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="card-subtle">
        <div style="font-weight:800;font-size:14.5px;">${esc(advance.requesterName || advance.requesterEmail)}</div>
        <div style="font-weight:800;font-size:16px;color:var(--primary);margin-top:3px;">${esc(formatClpCurrency(advance.amount))}</div>
        ${advance.projectName ? `<div class="muted" style="font-size:12px;margin-top:2px;">Proyecto: ${esc(advance.projectName)}</div>` : ''}
        <div style="font-size:12.5px;margin-top:4px;"><strong>Motivo:</strong> ${esc(advance.reason)}</div>
        ${
          advance.approverSignatureDataUrl
            ? `<div class="muted" style="font-size:11.5px;margin-top:4px;">✓ Firmado por Supervisor: ${esc(advance.approverName || advance.approverEmail)}</div>`
            : ''
        }
        ${
          advance.financeSignatureDataUrl
            ? `<div class="muted" style="font-size:11.5px;margin-top:2px;">✓ Firmado por Finanzas: ${esc(advance.financeHeadName || advance.financeHeadEmail)}</div>`
            : ''
        }
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="adv-rev-decision">Decisión (fecha automática: ${esc(todayFormatted)})</label>
        <select class="select" id="adv-rev-decision">
          <option value="APPROVE" selected>${
            isAccounting
              ? 'Aprobar y abonar a Billetera (+' + formatClpCurrency(advance.amount) + ')'
              : 'Aprobar y firmar'
          }</option>
          <option value="REJECT">Rechazar solicitud (notifica a toda la cadena)</option>
        </select>
      </div>

      <div class="field" style="margin-bottom:0;">
        <label id="adv-rev-comment-lbl" for="adv-rev-comment">Comentario (opcional al aprobar / obligatorio al rechazar)</label>
        <textarea class="textarea" id="adv-rev-comment" rows="2" maxlength="400" placeholder="Observaciones o motivo del rechazo"></textarea>
      </div>

      ${
        isAccounting
          ? ''
          : `<div id="adv-rev-sig-block">
              <div style="font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:6px;">${
                isFinance ? 'Firma Jefatura de Finanzas' : 'Firma V°B° Supervisor / Superior'
              }</div>
              <div class="exp-sig-canvas-wrap">
                <canvas id="adv-rev-sig-canvas" width="560" height="170"></canvas>
              </div>
              <div class="exp-grid-2" style="margin-top:8px;">
                <button type="button" class="btn btn-secondary btn-sm" id="adv-rev-sig-clear">🗑️ Limpiar</button>
                ${
                  savedSig
                    ? `<button type="button" class="btn btn-tonal btn-sm" id="adv-rev-sig-saved">✍️ Usar mi firma</button>`
                    : `<span></span>`
                }
              </div>
            </div>`
      }

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="adv-rev-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="adv-rev-submit">Confirmar</button>
      </div>
    </div>
  `;

  openModal(title, bodyHtml, (body, close) => {
    const decisionEl = body.querySelector('#adv-rev-decision');
    const commentEl = body.querySelector('#adv-rev-comment');
    const commentLbl = body.querySelector('#adv-rev-comment-lbl');
    const sigBlock = body.querySelector('#adv-rev-sig-block');

    decisionEl?.addEventListener('change', () => {
      const rej = decisionEl.value === 'REJECT';
      commentLbl.textContent = rej
        ? 'Motivo del rechazo (obligatorio — notifica a toda la cadena)'
        : 'Comentario (opcional)';
      if (sigBlock) sigBlock.style.display = rej ? 'none' : '';
    });

    let pad = null;
    let hasDrawnNew = false;
    const canvas = body.querySelector('#adv-rev-sig-canvas');
    if (canvas) {
      const ctx = canvas.getContext('2d');
      pad = attachAdvanceSignaturePad(canvas, {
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
      body.querySelector('#adv-rev-sig-clear')?.addEventListener('click', () => {
        hasDrawnNew = false;
        currentSig = '';
        pad.clear();
      });
      body.querySelector('#adv-rev-sig-saved')?.addEventListener('click', () => {
        pad.strokes.length = 0;
        hasDrawnNew = false;
        currentSig = savedSig;
        drawCur();
      });
    }

    body.querySelector('#adv-rev-cancel')?.addEventListener('click', close);
    const submitBtn = body.querySelector('#adv-rev-submit');
    submitBtn?.addEventListener('click', async () => {
      const approve = decisionEl.value === 'APPROVE';
      const comment = commentEl.value.trim();
      if (!approve && !comment) {
        return showToast('Ingresa el motivo del rechazo');
      }
      const prof = state.userExpenseProfile || {};
      const actorName = prof.workerName || state.userDisplayName || state.userEmail;
      const actorRole = prof.workerRole || state.capabilities?.statusLabel || 'Superior';
      const settings = state.workspaceExpenseSettings || {};

      let finalSig = '';
      if (!isAccounting && approve) {
        finalSig =
          hasDrawnNew && pad && pad.strokes.length > 0 ? canvas.toDataURL('image/png') : currentSig;
        if (!finalSig || !finalSig.startsWith('data:image/png;base64,')) {
          return showToast('Dibuja o usa tu firma para aprobar');
        }
      }

      submitBtn.disabled = true;
      try {
        if (isAccounting) {
          await finalizeAdvanceAsAccounting(advance.id, {
            approve,
            comment,
            accountingHeadName: actorName,
          });
          showToast(approve ? 'Anticipo aprobado y acreditado en Billetera' : 'Anticipo rechazado y cadena notificada');
          close();
        } else if (isFinance) {
          await resolveAdvanceAsFinance(advance.id, {
            approve,
            signatureDataUrl: finalSig,
            comment,
            financeHeadName: actorName,
            accountingHeadEmail: settings.accountingHeadEmail || advance.accountingHeadEmail || '',
          });
          close();
          if (approve) {
            const updatedAdv = {
              ...advance,
              financeHeadEmail: state.userEmail,
              financeHeadName: actorName,
              financeSignatureDataUrl: finalSig,
              financeResolvedDateIso: currentTodayDateKey(),
              status: 'APROBADA_FINANZAS_POR_ENVIAR',
              accountingHeadEmail: settings.accountingHeadEmail || advance.accountingHeadEmail || '',
            };
            openDirectSendAdvanceModal('accounting', state, setState, updatedAdv);
          } else {
            showToast('Anticipo rechazado y cadena notificada');
          }
        } else {
          await resolveAdvanceAsSupervisor(advance.id, {
            approve,
            signatureDataUrl: finalSig,
            comment,
            approverName: actorName,
            approverRole: actorRole,
            financeHeadEmail: settings.financeHeadEmail || advance.financeHeadEmail || '',
            accountingHeadEmail: settings.accountingHeadEmail || advance.accountingHeadEmail || '',
          });
          close();
          if (approve) {
            const updatedAdv = {
              ...advance,
              approverName: actorName,
              approverRole: actorRole,
              approverSignatureDataUrl: finalSig,
              supervisorResolvedDateIso: currentTodayDateKey(),
              status: 'APROBADA_SUPERVISOR_POR_ENVIAR',
              financeHeadEmail: settings.financeHeadEmail || advance.financeHeadEmail || '',
            };
            openDirectSendAdvanceModal('finance', state, setState, updatedAdv);
          } else {
            showToast('Anticipo rechazado y cadena notificada');
          }
        }
      } catch (err) {
        submitBtn.disabled = false;
        showToast(err?.message || 'No se pudo procesar la resolución');
      }
    });
  });
}

export function openDirectSendAdvanceModal(stage, state, setState, advance) {
  if (!advance) return;
  const isToFinance = stage === 'finance';
  const settings = state.workspaceExpenseSettings || {};
  const initTo = isToFinance
    ? settings.financeHeadEmail || advance.financeHeadEmail || ''
    : settings.accountingHeadEmail || advance.accountingHeadEmail || '';
  const initSubj = isToFinance
    ? buildAdvanceToFinanceEmailSubject(advance)
    : buildAdvanceToAccountingEmailSubject(advance);
  const initBody = isToFinance
    ? buildAdvanceToFinanceEmailBody(advance)
    : buildAdvanceToAccountingEmailBody(advance);
  const workerCopyEmail = normalizeEmail(state.userEmail || advance.approverEmail || '');
  const idRendicion = generateUniqueDispatchId('ANTICIPO');

  const prebuilt = buildExpenseAdvanceExcelFile(advance);
  const excelKb = Math.max(1, Math.round((prebuilt.blob?.size || 0) / 1024));
  const stageTargetLabel = isToFinance ? 'Jefa de Finanzas' : 'Jefa de Contabilidad';

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="exp-ios-share-banner">
        <div style="font-weight:800;font-size:13px;">📎 ${esc(defaultExpenseAdvanceFileName(advance))} (${excelKb} KB)</div>
        <div style="font-size:12px;margin-top:2px;">${esc(formatClpCurrency(advance.amount))} · ${esc(advance.requesterName || advance.requesterEmail)}</div>
        <div style="font-size:11.5px;opacity:0.9;margin-top:4px;">El envío automático adjuntará el Excel con las firmas y dejará disponible la solicitud en la bandeja de ${esc(stageTargetLabel)}, con copia CC a <strong>${esc(workerCopyEmail)}</strong>.</div>
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="adv-mail-to">Para (${esc(stageTargetLabel)})</label>
        <input type="email" class="input" id="adv-mail-to" value="${esc(initTo)}" placeholder="${isToFinance ? 'eyubith.solano@core-tec.cl' : 'jocelyn.nunez@core-tec.cl'}" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="adv-mail-subj">Asunto (${esc(idRendicion)})</label>
        <input type="text" class="input" id="adv-mail-subj" value="${esc(initSubj)}" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="adv-mail-body">Mensaje adicional</label>
        <textarea class="textarea" id="adv-mail-body" rows="4">${esc(initBody)}</textarea>
      </div>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="adv-mail-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="adv-mail-send-direct">✉️ Enviar a ${esc(stageTargetLabel)}</button>
      </div>
    </div>
  `;

  openModal(`✉️ Enviar anticipo a ${stageTargetLabel}`, bodyHtml, (body, close) => {
    body.querySelector('#adv-mail-cancel')?.addEventListener('click', close);
    const sendBtn = body.querySelector('#adv-mail-send-direct');
    sendBtn?.addEventListener('click', async () => {
      const to = body.querySelector('#adv-mail-to').value.trim();
      const subject = body.querySelector('#adv-mail-subj').value.trim();
      const msgBody = body.querySelector('#adv-mail-body').value.trim();

      if (!to || !to.includes('@')) {
        return showToast(`Ingresa un correo válido para ${stageTargetLabel}`);
      }

      sendBtn.disabled = true;
      try {
        await enqueueDispatchItem({
          idRendicion,
          docType: 'ANTICIPO',
          advanceStage: stage,
          sourceRecordId: advance.id,
          requesterUid: state.userUid,
          nombreTrabajador: advance.requesterName || advance.requesterEmail,
          correoTrabajador: workerCopyEmail,
          proyecto: advance.projectName || 'General',
          correoDestino: to,
          ccEmails: settings.defaultCcEmails || '',
          asunto: subject,
          resumen: {
            amount: advance.amount,
            totalAmount: advance.amount,
            reason: advance.reason,
            workerRut: advance.requesterRut || '',
            workerRole: advance.requesterRole || '',
            customMessage: msgBody,
          },
          excelFileName: prebuilt.fileName,
          excelBlob: prebuilt.blob,
          fotos: [],
        });
        const items = await idbGetAllOutboxItems();
        setState?.({ outboxDispatches: items });
        close();
        if (!isDeviceOnline()) {
          showToast(OFFLINE_SAVED_NOTICE);
        } else {
          showToast(`Enviando anticipo (${idRendicion}) a ${stageTargetLabel}…`);
          if (typeof window !== 'undefined') {
            window.dispatchEvent(new CustomEvent('avance:process-email-outbox'));
          }
        }
      } catch (err) {
        sendBtn.disabled = false;
        showToast(err?.message || 'No se pudo encolar el envío');
      }
    });
  });
}
