import {
  currentTimeHhMm,
  currentTodayDateKey,
  formatDisplayDate,
  hasValidAttendanceFicha,
  normalizeCodeCatalog,
  normalizeEmail,
  normalizeTimeHhMm,
  parseTimeToMinutes,
  recordBelongsToUser,
  resolveProfileDisplayName,
} from './models.js';
import {
  BITACORA_CODES,
  BITACORA_FAMILIES,
  BITACORA_HOUR_TYPES,
  BITACORA_TEMPLATES,
  bitacoraDocId,
  buildBitacoraTemplateSegments,
  codesForBitacoraFamily,
  computeBitacoraDayTotals,
  computeClassicAttendanceSyncSummary,
  findBitacoraCode,
  formatHoursCommaDecimal,
  formatMinutesToHhMm,
  nextContextualActionsFor,
  normalizeBitacoraSegment,
  segmentDurationMinutes,
  snapHhMmToQuarterHour,
  sortBitacoraSegments,
  stepQuarterHour,
} from './bitacora-models.js';
import { downloadBitacoraExcelWorkbook } from './bitacora-excel.js';
import {
  deleteDailyBitacora,
  saveDailyBitacoraAndSyncAttendance,
} from './repository.js';
import {
  esc,
  getCachedGpsCoordinates,
  openModal,
  openOverlayAlert,
  showToast,
} from './ui-helpers.js';

function shiftIsoDateKey(dateKey, deltaDays) {
  const [y, m, d] = String(dateKey || currentTodayDateKey()).split('-').map(Number);
  if (!y || !m || !d) return currentTodayDateKey();
  const dt = new Date(y, m - 1, d);
  dt.setDate(dt.getDate() + deltaDays);
  const yy = dt.getFullYear();
  const mm = String(dt.getMonth() + 1).padStart(2, '0');
  const dd = String(dt.getDate()).padStart(2, '0');
  return `${yy}-${mm}-${dd}`;
}

function formatShortHeadlineEs(dateKey) {
  const [y, m, d] = String(dateKey || currentTodayDateKey()).split('-').map(Number);
  if (!y || !m || !d) return formatDisplayDate(dateKey);
  const dt = new Date(y, m - 1, d);
  const days = ['Dom', 'Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb'];
  const months = ['Ene', 'Feb', 'Mar', 'Abr', 'May', 'Jun', 'Jul', 'Ago', 'Sep', 'Oct', 'Nov', 'Dic'];
  return `${days[dt.getDay()]} ${d} ${months[m - 1]} ${y}`;
}

function activeElapsedLabel(seg) {
  const startMins = parseTimeToMinutes(seg?.startTime || '');
  const nowMins = parseTimeToMinutes(currentTimeHhMm());
  if (startMins == null || nowMins == null) return 'En curso';
  const diff = Math.max(0, nowMins - startMins);
  const h = Math.floor(diff / 60);
  const m = diff % 60;
  return `${h}h ${String(m).padStart(2, '0')}m`;
}

function buildBitacoraMemberCandidates(state, activeProjects) {
  const selfEmail = normalizeEmail(state.userEmail);
  const selfProfile = (state.workerProfiles || []).find(
    (p) => normalizeEmail(p.email || p.id) === selfEmail
  );
  const selfMember = {
    email: selfEmail,
    displayName: resolveProfileDisplayName(selfEmail, state.userDisplayName, state.workerProfiles, activeProjects),
    userCode: String(selfProfile?.userCode || '').trim(),
  };
  const fromFichas = (state.workerProfiles || [])
    .filter((p) => hasValidAttendanceFicha(p))
    .map((p) => {
      const em = normalizeEmail(p.email || p.id);
      return {
        email: em,
        displayName: String(p.displayName || '').trim() || em.split('@')[0],
        userCode: String(p.userCode || '').trim(),
      };
    });
  const map = new Map();
  [selfMember, ...fromFichas].forEach((m) => {
    if (m.email && !map.has(m.email)) map.set(m.email, m);
  });
  return [...map.values()];
}

function resolveBitacoraViewContext(state) {
  const activeProjects = (state.projects || []).filter((p) => !p.deleted);
  const selectedDateKey = state.attAdvancedDateKey || currentTodayDateKey();
  const candidates = buildBitacoraMemberCandidates(state, activeProjects);
  const activeEmail = normalizeEmail(state.attAdvancedSelectedEmail) || normalizeEmail(state.userEmail);
  const activeMember = candidates.find((m) => m.email === activeEmail) || candidates[0] || {
    email: normalizeEmail(state.userEmail),
    displayName: state.userDisplayName || normalizeEmail(state.userEmail),
    userCode: '',
  };
  const selectedProjId = state.attAdvancedProjectId || state.selectedAttendanceProjectId || '';
  const contextProject = activeProjects.find((p) => p.id === selectedProjId) || activeProjects[0] || null;
  const defaultWtg = String(state.attAdvancedWtg || '').trim() || 'WTG 01';
  const defaultOt = String(state.attAdvancedOt || '').trim() || 'OT-001';

  const bitacoras = state.attendanceBitacoras || [];
  const currentBitacora = bitacoras.find(
    (b) => b.dateKey === selectedDateKey && normalizeEmail(b.userEmail) === activeMember.email
  ) || null;
  const segments = sortBitacoraSegments(currentBitacora?.entries || []);
  const totals = computeBitacoraDayTotals(segments);
  const classicSync = computeClassicAttendanceSyncSummary(segments, contextProject?.id || '');
  const existingClassic = (state.allAttendance || []).find(
    (r) =>
      r.dateKey === selectedDateKey &&
      !String(r.id || '').startsWith('auto_') &&
      recordBelongsToUser(r, '', activeMember.email, activeMember.userCode, state.workerProfiles)
  ) || null;

  return {
    activeProjects,
    selectedDateKey,
    candidates,
    activeMember,
    contextProject,
    defaultWtg,
    defaultOt,
    bitacoras,
    currentBitacora,
    segments,
    totals,
    classicSync,
    existingClassic,
    rawState: state,
  };
}

async function compressBitacoraBackupImage(file) {
  if (!file) throw new Error('Selecciona una imagen');
  const dataUrl = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error('No se pudo leer la imagen'));
    reader.readAsDataURL(file);
  });

  const img = await new Promise((resolve, reject) => {
    const el = new Image();
    el.onload = () => resolve(el);
    el.onerror = () => reject(new Error('Formato de imagen no compatible'));
    el.src = dataUrl;
  });

  const maxSide = 720;
  const scale = Math.min(1, maxSide / Math.max(img.naturalWidth || 1, img.naturalHeight || 1));
  const w = Math.max(120, Math.round((img.naturalWidth || 720) * scale));
  const h = Math.max(120, Math.round((img.naturalHeight || 540) * scale));
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  ctx.drawImage(img, 0, 0, w, h);

  for (const q of [0.76, 0.58, 0.42, 0.3]) {
    const candidate = canvas.toDataURL('image/jpeg', q);
    if (candidate.length <= 165000) return candidate;
  }
  const smallCanvas = document.createElement('canvas');
  smallCanvas.width = Math.round(w * 0.65);
  smallCanvas.height = Math.round(h * 0.65);
  smallCanvas.getContext('2d').drawImage(canvas, 0, 0, smallCanvas.width, smallCanvas.height);
  return smallCanvas.toDataURL('image/jpeg', 0.5).slice(0, 175000);
}

async function persistSegmentsWithContext(ctx, nextSegments, feedbackLabel = '', setState = null, state = null) {
  const effectiveState = state || ctx.rawState || null;
  const gps = getCachedGpsCoordinates();
  const res = await saveDailyBitacoraAndSyncAttendance({
    member: ctx.activeMember,
    dateKey: ctx.selectedDateKey,
    displayDate: formatDisplayDate(ctx.selectedDateKey),
    monthKey: ctx.selectedDateKey.slice(0, 7),
    segments: nextSegments,
    projects: ctx.activeProjects,
    fallbackProject: ctx.contextProject,
    existingRecordsForDate: ctx.existingClassic ? [ctx.existingClassic] : [],
    knownWorkerProfiles: effectiveState?.workerProfiles || [],
    codeCatalog: effectiveState?.workspaceCodeCatalog ? normalizeCodeCatalog(effectiveState.workspaceCodeCatalog) : null,
    latitude: gps?.latitude ?? null,
    longitude: gps?.longitude ?? null,
  });
  const suffix = res.syncSummary?.entryTime
    ? `Sync clásico: ${res.syncSummary.entryTime} → ${res.syncSummary.exitTime || 'En curso'}`
    : 'Bitácora guardada';
  showToast(feedbackLabel ? `${feedbackLabel} · ${suffix}` : suffix);
  if (setState) setState({});
  return res;
}

function openBitacoraFamilyCodesModal({ familyKey, ctx, onPickCode }) {
  const fam = BITACORA_FAMILIES[familyKey];
  const codes = codesForBitacoraFamily(familyKey);
  openModal(
    `${fam?.prefix || ''} · ${fam?.label || 'Códigos'}`,
    `
      <div class="list-stack" style="padding:14px 16px calc(22px + var(--safe-bottom));">
        <div class="muted" style="font-size:12px;">Selecciona el código exacto del manual CT-MAN-002:</div>
        ${codes
          .map(
            (spec) => `
              <button type="button" class="bitacora-code-pick-btn" data-pick-code="${esc(spec.code)}">
                <span class="bitacora-code-pill" style="background:${esc(spec.color)};">${esc(spec.code)}</span>
                <span style="min-width:0;flex:1;text-align:left;">
                  <div style="font-weight:800;font-size:13.5px;color:var(--text);">${esc(spec.label)}</div>
                  <div class="muted" style="font-size:11.5px;">${esc(spec.hint)}</div>
                </span>
                <span style="font-weight:800;color:var(--primary);">›</span>
              </button>
            `
          )
          .join('')}
      </div>
    `,
    (body, close) => {
      body.querySelectorAll('[data-pick-code]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const picked = findBitacoraCode(btn.dataset.pickCode);
          close();
          onPickCode(picked);
        });
      });
    }
  );
}

function openBitacoraSegmentEditorModal({
  ctx,
  initialSegment,
  isNew = true,
  state,
  setState,
}) {
  let draft = normalizeBitacoraSegment(initialSegment);
  const spec = findBitacoraCode(draft.activityCode);
  const lockedNoHe = ctx.totals.isBodegaNoHeLocked || draft.templateLockedNoHe;

  const isDeviationAvailable = draft.activityCode === '1100';
  const showWtgOt = !draft.activityCode.startsWith('2') && !draft.activityCode.startsWith('3');

  openModal(
    isNew ? `Nuevo tramo · ${spec.code}` : `Editar tramo · ${spec.code}`,
    `
      <div class="list-stack" style="padding:14px 16px calc(24px + var(--safe-bottom));overflow-y:auto;">
        <div class="card-subtle" style="border-left:4px solid ${esc(spec.color)};">
          <div style="font-weight:800;font-size:13.5px;">${esc(spec.code)} · ${esc(spec.label)}</div>
          <div class="muted" style="font-size:11.5px;margin-top:2px;">${esc(spec.hint)}</div>
        </div>

        <label class="field-label">
          <span>Proyecto / Centro de costo</span>
          <select class="input" id="bited-project">
            <option value="">(Sin proyecto / Bodega Central)</option>
            ${ctx.activeProjects
              .map(
                (p) => `<option value="${esc(p.id)}" ${p.id === draft.projectId ? 'selected' : ''}>${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}</option>`
              )
              .join('')}
          </select>
        </label>

        ${
          showWtgOt
            ? `<div class="grid-2">
                <label class="field-label">
                  <span>WTG</span>
                  <input class="input" id="bited-wtg" value="${esc(draft.wtg)}" placeholder="WTG 23" />
                </label>
                <label class="field-label">
                  <span>OT Cliente</span>
                  <input class="input" id="bited-ot" value="${esc(draft.ot)}" placeholder="51662196" />
                </label>
              </div>`
            : `<label class="field-label">
                <span>Centro de costo (sin WTG ni OT)</span>
                <input class="input" id="bited-cc" value="${esc(draft.costCenter || draft.projectName)}" placeholder="CT-GES-002 / Bodega Central" />
              </label>`
        }

        <div class="grid-2">
          <div class="card-subtle">
            <div style="font-size:11px;font-weight:800;color:var(--text-muted);margin-bottom:6px;">INICIO (0,25h)</div>
            <div style="display:flex;align-items:center;gap:6px;">
              <button type="button" class="btn btn-secondary btn-sm" id="bited-start-minus">-15m</button>
              <input class="input" id="bited-start" value="${esc(draft.startTime)}" style="text-align:center;font-weight:800;" />
              <button type="button" class="btn btn-secondary btn-sm" id="bited-start-plus">+15m</button>
            </div>
          </div>
          <div class="card-subtle">
            <div style="font-size:11px;font-weight:800;color:var(--text-muted);margin-bottom:6px;">TÉRMINO (0,25h)</div>
            <div style="display:flex;align-items:center;gap:6px;">
              <button type="button" class="btn btn-secondary btn-sm" id="bited-end-minus">-15m</button>
              <input class="input" id="bited-end" value="${esc(draft.endTime)}" placeholder="En curso" style="text-align:center;font-weight:800;" />
              <button type="button" class="btn btn-secondary btn-sm" id="bited-end-plus">+15m</button>
            </div>
          </div>
        </div>

        <label class="exp-toggle-card">
          <input type="checkbox" id="bited-active" ${draft.isActive ? 'checked' : ''} />
          <span>Tramo activo en curso (sin hora de término)</span>
        </label>

        ${
          isDeviationAvailable
            ? `<div>
                <div style="font-size:12px;font-weight:800;margin-bottom:6px;">Desviación dentro de WTG (máx. 2,00 h)</div>
                <div class="chips-row">
                  <button type="button" class="chip ${!draft.deviationCode ? 'selected' : ''}" data-bited-dev="">Sin desviación</button>
                  <button type="button" class="chip ${draft.deviationCode === '0020' ? 'selected' : ''}" data-bited-dev="0020">0020 · Grúa / Permiso</button>
                  <button type="button" class="chip ${draft.deviationCode === '0030' ? 'selected' : ''}" data-bited-dev="0030">0030 · Clima adverso</button>
                </div>
              </div>`
            : ''
        }

        ${
          draft.activityCode !== '4100' && !draft.activityCode.startsWith('3')
            ? `<div>
                <div style="font-size:12px;font-weight:800;margin-bottom:6px;">Tipo de hora ${lockedNoHe ? '(HE y Stand by bloqueados en Bodega)' : ''}</div>
                <div class="chips-row">
                  ${Object.values(BITACORA_HOUR_TYPES)
                    .filter((ht) => ht.id !== 'Almuerzo')
                    .map((ht) => {
                      const disabled = lockedNoHe && (ht.id === 'HE50' || ht.id === 'HE100' || ht.id === 'StandBy');
                      return `<button type="button" class="chip ${draft.hourType === ht.id ? 'selected' : ''}" data-bited-ht="${esc(ht.id)}" ${disabled ? 'disabled style="opacity:0.45;"' : ''}>${esc(ht.id)}</button>`;
                    })
                    .join('')}
                </div>
              </div>`
            : ''
        }

        <label class="field-label">
          <span>Descripción breve</span>
          <input class="input" id="bited-desc" value="${esc(draft.description)}" placeholder="Qué se realizó en pocas palabras" />
        </label>

        <div id="bited-auth-box" class="card-subtle" style="display:none;border-color:rgba(217,119,6,0.5);">
          <div style="font-size:12px;font-weight:800;color:#d97706;margin-bottom:6px;">Autorización / Respaldo requerido (HE / Stand by / Ausencia)</div>
          <label class="field-label" style="margin-bottom:8px;">
            <span>Supervisor que autoriza (HE50 / HE100)</span>
            <input class="input" id="bited-sup" value="${esc(draft.supervisorAuthName)}" placeholder="Nombre supervisor" />
          </label>
          <label class="field-label" style="margin-bottom:8px;">
            <span>Nota respaldo escrito / correo cliente / certificado</span>
            <input class="input" id="bited-note" value="${esc(draft.backupNote)}" placeholder="Ej: Correo cliente 10:15 orden espera" />
          </label>
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
            <label class="exp-photo-trigger-btn" style="flex:1;">
              📷 Adjuntar respaldo
              <input type="file" accept="image/*" class="exp-sr-file-input" id="bited-photo-input" />
            </label>
            <button type="button" class="btn btn-secondary btn-sm" id="bited-photo-clear" ${draft.backupPhotoDataUrl ? '' : 'style="display:none;"'}>Quitar foto</button>
          </div>
          <div id="bited-photo-preview-wrap" style="margin-top:8px;">
            ${
              draft.backupPhotoDataUrl
                ? `<img src="${esc(draft.backupPhotoDataUrl)}" alt="Respaldo" style="width:100%;max-height:140px;object-fit:cover;border-radius:10px;" />`
                : ''
            }
          </div>
        </div>

        <div class="modal-actions-2" style="margin-top:6px;">
          <button type="button" class="btn btn-secondary" id="bited-cancel">Cancelar</button>
          <button type="button" class="btn btn-primary" id="bited-save">Guardar tramo</button>
        </div>
      </div>
    `,
    (body, close) => {
      const startEl = body.querySelector('#bited-start');
      const endEl = body.querySelector('#bited-end');
      const activeEl = body.querySelector('#bited-active');
      const authBox = body.querySelector('#bited-auth-box');

      const refreshAuthVisibility = () => {
        const needsAuth =
          draft.activityCode === '4200' ||
          draft.activityCode.startsWith('3') ||
          draft.hourType === 'HE50' ||
          draft.hourType === 'HE100' ||
          ctx.totals.isOverStandard8h;
        authBox.style.display = needsAuth ? 'block' : 'none';
      };
      refreshAuthVisibility();

      body.querySelector('#bited-start-minus')?.addEventListener('click', () => {
        startEl.value = stepQuarterHour(startEl.value, -1);
      });
      body.querySelector('#bited-start-plus')?.addEventListener('click', () => {
        startEl.value = stepQuarterHour(startEl.value, 1);
      });
      body.querySelector('#bited-end-minus')?.addEventListener('click', () => {
        activeEl.checked = false;
        endEl.value = stepQuarterHour(endEl.value || startEl.value, -1);
      });
      body.querySelector('#bited-end-plus')?.addEventListener('click', () => {
        activeEl.checked = false;
        endEl.value = stepQuarterHour(endEl.value || startEl.value, 1);
      });

      activeEl?.addEventListener('change', () => {
        if (activeEl.checked) endEl.value = '';
        else if (!endEl.value.trim()) endEl.value = snapHhMmToQuarterHour(currentTimeHhMm());
      });

      body.querySelectorAll('[data-bited-dev]').forEach((chip) => {
        chip.addEventListener('click', () => {
          draft.deviationCode = chip.dataset.bitedDev || '';
          body.querySelectorAll('[data-bited-dev]').forEach((c) => c.classList.toggle('selected', c === chip));
        });
      });

      body.querySelectorAll('[data-bited-ht]').forEach((chip) => {
        chip.addEventListener('click', () => {
          if (chip.disabled) return;
          draft.hourType = chip.dataset.bitedHt || 'Normal';
          body.querySelectorAll('[data-bited-ht]').forEach((c) => c.classList.toggle('selected', c === chip));
          refreshAuthVisibility();
        });
      });

      body.querySelector('#bited-photo-input')?.addEventListener('change', async (e) => {
        const file = e.target.files?.[0];
        if (!file) return;
        try {
          draft.backupPhotoDataUrl = await compressBitacoraBackupImage(file);
          body.querySelector('#bited-photo-preview-wrap').innerHTML =
            `<img src="${esc(draft.backupPhotoDataUrl)}" alt="Respaldo" style="width:100%;max-height:140px;object-fit:cover;border-radius:10px;" />`;
          body.querySelector('#bited-photo-clear').style.display = '';
        } catch (err) {
          showToast(err?.message || 'Error al procesar imagen');
        }
      });

      body.querySelector('#bited-photo-clear')?.addEventListener('click', () => {
        draft.backupPhotoDataUrl = '';
        body.querySelector('#bited-photo-preview-wrap').innerHTML = '';
        body.querySelector('#bited-photo-clear').style.display = 'none';
      });

      body.querySelector('#bited-cancel')?.addEventListener('click', close);
      body.querySelector('#bited-save')?.addEventListener('click', async () => {
        const projId = body.querySelector('#bited-project')?.value || '';
        const proj = ctx.activeProjects.find((p) => p.id === projId) || null;
        const startTime = snapHhMmToQuarterHour(startEl.value);
        const isActive = !!activeEl?.checked;
        const endTime = isActive ? '' : snapHhMmToQuarterHour(endEl.value);
        const desc = (body.querySelector('#bited-desc')?.value || '').trim() || spec.label;
        const supName = (body.querySelector('#bited-sup')?.value || '').trim();
        const backupNote = (body.querySelector('#bited-note')?.value || '').trim();
        const wtgVal = body.querySelector('#bited-wtg')?.value?.trim() || '';
        const otVal = body.querySelector('#bited-ot')?.value?.trim() || '';
        const ccVal = body.querySelector('#bited-cc')?.value?.trim() || proj?.name || '';

        if (!startTime) return showToast('Ingresa hora de inicio válida (HH:mm)');
        if (!isActive && (!endTime || (parseTimeToMinutes(endTime) ?? 0) <= (parseTimeToMinutes(startTime) ?? 0))) {
          return showToast('La hora de término debe ser mayor a la de inicio');
        }
        if (spec.requiresClientBackup && !backupNote && !draft.backupPhotoDataUrl) {
          return showToast('4200 Stand by exige nota de respaldo del cliente o foto');
        }
        if ((draft.hourType === 'HE50' || draft.hourType === 'HE100') && !supName) {
          return showToast('Ingresa el supervisor que autoriza las horas extra');
        }

        const savedSeg = normalizeBitacoraSegment({
          ...draft,
          projectId: proj?.id || '',
          projectName: proj?.name || draft.projectName,
          costCenter: showWtgOt ? (proj?.code || proj?.name || '') : ccVal,
          wtg: showWtgOt ? wtgVal : '',
          ot: showWtgOt ? otVal : '',
          startTime,
          endTime,
          isActive,
          description: desc,
          supervisorAuthName: supName,
          backupNote,
        });

        let nextList;
        if (savedSeg.activityCode.startsWith('3')) {
          nextList = [savedSeg];
        } else {
          const cleanPrev = ctx.segments
            .filter((s) => !s.activityCode.startsWith('3') && s.id !== savedSeg.id)
            .map((s) => {
              if (s.isActive && !isNew) return s;
              if (s.isActive) {
                return { ...s, isActive: false, endTime: s.endTime || startTime };
              }
              return s;
            });
          nextList = [...cleanPrev, savedSeg];
        }

        const saveBtn = body.querySelector('#bited-save');
        saveBtn.disabled = true;
        try {
          await persistSegmentsWithContext(ctx, nextList, `Tramo ${savedSeg.activityCode} guardado`, setState, state);
          close();
        } catch (err) {
          saveBtn.disabled = false;
          showToast(err?.message || 'No se pudo guardar el tramo');
        }
      });
    }
  );
}

function openBitacoraExitModal({ ctx, state, setState }) {
  const defaultExit = snapHhMmToQuarterHour(currentTimeHhMm());
  openModal(
    `Marcar Salida · ${ctx.activeMember.displayName}`,
    `
      <div class="list-stack" style="padding:14px 16px calc(24px + var(--safe-bottom));">
        <div class="muted" style="font-size:12.5px;line-height:1.4;">
          Se cerrará tu tramo activo a la hora indicada y se sincronizará tu Salida automáticamente en Asistencia Clásica y Hoja Ingreso.
        </div>

        <div class="card-subtle">
          <div style="font-size:11px;font-weight:800;color:var(--text-muted);margin-bottom:6px;">HORA DE SALIDA (0,25 h)</div>
          <div style="display:flex;align-items:center;gap:8px;">
            <button type="button" class="btn btn-secondary btn-sm" id="bitexit-minus">-15m</button>
            <input class="input" id="bitexit-time" value="${esc(defaultExit)}" style="text-align:center;font-weight:900;font-size:16px;" />
            <button type="button" class="btn btn-secondary btn-sm" id="bitexit-plus">+15m</button>
          </div>
        </div>

        <label class="exp-toggle-card">
          <input type="checkbox" id="bitexit-ret-demob" />
          <span>Agregar tramos de cierre (1010 Traslado + 1900 Desmovilización)</span>
        </label>

        <div class="modal-actions-2" style="margin-top:6px;">
          <button type="button" class="btn btn-secondary" id="bitexit-cancel">Cancelar</button>
          <button type="button" class="btn" id="bitexit-confirm" style="background:#dc2626;color:#ffffff;font-weight:800;">Confirmar Salida</button>
        </div>
      </div>
    `,
    (body, close) => {
      const timeEl = body.querySelector('#bitexit-time');
      const retEl = body.querySelector('#bitexit-ret-demob');
      body.querySelector('#bitexit-minus')?.addEventListener('click', () => {
        timeEl.value = stepQuarterHour(timeEl.value || defaultExit, -1);
      });
      body.querySelector('#bitexit-plus')?.addEventListener('click', () => {
        timeEl.value = stepQuarterHour(timeEl.value || defaultExit, 1);
      });
      body.querySelector('#bitexit-cancel')?.addEventListener('click', close);
      body.querySelector('#bitexit-confirm')?.addEventListener('click', async () => {
        const confirmBtn = body.querySelector('#bitexit-confirm');
        confirmBtn.disabled = true;
        try {
          const cleanExit = snapHhMmToQuarterHour(normalizeTimeHhMm(timeEl.value) || defaultExit) || defaultExit;
          const exitMin = parseTimeToMinutes(cleanExit) ?? 0;
          let nextSegs;
          if (ctx.segments.length === 0) {
            const rawClassicStart = ctx.existingClassic?.entryTime || stepQuarterHour(cleanExit, -4);
            const seedStart = snapHhMmToQuarterHour(rawClassicStart);
            const startMin = parseTimeToMinutes(seedStart) ?? exitMin;
            nextSegs = [
              normalizeBitacoraSegment({
                id: `seg_close_${Date.now()}`,
                activityCode: '1100',
                hourType: 'Normal',
                projectId: ctx.contextProject?.id || '',
                projectName: ctx.contextProject?.name || '',
                costCenter: ctx.contextProject?.code || ctx.contextProject?.name || '',
                wtg: ctx.defaultWtg,
                ot: ctx.defaultOt,
                startTime: seedStart,
                endTime: exitMin >= startMin ? cleanExit : seedStart,
                isActive: false,
                description: 'Jornada completada',
              }),
            ];
          } else if (retEl?.checked) {
            const retStart = stepQuarterHour(cleanExit, -4);
            const demobStart = stepQuarterHour(cleanExit, -2);
            const retStartMin = parseTimeToMinutes(retStart) ?? 0;
            const closedPrev = ctx.segments.map((seg) => {
              if (seg.isActive || !seg.endTime) {
                const segStartMin = parseTimeToMinutes(seg.startTime) ?? 0;
                const endTarget = retStartMin >= segStartMin ? retStart : seg.startTime;
                return { ...seg, isActive: false, endTime: endTarget };
              }
              return seg;
            });
            const last = closedPrev[closedPrev.length - 1];
            nextSegs = [
              ...closedPrev,
              normalizeBitacoraSegment({
                id: `seg_ret_${Date.now()}`,
                activityCode: '1010',
                hourType: 'Normal',
                projectId: ctx.contextProject?.id || '',
                projectName: ctx.contextProject?.name || '',
                wtg: last?.wtg || ctx.defaultWtg,
                ot: last?.ot || ctx.defaultOt,
                startTime: retStart,
                endTime: demobStart,
                isActive: false,
                description: 'Traslado de regreso',
              }),
              normalizeBitacoraSegment({
                id: `seg_end_${Date.now() + 1}`,
                activityCode: '1900',
                hourType: 'Normal',
                projectId: ctx.contextProject?.id || '',
                projectName: ctx.contextProject?.name || '',
                wtg: last?.wtg || ctx.defaultWtg,
                ot: last?.ot || ctx.defaultOt,
                startTime: demobStart,
                endTime: cleanExit,
                isActive: false,
                description: 'Desmovilización y cierre',
              }),
            ];
          } else {
            nextSegs = ctx.segments.map((seg, idx) => {
              if (seg.isActive || !seg.endTime || idx === ctx.segments.length - 1) {
                const segStartMin = parseTimeToMinutes(seg.startTime) ?? 0;
                return {
                  ...seg,
                  isActive: false,
                  endTime: exitMin >= segStartMin ? cleanExit : seg.startTime,
                };
              }
              return seg;
            });
          }
          await persistSegmentsWithContext(ctx, nextSegs, `Salida marcada ${cleanExit}`, setState, state);
          close();
        } catch (err) {
          confirmBtn.disabled = false;
          showToast(err?.message || 'No se pudo marcar la salida');
        }
      });
    }
  );
}

function openBitacoraQuickTemplateModal({ ctx, setState }) {
  let selectedId = 'STANDARD_1_WTG';
  openModal(
    'Cargar Jornada Tipo (Propuesta C)',
    `
      <div class="list-stack" style="padding:14px 16px calc(24px + var(--safe-bottom));overflow-y:auto;">
        <div class="muted" style="font-size:12px;">Pre-arma los bloques completos en múltiplos de 0,25 h y sincroniza Entrada, Almuerzo y Salida en un toque.</div>
        <div class="list-stack" id="bittpl-options">
          ${BITACORA_TEMPLATES.map(
            (t) => `
              <button type="button" class="bitacora-tpl-card ${t.id === selectedId ? 'selected' : ''}" data-tpl-id="${esc(t.id)}">
                <div style="font-weight:800;font-size:13.5px;">${esc(t.title)}</div>
                <div class="muted" style="font-size:11.5px;margin-top:2px;">${esc(t.subtitle)}</div>
                <div style="font-size:11px;font-weight:700;color:var(--primary);margin-top:4px;">${esc(t.codesPreview)}</div>
              </button>
            `
          ).join('')}
        </div>

        <div class="grid-2">
          <label class="field-label">
            <span>WTG 1 (Principal)</span>
            <input class="input" id="bittpl-wtg1" value="${esc(ctx.defaultWtg)}" />
          </label>
          <label class="field-label">
            <span>OT A</span>
            <input class="input" id="bittpl-ot1" value="${esc(ctx.defaultOt)}" />
          </label>
        </div>

        <div class="grid-2" id="bittpl-wtg2-wrap" style="display:none;">
          <label class="field-label">
            <span>WTG 2 (Tarde)</span>
            <input class="input" id="bittpl-wtg2" value="WTG 02" />
          </label>
          <label class="field-label">
            <span>OT B</span>
            <input class="input" id="bittpl-ot2" value="OT-002" />
          </label>
        </div>

        <label class="field-label">
          <span>Descripción de reparación</span>
          <input class="input" id="bittpl-desc" value="Reparación pala en turbina" />
        </label>

        <div class="modal-actions-2">
          <button type="button" class="btn btn-secondary" id="bittpl-cancel">Cancelar</button>
          <button type="button" class="btn btn-primary" id="bittpl-apply">Aplicar jornada</button>
        </div>
      </div>
    `,
    (body, close) => {
      const wtg2Wrap = body.querySelector('#bittpl-wtg2-wrap');
      body.querySelectorAll('[data-tpl-id]').forEach((btn) => {
        btn.addEventListener('click', () => {
          selectedId = btn.dataset.tplId;
          body.querySelectorAll('[data-tpl-id]').forEach((b) => b.classList.toggle('selected', b === btn));
          wtg2Wrap.style.display = selectedId === 'TWO_WTG_CHANGE' ? 'grid' : 'none';
        });
      });

      body.querySelector('#bittpl-cancel')?.addEventListener('click', close);
      body.querySelector('#bittpl-apply')?.addEventListener('click', async () => {
        const applyBtn = body.querySelector('#bittpl-apply');
        applyBtn.disabled = true;
        try {
          const nextSegs = buildBitacoraTemplateSegments({
            templateId: selectedId,
            projectId: ctx.contextProject?.id || '',
            projectName: ctx.contextProject?.name || 'Bodega Central',
            wtg1: body.querySelector('#bittpl-wtg1')?.value || ctx.defaultWtg,
            ot1: body.querySelector('#bittpl-ot1')?.value || ctx.defaultOt,
            wtg2: body.querySelector('#bittpl-wtg2')?.value || 'WTG 02',
            ot2: body.querySelector('#bittpl-ot2')?.value || 'OT-002',
            repairDescription: body.querySelector('#bittpl-desc')?.value || 'Reparación pala',
          });
          setState({
            attAdvancedWtg: body.querySelector('#bittpl-wtg1')?.value?.trim() || ctx.defaultWtg,
            attAdvancedOt: body.querySelector('#bittpl-ot1')?.value?.trim() || ctx.defaultOt,
          });
          await persistSegmentsWithContext(ctx, nextSegs, 'Plantilla aplicada', setState);
          close();
        } catch (err) {
          applyBtn.disabled = false;
          showToast(err?.message || 'Error al aplicar plantilla');
        }
      });
    }
  );
}

async function executeContextualBitacoraTransition({ action, ctx, state, setState }) {
  const nowSnapped = snapHhMmToQuarterHour(currentTimeHhMm());
  const closedPrev = ctx.segments
    .filter((s) => !s.activityCode.startsWith('3'))
    .map((s) => (s.isActive ? { ...s, isActive: false, endTime: nowSnapped } : s));

  const lastSeg = closedPrev[closedPrev.length - 1];
  const lastEnd = lastSeg?.endTime || nowSnapped;
  const spec = findBitacoraCode(action.code);

  if (action.closesDay) {
    const hasOpenShift = ctx.segments.some((s) => s.isActive);
    if (hasOpenShift) {
      const next = [...closedPrev];
      if (action.includesReturnTransfer) {
        const retStart = lastEnd;
        const retEnd = stepQuarterHour(retStart, 2);
        next.push(
          normalizeBitacoraSegment({
            id: `seg_${Date.now()}_1010`,
            activityCode: '1010',
            projectId: ctx.contextProject?.id || '',
            projectName: ctx.contextProject?.name || '',
            wtg: lastSeg?.wtg || ctx.defaultWtg,
            ot: lastSeg?.ot || ctx.defaultOt,
            startTime: retStart,
            endTime: retEnd,
            description: 'Regreso desde WTG',
          })
        );
        next.push(
          normalizeBitacoraSegment({
            id: `seg_${Date.now()}_1900`,
            activityCode: '1900',
            projectId: ctx.contextProject?.id || '',
            projectName: ctx.contextProject?.name || '',
            wtg: lastSeg?.wtg || ctx.defaultWtg,
            ot: lastSeg?.ot || ctx.defaultOt,
            startTime: retEnd,
            endTime: stepQuarterHour(retEnd, 2),
            description: 'Desmovilización y registro',
          })
        );
      }
      await persistSegmentsWithContext(ctx, next, 'Jornada cerrada', setState);
      return;
    }
  }

  if (action.code === '4200' || action.deviationCode) {
    const draft = normalizeBitacoraSegment({
      id: `seg_${Date.now()}_${action.code}`,
      activityCode: action.code,
      deviationCode: action.deviationCode || '',
      hourType: spec.defaultHourType || 'Normal',
      projectId: ctx.contextProject?.id || '',
      projectName: ctx.contextProject?.name || '',
      costCenter: ctx.contextProject?.code || ctx.contextProject?.name || '',
      wtg: lastSeg?.wtg || ctx.defaultWtg,
      ot: lastSeg?.ot || ctx.defaultOt,
      startTime: lastEnd,
      endTime: '',
      isActive: true,
      description: spec.label,
    });
    openBitacoraSegmentEditorModal({ ctx, initialSegment: draft, isNew: true, state, setState });
    return;
  }

  const nextStart = lastEnd;
  const isInstantClosed = action.code === '1900';
  const newSeg = normalizeBitacoraSegment({
    id: `seg_${Date.now()}_${action.code}`,
    activityCode: action.code,
    deviationCode: action.deviationCode || '',
    hourType: spec.defaultHourType || 'Normal',
    projectId: ctx.contextProject?.id || '',
    projectName: ctx.contextProject?.name || '',
    costCenter: ctx.contextProject?.code || ctx.contextProject?.name || '',
    wtg: action.code.startsWith('2') ? '' : (lastSeg?.wtg || ctx.defaultWtg),
    ot: action.code.startsWith('2') ? '' : (lastSeg?.ot || ctx.defaultOt),
    startTime: nextStart,
    endTime: isInstantClosed ? stepQuarterHour(nextStart, 2) : '',
    isActive: !isInstantClosed,
    description: spec.label,
    templateLockedNoHe: ctx.totals.isBodegaNoHeLocked,
  });

  await persistSegmentsWithContext(ctx, [...closedPrev, newSeg], `${spec.code} · ${spec.label}`, setState);
}

export function renderBitacoraAdvancedView(state, { todayClockHtml = '' } = {}) {
  const ctx = resolveBitacoraViewContext(state);
  const todayKey = currentTodayDateKey();
  const { segments, totals, classicSync, existingClassic } = ctx;
  const closedSegs = segments.filter((s) => !s.isActive);
  const activeSeg = segments.find((s) => s.isActive) || null;
  const inspectedSeg = segments.find((s) => s.id === state.attAdvancedInspectedSegmentId) || null;
  const contextualActions = nextContextualActionsFor(segments);
  const monthKey = ctx.selectedDateKey.slice(0, 7);

  const hasOpenClassicEntry = !!(
    existingClassic &&
    String(existingClassic.entryTime || '').trim() &&
    !String(existingClassic.exitTime || '').trim()
  );
  const hasStartedShift = segments.length > 0 || hasOpenClassicEntry;
  const isShiftOpen =
    segments.some((s) => s.isActive) ||
    (segments.length > 0 && !totals.isFullDayAbsence && !classicSync.exitTime) ||
    (segments.length === 0 && hasOpenClassicEntry);

  // Proportional ruler window 08:00..17:00+ (9h min, expands if later)
  const timelineStartMin = 8 * 60;
  const maxSegEndMin = segments.reduce((acc, s) => {
    const e = parseTimeToMinutes(s.endTime) ?? (parseTimeToMinutes(s.startTime) ?? 8 * 60) + 60;
    return Math.max(acc, e);
  }, 17 * 60);
  const timelineSpanMin = Math.max(9 * 60, maxSegEndMin - timelineStartMin);

  return `
    <div class="list-stack" id="bitacora-advanced-root">
      <!-- Trial + Classic Sync Top Banner -->
      <div class="bitacora-trial-banner">
        <div style="min-width:0;flex:1;">
          <div style="font-weight:900;font-size:13.5px;">Modo Avanzado · Bitácora CT-MAN-002 (Prueba Platinum)</div>
          <div style="font-size:11.5px;opacity:0.92;margin-top:2px;">
            ${
              classicSync.entryTime
                ? `Sincronizado a Asistencia Clásica: Ingreso ${esc(classicSync.entryTime)}${classicSync.lunchTime ? ` · Colación ${esc(classicSync.lunchTime)}` : ''}${classicSync.exitTime ? ` · Salida ${esc(classicSync.exitTime)}` : ' · En curso'}`
                : totals.isFullDayAbsence
                ? `Ausencia registrada (${esc(totals.absenceCode)}) · Sincronizada a Asistencia Clásica`
                : 'Marca o edita tramos para sincronizar Entrada/Salida al Excel Clásico y generar Hoja Ingreso.'
            }
          </div>
        </div>
        <button type="button" class="btn btn-primary btn-sm" data-bit-action="export-bitacora-excel">📊 Excel Hoja Ingreso</button>
      </div>

      <!-- Date, Member & Context Controls -->
      <div class="card">
        <div class="row-between" style="gap:8px;margin-bottom:10px;">
          <button type="button" class="att-month-nav-btn" data-bit-action="prev-date" aria-label="Día anterior">◀</button>
          <div style="text-align:center;flex:1;min-width:0;">
            <div style="font-weight:900;font-size:15px;">${esc(formatShortHeadlineEs(ctx.selectedDateKey))}</div>
            <div class="muted" style="font-size:11.5px;">
              Efectivas: <strong>${esc(formatHoursCommaDecimal(totals.effectiveMinutes))} h</strong>
              ${totals.overtime50Minutes > 0 ? ` · HE50: ${esc(formatHoursCommaDecimal(totals.overtime50Minutes))} h` : ''}
              ${totals.standbyMinutes > 0 ? ` · StandBy: ${esc(formatHoursCommaDecimal(totals.standbyMinutes))} h` : ''}
            </div>
          </div>
          <button type="button" class="att-month-nav-btn" data-bit-action="next-date" aria-label="Día siguiente">▶</button>
          ${
            ctx.selectedDateKey !== todayKey
              ? `<button type="button" class="btn btn-tonal btn-sm" data-bit-action="today-date">Hoy</button>`
              : ''
          }
        </div>

        <div class="chips-scroll" style="margin-bottom:8px;">
          ${ctx.candidates
            .map(
              (m) => `<button type="button" class="chip ${m.email === ctx.activeMember.email ? 'selected' : ''}" data-bit-action="select-member" data-email="${esc(m.email)}">${esc(m.displayName)}</button>`
            )
            .join('')}
        </div>

        <div class="chips-scroll" style="margin-bottom:10px;">
          ${ctx.activeProjects
            .map(
              (p) => `<button type="button" class="chip ${p.id === ctx.contextProject?.id ? 'selected' : ''}" data-bit-action="select-project" data-project-id="${esc(p.id)}">${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}</button>`
            )
            .join('')}
        </div>

        <div class="grid-2">
          <label class="field-label">
            <span>WTG por defecto</span>
            <input class="input" id="bit-default-wtg" value="${esc(ctx.defaultWtg)}" placeholder="WTG 23" />
          </label>
          <label class="field-label">
            <span>OT por defecto</span>
            <input class="input" id="bit-default-ot" value="${esc(ctx.defaultOt)}" placeholder="51662196" />
          </label>
        </div>

        ${
          existingClassic?.entryTime && !existingClassic?.exitTime && segments.length === 0
            ? `<button type="button" class="btn btn-tonal btn-sm btn-block" style="margin-top:8px;" data-bit-action="adopt-classic-entry">
                ⏱ Adoptar ingreso clásico (${esc(existingClassic.entryTime)}) como 1000 Movilización
              </button>`
            : ''
        }
      </div>

      ${
        !hasStartedShift
          ? `
            ${todayClockHtml}
            <div class="card-subtle" style="border-color:rgba(16,185,129,0.45);background:rgba(16,185,129,0.08);font-size:12.5px;line-height:1.4;">
              Al marcar <strong>Ingreso</strong> arriba, esta sección se transformará automáticamente en la <strong>Bitácora por tramos</strong> y mostrará el <strong>botón rojo de Salida</strong>.
            </div>
          `
          : `
      <!-- PROPUESTA A: Cápsula Tubular Comprimida (#0D1612) -->
      <div class="bitacora-hero-card ${totals.isOverStandard8h ? 'is-overtime' : ''}">
        <div class="row-between" style="gap:8px;flex-wrap:wrap;margin-bottom:8px;">
          <div>
            <div style="font-size:11px;font-weight:800;letter-spacing:0.4px;color:#6EE7B7;">CÁPSULA TUBULAR · PROPUESTA A</div>
            <div style="font-size:15px;font-weight:900;color:#ECFDF5;">
              Acumulado: ${esc(formatHoursCommaDecimal(totals.effectiveMinutes))} h
              ${totals.isOverStandard8h ? `<span class="bitacora-he-badge">HE50 / Extra</span>` : ''}
            </div>
          </div>
          <div style="font-size:11.5px;color:#A7F3D0;font-weight:700;">
            ${esc(ctx.contextProject?.code || ctx.contextProject?.name || 'Sin proyecto')} · ${esc(ctx.defaultWtg)}
          </div>
        </div>

        <div class="bitacora-capsule ${totals.isOverStandard8h ? 'is-overtime' : ''}" role="group" aria-label="Cápsula de tramos del día">
          ${
            segments.length === 0
              ? `<div class="bitacora-capsule-empty">Sin tramos registrados. Inicia abajo o carga una Jornada Tipo.</div>`
              : `${closedSegs
                  .map((seg) => {
                    const spec = findBitacoraCode(seg.activityCode);
                    const isDev = seg.deviationCode === '0020' || seg.deviationCode === '0030';
                    const isSel = inspectedSeg?.id === seg.id;
                    return `<button type="button" class="bitacora-capsule-pill ${isDev ? 'is-deviation' : ''} ${isSel ? 'is-selected' : ''}" style="background:${esc(spec.color)};" data-bit-action="inspect-seg" data-seg-id="${esc(seg.id)}" title="${esc(`${seg.activityCode} ${spec.label}`)}">${esc(spec.shortCode)}</button>`;
                  })
                  .join('')}
                ${
                  activeSeg
                    ? (() => {
                        const spec = findBitacoraCode(activeSeg.activityCode);
                        const isDev = activeSeg.deviationCode === '0020' || activeSeg.deviationCode === '0030';
                        const isSel = inspectedSeg?.id === activeSeg.id;
                        return `<button type="button" class="bitacora-capsule-active ${isDev ? 'is-deviation' : ''} ${isSel ? 'is-selected' : ''}" style="background:${esc(spec.color)};" data-bit-action="inspect-seg" data-seg-id="${esc(activeSeg.id)}">
                          <span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(activeSeg.activityCode)} · ${esc(spec.label)}</span>
                          <span style="font-variant-numeric:tabular-nums;font-size:11px;opacity:0.95;flex-shrink:0;">${esc(activeSeg.startTime)} → ${esc(activeElapsedLabel(activeSeg))}</span>
                        </button>`;
                      })()
                    : `<div class="bitacora-capsule-spacer">${totals.isFullDayAbsence ? 'Día completo ausente' : 'Jornada cerrada · toca un bloque'}</div>`
                }`
          }
        </div>

        ${
          totals.deviationWarning1h45
            ? `<div class="bitacora-dev-alert">
                ⚠️ Desviación acumulada: <strong>${esc(formatHoursCommaDecimal(totals.deviationMinutes))} h</strong>
                ${totals.deviationReached2hCap ? ' (Alcanzó tope 2,00 h: reasignar a 2020 Bodega o pedir 4200 Stand by)' : ' (Acercándose al tope de 2,00 h)'}
              </div>`
            : ''
        }

        ${
          inspectedSeg
            ? (() => {
                const spec = findBitacoraCode(inspectedSeg.activityCode);
                const mins = segmentDurationMinutes(inspectedSeg);
                return `<div class="bitacora-popover">
                  <div class="row-between" style="gap:8px;margin-bottom:4px;">
                    <div style="font-weight:900;font-size:13.5px;color:#ECFDF5;">
                      ${esc(inspectedSeg.activityCode)} · ${esc(spec.label)}
                      ${inspectedSeg.deviationCode ? `<span style="color:#FCD34D;"> (Desv. ${esc(inspectedSeg.deviationCode)})</span>` : ''}
                    </div>
                    <button type="button" class="icon-btn" style="min-height:36px;min-width:36px;color:#A7F3D0;" data-bit-action="close-inspect" aria-label="Cerrar detalle">✕</button>
                  </div>
                  <div style="font-size:12px;color:#D1FAE5;">
                    ${esc(inspectedSeg.startTime)} – ${esc(inspectedSeg.isActive ? 'En curso' : inspectedSeg.endTime)} (${esc(formatHoursCommaDecimal(mins))} h) · ${esc(inspectedSeg.hourType)}
                    ${inspectedSeg.wtg ? ` · ${esc(inspectedSeg.wtg)}` : ''}
                    ${inspectedSeg.ot ? ` · ${esc(inspectedSeg.ot)}` : ''}
                    ${inspectedSeg.costCenter && !inspectedSeg.ot ? ` · ${esc(inspectedSeg.costCenter)}` : ''}
                  </div>
                  ${inspectedSeg.description ? `<div style="font-size:12px;color:#A7F3D0;margin-top:3px;">${esc(inspectedSeg.description)}</div>` : ''}
                  ${
                    inspectedSeg.backupPhotoDataUrl
                      ? `<img src="${esc(inspectedSeg.backupPhotoDataUrl)}" alt="Respaldo tramo" style="margin-top:6px;width:100%;max-height:110px;object-fit:cover;border-radius:8px;" />`
                      : ''
                  }
                  <div class="grid-2" style="margin-top:8px;">
                    <button type="button" class="btn btn-secondary btn-sm" data-bit-action="edit-seg" data-seg-id="${esc(inspectedSeg.id)}">✏️ Editar</button>
                    <button type="button" class="btn btn-danger btn-sm" data-bit-action="delete-seg" data-seg-id="${esc(inspectedSeg.id)}">🗑 Eliminar</button>
                  </div>
                </div>`;
              })()
            : ''
        }

        <div style="margin-top:12px;">
          <div style="font-size:11.5px;font-weight:800;color:#A7F3D0;margin-bottom:6px;">
            ${
              totals.isFullDayAbsence
                ? 'Ausencia de día completo activa (botones de terreno ocultos según manual)'
                : activeSeg
                ? 'Siguiente acción sugerida (cierra tramo actual):'
                : 'Acciones contextuales rápidas:'
            }
          </div>
          ${
            totals.isFullDayAbsence
              ? ''
              : `<div class="bitacora-context-grid">
                  ${contextualActions
                    .map(
                      (act) => `<button type="button" class="bitacora-context-btn" style="border-color:${esc(act.color)};" data-bit-action="context-act" data-act-id="${esc(act.id)}">
                        <span class="bitacora-context-dot" style="background:${esc(act.color)};"></span>
                        <span style="min-width:0;text-align:left;">
                          <div style="font-weight:800;font-size:13px;color:#ECFDF5;">${esc(act.title)}</div>
                          <div style="font-size:11px;color:#A7F3D0;">${esc(act.subtitle)}</div>
                        </span>
                      </button>`
                    )
                    .join('')}
                </div>`
          }
        </div>
      </div>

      <!-- PROPUESTA B: Barra Proporcional 8h / HE50 + Selector 4 Familias -->
      <div class="card">
        <div class="row-between" style="gap:8px;flex-wrap:wrap;margin-bottom:8px;">
          <div style="font-weight:800;font-size:14px;">Línea de Tiempo Proporcional (8h / HE)</div>
          <div style="font-size:12px;font-weight:800;color:${totals.isOverStandard8h ? '#d97706' : 'var(--primary)'};">
            Ord: ${esc(formatHoursCommaDecimal(totals.normalMinutes))} / 8,00 h · HE50: ${esc(formatHoursCommaDecimal(totals.overtime50Minutes))} h
          </div>
        </div>
        <div class="bitacora-prop-track ${totals.isOverStandard8h ? 'is-overtime' : ''}">
          ${
            segments.length === 0
              ? `<div class="muted" style="font-size:11.5px;padding:6px 10px;">Sin bloques en la línea proporcional</div>`
              : segments
                  .map((seg) => {
                    const spec = findBitacoraCode(seg.activityCode);
                    const sMin = parseTimeToMinutes(seg.startTime) ?? timelineStartMin;
                    const dur = Math.max(15, segmentDurationMinutes(seg) || 30);
                    const leftPct = Math.max(0, Math.min(95, ((sMin - timelineStartMin) / timelineSpanMin) * 100));
                    const widthPct = Math.max(4, Math.min(100 - leftPct, (dur / timelineSpanMin) * 100));
                    return `<button type="button" class="bitacora-prop-seg" style="left:${leftPct.toFixed(1)}%;width:${widthPct.toFixed(1)}%;background:${esc(spec.color)};" data-bit-action="inspect-seg" data-seg-id="${esc(seg.id)}" title="${esc(`${seg.activityCode} ${seg.startTime}-${seg.endTime || 'En curso'}`)}">${dur >= 45 ? esc(seg.activityCode) : ''}</button>`;
                  })
                  .join('')
          }
        </div>
        <div class="bitacora-prop-ruler">
          <span>08:00</span><span>11:00</span><span>14:00</span><span>17:00</span>
        </div>

        <div style="font-size:12.5px;font-weight:800;margin:12px 0 6px;">Nuevo Tramo en 2 Toques (26 códigos CT-MAN-002)</div>
        <div class="bitacora-family-grid">
          <button type="button" class="bitacora-family-btn" data-bit-action="pick-family" data-family="TERRENO_1XXX">
            <strong>1xxx</strong><span>Terreno / OT</span>
          </button>
          <button type="button" class="bitacora-family-btn" data-bit-action="pick-family" data-family="PAUSAS_4XXX">
            <strong>4xxx / 0xxx</strong><span>Pausa · StandBy</span>
          </button>
          <button type="button" class="bitacora-family-btn" data-bit-action="pick-family" data-family="INTERNAS_2XXX">
            <strong>2xxx</strong><span>Bodega / Int.</span>
          </button>
          <button type="button" class="bitacora-family-btn" data-bit-action="pick-family" data-family="AUSENCIAS_3XXX">
            <strong>3xxx</strong><span>Ausencia</span>
          </button>
        </div>

        ${
          isShiftOpen
            ? `<button type="button" class="bitacora-exit-red-btn" data-bit-action="open-bitacora-exit" style="margin-top:10px;">
                🚪 Marcar Salida
              </button>`
            : !totals.isFullDayAbsence && classicSync.exitTime
            ? `<div class="bitacora-exit-done-pill" style="margin-top:10px;">
                ✓ Salida marcada a las ${esc(classicSync.exitTime)} · Sincronizada con Excel Clásico
              </div>`
            : ''
        }
      </div>
          `
      }

      <!-- PROPUESTA C: Plantillas Pre-armadas -->
      <div class="card">
        <div class="row-between" style="gap:10px;flex-wrap:wrap;">
          <div style="min-width:0;flex:1;">
            <div style="font-weight:800;font-size:14px;">Plantillas de Jornada · Propuesta C</div>
            <div class="muted" style="font-size:12px;">Carga jornada estándar 1 WTG, cambio entre 2 OT o día Bodega con un toque.</div>
          </div>
          <button type="button" class="btn btn-primary btn-sm" data-bit-action="open-templates">⚡ Cargar Jornada Tipo</button>
        </div>
      </div>

      <!-- Lista Cronológica del Día -->
      <div class="card">
        <div class="row-between" style="gap:8px;margin-bottom:8px;">
          <div class="section-title">Tramos del día (${segments.length})</div>
          ${
            segments.length > 0
              ? `<button type="button" class="btn btn-danger btn-sm" data-bit-action="clear-day">Vaciar día</button>`
              : ''
          }
        </div>
        ${
          segments.length === 0
            ? `<div class="muted" style="text-align:center;padding:10px;">Sin tramos cargados para ${esc(formatDisplayDate(ctx.selectedDateKey))}.</div>`
            : `<div class="list-stack">
                ${segments
                  .map((seg) => {
                    const spec = findBitacoraCode(seg.activityCode);
                    const hrsLabel = seg.activityCode === '4100' ? '0,00 h' : `${formatHoursCommaDecimal(segmentDurationMinutes(seg))} h`;
                    return `<div class="bitacora-row-item" data-bit-action="edit-seg" data-seg-id="${esc(seg.id)}" role="button" tabindex="0">
                      <span class="bitacora-code-pill" style="background:${esc(spec.color)};">${esc(seg.activityCode)}</span>
                      <div style="min-width:0;flex:1;">
                        <div style="font-weight:800;font-size:13px;">
                          ${esc(spec.label)}
                          ${seg.deviationCode ? `<span class="badge badge-amber">Desv. ${esc(seg.deviationCode)}</span>` : ''}
                        </div>
                        <div class="muted" style="font-size:11.5px;">
                          ${esc(seg.startTime)} → ${esc(seg.isActive ? 'En curso' : seg.endTime)} · ${esc(hrsLabel)} · ${esc(seg.hourType)}
                          ${seg.wtg ? ` · ${esc(seg.wtg)}` : ''}${seg.ot ? ` · ${esc(seg.ot)}` : ''}
                        </div>
                        ${seg.description ? `<div class="muted" style="font-size:11.5px;">${esc(seg.description)}</div>` : ''}
                      </div>
                      <button type="button" class="icon-btn" data-bit-action="delete-seg" data-seg-id="${esc(seg.id)}" aria-label="Eliminar tramo">🗑</button>
                    </div>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <!-- Bitácoras guardadas del mes -->
      <div class="card">
        <div class="section-title" style="margin-bottom:6px;">Bitácoras del mes (${monthKey})</div>
        ${
          (() => {
            const monthDays = ctx.bitacoras.filter((b) => b.monthKey === monthKey || b.dateKey.startsWith(monthKey));
            if (monthDays.length === 0) {
              return `<div class="muted" style="font-size:12px;">Sin bitácoras registradas en ${esc(monthKey)}.</div>`;
            }
            return `<div class="list-stack">
              ${monthDays
                .slice(0, 15)
                .map(
                  (d) => `<button type="button" class="card-subtle row-between" style="width:100%;text-align:left;cursor:pointer;" data-bit-action="jump-bitacora-day" data-date-key="${esc(d.dateKey)}" data-email="${esc(d.userEmail)}">
                    <div style="min-width:0;flex:1;">
                      <div style="font-weight:800;font-size:13px;">${esc(d.displayDate || d.dateKey)} · ${esc(d.userName || d.userEmail)}</div>
                      <div class="muted" style="font-size:11.5px;">${esc(d.primaryProjectName || d.primaryCostCenter)} · ${d.entries.length} tramos · ${esc(formatHoursCommaDecimal(d.totalEffectiveMinutes))} h</div>
                    </div>
                    <span class="badge badge-green">${esc(d.entryTime || '--:--')} → ${esc(d.exitTime || '…')}</span>
                  </button>`
                )
                .join('')}
            </div>`;
          })()
        }
      </div>
    </div>
  `;
}

export function bindBitacoraEvents(root, getState, { setState }) {
  const advRoot = root.querySelector('#bitacora-advanced-root');
  if (!advRoot) return;

  const wtgEl = advRoot.querySelector('#bit-default-wtg');
  const otEl = advRoot.querySelector('#bit-default-ot');
  wtgEl?.addEventListener('change', () => {
    setState({ attAdvancedWtg: wtgEl.value.trim() });
  });
  otEl?.addEventListener('change', () => {
    setState({ attAdvancedOt: otEl.value.trim() });
  });

  advRoot.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-bit-action]');
    if (!btn) return;
    const action = btn.dataset.bitAction;
    const state = getState();
    if (!state.capabilities?.isPlatinumEffective) return;
    const ctx = resolveBitacoraViewContext(state);

    if (action === 'prev-date') {
      setState({ attAdvancedDateKey: shiftIsoDateKey(ctx.selectedDateKey, -1), attAdvancedInspectedSegmentId: '' });
      return;
    }
    if (action === 'next-date') {
      setState({ attAdvancedDateKey: shiftIsoDateKey(ctx.selectedDateKey, 1), attAdvancedInspectedSegmentId: '' });
      return;
    }
    if (action === 'today-date') {
      setState({ attAdvancedDateKey: currentTodayDateKey(), attAdvancedInspectedSegmentId: '' });
      return;
    }
    if (action === 'select-member') {
      setState({ attAdvancedSelectedEmail: btn.dataset.email || '', attAdvancedInspectedSegmentId: '' });
      return;
    }
    if (action === 'select-project') {
      setState({ attAdvancedProjectId: btn.dataset.projectId || '' });
      return;
    }
    if (action === 'inspect-seg') {
      const segId = btn.dataset.segId || '';
      setState({
        attAdvancedInspectedSegmentId: state.attAdvancedInspectedSegmentId === segId ? '' : segId,
      });
      return;
    }
    if (action === 'close-inspect') {
      setState({ attAdvancedInspectedSegmentId: '' });
      return;
    }
    if (action === 'edit-seg') {
      e.stopPropagation();
      const seg = ctx.segments.find((s) => s.id === btn.dataset.segId);
      if (seg) openBitacoraSegmentEditorModal({ ctx, initialSegment: seg, isNew: false, state, setState });
      return;
    }
    if (action === 'delete-seg') {
      e.stopPropagation();
      const segId = btn.dataset.segId;
      const nextList = ctx.segments.filter((s) => s.id !== segId);
      try {
        await persistSegmentsWithContext(ctx, nextList, 'Tramo eliminado', setState);
        setState({ attAdvancedInspectedSegmentId: '' });
      } catch (err) {
        showToast(err?.message || 'No se pudo eliminar tramo');
      }
      return;
    }
    if (action === 'pick-family') {
      const familyKey = btn.dataset.family;
      openBitacoraFamilyCodesModal({
        familyKey,
        ctx,
        onPickCode: (spec) => {
          const lastSeg = ctx.segments[ctx.segments.length - 1];
          const snappedNow = snapHhMmToQuarterHour(currentTimeHhMm());
          const suggestedStart = lastSeg
            ? (lastSeg.isActive ? snappedNow : (lastSeg.endTime || snappedNow))
            : (ctx.existingClassic?.entryTime || snappedNow);
          const draft = normalizeBitacoraSegment({
            id: `seg_${Date.now()}_${spec.code}`,
            activityCode: spec.code,
            deviationCode: spec.isDeviation ? spec.code : '',
            hourType: spec.defaultHourType || 'Normal',
            projectId: ctx.contextProject?.id || '',
            projectName: ctx.contextProject?.name || '',
            costCenter: ctx.contextProject?.code || ctx.contextProject?.name || '',
            wtg: spec.requiresWtgOt ? ctx.defaultWtg : '',
            ot: spec.requiresWtgOt ? ctx.defaultOt : '',
            startTime: spec.code.startsWith('3') ? '08:00' : suggestedStart,
            endTime: spec.code.startsWith('3') ? '17:00' : stepQuarterHour(suggestedStart, 4),
            isActive: false,
            description: spec.label,
            templateLockedNoHe: ctx.totals.isBodegaNoHeLocked,
          });
          if (spec.isDeviation) {
            draft.activityCode = '1100';
            draft.deviationCode = spec.code;
          }
          openBitacoraSegmentEditorModal({ ctx, initialSegment: draft, isNew: true, state, setState });
        },
      });
      return;
    }
    if (action === 'context-act') {
      const act = nextContextualActionsFor(ctx.segments).find((a) => a.id === btn.dataset.actId);
      if (act) {
        try {
          await executeContextualBitacoraTransition({ action: act, ctx, state, setState });
        } catch (err) {
          showToast(err?.message || 'Error al registrar transición');
        }
      }
      return;
    }
    if (action === 'open-bitacora-exit') {
      openBitacoraExitModal({ ctx, state, setState });
      return;
    }
    if (action === 'open-templates') {
      openBitacoraQuickTemplateModal({ ctx, setState });
      return;
    }
    if (action === 'adopt-classic-entry') {
      if (!ctx.existingClassic?.entryTime) return;
      const startTime = snapHhMmToQuarterHour(ctx.existingClassic.entryTime);
      const seg = normalizeBitacoraSegment({
        id: `seg_${Date.now()}_1000`,
        activityCode: '1000',
        projectId: ctx.contextProject?.id || '',
        projectName: ctx.contextProject?.name || '',
        wtg: ctx.defaultWtg,
        ot: ctx.defaultOt,
        startTime,
        endTime: stepQuarterHour(startTime, 2),
        isActive: false,
        description: 'Charla, AST y preparación (desde Asistencia Clásica)',
      });
      try {
        await persistSegmentsWithContext(ctx, [seg], 'Ingreso clásico adoptado', setState);
      } catch (err) {
        showToast(err?.message || 'Error al adoptar ingreso');
      }
      return;
    }
    if (action === 'clear-day') {
      openOverlayAlert({
        title: 'Vaciar bitácora del día',
        message: `¿Seguro que deseas eliminar los tramos de ${ctx.activeMember.displayName} para ${formatDisplayDate(ctx.selectedDateKey)}?`,
        confirmLabel: 'Vaciar',
        cancelLabel: 'Cancelar',
        onConfirm: async ({ closeAlert, setBusy }) => {
          setBusy(true, 'Eliminando…');
          try {
            const docId = bitacoraDocId(ctx.selectedDateKey, ctx.activeMember.email);
            await deleteDailyBitacora(docId);
            closeAlert();
            setState({ attAdvancedInspectedSegmentId: '' });
            showToast('Bitácora del día eliminada');
          } catch (err) {
            setBusy(false, 'Vaciar', err?.message || 'No se pudo eliminar');
          }
        },
      });
      return;
    }
    if (action === 'jump-bitacora-day') {
      setState({
        attAdvancedDateKey: btn.dataset.dateKey || ctx.selectedDateKey,
        attAdvancedSelectedEmail: btn.dataset.email || ctx.activeMember.email,
        attAdvancedInspectedSegmentId: '',
      });
      return;
    }
    if (action === 'export-bitacora-excel') {
      try {
        const monthKey = ctx.selectedDateKey.slice(0, 7);
        const fileName = await downloadBitacoraExcelWorkbook({
          bitacoras: ctx.bitacoras,
          monthKey,
        });
        showToast(`Excel Hoja Ingreso generado: ${fileName}`);
      } catch (err) {
        showToast(err?.message || 'No se pudo generar el Excel Hoja Ingreso');
      }
    }
  });
}
