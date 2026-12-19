import {
  EXPENSE_AUTHORIZATION_STATUSES,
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
  buildExpenseReportWorkbookUint8Array,
  defaultExpenseReportFileName,
  downloadExpenseReportExcel,
} from './expense-report-excel.js';
import { esc, openModal, showToast } from './ui-helpers.js';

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
      ? 'badge-ok'
      : up === 'RECHAZADA'
        ? 'badge-danger'
        : 'badge-warn';
  return `<span class="badge ${cls}">V°B° ${esc(authStatusLabel(up))}</span>`;
}

function triggerFileDownload(blobOrFile, fileName) {
  const url = URL.createObjectURL(blobOrFile);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
}

async function stampReceiptPhotoCornerBadge(file, itemNumber, reportSlug = '') {
  const safeNumber = Math.max(1, Math.min(999, Math.round(Number(itemNumber) || 1)));
  let bitmap = null;
  let imgEl = null;
  let srcW = 0;
  let srcH = 0;

  if (typeof createImageBitmap === 'function') {
    try {
      bitmap = await createImageBitmap(file);
      srcW = bitmap.width;
      srcH = bitmap.height;
    } catch {
      bitmap = null;
    }
  }

  if (!bitmap) {
    const dataUrl = await new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result || ''));
      reader.onerror = () => reject(new Error('No se pudo leer la imagen'));
      reader.readAsDataURL(file);
    });
    imgEl = await new Promise((resolve, reject) => {
      const img = new Image();
      img.onload = () => resolve(img);
      img.onerror = () => reject(new Error('Formato de imagen inválido'));
      img.src = dataUrl;
    });
    srcW = imgEl.naturalWidth || imgEl.width;
    srcH = imgEl.naturalHeight || imgEl.height;
  }

  const maxDim = 1600;
  const scale = Math.min(1, maxDim / Math.max(1, srcW, srcH));
  const w = Math.max(240, Math.round(srcW * scale));
  const h = Math.max(240, Math.round(srcH * scale));

  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  if (bitmap) {
    ctx.drawImage(bitmap, 0, 0, w, h);
    bitmap.close?.();
  } else if (imgEl) {
    ctx.drawImage(imgEl, 0, 0, w, h);
  }

  // Stamp upper-right correlative badge "#N"
  const minDim = Math.max(240, Math.min(w, h));
  const label = `#${safeNumber}`;
  const fontPx = Math.max(32, Math.min(110, Math.round(minDim * 0.072)));
  ctx.font = `800 ${fontPx}px system-ui, -apple-system, sans-serif`;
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

  const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9));
  if (!blob) throw new Error('No se pudo generar el comprobante etiquetado.');

  const safeSlug = String(reportSlug || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9_-]/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 24);
  const ts = Date.now();
  const fileName = `Comprobante_N${safeNumber}${safeSlug ? `_${safeSlug}` : ''}_${String(ts).slice(-5)}.jpg`;
  const stampedFile = typeof File !== 'undefined' ? new File([blob], fileName, { type: 'image/jpeg' }) : blob;
  const previewUrl = canvas.toDataURL('image/jpeg', 0.72);

  // Trigger download so user saves the stamped photo to their device/gallery immediately
  triggerFileDownload(stampedFile, fileName);

  return {
    id: `ph_${ts}_${Math.random().toString(36).slice(2, 7)}`,
    itemNumber: safeNumber,
    fileName,
    file: stampedFile,
    previewUrl,
    capturedAtMillis: ts,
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

export function renderExpenseReportsView(state) {
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  const settings = state.workspaceExpenseSettings || {};
  const profile = state.userExpenseProfile || {};
  const hasSig = !!profile.signatureDataUrl;
  const editing = state.editingExpenseReport || null;
  const savedReports = state.expenseReports || [];
  const authorizations = state.expenseAuthorizations || [];
  const selfEmail = normalizeEmail(state.userEmail);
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
      <div class="stack" style="gap:12px;">
        <div class="row-between" style="gap:8px;align-items:center;">
          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="close-view">← Volver</button>
          <div style="font-size:18px;font-weight:800;flex:1;text-align:center;">Rendición de Gastos</div>
          ${
            isPlatinum
              ? `<button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-platinum-settings" title="Configuración de rendiciones">⚙️</button>`
              : `<span style="width:42px;"></span>`
          }
        </div>

        <div class="card" style="padding:14px;">
          <div class="row-between" style="gap:10px;align-items:center;">
            <div>
              <div style="font-weight:800;font-size:14px;">${hasSig ? '✍️ Firma guardada' : '✍️ Sin firma guardada'}</div>
              <div class="muted" style="font-size:12px;">${
                hasSig
                  ? 'Se incrustará automáticamente sobre "Firma del trabajador" en el Excel.'
                  : 'Dibuja y guarda tu firma una vez para usarla en tus rendiciones.'
              }</div>
            </div>
            <button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-signature">${
              hasSig ? 'Cambiar' : 'Firmar'
            }</button>
          </div>
          ${
            hasSig
              ? `<div class="exp-sig-preview-box" style="margin-top:10px;">
                  <img src="${esc(profile.signatureDataUrl)}" alt="Firma del trabajador" />
                </div>`
              : ''
          }
          ${
            settings.defaultRecipientEmail || isPlatinum
              ? `<div style="margin-top:10px;padding-top:10px;border-top:1px solid var(--outline-variant);" class="row-between">
                  <div style="min-width:0;flex:1;">
                    <div class="muted" style="font-size:11px;">Correo destino por defecto</div>
                    <div style="font-weight:700;font-size:13px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(
                      settings.defaultRecipientEmail || 'Sin configurar'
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
            ? `<div class="card" style="padding:14px;border:1px solid var(--primary);">
                <div class="row-between" style="margin-bottom:8px;">
                  <div style="font-weight:800;font-size:14px;">🛡️ Autorizaciones por firmar (${pendingIncomingCount} pend.)</div>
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
                        <div class="card" style="padding:10px;">
                          <div class="row-between" style="gap:8px;align-items:center;">
                            <div style="min-width:0;flex:1;">
                              <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                                <strong style="font-size:13px;">${esc(auth.requesterName || auth.requesterEmail)}</strong>
                                ${authBadgeHtml(auth.status)}
                              </div>
                              <div class="muted" style="font-size:12px;">${esc(sub)}</div>
                              ${
                                !isPend && auth.resolvedDateIso
                                  ? `<div style="font-size:11px;color:var(--primary);margin-top:2px;">Resuelta: ${esc(
                                      formatIsoDateToDashDdMmYyyy(auth.resolvedDateIso)
                                    )}</div>`
                                  : ''
                              }
                            </div>
                            <button type="button" class="btn ${isPend ? 'btn-primary' : 'btn-secondary'} btn-sm" data-exp-action="review-auth" data-auth-id="${esc(
                              auth.id
                            )}">${isPend ? 'Revisar' : 'Ver'}</button>
                          </div>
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
            ? `<div class="card" style="padding:22px;text-align:center;">
                <div style="font-size:32px;margin-bottom:6px;">🧾</div>
                <div style="font-weight:800;font-size:15px;">Aún no tienes rendiciones</div>
                <div class="muted" style="font-size:13px;margin-top:4px;">Crea una nueva rendición para llenar boletas y documentos, solicitar V°B° de tu superior, generar el Excel exacto con firmas y enviarlo por correo.</div>
              </div>`
            : `<div class="section-title">Mis rendiciones (${savedReports.length})</div>
               <div class="list-stack">
                 ${savedReports
                   .map((rep) => {
                     const totals = computeExpenseReportTotals(rep);
                     const isSent = rep.status === 'ENVIADA';
                     const linkedAuth = resolveEffectiveAuthorizationForReport(rep, authorizations);
                     const photos = getReportPhotos(state, rep);
                     const title = rep.projectName || rep.workerName || 'Rendición sin proyecto';
                     const sub = [
                       formatIsoDateToDashDdMmYyyy(rep.submissionDate),
                       `${totals.itemCount} doc(s)`,
                       photos.length > 0 ? `${photos.length} foto(s)` : '',
                       rep.sentToEmail ? `Enviada a ${rep.sentToEmail}` : '',
                     ]
                       .filter(Boolean)
                       .join(' · ');
                     return `
                       <div class="card exp-report-card" style="padding:12px;">
                         <div class="row-between" style="gap:8px;align-items:center;">
                           <div style="min-width:0;flex:1;cursor:pointer;" data-exp-action="open-report" data-report-id="${esc(rep.id)}">
                             <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                               <span style="font-weight:800;font-size:14px;">${esc(title)}</span>
                               <span class="badge ${isSent ? 'badge-ok' : 'badge-warn'}">${isSent ? 'Enviada' : 'Borrador'}</span>
                               ${linkedAuth ? authBadgeHtml(linkedAuth.status) : ''}
                             </div>
                             <div class="muted" style="font-size:12px;margin-top:2px;">${esc(sub)}</div>
                             <div style="font-weight:800;font-size:13px;color:var(--primary);margin-top:4px;">Total rendido: ${esc(
                               formatClpCurrency(totals.totalAmount)
                             )}</div>
                           </div>
                           <button type="button" class="btn btn-secondary btn-sm" data-exp-action="delete-report" data-report-id="${esc(
                             rep.id
                           )}" aria-label="Eliminar rendición">🗑️</button>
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
    <div class="stack" style="gap:12px;">
      <div class="row-between" style="gap:8px;align-items:center;">
        <button type="button" class="btn btn-secondary btn-sm" data-exp-action="back-to-list">← Lista</button>
        <div style="font-size:17px;font-weight:800;flex:1;text-align:center;">Planilla de Rendición</div>
        ${
          isPlatinum
            ? `<button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-platinum-settings" title="Configuración de rendiciones">⚙️</button>`
            : `<span style="width:42px;"></span>`
        }
      </div>

      <div class="card" style="padding:14px;background:var(--primary-container);color:var(--on-primary-container);">
        <div class="row-between" style="align-items:center;">
          <div>
            <div style="font-size:12px;opacity:0.85;">Total rendido</div>
            <div style="font-size:24px;font-weight:900;">${esc(formatClpCurrency(totals.totalAmount))}</div>
          </div>
          <span class="badge" style="background:var(--surface);color:var(--primary);font-weight:800;">${totals.itemCount} doc(s)</span>
        </div>
        <div class="row-between" style="margin-top:8px;font-size:12px;gap:8px;flex-wrap:wrap;">
          <span>Anticipo: <strong>${esc(formatClpCurrency(totals.advanceAmount))}</strong></span>
          <span>${esc(totals.differenceLabel)}: <strong>${esc(
            formatClpCurrency(Math.abs(totals.differenceAmount))
          )}</strong></span>
        </div>
      </div>

      <div class="card" style="padding:14px;">
        <div class="section-title" style="margin-bottom:10px;">Datos de la rendición</div>
        <div class="stack" style="gap:10px;">
          <label class="field-label">
            <span>Nombre del trabajador</span>
            <input type="text" class="input" data-exp-field="workerName" value="${esc(editing.workerName)}" maxlength="100" placeholder="Nombre y apellido" />
          </label>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
            <label class="field-label">
              <span>RUT</span>
              <input type="text" class="input" data-exp-field="workerRut" value="${esc(editing.workerRut)}" maxlength="24" placeholder="12.345.678-9" />
            </label>
            <label class="field-label">
              <span>Cargo</span>
              <input type="text" class="input" data-exp-field="workerRole" value="${esc(editing.workerRole)}" maxlength="80" placeholder="Técnico / Supervisor" />
            </label>
          </div>
          ${
            activeProjects.length > 0
              ? `<div>
                  <div class="muted" style="font-size:11px;margin-bottom:4px;">Proyecto rápido</div>
                  <div style="display:flex;gap:6px;flex-wrap:wrap;">
                    ${activeProjects
                      .slice(0, 8)
                      .map((p) => {
                        const sel = editing.projectId === p.id || editing.projectName === p.name;
                        return `<button type="button" class="chip ${sel ? 'chip-active' : ''}" data-exp-action="pick-project" data-project-id="${esc(
                          p.id
                        )}" data-project-name="${esc(p.name)}">${esc(p.name)}</button>`;
                      })
                      .join('')}
                  </div>
                </div>`
              : ''
          }
          <label class="field-label">
            <span>Proyecto / Centro de costo</span>
            <input type="text" class="input" data-exp-field="projectName" value="${esc(editing.projectName)}" maxlength="120" placeholder="Ej. Parque Eólico" />
          </label>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
            <label class="field-label">
              <span>Período desde</span>
              <input type="date" class="input" data-exp-field="periodFrom" value="${esc(editing.periodFrom)}" />
            </label>
            <label class="field-label">
              <span>Período hasta</span>
              <input type="date" class="input" data-exp-field="periodTo" value="${esc(editing.periodTo)}" />
            </label>
          </div>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
            <label class="field-label">
              <span>Fecha de rendición</span>
              <input type="date" class="input" data-exp-field="submissionDate" value="${esc(editing.submissionDate)}" />
            </label>
            <label class="field-label">
              <span>Anticipo recibido ($)</span>
              <input type="number" min="0" step="1" class="input" data-exp-field="advanceAmount" value="${
                editing.advanceAmount > 0 ? Math.round(editing.advanceAmount) : ''
              }" placeholder="0" />
            </label>
          </div>
        </div>
      </div>

      <div class="card" style="padding:14px;">
        <div class="row-between" style="align-items:center;gap:8px;margin-bottom:10px;">
          <div>
            <div class="section-title">Boletas y documentos (${editing.items.length})</div>
            <div class="muted" style="font-size:11px;">${
              settings.showDocNumberInForm === false
                ? 'N° de documento oculto en formulario (columna oculta D conservada en Excel)'
                : 'N° de documento se guarda en columna oculta D del Excel'
            }</div>
          </div>
          <button type="button" class="btn btn-primary btn-sm" data-exp-action="add-item">+ Agregar</button>
        </div>
        ${
          editing.items.length === 0
            ? `<div class="muted" style="padding:12px;text-align:center;border:1px dashed var(--outline-variant);border-radius:12px;">Aún no hay documentos. Toca "+ Agregar" para registrar tu primer gasto.</div>`
            : `<div class="list-stack">
                ${editing.items
                  .map((it, idx) => {
                    const meta = [
                      formatIsoDateToDashDdMmYyyy(it.date),
                      it.docType,
                      it.docNumber ? `N° ${it.docNumber}` : '',
                      it.category,
                    ]
                      .filter(Boolean)
                      .join(' · ');
                    return `
                      <div class="exp-item-row">
                        <div style="min-width:0;flex:1;">
                          <div style="font-weight:800;font-size:13px;">#${idx + 1} · ${esc(
                            it.vendor || it.description || it.docType
                          )}</div>
                          <div class="muted" style="font-size:11px;">${esc(meta)}</div>
                          ${it.description ? `<div style="font-size:12px;margin-top:2px;">${esc(it.description)}</div>` : ''}
                          <div style="font-size:13px;font-weight:800;color:var(--primary);margin-top:3px;">
                            ${esc(formatClpCurrency(it.amount))}
                            <span class="muted" style="font-weight:500;font-size:11px;margin-left:6px;">Respaldo: ${
                              it.hasReceipt ? 'Sí' : 'No'
                            }</span>
                          </div>
                        </div>
                        <div style="display:flex;flex-direction:column;gap:4px;">
                          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="edit-item" data-item-id="${esc(
                            it.id
                          )}" aria-label="Editar">✏️</button>
                          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="delete-item" data-item-id="${esc(
                            it.id
                          )}" aria-label="Quitar">🗑️</button>
                        </div>
                      </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <div class="card" style="padding:14px;">
        <div class="section-title" style="margin-bottom:8px;">Resumen por categoría</div>
        <div class="stack" style="gap:5px;">
          ${EXPENSE_CATEGORIES.map((cat) => {
            const val = totals.categoryTotals[cat] || 0;
            return `<div class="row-between" style="font-size:12px;">
              <span class="${val > 0 ? '' : 'muted'}">${esc(cat)}</span>
              <span style="font-weight:${val > 0 ? '800' : '500'};color:${val > 0 ? 'var(--primary)' : 'inherit'};">${esc(
                formatClpCurrency(val)
              )}</span>
            </div>`;
          }).join('')}
        </div>
        <div class="row-between" style="margin-top:8px;padding-top:8px;border-top:1px solid var(--outline-variant);font-size:13px;font-weight:800;">
          <span style="color:#1b5e20;">✔ Cuadra con el total rendido</span>
          <span>${esc(formatClpCurrency(totals.totalAmount))}</span>
        </div>
      </div>

      <div class="card" style="padding:14px;">
        <div class="row-between" style="align-items:center;margin-bottom:8px;">
          <div class="section-title">Firma del trabajador</div>
          ${
            hasSig
              ? `<label style="display:flex;align-items:center;gap:6px;font-size:12px;font-weight:600;cursor:pointer;">
                  <input type="checkbox" data-exp-field="includeSignature" ${editing.includeSignature ? 'checked' : ''} />
                  Incluir en Excel
                </label>`
              : ''
          }
        </div>
        ${
          hasSig
            ? `<div class="exp-sig-preview-box">
                <img src="${esc(profile.signatureDataUrl)}" alt="Firma del trabajador" />
              </div>
              <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-top:8px;">
                <button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-signature">Cambiar firma</button>
                <button type="button" class="btn btn-secondary btn-sm" data-exp-action="clear-signature">Quitar firma</button>
              </div>`
            : `<div class="muted" style="font-size:12px;margin-bottom:8px;">Dibuja y guarda tu firma para incrustarla automáticamente en el Excel.</div>
               <button type="button" class="btn btn-secondary btn-block" data-exp-action="open-signature">✍️ Dibujar y guardar firma</button>`
        }
      </div>

      <div class="card" style="padding:14px;">
        <div class="row-between" style="align-items:center;margin-bottom:8px;">
          <div class="section-title">🛡️ Autorización de superior (V°B°)</div>
          ${effectiveAuth ? authBadgeHtml(effectiveAuth.status) : ''}
        </div>
        ${
          effectiveAuth
            ? `<div class="card" style="padding:10px;background:var(--surface-variant);margin-bottom:10px;">
                <div style="font-size:12px;font-weight:700;">Destinatario: ${esc(
                  effectiveAuth.approverName || effectiveAuth.approverEmail
                )} (${esc(effectiveAuth.approverRole || 'Superior')})</div>
                ${
                  effectiveAuth.resolvedDateIso
                    ? `<div style="font-size:12px;color:var(--primary);margin-top:2px;">Fecha autorización: ${esc(
                        formatIsoDateToDashDdMmYyyy(effectiveAuth.resolvedDateIso)
                      )}</div>`
                    : ''
                }
                ${
                  effectiveAuth.resolutionComment
                    ? `<div style="font-size:12px;color:var(--danger);margin-top:2px;">Observación: ${esc(
                        effectiveAuth.resolutionComment
                      )}</div>`
                    : ''
                }
                ${
                  effectiveAuth.approverSignatureDataUrl
                    ? `<div class="exp-sig-preview-box" style="margin-top:6px;height:62px;">
                        <img src="${esc(effectiveAuth.approverSignatureDataUrl)}" alt="Firma V°B° Supervisor" />
                      </div>`
                    : ''
                }
              </div>`
            : ''
        }
        ${
          superiorResolution.usedAdminFallback && superiorResolution.candidates.length > 0
            ? `<div class="muted" style="font-size:11px;margin-bottom:6px;">Este proyecto no tiene Supervisor asignado; se muestran Administrativos disponibles como respaldo.</div>`
            : ''
        }
        ${
          superiorResolution.candidates.length === 0
            ? `<div class="muted" style="font-size:12px;">No hay otros superiores disponibles para seleccionar (no puedes seleccionarte a ti mismo).</div>`
            : `<div class="muted" style="font-size:12px;margin-bottom:6px;">${
                superiorResolution.isWorkerOrWarehouse
                  ? 'Selecciona a tu supervisor o superior para solicitar firma y V°B°:'
                  : 'Selecciona a otro administrativo o supervisor para autorización:'
              }</div>
               <div style="display:flex;gap:6px;flex-wrap:wrap;margin-bottom:10px;">
                 ${superiorResolution.candidates
                   .map((cand) => {
                     const sel = normalizeEmail(cand.email) === chosenSuperiorEmail;
                     return `<button type="button" class="chip ${sel ? 'chip-active' : ''}" data-exp-action="select-superior" data-sup-email="${esc(
                       cand.email
                     )}">${esc(cand.displayName)} · ${esc(cand.roleLabel)}</button>`;
                   })
                   .join('')}
               </div>
               <button type="button" class="btn btn-secondary btn-block" data-exp-action="request-authorization" data-sup-email="${esc(
                 chosenSuperiorEmail
               )}">🛡️ ${effectiveAuth ? 'Reenviar solicitud de autorización' : 'Enviar solicitud de autorización'}</button>`
        }
      </div>

      <div class="card" style="padding:14px;">
        <div class="row-between" style="align-items:center;margin-bottom:6px;">
          <div class="section-title">📸 Fotos de respaldo (boletas / comprobantes)</div>
          ${
            reportPhotos.length > 0
              ? `<span class="badge badge-ok">${reportPhotos.length} foto(s)</span>`
              : ''
          }
        </div>
        <div class="muted" style="font-size:11px;margin-bottom:8px;">Se numeran en la esquina superior (#N), se descargan para tu galería y se adjuntan al correo (NO van dentro del Excel).</div>
        <div class="muted" style="font-size:11px;margin-bottom:4px;">Número correlativo en el Excel para la próxima foto:</div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;margin-bottom:10px;">
          ${Array.from({ length: Math.min(30, maxCorrelative) }, (_, i) => i + 1)
            .map((num) => {
              const matching = editing.items[num - 1];
              const lbl = matching
                ? `#${num} · ${(matching.vendor || matching.docType || '').slice(0, 12)}`
                : `#${num}`;
              return `<button type="button" class="chip ${selectedCorrelative === num ? 'chip-active' : ''}" data-exp-action="select-photo-num" data-photo-num="${num}">${esc(
                lbl
              )}</button>`;
            })
            .join('')}
        </div>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;">
          <label class="btn btn-secondary btn-sm" style="cursor:pointer;display:flex;align-items:center;justify-content:center;gap:4px;">
            📷 Tomar foto #${selectedCorrelative}
            <input type="file" accept="image/*" capture="environment" data-exp-photo-input="camera" data-photo-num="${selectedCorrelative}" style="display:none;" />
          </label>
          <label class="btn btn-secondary btn-sm" style="cursor:pointer;display:flex;align-items:center;justify-content:center;gap:4px;">
            🖼️ Galería #${selectedCorrelative}
            <input type="file" accept="image/*" data-exp-photo-input="gallery" data-photo-num="${selectedCorrelative}" style="display:none;" />
          </label>
        </div>
        ${
          reportPhotos.length > 0
            ? `<div class="list-stack" style="margin-top:10px;">
                ${reportPhotos
                  .map(
                    (ph) => `
                    <div class="card" style="padding:8px;">
                      <div class="row-between" style="gap:8px;align-items:center;">
                        <div style="display:flex;align-items:center;gap:8px;min-width:0;flex:1;">
                          <div style="position:relative;width:56px;height:56px;border-radius:8px;overflow:hidden;flex-shrink:0;background:var(--surface-variant);">
                            <img src="${esc(ph.previewUrl)}" alt="Foto #${ph.itemNumber}" style="width:100%;height:100%;object-fit:cover;" />
                            <span style="position:absolute;top:3px;right:3px;background:#1B365D;color:#fff;border:1px solid #fff;border-radius:4px;padding:1px 4px;font-size:10px;font-weight:800;">#${ph.itemNumber}</span>
                          </div>
                          <div style="min-width:0;flex:1;">
                            <div style="font-weight:800;font-size:12px;">Boleta / respaldo #${ph.itemNumber}</div>
                            <div class="muted" style="font-size:11px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(ph.fileName)}</div>
                          </div>
                        </div>
                        <button type="button" class="btn btn-secondary btn-sm" data-exp-action="delete-photo" data-photo-id="${esc(
                          ph.id
                        )}" aria-label="Quitar foto">🗑️</button>
                      </div>
                    </div>`
                  )
                  .join('')}
              </div>`
            : ''
        }
      </div>

      <div class="card" style="padding:14px;">
        ${
          settings.defaultRecipientEmail
            ? `<div class="muted" style="font-size:12px;margin-bottom:8px;">Destino por defecto: <strong>${esc(
                settings.defaultRecipientEmail
              )}</strong></div>`
            : ''
        }
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:8px;">
          <button type="button" class="btn btn-secondary" data-exp-action="save-draft">💾 Guardar</button>
          <button type="button" class="btn btn-secondary" data-exp-action="export-excel">📊 Generar Excel</button>
        </div>
        <button type="button" class="btn btn-primary btn-block" data-exp-action="send-email">✉️ Enviar por correo (Gmail / Outlook)</button>
      </div>
    </div>
  `;
}

function openSignaturePadModal(state, setState) {
  const modal = openModal(`
    <div class="modal-header">
      <div class="modal-title">✍️ Firma del trabajador</div>
      <button type="button" class="icon-btn" data-close-modal aria-label="Cerrar">✕</button>
    </div>
    <div class="muted" style="font-size:12px;margin-bottom:8px;">Dibuja tu firma dentro del recuadro. Se guardará para insertarse automáticamente sobre "Firma del trabajador" en el Excel.</div>
    <div class="exp-sig-canvas-wrap">
      <canvas id="exp-sig-canvas" width="560" height="200"></canvas>
    </div>
    <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-top:10px;">
      <button type="button" class="btn btn-secondary btn-sm" id="exp-sig-undo">↩️ Deshacer</button>
      <button type="button" class="btn btn-secondary btn-sm" id="exp-sig-clear">🗑️ Limpiar</button>
    </div>
    <div class="modal-footer" style="margin-top:12px;">
      <button type="button" class="btn btn-secondary" data-close-modal>Cancelar</button>
      <button type="button" class="btn btn-primary" id="exp-sig-save" disabled>Guardar firma</button>
    </div>
  `);

  const canvas = modal.querySelector('#exp-sig-canvas');
  const ctx = canvas.getContext('2d');
  const saveBtn = modal.querySelector('#exp-sig-save');
  const strokes = [];
  let active = null;

  function redraw(withGuide = true) {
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
    saveBtn.disabled = strokes.length === 0;
  }

  function pointFromEvent(ev) {
    const rect = canvas.getBoundingClientRect();
    const scaleX = canvas.width / Math.max(1, rect.width);
    const scaleY = canvas.height / Math.max(1, rect.height);
    return {
      x: (ev.clientX - rect.left) * scaleX,
      y: (ev.clientY - rect.top) * scaleY,
    };
  }

  canvas.addEventListener('pointerdown', (ev) => {
    ev.preventDefault();
    canvas.setPointerCapture(ev.pointerId);
    active = [pointFromEvent(ev)];
    redraw(true);
  });
  canvas.addEventListener('pointermove', (ev) => {
    if (!active) return;
    ev.preventDefault();
    active.push(pointFromEvent(ev));
    redraw(true);
  });
  const finishStroke = () => {
    if (active && active.length > 0) {
      strokes.push(active);
      active = null;
      redraw(true);
    }
  };
  canvas.addEventListener('pointerup', finishStroke);
  canvas.addEventListener('pointercancel', finishStroke);

  modal.querySelector('#exp-sig-undo').addEventListener('click', () => {
    strokes.pop();
    redraw(true);
  });
  modal.querySelector('#exp-sig-clear').addEventListener('click', () => {
    strokes.length = 0;
    active = null;
    redraw(true);
  });
  saveBtn.addEventListener('click', async () => {
    if (strokes.length === 0) return;
    redraw(false);
    const dataUrl = canvas.toDataURL('image/png');
    redraw(true);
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
      modal.close();
    } catch (err) {
      showToast(err?.message || 'No se pudo guardar la firma');
    }
  });

  redraw(true);
}

function openAuthorizationReviewModal(state, auth) {
  if (!auth) return;
  const savedSig = state.userExpenseProfile?.signatureDataUrl || '';
  let currentSig = auth.approverSignatureDataUrl || savedSig || '';
  const initialStatus =
    auth.status === 'PENDIENTE' ? 'APROBADA' : auth.status;
  const todayFormatted = formatIsoDateToDashDdMmYyyy(currentTodayDateKey());

  const modal = openModal(`
    <div class="modal-header">
      <div class="modal-title">🛡️ Autorizar rendición</div>
      <button type="button" class="icon-btn" data-close-modal aria-label="Cerrar">✕</button>
    </div>
    <div class="card" style="padding:10px;background:var(--surface-variant);margin-bottom:10px;">
      <div style="font-weight:800;font-size:14px;">${esc(auth.requesterName || auth.requesterEmail)}</div>
      ${auth.projectName ? `<div class="muted" style="font-size:12px;">Proyecto: ${esc(auth.projectName)}</div>` : ''}
      <div style="font-weight:700;font-size:13px;color:var(--primary);margin-top:2px;">${auth.itemCount} doc(s) · Total ${esc(
        formatClpCurrency(auth.totalAmount)
      )}</div>
    </div>
    ${
      Array.isArray(auth.items) && auth.items.length > 0
        ? `<div class="card" style="padding:8px;margin-bottom:10px;max-height:140px;overflow-y:auto;">
            ${auth.items
              .slice(0, 8)
              .map(
                (it, idx) => `
                <div class="row-between" style="font-size:12px;padding:2px 0;">
                  <span>#${idx + 1} ${esc(it.vendor || it.category)}</span>
                  <strong>${esc(formatClpCurrency(it.amount))}</strong>
                </div>`
              )
              .join('')}
          </div>`
        : ''
    }
    <div class="stack" style="gap:10px;">
      <label class="field-label">
        <span>Resolución (fecha automática: ${esc(todayFormatted)})</span>
        <select class="input" id="exp-auth-status">
          <option value="APROBADA" ${initialStatus === 'APROBADA' ? 'selected' : ''}>Aprobada</option>
          <option value="OBSERVADA" ${initialStatus === 'OBSERVADA' ? 'selected' : ''}>Observada</option>
          <option value="RECHAZADA" ${initialStatus === 'RECHAZADA' ? 'selected' : ''}>Rechazada</option>
        </select>
      </label>
      <label class="field-label">
        <span id="exp-auth-comment-label">Comentario ${initialStatus === 'APROBADA' ? '(opcional)' : '(obligatorio)'}</span>
        <textarea class="input" id="exp-auth-comment" rows="2" maxlength="400" placeholder="Ej. Falta boleta #3 o monto verificado">${esc(
          auth.resolutionComment || ''
        )}</textarea>
      </label>
      <div>
        <div style="font-size:12px;font-weight:700;margin-bottom:4px;">Firma de V°B° Supervisor (dibuja o usa tu firma guardada)</div>
        <div class="exp-sig-canvas-wrap">
          <canvas id="exp-auth-sig-canvas" width="560" height="170"></canvas>
        </div>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-top:6px;">
          <button type="button" class="btn btn-secondary btn-sm" id="exp-auth-sig-clear">🗑️ Limpiar firma</button>
          ${
            savedSig
              ? `<button type="button" class="btn btn-secondary btn-sm" id="exp-auth-sig-use-saved">✍️ Usar mi firma</button>`
              : `<span></span>`
          }
        </div>
      </div>
    </div>
    <div class="modal-footer" style="margin-top:12px;">
      <button type="button" class="btn btn-secondary" data-close-modal>Cancelar</button>
      <button type="button" class="btn btn-primary" id="exp-auth-submit">Firmar y guardar</button>
    </div>
  `);

  const statusSel = modal.querySelector('#exp-auth-status');
  const commentLbl = modal.querySelector('#exp-auth-comment-label');
  const commentEl = modal.querySelector('#exp-auth-comment');
  statusSel.addEventListener('change', () => {
    const st = statusSel.value;
    commentLbl.textContent = st === 'APROBADA' ? 'Comentario (opcional)' : 'Comentario / observación (obligatorio)';
  });

  const canvas = modal.querySelector('#exp-auth-sig-canvas');
  const ctx = canvas.getContext('2d');
  const strokes = [];
  let active = null;
  let hasDrawnNew = false;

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

  function redrawStrokes() {
    ctx.clearRect(0, 0, canvas.width, canvas.height);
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
  }

  function pointFromEvent(ev) {
    const rect = canvas.getBoundingClientRect();
    return {
      x: ((ev.clientX - rect.left) * canvas.width) / Math.max(1, rect.width),
      y: ((ev.clientY - rect.top) * canvas.height) / Math.max(1, rect.height),
    };
  }

  canvas.addEventListener('pointerdown', (ev) => {
    ev.preventDefault();
    canvas.setPointerCapture(ev.pointerId);
    hasDrawnNew = true;
    active = [pointFromEvent(ev)];
    redrawStrokes();
  });
  canvas.addEventListener('pointermove', (ev) => {
    if (!active) return;
    ev.preventDefault();
    active.push(pointFromEvent(ev));
    redrawStrokes();
  });
  const finishStroke = () => {
    if (active && active.length > 0) {
      strokes.push(active);
      active = null;
      redrawStrokes();
    }
  };
  canvas.addEventListener('pointerup', finishStroke);
  canvas.addEventListener('pointercancel', finishStroke);

  modal.querySelector('#exp-auth-sig-clear').addEventListener('click', () => {
    strokes.length = 0;
    active = null;
    hasDrawnNew = false;
    currentSig = '';
    ctx.clearRect(0, 0, canvas.width, canvas.height);
  });
  const useSavedBtn = modal.querySelector('#exp-auth-sig-use-saved');
  if (useSavedBtn) {
    useSavedBtn.addEventListener('click', () => {
      strokes.length = 0;
      hasDrawnNew = false;
      currentSig = savedSig;
      drawSavedIfPresent();
    });
  }

  if (currentSig) {
    drawSavedIfPresent();
  }

  modal.querySelector('#exp-auth-submit').addEventListener('click', async () => {
    const st = statusSel.value;
    const comment = commentEl.value.trim();
    if ((st === 'OBSERVADA' || st === 'RECHAZADA') && !comment) {
      return showToast('Ingresa un comentario al observar o rechazar');
    }
    const finalSig = hasDrawnNew && strokes.length > 0 ? canvas.toDataURL('image/png') : currentSig;
    if (!finalSig || !finalSig.startsWith('data:image/png;base64,')) {
      return showToast('Dibuja o selecciona tu firma para autorizar');
    }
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
      modal.close();
    } catch (err) {
      showToast(err?.message || 'No se pudo guardar la autorización');
    }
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

  const modal = openModal(`
    <div class="modal-header">
      <div class="modal-title">${existingItem ? 'Editar documento' : 'Agregar documento'}</div>
      <button type="button" class="icon-btn" data-close-modal aria-label="Cerrar">✕</button>
    </div>
    <div class="stack" style="gap:10px;">
      <label class="field-label">
        <span>Fecha</span>
        <input type="date" class="input" id="exp-it-date" value="${esc(init.date || currentTodayDateKey())}" />
      </label>
      <label class="field-label">
        <span>Tipo de documento</span>
        <select class="input" id="exp-it-doctype">
          ${EXPENSE_DOCUMENT_TYPES.map(
            (t) => `<option value="${esc(t)}" ${init.docType === t ? 'selected' : ''}>${esc(t)}</option>`
          ).join('')}
        </select>
      </label>
      ${
        showDocNumField || init.docNumber
          ? `<label class="field-label">
              <span>N° de documento (opcional · columna oculta D en Excel)</span>
              <input type="text" class="input" id="exp-it-docnum" value="${esc(init.docNumber)}" maxlength="40" placeholder="Ej. 123456" />
            </label>`
          : ''
      }
      <label class="field-label">
        <span>Proveedor / Comercio</span>
        <input type="text" class="input" id="exp-it-vendor" value="${esc(init.vendor)}" maxlength="100" placeholder="Ej. Copec Ruta 5 Sur" />
      </label>
      <label class="field-label">
        <span>Categoría</span>
        <select class="input" id="exp-it-cat">
          ${EXPENSE_CATEGORIES.map(
            (c) => `<option value="${esc(c)}" ${init.category === c ? 'selected' : ''}>${esc(c)}</option>`
          ).join('')}
        </select>
      </label>
      <label class="field-label">
        <span>Descripción / Motivo del gasto</span>
        <input type="text" class="input" id="exp-it-desc" value="${esc(init.description)}" maxlength="200" placeholder="Ej. Carga de combustible vehículo terreno" />
      </label>
      <label class="field-label">
        <span>Monto ($)</span>
        <input type="number" min="0" step="1" class="input" id="exp-it-amount" value="${
          init.amount > 0 ? Math.round(init.amount) : ''
        }" placeholder="Ej. 45000" />
      </label>
      <label style="display:flex;align-items:center;gap:8px;font-size:13px;font-weight:600;cursor:pointer;">
        <input type="checkbox" id="exp-it-receipt" ${init.hasReceipt ? 'checked' : ''} />
        ¿Adjunta respaldo? (boleta o factura)
      </label>
    </div>
    <div class="modal-footer" style="margin-top:14px;">
      <button type="button" class="btn btn-secondary" data-close-modal>Cancelar</button>
      <button type="button" class="btn btn-primary" id="exp-it-save">${existingItem ? 'Guardar' : 'Agregar'}</button>
    </div>
  `);

  modal.querySelector('#exp-it-save').addEventListener('click', () => {
    const amount = parseClpAmount(modal.querySelector('#exp-it-amount').value);
    const vendor = modal.querySelector('#exp-it-vendor').value.trim();
    const description = modal.querySelector('#exp-it-desc').value.trim();
    if (amount <= 0 && !vendor && !description) {
      return showToast('Ingresa un monto o detalle del gasto');
    }
    const docNumEl = modal.querySelector('#exp-it-docnum');
    const nextItem = normalizeExpenseReportItem({
      id: init.id,
      date: modal.querySelector('#exp-it-date').value,
      docType: modal.querySelector('#exp-it-doctype').value,
      docNumber: docNumEl ? docNumEl.value : init.docNumber || '',
      vendor,
      category: modal.querySelector('#exp-it-cat').value,
      description,
      amount,
      hasReceipt: modal.querySelector('#exp-it-receipt').checked,
    });
    const nextItems = existingItem
      ? editing.items.map((x) => (x.id === nextItem.id ? nextItem : x))
      : [...editing.items, nextItem];
    setState({
      editingExpenseReport: normalizeExpenseReport({ ...editing, items: nextItems }, editing.id),
    });
    modal.close();
  });
}

function openPlatinumSettingsModal(state) {
  const cur = state.workspaceExpenseSettings || {};
  const showDocChecked = cur.showDocNumberInForm !== false;
  const modal = openModal(`
    <div class="modal-header">
      <div class="modal-title">⚙️ Configuración de rendiciones</div>
      <button type="button" class="icon-btn" data-close-modal aria-label="Cerrar">✕</button>
    </div>
    <div class="muted" style="font-size:12px;margin-bottom:10px;">Exclusivo Administrativo Platinum. El correo destino y la visibilidad de campos aplican a todos los usuarios.</div>
    <div class="stack" style="gap:10px;">
      <label class="field-label">
        <span>Correo destino por defecto</span>
        <input type="email" class="input" id="exp-cfg-to" value="${esc(cur.defaultRecipientEmail || '')}" maxlength="160" placeholder="rendiciones@empresa.cl" />
      </label>
      <label style="display:flex;align-items:flex-start;gap:8px;font-size:13px;font-weight:600;cursor:pointer;padding:8px;border:1px solid var(--outline-variant);border-radius:10px;">
        <input type="checkbox" id="exp-cfg-show-docnum" ${showDocChecked ? 'checked' : ''} style="margin-top:3px;" />
        <span>
          Mostrar N° de boleta / documento en formulario
          <span class="muted" style="display:block;font-weight:400;font-size:11px;">Si se desactiva, solo se oculta del formulario; la columna D oculta del Excel se conserva intacta.</span>
        </span>
      </label>
      <label class="field-label">
        <span>CC por defecto (opcional)</span>
        <input type="text" class="input" id="exp-cfg-cc" value="${esc(cur.defaultCcEmails || '')}" maxlength="240" placeholder="finanzas@empresa.cl" />
      </label>
      <label class="field-label">
        <span>Prefijo del asunto</span>
        <input type="text" class="input" id="exp-cfg-prefix" value="${esc(cur.defaultSubjectPrefix || 'Rendición de Gastos')}" maxlength="100" />
      </label>
    </div>
    <div class="modal-footer" style="margin-top:14px;">
      <button type="button" class="btn btn-secondary" data-close-modal>Cancelar</button>
      <button type="button" class="btn btn-primary" id="exp-cfg-save">Guardar</button>
    </div>
  `);

  modal.querySelector('#exp-cfg-save').addEventListener('click', async () => {
    try {
      await updateWorkspaceExpenseSettings(
        {
          defaultRecipientEmail: modal.querySelector('#exp-cfg-to').value.trim(),
          defaultCcEmails: modal.querySelector('#exp-cfg-cc').value.trim(),
          defaultSubjectPrefix: modal.querySelector('#exp-cfg-prefix').value.trim(),
          showDocNumberInForm: !!modal.querySelector('#exp-cfg-show-docnum').checked,
        },
        activeProjectsOf(state)
      );
      showToast('Configuración de rendiciones guardada');
      modal.close();
    } catch (err) {
      showToast(err?.message || 'No se pudo guardar la configuración');
    }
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
  const canWebShareFile = typeof navigator !== 'undefined' && typeof navigator.canShare === 'function';

  const modal = openModal(`
    <div class="modal-header">
      <div class="modal-title">✉️ Enviar rendición por correo</div>
      <button type="button" class="icon-btn" data-close-modal aria-label="Cerrar">✕</button>
    </div>
    <div class="card" style="padding:10px;background:var(--primary-container);color:var(--on-primary-container);margin-bottom:10px;">
      <div style="font-weight:800;font-size:12px;">Archivo: ${esc(fileName)}${
        photoFiles.length > 0 ? ` + ${photoFiles.length} foto(s) de boleta` : ''
      }</div>
      <div style="font-size:12px;">${totals.itemCount} doc(s) · ${esc(formatClpCurrency(totals.totalAmount))} · ${
        sigUrl ? 'Con firma' : 'Sin firma'
      }</div>
      <div style="font-size:11px;opacity:0.85;margin-top:3px;">Al elegir Gmail u Outlook se descargará automáticamente el Excel${
        photoFiles.length > 0 ? ' junto con tus fotos numeradas' : ''
      } para adjuntarlos al correo (o usa Compartir directamente para adjuntar todo automático).</div>
    </div>
    <div class="stack" style="gap:8px;">
      <label class="field-label">
        <span>Para (correo destino)</span>
        <input type="email" class="input" id="exp-mail-to" value="${esc(initTo)}" placeholder="contabilidad@empresa.cl" />
      </label>
      <label class="field-label">
        <span>CC (opcional)</span>
        <input type="text" class="input" id="exp-mail-cc" value="${esc(initCc)}" placeholder="supervisor@empresa.cl" />
      </label>
      <label class="field-label">
        <span>Asunto</span>
        <input type="text" class="input" id="exp-mail-subject" value="${esc(initSubj)}" />
      </label>
      <label class="field-label">
        <span>Mensaje</span>
        <textarea class="input" id="exp-mail-body" rows="4">${esc(initBody)}</textarea>
      </label>
      <button type="button" class="btn btn-primary btn-block" id="exp-mail-gmail">📧 Enviar con Gmail</button>
      <button type="button" class="btn btn-secondary btn-block" id="exp-mail-outlook">📨 Enviar con Outlook</button>
      <button type="button" class="btn btn-secondary btn-block" id="exp-mail-default">✉️ Otra app de correo</button>
      ${
        canWebShareFile
          ? `<button type="button" class="btn btn-secondary btn-block" id="exp-mail-share">📤 Compartir Excel${
              photoFiles.length > 0 ? ` + ${photoFiles.length} foto(s)` : ''
            } directamente</button>`
          : ''
      }
    </div>
    <div class="modal-footer" style="margin-top:10px;">
      <button type="button" class="btn btn-secondary" data-close-modal>Cerrar</button>
    </div>
  `);

  async function markSentAndExport(targetMode) {
    const to = modal.querySelector('#exp-mail-to').value.trim();
    const cc = modal.querySelector('#exp-mail-cc').value.trim();
    const subject = modal.querySelector('#exp-mail-subject').value.trim();
    const body = modal.querySelector('#exp-mail-body').value.trim();

    if (targetMode === 'share') {
      const shareRes = await downloadExpenseReportExcel(report, sigUrl, {
        preferShare: true,
        authorization: effectiveAuth,
        extraFiles: photoFiles,
      });
      if (!shareRes.shared && !shareRes.cancelled) {
        for (const pf of photoFiles) {
          triggerFileDownload(pf, pf.name);
        }
      }
    } else {
      await downloadExpenseReportExcel(report, sigUrl, {
        preferShare: false,
        authorization: effectiveAuth,
      });
      for (const pf of photoFiles) {
        triggerFileDownload(pf, pf.name);
      }
      const urls = buildMailComposerUrls({ to, cc, subject, body });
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
      showToast('Excel descargado y correo abierto');
      modal.close();
    } catch {
      modal.close();
    }
  }

  modal.querySelector('#exp-mail-gmail').addEventListener('click', () => markSentAndExport('gmail'));
  modal.querySelector('#exp-mail-outlook').addEventListener('click', () => markSentAndExport('outlook'));
  modal.querySelector('#exp-mail-default').addEventListener('click', () => markSentAndExport('mailto'));
  const shareBtn = modal.querySelector('#exp-mail-share');
  if (shareBtn) shareBtn.addEventListener('click', () => markSentAndExport('share'));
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
        showToast(`Foto #${stamped.itemNumber} numerada y descargada`);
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
        if (!id) return;
        if (!window.confirm('¿Eliminar esta rendición de gastos?')) return;
        try {
          await deleteExpenseReport(id);
          showToast('Rendición eliminada');
        } catch (err) {
          showToast(err?.message || 'No se pudo eliminar');
        }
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
        try {
          const saved = await persistDraftWithProfile(state, setState, cur, { silent: true });
          const sigUrl = saved.includeSignature ? state.userExpenseProfile?.signatureDataUrl || '' : '';
          const effectiveAuth = resolveEffectiveAuthorizationForReport(saved, state.expenseAuthorizations || []);
          await downloadExpenseReportExcel(saved, sigUrl, { authorization: effectiveAuth });
          showToast('Planilla Excel descargada');
        } catch (err) {
          showToast(err?.message || 'No se pudo generar el Excel');
        }
      } else if (action === 'send-email') {
        const cur = state.editingExpenseReport;
        if (!cur) return;
        try {
          const saved = await persistDraftWithProfile(state, setState, cur, { silent: true });
          openSendEmailModal(state, setState, saved);
        } catch (err) {
          showToast(err?.message || 'No se pudo preparar el correo');
        }
      }
    });
  });
}
