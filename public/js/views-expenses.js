import {
  EXPENSE_CATEGORIES,
  EXPENSE_DOCUMENT_TYPES,
  buildExpenseReportEmailBody,
  buildExpenseReportEmailSubject,
  computeExpenseReportTotals,
  currentTodayDateKey,
  formatClpCurrency,
  formatIsoDateToDashDdMmYyyy,
  normalizeEmail,
  normalizeExpenseReport,
  normalizeExpenseReportItem,
  resolveEffectiveAuthorizationForReport,
  resolveExpenseSuperiorCandidates,
  resolveWorkerProfileForIdentity,
} from './models.js';
import {
  deleteExpenseReport,
  resolveExpenseAuthorization,
  saveExpenseReport,
  saveUserExpenseProfile,
  sendExpenseAuthorizationRequest,
  updateWorkspaceExpenseSettings,
} from './repository.js';
import {
  buildExpenseReportExcelFile,
  defaultExpenseReportFileName,
} from './expense-report-excel.js';
import { isIosSafari, isIosStandalone } from './firebase-config.js';
import { esc, openModal, openOverlayAlert, showToast } from './ui-helpers.js';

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
  try {
    const maxDim = 1600;
    const scale = Math.min(1, maxDim / Math.max(1, decoded.width, decoded.height));
    const w = Math.max(240, Math.round(decoded.width * scale));
    const h = Math.max(240, Math.round(decoded.height * scale));

    const canvas = document.createElement('canvas');
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext('2d');
    decoded.draw(ctx, w, h);

    // Stamp upper-right correlative badge "#N"
    const minDim = Math.max(240, Math.min(w, h));
    const label = `#${safeNumber}`;
    const fontPx = Math.max(32, Math.min(110, Math.round(minDim * 0.072)));
    ctx.font = `800 ${fontPx}px -apple-system, BlinkMacSystemFont, system-ui, sans-serif`;
    const textMetrics = ctx.measureText(label);
    const padX = fontPx * 0.55;
    const padY = fontPx * 0.30;
    const margin = Math.max(14, Math.min(44, minDim * 0.03));
    const badgeW = textMetrics.width + padX * 2;
    const badgeH = fontPx * 1.15 + padY * 2;
    const left = Math.max(margin, w - margin - badgeW);
    const top = margin;
    const radius = badgeH * 0.32;

    const drawRounded = (x, y, rw, rh, r) => {
      ctx.beginPath();
      ctx.moveTo(x + r, y);
      ctx.lineTo(x + rw - r, y);
      ctx.quadraticCurveTo(x + rw, y, x + rw, y + r);
      ctx.lineTo(x + rw, y + rh - r);
      ctx.quadraticCurveTo(x + rw, y + rh, x + rw - r, y + rh);
      ctx.lineTo(x + r, y + rh);
      ctx.quadraticCurveTo(x, y + rh, x, y + rh - r);
      ctx.lineTo(x, y + r);
      ctx.quadraticCurveTo(x, y, x + r, y);
      ctx.closePath();
    };

    const shadowOff = Math.max(3, fontPx * 0.08);
    ctx.fillStyle = 'rgba(0, 0, 0, 0.38)';
    drawRounded(left + shadowOff, top + shadowOff, badgeW, badgeH, radius);
    ctx.fill();

    ctx.fillStyle = '#1B365D';
    drawRounded(left, top, badgeW, badgeH, radius);
    ctx.fill();

    ctx.lineWidth = Math.max(3, fontPx * 0.075);
    ctx.strokeStyle = '#FFFFFF';
    drawRounded(left, top, badgeW, badgeH, radius);
    ctx.stroke();

    ctx.fillStyle = '#FFFFFF';
    ctx.textBaseline = 'middle';
    ctx.fillText(label, left + padX, top + badgeH / 2 + fontPx * 0.04);

    blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.88));
    if (!blob) throw new Error('No se pudo generar el comprobante etiquetado.');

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

  // On desktop/Android trigger immediate download to gallery/Downloads; on iOS user uses "Guardar en Fotos" / Share Sheet cleanly
  const ios = isIosDevice();
  if (!ios) {
    triggerFileDownload(stampedFile, fileName);
  }

  return {
    id: `ph_${ts}_${Math.random().toString(36).slice(2, 7)}`,
    itemNumber: safeNumber,
    fileName,
    file: stampedFile,
    previewUrl,
    capturedAtMillis: ts,
    downloadedToDevice: !ios,
  };
}

function makeFreshDraft(state) {
  const today = currentTodayDateKey();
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
    periodFrom: today,
    periodTo: today,
    submissionDate: today,
    advanceAmount: 0,
    items: [],
    includeSignature: !!profile.signatureDataUrl,
    status: 'BORRADOR',
  });
}

function buildMailComposerUrls({ to, cc, subject, body }) {
  const enc = (v) => encodeURIComponent(String(v || ''));
  const gmailUrl =
    `https://mail.google.com/mail/?view=cm&fs=1` +
    `&to=${enc(to)}` +
    (cc ? `&cc=${enc(cc)}` : '') +
    `&su=${enc(subject)}` +
    `&body=${enc(body)}`;
  const outlookUrl =
    `https://outlook.live.com/mail/0/deeplink/compose` +
    `?to=${enc(to)}` +
    (cc ? `&cc=${enc(cc)}` : '') +
    `&subject=${enc(subject)}` +
    `&body=${enc(body)}`;
  const mailtoParams = [];
  if (cc) mailtoParams.push(`cc=${enc(cc)}`);
  if (subject) mailtoParams.push(`subject=${enc(subject)}`);
  if (body) mailtoParams.push(`body=${enc(body)}`);
  const mailtoUrl = `mailto:${enc(to)}${mailtoParams.length ? `?${mailtoParams.join('&')}` : ''}`;
  return { gmailUrl, outlookUrl, mailtoUrl };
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
  const settings = state.workspaceExpenseSettings || {};
  const profile = state.userExpenseProfile || {};
  const hasSig = !!profile.signatureDataUrl;
  const editing = state.editingExpenseReport || null;
  const savedReports = state.expenseReports || [];
  const authorizations = state.expenseAuthorizations || [];
  const selfEmail = normalizeEmail(state.userEmail);
  const ios = isIosDevice();
  const incomingAuthorizations = authorizations
    .filter((a) => normalizeEmail(a.approverEmail) === selfEmail)
    .sort((a, b) => {
      const aPend = a.status === 'PENDIENTE' ? 0 : 1;
      const bPend = b.status === 'PENDIENTE' ? 0 : 1;
      if (aPend !== bPend) return aPend - bPend;
      return Math.max(b.resolvedAtMillis || 0, b.requestedAtMillis || 0) -
        Math.max(a.resolvedAtMillis || 0, a.requestedAtMillis || 0);
    });

  if (!editing) {
    const pendingIncomingCount = incomingAuthorizations.filter((a) => a.status === 'PENDIENTE').length;
    return `
      <div class="exp-page">
        <div class="exp-topbar">
          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="close-view">← Volver</button>
          <div class="exp-topbar-title">
            <h2>Rendición de Gastos</h2>
            <div class="exp-topbar-sub">${savedReports.length} rendición(es) guardada(s)</div>
          </div>
          ${
            isPlatinum
              ? `<button type="button" class="icon-btn exp-icon-btn-44" data-exp-action="open-platinum-settings" aria-label="Configuración de rendiciones" title="Configuración de rendiciones">⚙️</button>`
              : `<span class="exp-topbar-spacer"></span>`
          }
        </div>

        <div class="card exp-section-card">
          <div class="exp-section-head">
            <div class="exp-section-title-group">
              <span class="exp-step-icon">✍️</span>
              <div>
                <div class="section-title">${hasSig ? 'Firma guardada' : 'Sin firma guardada'}</div>
                <div class="muted" style="font-size:12px;">${
                  hasSig
                    ? 'Se incrustará automáticamente sobre "Firma del trabajador" en el Excel.'
                    : 'Dibuja y guarda tu firma una vez para usarla en tus rendiciones.'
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

        ${
          incomingAuthorizations.length > 0
            ? `<div class="card exp-inbox-card ${pendingIncomingCount > 0 ? 'has-pending' : ''}">
                <div class="exp-section-head" style="margin-bottom:10px;">
                  <div class="exp-section-title-group">
                    <span class="exp-step-icon">🛡️</span>
                    <div>
                      <div class="section-title">Autorizaciones por firmar</div>
                      <div class="muted" style="font-size:11.5px;">Solicitudes de V°B° asignadas a ti</div>
                    </div>
                  </div>
                  <span class="badge ${pendingIncomingCount > 0 ? 'badge-amber' : 'badge-green'}">${pendingIncomingCount} pend.</span>
                </div>
                <div class="list-stack">
                  ${incomingAuthorizations
                    .slice(0, 10)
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
                              !isPend && auth.resolvedDateIso
                                ? `<div style="font-size:11px;color:var(--primary);font-weight:700;margin-top:2px;">Resuelta: ${esc(
                                    formatIsoDateToDashDdMmYyyy(auth.resolvedDateIso)
                                  )}</div>`
                                : ''
                            }
                          </div>
                          <button type="button" class="btn ${isPend ? 'btn-primary' : 'btn-secondary'} btn-sm" data-exp-action="review-auth" data-auth-id="${esc(
                            auth.id
                          )}">${isPend ? 'Revisar' : 'Ver'}</button>
                        </div>`;
                    })
                    .join('')}
                </div>
              </div>`
            : ''
        }

        <button type="button" class="btn btn-primary btn-block" data-exp-action="new-report">+ Nueva rendición de gastos</button>

        ${
          savedReports.length === 0
            ? `<div class="card exp-section-card" style="padding:26px 18px;text-align:center;">
                <div style="font-size:36px;margin-bottom:8px;">🧾</div>
                <div style="font-weight:800;font-size:16px;">Aún no tienes rendiciones</div>
                <div class="muted" style="font-size:13px;margin-top:6px;">Crea una nueva rendición para registrar boletas y facturas, solicitar el V°B° de tu superior, generar el Excel exacto con firmas y enviarlo con tus fotos numeradas.</div>
              </div>`
            : `<div class="section-header" style="margin:4px 2px 0;">
                 <div class="section-title">Mis rendiciones</div>
                 <span class="badge badge-green">${savedReports.length}</span>
               </div>
               <div class="list-stack">
                 ${savedReports
                   .map((rep) => {
                     const totals = computeExpenseReportTotals(rep);
                     const isSent = rep.status === 'ENVIADA';
                     const linkedAuth = resolveEffectiveAuthorizationForReport(rep, authorizations);
                     const photos = getReportPhotos(state, rep);
                     const title = rep.projectName || rep.workerName || 'Rendición sin proyecto';
                     const metaParts = [
                       formatIsoDateToDashDdMmYyyy(rep.submissionDate),
                       `${totals.itemCount} doc(s)`,
                       photos.length > 0 ? `${photos.length} foto(s)` : '',
                       rep.sentToEmail ? `Enviada a ${rep.sentToEmail}` : '',
                     ].filter(Boolean);
                     return `
                       <div class="card exp-report-card">
                         <div class="row-between" style="gap:10px;align-items:center;">
                           <div class="exp-report-body" data-exp-action="open-report" data-report-id="${esc(rep.id)}">
                             <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                               <span style="font-weight:800;font-size:15px;">${esc(title)}</span>
                               <span class="badge ${isSent ? 'badge-green' : 'badge-amber'}">${isSent ? 'Enviada' : 'Borrador'}</span>
                               ${linkedAuth ? authBadgeHtml(linkedAuth.status) : ''}
                             </div>
                             <div class="muted" style="font-size:12px;margin-top:3px;">${esc(metaParts.join(' · '))}</div>
                             <div class="exp-report-amount">${esc(formatClpCurrency(totals.totalAmount))}</div>
                           </div>
                           <button type="button" class="btn btn-danger exp-icon-btn-44" data-exp-action="delete-report" data-report-id="${esc(
                             rep.id
                           )}" aria-label="Eliminar rendición" title="Eliminar rendición">🗑️</button>
                         </div>
                       </div>`;
                   })
                   .join('')}
               </div>`
        }
      </div>
    `;
  }

  const totals = computeExpenseReportTotals(editing);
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
  });
  const chosenSuperiorEmail =
    normalizeEmail(state.expenseSelectedSuperiorEmail || editing.approverEmail || '') ||
    superiorResolution.candidates[0]?.email ||
    '';
  const effectiveAuth = resolveEffectiveAuthorizationForReport(editing, authorizations);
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
          <span class="exp-hero-pill">🧾 ${totals.itemCount} doc(s)</span>
        </div>
        <div class="exp-hero-metrics">
          <div class="exp-hero-metric-box">
            <div class="exp-hero-metric-label">Anticipo entregado</div>
            <div class="exp-hero-metric-val">${esc(formatClpCurrency(totals.advanceAmount))}</div>
          </div>
          <div class="exp-hero-metric-box">
            <div class="exp-hero-metric-label">${esc(totals.differenceLabel)}</div>
            <div class="exp-hero-metric-val">${esc(formatClpCurrency(Math.abs(totals.differenceAmount)))}</div>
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
          <div class="exp-grid-2">
            <div class="field">
              <label for="exp-f-periodFrom">Período desde</label>
              <input id="exp-f-periodFrom" type="date" class="input" data-exp-field="periodFrom" value="${esc(editing.periodFrom)}" />
            </div>
            <div class="field">
              <label for="exp-f-periodTo">Período hasta</label>
              <input id="exp-f-periodTo" type="date" class="input" data-exp-field="periodTo" value="${esc(editing.periodTo)}" />
            </div>
          </div>
          <div class="exp-grid-2">
            <div class="field">
              <label for="exp-f-submissionDate">Fecha de rendición</label>
              <input id="exp-f-submissionDate" type="date" class="input" data-exp-field="submissionDate" value="${esc(editing.submissionDate)}" />
            </div>
            <div class="field">
              <label for="exp-f-advanceAmount">Anticipo recibido ($)</label>
              <input id="exp-f-advanceAmount" type="number" inputmode="numeric" min="0" step="1" class="input" data-exp-field="advanceAmount" value="${
                editing.advanceAmount > 0 ? Math.round(editing.advanceAmount) : ''
              }" placeholder="0" />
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
                  ? 'N° de documento oculto en formulario (columna D en Excel intacta)'
                  : 'N° de documento se guarda en columna oculta D del Excel'
              }</div>
            </div>
          </div>
          <button type="button" class="btn btn-primary btn-sm" data-exp-action="add-item">+ Agregar</button>
        </div>
        ${
          editing.items.length === 0
            ? `<div class="muted" style="padding:16px;text-align:center;border:1.5px dashed var(--outline);border-radius:14px;">Aún no hay documentos. Toca "+ Agregar" para registrar tu primer gasto.</div>`
            : `<div class="list-stack">
                ${editing.items
                  .map((it, idx) => {
                    const meta = [
                      formatIsoDateToDashDdMmYyyy(it.date),
                      it.docType,
                      it.docNumber ? `N° ${it.docNumber}` : '',
                    ]
                      .filter(Boolean)
                      .join(' · ');
                    return `
                      <div class="exp-item-card">
                        <div class="exp-item-num">#${idx + 1}</div>
                        <div style="min-width:0;flex:1;">
                          <div style="font-weight:800;font-size:14px;line-height:1.25;">${esc(
                            it.vendor || it.description || it.docType
                          )}</div>
                          <div class="muted" style="font-size:11.5px;margin-top:2px;">${esc(meta)}</div>
                          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;margin-top:5px;">
                            <span class="badge badge-green">${esc(it.category)}</span>
                            <span class="badge ${it.hasReceipt ? 'badge-oficina' : 'badge-amber'}">${
                              it.hasReceipt ? 'Con respaldo' : 'Sin respaldo'
                            }</span>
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
            : `<div class="muted" style="font-size:12.5px;margin-bottom:10px;">Dibuja y guarda tu firma para incrustarla automáticamente en el Excel.</div>
               <button type="button" class="btn btn-tonal btn-block" data-exp-action="open-signature">✍️ Dibujar y guardar firma</button>`
        }
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">5</span>
            <div class="section-title">Autorización de superior (V°B°)</div>
          </div>
          ${effectiveAuth ? authBadgeHtml(effectiveAuth.status) : ''}
        </div>
        ${
          effectiveAuth
            ? `<div class="exp-auth-status-box">
                <div style="font-size:13px;font-weight:800;">${esc(
                  effectiveAuth.approverName || effectiveAuth.approverEmail
                )} <span class="muted" style="font-weight:600;">(${esc(effectiveAuth.approverRole || 'Superior')})</span></div>
                ${
                  effectiveAuth.resolvedDateIso
                    ? `<div style="font-size:12px;color:var(--primary);font-weight:700;margin-top:3px;">Fecha autorización: ${esc(
                        formatIsoDateToDashDdMmYyyy(effectiveAuth.resolvedDateIso)
                      )}</div>`
                    : ''
                }
                ${
                  effectiveAuth.resolutionComment
                    ? `<div style="font-size:12.5px;color:var(--error);font-weight:600;margin-top:4px;">Observación: ${esc(
                        effectiveAuth.resolutionComment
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
        ${
          superiorResolution.usedAdminFallback && superiorResolution.candidates.length > 0
            ? `<div class="muted" style="font-size:11.5px;margin-bottom:8px;">Este proyecto no tiene Supervisor asignado; se muestran Administrativos disponibles como respaldo.</div>`
            : ''
        }
        ${
          superiorResolution.candidates.length === 0
            ? `<div class="muted" style="font-size:12.5px;">No hay otros superiores disponibles para seleccionar (no puedes seleccionarte a ti mismo).</div>`
            : `<div class="muted" style="font-size:12px;margin-bottom:8px;">${
                superiorResolution.isWorkerOrWarehouse
                  ? 'Selecciona a tu supervisor o superior para solicitar firma y V°B°:'
                  : 'Selecciona a otro administrativo o supervisor para autorización:'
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
      </div>

      <div class="card exp-section-card">
        <div class="exp-section-head">
          <div class="exp-section-title-group">
            <span class="exp-step-icon">6</span>
            <div>
              <div class="section-title">Fotos de respaldo</div>
              <div class="muted" style="font-size:11.5px;">Numeradas #N en esquina · se adjuntan al correo (NO van dentro del Excel)</div>
            </div>
          </div>
          ${
            reportPhotos.length > 0
              ? `<span class="badge badge-green">${reportPhotos.length} foto(s)</span>`
              : ''
          }
        </div>
        <div class="muted" style="font-size:11.5px;font-weight:700;margin-bottom:6px;">Correlativo en el Excel para la próxima foto:</div>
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
            ? `<div class="muted" style="font-size:11.5px;margin-top:8px;">En iPhone: usa <strong>📥 Fotos</strong> en cada boleta si deseas guardarla en tu carrete (Fotos), o envíala directo con el Excel al final.</div>`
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
                        <div class="exp-photo-card-meta">Boleta #${ph.itemNumber}</div>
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
        <div class="exp-grid-2" style="margin-bottom:8px;">
          <button type="button" class="btn btn-secondary" data-exp-action="save-draft">💾 Guardar</button>
          <button type="button" class="btn btn-tonal" data-exp-action="export-excel">📊 ${
            ios ? 'Excel / Compartir' : 'Generar Excel'
          }</button>
        </div>
        <button type="button" class="btn btn-primary btn-block" data-exp-action="send-email">✉️ Enviar por correo${
          reportPhotos.length > 0 ? ` (Excel + ${reportPhotos.length} foto${reportPhotos.length === 1 ? '' : 's'})` : ''
        }</button>
      </div>
    </div>
  `;
}

function openSignaturePadModal(state, setState) {
  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="muted" style="font-size:12.5px;">Dibuja tu firma dentro del recuadro. Se guardará para insertarse automáticamente sobre "Firma del trabajador" en el Excel.</div>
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
  const init = existingItem || normalizeExpenseReportItem({
    date: editing.submissionDate || currentTodayDateKey(),
    docType: 'Boleta',
    category: 'Alimentación',
    hasReceipt: true,
  });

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
      ${
        showDocNumField || init.docNumber
          ? `<div class="field" style="margin-bottom:0;">
              <label for="exp-it-docnum">N° de documento (opcional · columna oculta D en Excel)</label>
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
        <span>¿Adjunta respaldo? (boleta o factura)</span>
      </label>
      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="exp-it-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="exp-it-save">${existingItem ? 'Guardar' : 'Agregar'}</button>
      </div>
    </div>
  `;

  openModal(existingItem ? 'Editar documento' : 'Agregar documento', bodyHtml, (body, close) => {
    body.querySelector('#exp-it-cancel')?.addEventListener('click', close);
    body.querySelector('#exp-it-save')?.addEventListener('click', () => {
      const amount = parseClpAmount(body.querySelector('#exp-it-amount').value);
      const vendor = body.querySelector('#exp-it-vendor').value.trim();
      const description = body.querySelector('#exp-it-desc').value.trim();
      if (amount <= 0 && !vendor && !description) {
        return showToast('Ingresa un monto o detalle del gasto');
      }
      const docNumEl = body.querySelector('#exp-it-docnum');
      const nextItem = normalizeExpenseReportItem({
        id: init.id,
        date: body.querySelector('#exp-it-date').value,
        docType: body.querySelector('#exp-it-doctype').value,
        docNumber: docNumEl ? docNumEl.value : init.docNumber || '',
        vendor,
        category: body.querySelector('#exp-it-cat').value,
        description,
        amount,
        hasReceipt: body.querySelector('#exp-it-receipt').checked,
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
  const cur = state.workspaceExpenseSettings || {};
  const showDocChecked = cur.showDocNumberInForm !== false;
  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="muted" style="font-size:12.5px;">Exclusivo Administrativo Platinum. El correo destino y la visibilidad de campos aplican a todos los usuarios.</div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-cfg-to">Correo destino por defecto</label>
        <input type="email" class="input" id="exp-cfg-to" value="${esc(cur.defaultRecipientEmail || '')}" maxlength="160" placeholder="rendiciones@empresa.cl" />
      </div>
      <label class="exp-toggle-card">
        <input type="checkbox" id="exp-cfg-show-docnum" ${showDocChecked ? 'checked' : ''} />
        <span>
          Mostrar N° de boleta / documento en formulario
          <span class="muted" style="display:block;font-weight:500;font-size:11.5px;margin-top:2px;">Si se desactiva, solo se oculta del formulario; la columna D oculta del Excel se conserva intacta.</span>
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
    body.querySelector('#exp-cfg-cancel')?.addEventListener('click', close);
    const saveBtn = body.querySelector('#exp-cfg-save');
    saveBtn?.addEventListener('click', async () => {
      saveBtn.disabled = true;
      try {
        await updateWorkspaceExpenseSettings(
          {
            defaultRecipientEmail: body.querySelector('#exp-cfg-to').value.trim(),
            defaultCcEmails: body.querySelector('#exp-cfg-cc').value.trim(),
            defaultSubjectPrefix: body.querySelector('#exp-cfg-prefix').value.trim(),
            showDocNumberInForm: !!body.querySelector('#exp-cfg-show-docnum').checked,
          },
          activeProjectsOf(state)
        );
        showToast('Configuración de rendiciones guardada');
        close();
      } catch (err) {
        saveBtn.disabled = false;
        showToast(err?.message || 'No se pudo guardar la configuración');
      }
    });
  });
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
    const existingPhotos = state.expenseReceiptPhotosByReport?.[prevPhotoKey];
    if (Array.isArray(existingPhotos) && existingPhotos.length > 0) {
      const nextMap = { ...(state.expenseReceiptPhotosByReport || {}) };
      nextMap[savedId] = [...(nextMap[savedId] || []), ...existingPhotos];
      delete nextMap[prevPhotoKey];
      nextPatch.expenseReceiptPhotosByReport = nextMap;
    }
  }
  setState(nextPatch);
  if (!silent) showToast('Rendición guardada');
  return updated;
}

function openSendEmailModal(state, setState, report) {
  const settings = state.workspaceExpenseSettings || {};
  const sigUrl = report.includeSignature ? state.userExpenseProfile?.signatureDataUrl || '' : '';
  const effectiveAuth = resolveEffectiveAuthorizationForReport(report, state.expenseAuthorizations || []);
  const photos = getReportPhotos(state, report);
  const photoFiles = photos.map((p) => p.file).filter(Boolean);
  const fileName = defaultExpenseReportFileName(report);
  const totals = computeExpenseReportTotals(report);
  const initTo = settings.defaultRecipientEmail || report.sentToEmail || '';
  const initCc = settings.defaultCcEmails || '';
  const initSubj = buildExpenseReportEmailSubject(report, settings.defaultSubjectPrefix);
  const initBody = buildExpenseReportEmailBody(report);
  const ios = isIosDevice();

  // Pre-build Excel File synchronously before user tap so iOS Safari transient activation is never consumed before navigator.share()
  const prebuiltExcel = buildExpenseReportExcelFile(report, sigUrl, effectiveAuth);
  const prebuiltShareFiles = [prebuiltExcel.file, ...photoFiles].filter(Boolean);
  const canWebShareFiles = canShareFilesWithNavigator(prebuiltShareFiles);

  const bodyHtml = `
    <div class="list-stack exp-modal-form">
      <div class="exp-ios-share-banner">
        <div style="font-weight:800;font-size:13px;">📎 ${esc(fileName)}${
          photoFiles.length > 0 ? ` + ${photoFiles.length} foto(s)` : ''
        }</div>
        <div style="font-size:12px;margin-top:2px;">${totals.itemCount} doc(s) · ${esc(formatClpCurrency(totals.totalAmount))} · ${
          sigUrl ? 'Con firma' : 'Sin firma'
        }</div>
        <div style="font-size:11.5px;opacity:0.9;margin-top:4px;">${
          ios && canWebShareFiles
            ? 'En iPhone usa "Enviar con adjuntos": abre Mail, Gmail u Outlook con el Excel y tus fotos ya adjuntados.'
            : 'Al elegir Gmail u Outlook web se descargará el Excel' +
              (photoFiles.length > 0 ? ' y tus fotos numeradas' : '') +
              ' para adjuntarlos, o usa "Enviar con adjuntos" para compartir directo.'
        }</div>
      </div>

      ${
        initTo
          ? `<div class="exp-recipient-row">
              <div style="min-width:0;flex:1;">
                <div class="muted" style="font-size:11px;">Correo destino configurado</div>
                <div style="font-size:12.5px;font-weight:800;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(initTo)}</div>
              </div>
              <button type="button" class="btn btn-secondary btn-sm" id="exp-mail-copy-to">📋 Copiar</button>
            </div>`
          : ''
      }

      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-to">Para (correo destino)</label>
        <input type="email" class="input" id="exp-mail-to" value="${esc(initTo)}" placeholder="contabilidad@empresa.cl" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-cc">CC (opcional)</label>
        <input type="text" class="input" id="exp-mail-cc" value="${esc(initCc)}" placeholder="supervisor@empresa.cl" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-subject">Asunto</label>
        <input type="text" class="input" id="exp-mail-subject" value="${esc(initSubj)}" />
      </div>
      <div class="field" style="margin-bottom:0;">
        <label for="exp-mail-body">Mensaje</label>
        <textarea class="textarea" id="exp-mail-body" rows="4">${esc(initBody)}</textarea>
      </div>

      ${
        canWebShareFiles
          ? `<button type="button" class="btn ${ios ? 'btn-primary' : 'btn-tonal'} btn-block" id="exp-mail-share">📤 Enviar con adjuntos (Mail / Gmail / Outlook)${
              photoFiles.length > 0 ? ` · ${prebuiltShareFiles.length} archivos` : ''
            }</button>`
          : ''
      }
      <button type="button" class="btn ${ios && canWebShareFiles ? 'btn-secondary' : 'btn-primary'} btn-block" id="exp-mail-gmail">📧 Abrir Gmail web</button>
      <button type="button" class="btn btn-secondary btn-block" id="exp-mail-outlook">📨 Abrir Outlook web</button>
      <button type="button" class="btn btn-secondary btn-block" id="exp-mail-default">✉️ App de correo del dispositivo</button>

      <div class="modal-sticky-actions">
        <button type="button" class="btn btn-secondary btn-block" id="exp-mail-close">Cerrar</button>
      </div>
    </div>
  `;

  openModal('✉️ Enviar rendición por correo', bodyHtml, (body, close) => {
    body.querySelector('#exp-mail-close')?.addEventListener('click', close);

    body.querySelector('#exp-mail-copy-to')?.addEventListener('click', () => {
      const email = body.querySelector('#exp-mail-to')?.value.trim() || initTo;
      if (!email) return;
      try {
        navigator.clipboard?.writeText(email).then(
          () => showToast(`Correo copiado: ${email}`),
          () => showToast('Copia el correo manualmente desde el campo "Para"')
        );
      } catch {
        showToast('Copia el correo manualmente desde el campo "Para"');
      }
    });

    async function handleSend(targetMode) {
      const to = body.querySelector('#exp-mail-to').value.trim();
      const cc = body.querySelector('#exp-mail-cc').value.trim();
      const subject = body.querySelector('#exp-mail-subject').value.trim();
      const msgBody = body.querySelector('#exp-mail-body').value.trim();

      if (targetMode === 'share') {
        const shareHeader = [
          to ? `Para: ${to}` : '',
          cc ? `CC: ${cc}` : '',
        ].filter(Boolean).join('\n');
        const fullText = shareHeader ? `${shareHeader}\n\n${msgBody}` : msgBody;
        // Best-effort non-blocking clipboard copy of recipient for third-party iOS mail apps
        if (to) {
          try { navigator.clipboard?.writeText(to).catch(() => {}); } catch {}
        }
        // CRITICAL for iOS Safari: invoke navigator.share() synchronously as the FIRST awaited step before any Firestore calls!
        let shared = false;
        let cancelled = false;
        try {
          await navigator.share({
            files: prebuiltShareFiles,
            title: subject || prebuiltExcel.fileName,
            text: fullText,
          });
          shared = true;
        } catch (err) {
          if (err?.name === 'AbortError') {
            cancelled = true;
          } else {
            // Fallback download if browser rejected share payload
            triggerFileDownload(prebuiltExcel.blob, prebuiltExcel.fileName);
            for (const pf of photoFiles) triggerFileDownload(pf, pf.name);
          }
        }
        if (cancelled) return;
        if (!shared) {
          showToast('Archivos descargados para adjuntar en tu correo');
        }
      } else {
        // CRITICAL for iOS Safari: download & open composer SYNCHRONOUSLY inside click gesture BEFORE awaiting Firestore!
        triggerFileDownload(prebuiltExcel.blob, prebuiltExcel.fileName);
        if (!ios) {
          for (const pf of photoFiles) {
            triggerFileDownload(pf, pf.name);
          }
        }
        const urls = buildMailComposerUrls({ to, cc, subject, body: msgBody });
        if (targetMode === 'gmail') {
          window.open(urls.gmailUrl, '_blank', 'noopener');
        } else if (targetMode === 'outlook') {
          window.open(urls.outlookUrl, '_blank', 'noopener');
        } else {
          window.location.href = urls.mailtoUrl;
        }
      }

      try {
        await persistDraftWithProfile(
          state,
          setState,
          {
            ...report,
            status: 'ENVIADA',
            sentToEmail: to,
            sentAtMillis: Date.now(),
          },
          { silent: true }
        );
        showToast(
          targetMode === 'share'
            ? 'Rendición lista con adjuntos'
            : 'Excel descargado y correo abierto'
        );
        close();
      } catch {
        close();
      }
    }

    body.querySelector('#exp-mail-gmail')?.addEventListener('click', () => handleSend('gmail'));
    body.querySelector('#exp-mail-outlook')?.addEventListener('click', () => handleSend('outlook'));
    body.querySelector('#exp-mail-default')?.addEventListener('click', () => handleSend('mailto'));
    body.querySelector('#exp-mail-share')?.addEventListener('click', () => handleSend('share'));
  });
}

export function bindExpenseReportsEvents(root, state, setState) {
  root.querySelectorAll('[data-exp-field]').forEach((el) => {
    const field = el.dataset.expField;
    const eventName = el.type === 'checkbox' || el.type === 'date' ? 'change' : 'input';
    el.addEventListener(eventName, () => {
      const cur = state.editingExpenseReport;
      if (!cur) return;
      let val;
      if (el.type === 'checkbox') {
        val = el.checked;
      } else if (field === 'advanceAmount') {
        val = parseClpAmount(el.value);
      } else {
        val = el.value;
      }
      cur[field] = val;
      if (field === 'advanceAmount' || field === 'includeSignature') {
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
        setState({
          expenseReceiptPhotosByReport: {
            ...(state.expenseReceiptPhotosByReport || {}),
            [key]: updated,
          },
          expenseSelectedPhotoItemNumber: nextNum,
        });
        showToast(
          stamped.downloadedToDevice
            ? `Foto #${stamped.itemNumber} numerada y descargada`
            : `Foto #${stamped.itemNumber} numerada · toca "📥 Fotos" para guardar en carrete`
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
        }
      } else if (action === 'review-auth') {
        const authId = btn.dataset.authId;
        const found = (state.expenseAuthorizations || []).find((a) => a.id === authId);
        if (found) openAuthorizationReviewModal(state, found);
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
        });
        const cand = res.candidates.find((c) => normalizeEmail(c.email) === supEmail);
        if (!cand) return showToast('Superior no válido o no disponible');
        try {
          const saved = await persistDraftWithProfile(state, setState, cur, { silent: true });
          const created = await sendExpenseAuthorizationRequest(saved, {
            approverEmail: cand.email,
            approverName: cand.displayName,
            approverRole: cand.roleLabel,
          });
          setState({
            editingExpenseReport: normalizeExpenseReport(
              {
                ...saved,
                authorizationId: created.id,
                approverEmail: created.approverEmail,
              },
              saved.id
            ),
          });
          showToast(`Solicitud enviada a ${cand.displayName}`);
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
        const ph = (state.expenseReceiptPhotosByReport?.[key] || []).find((p) => p.id === photoId);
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
        setState({
          expenseReceiptPhotosByReport: {
            ...(state.expenseReceiptPhotosByReport || {}),
            [key]: existing.filter((p) => p.id !== photoId),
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
      } else if (action === 'export-excel') {
        const cur = state.editingExpenseReport;
        if (!cur) return;
        const sigUrl = cur.includeSignature ? state.userExpenseProfile?.signatureDataUrl || '' : '';
        const effectiveAuth = resolveEffectiveAuthorizationForReport(cur, state.expenseAuthorizations || []);
        // Build Excel synchronously within user click gesture so iOS Share Sheet / download isn't blocked
        const bundle = buildExpenseReportExcelFile(cur, sigUrl, effectiveAuth);
        if (isIosDevice() && canShareFilesWithNavigator([bundle.file])) {
          try {
            await navigator.share({
              files: [bundle.file],
              title: bundle.fileName,
            });
          } catch (err) {
            if (err?.name !== 'AbortError') {
              triggerFileDownload(bundle.blob, bundle.fileName);
              showToast('Planilla Excel descargada');
            }
          }
        } else {
          triggerFileDownload(bundle.blob, bundle.fileName);
          showToast('Planilla Excel descargada');
        }
        persistDraftWithProfile(state, setState, cur, { silent: true }).catch(() => {});
      } else if (action === 'send-email') {
        const cur = state.editingExpenseReport;
        if (!cur) return;
        // Open modal immediately using normalized draft, and persist in background so iPhone tap feels instant
        const snapshot = normalizeExpenseReport(cur, cur.id);
        openSendEmailModal(state, setState, snapshot);
        persistDraftWithProfile(state, setState, snapshot, { silent: true }).catch(() => {});
      }
    });
  });
}
