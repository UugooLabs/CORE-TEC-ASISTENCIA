import {
  ADMIN_TIERS,
  ASSIGNABLE_ROLES,
  COLLABORATOR_ROLES,
  DEFAULT_CLEANING_PARTS,
  DEFAULT_REPAIR_STAGES,
  PROJECT_TYPES,
  adminTierForEmail,
  boundsForRepairDatePercent,
  computeProjectSummary,
  ddMmYyyySortKey,
  effectiveRoleForProject,
  filterProjectTasksForUi,
  formatIsoDateShortDisplay,
  isProjectAttendanceExempt,
  normalizeDdMmYyyyOrEmpty,
  normalizeEmail,
  normalizeOptionalPercent,
  normalizeStageWorkDays,
  resolvedRepairDateCalibratedPercent,
  resolvedRepairReportedPercent,
  validateMonotonicRepairTaskPercents,
} from './models.js';
import { downloadRepairProgressExcelWorkbook } from './repair-excel.js';
import {
  DEFAULT_REPORT_PROCEDURES,
  addDaysToDdMmYyyy,
  buildProjectEmailReport,
  ddMmYyyyToIso,
  defaultCleaningNextSelection,
  defaultRepairNextSelection,
  extractAutoObservationsForDate,
  formatAppPercent,
  formatDdMmYy,
  isoToDdMmYyyy,
  nextMondayFromDdMmYyyy,
  parseEmailList,
  plainBodyToHtml,
  resolveCleaningNextSuggestions,
  resolveLatestProjectWorkDate,
  resolveLegacyCompletedStages,
  resolvePendingNextCandidates,
  resolveRepairNextSuggestions,
  stageSelectionKey,
  suggestNextHoistWorkDate,
  todayDdMmYyyy,
} from './hoist-report.js';
import {
  addTaskVoiceNote,
  addTasksBatch,
  createProject,
  deleteTaskVoiceNote,
  inviteCollaborator,
  moveProjectToTrash,
  moveTaskToTrash,
  removeCollaborator,
  restoreProjectFromTrash,
  restoreTaskFromTrash,
  setCollaboratorAttendanceExempt,
  setCollaboratorRole,
  updateHoistTask,
  updateProjectDetails,
  updateProjectReportDefaults,
  updateTaskDetails,
  updateTaskStages,
} from './repository.js';
import { esc, openModal, renderAvatar, showToast } from './ui-helpers.js';
import { bindInventoryEvents, renderInventoryView } from './views-inventory.js';

function projectVisualMeta(projectType) {
  if (projectType === 'REPARACION') {
    return {
      icon: '🔧',
      accent: 'var(--tertiary)',
      bg: 'var(--tertiary-container)',
      shortLabel: 'Reparación',
    };
  }
  if (projectType === 'LIMPIEZA') {
    return {
      icon: '✨',
      accent: 'var(--secondary)',
      bg: 'var(--secondary-container)',
      shortLabel: 'Limpieza',
    };
  }
  return {
    icon: '⚙️',
    accent: 'var(--primary)',
    bg: 'var(--primary-container)',
    shortLabel: 'Polipasto',
  };
}

let activeVoiceRecorder = null;
let lastProjectFilterToggleAt = 0;

function captureTaskCardRects(rootEl) {
  const map = new Map();
  if (!rootEl) return map;
  rootEl.querySelectorAll('#proj-tasks-list [data-task-id]').forEach((el) => {
    const id = el.dataset.taskId;
    if (id) map.set(id, el.getBoundingClientRect().top);
  });
  return map;
}

function animateFlippedTaskCards(prevRects, scrollToControls = false) {
  requestAnimationFrame(() => {
    const list = document.getElementById('proj-tasks-list');
    if (list) {
      const reducedMotion =
        typeof window !== 'undefined' &&
        !!window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;
      if (!reducedMotion) {
        list.querySelectorAll('[data-task-id]').forEach((el) => {
          const id = el.dataset.taskId;
          const prevTop = prevRects?.get(id);
          const nextTop = el.getBoundingClientRect().top;
          if (typeof prevTop === 'number') {
            const dy = prevTop - nextTop;
            if (Math.abs(dy) >= 2) {
              el.style.transition = 'none';
              el.style.transform = `translateY(${dy}px)`;
              el.getBoundingClientRect();
              el.style.transition = 'transform 300ms cubic-bezier(0.22, 1, 0.36, 1)';
              el.style.transform = 'translateY(0)';
              el.addEventListener(
                'transitionend',
                () => {
                  el.style.transition = '';
                  el.style.transform = '';
                },
                { once: true }
              );
            }
          } else if (prevRects && prevRects.size > 0) {
            el.classList.add('task-enter-anim');
          }
        });
      }
    }
    if (scrollToControls) {
      const ctrl = document.getElementById('proj-tasks-controls');
      if (ctrl && typeof ctrl.scrollIntoView === 'function') {
        ctrl.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
      }
    }
  });
}

function formatVoiceDurationShort(durationMs) {
  const totalSec = Math.max(0, Math.round(Number(durationMs || 0) / 1000));
  const m = Math.floor(totalSec / 60);
  const s = totalSec % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

function formatVoiceNoteTimestamp(millis) {
  const ms = Number(millis || 0);
  if (!ms) return '';
  try {
    const d = new Date(ms);
    const pad = (n) => String(n).padStart(2, '0');
    return `${pad(d.getDate())}/${pad(d.getMonth() + 1)} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
  } catch {
    return '';
  }
}

function pickSupportedAudioMimeType() {
  if (typeof MediaRecorder === 'undefined' || typeof MediaRecorder.isTypeSupported !== 'function') {
    return '';
  }
  const candidates = ['audio/mp4', 'audio/webm;codecs=opus', 'audio/webm', 'audio/ogg'];
  return candidates.find((mt) => {
    try {
      return MediaRecorder.isTypeSupported(mt);
    } catch {
      return false;
    }
  }) || '';
}

function stopMediaTracks(stream) {
  try {
    stream?.getTracks?.().forEach((t) => {
      try { t.stop(); } catch {}
    });
  } catch {}
}

function cancelActiveVoiceRecorder(setState = null) {
  const rec = activeVoiceRecorder;
  if (!rec) return;
  rec.cancelled = true;
  if (rec.timerId) clearInterval(rec.timerId);
  try {
    if (rec.mediaRecorder && rec.mediaRecorder.state !== 'inactive') {
      rec.mediaRecorder.stop();
    }
  } catch {}
  stopMediaTracks(rec.stream);
  activeVoiceRecorder = null;
  if (setState) setState({});
}

async function startHoistVoiceRecording(project, task, state, setState) {
  if (!navigator?.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
    showToast('Tu navegador no soporta grabación de audio.');
    return;
  }
  cancelActiveVoiceRecorder();
  let stream = null;
  try {
    stream = await navigator.mediaDevices.getUserMedia({ audio: true });
  } catch {
    showToast('Se requiere permiso de micrófono para grabar notas de voz.');
    return;
  }
  const preferredMime = pickSupportedAudioMimeType();
  let mediaRecorder = null;
  try {
    mediaRecorder = preferredMime
      ? new MediaRecorder(stream, { mimeType: preferredMime, audioBitsPerSecond: 24000 })
      : new MediaRecorder(stream, { audioBitsPerSecond: 24000 });
  } catch {
    try {
      mediaRecorder = new MediaRecorder(stream);
    } catch {
      stopMediaTracks(stream);
      showToast('No se pudo iniciar la grabadora de audio.');
      return;
    }
  }

  const session = {
    projectId: project.id,
    taskId: task.id,
    mediaRecorder,
    stream,
    chunks: [],
    startedAt: Date.now(),
    timerId: null,
    mimeType: mediaRecorder.mimeType || preferredMime || 'audio/webm',
    cancelled: false,
    saving: false,
  };
  activeVoiceRecorder = session;

  mediaRecorder.ondataavailable = (ev) => {
    if (ev.data && ev.data.size > 0 && !session.cancelled) {
      session.chunks.push(ev.data);
    }
  };

  session.timerId = setInterval(() => {
    if (activeVoiceRecorder !== session || session.cancelled) {
      clearInterval(session.timerId);
      return;
    }
    const elapsedMs = Date.now() - session.startedAt;
    const timerEl = document.getElementById('voice-rec-timer');
    if (timerEl) {
      timerEl.textContent = `● ${formatVoiceDurationShort(elapsedMs)} / 1:30`;
    }
    if (elapsedMs >= 90000 && !session.saving) {
      stopAndSaveHoistVoiceRecording(project, task, state, setState);
    }
  }, 500);

  mediaRecorder.start(250);
  setState({});
}

function blobToDataUrl(blob) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error('No se pudo leer el audio grabado.'));
    reader.readAsDataURL(blob);
  });
}

async function stopAndSaveHoistVoiceRecording(project, task, state, setState) {
  const session = activeVoiceRecorder;
  if (!session || session.saving) return;
  session.saving = true;
  if (session.timerId) clearInterval(session.timerId);
  const durationMs = Math.max(0, Date.now() - session.startedAt);
  setState({});

  const finishBlob = () =>
    new Promise((resolve) => {
      if (!session.mediaRecorder || session.mediaRecorder.state === 'inactive') {
        resolve(new Blob(session.chunks, { type: session.mimeType || 'audio/webm' }));
        return;
      }
      session.mediaRecorder.onstop = () => {
        resolve(new Blob(session.chunks, { type: session.mediaRecorder.mimeType || session.mimeType || 'audio/webm' }));
      };
      try {
        session.mediaRecorder.stop();
      } catch {
        resolve(new Blob(session.chunks, { type: session.mimeType || 'audio/webm' }));
      }
    });

  try {
    const blob = await finishBlob();
    stopMediaTracks(session.stream);
    if (activeVoiceRecorder === session) activeVoiceRecorder = null;
    if (session.cancelled || blob.size === 0) {
      setState({});
      return;
    }
    const dataUrl = await blobToDataUrl(blob);
    const b64 = dataUrl.includes('base64,') ? dataUrl.split('base64,')[1] : dataUrl;
    if (!b64 || b64.length < 16) {
      setState({});
      showToast('La grabación estaba vacía.');
      return;
    }
    if (b64.length > 680000) {
      setState({});
      showToast('Audio demasiado largo; intenta grabar menos de 60 segundos.');
      return;
    }
    await addTaskVoiceNote({
      project,
      task,
      mimeType: blob.type || session.mimeType,
      audioBase64: b64,
      durationMs,
      authorName: state.userDisplayName || state.userEmail,
    });
    setState({});
    showToast('Nota de voz guardada');
  } catch (err) {
    stopMediaTracks(session.stream);
    if (activeVoiceRecorder === session) activeVoiceRecorder = null;
    setState({});
    showToast(err?.message || 'No se pudo guardar la nota de voz');
  }
}

function renderCircularGauge(percent, accentColor, sizePx = 58, strokeWidth = 6, fontSizePx = 12.5) {
  const clamped = Math.max(0, Math.min(100, Number(percent) || 0));
  const r = (sizePx - strokeWidth) / 2;
  const cx = sizePx / 2;
  const circ = 2 * Math.PI * r;
  const dashOffset = circ * (1 - clamped / 100);
  const label = `${Math.round(clamped)}%`;
  return `
    <div class="proj-gauge" style="width:${sizePx}px;height:${sizePx}px;">
      <svg width="${sizePx}" height="${sizePx}" viewBox="0 0 ${sizePx} ${sizePx}" aria-hidden="true">
        <circle cx="${cx}" cy="${cx}" r="${r}" fill="none" stroke="var(--surface-variant)" stroke-width="${strokeWidth}" />
        ${
          clamped > 0
            ? `<circle cx="${cx}" cy="${cx}" r="${r}" fill="none" stroke="${accentColor}" stroke-width="${strokeWidth}" stroke-linecap="round" stroke-dasharray="${circ.toFixed(2)}" stroke-dashoffset="${dashOffset.toFixed(2)}" />`
            : ''
        }
      </svg>
      <span class="proj-gauge-label" style="font-size:${fontSizePx}px;">${esc(label)}</span>
    </div>
  `;
}

function renderDisciplineStrip(activeProjects) {
  const types = ['POLIPASTO', 'REPARACION', 'LIMPIEZA'];
  return `
    <div class="proj-strip-3">
      ${types
        .map((typeKey) => {
          const group = activeProjects.filter((p) => (p.projectType || 'POLIPASTO') === typeKey);
          const avg =
            group.length === 0
              ? 0
              : group.reduce((sum, p) => sum + Number(p.progressPercent || 0), 0) / group.length;
          const visual = projectVisualMeta(typeKey);
          return `
            <div class="proj-disc-card">
              <div class="proj-disc-head">
                <span>${visual.icon}</span>
                <span>${esc(visual.shortLabel)}</span>
              </div>
              <div class="proj-disc-pct" style="color:${group.length === 0 ? 'var(--text-muted)' : 'var(--text)'};">
                ${group.length === 0 ? '—' : esc(formatAppPercent(avg))}
              </div>
              <div class="progress-track" style="height:5px;">
                <div class="progress-fill" style="width:${Math.round(avg)}%;background:${visual.accent};"></div>
              </div>
              <div class="proj-disc-count">${group.length} proy.</div>
            </div>
          `;
        })
        .join('')}
    </div>
  `;
}

function renderStackedAvatars(project) {
  const memberEmails = project.memberEmails || [];
  if (memberEmails.length <= 1) return '';
  const profiles = (project.memberProfiles || []).slice(0, 3);
  const avatarsHtml =
    profiles.length > 0
      ? profiles.map((m) => renderAvatar(m.photoUrl, m.displayName || m.email)).join('')
      : memberEmails
          .slice(0, 3)
          .map((em) => renderAvatar('', em))
          .join('');
  return `
    <div class="proj-team-stack">
      <div class="proj-team-avatars">${avatarsHtml}</div>
      <span style="font-size:11px;font-weight:700;color:var(--primary);">${memberEmails.length} en equipo</span>
    </div>
  `;
}

export function renderProjectsTab(state, actions) {
  if (state.showInventoryView) {
    return renderInventoryView(state);
  }

  const activeProjects = state.projects.filter((p) => !p.deleted);

  if (state.selectedProjectId) {
    const project = activeProjects.find((p) => p.id === state.selectedProjectId);
    if (project) return renderProjectDetail(state, project, actions);
  }

  const filter = state.projectTypeFilter || 'ALL';
  const filtered =
    filter === 'ALL'
      ? activeProjects
      : activeProjects.filter((p) => (p.projectType || 'POLIPASTO') === filter);
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  const inventoryCount = (state.inventoryItems || []).length;
  const counts = {
    ALL: activeProjects.length,
    POLIPASTO: activeProjects.filter((p) => (p.projectType || 'POLIPASTO') === 'POLIPASTO').length,
    REPARACION: activeProjects.filter((p) => p.projectType === 'REPARACION').length,
    LIMPIEZA: activeProjects.filter((p) => p.projectType === 'LIMPIEZA').length,
  };

  return `
    <div class="list-stack" style="padding-bottom:64px;">
      ${renderDisciplineStrip(activeProjects)}

      <div class="row-between" style="padding:2px 2px 0;">
        <div>
          <div style="font-size:15px;font-weight:800;">Proyectos (${filtered.length})</div>
        </div>
        <button class="btn btn-tonal btn-sm" data-action="open-inventory">📦 Inventario${inventoryCount > 0 ? ` (${inventoryCount})` : ''}</button>
      </div>

      <div class="proj-filter-grid-2">
        ${[
          ['ALL', `Todos (${counts.ALL})`],
          ['POLIPASTO', `Polipasto (${counts.POLIPASTO})`],
          ['REPARACION', `Reparación (${counts.REPARACION})`],
          ['LIMPIEZA', `Limpieza (${counts.LIMPIEZA})`],
        ]
          .map(
            ([id, label]) =>
              `<button type="button" class="proj-filter-btn ${filter === id ? 'selected' : ''}" data-action="filter-project-type" data-type="${id}">${esc(label)}</button>`
          )
          .join('')}
      </div>

      ${
        filtered.length === 0
          ? `<div class="card" style="text-align:center;padding:28px 16px;">
              <div style="font-weight:800;font-size:16px;margin-bottom:6px;">${activeProjects.length > 0 ? 'Sin proyectos en esta categoría' : 'Sin proyectos visibles'}</div>
              <div class="muted">${
                !activeProjects.length && !isPlatinum
                  ? 'Aparecerán cuando un Admin Platinum te asigne.'
                  : 'Crea un proyecto para comenzar.'
              }</div>
              ${
                isPlatinum
                  ? `<button type="button" class="btn btn-primary btn-sm" style="margin-top:12px;" data-action="new-project">+ Crear proyecto</button>`
                  : ''
              }
            </div>`
          : filtered
              .map((p) => {
                const pType = p.projectType || 'POLIPASTO';
                const typeMeta = PROJECT_TYPES[pType] || PROJECT_TYPES.POLIPASTO;
                const visual = projectVisualMeta(pType);
                const role = effectiveRoleForProject(p, state.capabilities, state.userEmail, state.userUid);
                const pct = Number(p.progressPercent || 0);
                const isComplete = Number(p.totalTasks || 0) > 0 && pct >= 99.9;
                const gaugeColor = isComplete ? 'var(--primary)' : visual.accent;
                const isAdmin = role === 'OWNER' || role === 'ADMIN';
                const roleLabel =
                  role === 'VIEWER'
                    ? '🔒 Invitado'
                    : role === 'SUPERVISOR'
                    ? 'Supervisor'
                    : !isAdmin
                    ? COLLABORATOR_ROLES[role]?.shortLabel || 'Técnico'
                    : '';
                const breakdown = (() => {
                  const tot = Number(p.totalTasks || 0);
                  if (tot === 0) return `Sin ${typeMeta.unitPlural} registradas`;
                  if (pType === 'POLIPASTO') {
                    const base = `${p.completedTasks || 0}/${tot} certificadas`;
                    return Number(p.partialTasks || 0) > 0 ? `${base} · ${p.partialTasks} al 50%` : base;
                  }
                  if (pType === 'REPARACION') {
                    return `${p.completedSteps || 0}/${p.totalSteps || 0} etapas · ${tot} ${tot === 1 ? typeMeta.unitSingular : typeMeta.unitPlural}`;
                  }
                  return `${p.completedSteps || 0}/${p.totalSteps || 0} partes · ${tot} ${tot === 1 ? typeMeta.unitSingular : typeMeta.unitPlural}`;
                })();
                const dateRange =
                  p.startDate || p.endDate
                    ? `${formatIsoDateShortDisplay(p.startDate) || '—'} – ${formatIsoDateShortDisplay(p.endDate) || '—'}`
                    : '';

                return `
                  <div class="proj-summary-card" data-action="open-project" data-id="${esc(p.id)}">
                    <div class="proj-type-circle" style="background:${visual.bg};color:${visual.accent};">${visual.icon}</div>
                    <div class="proj-summary-main">
                      <div style="display:flex;align-items:center;gap:5px;flex-wrap:wrap;">
                        <span class="badge" style="background:${visual.bg};color:${visual.accent};">${esc(typeMeta.shortLabel.toUpperCase())}</span>
                        ${p.code ? `<span class="badge badge-amber">Cód. ${esc(p.code)}</span>` : ''}
                        ${p.displaced ? `<span class="badge badge-viaje">Desplazado</span>` : ''}
                        ${roleLabel ? `<span class="badge">${esc(roleLabel)}</span>` : ''}
                        ${p._hasPendingWrites ? `<span class="badge badge-standby">⏳ Auto-sync</span>` : ''}
                      </div>
                      <div style="font-weight:800;font-size:16px;line-height:1.25;">${esc(p.name)}</div>
                      ${
                        p.siteName || dateRange
                          ? `<div class="muted">${esc([p.siteName, dateRange].filter(Boolean).join(' · '))}</div>`
                          : ''
                      }
                      <div class="progress-track" style="height:6px;margin:2px 0;">
                        <div class="progress-fill" style="width:${Math.round(pct)}%;background:${gaugeColor};"></div>
                      </div>
                      <div style="font-size:12px;font-weight:600;color:var(--text-muted);font-variant-numeric:tabular-nums;">${esc(breakdown)}</div>
                      ${renderStackedAvatars(p)}
                    </div>
                    <div class="proj-summary-right">
                      <button type="button" class="icon-btn" style="min-width:34px;height:34px;padding:0;background:transparent;" data-action="project-card-menu" data-id="${esc(p.id)}" aria-label="Opciones del proyecto">⋮</button>
                      ${renderCircularGauge(pct, gaugeColor, 58, 6, 12.5)}
                    </div>
                  </div>
                `;
              })
              .join('')
      }

      ${
        isPlatinum
          ? `<div class="proj-fab-split" role="group" aria-label="Acciones rápidas de proyectos">
               <button type="button" class="proj-fab-split-btn proj-fab-split-add" data-action="new-project" aria-label="Nuevo proyecto" title="Nuevo proyecto">＋</button>
               <span class="proj-fab-split-divider" aria-hidden="true"></span>
               <button type="button" class="proj-fab-split-btn proj-fab-split-drone" data-action="launch-drone-app" aria-label="Abrir CoreInsight Drone" title="Abrir CoreInsight Drone">
                 <img src="/assets/aistudio/Screenshot_20261215_225822_App_Tester_1_eb2ccd9e.jpg" alt="CoreInsight Drone" class="proj-fab-drone-icon" />
               </button>
             </div>`
          : `<button type="button" class="proj-fab-drone-only" data-action="launch-drone-app" aria-label="Abrir CoreInsight Drone" title="Abrir CoreInsight Drone">
               <img src="/assets/aistudio/Screenshot_20261215_225822_App_Tester_1_eb2ccd9e.jpg" alt="CoreInsight Drone" class="proj-fab-drone-icon" />
             </button>`
      }
    </div>
  `;
}

function buildFilteredTasksMarkup(project, tasks, canEdit, isPlatinum, state) {
  const pType = project.projectType || 'POLIPASTO';
  const filtered = filterProjectTasksForUi({
    tasks,
    projectType: pType,
    searchQuery: state.projectTaskSearch || '',
    statusFilter: state.projectTaskFilter || 'ALL',
    hideCertified: !!state.projectHideCertified,
    sortBySecondDateDesc: !!state.projectSortSecondDateDesc,
  });

  if (filtered.length === 0) {
    const typeMeta = PROJECT_TYPES[pType] || PROJECT_TYPES.POLIPASTO;
    return `
      <div class="card" style="text-align:center;padding:22px 16px;">
        <div style="font-weight:800;font-size:15px;margin-bottom:5px;">
          ${tasks.length > 0 ? 'Sin coincidencias visibles' : `Sin ${esc(typeMeta.unitPlural)} registradas`}
        </div>
        <div class="muted">
          ${
            tasks.length > 0
              ? 'Prueba limpiando filtros.'
              : pType === 'REPARACION'
              ? 'Agrega palas para comenzar.'
              : 'Agrega turbinas para comenzar.'
          }
        </div>
        ${
          tasks.length === 0 && isPlatinum
            ? `<button type="button" class="btn btn-primary btn-sm" style="margin-top:12px;" data-action="add-tasks" data-id="${esc(project.id)}">＋ ${pType === 'REPARACION' ? 'Agregar primera pala' : 'Agregar turbinas'}</button>`
            : ''
        }
      </div>
    `;
  }
  return filtered.map((t) => renderTaskCard(project, t, canEdit, isPlatinum, state)).join('');
}

function renderProjectFilterBannerHtml(project, tasks, state) {
  const pType = project.projectType || 'POLIPASTO';
  const isHoist = pType === 'POLIPASTO';
  const statusFilter = state.projectTaskFilter || 'ALL';
  const query = String(state.projectTaskSearch || '').trim();
  const hideCertified = isHoist && !!state.projectHideCertified;
  const sortDesc = isHoist && !!state.projectSortSecondDateDesc;

  const activeLabels = [];
  if (statusFilter === 'PENDING') activeLabels.push('Pendientes');
  else if (statusFilter === 'IN_PROGRESS') activeLabels.push(isHoist ? '50%' : 'En progreso');
  else if (statusFilter === 'COMPLETED') activeLabels.push('Completadas');
  if (hideCertified) activeLabels.push('Ocultando completadas');
  if (sortDesc) activeLabels.push('Ordenado por 2ª fecha ↓');
  if (query) activeLabels.push(`"${query}"`);

  if (activeLabels.length === 0) return '';

  const filtered = filterProjectTasksForUi({
    tasks,
    projectType: pType,
    searchQuery: query,
    statusFilter,
    hideCertified,
    sortBySecondDateDesc: sortDesc,
  });

  return `
    <div class="proj-filter-banner" role="status">
      <div class="proj-filter-banner-text">
        <strong>Mostrando ${filtered.length} de ${tasks.length}</strong>
        <span> · ${esc(activeLabels.join(' · '))}</span>
      </div>
      <button type="button" class="proj-filter-clear-btn" data-action="clear-project-filters">Limpiar</button>
    </div>
  `;
}

function renderProjectDetail(state, project, actions) {
  const allProjectTasks = state.tasksByProject[project.id] || [];
  const tasks = allProjectTasks.filter((t) => !t.deleted);
  const trashedTasks = allProjectTasks.filter((t) => t.deleted);
  const pType = project.projectType || 'POLIPASTO';
  const typeMeta = PROJECT_TYPES[pType] || PROJECT_TYPES.POLIPASTO;
  const visual = projectVisualMeta(pType);
  const role = effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid);
  const isAdmin = role === 'OWNER' || role === 'ADMIN';
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  const isSupervisor = role === 'SUPERVISOR';
  const canEdit = role !== 'VIEWER';
  const summary = computeProjectSummary(tasks, pType);
  const effectivePct = tasks.length > 0 ? summary.progressPercent : Number(project.progressPercent || 0);
  const displayPct = formatAppPercent(effectivePct);
  const isComplete = summary.totalTasks > 0 && effectivePct >= 99.9;
  const accentColor = isComplete ? 'var(--primary)' : visual.accent;

  const isHoist = pType === 'POLIPASTO';
  const statusFilter = state.projectTaskFilter || 'ALL';
  const countPending = tasks.filter((t) => Number(t.progressPercent || 0) === 0).length;
  const countInProg = tasks.filter((t) => {
    const pct = Number(t.progressPercent || 0);
    const done = !!t.secondPartDate && t.hoistResult !== 'NO_CERTIFICADO';
    return isHoist ? !done && pct > 0 && pct < 100 : pct > 0 && pct < 100;
  }).length;
  const countComp = tasks.filter((t) => {
    const pct = Number(t.progressPercent || 0);
    const done = !!t.secondPartDate && t.hoistResult !== 'NO_CERTIFICADO';
    return isHoist ? done : pct >= 100;
  }).length;

  const headerBreakdown = (() => {
    if (isHoist) {
      const cert = tasks.filter((t) => !!t.secondPartDate && t.hoistResult !== 'NO_CERTIFICADO').length;
      const fail = tasks.filter((t) => !!t.secondPartDate && t.hoistResult === 'NO_CERTIFICADO').length;
      const half = tasks.filter((t) => t.hoistResult !== 'NO_CERTIFICADO' && Number(t.progressPercent || 0) > 0 && Number(t.progressPercent || 0) < 100).length;
      const pend = tasks.filter((t) => Number(t.progressPercent || 0) === 0).length;
      return `${cert} cert.${fail > 0 ? ` · ${fail} no cert.` : ''} · ${half} al 50% · ${pend} pend.`;
    }
    const unitWord = summary.totalTasks === 1 ? typeMeta.unitSingular : typeMeta.unitPlural;
    return pType === 'REPARACION'
      ? `${summary.completedSteps}/${summary.totalSteps} etapas globales · ${summary.totalTasks} ${unitWord}`
      : `${summary.completedSteps}/${summary.totalSteps} partes globales · ${summary.totalTasks} ${unitWord}`;
  })();

  const roleLockNote = !canEdit
    ? '🔒 Invitado · Solo lectura'
    : isSupervisor
    ? '🔒 Supervisor · Aprueba ingresos'
    : !isAdmin
    ? '🔒 Técnico · Marca avances'
    : !isPlatinum
    ? '🔒 Admin Gold · Sin crear/borrar'
    : '';

  const fabLabel = pType === 'REPARACION' ? '＋ Agregar Pala' : '＋ Agregar Turbinas';

  return `
    <div class="list-stack" style="padding-bottom:68px;">
      <div class="proj-detail-topbar">
        <button type="button" class="icon-btn" style="flex-shrink:0;" data-action="back-projects" aria-label="Volver a proyectos">←</button>
        <div class="proj-detail-title-wrap">
          <div class="proj-detail-title">${esc(project.name)}</div>
          <div class="proj-detail-sub">${esc(typeMeta.title)}${project.code ? ` · Cód. ${esc(project.code)}` : ''}</div>
        </div>
        <div style="display:flex;align-items:center;gap:5px;flex-shrink:0;">
          <button type="button" class="icon-btn" data-action="go-attendance-project" data-id="${esc(project.id)}" title="Asistencia de este proyecto" aria-label="Asistencia">🕒</button>
          <button type="button" class="icon-btn" data-action="manage-team" data-id="${esc(project.id)}" title="Equipo y permisos" aria-label="Equipo">👥</button>
          ${isAdmin ? `<button type="button" class="icon-btn" data-action="edit-project" data-id="${esc(project.id)}" title="Editar proyecto" aria-label="Editar">✏️</button>` : ''}
          ${isPlatinum ? `<button type="button" class="icon-btn" style="color:var(--error);" data-action="trash-project" data-id="${esc(project.id)}" title="Mover a papelera" aria-label="Mover a papelera">🗑️</button>` : ''}
        </div>
      </div>

      <div class="card">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
          <div style="flex:1;min-width:0;display:flex;flex-direction:column;gap:6px;">
            <div style="display:flex;align-items:center;gap:5px;flex-wrap:wrap;">
              <span class="badge" style="background:${visual.bg};color:${visual.accent};">${visual.icon} ${esc(typeMeta.shortLabel.toUpperCase())}</span>
              ${project.displaced ? `<span class="badge badge-viaje">Desplazado</span>` : ''}
              <span class="badge">${esc(COLLABORATOR_ROLES[role]?.shortLabel || 'Invitado')}</span>
            </div>
            <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
              <span style="font-size:32px;font-weight:800;font-variant-numeric:tabular-nums;line-height:1.05;">${esc(displayPct)}</span>
              <button type="button" class="btn btn-tonal btn-sm" data-action="compose-hoist-email" data-id="${esc(project.id)}" title="Redactar correo de avance">✉️ Reporte</button>
              ${pType === 'REPARACION' ? `<button type="button" class="btn btn-tonal btn-sm" data-action="open-repair-excel" data-id="${esc(project.id)}" title="Exportar Excel profesional de avance">📊 Excel Avance</button>` : ''}
            </div>
            <div class="muted" style="font-weight:600;">${esc(headerBreakdown)}</div>
            ${
              project.siteName || project.startDate || project.endDate
                ? `<div class="muted">${esc([project.siteName, (project.startDate || project.endDate) ? `${formatIsoDateShortDisplay(project.startDate) || '—'} a ${formatIsoDateShortDisplay(project.endDate) || '—'}` : ''].filter(Boolean).join(' · '))}</div>`
                : ''
            }
          </div>
          ${renderCircularGauge(effectivePct, accentColor, 76, 8, 15)}
        </div>
        <div class="progress-track" style="height:9px;margin-top:12px;">
          <div class="progress-fill" style="width:${Math.round(effectivePct)}%;background:${accentColor};"></div>
        </div>
        ${
          isPlatinum && trashedTasks.length > 0
            ? `<div style="margin-top:10px;display:flex;justify-content:flex-end;">
                <button type="button" class="btn btn-secondary btn-sm" data-action="restore-tasks" data-id="${esc(project.id)}">🗑️ Papelera unidades (${trashedTasks.length})</button>
              </div>`
            : ''
        }
      </div>

      ${roleLockNote ? `<div class="role-lock-pill">${esc(roleLockNote)}</div>` : ''}

      ${
        tasks.length > 0
          ? `<div class="list-stack" id="proj-tasks-controls" style="gap:7px;">
              <div class="proj-search-box">
                <span class="proj-search-icon">🔍</span>
                <input class="input" id="proj-task-search" type="search" value="${esc(state.projectTaskSearch || '')}" placeholder="${pType === 'REPARACION' ? 'Buscar turbina o pala…' : 'Buscar turbina (ej. WTG A02)…'}" />
                <button type="button" class="proj-search-clear" id="proj-task-clear" style="display:${state.projectTaskSearch ? 'inline-flex' : 'none'};" aria-label="Limpiar búsqueda">✕</button>
              </div>
              <div class="chips-scroll">
                <button type="button" class="chip ${statusFilter === 'ALL' ? 'selected' : ''}" data-action="filter-task-status" data-status="ALL">Todos (${tasks.length})</button>
                <button type="button" class="chip ${statusFilter === 'PENDING' ? 'selected' : ''}" data-action="filter-task-status" data-status="PENDING">Pendientes (${countPending})</button>
                <button type="button" class="chip ${statusFilter === 'IN_PROGRESS' ? 'selected' : ''}" data-action="filter-task-status" data-status="IN_PROGRESS">${isHoist ? '50%' : 'En progreso'} (${countInProg})</button>
                <button type="button" class="chip ${statusFilter === 'COMPLETED' ? 'selected' : ''}" data-action="filter-task-status" data-status="COMPLETED">Completadas (${countComp})</button>
                ${
                  isHoist
                    ? `<button type="button" class="chip proj-filter-chip ${state.projectHideCertified ? 'selected' : ''}" data-action="toggle-hide-certified" aria-pressed="${state.projectHideCertified ? 'true' : 'false'}">${state.projectHideCertified ? `👁️ Ocultas (${countComp})` : `🙈 Ocultar comp. (${countComp})`}</button>
                       <button type="button" class="chip proj-filter-chip ${state.projectSortSecondDateDesc ? 'selected' : ''}" data-action="toggle-sort-second-date" aria-pressed="${state.projectSortSecondDateDesc ? 'true' : 'false'}"><svg class="sort-hoist-svg ${state.projectSortSecondDateDesc ? 'is-desc' : ''}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m3 16 4 4 4-4"/><path d="M7 20V4"/><path d="m21 8-4-4-4 4"/><path d="M17 4v16"/></svg> ${state.projectSortSecondDateDesc ? '2ª fecha ↓' : 'Ordenar 2ª fecha'}</button>`
                    : ''
                }
              </div>
            </div>`
          : ''
      }

      <div id="proj-filter-banner-wrap">
        ${tasks.length > 0 ? renderProjectFilterBannerHtml(project, tasks, state) : ''}
      </div>

      <div id="proj-tasks-list" class="list-stack">
        ${buildFilteredTasksMarkup(project, tasks, canEdit, isPlatinum, state)}
      </div>

      ${
        isPlatinum
          ? `<button type="button" class="proj-fab" data-action="add-tasks" data-id="${esc(project.id)}">${fabLabel}</button>`
          : ''
      }
    </div>
  `;
}

function renderTaskCard(project, task, canEdit, isPlatinum, state = null) {
  const isHoist = (project.projectType || 'POLIPASTO') === 'POLIPASTO';
  const pct = Number(task.progressPercent || 0);
  if (isHoist) {
    const failed = !!task.secondPartDate && task.hoistResult === 'NO_CERTIFICADO';
    const certified = !!task.secondPartDate && task.hoistResult !== 'NO_CERTIFICADO';
    const badgeCls = failed ? 'badge-red' : certified || pct >= 100 ? 'badge-green' : pct >= 50 || task.firstPartDate ? 'badge-amber' : '';
    const statusText = failed ? 'No certificado' : certified || pct >= 100 ? 'Certificado' : pct >= 50 || task.firstPartDate ? '50% (1ª parte)' : 'Pendiente';
    const p1Done = !!String(task.firstPartDate || '').trim();
    const p2Done = !!String(task.secondPartDate || '').trim();
    const voiceNotes = state?.voiceNotesByTask?.[task.id] || [];
    const role = state ? effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid) : 'EDITOR';
    const canModerateNotes = isPlatinum || role === 'ADMIN' || role === 'OWNER' || role === 'SUPERVISOR';
    const currentEmail = normalizeEmail(state?.userEmail);
    const isRecThis =
      activeVoiceRecorder &&
      activeVoiceRecorder.projectId === project.id &&
      activeVoiceRecorder.taskId === task.id &&
      !activeVoiceRecorder.saving;
    const isSavingThis =
      activeVoiceRecorder &&
      activeVoiceRecorder.projectId === project.id &&
      activeVoiceRecorder.taskId === task.id &&
      !!activeVoiceRecorder.saving;
    const showVoicePanel = canEdit || voiceNotes.length > 0;
    return `
      <div class="card hoist-card" data-task-id="${esc(task.id)}" style="padding:12px;">
        <div class="row-between" style="gap:6px;">
          <div style="display:flex;align-items:center;gap:7px;flex-wrap:wrap;min-width:0;flex:1;">
            <span style="font-weight:800;font-size:15.5px;">${esc(task.title)}</span>
            <button type="button" class="badge hoist-status-badge ${badgeCls}" ${canEdit && p2Done ? `data-action="tap-hoist-status" data-project="${esc(project.id)}" data-task="${esc(task.id)}"` : ''} style="border:none;">${statusText}</button>
            ${task._hasPendingWrites ? `<span class="badge badge-standby">⏳</span>` : ''}
          </div>
          <div style="display:flex;align-items:center;gap:4px;flex-shrink:0;">
            ${canEdit ? `<button type="button" class="icon-btn" style="min-width:36px;height:36px;padding:0;" data-action="edit-hoist-task" data-project="${esc(project.id)}" data-task="${esc(task.id)}" title="Fecha manual / editar" aria-label="Fecha manual">📅</button>` : ''}
            ${isPlatinum ? `<button type="button" class="icon-btn" style="min-width:36px;height:36px;padding:0;color:var(--error);" data-action="trash-task" data-project="${esc(project.id)}" data-task="${esc(task.id)}" title="Mover a papelera" aria-label="Eliminar">🗑️</button>` : ''}
          </div>
        </div>
        ${task.subtitle ? `<div class="muted" style="margin-top:2px;">${esc(task.subtitle)}</div>` : ''}
        <div class="hoist-dates-row">
          <button type="button" class="hoist-date-btn ${p1Done ? 'is-done-p1' : ''}" ${!canEdit ? 'disabled' : ''} data-action="toggle-hoist-p1" data-project="${esc(project.id)}" data-task="${esc(task.id)}">
            <span style="font-size:16px;flex-shrink:0;">${p1Done ? '☑️' : '☐'}</span>
            <div style="min-width:0;flex:1;">
              <div class="clock-tile-label">Fecha 1ª parte</div>
              <div class="clock-tile-time" style="${p1Done ? 'color:var(--tertiary);' : ''}">${esc(p1Done ? task.firstPartDate : 'Marcar (50%)')}</div>
            </div>
          </button>
          <button type="button" class="hoist-date-btn ${p2Done ? (failed ? 'is-failed' : 'is-done-p2') : ''}" ${!canEdit ? 'disabled' : ''} data-action="tap-hoist-p2" data-project="${esc(project.id)}" data-task="${esc(task.id)}">
            <span style="font-size:16px;flex-shrink:0;">${p2Done ? '☑️' : '☐'}</span>
            <div style="min-width:0;flex:1;">
              <div class="clock-tile-label">Fecha 2ª parte</div>
              <div class="clock-tile-time" style="${p2Done ? (failed ? 'color:var(--error);' : 'color:var(--primary);') : ''}">${esc(p2Done ? task.secondPartDate : 'Marcar 2ª parte')}</div>
            </div>
          </button>
        </div>
        <button type="button" class="obs-strip ${task.observation ? 'has-text' : ''}" ${!canEdit ? 'disabled' : ''} data-action="edit-hoist-obs" data-project="${esc(project.id)}" data-task="${esc(task.id)}">
          <span>📝</span>
          <span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(task.observation || (canEdit ? 'Observación (opcional)…' : 'Sin observación'))}</span>
        </button>
        ${
          showVoicePanel
            ? `<div class="voice-notes-panel">
                <div class="row-between" style="gap:6px;">
                  <span class="voice-notes-title">🎙️ Notas de voz (${voiceNotes.length})</span>
                  ${
                    canEdit
                      ? isSavingThis
                        ? `<span class="badge badge-standby">Guardando audio…</span>`
                        : isRecThis
                        ? `<div style="display:flex;align-items:center;gap:5px;flex-wrap:wrap;justify-content:flex-end;">
                             <span class="badge badge-rejected" id="voice-rec-timer">● ${esc(formatVoiceDurationShort(Date.now() - activeVoiceRecorder.startedAt))} / 1:30</span>
                             <button type="button" class="btn btn-primary btn-sm" data-action="voice-save" data-project="${esc(project.id)}" data-task="${esc(task.id)}">Guardar</button>
                             <button type="button" class="btn btn-secondary btn-sm" data-action="voice-cancel" data-project="${esc(project.id)}" data-task="${esc(task.id)}" aria-label="Cancelar grabación">✕</button>
                           </div>`
                        : `<button type="button" class="btn btn-tonal btn-sm" data-action="voice-record" data-project="${esc(project.id)}" data-task="${esc(task.id)}">🎤 Grabar voz</button>`
                      : ''
                  }
                </div>
                ${
                  voiceNotes.length === 0
                    ? `<div class="muted" style="font-size:11.5px;margin-top:4px;">Sin notas de voz todavía.</div>`
                    : `<div class="list-stack" style="gap:6px;margin-top:6px;">
                        ${voiceNotes
                          .map((note) => {
                            const canDelete =
                              canModerateNotes ||
                              (currentEmail && normalizeEmail(note.authorEmail) === currentEmail);
                            const safeMime = [
                              'audio/mp4',
                              'audio/webm',
                              'audio/webm;codecs=opus',
                              'audio/ogg',
                              'audio/aac',
                            ].includes(note.mimeType)
                              ? note.mimeType
                              : 'audio/mp4';
                            return `
                              <div class="voice-note-item">
                                <div class="row-between" style="gap:6px;">
                                  <div style="min-width:0;flex:1;font-size:11.5px;">
                                    <strong>${esc(note.authorName || note.authorEmail || 'Equipo')}</strong>
                                    <span class="muted"> · ${esc(formatVoiceDurationShort(note.durationMs))}${note.createdAtMillis ? ` · ${esc(formatVoiceNoteTimestamp(note.createdAtMillis))}` : ''}</span>
                                    ${note._hasPendingWrites ? ` <span class="badge badge-standby">⏳</span>` : ''}
                                  </div>
                                  ${
                                    canDelete
                                      ? `<button type="button" class="cl-log-del-btn" data-action="voice-delete" data-project="${esc(project.id)}" data-task="${esc(task.id)}" data-note="${esc(note.id)}" aria-label="Eliminar nota de voz">🗑️</button>`
                                      : ''
                                  }
                                </div>
                                <audio class="voice-note-audio" controls preload="none" src="data:${esc(safeMime)};base64,${esc(note.audioBase64)}"></audio>
                              </div>
                            `;
                          })
                          .join('')}
                      </div>`
                }
              </div>`
            : ''
        }
      </div>
    `;
  }

  const stages = task.stages || [];
  const pType = project.projectType || 'REPARACION';
  const visual = projectVisualMeta(pType);
  const isCleaning = pType === 'LIMPIEZA';
  const isRepair = pType === 'REPARACION';
  const isExpanded = !isCleaning || (state?.expandedCleaningTaskIds || []).includes(task.id);
  const completedCount = stages.filter((s) => s.completed).length;
  const displayPct = isRepair ? resolvedRepairReportedPercent(task) : pct;
  const hasUnitCalibrated = isRepair &&
    (normalizeOptionalPercent(task.calibratedProgressPercent) != null || resolvedRepairDateCalibratedPercent(task) != null);
  const preRepairDays = isRepair ? normalizeStageWorkDays(task.preRepairWorkDays) : [];
  const cardAccent = displayPct >= 100 ? 'var(--primary)' : visual.accent;
  const roleForRepair = effectiveRoleForProject(project, state?.capabilities, state?.userEmail, state?.userUid);
  const isAdminRepair = roleForRepair === 'OWNER' || roleForRepair === 'ADMIN';
  const tierForRepair = state?.capabilities?.effectiveAdminTier || adminTierForEmail(project, state?.userEmail || '');
  const canManageRepairDates = isRepair && isAdminRepair && tierForRepair !== 'CORPORATE';
  const pctLabelText = hasUnitCalibrated
    ? `${completedCount}/${stages.length} completadas · ${displayPct}% (Calibrado; calc: ${pct}%)`
    : `${completedCount}/${stages.length} completadas · ${pct}%`;

  return `
    <div class="card checklist-card ${isExpanded ? 'is-expanded' : ''}" data-task-id="${esc(task.id)}" style="padding:13px;">
      <div class="row-between" style="gap:8px;">
        <button type="button" style="flex:1;min-width:0;text-align:left;padding:0;display:flex;flex-direction:column;gap:2px;" data-action="toggle-cleaning-task" data-task="${esc(task.id)}">
          <div style="display:flex;align-items:center;gap:6px;">
            <span style="font-weight:800;font-size:15.5px;">${esc(task.title)}</span>
            ${task._hasPendingWrites ? `<span class="badge badge-standby">⏳</span>` : ''}
          </div>
          ${task.subtitle ? `<div class="muted">${esc(task.subtitle)}</div>` : ''}
          <div style="font-size:12px;font-weight:700;color:${cardAccent};font-variant-numeric:tabular-nums;">${pctLabelText}</div>
          ${
            isRepair && preRepairDays.length > 0
              ? `<div class="muted" style="font-size:11px;">🛠️ Trabajos previos: ${preRepairDays.length} día(s) (${esc(preRepairDays[0].date)})</div>`
              : ''
          }
        </button>
        <div style="display:flex;align-items:center;gap:4px;flex-shrink:0;">
          ${renderCircularGauge(displayPct, cardAccent, 44, 5, 11)}
          ${
            isCleaning
              ? `<button type="button" class="icon-btn chk-chevron-btn ${isExpanded ? 'is-expanded' : ''}" style="min-width:36px;height:36px;padding:0;background:transparent;" data-action="toggle-cleaning-task" data-task="${esc(task.id)}" aria-label="${isExpanded ? 'Contraer' : 'Expandir'}">▼</button>`
              : ''
          }
          ${
            isPlatinum && isRepair
              ? `<button type="button" class="icon-btn" style="min-width:36px;height:36px;padding:0;background:transparent;color:var(--primary);" data-action="edit-repair-blade" data-project="${esc(project.id)}" data-task="${esc(task.id)}" title="Editar datos de la pala" aria-label="Editar ${esc(task.title)}">✏️</button>`
              : ''
          }
          ${
            isPlatinum
              ? `<button type="button" class="icon-btn" style="min-width:36px;height:36px;padding:0;background:transparent;color:var(--error);" data-action="trash-task" data-project="${esc(project.id)}" data-task="${esc(task.id)}" aria-label="Mover a papelera">🗑️</button>`
              : ''
          }
        </div>
      </div>
      <div class="progress-track" style="height:6px;margin-top:8px;">
        <div class="progress-fill" style="width:${displayPct}%;background:${cardAccent};"></div>
      </div>
      ${
        isExpanded
          ? `<div style="margin-top:8px;border-top:1px solid var(--outline-variant);padding-top:6px;">
              <div class="chk-stage-list">
                ${stages
                  .map((st, idx) => {
                    const wd = normalizeStageWorkDays(st.workDays);
                    const notedWd = wd.filter((x) => !!x.note);
                    const latestNote = notedWd[notedWd.length - 1];
                    const stCal = normalizeOptionalPercent(st.calibratedPercent);
                    return `
                      <div style="display:flex;flex-direction:column;">
                        <div style="display:flex;align-items:center;gap:4px;">
                          <button type="button" class="chk-stage-row" style="flex:1;min-width:0;" ${!canEdit ? 'disabled' : ''} data-action="toggle-stage" data-project="${esc(project.id)}" data-task="${esc(task.id)}" data-stage="${idx}">
                            <span class="chk-box ${st.completed ? 'checked' : ''}">${st.completed ? '✓' : ''}</span>
                            <span class="chk-stage-name ${st.completed ? 'checked' : ''}">${esc(st.name)}</span>
                            ${isRepair && stCal != null ? `<span class="repair-stage-pill repair-pill-done">${stCal}%</span>` : ''}
                            ${wd.length > 0 ? `<span class="repair-stage-pill repair-pill-worked">${wd.length}d</span>` : ''}
                            ${!st.completed && st.plannedDate ? `<span class="repair-stage-pill repair-pill-planned">${esc(st.plannedDate.slice(0, 5))}</span>` : ''}
                            ${st.completed && st.completedDate ? `<span style="font-size:11px;font-weight:700;color:${cardAccent};font-variant-numeric:tabular-nums;flex-shrink:0;">${esc(st.completedDate.slice(0, 5))}</span>` : ''}
                          </button>
                          ${
                            canManageRepairDates
                              ? `<button type="button" class="icon-btn" style="min-width:38px;height:38px;padding:0;background:transparent;color:var(--primary);" data-action="open-repair-stage-calendar" data-project="${esc(project.id)}" data-task="${esc(task.id)}" data-stage="${idx}" title="Calendario y fechas (Platinum/Gold)" aria-label="Calendario de ${esc(st.name)}">📅</button>`
                              : ''
                          }
                          ${
                            isPlatinum && stages.length > 1
                              ? `<button type="button" class="icon-btn" style="min-width:34px;height:34px;padding:0;background:transparent;color:var(--text-muted);" data-action="remove-stage" data-project="${esc(project.id)}" data-task="${esc(task.id)}" data-stage="${idx}" aria-label="Quitar ${esc(st.name)}">✕</button>`
                              : ''
                          }
                        </div>
                        ${
                          isRepair && latestNote
                            ? `<div class="muted" style="font-size:11px;padding:0 8px 4px 36px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">📝 ${esc(latestNote.date)}: ${esc(latestNote.note)}${notedWd.length > 1 ? ` (+${notedWd.length - 1} más)` : ''}</div>`
                            : ''
                        }
                      </div>`;
                  })
                  .join('')}
              </div>
              ${
                canManageRepairDates
                  ? `<button type="button" class="btn btn-secondary btn-sm btn-block" style="margin-top:8px;" data-action="open-repair-calibration" data-project="${esc(project.id)}" data-task="${esc(task.id)}">🎛️ Trabajos previos y calibración %</button>`
                  : ''
              }
              ${
                isPlatinum && stages.length < 30
                  ? `<button type="button" class="btn btn-secondary btn-sm btn-block" style="margin-top:8px;" data-action="add-custom-stage" data-project="${esc(project.id)}" data-task="${esc(task.id)}">＋ ${isCleaning ? 'Agregar parte' : 'Agregar etapa'}</button>`
                  : ''
              }
              <button type="button" class="obs-strip ${task.observation ? 'has-text' : ''}" ${!canEdit ? 'disabled' : ''} data-action="edit-stage-obs" data-project="${esc(project.id)}" data-task="${esc(task.id)}">
                <span>📝</span>
                <span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(task.observation || (canEdit ? 'Observación (opcional)…' : 'Sin observación'))}</span>
              </button>
            </div>`
          : ''
      }
    </div>
  `;
}

export function bindProjectEvents(root, state, { setState }) {
  const searchInput = root.querySelector('#proj-task-search');
  const clearBtn = root.querySelector('#proj-task-clear');
  const listWrap = root.querySelector('#proj-tasks-list');
  const bannerWrap = root.querySelector('#proj-filter-banner-wrap');

  if (searchInput && listWrap) {
    searchInput.addEventListener('input', () => {
      state.projectTaskSearch = searchInput.value;
      if (clearBtn) clearBtn.style.display = searchInput.value ? 'inline-flex' : 'none';
      const activeProjects = state.projects.filter((p) => !p.deleted);
      const project = activeProjects.find((p) => p.id === state.selectedProjectId);
      if (!project) return;
      const tasks = (state.tasksByProject[project.id] || []).filter((t) => !t.deleted);
      const role = effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid);
      const isPlatinum = !!state.capabilities?.isPlatinumEffective;
      const canEdit = role !== 'VIEWER';
      if (bannerWrap) bannerWrap.innerHTML = renderProjectFilterBannerHtml(project, tasks, state);
      listWrap.innerHTML = buildFilteredTasksMarkup(project, tasks, canEdit, isPlatinum, state);
    });
  }
  if (clearBtn && searchInput) {
    clearBtn.onclick = () => {
      searchInput.value = '';
      setState({ projectTaskSearch: '' });
    };
  }

  if (state.showInventoryView) {
    bindInventoryEvents(root, () => state, { setState });
    return;
  }

  root.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-action]');
    if (!btn) return;
    const action = btn.dataset.action;

    if (action === 'open-inventory') {
      setState({ showInventoryView: true, selectedInventoryCategory: null, inventorySearch: '' });
      return;
    }

    if (action === 'project-card-menu') {
      e.stopPropagation();
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      if (p) openProjectCardMenuModal(p, state, setState);
      return;
    }

    if (action === 'filter-project-type') {
      setState({ projectTypeFilter: btn.dataset.type });
    } else if (action === 'filter-task-status') {
      const prevRects = captureTaskCardRects(root);
      setState({ projectTaskFilter: btn.dataset.status || 'ALL' });
      animateFlippedTaskCards(prevRects, false);
    } else if (action === 'toggle-hide-certified') {
      const nowMs = Date.now();
      if (nowMs - lastProjectFilterToggleAt < 220) return;
      lastProjectFilterToggleAt = nowMs;
      const prevRects = captureTaskCardRects(root);
      const nextHide = !state.projectHideCertified;
      setState({ projectHideCertified: nextHide });
      animateFlippedTaskCards(prevRects, true);
      showToast(nextHide ? 'Ocultando unidades completadas' : 'Mostrando unidades completadas');
    } else if (action === 'toggle-sort-second-date') {
      const nowMs = Date.now();
      if (nowMs - lastProjectFilterToggleAt < 220) return;
      lastProjectFilterToggleAt = nowMs;
      const prevRects = captureTaskCardRects(root);
      const nextSort = !state.projectSortSecondDateDesc;
      setState({ projectSortSecondDateDesc: nextSort });
      animateFlippedTaskCards(prevRects, true);
      showToast(nextSort ? 'Ordenado por 2ª fecha (más recientes primero)' : 'Orden original restaurado');
    } else if (action === 'clear-project-filters') {
      const prevRects = captureTaskCardRects(root);
      setState({
        projectTaskSearch: '',
        projectTaskFilter: 'ALL',
        projectHideCertified: false,
        projectSortSecondDateDesc: false,
      });
      animateFlippedTaskCards(prevRects, true);
      showToast('Filtros restablecidos');
    } else if (action === 'open-project') {
      setState({
        selectedProjectId: btn.dataset.id,
        expandedCleaningTaskIds: [],
        projectTaskSearch: '',
        projectTaskFilter: 'ALL',
        projectHideCertified: false,
        projectSortSecondDateDesc: false,
      });
    } else if (action === 'back-projects') {
      cancelActiveVoiceRecorder();
      setState({
        selectedProjectId: null,
        expandedCleaningTaskIds: [],
        projectTaskSearch: '',
        projectTaskFilter: 'ALL',
      });
    } else if (action === 'toggle-cleaning-task') {
      const taskId = btn.dataset.task;
      const cur = state.expandedCleaningTaskIds || [];
      setState({
        expandedCleaningTaskIds: cur.includes(taskId)
          ? cur.filter((id) => id !== taskId)
          : [...cur, taskId],
      });
    } else if (action === 'go-attendance-project') {
      setState({ selectedAttendanceProjectId: btn.dataset.id, activeTab: 'attendance' });
    } else if (action === 'new-project') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede crear proyectos');
      openNewProjectModal();
    } else if (action === 'launch-drone-app') {
      const ua = typeof navigator !== 'undefined' ? navigator.userAgent || '' : '';
      if (/android/i.test(ua)) {
        window.location.href =
          'intent:#Intent;package=com.coreinsight.drone;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;end';
      } else {
        showToast('Disponible en Android para abrir CoreInsight Drone (com.coreinsight.drone).');
      }
    } else if (action === 'edit-project') {
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      if (p) openEditProjectModal(p);
    } else if (action === 'trash-project') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede enviar a papelera');
      const id = btn.dataset.id;
      openTrashProjectConfirmModal(id, setState);
    } else if (action === 'open-trash') {
      openTrashProjectsModal(state);
    } else if (action === 'manage-team') {
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      if (p) openTeamModal(p, state);
    } else if (action === 'add-tasks') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede agregar unidades');
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      if (p) openAddTasksModal(p);
    } else if (action === 'compose-hoist-email') {
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      if (p) openHoistEmailModal(p, (state.tasksByProject[p.id] || []).filter((t) => !t.deleted), state);
    } else if (action === 'toggle-hoist-p1') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) {
        const nextP1 = t.firstPartDate ? '' : todayDdMmYyyy();
        const nextP2 = nextP1 ? (t.secondPartDate || '') : '';
        const nextRes = nextP2 ? (t.hoistResult || '') : '';
        try {
          await updateHoistTask(p, t, {
            firstPartDate: nextP1,
            secondPartDate: nextP2,
            hoistResult: nextRes,
            observation: t.observation || '',
          });
        } catch (err) {
          showToast(err.message);
        }
      }
    } else if (action === 'tap-hoist-p2') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) {
        if (!t.secondPartDate) {
          openHoistCertificationModal(p, t, todayDdMmYyyy());
        } else {
          try {
            await updateHoistTask(p, t, {
              firstPartDate: t.firstPartDate || '',
              secondPartDate: '',
              hoistResult: '',
              observation: t.observation || '',
            });
          } catch (err) {
            showToast(err.message);
          }
        }
      }
    } else if (action === 'tap-hoist-status') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t && t.secondPartDate) {
        openHoistCertificationModal(p, t, t.secondPartDate);
      }
    } else if (action === 'edit-hoist-task') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) openEditHoistModal(p, t);
    } else if (action === 'edit-hoist-obs') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) openEditHoistObservationModal(p, t);
    } else if (action === 'voice-record') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) startHoistVoiceRecording(p, t, state, setState);
    } else if (action === 'voice-save') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) stopAndSaveHoistVoiceRecording(p, t, state, setState);
    } else if (action === 'voice-cancel') {
      cancelActiveVoiceRecorder(setState);
    } else if (action === 'voice-delete') {
      const pid = btn.dataset.project;
      const tid = btn.dataset.task;
      const nid = btn.dataset.note;
      if (!pid || !tid || !nid) return;
      openModal(
        'Eliminar nota de voz',
        `<div class="list-stack">
          <p style="margin:0;">¿Eliminar esta nota de voz del polipasto?</p>
          <div class="row-between" style="gap:10px;">
            <button type="button" class="btn btn-secondary" style="flex:1;" id="vn-del-cancel">Cancelar</button>
            <button type="button" class="btn btn-danger" style="flex:1;" id="vn-del-confirm">Eliminar</button>
          </div>
        </div>`,
        (body, close) => {
          body.querySelector('#vn-del-cancel').onclick = close;
          body.querySelector('#vn-del-confirm').onclick = async () => {
            try {
              await deleteTaskVoiceNote({ projectId: pid, taskId: tid, noteId: nid });
              close();
              showToast('Nota de voz eliminada');
            } catch (err) {
              showToast(err.message || 'No se pudo eliminar la nota de voz');
            }
          };
        }
      );
    } else if (action === 'open-repair-excel') {
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      if (p) {
        const pTasks = (state.tasksByProject[p.id] || []).filter((t) => !t.deleted);
        openRepairProgressExcelModal(p, pTasks);
      }
    } else if (action === 'open-repair-stage-calendar') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      const idx = Number(btn.dataset.stage);
      if (p && t && t.stages?.[idx]) {
        const roleNow = effectiveRoleForProject(p, state.capabilities, state.userEmail, state.userUid);
        const effTierNow = state.capabilities?.effectiveAdminTier || adminTierForEmail(p, state.userEmail || '');
        if ((roleNow !== 'OWNER' && roleNow !== 'ADMIN') || effTierNow === 'CORPORATE') {
          return showToast('Solo Administrativo Platinum o Gold puede editar fechas y calendario de reparación');
        }
        openRepairStageCalendarModal(p, t, idx);
      }
    } else if (action === 'open-repair-calibration') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) {
        const roleNow = effectiveRoleForProject(p, state.capabilities, state.userEmail, state.userUid);
        const effTierNow = state.capabilities?.effectiveAdminTier || adminTierForEmail(p, state.userEmail || '');
        if ((roleNow !== 'OWNER' && roleNow !== 'ADMIN') || effTierNow === 'CORPORATE') {
          return showToast('Solo Administrativo Platinum o Gold puede calibrar porcentajes o registrar trabajos previos');
        }
        openRepairCalibrationModal(p, t);
      }
    } else if (action === 'edit-stage-obs') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) openEditStageObservationModal(p, t);
    } else if (action === 'toggle-stage') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      const idx = Number(btn.dataset.stage);
      if (p && t && t.stages?.[idx]) {
        const todayStr = todayDdMmYyyy();
        const nextStages = t.stages.map((s, i) => {
          if (i !== idx) return s;
          const nextDone = !s.completed;
          return { ...s, completed: nextDone, completedDate: nextDone ? todayStr : '' };
        });
        try {
          await updateTaskStages(p, t, nextStages, t.observation);
        } catch (err) {
          showToast(err.message);
        }
      }
    } else if (action === 'add-custom-stage') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede agregar etapas o partes');
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) openAddCustomStageModal(p, t);
    } else if (action === 'remove-stage') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede eliminar etapas o partes');
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      const idx = Number(btn.dataset.stage);
      if (p && t && t.stages?.[idx] && t.stages.length > 1) {
        const stageName = t.stages[idx].name;
        openModal(
          p.projectType === 'LIMPIEZA' ? 'Eliminar área de limpieza' : 'Eliminar etapa de reparación',
          `<p class="muted">¿Seguro que deseas eliminar "<strong>${esc(stageName)}</strong>" de ${esc(t.title)}?</p>
           <div class="modal-actions-2">
             <button type="button" class="btn btn-secondary" id="rs-cancel">Cancelar</button>
             <button type="button" class="btn btn-danger" id="rs-confirm">Eliminar</button>
           </div>`,
          (body, close) => {
            body.querySelector('#rs-cancel').onclick = close;
            body.querySelector('#rs-confirm').onclick = async () => {
              const nextStages = t.stages.filter((_, i) => i !== idx);
              try {
                await updateTaskStages(p, t, nextStages, t.observation);
                close();
                showToast('Elemento eliminado');
              } catch (err) {
                showToast(err.message);
              }
            };
          }
        );
      }
    } else if (action === 'edit-repair-blade') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede editar datos de pala');
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) openEditBladeRepairModal(p, t);
    } else if (action === 'trash-task') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede eliminar unidades');
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p) {
        openModal(
          `Mover ${t?.title || 'unidad'} a la papelera`,
          `<p class="muted">Podrás restaurarlo desde la Papelera de unidades.</p>
           <div class="modal-actions-2">
             <button type="button" class="btn btn-secondary" id="tt-cancel">Cancelar</button>
             <button type="button" class="btn btn-danger" id="tt-confirm">Mover a papelera</button>
           </div>`,
          (body, close) => {
            body.querySelector('#tt-cancel').onclick = close;
            body.querySelector('#tt-confirm').onclick = async () => {
              try {
                await moveTaskToTrash(p, btn.dataset.task);
                close();
                showToast('Unidad movida a papelera');
              } catch (err) {
                showToast(err.message);
              }
            };
          }
        );
      }
    } else if (action === 'restore-tasks') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum tiene acceso a la papelera');
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      const trashed = (state.tasksByProject[btn.dataset.id] || []).filter((t) => t.deleted);
      if (p) {
        openModal(
          'Unidades en papelera',
          `<div class="list-stack">${trashed
            .map(
              (t) => `<div class="card-subtle row-between"><strong>${esc(t.title)}</strong><button class="btn btn-tonal btn-sm" data-restore-task="${esc(t.id)}">Restaurar</button></div>`
            )
            .join('')}</div>`,
          (body, close) => {
            body.querySelectorAll('[data-restore-task]').forEach((el) => {
              el.onclick = async () => {
                try {
                  await restoreTaskFromTrash(p, el.dataset.restoreTask);
                  close();
                  showToast('Unidad restaurada');
                } catch (err) {
                  showToast(err.message);
                }
              };
            });
          }
        );
      }
    }
  });
}

export function openTrashProjectsModal(state) {
  if (!state.capabilities?.isPlatinumEffective) {
    showToast('Solo Administrativo Platinum tiene acceso a la papelera');
    return;
  }
  const trashed = (state.projects || []).filter((p) => p.deleted);
  openModal(
    'Papelera de proyectos',
    trashed.length === 0
      ? '<div class="muted" style="text-align:center;padding:12px;">La papelera de proyectos está vacía.</div>'
      : `<div class="list-stack">${trashed
          .map(
            (p) => `<div class="card-subtle row-between">
              <div><strong>${esc(p.name)}</strong><div class="muted">${esc(p.code || '')}</div></div>
              <button class="btn btn-tonal btn-sm" data-restore-id="${esc(p.id)}">Restaurar</button>
            </div>`
          )
          .join('')}</div>`,
    (body, close) => {
      body.querySelectorAll('[data-restore-id]').forEach((el) => {
        el.onclick = async () => {
          try {
            await restoreProjectFromTrash(el.dataset.restoreId);
            close();
            showToast('Proyecto restaurado');
          } catch (err) {
            showToast(err.message);
          }
        };
      });
    }
  );
}

function openTrashProjectConfirmModal(projectId, setState) {
  openModal(
    'Mover a la papelera',
    `<p class="muted">¿Mover este proyecto a la papelera?</p>
     <div class="modal-actions-2">
       <button type="button" class="btn btn-secondary" id="tp-cancel">Cancelar</button>
       <button type="button" class="btn btn-danger" id="confirm-trash-proj">Mover a papelera</button>
     </div>`,
    (body, close) => {
      body.querySelector('#tp-cancel').onclick = close;
      body.querySelector('#confirm-trash-proj').onclick = async () => {
        try {
          await moveProjectToTrash(projectId);
          setState({ selectedProjectId: null });
          close();
          showToast('Proyecto movido a papelera');
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openProjectCardMenuModal(project, state, setState) {
  const role = effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid);
  const isAdmin = role === 'OWNER' || role === 'ADMIN';
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  openModal(
    project.name,
    `<div class="list-stack">
      <button type="button" class="btn btn-tonal btn-block" id="pm-team">👥 Equipo y permisos (${(project.memberEmails || []).length})</button>
      <button type="button" class="btn btn-secondary btn-block" id="pm-att">🕒 Marcar asistencia en proyecto</button>
      ${isAdmin ? `<button type="button" class="btn btn-secondary btn-block" id="pm-edit">✏️ Editar nombre / código / vigencia</button>` : ''}
      ${isPlatinum ? `<button type="button" class="btn btn-danger btn-block" id="pm-trash">🗑️ Mover a papelera</button>` : ''}
    </div>`,
    (body, close) => {
      body.querySelector('#pm-team').onclick = () => {
        close();
        openTeamModal(project, state);
      };
      body.querySelector('#pm-att').onclick = () => {
        close();
        setState({ selectedAttendanceProjectId: project.id, activeTab: 'attendance' });
      };
      body.querySelector('#pm-edit')?.addEventListener('click', () => {
        close();
        openEditProjectModal(project);
      });
      body.querySelector('#pm-trash')?.addEventListener('click', () => {
        close();
        openTrashProjectConfirmModal(project.id, setState);
      });
    }
  );
}

function openHoistCertificationModal(project, task, initialSecondDate) {
  const isoDefault = ddMmYyyyToIso(initialSecondDate) || ddMmYyyyToIso(todayDdMmYyyy());
  openModal(
    `Resultado · ${task.title}`,
    `<div class="list-stack">
      <div class="field" style="margin-bottom:4px;">
        <label>Fecha 2ª parte</label>
        <input class="input" type="date" id="hc-date" value="${esc(isoDefault)}" />
      </div>
      ${
        !task.firstPartDate
          ? `<div class="notice-box notice-box-warn">Como la 1ª parte no estaba marcada, se registrará automáticamente con esta misma fecha.</div>`
          : ''
      }
      <div style="font-size:13.5px;font-weight:700;">¿El polipasto aprobó la certificación?</div>
      <button type="button" class="btn btn-primary btn-block" id="hc-cert">✅ Certificado</button>
      <button type="button" class="btn btn-danger btn-block" id="hc-fail">❌ No certificado</button>
    </div>`,
    (body, close) => {
      const saveResult = async (resultCode) => {
        const picked = isoToDdMmYyyy(body.querySelector('#hc-date').value) || initialSecondDate || todayDdMmYyyy();
        const nextP1 = task.firstPartDate || picked;
        try {
          await updateHoistTask(project, task, {
            firstPartDate: nextP1,
            secondPartDate: picked,
            hoistResult: resultCode,
            observation: task.observation || '',
          });
          close();
          showToast(resultCode === 'CERTIFICADO' ? `${task.title} certificado` : `${task.title} marcado no certificado`);
        } catch (err) {
          showToast(err.message);
        }
      };
      body.querySelector('#hc-cert').onclick = () => saveResult('CERTIFICADO');
      body.querySelector('#hc-fail').onclick = () => saveResult('NO_CERTIFICADO');
    }
  );
}

function openAddCustomStageModal(project, task) {
  const isCleaning = project.projectType === 'LIMPIEZA';
  openModal(
    isCleaning ? 'Agregar parte a limpiar' : 'Agregar etapa de reparación',
    `<form id="acs-form">
      <div class="field">
        <label>${isCleaning ? 'Nombre de la parte' : 'Nombre de la etapa'}</label>
        <input class="input" id="acs-name" maxlength="80" placeholder="${isCleaning ? 'Ej. Escalera, Techo de nacelle' : 'Ej. Sellado, Gelcoat'}" required />
      </div>
      <button class="btn btn-primary btn-block" type="submit">Agregar</button>
    </form>`,
    (body, close) => {
      body.querySelector('#acs-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const name = body.querySelector('#acs-name').value.trim();
        if (!name) return;
        const nextStages = [
          ...(task.stages || []),
          { stageId: `st_${Date.now().toString(36)}`, name, completed: false, completedDate: '' },
        ];
        try {
          await updateTaskStages(project, task, nextStages, task.observation || '');
          close();
          showToast(`${name} agregado`);
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openNewProjectModal() {
  openModal(
    'Nuevo Proyecto',
    `<form id="new-proj-form">
      <div class="field"><label>Código obligatorio *</label><input class="input" id="np-code" placeholder="Ej. P-014" required /></div>
      <div class="field"><label>Nombre del proyecto *</label><input class="input" id="np-name" placeholder="Ej. Parque Eólico Sur" required /></div>
      <div class="field"><label>Parque / Ubicación</label><input class="input" id="np-site" placeholder="Ej. Zona Norte" /></div>
      <div class="field"><label>Tipo de trabajo</label>
        <select class="select" id="np-type">
          <option value="POLIPASTO">Certificación de Polipasto</option>
          <option value="REPARACION">Reparación de Palas</option>
          <option value="LIMPIEZA">Limpieza de Turbinas</option>
        </select>
      </div>
      <div class="grid-2">
        <div class="field"><label>Fecha inicio (opcional)</label><input class="input" type="date" id="np-start" /></div>
        <div class="field"><label>Fecha término (opcional)</label><input class="input" type="date" id="np-end" /></div>
      </div>
      <label class="card-subtle" style="display:flex;align-items:flex-start;gap:10px;margin-bottom:12px;cursor:pointer;">
        <input type="checkbox" id="np-displaced" style="margin-top:3px;" />
        <div>
          <strong style="font-size:13px;">Desplazado (fuera de casa)</strong>
          <div class="muted">Días sin marca = proyecto (0:00)</div>
        </div>
      </label>
      <button class="btn btn-primary btn-block" type="submit">Crear proyecto</button>
    </form>`,
    (body, close) => {
      body.querySelector('#new-proj-form').onsubmit = async (ev) => {
        ev.preventDefault();
        try {
          await createProject({
            code: body.querySelector('#np-code').value,
            name: body.querySelector('#np-name').value,
            siteName: body.querySelector('#np-site').value,
            projectType: body.querySelector('#np-type').value,
            displaced: !!body.querySelector('#np-displaced')?.checked,
            startDate: body.querySelector('#np-start')?.value || '',
            endDate: body.querySelector('#np-end')?.value || '',
          });
          close();
          showToast('Proyecto creado');
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openEditProjectModal(project) {
  openModal(
    'Editar Proyecto',
    `<form id="edit-proj-form">
      <div class="field"><label>Código *</label><input class="input" id="ep-code" value="${esc(project.code || '')}" required /></div>
      <div class="field"><label>Nombre *</label><input class="input" id="ep-name" value="${esc(project.name || '')}" required /></div>
      <div class="field"><label>Parque / Ubicación</label><input class="input" id="ep-site" value="${esc(project.siteName || '')}" /></div>
      <div class="grid-2">
        <div class="field"><label>Fecha inicio (opcional)</label><input class="input" type="date" id="ep-start" value="${esc(project.startDate || '')}" /></div>
        <div class="field"><label>Fecha término (opcional)</label><input class="input" type="date" id="ep-end" value="${esc(project.endDate || '')}" /></div>
      </div>
      <label class="card-subtle" style="display:flex;align-items:flex-start;gap:10px;margin-bottom:12px;cursor:pointer;">
        <input type="checkbox" id="ep-displaced" ${project.displaced ? 'checked' : ''} style="margin-top:3px;" />
        <div>
          <strong style="font-size:13px;">Desplazado (fuera de casa)</strong>
          <div class="muted">Días sin marca = proyecto (0:00)</div>
        </div>
      </label>
      <button class="btn btn-primary btn-block" type="submit">Guardar cambios</button>
    </form>`,
    (body, close) => {
      body.querySelector('#edit-proj-form').onsubmit = async (ev) => {
        ev.preventDefault();
        try {
          await updateProjectDetails(project.id, {
            code: body.querySelector('#ep-code').value,
            name: body.querySelector('#ep-name').value,
            siteName: body.querySelector('#ep-site').value,
            displaced: !!body.querySelector('#ep-displaced')?.checked,
            startDate: body.querySelector('#ep-start')?.value || '',
            endDate: body.querySelector('#ep-end')?.value || '',
          });
          close();
          showToast('Proyecto actualizado');
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openTeamModal(project, state) {
  const isAdmin =
    (state.capabilities?.activePreview ? state.capabilities.activePreview.role === 'ADMIN' : true) &&
    (normalizeEmail(project.ownerEmail) === state.userEmail ||
      (project.adminEmails || []).some((e) => normalizeEmail(e) === state.userEmail));

  const members = (project.memberEmails || []).map((em) => {
    const clean = normalizeEmail(em);
    const prof = (project.memberProfiles || []).find((m) => normalizeEmail(m.email) === clean);
    const ficha = (state.workerProfiles || []).find((w) => normalizeEmail(w.email) === clean);
    let r = 'VIEWER';
    if (clean === normalizeEmail(project.ownerEmail)) r = 'OWNER';
    else if ((project.adminEmails || []).some((x) => normalizeEmail(x) === clean)) r = 'ADMIN';
    else if ((project.supervisorEmails || []).some((x) => normalizeEmail(x) === clean)) r = 'SUPERVISOR';
    else if ((project.bodegueroEmails || []).some((x) => normalizeEmail(x) === clean)) r = 'BODEGUERO';
    else if ((project.editorEmails || []).some((x) => normalizeEmail(x) === clean)) r = 'EDITOR';
    const tier = r === 'ADMIN' || r === 'OWNER' ? adminTierForEmail(project, clean) : null;
    return {
      email: clean,
      name: ficha?.displayName || prof?.displayName || clean.split('@')[0],
      photoUrl: ficha?.photoUrl || prof?.photoUrl || '',
      role: r,
      tier,
      exempt: isProjectAttendanceExempt(project, clean),
    };
  });

  openModal(
    `Equipo · ${project.name}`,
    `<div class="list-stack">
      ${
        isAdmin
          ? `<form id="invite-form" class="card-subtle">
              <div style="font-weight:700;margin-bottom:8px;">Agregar / actualizar integrante</div>
              <div class="field"><label>Correo Google</label><input class="input" id="inv-email" type="email" placeholder="tecnico@gmail.com" required /></div>
              <div class="grid-2">
                <div class="field"><label>Rol</label>
                  <select class="select" id="inv-role">
                    ${ASSIGNABLE_ROLES.map((r) => `<option value="${r}">${COLLABORATOR_ROLES[r].shortLabel}</option>`).join('')}
                  </select>
                </div>
                <div class="field" id="inv-tier-wrap" style="display:none;"><label>Nivel Admin</label>
                  <select class="select" id="inv-tier">
                    <option value="NORMAL">Gold</option>
                    <option value="CORPORATE">Corporativo</option>
                    <option value="PLATINUM">Platinum</option>
                  </select>
                </div>
              </div>
              <button class="btn btn-primary btn-sm btn-block" type="submit">Guardar integrante</button>
            </form>`
          : `<div class="role-lock-pill">🔒 Solo lectura</div>`
      }
      ${members
        .map(
          (m) => `<div class="card-subtle" style="display:flex;flex-direction:column;gap:8px;">
            <div class="row-between">
              <div style="display:flex;align-items:center;gap:10px;min-width:0;">
                ${renderAvatar(m.photoUrl, m.name)}
                <div style="min-width:0;">
                  <div style="font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(m.name)}</div>
                  <div class="muted" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(m.email)}</div>
                  <div style="margin-top:4px;display:flex;gap:4px;flex-wrap:wrap;">
                    <span class="badge badge-green">${esc(COLLABORATOR_ROLES[m.role]?.shortLabel || m.role)}</span>
                    ${m.tier ? `<span class="badge badge-amber">${esc(ADMIN_TIERS[m.tier]?.shortLabel || m.tier)}</span>` : ''}
                    ${m.exempt ? `<span class="badge badge-standby">No marca asist.</span>` : ''}
                  </div>
                </div>
              </div>
              ${
                isAdmin && m.role !== 'OWNER'
                  ? `<div style="display:flex;gap:4px;flex-direction:column;">
                      <select class="select" style="min-height:34px;font-size:12px;padding:4px 8px;" data-change-role="${esc(m.email)}">
                        ${ASSIGNABLE_ROLES.map((r) => `<option value="${r}" ${m.role === r ? 'selected' : ''}>${COLLABORATOR_ROLES[r].shortLabel}</option>`).join('')}
                      </select>
                      <button class="btn btn-danger btn-sm" data-remove-member="${esc(m.email)}">Quitar</button>
                    </div>`
                  : ''
              }
            </div>
            ${
              isAdmin
                ? `<label style="display:flex;align-items:center;gap:8px;font-size:12.5px;cursor:pointer;padding-top:2px;">
                    <input type="checkbox" data-toggle-exempt="${esc(m.email)}" ${m.exempt ? 'checked' : ''} />
                    <span>No marca asistencia en este proyecto</span>
                  </label>`
                : ''
            }
          </div>`
        )
        .join('')}
    </div>`,
    (body, close) => {
      const roleSel = body.querySelector('#inv-role');
      const tierWrap = body.querySelector('#inv-tier-wrap');
      if (roleSel && tierWrap) {
        roleSel.onchange = () => {
          tierWrap.style.display = roleSel.value === 'ADMIN' ? 'flex' : 'none';
        };
      }
      body.querySelector('#invite-form')?.addEventListener('submit', async (ev) => {
        ev.preventDefault();
        try {
          await inviteCollaborator(
            project,
            body.querySelector('#inv-email').value,
            body.querySelector('#inv-role').value,
            body.querySelector('#inv-tier').value
          );
          close();
          showToast('Equipo actualizado');
        } catch (err) {
          showToast(err.message);
        }
      });
      body.querySelectorAll('[data-change-role]').forEach((sel) => {
        sel.onchange = async () => {
          try {
            await setCollaboratorRole(project, sel.dataset.changeRole, sel.value, 'NORMAL');
            close();
            showToast('Rol actualizado');
          } catch (err) {
            showToast(err.message);
          }
        };
      });
      body.querySelectorAll('[data-remove-member]').forEach((el) => {
        el.onclick = async () => {
          try {
            await removeCollaborator(project, el.dataset.removeMember);
            close();
            showToast('Colaborador removido');
          } catch (err) {
            showToast(err.message);
          }
        };
      });
      body.querySelectorAll('[data-toggle-exempt]').forEach((cb) => {
        cb.onchange = async () => {
          cb.disabled = true;
          try {
            const updated = await setCollaboratorAttendanceExempt(
              project,
              cb.dataset.toggleExempt,
              cb.checked
            );
            project.attendanceExemptEmails = updated;
            close();
            showToast(
              cb.checked
                ? 'Integrante exento de asistencia en este proyecto'
                : 'Asistencia reactivada para este integrante'
            );
          } catch (err) {
            cb.checked = !cb.checked;
            cb.disabled = false;
            showToast(err.message);
          }
        };
      });
    }
  );
}

function openAddTasksModal(project) {
  const isHoist = project.projectType === 'POLIPASTO';
  const defaultStages = project.projectType === 'LIMPIEZA' ? DEFAULT_CLEANING_PARTS : DEFAULT_REPAIR_STAGES;
  openModal(
    `Agregar unidades · ${project.name}`,
    `<form id="add-tasks-form">
      <div class="field"><label>Prefijo</label><input class="input" id="at-prefix" value="WTG-" /></div>
      <div class="grid-2">
        <div class="field"><label>Desde Nº</label><input class="input" id="at-start" type="number" value="1" min="0" /></div>
        <div class="field"><label>Hasta Nº</label><input class="input" id="at-end" type="number" value="5" min="0" /></div>
      </div>
      ${!isHoist ? `<div class="field"><label>Etapas (separadas por coma)</label><textarea class="textarea" id="at-stages">${esc(defaultStages.join(', '))}</textarea></div>` : ''}
      <button class="btn btn-primary btn-block" type="submit">Generar unidades</button>
    </form>`,
    (body, close) => {
      body.querySelector('#add-tasks-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const prefix = body.querySelector('#at-prefix').value || '';
        const s = Number(body.querySelector('#at-start').value);
        const end = Number(body.querySelector('#at-end').value);
        const step = s <= end ? 1 : -1;
        const stages = isHoist
          ? []
          : (body.querySelector('#at-stages')?.value || '')
              .split(',')
              .map((x) => x.trim())
              .filter(Boolean);
        const specs = [];
        for (let cur = s; specs.length < 100; cur += step) {
          specs.push({ title: `${prefix}${String(cur).padStart(2, '0')}`.trim(), subtitle: '', stages });
          if (cur === end) break;
        }
        try {
          await addTasksBatch(project, specs);
          close();
          showToast(`${specs.length} unidades agregadas`);
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openEditHoistModal(project, task) {
  openModal(
    `Polipasto · ${task.title}`,
    `<form id="hoist-form">
      <div class="grid-2">
        <div class="field"><label>1ª Parte</label><input class="input" type="date" id="hf-p1" value="${esc(ddMmYyyyToIso(task.firstPartDate || ''))}" /></div>
        <div class="field"><label>2ª Parte</label><input class="input" type="date" id="hf-p2" value="${esc(ddMmYyyyToIso(task.secondPartDate || ''))}" /></div>
      </div>
      <div class="field"><label>Resultado 2ª Parte</label>
        <select class="select" id="hf-res">
          <option value="" ${!task.hoistResult ? 'selected' : ''}>Sin definir</option>
          <option value="CERTIFICADO" ${task.hoistResult === 'CERTIFICADO' ? 'selected' : ''}>Certificado</option>
          <option value="NO_CERTIFICADO" ${task.hoistResult === 'NO_CERTIFICADO' ? 'selected' : ''}>No certificado</option>
        </select>
      </div>
      <div class="field"><label>Observación</label><textarea class="textarea" id="hf-obs">${esc(task.observation || '')}</textarea></div>
      <button class="btn btn-primary btn-block" type="submit">Guardar</button>
    </form>`,
    (body, close) => {
      body.querySelector('#hoist-form').onsubmit = async (ev) => {
        ev.preventDefault();
        try {
          await updateHoistTask(project, task, {
            firstPartDate: isoToDdMmYyyy(body.querySelector('#hf-p1').value) || '',
            secondPartDate: isoToDdMmYyyy(body.querySelector('#hf-p2').value) || '',
            hoistResult: body.querySelector('#hf-res').value,
            observation: body.querySelector('#hf-obs').value,
          });
          close();
          showToast('Turbina actualizada');
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openEditHoistObservationModal(project, task) {
  openModal(
    `Observación · ${task.title}`,
    `<form id="hoist-obs-form">
      <div class="field"><label>Observación</label><textarea class="textarea" id="ho-obs" maxlength="150">${esc(task.observation || '')}</textarea></div>
      <button class="btn btn-primary btn-block" type="submit">Guardar</button>
    </form>`,
    (body, close) => {
      body.querySelector('#hoist-obs-form').onsubmit = async (ev) => {
        ev.preventDefault();
        try {
          await updateHoistTask(project, task, {
            firstPartDate: task.firstPartDate || '',
            secondPartDate: task.secondPartDate || '',
            hoistResult: task.hoistResult || '',
            observation: body.querySelector('#ho-obs').value,
          });
          close();
          showToast('Observación guardada');
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openEditBladeRepairModal(project, task) {
  let stageDrafts = (Array.isArray(task.stages) ? task.stages : []).map((s) => ({
    ...s,
    stageId: String(s.stageId || `st_${Math.random().toString(36).slice(2, 10)}`),
    name: String(s.name || ''),
  }));

  openModal(
    `Editar pala · ${task.title}`,
    `<form id="edit-blade-form" class="list-stack" style="gap:10px;">
      <div class="field"><label>Nombre de la pala / unidad</label><input class="input" id="eb-title" maxlength="100" required value="${esc(task.title || '')}" /></div>
      <div class="field"><label>Turbina / Zona / Referencia (opcional)</label><input class="input" id="eb-subtitle" maxlength="100" value="${esc(task.subtitle || '')}" placeholder="Ej. Borde de ataque 32m" /></div>
      <div class="grid-2">
        <div class="field"><label>Orden</label><input class="input" type="number" min="0" max="1000000" id="eb-sort" value="${Number(task.sortOrder || 0)}" /></div>
        <div class="field"><label>Observación general</label><input class="input" id="eb-obs" maxlength="150" value="${esc(task.observation || '')}" /></div>
      </div>
      <div class="field">
        <label>Procedimientos / Etapas (<span id="eb-stage-count">${stageDrafts.length}</span>)</label>
        <div id="eb-stages-list" class="list-stack" style="gap:6px;"></div>
      </div>
      <div style="display:flex;gap:6px;align-items:center;">
        <input class="input" id="eb-new-stage" maxlength="80" placeholder="Agregar procedimiento..." style="flex:1;" />
        <button type="button" class="btn btn-tonal btn-sm" id="eb-add-stage">＋</button>
      </div>
      <button class="btn btn-primary btn-block" type="submit">Guardar cambios</button>
    </form>`,
    (body, close) => {
      const stagesWrap = body.querySelector('#eb-stages-list');
      const countEl = body.querySelector('#eb-stage-count');
      const newStageInput = body.querySelector('#eb-new-stage');

      const syncStageNamesFromInputs = () => {
        stagesWrap.querySelectorAll('[data-eb-stage-idx]').forEach((inp) => {
          const i = Number(inp.dataset.ebStageIdx);
          if (stageDrafts[i]) stageDrafts[i].name = inp.value;
        });
      };

      const renderStagesList = () => {
        countEl.textContent = String(stageDrafts.length);
        stagesWrap.innerHTML = stageDrafts
          .map(
            (st, idx) => `
              <div style="display:flex;align-items:center;gap:4px;">
                <input class="input" data-eb-stage-idx="${idx}" maxlength="80" value="${esc(st.name)}" placeholder="Paso ${idx + 1}${st.completed ? ' ✓' : ''}" style="flex:1;min-width:0;" />
                <button type="button" class="icon-btn" style="min-width:34px;height:36px;padding:0;" data-eb-move-up="${idx}" ${idx === 0 ? 'disabled' : ''} aria-label="Subir">▲</button>
                <button type="button" class="icon-btn" style="min-width:34px;height:36px;padding:0;" data-eb-move-down="${idx}" ${idx === stageDrafts.length - 1 ? 'disabled' : ''} aria-label="Bajar">▼</button>
                ${stageDrafts.length > 1 ? `<button type="button" class="icon-btn" style="min-width:34px;height:36px;padding:0;color:var(--error);" data-eb-del="${idx}" aria-label="Quitar">✕</button>` : ''}
              </div>
            `
          )
          .join('');
      };

      renderStagesList();

      stagesWrap.addEventListener('click', (ev) => {
        const up = ev.target.closest('[data-eb-move-up]');
        const down = ev.target.closest('[data-eb-move-down]');
        const del = ev.target.closest('[data-eb-del]');
        if (!up && !down && !del) return;
        syncStageNamesFromInputs();
        if (up) {
          const i = Number(up.dataset.ebMoveUp);
          if (i > 0) [stageDrafts[i - 1], stageDrafts[i]] = [stageDrafts[i], stageDrafts[i - 1]];
        } else if (down) {
          const i = Number(down.dataset.ebMoveDown);
          if (i < stageDrafts.length - 1) [stageDrafts[i], stageDrafts[i + 1]] = [stageDrafts[i + 1], stageDrafts[i]];
        } else if (del && stageDrafts.length > 1) {
          const i = Number(del.dataset.ebDel);
          stageDrafts = stageDrafts.filter((_, idx) => idx !== i);
        }
        renderStagesList();
      });

      body.querySelector('#eb-add-stage').onclick = () => {
        syncStageNamesFromInputs();
        const name = (newStageInput.value || '').trim().slice(0, 80);
        if (!name || stageDrafts.length >= 30) return;
        stageDrafts.push({
          stageId: `st_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`,
          name,
          completed: false,
          completedDate: '',
          plannedDate: '',
          workDays: [],
        });
        newStageInput.value = '';
        renderStagesList();
      };

      body.querySelector('#edit-blade-form').onsubmit = async (ev) => {
        ev.preventDefault();
        syncStageNamesFromInputs();
        const cleanedStages = stageDrafts.map((s) => ({ ...s, name: String(s.name || '').trim() }));
        if (cleanedStages.some((s) => !s.name)) {
          return showToast('Todos los procedimientos deben tener nombre');
        }
        try {
          await updateTaskDetails(project, task, {
            title: body.querySelector('#eb-title').value,
            subtitle: body.querySelector('#eb-subtitle').value,
            sortOrder: body.querySelector('#eb-sort').value,
            observation: body.querySelector('#eb-obs').value,
            stages: cleanedStages,
          });
          close();
          showToast('Datos de pala actualizados');
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openEditStageObservationModal(project, task) {
  openModal(
    `Observación · ${task.title}`,
    `<form id="stage-obs-form">
      <div class="field"><label>Observación</label><textarea class="textarea" id="so-obs" maxlength="150">${esc(task.observation || '')}</textarea></div>
      <button class="btn btn-primary btn-block" type="submit">Guardar</button>
    </form>`,
    (body, close) => {
      body.querySelector('#stage-obs-form').onsubmit = async (ev) => {
        ev.preventDefault();
        try {
          await updateTaskStages(project, task, task.stages || [], body.querySelector('#so-obs').value);
          close();
          showToast('Observación guardada');
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function loadSavedReportProcedures() {
  const key = 'avance_wtg_report_procedures';
  try {
    const raw = localStorage.getItem(key);
    if (raw == null) return [...DEFAULT_REPORT_PROCEDURES];
    const arr = JSON.parse(raw);
    return Array.isArray(arr) ? arr.filter((x) => typeof x === 'string' && x.trim()) : [...DEFAULT_REPORT_PROCEDURES];
  } catch {
    return [...DEFAULT_REPORT_PROCEDURES];
  }
}

function saveReportProceduresList(list) {
  try {
    localStorage.setItem('avance_wtg_report_procedures', JSON.stringify(list));
  } catch {}
}

function openHoistEmailModal(project, tasks, state = null) {
  const storageKey = `avance_wtg_hoist_email_${project.id}`;
  let localSaved = { managerName: '', recipientEmail: '', ccEmails: '' };
  try {
    localSaved = { ...localSaved, ...JSON.parse(localStorage.getItem(storageKey) || '{}') };
  } catch {
    localSaved = { managerName: '', recipientEmail: '', ccEmails: '' };
  }
  const saved = {
    managerName: (project.reportManagerName || '').trim() || localSaved.managerName || '',
    recipientEmail: (project.reportRecipientEmail || '').trim() || localSaved.recipientEmail || '',
    ccEmails: (project.reportCcEmails || '').trim() || localSaved.ccEmails || '',
  };
  const canSyncCloud =
    !state || effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid) !== 'VIEWER';
  let lastSyncedCloud = {
    managerName: (project.reportManagerName || '').trim(),
    recipientEmail: (project.reportRecipientEmail || '').trim(),
    ccEmails: (project.reportCcEmails || '').trim(),
  };
  let syncTimer = null;

  const projectType = project.projectType || 'POLIPASTO';
  const summary = computeProjectSummary(tasks, projectType);
  const progressText = formatAppPercent(summary.progressPercent);
  let workDate = resolveLatestProjectWorkDate(projectType, tasks, todayDdMmYyyy());
  let nextDate = suggestNextHoistWorkDate(workDate);
  let nextManuallyPicked = false;

  const selectedNextIds = new Set();
  let selectedNextStageKeys = new Set(
    projectType === 'LIMPIEZA'
      ? defaultCleaningNextSelection(tasks)
      : projectType === 'REPARACION'
      ? defaultRepairNextSelection(tasks)
      : []
  );
  const selectedLegacyWorkedKeys = new Set();

  let savedProcedures = loadSavedReportProcedures();
  const selectedTodayProcs = new Set();
  const selectedNextProcs = new Set();
  let manageProcs = false;

  const disabledAutoObs = new Set();
  let cleaningSuggestionsExpanded = false;
  let isBodyManuallyEdited = false;
  let showRawEdit = false;

  const pendingCandidates = resolvePendingNextCandidates(tasks);
  const concludedCount = tasks.filter((t) => !t.deleted && (!!t.secondPartDate && t.hoistResult !== 'NO_CERTIFICADO')).length;
  const legacyCompleted = projectType === 'POLIPASTO' ? [] : resolveLegacyCompletedStages(tasks);

  const modalTitle =
    projectType === 'LIMPIEZA'
      ? `Correo Limpieza · ${project.name}`
      : projectType === 'REPARACION'
      ? `Correo Reparación · ${project.name}`
      : `Correo Polipastos · ${project.name}`;

  openModal(
    modalTitle,
    `<div class="list-stack">
      <div class="field"><label>Encargado (se guarda por proyecto)</label><input class="input" id="he-manager" value="${esc(saved.managerName || '')}" placeholder="Ej. Sergio, Pablo, Exequiel" /></div>
      <div class="field"><label>Para (cualquier dominio, sep. por coma)</label><input class="input" id="he-recipient" type="text" inputmode="email" value="${esc(saved.recipientEmail || '')}" placeholder="destinatario@empresa.com" /></div>
      <div class="field"><label>CC (opcional, sep. por coma)</label><input class="input" id="he-cc" type="text" inputmode="email" value="${esc(saved.ccEmails || '')}" placeholder="supervisor@core-tec.cl" /></div>
      <div class="field"><label>Última jornada reportada</label><input class="input" id="he-work-date" type="date" value="${esc(ddMmYyyyToIso(workDate))}" /></div>
      ${
        legacyCompleted.length > 0
          ? `<div class="card-subtle">
              <div style="font-size:12px;font-weight:700;margin-bottom:6px;">Marcadas previamente (sin fecha) · Toca para incluir hoy</div>
              <div class="chips-row" id="he-legacy-stages"></div>
            </div>`
          : ''
      }
      <div class="card-subtle">
        <div class="row-between" style="margin-bottom:6px;">
          <span style="font-size:12.5px;font-weight:700;">Procedimientos guardados</span>
          <button type="button" class="btn btn-secondary btn-sm" id="he-manage-procs">Administrar</button>
        </div>
        <div style="display:flex;gap:6px;margin-bottom:8px;">
          <input class="input" id="he-new-proc" placeholder="Ej. Traslado de material, Traslado de hidro..." style="min-height:38px;font-size:13px;" />
          <button type="button" class="btn btn-tonal btn-sm" id="he-add-proc">Guardar</button>
        </div>
        <div id="he-procs-body"></div>
      </div>
      <div class="field">
        <label>Siguiente jornada</label>
        <div class="grid-2" style="margin-bottom:8px;">
          <button type="button" class="chip" id="he-btn-tomorrow" style="justify-content:center;">Mañana</button>
          <button type="button" class="chip" id="he-btn-monday" style="justify-content:center;">El lunes</button>
        </div>
        <input class="input" id="he-next-date" type="date" value="${esc(ddMmYyyyToIso(nextDate))}" />
      </div>
      <div id="he-next-targets-section"></div>
      <div>
        <div style="font-size:12.5px;font-weight:700;margin-bottom:6px;">Observaciones automáticas</div>
        <div class="chips-row" id="he-auto-obs"></div>
      </div>
      <div class="field"><label>Observaciones manuales (una por línea)</label><textarea class="textarea" id="he-manual-obs" placeholder="Ej. Hidrolavadora queda guardada en bodega..."></textarea></div>
      <div class="card-subtle" style="font-size:12px;"><strong>Asunto:</strong> <span id="he-subject"></span></div>
      <div class="field">
        <div class="row-between" style="margin-bottom:4px;">
          <label style="margin:0;">Vista previa (formato Gmail)</label>
          <div style="display:flex;gap:6px;">
            <button type="button" class="btn btn-secondary btn-sm" id="he-regen" style="display:none;">Regenerar</button>
            <button type="button" class="btn btn-secondary btn-sm" id="he-toggle-edit">Editar texto</button>
          </div>
        </div>
        <div class="card-subtle" id="he-rich-preview" style="padding:12px;background:var(--surface);"></div>
        <textarea class="textarea" id="he-preview" style="display:none;min-height:190px;font-size:12.5px;"></textarea>
      </div>
      <div class="grid-2">
        <button type="button" class="btn btn-tonal btn-block" id="he-mailto">✉️ Abrir correo</button>
        <button type="button" class="btn btn-primary btn-block" id="he-copy">📋 Copiar correo</button>
      </div>
    </div>`,
    (body) => {
      const managerEl = body.querySelector('#he-manager');
      const recipientEl = body.querySelector('#he-recipient');
      const ccEl = body.querySelector('#he-cc');
      const workDateEl = body.querySelector('#he-work-date');
      const nextDateEl = body.querySelector('#he-next-date');
      const legacyWrap = body.querySelector('#he-legacy-stages');
      const manageProcsBtn = body.querySelector('#he-manage-procs');
      const newProcEl = body.querySelector('#he-new-proc');
      const addProcBtn = body.querySelector('#he-add-proc');
      const procsBodyEl = body.querySelector('#he-procs-body');
      const targetsSectionEl = body.querySelector('#he-next-targets-section');
      const autoObsWrap = body.querySelector('#he-auto-obs');
      const manualObsEl = body.querySelector('#he-manual-obs');
      const subjectEl = body.querySelector('#he-subject');
      const richPreviewEl = body.querySelector('#he-rich-preview');
      const previewEl = body.querySelector('#he-preview');
      const regenBtn = body.querySelector('#he-regen');
      const toggleEditBtn = body.querySelector('#he-toggle-edit');

      const persistDefaults = (flushImmediately = false) => {
        const snapshot = {
          managerName: managerEl.value.trim(),
          recipientEmail: recipientEl.value.trim(),
          ccEmails: ccEl.value.trim(),
        };
        try {
          localStorage.setItem(storageKey, JSON.stringify(snapshot));
        } catch {}
        if (!canSyncCloud) return;
        const pushCloud = () => {
          if (
            snapshot.managerName === lastSyncedCloud.managerName &&
            snapshot.recipientEmail === lastSyncedCloud.recipientEmail &&
            snapshot.ccEmails === lastSyncedCloud.ccEmails
          ) {
            return;
          }
          lastSyncedCloud = { ...snapshot };
          updateProjectReportDefaults(project.id, snapshot).catch(() => {});
        };
        if (syncTimer) clearTimeout(syncTimer);
        if (flushImmediately) {
          pushCloud();
        } else {
          syncTimer = setTimeout(pushCloud, 650);
        }
      };

      const renderLegacy = () => {
        if (!legacyWrap) return;
        legacyWrap.innerHTML = legacyCompleted
          .map((item) => {
            const active = selectedLegacyWorkedKeys.has(item.key);
            return `<button type="button" class="chip ${active ? 'selected' : ''}" data-legacy-key="${esc(item.key)}">${active ? '✓ ' : ''}${esc(item.task.title)} · ${esc(item.stage.name)}</button>`;
          })
          .join('');
      };

      const renderProcedures = () => {
        manageProcsBtn.textContent = manageProcs ? 'Listo' : 'Administrar';
        if (savedProcedures.length === 0) {
          procsBodyEl.innerHTML = `<span class="muted">Aún no tienes procedimientos guardados.</span>`;
          return;
        }
        if (manageProcs) {
          procsBodyEl.innerHTML = `<div class="muted" style="margin-bottom:6px;color:var(--error);">Toca para eliminar:</div><div class="chips-row">${savedProcedures
            .map((p) => `<button type="button" class="chip" data-del-proc="${esc(p)}">${esc(p)} ✕</button>`)
            .join('')}</div>`;
          return;
        }
        procsBodyEl.innerHTML = `
          <div class="muted" style="margin-bottom:4px;">Realizados hoy:</div>
          <div class="chips-row" style="margin-bottom:8px;">
            ${savedProcedures
              .map((p) => {
                const active = selectedTodayProcs.has(p);
                return `<button type="button" class="chip ${active ? 'selected' : ''}" data-proc-today="${esc(p)}">${active ? '✓ ' : ''}${esc(p)}</button>`;
              })
              .join('')}
          </div>
          <div class="muted" style="margin-bottom:4px;">Próxima jornada:</div>
          <div class="chips-row">
            ${savedProcedures
              .map((p) => {
                const active = selectedNextProcs.has(p);
                return `<button type="button" class="chip ${active ? 'selected' : ''}" data-proc-next="${esc(p)}">${active ? '✓ ' : ''}${esc(p)}</button>`;
              })
              .join('')}
          </div>
        `;
      };

      const renderNextTargets = () => {
        if (projectType === 'POLIPASTO') {
          targetsSectionEl.innerHTML = `
            <div class="row-between" style="font-size:12.5px;font-weight:700;margin-bottom:6px;">
              <span>Turbinas siguientes (${pendingCandidates.length} disp.)</span>
              <span class="muted">${concludedCount} concluidas omitidas</span>
            </div>
            <div class="chips-row">
              ${
                pendingCandidates.length === 0
                  ? '<span class="muted">Todas las turbinas están concluidas.</span>'
                  : pendingCandidates
                      .map((t) => {
                        const half = t.firstPartDate && !t.secondPartDate ? ' (50%)' : '';
                        const sel = selectedNextIds.has(t.id) ? 'selected' : '';
                        return `<button type="button" class="chip ${sel}" data-next-id="${esc(t.id)}">${selectedNextIds.has(t.id) ? '✓ ' : ''}${esc(t.title)}${half}</button>`;
                      })
                      .join('')
              }
            </div>
          `;
        } else if (projectType === 'LIMPIEZA') {
          const groups = resolveCleaningNextSuggestions(tasks);
          targetsSectionEl.innerHTML = `
            <div class="card-subtle" style="padding:10px 12px;">
              <button type="button" class="row-between" id="he-toggle-clean-suggest" style="width:100%;background:none;border:none;padding:0;text-align:left;cursor:pointer;color:inherit;">
                <div>
                  <div style="font-size:12.5px;font-weight:700;">Sugerencias de limpieza siguiente</div>
                  <div class="muted">${groups.length === 0 ? 'Todas las turbinas están 100% limpias.' : `${selectedNextStageKeys.size} zona(s) selec. · ${groups.length} turbina(s) pendientes`}</div>
                </div>
                <span style="font-size:13px;font-weight:800;flex-shrink:0;margin-left:8px;">${cleaningSuggestionsExpanded ? '▲' : '▼'}</span>
              </button>
              ${
                cleaningSuggestionsExpanded
                  ? `<div style="margin-top:10px;border-top:1px solid var(--outline-variant);padding-top:10px;">
                      ${
                        groups.length > 0
                          ? `<div style="display:flex;justify-content:flex-end;margin-bottom:8px;"><button type="button" class="btn btn-secondary btn-sm" id="he-apply-suggest">✨ Sugerir</button></div>`
                          : ''
                      }
                      ${
                        groups.length === 0
                          ? '<span class="muted">Todas las turbinas están 100% limpias.</span>'
                          : `<div class="list-stack">${groups
                              .map((g) => {
                                const allKeys = g.missingStages.map((s) => stageSelectionKey(g.task.id, s.stageId));
                                const allPicked = allKeys.length > 0 && allKeys.every((k) => selectedNextStageKeys.has(k));
                                return `<div class="card-subtle">
                                  <div class="row-between" style="margin-bottom:6px;">
                                    <div>
                                      <strong style="font-size:13.5px;">${esc(g.task.title)}</strong>
                                      <div class="muted">${g.isPartialResume ? `En progreso · faltan ${g.missingStages.length}` : 'Pendiente 0% · iniciar limpieza'}</div>
                                    </div>
                                    <button type="button" class="chip ${allPicked ? 'selected' : ''}" data-clean-group="${esc(g.task.id)}">${g.isPartialResume ? 'Faltantes' : 'Iniciar completa'}</button>
                                  </div>
                                  <div class="chips-row">
                                    ${g.missingStages
                                      .map((st) => {
                                        const k = stageSelectionKey(g.task.id, st.stageId);
                                        const active = selectedNextStageKeys.has(k);
                                        return `<button type="button" class="chip ${active ? 'selected' : ''}" data-stage-key="${esc(k)}">${active ? '✓ ' : ''}${esc(st.name)}</button>`;
                                      })
                                      .join('')}
                                  </div>
                                </div>`;
                              })
                              .join('')}</div>`
                      }
                    </div>`
                  : ''
              }
            </div>
          `;
        } else {
          const groups = resolveRepairNextSuggestions(tasks);
          targetsSectionEl.innerHTML = `
            <div class="row-between" style="font-size:12.5px;font-weight:700;margin-bottom:6px;">
              <span>Etapas sugeridas a realizar</span>
              ${groups.length > 0 ? '<button type="button" class="btn btn-secondary btn-sm" id="he-apply-suggest">✨ Sugerir</button>' : ''}
            </div>
            ${
              groups.length === 0
                ? '<span class="muted">Todas las etapas de reparación están completadas.</span>'
                : `<div class="list-stack">${groups
                    .map(
                      (g) => `<div class="card-subtle">
                        <div style="font-weight:700;font-size:13.5px;margin-bottom:6px;">${esc(g.task.title)}${g.task.subtitle ? ` · ${esc(g.task.subtitle)}` : ''}</div>
                        <div class="chips-row">
                          ${g.pendingStages
                            .map((st, idx) => {
                              const k = stageSelectionKey(g.task.id, st.stageId);
                              const active = selectedNextStageKeys.has(k);
                              const label = idx === 0 && g.isInProgress ? `${st.name} (Sig.)` : st.name;
                              return `<button type="button" class="chip ${active ? 'selected' : ''}" data-stage-key="${esc(k)}">${active ? '✓ ' : ''}${esc(label)}</button>`;
                            })
                            .join('')}
                        </div>
                      </div>`
                    )
                    .join('')}</div>`
            }
          `;
        }
      };

      const renderAutoObs = () => {
        const list = extractAutoObservationsForDate(tasks, workDate, projectType, [...selectedLegacyWorkedKeys]);
        if (list.length === 0) {
          autoObsWrap.innerHTML = `<span class="muted">Sin observaciones anotadas el ${esc(formatDdMmYy(workDate))}.</span>`;
          return;
        }
        autoObsWrap.innerHTML = list
          .map((obs) => {
            const active = !disabledAutoObs.has(obs);
            return `<button type="button" class="chip ${active ? 'selected' : ''}" data-obs="${esc(obs)}">${active ? '✓ ' : ''}${esc(obs)}</button>`;
          })
          .join('');
      };

      const currentHtmlBody = () => plainBodyToHtml(previewEl.value);

      const syncReport = () => {
        const allAuto = extractAutoObservationsForDate(tasks, workDate, projectType, [...selectedLegacyWorkedKeys]);
        const activeAuto = allAuto.filter((o) => !disabledAutoObs.has(o));
        const report = buildProjectEmailReport({
          projectType,
          projectName: project.name,
          siteName: project.siteName || '',
          managerName: managerEl.value,
          progressPercentText: progressText,
          workDateDdMmYyyy: workDate,
          tasks,
          nextDateDdMmYyyy: nextDate,
          selectedNextTaskIds: [...selectedNextIds],
          selectedNextStageKeys: [...selectedNextStageKeys],
          selectedLegacyWorkedStageKeys: [...selectedLegacyWorkedKeys],
          selectedTodayProcedures: [...selectedTodayProcs],
          selectedNextProcedures: [...selectedNextProcs],
          extraManualObservations: manualObsEl.value,
          customAutoObservations: activeAuto,
        });
        subjectEl.textContent = report.subject;
        if (!isBodyManuallyEdited) {
          previewEl.value = report.body;
        }
        richPreviewEl.innerHTML = currentHtmlBody();
        regenBtn.style.display = isBodyManuallyEdited ? 'inline-flex' : 'none';
      };

      legacyWrap?.addEventListener('click', (ev) => {
        const chip = ev.target.closest('[data-legacy-key]');
        if (!chip) return;
        const k = chip.dataset.legacyKey;
        if (selectedLegacyWorkedKeys.has(k)) selectedLegacyWorkedKeys.delete(k);
        else selectedLegacyWorkedKeys.add(k);
        renderLegacy();
        renderAutoObs();
        syncReport();
      });

      manageProcsBtn.onclick = () => {
        manageProcs = !manageProcs;
        renderProcedures();
      };

      addProcBtn.onclick = () => {
        const clean = newProcEl.value.trim().slice(0, 160);
        if (!clean) return;
        if (!savedProcedures.some((x) => x.toLowerCase() === clean.toLowerCase())) {
          savedProcedures = [clean, ...savedProcedures].slice(0, 60);
          saveReportProceduresList(savedProcedures);
        }
        selectedTodayProcs.add(clean);
        newProcEl.value = '';
        renderProcedures();
        syncReport();
      };

      procsBodyEl.addEventListener('click', (ev) => {
        const delBtn = ev.target.closest('[data-del-proc]');
        if (delBtn) {
          const val = delBtn.dataset.delProc;
          savedProcedures = savedProcedures.filter((x) => x !== val);
          saveReportProceduresList(savedProcedures);
          selectedTodayProcs.delete(val);
          selectedNextProcs.delete(val);
          renderProcedures();
          syncReport();
          return;
        }
        const todayBtn = ev.target.closest('[data-proc-today]');
        if (todayBtn) {
          const val = todayBtn.dataset.procToday;
          if (selectedTodayProcs.has(val)) selectedTodayProcs.delete(val);
          else selectedTodayProcs.add(val);
          renderProcedures();
          syncReport();
          return;
        }
        const nextBtn = ev.target.closest('[data-proc-next]');
        if (nextBtn) {
          const val = nextBtn.dataset.procNext;
          if (selectedNextProcs.has(val)) selectedNextProcs.delete(val);
          else selectedNextProcs.add(val);
          renderProcedures();
          syncReport();
        }
      });

      targetsSectionEl.addEventListener('click', (ev) => {
        if (ev.target.closest('#he-toggle-clean-suggest')) {
          cleaningSuggestionsExpanded = !cleaningSuggestionsExpanded;
          renderNextTargets();
          return;
        }
        if (ev.target.closest('#he-apply-suggest')) {
          selectedNextStageKeys = new Set(
            projectType === 'LIMPIEZA' ? defaultCleaningNextSelection(tasks) : defaultRepairNextSelection(tasks)
          );
          renderNextTargets();
          syncReport();
          return;
        }
        const hoistChip = ev.target.closest('[data-next-id]');
        if (hoistChip) {
          const id = hoistChip.dataset.nextId;
          if (selectedNextIds.has(id)) selectedNextIds.delete(id);
          else selectedNextIds.add(id);
          renderNextTargets();
          syncReport();
          return;
        }
        const groupBtn = ev.target.closest('[data-clean-group]');
        if (groupBtn) {
          const taskId = groupBtn.dataset.cleanGroup;
          const group = resolveCleaningNextSuggestions(tasks).find((g) => g.task.id === taskId);
          if (group) {
            const keys = group.missingStages.map((s) => stageSelectionKey(taskId, s.stageId));
            const allPicked = keys.every((k) => selectedNextStageKeys.has(k));
            for (const k of keys) {
              if (allPicked) selectedNextStageKeys.delete(k);
              else selectedNextStageKeys.add(k);
            }
            renderNextTargets();
            syncReport();
          }
          return;
        }
        const stageChip = ev.target.closest('[data-stage-key]');
        if (stageChip) {
          const k = stageChip.dataset.stageKey;
          if (selectedNextStageKeys.has(k)) selectedNextStageKeys.delete(k);
          else selectedNextStageKeys.add(k);
          renderNextTargets();
          syncReport();
        }
      });

      autoObsWrap.addEventListener('click', (ev) => {
        const chip = ev.target.closest('[data-obs]');
        if (!chip) return;
        const obs = chip.dataset.obs;
        if (disabledAutoObs.has(obs)) disabledAutoObs.delete(obs);
        else disabledAutoObs.add(obs);
        renderAutoObs();
        syncReport();
      });

      managerEl.oninput = () => { persistDefaults(false); syncReport(); };
      recipientEl.oninput = () => persistDefaults(false);
      ccEl.oninput = () => persistDefaults(false);
      managerEl.onblur = () => persistDefaults(true);
      recipientEl.onblur = () => persistDefaults(true);
      ccEl.onblur = () => persistDefaults(true);
      manualObsEl.oninput = syncReport;
      previewEl.oninput = () => {
        isBodyManuallyEdited = true;
        richPreviewEl.innerHTML = currentHtmlBody();
        regenBtn.style.display = 'inline-flex';
      };
      regenBtn.onclick = () => {
        isBodyManuallyEdited = false;
        syncReport();
      };
      toggleEditBtn.onclick = () => {
        showRawEdit = !showRawEdit;
        previewEl.style.display = showRawEdit ? 'block' : 'none';
        richPreviewEl.style.display = showRawEdit ? 'none' : 'block';
        toggleEditBtn.textContent = showRawEdit ? 'Ver formato' : 'Editar texto';
      };

      workDateEl.onchange = () => {
        const picked = isoToDdMmYyyy(workDateEl.value);
        if (!picked) return;
        workDate = picked;
        disabledAutoObs.clear();
        if (!nextManuallyPicked) {
          nextDate = suggestNextHoistWorkDate(workDate);
          nextDateEl.value = ddMmYyyyToIso(nextDate);
        }
        renderAutoObs();
        syncReport();
      };

      nextDateEl.onchange = () => {
        const picked = isoToDdMmYyyy(nextDateEl.value);
        if (!picked) return;
        nextDate = picked;
        nextManuallyPicked = true;
        syncReport();
      };

      body.querySelector('#he-btn-tomorrow').onclick = () => {
        nextDate = addDaysToDdMmYyyy(workDate, 1);
        nextManuallyPicked = true;
        nextDateEl.value = ddMmYyyyToIso(nextDate);
        syncReport();
      };

      body.querySelector('#he-btn-monday').onclick = () => {
        nextDate = nextMondayFromDdMmYyyy(workDate);
        nextManuallyPicked = true;
        nextDateEl.value = ddMmYyyyToIso(nextDate);
        syncReport();
      };

      body.querySelector('#he-copy').onclick = async () => {
        persistDefaults(true);
        const plain = previewEl.value;
        const html = currentHtmlBody();
        try {
          if (window.ClipboardItem && navigator.clipboard?.write) {
            await navigator.clipboard.write([
              new ClipboardItem({
                'text/html': new Blob([html], { type: 'text/html' }),
                'text/plain': new Blob([plain], { type: 'text/plain' }),
              }),
            ]);
          } else {
            await navigator.clipboard.writeText(plain);
          }
          showToast('Correo con formato copiado');
        } catch {
          try {
            await navigator.clipboard.writeText(plain);
            showToast('Correo copiado al portapapeles');
          } catch {
            showToast('No se pudo copiar automáticamente');
          }
        }
      };

      body.querySelector('#he-mailto').onclick = () => {
        persistDefaults(true);
        const toList = parseEmailList(recipientEl.value);
        const ccList = parseEmailList(ccEl.value);
        const toPart = toList.map((e) => encodeURIComponent(e)).join(',');
        const params = [];
        if (ccList.length > 0) params.push(`cc=${encodeURIComponent(ccList.join(','))}`);
        params.push(`subject=${encodeURIComponent(subjectEl.textContent || '')}`);
        params.push(`body=${encodeURIComponent(previewEl.value || '')}`);
        window.location.href = `mailto:${toPart}?${params.join('&')}`;
      };

      renderLegacy();
      renderProcedures();
      renderNextTargets();
      renderAutoObs();
      syncReport();
    }
  );
}

const REPAIR_CAL_MONTHS = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

function parseDdMmYyyyParts(raw) {
  const norm = normalizeDdMmYyyyOrEmpty(raw);
  const m = norm.match(/^(\d{2})\/(\d{2})\/(\d{4})$/);
  if (!m) return null;
  const day = Number(m[1]);
  const month = Number(m[2]);
  const year = Number(m[3]);
  if (year < 2000 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) return null;
  return { year, month, day };
}

function fmtTripleDdMmYyyy(year, month, day) {
  return `${String(day).padStart(2, '0')}/${String(month).padStart(2, '0')}/${String(year).padStart(4, '0')}`;
}

function parseOptionalCalibratedPctInput(raw) {
  const clean = String(raw ?? '').trim().replace(',', '.');
  if (!clean) return null;
  const n = Number(clean);
  return Number.isFinite(n) ? normalizeOptionalPercent(n) : null;
}

function fmtCalibratedPctInput(val) {
  const norm = normalizeOptionalPercent(val);
  return norm == null ? '' : String(norm);
}

function openRepairStageCalendarModal(project, task, stageIndex) {
  const stage = task.stages?.[stageIndex];
  if (!stage) return;
  const todayStr = todayDdMmYyyy();
  const initialWd = normalizeStageWorkDays(stage.workDays);
  const seed = parseDdMmYyyyParts(stage.completedDate) ||
    parseDdMmYyyyParts(initialWd[initialWd.length - 1]?.date) ||
    parseDdMmYyyyParts(stage.plannedDate) ||
    parseDdMmYyyyParts(todayStr) ||
    { year: 2026, month: 12, day: 1 };

  let displayYear = seed.year;
  let displayMonth = seed.month;
  let selectedDate = fmtTripleDdMmYyyy(seed.year, seed.month, seed.day);
  let completed = !!stage.completed;
  let completedDate = normalizeDdMmYyyyOrEmpty(stage.completedDate);
  let enableFuture = !completed && !!normalizeDdMmYyyyOrEmpty(stage.plannedDate);
  let plannedDate = normalizeDdMmYyyyOrEmpty(stage.plannedDate);
  let stageCalibratedText = fmtCalibratedPctInput(stage.calibratedPercent);
  const workDaysMap = new Map(
    initialWd.map((x) => [x.date, { note: x.note || '', calibratedPercent: normalizeOptionalPercent(x.calibratedPercent) }])
  );

  const buildCandidateStages = () => {
    const finalCompletedDate = completed ? (completedDate || todayStr) : '';
    const finalPlannedDate = !completed && enableFuture ? (plannedDate || selectedDate) : '';
    const finalWorkDays = normalizeStageWorkDays(
      [...workDaysMap.entries()].map(([date, ent]) => ({
        date,
        note: ent.note || '',
        calibratedPercent: ent.calibratedPercent,
      }))
    );
    const stageCal = parseOptionalCalibratedPctInput(stageCalibratedText);
    return (task.stages || []).map((s, i) => {
      if (i !== stageIndex) return s;
      const next = {
        ...s,
        completed,
        completedDate: finalCompletedDate,
        plannedDate: finalPlannedDate,
        workDays: finalWorkDays,
      };
      if (stageCal != null) next.calibratedPercent = stageCal;
      else delete next.calibratedPercent;
      return next;
    });
  };

  openModal(
    `📅 ${stage.name}`,
    `
      <div class="muted" style="margin-bottom:8px;">${esc(task.title)} · Calendario y fechas (Platinum / Gold)</div>
      <div id="rc-root" class="list-stack" style="gap:10px;"></div>
      <div id="rc-error-banner" style="display:none;margin-top:8px;padding:10px 12px;border-radius:10px;background:var(--error-container, #fce8e6);color:var(--on-error-container, #8c1d18);font-size:12.5px;font-weight:600;"></div>
      <div class="modal-actions-2" style="margin-top:12px;">
        <button type="button" class="btn btn-secondary" id="rc-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" id="rc-save">Guardar cambios</button>
      </div>
    `,
    (body, close) => {
      const rootEl = body.querySelector('#rc-root');
      const errorBanner = body.querySelector('#rc-error-banner');
      const saveBtn = body.querySelector('#rc-save');

      const refreshValidationUi = () => {
        const candidateStages = buildCandidateStages();
        const err = validateMonotonicRepairTaskPercents(task.preRepairWorkDays || [], candidateStages);
        if (err) {
          errorBanner.textContent = err;
          errorBanner.style.display = 'block';
          saveBtn.disabled = true;
        } else {
          errorBanner.textContent = '';
          errorBanner.style.display = 'none';
          saveBtn.disabled = false;
        }
        const hintEl = rootEl.querySelector('#rc-day-bounds-hint');
        if (hintEl) {
          const b = boundsForRepairDatePercent(selectedDate, stageIndex, task.preRepairWorkDays || [], candidateStages);
          const parts = [];
          if (b.minPercent != null) parts.push(`Mín. desde ${b.minDate}: ${b.minPercent}%`);
          if (b.maxPercent != null) parts.push(`Máx. por fecha posterior (${b.maxDate}): ${b.maxPercent}%`);
          hintEl.textContent = parts.length ? parts.join(' · ') : 'Regla: no puede ser menor al % de una fecha anterior.';
        }
      };

      const renderCalendarUi = () => {
        const isSelectedWorked = workDaysMap.has(selectedDate);
        const selEntry = workDaysMap.get(selectedDate) || { note: '', calibratedPercent: null };
        const selectedNote = selEntry.note || '';
        const selectedDayPctText = fmtCalibratedPctInput(selEntry.calibratedPercent);
        const daysInMonth = new Date(displayYear, displayMonth, 0).getDate();
        const firstDow = (new Date(displayYear, displayMonth - 1, 1).getDay() + 6) % 7;
        const cells = [];
        for (let i = 0; i < firstDow; i++) cells.push('<div class="repair-cal-blank"></div>');
        for (let d = 1; d <= daysInMonth; d++) {
          const dStr = fmtTripleDdMmYyyy(displayYear, displayMonth, d);
          const isSel = dStr === selectedDate;
          const isWork = workDaysMap.has(dStr);
          const hasNote = !!((workDaysMap.get(dStr)?.note || '').trim());
          const isDone = completed && completedDate === dStr;
          const isPlan = !completed && enableFuture && plannedDate === dStr;
          const isToday = dStr === todayStr;
          const cls = [
            'repair-cal-cell',
            isSel ? 'is-selected' : '',
            isDone ? 'is-done' : isWork ? 'is-worked' : isPlan ? 'is-planned' : '',
            isToday ? 'is-today' : '',
          ].filter(Boolean).join(' ');
          cells.push(
            `<button type="button" class="${cls}" data-cal-day="${esc(dStr)}">
              <span>${d}</span>
              ${(isDone || isWork || isPlan) ? `<span class="repair-cal-dot ${hasNote ? 'has-note' : ''}"></span>` : ''}
            </button>`
          );
        }

        const candidateStages = buildCandidateStages();
        const sortedDays = [...workDaysMap.entries()].sort((a, b) => ddMmYyyySortKey(a[0]).localeCompare(ddMmYyyySortKey(b[0])));

        rootEl.innerHTML = `
          <div class="card" style="padding:10px;background:var(--surface-variant);">
            <div class="row-between" style="gap:8px;">
              <div>
                <div style="font-weight:700;font-size:13.5px;">Procedimiento cumplido</div>
                <div class="muted">${completed ? `Cumplido el ${esc(completedDate || todayStr)}` : 'Aún pendiente de finalizar'}</div>
              </div>
              <input type="checkbox" id="rc-done-toggle" ${completed ? 'checked' : ''} style="width:20px;height:20px;accent-color:var(--primary);" />
            </div>
            ${
              completed
                ? `<div style="display:flex;gap:6px;margin-top:8px;">
                     <button type="button" class="btn btn-secondary btn-sm" style="flex:1;" id="rc-use-sel-done">Usar ${esc(selectedDate)}</button>
                     <button type="button" class="btn btn-secondary btn-sm" id="rc-use-today-done">Hoy</button>
                   </div>`
                : ''
            }
            <div class="field" style="margin-top:8px;margin-bottom:0;">
              <label style="font-size:11.5px;">% Calibrado en este procedimiento (opcional, 0-100)</label>
              <input type="number" step="0.1" min="0" max="100" class="input" id="rc-stage-calibrated" placeholder="Vacío = cálculo automático" value="${esc(stageCalibratedText)}" />
            </div>
          </div>

          <div class="card" style="padding:10px;">
            <div class="row-between" style="margin-bottom:8px;">
              <div style="display:flex;align-items:center;gap:2px;">
                <button type="button" class="icon-btn" id="rc-prev-year" aria-label="Año anterior">«</button>
                <button type="button" class="icon-btn" id="rc-prev-month" aria-label="Mes anterior">◀</button>
              </div>
              <strong style="font-size:14px;">${esc(REPAIR_CAL_MONTHS[displayMonth - 1])} ${displayYear}</strong>
              <div style="display:flex;align-items:center;gap:2px;">
                <button type="button" class="icon-btn" id="rc-next-month" aria-label="Mes siguiente">▶</button>
                <button type="button" class="icon-btn" id="rc-next-year" aria-label="Año siguiente">»</button>
              </div>
            </div>
            <div class="repair-cal-weekdays">
              <span>L</span><span>M</span><span>X</span><span>J</span><span>V</span><span>S</span><span>D</span>
            </div>
            <div class="repair-cal-grid">${cells.join('')}</div>
            <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:8px;font-size:11px;">
              <span class="repair-stage-pill repair-pill-worked">Día trabajado</span>
              <span class="repair-stage-pill repair-pill-done">Cumplido</span>
              <span class="repair-stage-pill repair-pill-planned">Tentativo futuro</span>
            </div>
          </div>

          <div class="card" style="padding:10px;background:var(--surface-variant);">
            <div class="row-between" style="gap:8px;margin-bottom:6px;">
              <div>
                <div style="font-weight:700;font-size:13.5px;">Día seleccionado: ${esc(selectedDate)}</div>
                <div class="muted" style="font-size:11.5px;">Marca si se trabajó este procedimiento y anota observación</div>
              </div>
              <input type="checkbox" id="rc-day-worked" ${isSelectedWorked ? 'checked' : ''} style="width:20px;height:20px;accent-color:var(--primary);" />
            </div>
            <textarea class="input" id="rc-day-note" rows="2" maxlength="200" placeholder="Observación del ${esc(selectedDate)} (opcional)…">${esc(selectedNote)}</textarea>
            <div class="field" style="margin-top:8px;margin-bottom:0;">
              <label style="font-size:11.5px;">% Calibrado para el ${esc(selectedDate)} (opcional, 0-100)</label>
              <input type="number" step="0.1" min="0" max="100" class="input" id="rc-day-percent" placeholder="Ej. 15.0" value="${esc(selectedDayPctText)}" />
              <div id="rc-day-bounds-hint" class="muted" style="font-size:11px;margin-top:4px;"></div>
            </div>
            <div style="display:flex;gap:6px;margin-top:8px;">
              <button type="button" class="btn btn-tonal btn-sm" style="flex:1;" id="rc-mark-done-day">Cumplido este día</button>
              ${!completed && enableFuture ? `<button type="button" class="btn btn-secondary btn-sm" style="flex:1;" id="rc-set-planned-day">Fijar tentativa</button>` : ''}
            </div>
          </div>

          ${
            sortedDays.length > 0
              ? `<div style="display:flex;flex-direction:column;gap:6px;">
                   <div style="font-size:12px;font-weight:700;">Fechas registradas y % por fecha (${sortedDays.length})</div>
                   <div class="list-stack" style="gap:6px;">
                     ${sortedDays
                       .map(([dk, ent]) => {
                         const rowBounds = boundsForRepairDatePercent(dk, stageIndex, task.preRepairWorkDays || [], candidateStages);
                         const pctStr = fmtCalibratedPctInput(ent.calibratedPercent);
                         const hintTxt = rowBounds.minPercent != null
                           ? `Mín ${rowBounds.minPercent}%`
                           : (ent.note ? ent.note.slice(0, 26) : 'Toca para ver en calendario');
                         return `
                           <div class="card" style="padding:8px 10px;display:flex;align-items:center;gap:8px;background:${dk === selectedDate ? 'var(--primary-container)' : 'var(--surface-variant)'};">
                             <button type="button" style="flex:1;min-width:0;text-align:left;padding:0;" data-jump-day="${esc(dk)}">
                               <div style="font-weight:700;font-size:13px;">${esc(dk)}${completed && completedDate === dk ? ' · Cumplido' : ''}</div>
                               <div class="muted" style="font-size:11px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(hintTxt)}</div>
                             </button>
                             <input type="number" step="0.1" min="0" max="100" class="input" style="width:90px;min-height:38px;padding:6px 8px;text-align:right;" placeholder="%" data-row-day-pct="${esc(dk)}" value="${esc(pctStr)}" />
                           </div>
                         `;
                       })
                       .join('')}
                   </div>
                 </div>`
              : ''
          }

          <div class="card" style="padding:10px;background:var(--tertiary-container);">
            <div class="row-between" style="gap:8px;">
              <div>
                <div style="font-weight:700;font-size:13px;">Fecha tentativa futura (opcional)</div>
                <div class="muted" style="font-size:11.5px;">
                  ${completed ? 'Procedimiento ya cumplido.' : enableFuture ? `Tentativa: ${esc(plannedDate || selectedDate)} (no confirmada)` : 'Desactivado (sin fecha futura comprometida).'}
                </div>
              </div>
              <input type="checkbox" id="rc-future-toggle" ${enableFuture && !completed ? 'checked' : ''} ${completed ? 'disabled' : ''} style="width:20px;height:20px;accent-color:var(--tertiary);" />
            </div>
          </div>
        `;

        rootEl.querySelector('#rc-prev-year').onclick = () => {
          if (displayYear > 2000) { displayYear -= 1; renderCalendarUi(); }
        };
        rootEl.querySelector('#rc-next-year').onclick = () => {
          if (displayYear < 2100) { displayYear += 1; renderCalendarUi(); }
        };
        rootEl.querySelector('#rc-prev-month').onclick = () => {
          if (displayMonth === 1) { displayMonth = 12; displayYear -= 1; }
          else displayMonth -= 1;
          renderCalendarUi();
        };
        rootEl.querySelector('#rc-next-month').onclick = () => {
          if (displayMonth === 12) { displayMonth = 1; displayYear += 1; }
          else displayMonth += 1;
          renderCalendarUi();
        };
        rootEl.querySelector('#rc-stage-calibrated').oninput = (e) => {
          stageCalibratedText = String(e.target.value || '').slice(0, 10);
          refreshValidationUi();
        };
        rootEl.querySelectorAll('[data-cal-day]').forEach((btn) => {
          btn.onclick = () => {
            selectedDate = btn.dataset.calDay;
            renderCalendarUi();
          };
        });
        rootEl.querySelectorAll('[data-jump-day]').forEach((btn) => {
          btn.onclick = () => {
            selectedDate = btn.dataset.jumpDay;
            const p = parseDdMmYyyyParts(selectedDate);
            if (p) { displayYear = p.year; displayMonth = p.month; }
            renderCalendarUi();
          };
        });
        rootEl.querySelectorAll('[data-row-day-pct]').forEach((inp) => {
          inp.oninput = (e) => {
            const dk = inp.dataset.rowDayPct;
            const raw = String(e.target.value || '').slice(0, 10);
            const pctVal = parseOptionalCalibratedPctInput(raw);
            const prev = workDaysMap.get(dk) || { note: '', calibratedPercent: null };
            workDaysMap.set(dk, { ...prev, calibratedPercent: pctVal });
            if (dk === selectedDate) {
              const selInp = rootEl.querySelector('#rc-day-percent');
              if (selInp) selInp.value = raw;
            }
            refreshValidationUi();
          };
        });
        rootEl.querySelector('#rc-done-toggle').onchange = (e) => {
          completed = !!e.target.checked;
          if (completed && !completedDate) completedDate = selectedDate;
          if (!completed) completedDate = '';
          renderCalendarUi();
        };
        const useSelDone = rootEl.querySelector('#rc-use-sel-done');
        if (useSelDone) {
          useSelDone.onclick = () => { completedDate = selectedDate; renderCalendarUi(); };
        }
        const useTodayDone = rootEl.querySelector('#rc-use-today-done');
        if (useTodayDone) {
          useTodayDone.onclick = () => { completedDate = todayStr; renderCalendarUi(); };
        }
        rootEl.querySelector('#rc-day-worked').onchange = (e) => {
          if (e.target.checked) {
            if (!workDaysMap.has(selectedDate)) workDaysMap.set(selectedDate, { note: '', calibratedPercent: null });
          } else {
            workDaysMap.delete(selectedDate);
          }
          renderCalendarUi();
        };
        rootEl.querySelector('#rc-day-note').oninput = (e) => {
          const val = String(e.target.value || '').slice(0, 200);
          const prev = workDaysMap.get(selectedDate) || { note: '', calibratedPercent: null };
          if (val || workDaysMap.has(selectedDate)) {
            workDaysMap.set(selectedDate, { ...prev, note: val });
            const workedChk = rootEl.querySelector('#rc-day-worked');
            if (workedChk && val) workedChk.checked = true;
          }
        };
        rootEl.querySelector('#rc-day-percent').oninput = (e) => {
          const raw = String(e.target.value || '').slice(0, 10);
          const pctVal = parseOptionalCalibratedPctInput(raw);
          const prev = workDaysMap.get(selectedDate) || { note: '', calibratedPercent: null };
          if (raw.trim() || workDaysMap.has(selectedDate)) {
            workDaysMap.set(selectedDate, { ...prev, calibratedPercent: pctVal });
            const workedChk = rootEl.querySelector('#rc-day-worked');
            if (workedChk && raw.trim()) workedChk.checked = true;
            const rowInp = rootEl.querySelector(`[data-row-day-pct="${selectedDate}"]`);
            if (rowInp) rowInp.value = raw;
          }
          refreshValidationUi();
        };
        rootEl.querySelector('#rc-mark-done-day').onclick = () => {
          completed = true;
          completedDate = selectedDate;
          renderCalendarUi();
        };
        const setPlanBtn = rootEl.querySelector('#rc-set-planned-day');
        if (setPlanBtn) {
          setPlanBtn.onclick = () => { plannedDate = selectedDate; renderCalendarUi(); };
        }
        rootEl.querySelector('#rc-future-toggle').onchange = (e) => {
          enableFuture = !!e.target.checked;
          if (enableFuture && !plannedDate) plannedDate = selectedDate;
          if (!enableFuture) plannedDate = '';
          renderCalendarUi();
        };

        refreshValidationUi();
      };

      renderCalendarUi();

      body.querySelector('#rc-cancel').onclick = close;
      saveBtn.onclick = async () => {
        const updatedStages = buildCandidateStages();
        const monotonicErr = validateMonotonicRepairTaskPercents(task.preRepairWorkDays || [], updatedStages);
        if (monotonicErr) {
          refreshValidationUi();
          showToast(monotonicErr);
          return;
        }
        try {
          await updateTaskStages(project, task, updatedStages, task.observation);
          close();
          showToast('Calendario y fechas guardados');
        } catch (err) {
          showToast(err.message || 'No se pudo guardar el calendario');
        }
      };
    }
  );
}

function openRepairCalibrationModal(project, task) {
  const todayStr = todayDdMmYyyy();
  const initialPre = normalizeStageWorkDays(task.preRepairWorkDays);
  const firstStageDate = (task.stages || [])
    .map((s) => normalizeStageWorkDays(s.workDays)[0]?.date || s.completedDate)
    .find((d) => !!parseDdMmYyyyParts(d));
  const seed = parseDdMmYyyyParts(initialPre[0]?.date) ||
    parseDdMmYyyyParts(firstStageDate) ||
    parseDdMmYyyyParts(todayStr) ||
    { year: 2026, month: 12, day: 1 };

  let displayYear = seed.year;
  let displayMonth = seed.month;
  let selectedDate = fmtTripleDdMmYyyy(seed.year, seed.month, seed.day);
  let unitCalibratedText = fmtCalibratedPctInput(task.calibratedProgressPercent);
  const preDaysMap = new Map(
    initialPre.map((x) => [x.date, { note: x.note || '', calibratedPercent: normalizeOptionalPercent(x.calibratedPercent) }])
  );
  const autoPct = Number(task.progressPercent || 0);

  const buildCandidatePreDays = () =>
    normalizeStageWorkDays(
      [...preDaysMap.entries()].map(([date, ent]) => ({
        date,
        note: ent.note || '',
        calibratedPercent: ent.calibratedPercent,
      }))
    );

  openModal(
    `🎛️ Trabajos previos y calibración %`,
    `
      <div class="muted" style="margin-bottom:8px;">${esc(task.title)} · Solo Platinum / Gold</div>
      <div id="rcal-root" class="list-stack" style="gap:10px;"></div>
      <div id="rcal-error-banner" style="display:none;margin-top:8px;padding:10px 12px;border-radius:10px;background:var(--error-container, #fce8e6);color:var(--on-error-container, #8c1d18);font-size:12.5px;font-weight:600;"></div>
      <div class="modal-actions-2" style="margin-top:12px;">
        <button type="button" class="btn btn-secondary" id="rcal-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" id="rcal-save">Guardar calibración</button>
      </div>
    `,
    (body, close) => {
      const rootEl = body.querySelector('#rcal-root');
      const errorBanner = body.querySelector('#rcal-error-banner');
      const saveBtn = body.querySelector('#rcal-save');

      const refreshPreValidationUi = () => {
        const candidatePre = buildCandidatePreDays();
        const err = validateMonotonicRepairTaskPercents(candidatePre, task.stages || []);
        if (err) {
          errorBanner.textContent = err;
          errorBanner.style.display = 'block';
          saveBtn.disabled = true;
        } else {
          errorBanner.textContent = '';
          errorBanner.style.display = 'none';
          saveBtn.disabled = false;
        }
        const hintEl = rootEl.querySelector('#rcal-day-bounds-hint');
        if (hintEl) {
          const b = boundsForRepairDatePercent(selectedDate, -1, candidatePre, task.stages || []);
          const parts = [];
          if (b.minPercent != null) parts.push(`Mín. desde ${b.minDate}: ${b.minPercent}%`);
          if (b.maxPercent != null) parts.push(`Máx. por fecha posterior (${b.maxDate}): ${b.maxPercent}%`);
          hintEl.textContent = parts.length ? parts.join(' · ') : 'Regla: no puede ser menor al % de una fecha anterior.';
        }
      };

      const renderCalUi = () => {
        const isSelWorked = preDaysMap.has(selectedDate);
        const selEntry = preDaysMap.get(selectedDate) || { note: '', calibratedPercent: null };
        const daysInMonth = new Date(displayYear, displayMonth, 0).getDate();
        const firstDow = (new Date(displayYear, displayMonth - 1, 1).getDay() + 6) % 7;
        const cells = [];
        for (let i = 0; i < firstDow; i++) cells.push('<div class="repair-cal-blank"></div>');
        for (let d = 1; d <= daysInMonth; d++) {
          const dStr = fmtTripleDdMmYyyy(displayYear, displayMonth, d);
          const isSel = dStr === selectedDate;
          const isWork = preDaysMap.has(dStr);
          const hasNote = !!((preDaysMap.get(dStr)?.note || '').trim());
          const cls = ['repair-cal-cell', isSel ? 'is-selected' : '', isWork ? 'is-worked' : ''].filter(Boolean).join(' ');
          cells.push(
            `<button type="button" class="${cls}" data-pre-day="${esc(dStr)}">
              <span>${d}</span>
              ${isWork ? `<span class="repair-cal-dot ${hasNote ? 'has-note' : ''}"></span>` : ''}
            </button>`
          );
        }

        const candidatePre = buildCandidatePreDays();
        const sortedPre = [...preDaysMap.entries()].sort((a, b) => ddMmYyyySortKey(a[0]).localeCompare(ddMmYyyySortKey(b[0])));

        rootEl.innerHTML = `
          <div class="card" style="padding:10px;background:var(--primary-container);">
            <div style="font-weight:700;font-size:13.5px;">Calibración de % reportado</div>
            <div class="muted" style="font-size:11.5px;margin:4px 0 6px;">
              Cálculo automático actual: <strong>${autoPct}%</strong>. Puedes ingresar un porcentaje calibrado (incluso menor al real) para alinear con informes enviados por correo y conservar margen.
            </div>
            <div class="field" style="margin-bottom:0;">
              <label style="font-size:11.5px;">% Calibrado de la unidad (opcional, 0-100)</label>
              <input type="number" step="0.1" min="0" max="100" class="input" id="rcal-unit-pct" placeholder="Vacío = usar ${autoPct}% automático" value="${esc(unitCalibratedText)}" />
            </div>
            ${unitCalibratedText ? `<button type="button" class="btn btn-secondary btn-sm" style="margin-top:6px;" id="rcal-clear-unit">Restablecer automático (${autoPct}%)</button>` : ''}
          </div>

          <div class="card" style="padding:10px;">
            <div style="font-weight:700;font-size:13.5px;">Trabajos previos a la primera reparación</div>
            <div class="muted" style="font-size:11.5px;margin-bottom:8px;">Selecciona cualquier fecha anterior (sin restricción) para registrar jornadas previas y observaciones.</div>
            <div class="row-between" style="margin-bottom:8px;">
              <div style="display:flex;align-items:center;gap:2px;">
                <button type="button" class="icon-btn" id="rcal-prev-year" aria-label="Año anterior">«</button>
                <button type="button" class="icon-btn" id="rcal-prev-month" aria-label="Mes anterior">◀</button>
              </div>
              <strong style="font-size:14px;">${esc(REPAIR_CAL_MONTHS[displayMonth - 1])} ${displayYear}</strong>
              <div style="display:flex;align-items:center;gap:2px;">
                <button type="button" class="icon-btn" id="rcal-next-month" aria-label="Mes siguiente">▶</button>
                <button type="button" class="icon-btn" id="rcal-next-year" aria-label="Año siguiente">»</button>
              </div>
            </div>
            <div class="repair-cal-weekdays">
              <span>L</span><span>M</span><span>X</span><span>J</span><span>V</span><span>S</span><span>D</span>
            </div>
            <div class="repair-cal-grid">${cells.join('')}</div>
          </div>

          <div class="card" style="padding:10px;background:var(--surface-variant);">
            <div class="row-between" style="gap:8px;margin-bottom:6px;">
              <div>
                <div style="font-weight:700;font-size:13.5px;">Fecha previa: ${esc(selectedDate)}</div>
                <div class="muted" style="font-size:11.5px;">Trabajo previo a la reparación</div>
              </div>
              <input type="checkbox" id="rcal-day-worked" ${isSelWorked ? 'checked' : ''} style="width:20px;height:20px;accent-color:var(--primary);" />
            </div>
            <textarea class="input" id="rcal-day-note" rows="2" maxlength="200" placeholder="Observación de trabajos previos del ${esc(selectedDate)}…">${esc(selEntry.note || '')}</textarea>
            <div class="field" style="margin-top:8px;margin-bottom:0;">
              <label style="font-size:11.5px;">% Calibrado en esta fecha (opcional, 0-100)</label>
              <input type="number" step="0.1" min="0" max="100" class="input" id="rcal-day-percent" placeholder="Ej. 5.0" value="${esc(fmtCalibratedPctInput(selEntry.calibratedPercent))}" />
              <div id="rcal-day-bounds-hint" class="muted" style="font-size:11px;margin-top:4px;"></div>
            </div>
          </div>

          ${
            sortedPre.length > 0
              ? `<div style="display:flex;flex-direction:column;gap:6px;">
                   <div style="font-size:12px;font-weight:700;">Trabajos previos registrados y % (${sortedPre.length})</div>
                   <div class="list-stack" style="gap:6px;">
                     ${sortedPre
                       .map(([dk, ent]) => {
                         const rowBounds = boundsForRepairDatePercent(dk, -1, candidatePre, task.stages || []);
                         const pctStr = fmtCalibratedPctInput(ent.calibratedPercent);
                         const hintTxt = rowBounds.minPercent != null
                           ? `Mín ${rowBounds.minPercent}%`
                           : (ent.note ? ent.note.slice(0, 26) : 'Toca para ver en calendario');
                         return `
                           <div class="card" style="padding:8px 10px;display:flex;align-items:center;gap:8px;background:${dk === selectedDate ? 'var(--primary-container)' : 'var(--surface-variant)'};">
                             <button type="button" style="flex:1;min-width:0;text-align:left;padding:0;" data-jump-pre="${esc(dk)}">
                               <div style="font-weight:700;font-size:13px;">${esc(dk)}</div>
                               <div class="muted" style="font-size:11px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(hintTxt)}</div>
                             </button>
                             <input type="number" step="0.1" min="0" max="100" class="input" style="width:90px;min-height:38px;padding:6px 8px;text-align:right;" placeholder="%" data-row-pre-pct="${esc(dk)}" value="${esc(pctStr)}" />
                           </div>
                         `;
                       })
                       .join('')}
                   </div>
                 </div>`
              : ''
          }
        `;

        rootEl.querySelector('#rcal-unit-pct').oninput = (e) => {
          unitCalibratedText = String(e.target.value || '').slice(0, 10);
        };
        const clrBtn = rootEl.querySelector('#rcal-clear-unit');
        if (clrBtn) {
          clrBtn.onclick = () => { unitCalibratedText = ''; renderCalUi(); };
        }
        rootEl.querySelector('#rcal-prev-year').onclick = () => {
          if (displayYear > 2000) { displayYear -= 1; renderCalUi(); }
        };
        rootEl.querySelector('#rcal-next-year').onclick = () => {
          if (displayYear < 2100) { displayYear += 1; renderCalUi(); }
        };
        rootEl.querySelector('#rcal-prev-month').onclick = () => {
          if (displayMonth === 1) { displayMonth = 12; displayYear -= 1; } else displayMonth -= 1;
          renderCalUi();
        };
        rootEl.querySelector('#rcal-next-month').onclick = () => {
          if (displayMonth === 12) { displayMonth = 1; displayYear += 1; } else displayMonth += 1;
          renderCalUi();
        };
        rootEl.querySelectorAll('[data-pre-day]').forEach((btn) => {
          btn.onclick = () => { selectedDate = btn.dataset.preDay; renderCalUi(); };
        });
        rootEl.querySelectorAll('[data-jump-pre]').forEach((btn) => {
          btn.onclick = () => {
            selectedDate = btn.dataset.jumpPre;
            const p = parseDdMmYyyyParts(selectedDate);
            if (p) { displayYear = p.year; displayMonth = p.month; }
            renderCalUi();
          };
        });
        rootEl.querySelectorAll('[data-row-pre-pct]').forEach((inp) => {
          inp.oninput = (e) => {
            const dk = inp.dataset.rowPrePct;
            const raw = String(e.target.value || '').slice(0, 10);
            const pctVal = parseOptionalCalibratedPctInput(raw);
            const prev = preDaysMap.get(dk) || { note: '', calibratedPercent: null };
            preDaysMap.set(dk, { ...prev, calibratedPercent: pctVal });
            if (dk === selectedDate) {
              const selInp = rootEl.querySelector('#rcal-day-percent');
              if (selInp) selInp.value = raw;
            }
            refreshPreValidationUi();
          };
        });
        rootEl.querySelector('#rcal-day-worked').onchange = (e) => {
          if (e.target.checked) {
            if (!preDaysMap.has(selectedDate)) preDaysMap.set(selectedDate, { note: '', calibratedPercent: null });
          } else {
            preDaysMap.delete(selectedDate);
          }
          renderCalUi();
        };
        rootEl.querySelector('#rcal-day-note').oninput = (e) => {
          const val = String(e.target.value || '').slice(0, 200);
          const prev = preDaysMap.get(selectedDate) || { note: '', calibratedPercent: null };
          if (val || preDaysMap.has(selectedDate)) {
            preDaysMap.set(selectedDate, { ...prev, note: val });
            const chk = rootEl.querySelector('#rcal-day-worked');
            if (chk && val) chk.checked = true;
          }
        };
        rootEl.querySelector('#rcal-day-percent').oninput = (e) => {
          const raw = String(e.target.value || '').slice(0, 10);
          const pctVal = parseOptionalCalibratedPctInput(raw);
          const prev = preDaysMap.get(selectedDate) || { note: '', calibratedPercent: null };
          if (raw.trim() || preDaysMap.has(selectedDate)) {
            preDaysMap.set(selectedDate, { ...prev, calibratedPercent: pctVal });
            const chk = rootEl.querySelector('#rcal-day-worked');
            if (chk && raw.trim()) chk.checked = true;
            const rowInp = rootEl.querySelector(`[data-row-pre-pct="${selectedDate}"]`);
            if (rowInp) rowInp.value = raw;
          }
          refreshPreValidationUi();
        };

        refreshPreValidationUi();
      };

      renderCalUi();

      body.querySelector('#rcal-cancel').onclick = close;
      saveBtn.onclick = async () => {
        const finalPre = buildCandidatePreDays();
        const monotonicErr = validateMonotonicRepairTaskPercents(finalPre, task.stages || []);
        if (monotonicErr) {
          refreshPreValidationUi();
          showToast(monotonicErr);
          return;
        }
        const unitCal = parseOptionalCalibratedPctInput(unitCalibratedText);
        try {
          await updateTaskStages(project, task, task.stages || [], task.observation, {
            preRepairWorkDays: finalPre,
            calibratedProgressPercent: unitCal,
            updateCalibrationAndPreWork: true,
          });
          close();
          showToast('Trabajos previos y calibración guardados');
        } catch (err) {
          showToast(err.message || 'No se pudo guardar calibración');
        }
      };
    }
  );
}

function openRepairProgressExcelModal(project, tasks) {
  const totalStages = tasks.reduce((acc, t) => acc + (t.stages?.length || 0), 0);
  const doneStages = tasks.reduce((acc, t) => acc + (t.stages || []).filter((s) => s.completed).length, 0);
  const workedDaysCount = tasks.reduce(
    (acc, t) =>
      acc +
      normalizeStageWorkDays(t.preRepairWorkDays).length +
      (t.stages || []).reduce((sAcc, st) => sAcc + normalizeStageWorkDays(st.workDays).length, 0),
    0
  );
  const futureCount = tasks.reduce(
    (acc, t) => acc + (t.stages || []).filter((s) => !s.completed && !!s.plannedDate).length,
    0
  );

  openModal(
    '📊 Excel de Avance · Reparación',
    `
      <div class="list-stack" style="gap:10px;">
        <div class="card" style="padding:10px;background:var(--surface-variant);">
          <div style="font-size:12px;font-weight:700;">Checklist (${doneStages}/${totalStages}) · Bitácora (${workedDaysCount}d)${futureCount > 0 ? ` · ${futureCount} fut.` : ''}</div>
        </div>
        <div class="card" style="padding:10px;">
          <div class="row-between" style="gap:10px;">
            <div style="font-weight:700;font-size:13px;">Incluir hoja Cronograma Gantt</div>
            <input type="checkbox" id="re-gantt-switch" checked style="width:20px;height:20px;accent-color:var(--primary);" />
          </div>
        </div>
        <div class="card" style="padding:10px;">
          <div class="row-between" style="gap:10px;">
            <div style="font-weight:700;font-size:13px;">Incluir hoja Bitácora Diaria</div>
            <input type="checkbox" id="re-calendar-switch" checked style="width:20px;height:20px;accent-color:var(--primary);" />
          </div>
        </div>
        <div class="card" style="padding:10px;">
          <div class="row-between" style="gap:10px;">
            <div style="font-weight:700;font-size:13px;">Incluir trabajos previos a la reparación</div>
            <input type="checkbox" id="re-prerepair-switch" checked style="width:20px;height:20px;accent-color:var(--primary);" />
          </div>
        </div>
        <div class="card" style="padding:10px;">
          <div class="row-between" style="gap:10px;">
            <div style="font-weight:700;font-size:13px;">Incluir observaciones</div>
            <input type="checkbox" id="re-observations-switch" checked style="width:20px;height:20px;accent-color:var(--primary);" />
          </div>
        </div>
        <div class="card" style="padding:10px;">
          <div class="row-between" style="gap:10px;">
            <div style="font-weight:700;font-size:13px;">Incluir procedimientos siguientes</div>
            <input type="checkbox" id="re-next-steps-switch" checked style="width:20px;height:20px;accent-color:var(--primary);" />
          </div>
        </div>
        <div class="card" style="padding:10px;">
          <div class="row-between" style="gap:10px;">
            <div style="font-weight:700;font-size:13px;">Incluir fechas tentativas de procedimientos futuros</div>
            <input type="checkbox" id="re-future-switch" style="width:20px;height:20px;accent-color:var(--primary);" />
          </div>
        </div>
        <div class="modal-actions-2">
          <button type="button" class="btn btn-secondary" id="re-cancel">Cancelar</button>
          <button type="button" class="btn btn-primary" id="re-download">Descargar Excel</button>
        </div>
      </div>
    `,
    (body, close) => {
      body.querySelector('#re-cancel').onclick = close;
      body.querySelector('#re-download').onclick = async () => {
        const includeFutureDates = !!body.querySelector('#re-future-switch')?.checked;
        const includeNextSteps = !!body.querySelector('#re-next-steps-switch')?.checked;
        const includeGanttSheet = !!body.querySelector('#re-gantt-switch')?.checked;
        const includeCalendarSheet = !!body.querySelector('#re-calendar-switch')?.checked;
        const includePreRepair = !!body.querySelector('#re-prerepair-switch')?.checked;
        const includeObservations = !!body.querySelector('#re-observations-switch')?.checked;
        try {
          const name = await downloadRepairProgressExcelWorkbook({
            project,
            tasks,
            includeFutureDates,
            includeNextSteps,
            includeGanttSheet,
            includeCalendarSheet,
            includePreRepair,
            includeObservations,
          });
          close();
          showToast(`Excel generado: ${name}`);
        } catch (err) {
          showToast(err.message || 'No se pudo generar el Excel');
        }
      };
    }
  );
}

