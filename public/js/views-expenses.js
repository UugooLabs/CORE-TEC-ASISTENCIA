import {
  EXPENSE_CATEGORIES,
  EXPENSE_DOCUMENT_TYPES,
  buildExpenseReportEmailBody,
  buildExpenseReportEmailSubject,
  computeExpenseReportTotals,
  currentTodayDateKey,
  formatClpCurrency,
  formatIsoDateToDashDdMmYyyy,
  normalizeExpenseReport,
  normalizeExpenseReportItem,
  resolveWorkerProfileForIdentity,
} from './models.js';
import {
  deleteExpenseReport,
  saveExpenseReport,
  saveUserExpenseProfile,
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

  if (!editing) {
    return `
      <div class="stack" style="gap:12px;">
        <div class="row-between" style="gap:8px;align-items:center;">
          <button type="button" class="btn btn-secondary btn-sm" data-exp-action="close-view">← Volver</button>
          <div style="font-size:18px;font-weight:800;flex:1;text-align:center;">Rendición de Gastos</div>
          ${
            isPlatinum
              ? `<button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-platinum-settings" title="Correo destino por defecto">⚙️</button>`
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

        <button type="button" class="btn btn-primary btn-block" data-exp-action="new-report">+ Nueva rendición de gastos</button>

        ${
          savedReports.length === 0
            ? `<div class="card" style="padding:22px;text-align:center;">
                <div style="font-size:32px;margin-bottom:6px;">🧾</div>
                <div style="font-weight:800;font-size:15px;">Aún no tienes rendiciones</div>
                <div class="muted" style="font-size:13px;margin-top:4px;">Crea una nueva rendición para llenar boletas y documentos, generar el Excel exacto con tu firma y enviarlo por Gmail u Outlook.</div>
              </div>`
            : `<div class="section-title">Mis rendiciones (${savedReports.length})</div>
               <div class="list-stack">
                 ${savedReports
                   .map((rep) => {
                     const totals = computeExpenseReportTotals(rep);
                     const isSent = rep.status === 'ENVIADA';
                     const title = rep.projectName || rep.workerName || 'Rendición sin proyecto';
                     const sub = [
                       formatIsoDateToDashDdMmYyyy(rep.submissionDate),
                       `${totals.itemCount} doc(s)`,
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

  return `
    <div class="stack" style="gap:12px;">
      <div class="row-between" style="gap:8px;align-items:center;">
        <button type="button" class="btn btn-secondary btn-sm" data-exp-action="back-to-list">← Lista</button>
        <div style="font-size:17px;font-weight:800;flex:1;text-align:center;">Planilla de Rendición</div>
        ${
          isPlatinum
            ? `<button type="button" class="btn btn-secondary btn-sm" data-exp-action="open-platinum-settings" title="Correo destino por defecto">⚙️</button>`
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
            <div class="muted" style="font-size:11px;">N° de documento se guarda en columna oculta D del Excel</div>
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
    // Render without baseline guide onto transparent PNG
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

function openExpenseItemModal(state, setState, existingItem = null) {
  const editing = state.editingExpenseReport;
  if (!editing) return;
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
      <label class="field-label">
        <span>N° de documento (opcional · columna oculta D en Excel)</span>
        <input type="text" class="input" id="exp-it-docnum" value="${esc(init.docNumber)}" maxlength="40" placeholder="Ej. 123456" />
      </label>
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
    const nextItem = normalizeExpenseReportItem({
      id: init.id,
      date: modal.querySelector('#exp-it-date').value,
      docType: modal.querySelector('#exp-it-doctype').value,
      docNumber: modal.querySelector('#exp-it-docnum').value,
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
  const modal = openModal(`
    <div class="modal-header">
      <div class="modal-title">⚙️ Correo destino por defecto</div>
      <button type="button" class="icon-btn" data-close-modal aria-label="Cerrar">✕</button>
    </div>
    <div class="muted" style="font-size:12px;margin-bottom:10px;">Exclusivo Administrativo Platinum. Todos los usuarios verán este correo precargado al enviar sus rendiciones.</div>
    <div class="stack" style="gap:10px;">
      <label class="field-label">
        <span>Correo receptor por defecto</span>
        <input type="email" class="input" id="exp-cfg-to" value="${esc(cur.defaultRecipientEmail || '')}" maxlength="160" placeholder="rendiciones@empresa.cl" />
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
        },
        activeProjectsOf(state)
      );
      showToast('Correo destino de rendiciones guardado');
      modal.close();
    } catch (err) {
      showToast(err?.message || 'No se pudo guardar la configuración');
    }
  });
}

async function persistDraftWithProfile(state, setState, report, { silent = false } = {}) {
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
  setState({ editingExpenseReport: updated });
  if (!silent) showToast('Rendición guardada');
  return updated;
}

function openSendEmailModal(state, setState, report) {
  const settings = state.workspaceExpenseSettings || {};
  const sigUrl = report.includeSignature ? state.userExpenseProfile?.signatureDataUrl || '' : '';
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
      <div style="font-weight:800;font-size:12px;">Archivo: ${esc(fileName)}</div>
      <div style="font-size:12px;">${totals.itemCount} doc(s) · ${esc(formatClpCurrency(totals.totalAmount))} · ${
        sigUrl ? 'Con firma' : 'Sin firma'
      }</div>
      <div style="font-size:11px;opacity:0.85;margin-top:3px;">Al elegir Gmail u Outlook se descargará automáticamente el Excel para que lo adjuntes en el correo.</div>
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
          ? `<button type="button" class="btn btn-secondary btn-block" id="exp-mail-share">📤 Compartir Excel directamente</button>`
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
      try {
        const bytes = buildExpenseReportWorkbookUint8Array(report, sigUrl);
        const file = new File([bytes], fileName, {
          type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        });
        if (navigator.canShare && navigator.canShare({ files: [file] })) {
          await navigator.share({ title: subject, text: body, files: [file] });
        } else {
          downloadExpenseReportExcel(report, sigUrl);
        }
      } catch {
        downloadExpenseReportExcel(report, sigUrl);
      }
    } else {
      downloadExpenseReportExcel(report, sigUrl);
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

  root.querySelectorAll('[data-exp-action]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const action = btn.dataset.expAction;
      if (action === 'close-view') {
        setState({ showExpenseReportsView: false, editingExpenseReport: null });
      } else if (action === 'back-to-list') {
        setState({ editingExpenseReport: null });
      } else if (action === 'new-report') {
        setState({ editingExpenseReport: makeFreshDraft(state) });
      } else if (action === 'open-report') {
        const id = btn.dataset.reportId;
        const found = (state.expenseReports || []).find((r) => r.id === id);
        if (found) {
          setState({ editingExpenseReport: normalizeExpenseReport(found, found.id) });
        }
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
          return showToast('Solo Administrativo Platinum puede configurar el correo destino');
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
          downloadExpenseReportExcel(saved, sigUrl);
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
