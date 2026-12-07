import {
  ADMIN_TIERS,
  ASSIGNABLE_ROLES,
  COLLABORATOR_ROLES,
  DEFAULT_CLEANING_PARTS,
  DEFAULT_REPAIR_STAGES,
  PROJECT_TYPES,
  adminTierForEmail,
  computeProjectSummary,
  effectiveRoleForProject,
  formatIsoDateShortDisplay,
  normalizeEmail,
} from './models.js';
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
  formatNextWorkPhrase,
  formatSpanishDayAndShortDate,
  isHoistTaskCompleted,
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
  addTasksBatch,
  createProject,
  inviteCollaborator,
  moveProjectToTrash,
  moveTaskToTrash,
  removeCollaborator,
  restoreProjectFromTrash,
  restoreTaskFromTrash,
  setCollaboratorRole,
  updateHoistTask,
  updateProjectDetails,
  updateProjectReportDefaults,
  updateTaskStages,
} from './repository.js';
import { esc, openModal, renderAvatar, showToast } from './ui-helpers.js';

export function renderProjectsTab(state, actions) {
  const activeProjects = state.projects.filter((p) => !p.deleted);
  const trashedProjects = state.projects.filter((p) => p.deleted);

  if (state.selectedProjectId) {
    const project = activeProjects.find((p) => p.id === state.selectedProjectId);
    if (project) return renderProjectDetail(state, project, actions);
  }

  const filter = state.projectTypeFilter || 'ALL';
  const filtered = filter === 'ALL' ? activeProjects : activeProjects.filter((p) => p.projectType === filter);
  const avgProgress =
    filtered.length > 0
      ? Math.round(filtered.reduce((s, p) => s + Number(p.progressPercent || 0), 0) / filtered.length)
      : 0;
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;

  return `
    <div class="list-stack">
      <div class="card">
        <div class="section-header">
          <div>
            <div class="section-title">Resumen de Proyectos</div>
            <div class="section-subtitle">${filtered.length} proyectos activos · ${avgProgress}% avance global</div>
          </div>
          <div style="display:flex;gap:6px;">
            ${isPlatinum && trashedProjects.length > 0 ? `<button class="btn btn-secondary btn-sm" data-action="open-trash">Papelera (${trashedProjects.length})</button>` : ''}
            ${isPlatinum ? `<button class="btn btn-primary btn-sm" data-action="new-project">+ Nuevo</button>` : ''}
          </div>
        </div>
        <div class="chips-scroll">
          ${[
            ['ALL', 'Todos'],
            ['POLIPASTO', 'Polipasto'],
            ['REPARACION', 'Reparación'],
            ['LIMPIEZA', 'Limpieza'],
          ]
            .map(
              ([id, label]) =>
                `<button class="chip ${filter === id ? 'selected' : ''}" data-action="filter-project-type" data-type="${id}">${label}</button>`
            )
            .join('')}
        </div>
      </div>

      ${
        filtered.length === 0
          ? `<div class="card" style="text-align:center;padding:28px 16px;">
              <div style="font-weight:800;font-size:16px;margin-bottom:6px;">Sin proyectos visibles</div>
              <div class="muted">Crea un proyecto con su código obligatorio para comenzar a registrar turbinas y asistencias.</div>
            </div>`
          : filtered
              .map((p) => {
                const typeMeta = PROJECT_TYPES[p.projectType] || PROJECT_TYPES.POLIPASTO;
                const role = effectiveRoleForProject(p, state.capabilities, state.userEmail, state.userUid);
                const pct = Math.round(Number(p.progressPercent || 0));
                return `
                  <div class="card" style="cursor:pointer;" data-action="open-project" data-id="${esc(p.id)}">
                    <div class="row-between" style="margin-bottom:6px;">
                      <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                        ${p.code ? `<span class="badge badge-green">${esc(p.code)}</span>` : ''}
                        <span class="badge badge-amber">${esc(typeMeta.shortLabel)}</span>
                        ${p.displaced ? `<span class="badge badge-viaje">Desplazado</span>` : ''}
                      </div>
                      <strong style="color:var(--primary);flex-shrink:0;">${pct}%</strong>
                    </div>
                    <div style="margin-bottom:6px;">
                      <span class="badge">${esc(COLLABORATOR_ROLES[role]?.shortLabel || 'Invitado')}</span>
                    </div>
                    <div style="font-weight:800;font-size:16px;">${esc(p.name)}</div>
                    <div class="muted" style="margin:2px 0 10px;">${esc(p.siteName || 'Parque eólico')} · ${p.completedTasks || 0}/${p.totalTasks || 0} ${esc(typeMeta.unitPlural)}${(p.startDate || p.endDate) ? ` · ${esc(formatIsoDateShortDisplay(p.startDate) || '—')} a ${esc(formatIsoDateShortDisplay(p.endDate) || '—')}` : ''}</div>
                    <div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div>
                  </div>
                `;
              })
              .join('')
      }
    </div>
  `;
}

function renderProjectDetail(state, project, actions) {
  const tasks = (state.tasksByProject[project.id] || []).filter((t) => !t.deleted);
  const trashedTasks = (state.tasksByProject[project.id] || []).filter((t) => t.deleted);
  const typeMeta = PROJECT_TYPES[project.projectType] || PROJECT_TYPES.POLIPASTO;
  const role = effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid);
  const isAdmin = role === 'OWNER' || role === 'ADMIN';
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  const canEdit = role !== 'VIEWER';
  const pct = Math.round(Number(project.progressPercent || 0));
  const summary = computeProjectSummary(tasks, project.projectType);
  const displayPct = tasks.length > 0 ? formatAppPercent(summary.progressPercent) : `${pct}%`;

  return `
    <div class="list-stack">
      <div class="card">
        <div class="row-between" style="margin-bottom:10px;">
          <button class="btn btn-secondary btn-sm" data-action="back-projects">← Proyectos</button>
          <div style="display:flex;gap:6px;">
            <button class="btn btn-tonal btn-sm" data-action="manage-team" data-id="${esc(project.id)}">Equipo (${(project.memberEmails || []).length})</button>
            ${isAdmin ? `<button class="btn btn-secondary btn-sm" data-action="edit-project" data-id="${esc(project.id)}">Editar</button>` : ''}
          </div>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;margin-bottom:6px;">
          ${project.code ? `<span class="badge badge-green">Cód. ${esc(project.code)}</span>` : ''}
          <span class="badge badge-amber">${esc(typeMeta.title)}</span>
          ${project.displaced ? `<span class="badge badge-viaje">Desplazado (fuera de casa)</span>` : ''}
          <span class="badge">${esc(COLLABORATOR_ROLES[role]?.shortLabel || 'Invitado')}</span>
        </div>
        <div style="font-size:19px;font-weight:800;">${esc(project.name)}</div>
        <div class="muted" style="margin-bottom:10px;">${esc(project.siteName || 'Parque eólico')} · ${tasks.length} ${esc(typeMeta.unitPlural)}${(project.startDate || project.endDate) ? ` · ${esc(formatIsoDateShortDisplay(project.startDate) || '—')} a ${esc(formatIsoDateShortDisplay(project.endDate) || '—')}` : ''}</div>
        <div class="row-between" style="font-size:13px;font-weight:700;margin-bottom:5px;gap:8px;">
          <span>Avance general</span>
          <div style="display:flex;align-items:center;gap:8px;">
            <span style="font-size:18px;font-weight:800;color:var(--primary);">${esc(displayPct)}</span>
            <button class="icon-btn" style="background:var(--primary-container);color:var(--on-primary-container);" data-action="compose-hoist-email" data-id="${esc(project.id)}" title="Redactar correo automático" aria-label="Redactar correo automático">✉️</button>
          </div>
        </div>
        <div class="progress-track"><div class="progress-fill" style="width:${Math.round(summary.progressPercent || pct)}%"></div></div>
        <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:12px;">
          ${isPlatinum ? `<button class="btn btn-primary btn-sm" data-action="add-tasks" data-id="${esc(project.id)}">+ Agregar ${esc(typeMeta.unitPlural)}</button>` : ''}
          <button class="btn btn-tonal btn-sm" data-action="go-attendance-project" data-id="${esc(project.id)}">Marcar asistencia</button>
          ${isPlatinum && trashedTasks.length > 0 ? `<button class="btn btn-secondary btn-sm" data-action="restore-tasks" data-id="${esc(project.id)}">Papelera unidades (${trashedTasks.length})</button>` : ''}
          ${isPlatinum ? `<button class="btn btn-danger btn-sm" data-action="trash-project" data-id="${esc(project.id)}">Mover a papelera</button>` : ''}
        </div>
      </div>

      ${
        tasks.length === 0
          ? `<div class="card" style="text-align:center;padding:24px;">
              <div class="muted">No hay ${esc(typeMeta.unitPlural)} registradas todavía.</div>
            </div>`
          : tasks
              .map((task) => renderTaskCard(project, task, canEdit, isPlatinum, state))
              .join('')
      }
    </div>
  `;
}

function renderTaskCard(project, task, canEdit, isPlatinum, state = null) {
  const isHoist = project.projectType === 'POLIPASTO';
  const pct = Number(task.progressPercent || 0);
  if (isHoist) {
    const failed = !!task.secondPartDate && task.hoistResult === 'NO_CERTIFICADO';
    const badgeCls = failed ? 'badge-red' : pct >= 100 ? 'badge-green' : pct >= 50 ? 'badge-amber' : '';
    const statusText = failed ? 'No certificado' : pct >= 100 ? 'Certificado' : pct >= 50 ? '50% (1ª parte)' : 'Pendiente';
    return `
      <div class="card">
        <div class="row-between">
          <div>
            <div style="font-weight:800;font-size:15px;">${esc(task.title)}</div>
            ${task.subtitle ? `<div class="muted">${esc(task.subtitle)}</div>` : ''}
          </div>
          <span class="badge ${badgeCls}">${statusText}</span>
        </div>
        <div class="grid-2" style="margin-top:10px;font-size:12.5px;">
          <div class="card-subtle"><strong>1ª Parte:</strong> ${esc(task.firstPartDate || '—')}</div>
          <div class="card-subtle"><strong>2ª Parte:</strong> ${esc(task.secondPartDate || '—')}</div>
        </div>
        ${task.observation ? `<div class="muted" style="margin-top:8px;">Obs: ${esc(task.observation)}</div>` : ''}
        ${
          canEdit || isPlatinum
            ? `<div style="display:flex;gap:8px;margin-top:10px;">
                ${canEdit ? `<button class="btn btn-tonal btn-sm" data-action="edit-hoist-task" data-project="${esc(project.id)}" data-task="${esc(task.id)}">Actualizar fechas / estado</button>` : ''}
                ${isPlatinum ? `<button class="btn btn-danger btn-sm" data-action="trash-task" data-project="${esc(project.id)}" data-task="${esc(task.id)}">Eliminar</button>` : ''}
              </div>`
            : ''
        }
      </div>
    `;
  }

  const stages = task.stages || [];
  const isCleaning = project.projectType === 'LIMPIEZA';
  const isExpanded = !isCleaning || (state?.expandedCleaningTaskIds || []).includes(task.id);
  const completedCount = stages.filter((s) => s.completed).length;
  return `
    <div class="card">
      ${
        isCleaning
          ? `<button type="button" class="row-between" style="width:100%;background:none;border:none;padding:0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-cleaning-task" data-task="${esc(task.id)}">
              <div>
                <div style="font-weight:800;font-size:15px;">${esc(task.title)}</div>
                <div class="muted">${completedCount}/${stages.length} zonas${task.subtitle ? ` · ${esc(task.subtitle)}` : ''}</div>
              </div>
              <div style="display:flex;align-items:center;gap:8px;flex-shrink:0;">
                <span class="badge ${pct >= 100 ? 'badge-green' : 'badge-amber'}">${pct}%</span>
                <span style="font-size:13px;font-weight:800;">${isExpanded ? '▲' : '▼'}</span>
              </div>
            </button>`
          : `<div class="row-between" style="margin-bottom:8px;">
              <div>
                <div style="font-weight:800;font-size:15px;">${esc(task.title)}</div>
                ${task.subtitle ? `<div class="muted">${esc(task.subtitle)}</div>` : ''}
              </div>
              <span class="badge ${pct >= 100 ? 'badge-green' : 'badge-amber'}">${pct}%</span>
            </div>`
      }
      ${
        isExpanded
          ? `<div style="${isCleaning ? 'margin-top:10px;border-top:1px solid var(--outline-variant);padding-top:10px;' : ''}">
              <div class="chips-row">
                ${stages
                  .map(
                    (st, idx) => `
                      <button class="chip ${st.completed ? 'selected' : ''}" ${!canEdit ? 'disabled' : ''} data-action="toggle-stage" data-project="${esc(project.id)}" data-task="${esc(task.id)}" data-stage="${idx}">
                        ${st.completed ? '✓' : '○'} ${esc(st.name)}${st.completed && st.completedDate ? ` (${esc(st.completedDate.slice(0, 5))})` : ''}
                      </button>`
                  )
                  .join('')}
              </div>
              ${task.observation ? `<div class="muted" style="margin-top:8px;">Obs: ${esc(task.observation)}</div>` : ''}
              ${
                canEdit || isPlatinum
                  ? `<div style="margin-top:10px;display:flex;justify-content:space-between;gap:8px;">
                      ${canEdit ? `<button class="btn btn-secondary btn-sm" data-action="edit-stage-obs" data-project="${esc(project.id)}" data-task="${esc(task.id)}">Observación</button>` : '<span></span>'}
                      ${isPlatinum ? `<button class="btn btn-danger btn-sm" data-action="trash-task" data-project="${esc(project.id)}" data-task="${esc(task.id)}">Eliminar</button>` : ''}
                    </div>`
                  : ''
              }
            </div>`
          : ''
      }
    </div>
  `;
}

export function bindProjectEvents(root, state, { setState }) {
  root.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-action]');
    if (!btn) return;
    const action = btn.dataset.action;

    if (action === 'filter-project-type') {
      setState({ projectTypeFilter: btn.dataset.type });
    } else if (action === 'open-project') {
      setState({ selectedProjectId: btn.dataset.id, expandedCleaningTaskIds: [] });
    } else if (action === 'back-projects') {
      setState({ selectedProjectId: null, expandedCleaningTaskIds: [] });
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
    } else if (action === 'edit-project') {
      const p = state.projects.find((x) => x.id === btn.dataset.id);
      if (p) openEditProjectModal(p);
    } else if (action === 'trash-project') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede enviar a papelera');
      const id = btn.dataset.id;
      openModal('Mover a papelera', `<p class="muted">¿Deseas mover este proyecto a la papelera?</p><div style="display:flex;gap:8px;margin-top:12px;"><button class="btn btn-danger btn-block" id="confirm-trash-proj">Mover a papelera</button></div>`, (body, close) => {
        body.querySelector('#confirm-trash-proj').onclick = async () => {
          try {
            await moveProjectToTrash(id);
            setState({ selectedProjectId: null });
            close();
            showToast('Proyecto movido a papelera');
          } catch (err) {
            showToast(err.message);
          }
        };
      });
    } else if (action === 'open-trash') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum tiene acceso a la papelera');
      const trashed = state.projects.filter((p) => p.deleted);
      openModal(
        'Papelera de proyectos',
        `<div class="list-stack">${trashed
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
    } else if (action === 'edit-hoist-task') {
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      const t = (state.tasksByProject[btn.dataset.project] || []).find((x) => x.id === btn.dataset.task);
      if (p && t) openEditHoistModal(p, t);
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
    } else if (action === 'trash-task') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede eliminar unidades');
      const p = state.projects.find((x) => x.id === btn.dataset.project);
      if (p) {
        try {
          await moveTaskToTrash(p, btn.dataset.task);
          showToast('Unidad movida a papelera');
        } catch (err) {
          showToast(err.message);
        }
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
          <strong style="font-size:13px;">Proyecto desplazado (fuera de casa)</strong>
          <div class="muted">Autocompleta los días sin marca como proyecto (0:00) en lugar de En casa.</div>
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
          <strong style="font-size:13px;">Proyecto desplazado (fuera de casa)</strong>
          <div class="muted">Autocompleta los días sin marca como proyecto (0:00) en lugar de En casa.</div>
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
  const isAdmin = (state.capabilities?.activePreview ? state.capabilities.activePreview.role === 'ADMIN' : true) &&
    (normalizeEmail(project.ownerEmail) === state.userEmail || (project.adminEmails || []).some((e) => normalizeEmail(e) === state.userEmail));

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
          : ''
      }
      ${members
        .map(
          (m) => `<div class="card-subtle row-between">
            <div style="display:flex;align-items:center;gap:10px;min-width:0;">
              ${renderAvatar(m.photoUrl, m.name)}
              <div style="min-width:0;">
                <div style="font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(m.name)}</div>
                <div class="muted" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(m.email)}</div>
                <div style="margin-top:4px;display:flex;gap:4px;flex-wrap:wrap;">
                  <span class="badge badge-green">${esc(COLLABORATOR_ROLES[m.role]?.shortLabel || m.role)}</span>
                  ${m.tier ? `<span class="badge badge-amber">${esc(ADMIN_TIERS[m.tier]?.shortLabel || m.tier)}</span>` : ''}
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
        <div class="field"><label>1ª Parte (dd/MM/yyyy)</label><input class="input" id="hf-p1" value="${esc(task.firstPartDate || '')}" placeholder="04/12/2026" /></div>
        <div class="field"><label>2ª Parte (dd/MM/yyyy)</label><input class="input" id="hf-p2" value="${esc(task.secondPartDate || '')}" placeholder="05/12/2026" /></div>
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
            firstPartDate: body.querySelector('#hf-p1').value,
            secondPartDate: body.querySelector('#hf-p2').value,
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

function openEditStageObservationModal(project, task) {
  openModal(
    `Observación · ${task.title}`,
    `<form id="stage-obs-form">
      <div class="field"><label>Observación (aparece automáticamente en el correo diario)</label><textarea class="textarea" id="so-obs" maxlength="150">${esc(task.observation || '')}</textarea></div>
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
  const concludedCount = tasks.filter((t) => !t.deleted && isHoistTaskCompleted(t)).length;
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
