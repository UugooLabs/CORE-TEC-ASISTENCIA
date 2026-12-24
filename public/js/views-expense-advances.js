import {
  EXPENSE_ADVANCE_STATUS_LABELS,
  EXPENSE_MONTH_CLASSIFICATION,
  buildAdvanceToAccountingEmailBody,
  buildAdvanceToAccountingEmailSubject,
  buildAdvanceToFinanceEmailBody,
  buildAdvanceToFinanceEmailSubject,
  checkAdvanceEligibility,
  classifyExpenseItemMonth,
  currentTodayDateKey,
  formatClpCurrency,
  formatIsoDateToDashDdMmYyyy,
  isAccountingConformingStatus,
  isAdvanceRejectedStatus,
  normalizeEmail,
  resolveExpenseSuperiorCandidates,
  resolveWorkerProfileForIdentity,
} from './models.js';
import {
  acknowledgeAdvanceRejection,
  archiveAndCloseExpenseAuthorization,
  finalizeAdvanceAsAccounting,
  finalizeExpenseAuthorizationAsAccounting,
  isDeviceOnline,
  resolveAdvanceAsFinance,
  resolveAdvanceAsSupervisor,
  resolveExpenseAuthorizationAsFinance,
  saveUserExpenseProfile,
  submitOrResubmitExpenseAdvance,
} from './repository.js';
import {
  buildAnticipoFirmasPdfBlob,
  buildAnticipoPdfFileName,
  buildRendicionPdfPackage,
} from './expense-pdf.js';
import {
  OFFLINE_SAVED_NOTICE,
  compressProofFileToDataUrl,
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

export function triggerPdfDownload(blobOrFile, fileName) {
  if (typeof document === 'undefined' || !blobOrFile) return;
  const url = URL.createObjectURL(blobOrFile);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName || blobOrFile.name || 'documento.pdf';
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

export async function shareOrDownloadPdfBundles(pdfBundles = []) {
  const valid = (Array.isArray(pdfBundles) ? pdfBundles : []).filter((b) => b && b.blob);
  if (valid.length === 0) return false;
  const files = valid.map((b) =>
    typeof File !== 'undefined'
      ? new File([b.blob], b.fileName || 'Documento.pdf', { type: 'application/pdf' })
      : b.blob
  );
  if (isIosDevice() && canShareFilesWithNavigator(files)) {
    try {
      await navigator.share({
        files,
        title: valid[0].fileName || 'Documentos PDF',
      });
      return true;
    } catch (err) {
      if (err?.name === 'AbortError') return false;
    }
  }
  valid.forEach((b, idx) => {
    setTimeout(() => {
      triggerPdfDownload(b.blob, b.fileName || `Documento_${idx + 1}.pdf`);
    }, idx * 220);
  });
  return true;
}

function attachAdvanceSignaturePad(canvas, { onStrokeStart, onStrokesChange } = {}) {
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
  const done2 =
    [
      'APROBADA_SUPERVISOR_POR_ENVIAR',
      'ENVIADA_A_FINANZAS',
      'APROBADA_FINANZAS_POR_ENVIAR',
      'ENVIADA_A_CONTABILIDAD',
      'CONTABILIZADA_APROBADA',
    ].includes(st) ||
    (rej && st !== 'RECHAZADA_SUPERVISOR');
  const done3 =
    [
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

export function renderWalletHeroCardHtml(wallet = null, inTransitCount = 0, eligibility = null) {
  const w = wallet || {};
  const balance = Math.max(0, Number(w.balanceClp) || 0);
  const credited = Math.max(0, Number(w.totalCreditedClp) || 0);
  const debited = Math.max(0, Number(w.totalDebitedClp) || 0);
  const blocked = eligibility && eligibility.allowed === false;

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
      ${
        blocked
          ? `<div style="margin-top:10px;padding:8px 10px;border-radius:10px;background:rgba(220,38,38,0.22);border:1px solid rgba(254,202,202,0.55);font-size:11.5px;color:#fff;font-weight:700;">
              🔒 Bloqueo Sección 12 ADM-PR-02: ${esc(eligibility.reasonText)}
            </div>`
          : ''
      }
      <div class="wallet-hero-actions">
        <button type="button" class="btn btn-primary btn-sm" style="flex:1;background:#ffffff;color:#0f3a25;${blocked ? 'opacity:0.65;' : ''}" data-adv-action="open-new-advance">${blocked ? '🔒 Anticipo bloqueado' : '+ Solicitar anticipo'}</button>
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
            <div class="muted" style="font-size:11.5px;">Seguimiento: Supervisor → Finanzas (depósito + abono) → Contabilidad (3ª firma)</div>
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
                    ${
                      adv.transferReceiptDataUrl
                        ? `<div style="font-size:11px;color:var(--primary);font-weight:700;margin-top:3px;">✓ Transferido el ${esc(formatIsoDateToDashDdMmYyyy(adv.transferDateIso || adv.accountingResolvedDateIso))} · Comprobante adjunto</div>`
                        : ''
                    }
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
                  <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-pdf" data-adv-id="${esc(adv.id)}">📄 PDF ADM-FO-06</button>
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

export function renderRendicionLifecycleChipsHtml(auth) {
  if (!auth) return '';
  const badges = [];
  if (auth.rendicionNumber) {
    badges.push(`<span class="badge badge-green">N° ${esc(auth.rendicionNumber)}</span>`);
  }
  const accSt = String(auth.accountingStatus || '').toUpperCase();
  if (isAccountingConformingStatus(accSt)) {
    badges.push(`<span class="badge badge-green">Contabilidad: Conforme</span>`);
  } else if (accSt === 'OBSERVADA_CONTABILIDAD') {
    badges.push(`<span class="badge badge-amber">Contabilidad: Observada</span>`);
  } else if (accSt === 'RECHAZADA_CONTABILIDAD') {
    badges.push(`<span class="badge badge-red">Contabilidad: Rechazada</span>`);
  } else if (accSt === 'PENDIENTE_CONTABILIDAD') {
    badges.push(`<span class="badge badge-amber">En Contabilidad (Et. 5)</span>`);
  }

  const finSt = String(auth.financeStatus || '').toUpperCase();
  if (finSt === 'APROBADA_FINANZAS') {
    badges.push(`<span class="badge badge-green">Finanzas: Aprobada</span>`);
  } else if (finSt === 'OBSERVADA_FINANZAS') {
    badges.push(`<span class="badge badge-amber">Finanzas: Observada</span>`);
  } else if (finSt === 'RECHAZADA_FINANZAS') {
    badges.push(`<span class="badge badge-red">Finanzas: Rechazada</span>`);
  } else if (finSt === 'PENDIENTE_FINANZAS') {
    badges.push(`<span class="badge badge-amber">En Finanzas (Et. 6)</span>`);
  }

  const sett = String(auth.settlementType || '').toUpperCase();
  const retSt = String(auth.returnStatus || '').toUpperCase();
  if (sett === 'REEMBOLSO') {
    badges.push(`<span class="badge badge-green">Reembolso: ${esc(formatClpCurrency(auth.reimbursementAmount || auth.settlementAmount || 0))}</span>`);
  } else if (sett === 'DEVOLUCION') {
    const retLbl =
      retSt === 'DEVOLUCION_VALIDADA'
        ? 'Devolución validada'
        : retSt === 'DEVOLUCION_ENVIADA'
          ? 'Devolución enviada'
          : 'Devolución pendiente';
    badges.push(
      `<span class="badge ${retSt === 'DEVOLUCION_VALIDADA' || retSt === 'DEVOLUCION_ENVIADA' ? 'badge-green' : 'badge-red'}">${esc(retLbl)}</span>`
    );
  } else if (sett === 'MANTENER_EN_BILLETERA') {
    badges.push(`<span class="badge badge-oficina">Saldo en billetera</span>`);
  }

  const archSt = String(auth.accountingArchiveStatus || '').toUpperCase();
  if (archSt === 'ARCHIVADA_CERRADA') {
    badges.push(`<span class="badge badge-green">Archivada y cerrada</span>`);
  } else if (archSt === 'PENDIENTE_ARCHIVO') {
    badges.push(`<span class="badge badge-amber">Pendiente archivo</span>`);
  }
  return badges.join('');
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
              <div class="muted" style="font-size:11.5px;">Firma el V°B° y envía PDF ADM-FO-06 directo a Jefatura de Finanzas</div>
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
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="send-to-finance" data-adv-id="${esc(adv.id)}">✉️ Enviar PDF a Finanzas</button>`
                              : ''
                          }
                          <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-pdf" data-adv-id="${esc(adv.id)}">📄 PDF</button>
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
              <div class="section-title">Rendiciones de gastos por autorizar (Etapa 2)</div>
              <div class="muted" style="font-size:11.5px;">Tu V°B° pasa a revisión documental de Contabilidad (no descuenta la billetera aún)</div>
            </div>
          </div>
          <span class="badge ${pendAuthCount > 0 ? 'badge-amber' : 'badge-green'}">${pendAuthCount} pend.</span>
        </div>
        ${
          !hasAuth
            ? `<div class="muted" style="font-size:13px;padding:12px;text-align:center;">Sin rendiciones pendientes de revisión.</div>`
            : `<div class="list-stack">
                ${incomingAuths
                  .slice(0, 25)
                  .map((auth) => {
                    const isPend = auth.status === 'PENDIENTE';
                    const djCount = (auth.items || []).filter(
                      (it) => it.isSwornDeclaration || it.hasReceipt === false
                    ).length;
                    const sub = [
                      auth.projectName,
                      `${auth.itemCount} doc(s)`,
                      formatClpCurrency(auth.totalAmount),
                    ]
                      .filter(Boolean)
                      .join(' · ');
                    return `
                      <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:6px;">
                        <div class="row-between" style="gap:8px;align-items:center;">
                          <div style="min-width:0;flex:1;">
                            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                              <strong style="font-size:13.5px;">${esc(auth.requesterName || auth.requesterEmail)}</strong>
                              ${authBadgeHtml(auth.status)}
                              ${renderRendicionLifecycleChipsHtml(auth)}
                              ${djCount > 0 ? `<span class="badge badge-amber">${djCount} Decl. Jurada</span>` : ''}
                            </div>
                            <div class="muted" style="font-size:12px;margin-top:2px;">${esc(sub)}</div>
                          </div>
                          <button type="button" class="btn ${isPend ? 'btn-primary' : 'btn-secondary'} btn-sm" data-exp-action="review-auth" data-auth-id="${esc(auth.id)}">${isPend ? 'Revisar' : 'Ver'}</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>
    </div>
  `;
}

export function renderFinanceTrayHtml(advances = [], rendicionAuthorizations = [], state = {}) {
  const pendAdvCount = advances.filter(
    (a) => a.status === 'ENVIADA_A_FINANZAS' || a.status === 'APROBADA_FINANZAS_POR_ENVIAR'
  ).length;
  const finRendiciones = (Array.isArray(rendicionAuthorizations) ? rendicionAuthorizations : []).filter(
    (r) =>
      r.status === 'APROBADA' &&
      (isAccountingConformingStatus(r.accountingStatus) || Boolean(r.financeStatus))
  );
  const pendRendCount = finRendiciones.filter(
    (r) => !r.financeStatus || r.financeStatus === 'PENDIENTE_FINANZAS'
  ).length;

  return `
    <div class="list-stack">
      <div class="card exp-inbox-card ${pendRendCount > 0 ? 'has-pending' : ''}">
        <div class="exp-section-head" style="margin-bottom:10px;">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">🏛️</span>
            <div>
              <div class="section-title">Rendiciones · Aprobación Final Finanzas (Etapas 6 y 7)</div>
              <div class="muted" style="font-size:11.5px;">Aprueba y descuenta billetera (sin firma PDF) · Define Reembolso / Devolución / Mantener saldo y envía archivo mensual</div>
            </div>
          </div>
          <span class="badge ${pendRendCount > 0 ? 'badge-amber' : 'badge-green'}">${pendRendCount} pend.</span>
        </div>
        ${
          finRendiciones.length === 0
            ? `<div class="muted" style="font-size:13px;padding:14px;text-align:center;">No hay rendiciones conformes de Contabilidad pendientes en Finanzas.</div>`
            : `<div class="list-stack">
                ${finRendiciones
                  .map((auth) => {
                    const diff = (Number(auth.totalAmount) || 0) - (Number(auth.advanceAmountSnapshot) || 0);
                    const canResolve = !auth.financeStatus || auth.financeStatus === 'PENDIENTE_FINANZAS';
                    const canSendToAcc =
                      auth.financeStatus === 'APROBADA_FINANZAS' &&
                      auth.returnStatus !== 'PENDIENTE_TRABAJADOR';
                    const diffLabel =
                      diff > 0.5
                        ? `Reembolso al trabajador: ${formatClpCurrency(diff)}`
                        : diff < -0.5
                          ? `Saldo a favor empresa: ${formatClpCurrency(Math.abs(diff))}`
                          : 'Sin diferencia ($0)';
                    return `
                      <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:8px;">
                        <div class="row-between" style="gap:8px;align-items:flex-start;">
                          <div style="min-width:0;flex:1;">
                            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                              <strong style="font-size:14px;">${esc(auth.requesterName || auth.requesterEmail)}</strong>
                              ${renderRendicionLifecycleChipsHtml(auth)}
                            </div>
                            <div style="font-weight:800;font-size:15px;color:var(--primary);margin-top:2px;">
                              Rendido: ${esc(formatClpCurrency(auth.totalAmount))} · Anticipo: ${esc(formatClpCurrency(auth.advanceAmountSnapshot))}
                            </div>
                            <div class="muted" style="font-size:12px;margin-top:2px;">
                              ${esc(auth.projectName || 'General')} · ${esc(diffLabel)}
                            </div>
                            ${
                              auth.financeComment
                                ? `<div class="muted" style="font-size:11.5px;margin-top:2px;">Obs. Finanzas: ${esc(auth.financeComment)}</div>`
                                : ''
                            }
                          </div>
                        </div>
                        <div style="display:flex;gap:8px;flex-wrap:wrap;">
                          ${
                            canResolve
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-exp-action="review-fin-rendicion" data-auth-id="${esc(auth.id)}">🏛️ Aprobar / Liquidar (Et. 6-7)</button>`
                              : ''
                          }
                          ${
                            canSendToAcc
                              ? `<button type="button" class="btn btn-tonal btn-sm" style="flex:1;" data-exp-action="send-rendicion-archive-email" data-auth-id="${esc(auth.id)}">✉️ Enviar Archivo Mensual a Contabilidad</button>`
                              : ''
                          }
                          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="download-auth-pdfs" data-auth-id="${esc(auth.id)}">📄 PDFs</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <div class="card exp-inbox-card ${pendAdvCount > 0 ? 'has-pending' : ''}">
        <div class="exp-section-head" style="margin-bottom:10px;">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">💸</span>
            <div>
              <div class="section-title">Anticipos · Jefatura de Finanzas (ADM-FO-06)</div>
              <div class="muted" style="font-size:11.5px;">Aprueba, adjunta el comprobante bancario del depósito y abona el saldo al trabajador (deriva a Contabilidad)</div>
            </div>
          </div>
          <span class="badge ${pendAdvCount > 0 ? 'badge-amber' : 'badge-green'}">${pendAdvCount} pend.</span>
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
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="review-fin-advance" data-adv-id="${esc(adv.id)}">💰 Adjuntar depósito y abonar</button>`
                              : ''
                          }
                          ${
                            st === 'APROBADA_FINANZAS_POR_ENVIAR' && disp.status !== 'ENVIANDO' && disp.status !== 'EN_COLA'
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="send-to-accounting" data-adv-id="${esc(adv.id)}">✉️ Enviar PDF + Depósito a Contabilidad</button>`
                              : ''
                          }
                          <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-pdf" data-adv-id="${esc(adv.id)}">📄 PDF</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>
    </div>
  `;
}

export function renderAccountingTrayHtml(advances = [], rendicionAuthorizations = []) {
  const pendAdvCount = advances.filter((a) => a.status === 'ENVIADA_A_CONTABILIDAD').length;
  const approvedRendiciones = Array.isArray(rendicionAuthorizations) ? rendicionAuthorizations : [];
  const stage5Pending = approvedRendiciones.filter(
    (r) =>
      r.status === 'APROBADA' &&
      !isAccountingConformingStatus(r.accountingStatus) &&
      r.accountingStatus !== 'RECHAZADA_CONTABILIDAD' &&
      r.accountingStatus !== 'OBSERVADA_CONTABILIDAD'
  ).length;
  const stage8Items = approvedRendiciones.filter(
    (r) =>
      r.financeStatus === 'APROBADA_FINANZAS' &&
      (r.accountingArchiveStatus === 'PENDIENTE_ARCHIVO' ||
        r.accountingArchiveStatus === 'ARCHIVADA_CERRADA' ||
        r.returnStatus === 'DEVOLUCION_ENVIADA')
  );
  const stage8Pending = stage8Items.filter((r) => r.accountingArchiveStatus !== 'ARCHIVADA_CERRADA').length;

  return `
    <div class="list-stack">
      <div class="card exp-inbox-card ${pendAdvCount > 0 ? 'has-pending' : ''}">
        <div class="exp-section-head" style="margin-bottom:10px;">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">📒</span>
            <div>
              <div class="section-title">Anticipos · Jefatura de Contabilidad (ADM-FO-06)</div>
              <div class="muted" style="font-size:11.5px;">Verifica el comprobante de depósito enviado por Finanzas y estampa la 3ª firma de Contabilidad</div>
            </div>
          </div>
          <span class="badge ${pendAdvCount > 0 ? 'badge-amber' : 'badge-green'}">${pendAdvCount} pend.</span>
        </div>
        ${
          advances.length === 0
            ? `<div class="muted" style="font-size:13px;padding:14px;text-align:center;">No hay solicitudes de anticipo en Contabilidad.</div>`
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
                            <div class="muted" style="font-size:11.5px;margin-top:3px;">Finanzas: ${esc(adv.financeHeadName || adv.financeHeadEmail)} (${esc(formatIsoDateToDashDdMmYyyy(adv.financeResolvedDateIso))})${adv.transferReceiptDataUrl ? ' · ✓ Depósito adjunto' : ''}</div>
                          </div>
                          ${advanceStatusPillHtml(st)}
                        </div>
                        ${advanceStepProgressHtml(adv)}
                        <div style="display:flex;gap:8px;flex-wrap:wrap;">
                          ${
                            st === 'ENVIADA_A_CONTABILIDAD'
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-adv-action="review-acc-advance" data-adv-id="${esc(adv.id)}">✍️ Estampar 3ª firma Contabilidad</button>`
                              : ''
                          }
                          <button type="button" class="btn btn-secondary btn-sm" data-adv-action="export-advance-pdf" data-adv-id="${esc(adv.id)}">📄 PDF</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <div class="card exp-inbox-card ${stage5Pending > 0 ? 'has-pending' : ''}">
        <div class="exp-section-head" style="margin-bottom:10px;">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">🧾</span>
            <div>
              <div class="section-title">Etapa 5 · Control Contable y 3ª Firma</div>
              <div class="muted" style="font-size:11.5px;">Valida boletas y Declaraciones Juradas, estampa 3ª firma de Contabilidad y deriva a Finanzas</div>
            </div>
          </div>
          <span class="badge ${stage5Pending > 0 ? 'badge-amber' : 'badge-green'}">${stage5Pending} pend.</span>
        </div>
        ${
          approvedRendiciones.length === 0
            ? `<div class="muted" style="font-size:13px;padding:14px;text-align:center;">No hay rendiciones con V°B° de Supervisor para revisión contable.</div>`
            : `<div class="list-stack">
                ${approvedRendiciones
                  .map((auth) => {
                    const accSt = String(auth.accountingStatus || '').toUpperCase();
                    const isDone = isAccountingConformingStatus(accSt);
                    const djCount = (auth.items || []).filter(
                      (it) => it.isSwornDeclaration || it.hasReceipt === false
                    ).length;
                    const canReview = !isDone && accSt !== 'RECHAZADA_CONTABILIDAD' && accSt !== 'OBSERVADA_CONTABILIDAD';
                    return `
                      <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:8px;">
                        <div class="row-between" style="gap:8px;align-items:flex-start;">
                          <div style="min-width:0;flex:1;">
                            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                              <strong style="font-size:14px;">${esc(auth.requesterName || auth.requesterEmail)}</strong>
                              ${renderRendicionLifecycleChipsHtml(auth)}
                              ${djCount > 0 ? `<span class="badge badge-amber">⚠️ ${djCount} Decl. Jurada</span>` : ''}
                            </div>
                            <div style="font-weight:800;font-size:15px;color:var(--primary);margin-top:2px;">${esc(formatClpCurrency(auth.totalAmount))} · ${esc(auth.projectName || 'General')}</div>
                            <div class="muted" style="font-size:11.5px;margin-top:2px;">
                              ${Number(auth.itemCount) || 0} doc(s) · V°B° Sup.: ${esc(auth.approverName || auth.approverEmail)} (${esc(formatIsoDateToDashDdMmYyyy(auth.resolvedDateIso))})
                            </div>
                            ${
                              auth.accountingComment
                                ? `<div class="muted" style="font-size:11.5px;margin-top:3px;">Obs. Contabilidad: ${esc(auth.accountingComment)}</div>`
                                : ''
                            }
                          </div>
                        </div>
                        <div style="display:flex;gap:8px;flex-wrap:wrap;">
                          ${
                            canReview
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-exp-action="review-acc-rendicion" data-auth-id="${esc(auth.id)}">✍️ Revisar y estampar 3ª firma</button>`
                              : ''
                          }
                          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="download-auth-pdfs" data-auth-id="${esc(auth.id)}">📄 PDFs</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <div class="card exp-inbox-card ${stage8Pending > 0 ? 'has-pending' : ''}">
        <div class="exp-section-head" style="margin-bottom:10px;">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">🗂️</span>
            <div>
              <div class="section-title">Etapa 8 · Archivo y Cierre Final</div>
              <div class="muted" style="font-size:11.5px;">Rendiciones aprobadas y liquidadas por Finanzas listas para archivar y cerrar</div>
            </div>
          </div>
          <span class="badge ${stage8Pending > 0 ? 'badge-amber' : 'badge-green'}">${stage8Pending} pend.</span>
        </div>
        ${
          stage8Items.length === 0
            ? `<div class="muted" style="font-size:13px;padding:14px;text-align:center;">No hay rendiciones en etapa de archivo y cierre aún.</div>`
            : `<div class="list-stack">
                ${stage8Items
                  .map((auth) => {
                    const archived = auth.accountingArchiveStatus === 'ARCHIVADA_CERRADA';
                    return `
                      <div class="exp-auth-row-card" style="flex-direction:column;align-items:stretch;gap:8px;">
                        <div class="row-between" style="gap:8px;align-items:flex-start;">
                          <div style="min-width:0;flex:1;">
                            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                              <strong style="font-size:14px;">${esc(auth.rendicionNumber || 'Rendición')} · ${esc(auth.requesterName || auth.requesterEmail)}</strong>
                              ${renderRendicionLifecycleChipsHtml(auth)}
                            </div>
                            <div class="muted" style="font-size:12px;margin-top:2px;">
                              ${esc(formatClpCurrency(auth.totalAmount))} · ${esc(auth.projectName || 'General')} · Finanzas: ${esc(auth.financeHeadName || auth.financeHeadEmail || '-')}
                            </div>
                          </div>
                        </div>
                        <div style="display:flex;gap:8px;flex-wrap:wrap;">
                          ${
                            !archived
                              ? `<button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-exp-action="archive-acc-rendicion" data-auth-id="${esc(auth.id)}">🗂️ Archivar y cerrar (Etapa 8)</button>`
                              : `<span class="muted" style="font-size:11.5px;flex:1;">✓ ${esc(auth.accountingArchiveComment || 'Archivada y cerrada')}</span>`
                          }
                          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="download-auth-pdfs" data-auth-id="${esc(auth.id)}">📄 PDFs</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>
    </div>
  `;
}

export function openAccountingRendicionReviewModal(state, authorization) {
  if (!authorization) return;
  const items = Array.isArray(authorization.items) ? authorization.items : [];
  const djItems = items.filter((it) => it.isSwornDeclaration || it.hasReceipt === false);
  const delayedItems = items.filter(
    (it) =>
      classifyExpenseItemMonth(it.date, authorization.periodFrom, authorization.periodTo) ===
      EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED
  );
  const savedSig = state.userExpenseProfile?.signatureDataUrl || '';
  let currentSig = authorization.accountingSignatureDataUrl || savedSig || '';

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="card-subtle">
        <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
          <strong style="font-size:14px;">${esc(authorization.requesterName || authorization.requesterEmail)}</strong>
          ${authorization.rendicionNumber ? `<span class="badge badge-green">N° ${esc(authorization.rendicionNumber)}</span>` : ''}
        </div>
        <div style="font-weight:800;font-size:16px;color:var(--primary);margin-top:2px;">${esc(formatClpCurrency(authorization.totalAmount))}</div>
        <div class="muted" style="font-size:12px;margin-top:3px;">${esc(authorization.projectName || 'General')} · ${Number(authorization.itemCount) || items.length} documento(s)</div>
        <div class="muted" style="font-size:11.5px;margin-top:3px;">V°B° Supervisor: ${esc(authorization.approverName || authorization.approverEmail)} (${esc(formatIsoDateToDashDdMmYyyy(authorization.resolvedDateIso))})</div>
      </div>

      ${
        djItems.length > 0
          ? `<div class="banner" style="font-size:12px;background:rgba(245,158,11,0.14);border-color:rgba(217,119,6,0.45);">
              <strong>⚠️ ${djItems.length} ítem(s) "Sin boleta" con Declaración Jurada:</strong>
              ${djItems
                .map(
                  (d) =>
                    `<div style="margin-top:3px;">• ${esc(d.vendor || d.description || 'Gasto')} — ${esc(formatClpCurrency(d.amount))} (${esc(formatIsoDateToDashDdMmYyyy(d.date))})</div>`
                )
                .join('')}
              <div style="margin-top:4px;opacity:0.9;">Contabilidad decide si aprueba, observa o rechaza la Declaración Jurada adjunta.</div>
            </div>`
          : ''
      }

      ${
        delayedItems.length > 0
          ? `<div class="banner banner-rejected" style="font-size:12px;">
              <strong>📅 ${delayedItems.length} documento(s) de mes(es) anterior(es) (atraso) respecto al período ${esc(formatIsoDateToDashDdMmYyyy(authorization.periodFrom))} a ${esc(formatIsoDateToDashDdMmYyyy(authorization.periodTo))}</strong>
            </div>`
          : ''
      }

      <div class="banner" style="font-size:12px;background:rgba(46,107,62,0.1);border-color:rgba(46,107,62,0.35);">
        Al dar <strong>Conforme Contabilidad</strong>, se estampa la <strong>3ª firma en el PDF</strong> y pasa a <strong>Jefa de Finanzas (Etapa 6)</strong>.
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="acc-rend-decision">Resolución Contabilidad (Etapa 5)</label>
        <select class="select" id="acc-rend-decision">
          <option value="APPROVE" selected>✅ Conforme Contabilidad · 3ª firma y pasar a Finanzas</option>
          <option value="OBSERVE">⚠️ Observar rendición / Declaración Jurada</option>
          <option value="REJECT">✕ Rechazar rendición</option>
        </select>
      </div>

      <div id="acc-sig-block">
        <div style="font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:6px;">3ª Firma Contabilidad (ADM-FO-04)</div>
        <div class="exp-sig-canvas-wrap">
          <canvas id="acc-rend-sig-canvas" width="560" height="160"></canvas>
        </div>
        <div class="exp-grid-2" style="margin-top:8px;">
          <button type="button" class="btn btn-secondary btn-sm" id="acc-rend-sig-clear">🗑️ Limpiar</button>
          ${
            savedSig
              ? `<button type="button" class="btn btn-tonal btn-sm" id="acc-rend-sig-saved">✍️ Usar mi firma</button>`
              : `<span></span>`
          }
        </div>
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="acc-rend-comment">Observación / comentario</label>
        <textarea class="textarea" id="acc-rend-comment" rows="2" maxlength="300" placeholder="Opcional si está conforme; obligatorio al observar o rechazar">${esc(authorization.accountingComment || '')}</textarea>
      </div>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="acc-rend-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="acc-rend-submit">Confirmar</button>
      </div>
    </div>
  `;

  openModal('🧾 Revisión Contabilidad · Etapa 5 (3ª Firma)', bodyHtml, (body, close) => {
    const decisionEl = body.querySelector('#acc-rend-decision');
    const sigBlockEl = body.querySelector('#acc-sig-block');
    decisionEl?.addEventListener('change', () => {
      if (sigBlockEl) sigBlockEl.style.display = decisionEl.value === 'APPROVE' ? '' : 'none';
    });

    const canvas = body.querySelector('#acc-rend-sig-canvas');
    const ctx = canvas.getContext('2d');
    let hasDrawnNew = false;
    const pad = attachAdvanceSignaturePad(canvas, {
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
    body.querySelector('#acc-rend-sig-clear')?.addEventListener('click', () => {
      hasDrawnNew = false;
      currentSig = '';
      pad.clear();
    });
    body.querySelector('#acc-rend-sig-saved')?.addEventListener('click', () => {
      pad.strokes.length = 0;
      hasDrawnNew = false;
      currentSig = savedSig;
      drawCur();
    });

    body.querySelector('#acc-rend-cancel')?.addEventListener('click', close);
    const submitBtn = body.querySelector('#acc-rend-submit');
    submitBtn?.addEventListener('click', async () => {
      const mode = decisionEl?.value || 'APPROVE';
      const comment = body.querySelector('#acc-rend-comment')?.value.trim() || '';
      const approve = mode === 'APPROVE';
      if (!approve && !comment) {
        return showToast('Ingresa el motivo de la observación o rechazo');
      }
      const finalSig =
        hasDrawnNew && pad.strokes.length > 0 ? canvas.toDataURL('image/png') : currentSig;
      if (approve && (!finalSig || !finalSig.startsWith('data:image/png;base64,'))) {
        return showToast('Dibuja o usa tu 3ª firma de Contabilidad para aprobar');
      }
      const prof = state.userExpenseProfile || {};
      const actorName = prof.workerName || state.userDisplayName || state.userEmail;
      submitBtn.disabled = true;
      try {
        const res = await finalizeExpenseAuthorizationAsAccounting(authorization.id, {
          approve,
          rejectMode: mode === 'OBSERVE' ? 'OBSERVADA_CONTABILIDAD' : 'RECHAZADA_CONTABILIDAD',
          accountingHeadName: actorName,
          accountingSignatureDataUrl: approve ? finalSig : '',
          comment,
        });
        if (approve) {
          showToast(`Conforme (3ª firma) · N° ${res.rendicionNumber || authorization.rendicionNumber || ''} enviado a Finanzas`);
        } else {
          showToast(
            mode === 'OBSERVE'
              ? 'Rendición observada por Contabilidad'
              : 'Rendición rechazada por Contabilidad'
          );
        }
        close();
      } catch (err) {
        submitBtn.disabled = false;
        showToast(err?.message || 'No se pudo procesar la recepción contable');
      }
    });
  });
}

export function openFinanceRendicionReviewModal(state, setState, authorization, { onSuccessSendEmail = null } = {}) {
  if (!authorization) return;
  const totalAmt = Math.max(0, Number(authorization.totalAmount) || 0);
  const advAmt = Math.max(0, Number(authorization.advanceAmountSnapshot) || 0);
  const diff = totalAmt - advAmt;
  const isReimbursement = diff > 0.5;
  const isSurplusCompany = diff < -0.5;
  const absDiff = Math.round(Math.abs(diff));
  let proofDataUrl = authorization.reimbursementReceiptDataUrl || '';

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="card-subtle">
        <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
          <strong style="font-size:14.5px;">${esc(authorization.requesterName || authorization.requesterEmail)}</strong>
          ${authorization.rendicionNumber ? `<span class="badge badge-green">N° ${esc(authorization.rendicionNumber)}</span>` : ''}
        </div>
        <div style="font-weight:800;font-size:15.5px;color:var(--primary);margin-top:3px;">
          Total rendido: ${esc(formatClpCurrency(totalAmt))} · Anticipo: ${esc(formatClpCurrency(advAmt))}
        </div>
        <div class="muted" style="font-size:12px;margin-top:2px;">
          ${esc(authorization.projectName || 'General')} · ${
            isReimbursement
              ? `Favor trabajador (Reembolso): ${esc(formatClpCurrency(absDiff))}`
              : isSurplusCompany
                ? `Favor empresa (Saldo remanente): ${esc(formatClpCurrency(absDiff))}`
                : 'Sin diferencia ($0)'
          }
        </div>
      </div>

      <div class="banner" style="font-size:12px;background:rgba(46,107,62,0.1);border-color:rgba(46,107,62,0.35);">
        Finanzas revisa, aprueba o liquida sin estampar firma en el PDF (la 3ª firma corresponde a Contabilidad).
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="fin-rend-decision">Decisión Jefa de Finanzas (Etapa 6)</label>
        <select class="select" id="fin-rend-decision">
          <option value="APROBADA_FINANZAS" selected>✅ Aprobar rendición y descontar de billetera</option>
          <option value="OBSERVADA_FINANZAS">⚠️ Observar rendición (no descuenta billetera)</option>
          <option value="RECHAZADA_FINANZAS">✕ Rechazar rendición (no descuenta billetera)</option>
        </select>
      </div>

      <div id="fin-stage7-box" class="list-stack">
        ${
          isReimbursement
            ? `<div class="card-subtle" style="border:1px solid rgba(46,107,62,0.4);">
                <div style="font-weight:800;font-size:13px;color:var(--primary);">💸 Etapa 7 · Reembolso al trabajador (${esc(formatClpCurrency(absDiff))})</div>
                <div class="muted" style="font-size:11.5px;margin-top:2px;">Debes adjuntar el comprobante bancario de transferencia para generar el PDF de reembolso.</div>
                <div class="exp-grid-2" style="margin-top:8px;">
                  <div class="field" style="margin-bottom:0;">
                    <label for="fin-reimb-amt">Monto transferido ($)</label>
                    <input type="number" class="input" id="fin-reimb-amt" value="${absDiff}" />
                  </div>
                  <div class="field" style="margin-bottom:0;">
                    <label for="fin-reimb-date">Fecha transferencia</label>
                    <input type="date" class="input" id="fin-reimb-date" value="${esc(currentTodayDateKey())}" />
                  </div>
                </div>
                <div style="margin-top:8px;">
                  <label class="exp-photo-trigger-btn secondary" style="width:100%;">
                    🖼️ Adjuntar comprobante de reembolso *
                    <input type="file" accept="image/*" id="fin-reimb-file" class="exp-sr-file-input" />
                  </label>
                  <div id="fin-reimb-preview" class="muted" style="font-size:11.5px;margin-top:6px;">
                    ${proofDataUrl ? '✓ Comprobante adjunto listo' : 'Sin comprobante adjunto aún (obligatorio)'}
                  </div>
                </div>
              </div>`
            : isSurplusCompany
              ? `<div class="card-subtle" style="border:1px solid rgba(217,119,6,0.45);">
                  <div style="font-weight:800;font-size:13px;">💼 Etapa 7 · Saldo a favor empresa (${esc(formatClpCurrency(absDiff))})</div>
                  <div class="field" style="margin-top:8px;margin-bottom:0;">
                    <label for="fin-settlement-choice">Acción sobre saldo no rendido</label>
                    <select class="select" id="fin-settlement-choice">
                      <option value="DEVOLUCION" selected>🏦 Exigir devolución de saldo al trabajador (${esc(formatClpCurrency(absDiff))})</option>
                      <option value="MANTENER_EN_BILLETERA">💼 Mantener saldo en billetera para próxima rendición</option>
                    </select>
                  </div>
                </div>`
              : `<div class="banner" style="font-size:12px;">Sin diferencia entre gasto y anticipo. Al aprobar pasa directo a Archivo Contabilidad (Etapa 8).</div>`
        }
      </div>

      <div class="field" style="margin-bottom:0;">
        <label for="fin-rend-comment">Observación / comentario</label>
        <textarea class="textarea" id="fin-rend-comment" rows="2" maxlength="350" placeholder="Opcional al aprobar; obligatorio si observas o rechazas">${esc(authorization.financeComment || '')}</textarea>
      </div>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="fin-rend-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="fin-rend-submit">Confirmar Finanzas</button>
      </div>
    </div>
  `;

  openModal('🏛️ Finanzas · Etapas 6 y 7 ADM-PR-02', bodyHtml, (body, close) => {
    const decisionEl = body.querySelector('#fin-rend-decision');
    const stage7El = body.querySelector('#fin-stage7-box');
    decisionEl?.addEventListener('change', () => {
      const isApp = decisionEl.value === 'APROBADA_FINANZAS';
      if (stage7El) stage7El.style.display = isApp ? '' : 'none';
    });

    const proofFileEl = body.querySelector('#fin-reimb-file');
    const proofPrevEl = body.querySelector('#fin-reimb-preview');
    proofFileEl?.addEventListener('change', async () => {
      const f = proofFileEl.files?.[0];
      proofFileEl.value = '';
      if (!f) return;
      try {
        const res = await compressProofFileToDataUrl(f);
        proofDataUrl = res.dataUrl;
        if (proofPrevEl) {
          proofPrevEl.innerHTML = `<div style="color:var(--primary);font-weight:700;">✓ Comprobante adjunto (${Math.round(res.sizeBytes / 1024)} KB)</div><img src="${esc(proofDataUrl)}" alt="Comprobante reembolso" style="max-height:90px;border-radius:8px;margin-top:4px;" />`;
        }
      } catch (err) {
        showToast(err?.message || 'No se pudo procesar el comprobante');
      }
    });

    body.querySelector('#fin-rend-cancel')?.addEventListener('click', close);
    const submitBtn = body.querySelector('#fin-rend-submit');
    submitBtn?.addEventListener('click', async () => {
      const dec = decisionEl.value;
      const comment = body.querySelector('#fin-rend-comment')?.value.trim() || '';
      const approve = dec === 'APROBADA_FINANZAS';
      if (!approve && !comment) {
        return showToast('Ingresa el motivo de la observación o rechazo');
      }
      if (approve && isReimbursement && !proofDataUrl) {
        return showToast('Debes adjuntar el comprobante bancario del reembolso');
      }

      const settChoice = isSurplusCompany
        ? body.querySelector('#fin-settlement-choice')?.value || 'DEVOLUCION'
        : '';
      const reimbAmt = isReimbursement
        ? parseClpAmount(body.querySelector('#fin-reimb-amt')?.value) || absDiff
        : 0;
      const reimbDate = isReimbursement
        ? body.querySelector('#fin-reimb-date')?.value || currentTodayDateKey()
        : '';
      const prof = state.userExpenseProfile || {};
      const actorName = prof.workerName || state.userDisplayName || state.userEmail;

      submitBtn.disabled = true;
      try {
        const res = await resolveExpenseAuthorizationAsFinance(authorization.id, {
          decision: dec,
          settlementType: settChoice,
          reimbursementReceiptDataUrl: proofDataUrl,
          reimbursementAmount: reimbAmt,
          reimbursementDateIso: reimbDate,
          comment,
          financeHeadName: actorName,
          financeSignatureDataUrl: '',
        });
        close();
        if (approve) {
          showToast(
            res.settlementType === 'DEVOLUCION'
              ? `Aprobado · Descontado ${formatClpCurrency(res.debitedAmount)}. Solicitud de devolución enviada al trabajador.`
              : `Aprobado · Descontado ${formatClpCurrency(res.debitedAmount)}. Listo para envío mensual PDF a Contabilidad.`
          );
          if (res.settlementType !== 'DEVOLUCION' && typeof onSuccessSendEmail === 'function') {
            const updatedAuth = {
              ...authorization,
              financeStatus: 'APROBADA_FINANZAS',
              financeHeadEmail: state.userEmail,
              financeHeadName: actorName,
              financeSignatureDataUrl: '',
              financeResolvedDateIso: currentTodayDateKey(),
              financeComment: comment,
              walletDebited: true,
              debitedAmount: res.debitedAmount,
              settlementType: res.settlementType,
              settlementAmount: res.settlementAmount,
              reimbursementReceiptDataUrl: proofDataUrl,
              reimbursementAmount: reimbAmt,
              reimbursementDateIso: reimbDate,
              returnStatus: res.returnStatus,
              accountingArchiveStatus: res.accountingArchiveStatus,
            };
            onSuccessSendEmail(updatedAuth);
          }
        } else {
          showToast(dec === 'OBSERVADA_FINANZAS' ? 'Rendición observada por Finanzas' : 'Rendición rechazada por Finanzas');
        }
      } catch (err) {
        submitBtn.disabled = false;
        showToast(err?.message || 'No se pudo resolver en Finanzas');
      }
    });
  });
}

export function openAccountingArchiveModal(state, authorization, { onDownloadPdfs = null } = {}) {
  if (!authorization) return;
  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="card-subtle">
        <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
          <strong style="font-size:14.5px;">${esc(authorization.rendicionNumber || 'Rendición')} · ${esc(authorization.requesterName || authorization.requesterEmail)}</strong>
          ${renderRendicionLifecycleChipsHtml(authorization)}
        </div>
        <div style="font-weight:800;font-size:15px;color:var(--primary);margin-top:4px;">
          Total: ${esc(formatClpCurrency(authorization.totalAmount))} · Anticipo: ${esc(formatClpCurrency(authorization.advanceAmountSnapshot))}
        </div>
        <div class="muted" style="font-size:12px;margin-top:2px;">
          Proyecto: ${esc(authorization.projectName || 'General')} · Aprobado Finanzas: ${esc(authorization.financeHeadName || authorization.financeHeadEmail || '-')}
        </div>
      </div>

      <button type="button" class="btn btn-tonal btn-block" id="arch-download-pdfs">📄 Descargar paquete completo de PDFs</button>

      <div class="field" style="margin-bottom:0;">
        <label for="arch-comment">Nota de archivo / cierre (Etapa 8 ADM-PR-02)</label>
        <textarea class="textarea" id="arch-comment" rows="2" maxlength="300" placeholder="Ej. Documentos PDF verificados y archivados en ADM-FO-05">${esc(authorization.accountingArchiveComment || '')}</textarea>
      </div>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="arch-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="arch-confirm">🗂️ Archivar y cerrar rendición</button>
      </div>
    </div>
  `;

  openModal('🗂️ Archivo y Cierre · Etapa 8', bodyHtml, (body, close) => {
    body.querySelector('#arch-cancel')?.addEventListener('click', close);
    body.querySelector('#arch-download-pdfs')?.addEventListener('click', () => {
      onDownloadPdfs?.(authorization);
    });
    const submitBtn = body.querySelector('#arch-confirm');
    submitBtn?.addEventListener('click', async () => {
      const comment = body.querySelector('#arch-comment')?.value.trim() || '';
      const prof = state.userExpenseProfile || {};
      const actorName = prof.workerName || state.userDisplayName || state.userEmail;
      submitBtn.disabled = true;
      try {
        await archiveAndCloseExpenseAuthorization(authorization.id, {
          comment,
          accountingHeadName: actorName,
        });
        showToast('Rendición archivada y cerrada (Etapa 8 ADM-PR-02)');
        close();
      } catch (err) {
        submitBtn.disabled = false;
        showToast(err?.message || 'No se pudo archivar y cerrar la rendición');
      }
    });
  });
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
                        <div style="font-weight:800;font-size:13px;">${isCredit ? '➕ Anticipo abonado' : '➖ Rendición aprobada Finanzas'}</div>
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
  const eligibility = checkAdvanceEligibility({
    userEmail: state.userEmail,
    userUid: state.userUid,
    advances: state.expenseAdvances || [],
    authorizations: state.expenseAuthorizations || [],
    walletBalance: state.expenseWallet?.balanceClp ?? null,
  });
  if (!initialAdvance && !eligibility.allowed) {
    showToast(eligibility.reasonText);
  }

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
      expenseSettings: state.workspaceExpenseSettings || null,
    });

  const initSupRes = getSuperiors(initProj);
  if (!selectedSupEmail || !initSupRes.candidates.some((c) => normalizeEmail(c.email) === selectedSupEmail)) {
    selectedSupEmail = initSupRes.candidates[0]?.email || '';
  }

  const blockedNew = !initialAdvance && !eligibility.allowed;

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      ${
        blockedNew
          ? `<div class="banner banner-rejected" style="font-size:12px;">
              <strong>🔒 Solicitud bloqueada (Sección 12 ADM-PR-02):</strong> ${esc(eligibility.reasonText)}
            </div>`
          : ''
      }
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
        <div class="muted" style="font-size:11.5px;font-weight:700;margin-bottom:6px;">Jefatura que autoriza (Sección 5 · excluye tu cuenta)</div>
        <div class="chips-row" id="adv-sup-chips"></div>
        <div class="muted" id="adv-sup-note" style="font-size:11px;margin-top:4px;"></div>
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
        <button type="button" class="btn btn-primary" style="flex:1;" id="adv-req-submit" ${blockedNew ? 'disabled' : ''}>${initialAdvance ? 'Reenviar solicitud' : 'Enviar solicitud'}</button>
      </div>
    </div>
  `;

  openModal(initialAdvance ? '✏️ Corregir solicitud de anticipo' : '💸 Solicitar anticipo ADM-FO-06', bodyHtml, (body, close) => {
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
        supNoteEl.textContent = 'No hay otro supervisor o superior disponible para autorizar.';
        return;
      }
      if (!supRes.candidates.some((c) => normalizeEmail(c.email) === selectedSupEmail)) {
        selectedSupEmail = supRes.candidates[0].email;
      }
      supNoteEl.textContent = supRes.usedAdminFallback
        ? 'Proyecto sin supervisor asignado: se muestran Encargados de Operaciones disponibles.'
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
      if (blockedNew) return showToast(eligibility.reasonText);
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
  let transferProofDataUrl = advance.transferReceiptDataUrl || '';
  const todayFormatted = formatIsoDateToDashDdMmYyyy(currentTodayDateKey());

  const title = isAccounting
    ? '🧾 3ª Firma Contabilidad (ADM-FO-06)'
    : isFinance
      ? '🏛️ Depósito y Aprobación Finanzas'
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
          advance.transferReceiptDataUrl
            ? `<div class="muted" style="font-size:11.5px;margin-top:2px;">✓ Depositado por Finanzas (${esc(advance.financeHeadName || advance.financeHeadEmail)} · ${esc(formatIsoDateToDashDdMmYyyy(advance.transferDateIso))})</div>`
            : ''
        }
      </div>

      ${
        isAccounting && advance.transferReceiptDataUrl
          ? `<div class="card-subtle" style="border:1px solid rgba(46,107,62,0.35);">
              <div style="font-weight:700;font-size:12px;color:var(--primary);">🧾 Comprobante de depósito adjunto por Finanzas</div>
              ${advance.transferNote ? `<div class="muted" style="font-size:11.5px;margin-top:2px;">${esc(advance.transferNote)}</div>` : ''}
              <img src="${esc(advance.transferReceiptDataUrl)}" alt="Comprobante depósito Finanzas" style="max-height:110px;border-radius:8px;margin-top:6px;" />
            </div>`
          : ''
      }

      <div class="field" style="margin-bottom:0;">
        <label for="adv-rev-decision">Decisión (fecha automática: ${esc(todayFormatted)})</label>
        <select class="select" id="adv-rev-decision">
          <option value="APPROVE" selected>${
            isFinance
              ? 'Aprobar depósito y abonar a Billetera (+' + formatClpCurrency(advance.amount) + ')'
              : isAccounting
                ? 'Estampar 3ª firma Contabilidad y cerrar ADM-FO-06'
                : 'Aprobar y firmar V°B°'
          }</option>
          <option value="REJECT">Rechazar solicitud (notifica a toda la cadena)</option>
        </select>
      </div>

      ${
        isFinance
          ? `<div id="adv-fin-proof-block" class="card-subtle" style="border:1px solid rgba(46,107,62,0.4);">
              <div style="font-weight:800;font-size:13px;color:var(--primary);">🧾 Comprobante obligatorio de depósito (Finanzas no firma PDF)</div>
              <div class="muted" style="font-size:11.5px;margin-top:2px;">Adjunta la captura o comprobante del depósito bancario antes de acreditar la billetera y derivar a Contabilidad.</div>
              <div class="field" style="margin-top:8px;margin-bottom:0;">
                <label for="adv-fin-transfer-date">Fecha transferencia</label>
                <input type="date" class="input" id="adv-fin-transfer-date" value="${esc(currentTodayDateKey())}" />
              </div>
              <div class="field" style="margin-top:8px;margin-bottom:0;">
                <label for="adv-fin-transfer-note">Nota de transferencia (opcional)</label>
                <input type="text" class="input" id="adv-fin-transfer-note" maxlength="200" placeholder="Ej. Transferencia BCI #4821" />
              </div>
              <div style="margin-top:8px;">
                <label class="exp-photo-trigger-btn secondary" style="width:100%;">
                  🖼️ Adjuntar comprobante de depósito *
                  <input type="file" accept="image/*" id="adv-fin-proof-file" class="exp-sr-file-input" />
                </label>
                <div id="adv-fin-proof-preview" class="muted" style="font-size:11.5px;margin-top:6px;">
                  ${transferProofDataUrl ? '✓ Comprobante adjunto listo' : 'Sin comprobante adjunto aún (obligatorio)'}
                </div>
              </div>
            </div>`
          : `<div id="adv-rev-sig-block">
              <div style="font-size:12px;font-weight:700;color:var(--text-muted);margin-bottom:6px;">${
                isAccounting ? '3ª Firma Contabilidad (ADM-FO-06)' : 'Firma V°B° Supervisor / Superior'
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

      <div class="field" style="margin-bottom:0;">
        <label id="adv-rev-comment-lbl" for="adv-rev-comment">Comentario (opcional al aprobar / obligatorio al rechazar)</label>
        <textarea class="textarea" id="adv-rev-comment" rows="2" maxlength="400" placeholder="Observaciones o motivo del rechazo"></textarea>
      </div>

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
    const proofBlock = body.querySelector('#adv-fin-proof-block');

    decisionEl?.addEventListener('change', () => {
      const rej = decisionEl.value === 'REJECT';
      commentLbl.textContent = rej
        ? 'Motivo del rechazo (obligatorio — notifica a toda la cadena)'
        : 'Comentario (opcional)';
      if (sigBlock) sigBlock.style.display = rej ? 'none' : '';
      if (proofBlock) proofBlock.style.display = rej ? 'none' : '';
    });

    const proofFileEl = body.querySelector('#adv-fin-proof-file');
    const proofPrevEl = body.querySelector('#adv-fin-proof-preview');
    proofFileEl?.addEventListener('change', async () => {
      const f = proofFileEl.files?.[0];
      proofFileEl.value = '';
      if (!f) return;
      try {
        const res = await compressProofFileToDataUrl(f);
        transferProofDataUrl = res.dataUrl;
        if (proofPrevEl) {
          proofPrevEl.innerHTML = `<div style="color:var(--primary);font-weight:700;">✓ Comprobante adjunto (${Math.round(res.sizeBytes / 1024)} KB)</div><img src="${esc(transferProofDataUrl)}" alt="Comprobante transferencia" style="max-height:90px;border-radius:8px;margin-top:4px;" />`;
        }
      } catch (err) {
        showToast(err?.message || 'No se pudo procesar el comprobante');
      }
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
      if (isFinance && approve && !transferProofDataUrl) {
        return showToast('Debes adjuntar el comprobante de depósito bancario');
      }
      const prof = state.userExpenseProfile || {};
      const actorName = prof.workerName || state.userDisplayName || state.userEmail;
      const actorRole = prof.workerRole || state.capabilities?.statusLabel || 'Superior';
      const settings = state.workspaceExpenseSettings || {};

      let finalSig = '';
      if (!isFinance && approve) {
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
            accountingSignatureDataUrl: approve ? finalSig : '',
            comment,
            accountingHeadName: actorName,
          });
          showToast(approve ? '3ª firma de Contabilidad estampada y anticipo cerrado' : 'Anticipo rechazado y cadena notificada');
          close();
        } else if (isFinance) {
          const transferDateIso = body.querySelector('#adv-fin-transfer-date')?.value || currentTodayDateKey();
          const transferNote = body.querySelector('#adv-fin-transfer-note')?.value.trim() || '';
          await resolveAdvanceAsFinance(advance.id, {
            approve,
            transferReceiptDataUrl: transferProofDataUrl,
            transferDateIso,
            transferNote,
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
              financeSignatureDataUrl: '',
              financeResolvedDateIso: currentTodayDateKey(),
              transferReceiptDataUrl: transferProofDataUrl,
              transferDateIso,
              transferNote,
              walletCredited: true,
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

export async function openDirectSendAdvanceModal(stage, state, setState, advance) {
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

  const prebuilt = await buildAnticipoFirmasPdfBlob({ advance });
  const pdfName = prebuilt.fileName || buildAnticipoPdfFileName(advance);
  const pdfKb = Math.max(1, Math.round((prebuilt.sizeBytes || prebuilt.blob?.size || 0) / 1024));
  const stageTargetLabel = isToFinance ? 'Jefa de Finanzas' : 'Jefa de Contabilidad';

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="exp-ios-share-banner">
        <div style="font-weight:800;font-size:13px;">📄 ${esc(pdfName)} (${pdfKb} KB)</div>
        <div style="font-size:12px;margin-top:2px;">${esc(formatClpCurrency(advance.amount))} · ${esc(advance.requesterName || advance.requesterEmail)}</div>
        <div style="font-size:11.5px;opacity:0.9;margin-top:4px;">El envío automático adjuntará el PDF oficial ADM-FO-06 con las firmas y dejará la solicitud en bandeja de ${esc(stageTargetLabel)}, con copia CC a <strong>${esc(workerCopyEmail)}</strong>.</div>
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
        <button type="button" class="btn btn-primary" style="flex:1.4;" id="adv-mail-send-direct">✉️ Enviar PDF a ${esc(stageTargetLabel)}</button>
      </div>
    </div>
  `;

  openModal(`✉️ Enviar anticipo PDF a ${stageTargetLabel}`, bodyHtml, (body, close) => {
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
          pdfs: [{ fileName: pdfName, blob: prebuilt.blob }],
          fotos: [],
        });
        const items = await idbGetAllOutboxItems();
        setState?.({ outboxDispatches: items });
        close();
        if (!isDeviceOnline()) {
          showToast(OFFLINE_SAVED_NOTICE);
        } else {
          showToast(`Enviando anticipo PDF (${idRendicion}) a ${stageTargetLabel}…`);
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

export async function exportAdvancePdfBundle(advance) {
  const res = await buildAnticipoFirmasPdfBlob({ advance });
  await shareOrDownloadPdfBundles([res]);
  return res;
}

export async function buildAuthPdfPackage(auth, { workerSig = '', reportOverride = null, photos = [] } = {}) {
  const rep = reportOverride || {
    workerName: auth.requesterName || auth.requesterEmail,
    workerRole: auth.requesterRole || '',
    projectName: auth.projectName || '',
    periodFrom: auth.periodFrom || '',
    periodTo: auth.periodTo || '',
    submissionDate: auth.submissionDate || '',
    advanceAmount: auth.advanceAmountSnapshot || 0,
    rendicionNumber: auth.rendicionNumber || '',
    items: auth.items || [],
  };
  return buildRendicionPdfPackage({
    report: rep,
    authorization: auth,
    photos,
    signatureDataUrl: workerSig,
    supervisorSignatureDataUrl: auth.approverSignatureDataUrl || '',
    accountingSignatureDataUrl: auth.accountingSignatureDataUrl || '',
    financeSignatureDataUrl: '',
  });
}
