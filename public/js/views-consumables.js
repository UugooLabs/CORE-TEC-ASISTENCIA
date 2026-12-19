import {
  BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE,
  INVENTORY_UNITS,
  autoMatchConsumableLineToInventory,
  currentTodayDateKey,
  eligibleConsumableProjectsForUser,
  formatDisplayDate,
  formatInventoryQty,
  groupConsumableLogsByDate,
  inventoryCategoryMeta,
  inventoryUnitMeta,
  normalizeConsumableAssignedStages,
  normalizeConsumableLineSequence,
  parseQuickConsumableTextLines,
  resolveConsumableAssignableScope,
  resolveInventoryAccessProfile,
  resolvedConsumableEntryAssignedLabels,
  resolvedConsumableLineAssignedStages,
  viewableConsumableProjectsForUser,
} from './models.js';
import {
  addItemsToConsumableList,
  addManualItemToConsumableList,
  bulkAddConsumableLines,
  changeConsumableLineUnit,
  createConsumableList,
  deleteConsumableList,
  deleteConsumableTemplate,
  deleteConsumableUsageLog,
  promoteConsumableListToOriginal,
  quickAddConsumableLineAndMaybeRecord,
  recordConsumableUsage,
  recordConsumableUsageBatch,
  removeItemFromConsumableList,
  saveConsumableTemplate,
  updateConsumableLineAssignedStages,
  updateConsumableListMeta,
} from './repository.js';
import { esc, openModal, showToast } from './ui-helpers.js';
import { openInventoryExcelExportModal } from './views-inventory-modals.js';

let selectedConsumableProjectFilter = '';
let activeDetailTab = 'list'; // 'list' | 'add'
let listStageFilter = ''; // '' = Todos, '__NONE__' = Sin asignar, or stage/part name
const expandedLogLineIds = new Set();

let dailyDateKey = currentTodayDateKey();
let dailyProcessName = '';
let selectedBatchStages = [];
let dailySearch = '';
let dailyOnlyWithQty = false;
const dailyDraftsBySessionKey = new Map();
const quickAddByListId = new Map();

function getSessionDraftMap(listId, dateKey) {
  const key = `${listId}_${dateKey}`;
  if (!dailyDraftsBySessionKey.has(key)) {
    dailyDraftsBySessionKey.set(key, new Map());
  }
  return dailyDraftsBySessionKey.get(key);
}

function getLineDraft(sessionMap, lineId) {
  return sessionMap.get(lineId) || { quantity: '', note: '', noteExpanded: false };
}

function getQuickAddDraft(listId) {
  if (!quickAddByListId.has(listId)) {
    quickAddByListId.set(listId, { name: '', unit: 'Unid', qty: '' });
  }
  return quickAddByListId.get(listId);
}

function parsePositiveDraftQty(raw) {
  const n = Number(String(raw ?? '').replace(',', '.'));
  return Number.isFinite(n) && n > 0 ? Math.round(n * 100) / 100 : 0;
}

function isDarkThemeActive() {
  return typeof document !== 'undefined' && document.documentElement?.getAttribute('data-theme') === 'dark';
}

function toggleLabelInList(list, label) {
  const clean = String(label || '').trim();
  if (!clean) return normalizeConsumableAssignedStages(list);
  const exists = (list || []).some((x) => String(x || '').trim().toLowerCase() === clean.toLowerCase());
  if (exists) {
    return (list || []).filter((x) => String(x || '').trim().toLowerCase() !== clean.toLowerCase());
  }
  return normalizeConsumableAssignedStages([...(list || []), clean]);
}

function buildScopeOptionsForList(assignableScope, lines = []) {
  const fromLines = (lines || []).flatMap((ln) => resolvedConsumableLineAssignedStages(ln));
  return normalizeConsumableAssignedStages([...(assignableScope?.options || []), ...fromLines]);
}

function renderStageMultiSelectBlock(idPrefix, scopeTitle, options, selectedList) {
  const selectedLower = new Set((selectedList || []).map((s) => String(s || '').trim().toLowerCase()));
  const allOptions = normalizeConsumableAssignedStages([...(options || []), ...(selectedList || [])]);
  return `
    <div class="field" style="margin:0;">
      <label style="font-size:12px;">${esc(scopeTitle)} (selección múltiple opcional)</label>
      <div class="chips-row" data-stage-picker="${esc(idPrefix)}">
        ${allOptions
          .map((opt) => {
            const active = selectedLower.has(opt.toLowerCase());
            return `<button type="button" class="chip ${active ? 'selected' : ''}" data-stage-opt="${esc(opt)}">${active ? '✓ ' : ''}${esc(opt)}</button>`;
          })
          .join('')}
      </div>
    </div>
  `;
}

function wireStageMultiSelectBlock(container, idPrefix, initialSelected, onChange) {
  const picker = container.querySelector(`[data-stage-picker="${idPrefix}"]`);
  if (!picker) return;
  let selected = normalizeConsumableAssignedStages(initialSelected);
  const syncVisuals = () => {
    const selectedLower = new Set(selected.map((s) => s.toLowerCase()));
    picker.querySelectorAll('[data-stage-opt]').forEach((btn) => {
      const opt = btn.dataset.stageOpt || '';
      const active = selectedLower.has(opt.toLowerCase());
      btn.classList.toggle('selected', active);
      btn.textContent = `${active ? '✓ ' : ''}${opt}`;
    });
  };
  picker.addEventListener('click', (ev) => {
    const btn = ev.target.closest('[data-stage-opt]');
    if (!btn) return;
    selected = toggleLabelInList(selected, btn.dataset.stageOpt || '');
    syncVisuals();
    onChange(selected);
  });
}

export function collectAllConsumableLists(state) {
  return Object.values(state.consumableListsByProject || {})
    .flat()
    .filter((l) => l && !l.deleted)
    .sort((a, b) => {
      const ta = Number(b.updatedAt?.toMillis?.() || b.updatedAtMillis || 0);
      const tb = Number(a.updatedAt?.toMillis?.() || a.updatedAtMillis || 0);
      if (ta !== tb) return ta - tb;
      return String(a.name || '').localeCompare(String(b.name || ''));
    });
}

function renderThumbBox(photoUrl, name, fallbackIcon = '🧴', accent = '#0D9488', bg = '#CCFBF1') {
  if (photoUrl) {
    return `<div class="cl-thumb"><img src="${esc(photoUrl)}" alt="${esc(name || 'Consumible')}" loading="lazy" /></div>`;
  }
  return `<div class="cl-thumb is-fallback" style="background:${bg};color:${accent};"><span>${fallbackIcon}</span></div>`;
}

function renderConsumablesOverviewHtml(state, viewableProjects, editableProjects, allLists, isReadOnlyRole) {
  const viewableIds = new Set(viewableProjects.map((p) => p.id));
  const editableIds = new Set(editableProjects.map((p) => p.id));
  const canCreate = !isReadOnlyRole && editableProjects.length > 0;
  const visibleLists = allLists.filter((l) => viewableIds.has(l.projectId));

  if (selectedConsumableProjectFilter && !viewableIds.has(selectedConsumableProjectFilter)) {
    selectedConsumableProjectFilter = '';
  }

  const filteredLists = selectedConsumableProjectFilter
    ? visibleLists.filter((l) => l.projectId === selectedConsumableProjectFilter)
    : visibleLists;

  return `
    <div class="list-stack" id="cl-root" style="padding-bottom:70px;">
      <div class="row-between" style="gap:8px;">
        <button type="button" class="btn btn-tonal btn-sm" data-cl-action="back-to-inventory">← Inventario</button>
        <div style="min-width:0;flex:1;text-align:center;">
          <div style="font-size:15.5px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
            📋 Listas de consumibles
          </div>
          <div class="muted" style="font-size:11px;">${visibleLists.length} lista${visibleLists.length === 1 ? '' : 's'} · ${viewableProjects.length} proyecto${viewableProjects.length === 1 ? '' : 's'}</div>
        </div>
        <div style="display:flex;gap:6px;flex-shrink:0;">
          <button type="button" class="btn btn-tonal btn-sm" data-cl-action="open-excel-export" title="Exportar Excel" aria-label="Exportar Excel">📊</button>
          ${
            canCreate
              ? `<button type="button" class="btn btn-primary btn-sm" data-cl-action="new-list">+ Nueva</button>`
              : ''
          }
        </div>
      </div>

      ${
        isReadOnlyRole
          ? `<div class="notice-box notice-box-warn">🔒 <strong>Solo lectura (Bodeguero oficial):</strong> puedes consultar las listas y consumos registrados, pero solo el personal asignado al proyecto puede crear listas o registrar consumos.</div>`
          : ''
      }

      ${
        viewableProjects.length > 1
          ? `<div class="chips-scroll">
              <button type="button" class="chip ${!selectedConsumableProjectFilter ? 'selected' : ''}" data-cl-action="filter-project" data-pid="">Todos (${visibleLists.length})</button>
              ${viewableProjects
                .map((p) => {
                  const cnt = visibleLists.filter((l) => l.projectId === p.id).length;
                  const lbl = p.code ? `${p.code} · ${p.name}` : p.name;
                  return `<button type="button" class="chip ${selectedConsumableProjectFilter === p.id ? 'selected' : ''}" data-cl-action="filter-project" data-pid="${esc(p.id)}">${esc(lbl)} (${cnt})</button>`;
                })
                .join('')}
            </div>`
          : viewableProjects.length === 1
          ? `<div class="card-subtle" style="font-size:12px;">
              <strong>Proyecto asignado:</strong> ${esc(viewableProjects[0].code ? `${viewableProjects[0].code} · ${viewableProjects[0].name}` : viewableProjects[0].name)}
            </div>`
          : ''
      }

      ${
        filteredLists.length === 0
          ? `<div class="card" style="text-align:center;padding:28px 16px;">
              <div style="font-size:34px;margin-bottom:6px;">📋</div>
              <div style="font-weight:800;font-size:15.5px;margin-bottom:4px;">Sin listas de consumibles</div>
              <div class="muted" style="margin-bottom:14px;">${canCreate ? 'Crea listas para revisar totales consumidos en Modo Lista o anotar consumos rápidos en Modo Agregar.' : 'Todavía no hay listas registradas en los proyectos visibles.'}</div>
              ${canCreate ? `<button type="button" class="btn btn-primary" data-cl-action="new-list">+ Crear primera lista</button>` : ''}
            </div>`
          : filteredLists
              .map((list) => {
                const proj = viewableProjects.find((p) => p.id === list.projectId);
                const canEditList = !isReadOnlyRole && editableIds.has(list.projectId);
                const projTitle = proj
                  ? proj.code
                    ? `${proj.code} · ${proj.name}`
                    : proj.name
                  : list.projectCode
                  ? `${list.projectCode} · ${list.projectName}`
                  : list.projectName || 'Proyecto';
                const lines = Array.isArray(list.items) ? list.items : [];
                const totalLogsCount = lines.reduce(
                  (acc, ln) => acc + (Array.isArray(ln.logs) ? ln.logs.length : 0),
                  0
                );
                return `
                  <article class="card cl-list-card" data-cl-action="open-list" data-pid="${esc(list.projectId)}" data-lid="${esc(list.id)}">
                    <div class="row-between" style="align-items:flex-start;gap:8px;">
                      <div style="min-width:0;flex:1;">
                        <div style="font-size:15.5px;font-weight:800;line-height:1.25;">${esc(list.name)}</div>
                        <div class="muted" style="font-size:12px;margin-top:2px;">🏗️ ${esc(projTitle)}</div>
                      </div>
                      ${
                        canEditList
                          ? `<div style="display:flex;gap:6px;flex-shrink:0;">
                              <button type="button" class="btn btn-tonal btn-sm" data-cl-action="edit-list" data-pid="${esc(list.projectId)}" data-lid="${esc(list.id)}" aria-label="Editar lista">✏️</button>
                              <button type="button" class="btn btn-secondary btn-sm" data-cl-action="delete-list" data-pid="${esc(list.projectId)}" data-lid="${esc(list.id)}" aria-label="Eliminar lista">🗑️</button>
                            </div>`
                          : ''
                      }
                    </div>
                    <div class="chips-row" style="margin-top:8px;">
                      <span class="badge ${list.draft ? 'badge-standby' : 'badge-approved'}">${list.draft ? '📋 Control en terreno' : '📦 Descuenta stock'}</span>
                      ${
                        list.turbineNumber
                          ? `<span class="badge badge-approved">🌀 Turbina ${esc(list.turbineNumber)}</span>`
                          : ''
                      }
                      <span class="badge">${lines.length} consumible${lines.length === 1 ? '' : 's'}</span>
                      <span class="badge">${totalLogsCount} registro${totalLogsCount === 1 ? '' : 's'}</span>
                    </div>
                  </article>
                `;
              })
              .join('')
      }
    </div>
  `;
}

function renderConsumablesDetailHtml(state, list, viewableProjects, editableProjects, isReadOnlyRole) {
  const editableIds = new Set(editableProjects.map((p) => p.id));
  const canEditList = !isReadOnlyRole && editableIds.has(list.projectId);
  const dark = isDarkThemeActive();
  const invItems = state.inventoryItems || [];
  const invById = new Map(invItems.map((it) => [it.id, it]));
  const projInvItems = state.projectInventoryByProject?.[list.projectId] || [];
  const projInvById = new Map(projInvItems.map((it) => [it.inventoryItemId || it.id, it]));
  const proj = viewableProjects.find((p) => p.id === list.projectId) || null;
  const projectTasks = state.tasksByProject?.[list.projectId] || [];
  const assignableScope = resolveConsumableAssignableScope(proj, projectTasks);

  const projTitle = proj
    ? proj.code
      ? `${proj.code} · ${proj.name}`
      : proj.name
    : list.projectCode
    ? `${list.projectCode} · ${list.projectName}`
    : list.projectName || 'Proyecto';

  const lines = normalizeConsumableLineSequence(Array.isArray(list.items) ? list.items : []);
  const allScopeOptions = buildScopeOptionsForList(assignableScope, lines);
  const totalLogsCount = lines.reduce((acc, ln) => acc + (Array.isArray(ln.logs) ? ln.logs.length : 0), 0);

  // Totals consumed by unit across all lines so far
  const totalsByUnitMap = new Map();
  let linesWithUsageCount = 0;
  for (const ln of lines) {
    const lnTotal = Math.round(
      (ln.logs || []).reduce((s, l) => s + Math.max(0, Number(l?.quantity) || 0), 0) * 100
    ) / 100;
    if (lnTotal > 0) {
      linesWithUsageCount += 1;
      const uShort = inventoryUnitMeta(ln.unit).shortLabel;
      totalsByUnitMap.set(uShort, Math.round(((totalsByUnitMap.get(uShort) || 0) + lnTotal) * 100) / 100);
    }
  }
  const totalsEntries = Array.from(totalsByUnitMap.entries());

  const sessionMap = getSessionDraftMap(list.id, dailyDateKey);
  const quickDraft = getQuickAddDraft(list.id);
  const positiveDraftCount = lines.reduce((cnt, ln) => {
    const q = parsePositiveDraftQty(getLineDraft(sessionMap, ln.id).quantity);
    return cnt + (q > 0 ? 1 : 0);
  }, 0);

  const renderListModeBody = () => {
    const unassignedCount = lines.filter((ln) => resolvedConsumableLineAssignedStages(ln).length === 0).length;
    if (
      listStageFilter &&
      listStageFilter !== '__NONE__' &&
      !allScopeOptions.some((o) => o.toLowerCase() === listStageFilter.toLowerCase())
    ) {
      listStageFilter = '';
    }

    const filteredLines = lines.filter((ln) => {
      const stages = resolvedConsumableLineAssignedStages(ln);
      if (listStageFilter === '__NONE__') return stages.length === 0;
      if (listStageFilter) {
        return stages.some((s) => s.toLowerCase() === listStageFilter.toLowerCase());
      }
      return true;
    });

    const summaryCardHtml = `
      <div class="card cl-totals-card list-stack" style="gap:8px;padding:12px;">
        <div class="row-between" style="gap:8px;flex-wrap:wrap;">
          <div style="font-size:13.5px;font-weight:800;">📊 Totales consumidos hasta el momento</div>
          <span class="badge">${linesWithUsageCount} de ${lines.length} con consumo</span>
        </div>
        ${
          totalsEntries.length === 0
            ? `<div class="muted" style="font-size:12px;">Sin consumo registrado todavía. Cambia a <strong>Modo Agregar</strong> para anotar consumos.</div>`
            : `<div class="chips-row">
                ${totalsEntries
                  .map(([uLabel, qty]) => `<span class="cl-total-metric">${formatInventoryQty(qty)} ${esc(uLabel)}</span>`)
                  .join('')}
              </div>`
        }
      </div>
    `;

    const filterChipsHtml = `
      <div class="list-stack" style="gap:4px;">
        <div class="muted" style="font-size:11px;font-weight:700;">Filtrar por ${esc(assignableScope.categoryTitle)}:</div>
        <div class="chips-scroll">
          <button type="button" class="chip ${!listStageFilter ? 'selected' : ''}" data-cl-action="filter-list-stage" data-stage="">Todos (${lines.length})</button>
          ${allScopeOptions
            .map((opt) => {
              const cnt = lines.filter((ln) =>
                resolvedConsumableLineAssignedStages(ln).some((s) => s.toLowerCase() === opt.toLowerCase())
              ).length;
              const isSel = listStageFilter && listStageFilter.toLowerCase() === opt.toLowerCase();
              return `<button type="button" class="chip ${isSel ? 'selected' : ''}" data-cl-action="filter-list-stage" data-stage="${esc(opt)}">${esc(opt)}${cnt > 0 ? ` (${cnt})` : ''}</button>`;
            })
            .join('')}
          ${
            unassignedCount > 0
              ? `<button type="button" class="chip ${listStageFilter === '__NONE__' ? 'selected' : ''}" data-cl-action="filter-list-stage" data-stage="__NONE__">Sin asignar (${unassignedCount})</button>`
              : ''
          }
        </div>
      </div>
    `;

    if (lines.length === 0) {
      return `
        ${summaryCardHtml}
        ${
          !canEditList
            ? `<div class="notice-box notice-box-warn">🔒 ${isReadOnlyRole ? 'Vista solo lectura (Bodeguero oficial).' : 'Solo lectura para esta lista.'}</div>`
            : ''
        }
        <div class="card" style="text-align:center;padding:28px 16px;">
          <div style="font-size:32px;margin-bottom:6px;">🧴</div>
          <div style="font-weight:800;font-size:15.5px;margin-bottom:4px;">Lista sin consumibles todavía</div>
          <div class="muted" style="margin-bottom:14px;">${canEditList ? 'Cambia a Modo Agregar para añadir materiales, cargar plantillas o anotar consumos.' : 'El equipo aún no ha agregado consumibles a esta lista.'}</div>
          ${canEditList ? `<button type="button" class="btn btn-primary btn-sm" data-cl-action="set-detail-tab" data-tab="add">➕ Ir a Modo Agregar</button>` : ''}
        </div>
      `;
    }

    return `
      ${summaryCardHtml}
      ${filterChipsHtml}
      ${
        !canEditList
          ? `<div class="notice-box notice-box-warn">🔒 ${isReadOnlyRole ? 'Vista solo lectura (Bodeguero oficial): solo el personal asignado al proyecto puede registrar consumos o editar esta lista.' : 'Solo los miembros editores asignados a este proyecto pueden modificar esta lista.'}</div>`
          : ''
      }
      ${
        filteredLines.length === 0
          ? `<div class="card" style="text-align:center;padding:24px 16px;">
              <div style="font-weight:800;font-size:14.5px;margin-bottom:4px;">Sin consumibles en este filtro</div>
              <div class="muted">Asigna esta ${esc(assignableScope.itemSingular.toLowerCase())} a un material o selecciona "Todos".</div>
            </div>`
          : filteredLines
              .map((line, idx) => {
                const projInv = projInvById.get(line.inventoryItemId) || null;
                const liveInv = invById.get(line.inventoryItemId) || null;
                const effectiveInv = projInv || liveInv;
                const catMeta = inventoryCategoryMeta(effectiveInv?.category || 'CONSUMIBLES');
                const unitMeta = inventoryUnitMeta(line.unit || effectiveInv?.unit);
                const bg = dark ? catMeta.bgDark : catMeta.bgLight;
                const thumbUrl = String(effectiveInv?.photoUrl || liveInv?.photoUrl || line?.photoUrl || '').trim();
                const stockQty = projInv
                  ? Math.max(0, Number(projInv.quantity) || 0)
                  : liveInv
                  ? Math.max(0, Number(liveInv.quantity) || 0)
                  : null;
                const stockOrigin = projInv ? 'Proyecto' : 'Bodega';
                const groupedDays = groupConsumableLogsByDate(line.logs || []);
                const totalConsumed = Math.round(
                  (line.logs || []).reduce((s, l) => s + (Number(l.quantity) || 0), 0) * 100
                ) / 100;
                const assignedStages = resolvedConsumableLineAssignedStages(line);
                const logsExpanded = expandedLogLineIds.has(line.id);

                return `
                  <article class="card cl-line-card" data-line-id="${esc(line.id)}">
                    <div class="cl-line-head">
                      <span class="cl-seq-badge">#${line.seqOrder || idx + 1}</span>
                      ${renderThumbBox(thumbUrl, line.name, catMeta.icon, catMeta.color, bg)}
                      <div style="min-width:0;flex:1;">
                        <div style="font-size:14.5px;font-weight:800;line-height:1.22;">${esc(line.name)}</div>
                        <div class="muted" style="font-size:11.5px;margin-top:2px;">
                          ${[
                            line.brand || effectiveInv?.brand || '',
                            line.code || effectiveInv?.code ? `Cód. ${line.code || effectiveInv?.code}` : '',
                          ]
                            .filter(Boolean)
                            .map((x) => esc(x))
                            .join(' · ') || esc(catMeta.shortLabel)}
                        </div>
                      </div>
                      <div style="text-align:right;flex-shrink:0;">
                        <div class="badge ${totalConsumed > 0 ? 'badge-approved' : ''}" style="font-size:12.5px;font-weight:800;">
                          ${formatInventoryQty(totalConsumed)} ${esc(unitMeta.shortLabel)}
                        </div>
                        <div class="muted" style="font-size:10px;margin-top:2px;">Total consumido</div>
                      </div>
                    </div>

                    <div class="cl-meta-row">
                      ${
                        canEditList
                          ? `<button type="button" class="chip is-unit-chip" data-cl-action="change-unit" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}">
                              📏 ${esc(unitMeta.label)} ▾
                            </button>`
                          : `<span class="badge">📏 ${esc(unitMeta.label)}</span>`
                      }
                      ${
                        stockQty !== null
                          ? `<span class="badge ${stockQty <= 0 ? 'badge-rejected' : 'badge-approved'}">
                              ${stockOrigin}: ${formatInventoryQty(stockQty)} ${esc(unitMeta.shortLabel)}
                            </span>`
                          : `<span class="badge ${list.draft ? 'badge-standby' : ''}">${list.draft ? 'Terreno (sin vínculo)' : 'Sin vínculo Bodega'}</span>`
                      }
                    </div>

                    <div class="cl-meta-row" style="margin-top:6px;">
                      <span class="muted" style="font-size:11px;font-weight:700;">${esc(assignableScope.categoryTitle)}:</span>
                      ${
                        assignedStages.length === 0
                          ? `<span class="muted" style="font-size:11px;">Sin asignar</span>`
                          : assignedStages.map((st) => `<span class="cl-stage-pill">${esc(st)}</span>`).join('')
                      }
                      ${
                        canEditList
                          ? `<button type="button" class="chip" style="padding:2px 8px;font-size:11px;min-height:28px;" data-cl-action="assign-stages" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}">
                              ${assignedStages.length === 0 ? `+ Asignar ${esc(assignableScope.itemSingular.toLowerCase())}` : '✏️ Editar'}
                            </button>`
                          : ''
                      }
                    </div>

                    ${
                      groupedDays.length > 0
                        ? `<div style="margin-top:8px;">
                            <button type="button" class="chip" style="width:100%;justify-content:space-between;padding:6px 10px;font-size:12px;" data-cl-action="toggle-line-logs" data-line-id="${esc(line.id)}">
                              <span>📅 Detalle por fecha (${groupedDays.length} día${groupedDays.length === 1 ? '' : 's'} · ${(line.logs || []).length} reg.)</span>
                              <span>${logsExpanded ? '▲' : '▼'}</span>
                            </button>
                            ${
                              logsExpanded
                                ? `<div class="cl-days-wrap">
                                    ${groupedDays
                                      .map(
                                        (day) => `
                                        <div class="cl-day-box">
                                          <div class="row-between" style="margin-bottom:4px;">
                                            <span style="font-size:12px;font-weight:800;">📅 ${esc(formatDisplayDate(day.dateKey) || day.displayDate)}</span>
                                            <span class="badge badge-approved">${formatInventoryQty(day.totalQuantity)} ${esc(unitMeta.shortLabel)}</span>
                                          </div>
                                          <div class="cl-log-list">
                                            ${day.entries
                                              .map((entry) => {
                                                const entryUnit = inventoryUnitMeta(entry.unit || unitMeta.id);
                                                const labels = resolvedConsumableEntryAssignedLabels(entry);
                                                return `
                                                  <div class="cl-log-row">
                                                    <div style="min-width:0;flex:1;">
                                                      <span style="font-weight:700;font-size:12.5px;">${formatInventoryQty(entry.quantity)} ${esc(entryUnit.shortLabel)}</span>
                                                      ${labels
                                                        .map((lbl) => `<span class="cl-proc-pill">${esc(lbl)}</span>`)
                                                        .join('')}
                                                      ${
                                                        entry.note
                                                          ? `<div class="muted" style="font-size:11px;">${esc(entry.note)}</div>`
                                                          : ''
                                                      }
                                                      ${
                                                        entry.recordedByName
                                                          ? `<div class="muted" style="font-size:10.5px;">Por ${esc(entry.recordedByName)}</div>`
                                                          : ''
                                                      }
                                                    </div>
                                                    ${
                                                      canEditList
                                                        ? `<button type="button" class="cl-log-del-btn" data-cl-action="delete-log" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}" data-log-id="${esc(entry.id)}" aria-label="Eliminar registro y devolver stock">✕</button>`
                                                        : ''
                                                    }
                                                  </div>
                                                `;
                                              })
                                              .join('')}
                                          </div>
                                        </div>
                                      `
                                      )
                                      .join('')}
                                  </div>`
                                : ''
                            }
                          </div>`
                        : `<div class="muted" style="font-size:11.5px;margin-top:8px;">Sin consumos anotados aún.</div>`
                    }

                    ${
                      canEditList
                        ? `<div class="row-between" style="gap:8px;margin-top:8px;">
                            <button type="button" class="btn btn-primary btn-sm" style="flex:1;" data-cl-action="record-usage" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}">
                              + Registrar consumo${list.draft ? ' (Borrador)' : ''}
                            </button>
                            <button type="button" class="btn btn-secondary btn-sm" data-cl-action="remove-line" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}" aria-label="Quitar ítem de lista">
                              Quitar
                            </button>
                          </div>`
                        : ''
                    }
                  </article>
                `;
              })
              .join('')
      }
    `;
  };

  const renderAddModeBody = () => {
    const qLower = dailySearch.trim().toLowerCase();
    const filteredDailyLines = lines.filter((ln) => {
      if (dailyOnlyWithQty && parsePositiveDraftQty(getLineDraft(sessionMap, ln.id).quantity) <= 0) {
        return false;
      }
      if (!qLower) return true;
      const stagesText = resolvedConsumableLineAssignedStages(ln).join(' ').toLowerCase();
      return (
        String(ln.name || '').toLowerCase().includes(qLower) ||
        String(ln.code || '').toLowerCase().includes(qLower) ||
        String(ln.brand || '').toLowerCase().includes(qLower) ||
        stagesText.includes(qLower)
      );
    });
    const selectedBatchSet = new Set(selectedBatchStages.map((s) => s.toLowerCase()));

    return `
      <div class="card-subtle list-stack" style="gap:8px;padding:10px 12px;">
        <div class="grid-2" style="gap:8px;">
          <div class="field" style="margin:0;">
            <label style="font-size:11px;">Fecha de registro</label>
            <input class="input" id="cl-daily-date" type="date" value="${esc(dailyDateKey)}" />
          </div>
          <div class="field" style="margin:0;">
            <label style="font-size:11px;">Detalle adicional (opcional)</label>
            <input class="input" id="cl-daily-process" maxlength="80" value="${esc(dailyProcessName)}" placeholder="Ej. Refuerzo raíz" />
          </div>
        </div>
        <div style="font-size:11.5px;font-weight:700;color:var(--primary);">
          ${esc(assignableScope.categoryTitle)} para nuevos consumos (puedes marcar varias):
        </div>
        <div class="chips-scroll">
          ${assignableScope.options
            .map((opt) => {
              const active = selectedBatchSet.has(opt.toLowerCase());
              return `<button type="button" class="chip ${active ? 'selected' : ''}" data-cl-action="toggle-batch-stage" data-stage="${esc(opt)}">${active ? '✓ ' : ''}${esc(opt)}</button>`;
            })
            .join('')}
        </div>
        <div class="cl-daily-toolbar">
          ${
            canEditList
              ? `<button type="button" class="btn btn-tonal btn-sm" data-cl-action="add-consumables" data-lid="${esc(list.id)}">+ De Bodega</button>
                 <button type="button" class="btn btn-tonal btn-sm" data-cl-action="add-manual-line" data-lid="${esc(list.id)}">+ Manual</button>
                 <button type="button" class="btn btn-tonal btn-sm" data-cl-action="open-templates" data-lid="${esc(list.id)}">📋 Plantilla / Pegar</button>`
              : ''
          }
          <input class="input" id="cl-daily-search" type="search" style="flex:1;min-width:120px;padding:6px 10px;font-size:12.5px;" value="${esc(dailySearch)}" placeholder="Filtrar material..." />
          <button type="button" class="chip ${dailyOnlyWithQty ? 'selected' : ''}" data-cl-action="toggle-daily-only-qty">Con cant.</button>
        </div>
      </div>

      ${
        filteredDailyLines.length === 0
          ? `<div class="card" style="text-align:center;padding:24px 14px;">
              <div style="font-size:30px;margin-bottom:6px;">📝</div>
              <div style="font-weight:800;font-size:14.5px;margin-bottom:4px;">${lines.length === 0 ? 'Planilla vacía' : 'Sin materiales que coincidan'}</div>
              <div class="muted" style="margin-bottom:12px;">${lines.length === 0 ? 'Carga la plantilla estándar Core-Tec (37 ítems), pega tu lista, agrega de Bodega o usa la barra rápida abajo.' : 'Ajusta la búsqueda o desactiva el filtro "Con cant.".'}</div>
              ${
                lines.length === 0 && canEditList
                  ? `<button type="button" class="btn btn-primary btn-sm" data-cl-action="open-templates" data-lid="${esc(list.id)}">📋 Cargar plantilla / Pegar lista</button>`
                  : ''
              }
            </div>`
          : `<div class="list-stack" style="gap:6px;">
              ${filteredDailyLines
                .map((line, idx) => {
                  const draft = getLineDraft(sessionMap, line.id);
                  const draftQtyNum = parsePositiveDraftQty(draft.quantity);
                  const projInv = projInvById.get(line.inventoryItemId) || null;
                  const liveInv = invById.get(line.inventoryItemId) || null;
                  const effectiveInv = projInv || liveInv;
                  const unitMeta = inventoryUnitMeta(line.unit || effectiveInv?.unit);
                  const stockQty = effectiveInv ? Math.max(0, Number(effectiveInv.quantity) || 0) : null;
                  const todayLogged = Math.round(
                    (line.logs || [])
                      .filter((l) => l.dateKey === dailyDateKey)
                      .reduce((s, l) => s + (Number(l.quantity) || 0), 0) * 100
                  ) / 100;
                  const totalLogged = Math.round(
                    (line.logs || []).reduce((s, l) => s + (Number(l.quantity) || 0), 0) * 100
                  ) / 100;
                  const lineStages = resolvedConsumableLineAssignedStages(line);
                  return `
                    <div class="cl-daily-row ${draftQtyNum > 0 ? 'has-qty' : ''}" data-daily-line-id="${esc(line.id)}">
                      <div class="row-between" style="gap:8px;align-items:center;">
                        <div style="min-width:0;flex:1;">
                          <div style="font-size:13.5px;font-weight:700;line-height:1.2;">
                            <span class="muted" style="font-size:11px;margin-right:4px;">#${line.seqOrder || idx + 1}</span>${esc(line.name)}
                          </div>
                          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;margin-top:4px;">
                            ${
                              canEditList
                                ? `<button type="button" class="chip" style="padding:2px 8px;font-size:11px;" data-cl-action="change-unit" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}">${esc(unitMeta.shortLabel)} ▾</button>`
                                : `<span class="badge">${esc(unitMeta.shortLabel)}</span>`
                            }
                            ${
                              stockQty !== null
                                ? `<span class="muted" style="font-size:11px;">Stock: ${formatInventoryQty(stockQty)}</span>`
                                : `<span class="muted" style="font-size:11px;">Terreno</span>`
                            }
                            ${
                              totalLogged > 0
                                ? `<span class="badge" style="font-size:10.5px;">Acum: ${formatInventoryQty(totalLogged)} ${esc(unitMeta.shortLabel)}</span>`
                                : ''
                            }
                            ${
                              todayLogged > 0
                                ? `<span class="badge badge-approved" style="font-size:10.5px;">Hoy: ${formatInventoryQty(todayLogged)}</span>`
                                : ''
                            }
                            ${
                              canEditList
                                ? `<button type="button" class="chip ${draft.noteExpanded || draft.note ? 'selected' : ''}" style="padding:2px 7px;font-size:11px;" data-cl-action="toggle-daily-note" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}" title="Comentario">📝</button>
                                   <button type="button" class="chip ${lineStages.length > 0 ? 'selected' : ''}" style="padding:2px 7px;font-size:11px;" data-cl-action="assign-stages" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}">🏷️ ${lineStages.length > 0 ? `${lineStages.length} ${esc(assignableScope.itemSingular.toLowerCase())}` : esc(assignableScope.itemSingular)}</button>`
                                : ''
                            }
                          </div>
                          ${
                            lineStages.length > 0
                              ? `<div class="chips-row" style="margin-top:4px;gap:4px;">
                                  ${lineStages.map((st) => `<span class="cl-stage-pill">${esc(st)}</span>`).join('')}
                                </div>`
                              : ''
                          }
                        </div>
                        ${
                          canEditList
                            ? `<div class="cl-qty-stepper">
                                <button type="button" class="inv-step-btn" data-cl-action="daily-step" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}" data-delta="-1" aria-label="Restar 1">−</button>
                                <input class="cl-daily-qty-input" type="number" step="0.01" min="0" max="100000" data-daily-qty-line="${esc(line.id)}" value="${esc(draft.quantity)}" placeholder="0" aria-label="Cantidad ${esc(line.name)}" />
                                <button type="button" class="inv-step-btn" data-cl-action="daily-step" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}" data-delta="1" aria-label="Sumar 1">+</button>
                              </div>`
                            : ''
                        }
                      </div>
                      ${
                        canEditList && (draft.noteExpanded || draft.note)
                          ? `<div style="margin-top:6px;">
                              <input class="input" style="padding:6px 9px;font-size:12px;" maxlength="160" data-cl-daily-note="${esc(line.id)}" value="${esc(draft.note)}" placeholder="Comentario o detalle de consumo..." />
                            </div>`
                          : ''
                      }
                    </div>
                  `;
                })
                .join('')}
            </div>`
      }

      ${
        canEditList
          ? `<div class="cl-quick-add-bar">
              <div class="cl-quick-inputs">
                <input class="input" id="cl-quick-name" style="flex:2;min-width:120px;padding:7px 9px;font-size:12.5px;" maxlength="80" value="${esc(quickDraft.name)}" placeholder="+ Material rápido (ej. Duko)" />
                <select class="select" id="cl-quick-unit" style="width:82px;padding:7px 6px;font-size:12px;">
                  ${INVENTORY_UNITS.map((u) => `<option value="${esc(u.id)}" ${u.id === quickDraft.unit ? 'selected' : ''}>${esc(u.shortLabel)}</option>`).join('')}
                </select>
                <input class="input" id="cl-quick-qty" type="number" step="0.01" min="0" style="width:64px;padding:7px 6px;font-size:12.5px;text-align:center;" value="${esc(quickDraft.qty)}" placeholder="Cant." />
                <button type="button" class="btn btn-tonal btn-sm" id="cl-quick-add-btn" data-cl-action="quick-add-line" data-lid="${esc(list.id)}">+</button>
              </div>
              <button type="button" class="btn btn-primary btn-block" id="cl-save-batch-btn" data-cl-action="save-daily-batch" data-lid="${esc(list.id)}" ${positiveDraftCount === 0 ? 'disabled' : ''}>
                Guardar consumos del día (${positiveDraftCount})
              </button>
            </div>`
          : ''
      }
    `;
  };

  return `
    <div class="list-stack" id="cl-root" style="padding-bottom:92px;">
      <div class="row-between" style="gap:8px;">
        <button type="button" class="btn btn-tonal btn-sm" data-cl-action="back-to-lists">← Listas</button>
        <div style="min-width:0;flex:1;text-align:center;">
          <div style="font-size:15.5px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
            ${esc(list.name)}
          </div>
          <div class="muted" style="font-size:11px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
            ${esc(projTitle)}${list.turbineNumber ? ` · Turbina ${esc(list.turbineNumber)}` : ''}
          </div>
        </div>
        <div style="display:flex;gap:6px;flex-shrink:0;">
          <button type="button" class="btn btn-tonal btn-sm" data-cl-action="open-excel-export" data-pid="${esc(list.projectId)}" title="Exportar Excel" aria-label="Exportar Excel">📊</button>
          ${
            canEditList
              ? `<button type="button" class="btn btn-tonal btn-sm" data-cl-action="edit-list" data-pid="${esc(list.projectId)}" data-lid="${esc(list.id)}" aria-label="Editar datos de lista">✏️</button>`
              : ''
          }
        </div>
      </div>

      ${
        list.draft
          ? `<div class="notice-box" style="display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap;">
              <div style="min-width:0;flex:1;font-size:12px;">
                <strong>📋 Control en terreno</strong> · Registra sin descontar stock hasta que cargues Bodega o vincules.
              </div>
              ${
                canEditList
                  ? `<button type="button" class="btn btn-primary btn-sm" data-cl-action="promote-draft" data-lid="${esc(list.id)}">
                      Vincular con stock
                    </button>`
                  : ''
              }
            </div>`
          : ''
      }

      <div class="inv-mode-toggle" role="tablist">
        <button type="button" class="inv-tab-btn ${activeDetailTab === 'list' ? 'active' : ''}" data-cl-action="set-detail-tab" data-tab="list">📋 Modo Lista (${lines.length})</button>
        <button type="button" class="inv-tab-btn ${activeDetailTab === 'add' ? 'active' : ''}" data-cl-action="set-detail-tab" data-tab="add">➕ Modo Agregar (${totalLogsCount})</button>
      </div>

      ${activeDetailTab === 'list' ? renderListModeBody() : renderAddModeBody()}
    </div>
  `;
}

export function renderConsumableListsView(state) {
  const access = resolveInventoryAccessProfile(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const editableProjects = eligibleConsumableProjectsForUser(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const viewableProjects = viewableConsumableProjectsForUser(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const isReadOnlyRole = !!access.isOfficialBodegueroOnly;

  if (!access.canAccessConsumableLists || viewableProjects.length === 0) {
    return `
      <div class="list-stack" id="cl-root" style="padding-bottom:64px;">
        <div class="row-between">
          <button type="button" class="btn btn-tonal btn-sm" data-cl-action="back-to-inventory">← Inventario</button>
          <div style="font-size:15.5px;font-weight:800;">📋 Listas de consumibles</div>
          <span style="width:68px;"></span>
        </div>
        <div class="card" style="text-align:center;padding:28px 16px;">
          <div style="font-size:32px;margin-bottom:6px;">🔒</div>
          <div style="font-weight:800;font-size:15.5px;margin-bottom:4px;">Sin proyectos disponibles</div>
          <div class="muted">Para crear o registrar consumibles necesitas estar asignado a un proyecto activo. El Bodeguero oficial solo tiene acceso de lectura.</div>
        </div>
      </div>
    `;
  }

  const allLists = collectAllConsumableLists(state);
  const selectedList = state.selectedConsumableListId
    ? allLists.find((l) => l.id === state.selectedConsumableListId)
    : null;

  if (selectedList) {
    return renderConsumablesDetailHtml(state, selectedList, viewableProjects, editableProjects, isReadOnlyRole);
  }
  return renderConsumablesOverviewHtml(state, viewableProjects, editableProjects, allLists, isReadOnlyRole);
}

function openAssignStagesModal(list, line, assignableScope) {
  let selected = resolvedConsumableLineAssignedStages(line);
  let allOptions = normalizeConsumableAssignedStages([...(assignableScope?.options || []), ...selected]);

  openModal(
    `Asignar ${assignableScope.categoryTitle}`,
    `<div class="list-stack">
      <div style="font-weight:800;font-size:14px;">${esc(line.name)}</div>
      <div class="muted" style="font-size:12px;">Selecciona una o varias opciones de <strong>${esc(assignableScope.categoryTitle)}</strong>.</div>
      <div class="chips-row" id="cl-assign-chips"></div>
      <div class="row-between" style="gap:6px;">
        <input class="input" id="cl-assign-custom" maxlength="80" style="flex:1;" placeholder="Agregar otra ${esc(assignableScope.itemSingular.toLowerCase())}..." />
        <button type="button" class="btn btn-tonal btn-sm" id="cl-assign-add-btn">+ Añadir</button>
      </div>
      <div class="row-between" style="gap:8px;margin-top:4px;">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="cl-assign-clear">Limpiar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="cl-assign-save">Guardar</button>
      </div>
    </div>`,
    (body, close) => {
      const chipsEl = body.querySelector('#cl-assign-chips');
      const customIn = body.querySelector('#cl-assign-custom');
      const addBtn = body.querySelector('#cl-assign-add-btn');
      const clearBtn = body.querySelector('#cl-assign-clear');
      const saveBtn = body.querySelector('#cl-assign-save');

      const renderChips = () => {
        const selectedLower = new Set(selected.map((s) => s.toLowerCase()));
        chipsEl.innerHTML = allOptions
          .map((opt) => {
            const active = selectedLower.has(opt.toLowerCase());
            return `<button type="button" class="chip ${active ? 'selected' : ''}" data-assign-opt="${esc(opt)}">${active ? '✓ ' : ''}${esc(opt)}</button>`;
          })
          .join('');
      };

      chipsEl.addEventListener('click', (ev) => {
        const btn = ev.target.closest('[data-assign-opt]');
        if (!btn) return;
        selected = toggleLabelInList(selected, btn.dataset.assignOpt || '');
        renderChips();
      });

      addBtn.onclick = () => {
        const val = String(customIn.value || '').trim().slice(0, 80);
        if (!val) return;
        allOptions = normalizeConsumableAssignedStages([...allOptions, val]);
        if (!selected.some((s) => s.toLowerCase() === val.toLowerCase())) {
          selected = normalizeConsumableAssignedStages([...selected, val]);
        }
        customIn.value = '';
        renderChips();
      };

      clearBtn.onclick = () => {
        selected = [];
        renderChips();
      };

      saveBtn.onclick = async () => {
        saveBtn.disabled = true;
        saveBtn.textContent = 'Guardando...';
        try {
          await updateConsumableLineAssignedStages(list, line.id, selected);
          close();
          showToast(`${assignableScope.categoryTitle} actualizadas`);
        } catch (err) {
          showToast(err.message || 'No se pudo guardar');
          saveBtn.disabled = false;
          saveBtn.textContent = 'Guardar';
        }
      };

      renderChips();
    }
  );
}

function openConsumableListModal(eligibleProjects, existingList = null, { setState } = {}) {
  const isEdit = !!existingList?.id;
  const defaultPid =
    existingList?.projectId ||
    (selectedConsumableProjectFilter && eligibleProjects.some((p) => p.id === selectedConsumableProjectFilter)
      ? selectedConsumableProjectFilter
      : eligibleProjects[0]?.id || '');

  openModal(
    isEdit ? 'Editar lista de consumibles' : 'Nueva lista de consumibles',
    `<form id="cl-list-form" class="list-stack">
      <div class="field">
        <label>Nombre de la lista *</label>
        <input class="input" id="cl-list-name" required maxlength="100" value="${esc(existingList?.name || '')}" placeholder="Ej. Consumos Laminación Día 1" />
      </div>
      <div class="field">
        <label>Proyecto asignado *</label>
        ${
          isEdit
            ? `<input class="input" disabled value="${esc(existingList.projectCode ? `${existingList.projectCode} · ${existingList.projectName}` : existingList.projectName)}" />`
            : `<select class="select" id="cl-list-proj" required>
                ${eligibleProjects
                  .map(
                    (p) => `<option value="${esc(p.id)}" ${p.id === defaultPid ? 'selected' : ''}>${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`
                  )
                  .join('')}
              </select>`
        }
      </div>
      <div class="field">
        <label>Número de turbina (Opcional)</label>
        <input class="input" id="cl-list-turbine" maxlength="60" value="${esc(existingList?.turbineNumber || '')}" placeholder="Ej. WTG-08" />
      </div>
      ${
        !isEdit
          ? `<div class="field">
              <label>Modo de control</label>
              <select class="select" id="cl-list-draft">
                <option value="false">Descuenta stock (vinculada a inventario)</option>
                <option value="true">Control en terreno (no descuenta stock hasta vincular)</option>
              </select>
            </div>`
          : ''
      }
      <button type="submit" class="btn btn-primary btn-block" id="cl-list-submit">
        ${isEdit ? 'Guardar cambios' : 'Crear lista'}
      </button>
    </form>`,
    (body, close) => {
      body.querySelector('#cl-list-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#cl-list-submit');
        btn.disabled = true;
        btn.textContent = 'Guardando...';
        try {
          const name = body.querySelector('#cl-list-name').value;
          const turbineNumber = body.querySelector('#cl-list-turbine').value;
          if (isEdit) {
            await updateConsumableListMeta(existingList.projectId, existingList.id, { name, turbineNumber });
            close();
            showToast('Lista actualizada');
          } else {
            const pid = body.querySelector('#cl-list-proj').value;
            const proj = eligibleProjects.find((p) => p.id === pid);
            const draft = body.querySelector('#cl-list-draft')?.value === 'true';
            const newId = await createConsumableList({ project: proj, name, turbineNumber, draft });
            close();
            if (setState && newId) {
              activeDetailTab = 'list';
              listStageFilter = '';
              setState({ selectedConsumableListId: newId });
            }
            showToast(draft ? 'Planilla en terreno creada' : 'Lista creada');
          }
        } catch (err) {
          showToast(err.message || 'No se pudo guardar la lista');
          btn.disabled = false;
          btn.textContent = isEdit ? 'Guardar cambios' : 'Crear lista';
        }
      };
    }
  );
}

function openPickConsumablesModal(list, inventoryItems, projectInventoryItems = [], assignableScope = null) {
  const existingInvIds = new Set((list?.items || []).map((i) => i.inventoryItemId));
  const projInvById = new Map((projectInventoryItems || []).map((it) => [it.inventoryItemId || it.id, it]));
  let search = '';
  let onlyConsumables = true;
  let pickedStages = [];
  const selectedIds = new Set();

  openModal(
    'Elegir consumibles para la lista',
    `<div class="list-stack">
      <div class="field" style="margin-bottom:2px;">
        <input class="input" id="cl-pick-search" type="search" placeholder="Buscar por nombre, marca o código..." />
      </div>
      <div class="chips-row">
        <button type="button" class="chip selected" id="cl-pick-only-cons">🧴 Solo Consumibles</button>
        <button type="button" class="chip" id="cl-pick-all-inv">📦 Todo el inventario</button>
      </div>
      ${
        assignableScope
          ? renderStageMultiSelectBlock('pick-stages', assignableScope.categoryTitle, assignableScope.options, pickedStages)
          : ''
      }
      <div id="cl-pick-list" class="list-stack" style="max-height:280px;overflow-y:auto;"></div>
      <button type="button" class="btn btn-primary btn-block" id="cl-pick-confirm" disabled>Agregar seleccionados (0)</button>
    </div>`,
    (body, close) => {
      const listEl = body.querySelector('#cl-pick-list');
      const searchEl = body.querySelector('#cl-pick-search');
      const btnOnly = body.querySelector('#cl-pick-only-cons');
      const btnAll = body.querySelector('#cl-pick-all-inv');
      const confirmBtn = body.querySelector('#cl-pick-confirm');
      const dark = isDarkThemeActive();

      if (assignableScope) {
        wireStageMultiSelectBlock(body, 'pick-stages', pickedStages, (next) => {
          pickedStages = next;
        });
      }

      const updateConfirmLabel = () => {
        confirmBtn.disabled = selectedIds.size === 0;
        confirmBtn.textContent = `Agregar seleccionados (${selectedIds.size})`;
      };

      const renderItems = () => {
        const q = search.trim().toLowerCase();
        const filtered = (inventoryItems || [])
          .filter((it) => {
            if (onlyConsumables && it.category !== 'CONSUMIBLES') return false;
            if (!q) return true;
            return (
              String(it.name || '').toLowerCase().includes(q) ||
              String(it.brand || '').toLowerCase().includes(q) ||
              String(it.code || '').toLowerCase().includes(q)
            );
          })
          .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));

        if (filtered.length === 0) {
          listEl.innerHTML = `<div class="muted" style="text-align:center;padding:18px 8px;">No hay artículos disponibles con ese filtro.</div>`;
          return;
        }
        listEl.innerHTML = filtered
          .map((it) => {
            const already = existingInvIds.has(it.id);
            const checked = selectedIds.has(it.id);
            const projMatch = projInvById.get(it.id);
            const cat = inventoryCategoryMeta(it.category);
            const bg = dark ? cat.bgDark : cat.bgLight;
            const unitMeta = inventoryUnitMeta(projMatch?.unit || it.unit);
            const qty = Math.max(0, Number(projMatch ? projMatch.quantity : it.quantity) || 0);
            const originLabel = projMatch ? 'Proyecto' : 'Bodega';
            return `
              <button type="button" class="cl-pick-row ${checked ? 'is-selected' : ''} ${already ? 'is-disabled' : ''}" data-pick-id="${esc(it.id)}" ${already ? 'disabled' : ''}>
                <span class="chk-box ${checked || already ? 'checked' : ''}">${already ? '✓' : checked ? '✓' : ''}</span>
                ${renderThumbBox(it.photoUrl || '', it.name, cat.icon, cat.color, bg)}
                <div style="min-width:0;flex:1;text-align:left;">
                  <div style="font-size:13.5px;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(it.name)}</div>
                  <div class="muted" style="font-size:11px;">
                    ${already ? 'Ya agregado a esta lista' : `${originLabel}: ${formatInventoryQty(qty)} ${esc(unitMeta.shortLabel)}${it.brand ? ` · ${esc(it.brand)}` : ''}${it.code ? ` · ${esc(it.code)}` : ''}`}
                  </div>
                </div>
              </button>
            `;
          })
          .join('');
      };

      searchEl.oninput = () => {
        search = searchEl.value;
        renderItems();
      };
      btnOnly.onclick = () => {
        onlyConsumables = true;
        btnOnly.classList.add('selected');
        btnAll.classList.remove('selected');
        renderItems();
      };
      btnAll.onclick = () => {
        onlyConsumables = false;
        btnAll.classList.add('selected');
        btnOnly.classList.remove('selected');
        renderItems();
      };
      listEl.addEventListener('click', (ev) => {
        const row = ev.target.closest('[data-pick-id]');
        if (!row || row.disabled) return;
        const id = row.dataset.pickId;
        if (selectedIds.has(id)) selectedIds.delete(id);
        else selectedIds.add(id);
        updateConfirmLabel();
        renderItems();
      });
      confirmBtn.onclick = async () => {
        confirmBtn.disabled = true;
        confirmBtn.textContent = 'Agregando...';
        try {
          const picked = (inventoryItems || []).filter((it) => selectedIds.has(it.id));
          await addItemsToConsumableList(list, picked, pickedStages);
          close();
          showToast(`Se agregaron ${picked.length} consumible(s)`);
        } catch (err) {
          showToast(err.message || 'No se pudieron agregar');
          updateConfirmLabel();
        }
      };

      renderItems();
    }
  );
}

function openChangeUnitModal(list, line) {
  const currentUnit = inventoryUnitMeta(line.unit).id;
  openModal(
    `Unidad de medida · ${line.name}`,
    `<div class="list-stack">
      <div class="muted" style="font-size:12.5px;">El cambio actualiza tanto esta lista como el artículo en Bodega.</div>
      <div class="chips-row" id="cl-unit-picker">
        ${INVENTORY_UNITS.map(
          (u) => `<button type="button" class="chip ${u.id === currentUnit ? 'selected' : ''}" data-unit-id="${esc(u.id)}">${esc(u.label)}</button>`
        ).join('')}
      </div>
    </div>`,
    (body, close) => {
      body.querySelector('#cl-unit-picker').addEventListener('click', async (ev) => {
        const chip = ev.target.closest('[data-unit-id]');
        if (!chip) return;
        const nextUnit = chip.dataset.unitId;
        try {
          await changeConsumableLineUnit(list, line.id, nextUnit);
          close();
          showToast(`Unidad actualizada a ${inventoryUnitMeta(nextUnit).label}`);
        } catch (err) {
          showToast(err.message || 'No se pudo cambiar la unidad');
        }
      });
    }
  );
}

function openRecordUsageModal(list, line, liveInv, actorName, projInv = null, assignableScope = null) {
  const todayKey = currentTodayDateKey();
  const effectiveInv = projInv || liveInv;
  const stockOrigin = projInv ? 'Proyecto' : 'Bodega';
  const unitMeta = inventoryUnitMeta(line.unit || effectiveInv?.unit);
  const currentStock = effectiveInv ? Math.max(0, Number(effectiveInv.quantity) || 0) : null;
  const dark = isDarkThemeActive();
  const cat = inventoryCategoryMeta(effectiveInv?.category || 'CONSUMIBLES');
  const bg = dark ? cat.bgDark : cat.bgLight;
  const thumbUrl = String(effectiveInv?.photoUrl || liveInv?.photoUrl || line.photoUrl || '').trim();
  let chosenStages = resolvedConsumableLineAssignedStages(line);

  openModal(
    'Registrar consumo',
    `<form id="cl-usage-form" class="list-stack">
      <div class="card-subtle cl-line-head">
        ${renderThumbBox(thumbUrl, line.name, cat.icon, cat.color, bg)}
        <div style="min-width:0;flex:1;">
          <div style="font-size:14px;font-weight:800;">${esc(line.name)}</div>
          <div class="muted" style="font-size:12px;">
            ${currentStock !== null ? `Disponible en ${stockOrigin}: ${formatInventoryQty(currentStock)} ${esc(unitMeta.shortLabel)}` : 'Sin stock vinculado en Proyecto ni Bodega'}
          </div>
        </div>
      </div>

      <div class="grid-2">
        <div class="field">
          <label>Fecha *</label>
          <input class="input" id="cl-use-date" type="date" required value="${esc(todayKey)}" />
        </div>
        <div class="field">
          <label>Cantidad *</label>
          <input class="input" id="cl-use-qty" type="number" step="0.01" min="0.01" max="1000000" required placeholder="Ej. 1.5" />
        </div>
      </div>

      <div class="field">
        <label>Unidad de medida</label>
        <select class="select" id="cl-use-unit">
          ${INVENTORY_UNITS.map(
            (u) => `<option value="${esc(u.id)}" ${u.id === unitMeta.id ? 'selected' : ''}>${esc(u.label)}</option>`
          ).join('')}
        </select>
      </div>

      ${
        assignableScope
          ? renderStageMultiSelectBlock('use-stages', assignableScope.categoryTitle, assignableScope.options, chosenStages)
          : ''
      }

      <div class="field">
        <label>Detalle / Proceso adicional (opcional)</label>
        <input class="input" id="cl-use-process" maxlength="80" placeholder="Ej. Aplicación capa final" />
      </div>

      <div id="cl-stock-preview" class="notice-box notice-box-warn" style="${list.draft ? 'display:block;' : 'display:none;'}">
        ${list.draft ? 'Modo Borrador: este consumo se guardará sin descontar stock hasta pasar la lista a Original.' : ''}
      </div>

      <button type="submit" class="btn btn-primary btn-block" id="cl-use-submit">
        ${list.draft ? 'Guardar en Borrador (sin descontar)' : `Registrar y descontar de ${stockOrigin}`}
      </button>
    </form>`,
    (body, close) => {
      const qtyInput = body.querySelector('#cl-use-qty');
      const unitSelect = body.querySelector('#cl-use-unit');
      const procInput = body.querySelector('#cl-use-process');
      const previewEl = body.querySelector('#cl-stock-preview');

      if (assignableScope) {
        wireStageMultiSelectBlock(body, 'use-stages', chosenStages, (next) => {
          chosenStages = next;
        });
      }

      const updatePreview = () => {
        if (list.draft) {
          previewEl.style.display = 'block';
          previewEl.className = 'notice-box notice-box-warn';
          previewEl.textContent = 'Modo Borrador: este consumo se guardará sin descontar stock hasta pasar la lista a Original.';
          return;
        }
        if (currentStock === null) {
          previewEl.style.display = 'none';
          return;
        }
        const q = Number(qtyInput.value);
        if (!Number.isFinite(q) || q <= 0) {
          previewEl.style.display = 'none';
          return;
        }
        const uShort = inventoryUnitMeta(unitSelect.value).shortLabel;
        const remaining = Math.max(0, Math.round((currentStock - q) * 100) / 100);
        previewEl.style.display = 'block';
        previewEl.className = q > currentStock ? 'notice-box notice-box-error' : 'notice-box notice-box-warn';
        previewEl.textContent =
          q > currentStock
            ? `El consumo (${formatInventoryQty(q)} ${uShort}) supera el stock actual (${formatInventoryQty(currentStock)} ${uShort}); ${stockOrigin} quedará en 0 ${uShort}.`
            : `Stock en ${stockOrigin} pasará de ${formatInventoryQty(currentStock)} ${uShort} a ${formatInventoryQty(remaining)} ${uShort}.`;
      };

      qtyInput.addEventListener('input', updatePreview);
      unitSelect.addEventListener('change', updatePreview);

      body.querySelector('#cl-usage-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#cl-use-submit');
        btn.disabled = true;
        btn.textContent = 'Registrando...';
        try {
          const dateKey = body.querySelector('#cl-use-date').value;
          await recordConsumableUsage({
            list,
            lineItemId: line.id,
            dateKey,
            displayDate: formatDisplayDate(dateKey),
            quantity: Number(qtyInput.value),
            unitId: unitSelect.value,
            processName: procInput.value,
            assignedStages: chosenStages,
            actorName,
            currentInventoryQtyHint: currentStock,
          });
          close();
          showToast(list.draft ? 'Consumo guardado en Borrador (sin descontar)' : 'Consumo registrado y stock actualizado');
        } catch (err) {
          showToast(err.message || 'No se pudo registrar consumo');
          btn.disabled = false;
          btn.textContent = list.draft ? 'Guardar en Borrador (sin descontar)' : `Registrar y descontar de ${stockOrigin}`;
        }
      };
    }
  );
}

function openManualConsumableModal(list, assignableScope = null) {
  let manualStages = [];
  openModal(
    'Agregar ítem manual a la lista',
    `<form id="cl-manual-form" class="list-stack">
      <div class="muted" style="font-size:12.5px;">Úsalo para registrar materiales de terreno. Si la lista pasa a Original, podrás vincularlos con Bodega.</div>
      <div class="field">
        <label>Nombre del material *</label>
        <input class="input" id="cl-man-name" required maxlength="80" placeholder="Ej. SikaForce 800 Red" />
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Marca (opcional)</label>
          <input class="input" id="cl-man-brand" maxlength="60" placeholder="Ej. Sika" />
        </div>
        <div class="field">
          <label>Código / Lote (opcional)</label>
          <input class="input" id="cl-man-code" maxlength="40" placeholder="Ej. 523149" />
        </div>
      </div>
      <div class="field">
        <label>Unidad de medida</label>
        <select class="select" id="cl-man-unit">
          ${INVENTORY_UNITS.map((u) => `<option value="${esc(u.id)}">${esc(u.label)}</option>`).join('')}
        </select>
      </div>
      ${
        assignableScope
          ? renderStageMultiSelectBlock('manual-stages', assignableScope.categoryTitle, assignableScope.options, manualStages)
          : ''
      }
      <button type="submit" class="btn btn-primary btn-block" id="cl-man-submit">Agregar material</button>
    </form>`,
    (body, close) => {
      if (assignableScope) {
        wireStageMultiSelectBlock(body, 'manual-stages', manualStages, (next) => {
          manualStages = next;
        });
      }
      body.querySelector('#cl-manual-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#cl-man-submit');
        btn.disabled = true;
        btn.textContent = 'Agregando...';
        try {
          await addManualItemToConsumableList(list, {
            name: body.querySelector('#cl-man-name').value,
            brand: body.querySelector('#cl-man-brand').value,
            code: body.querySelector('#cl-man-code').value,
            unitId: body.querySelector('#cl-man-unit').value,
            assignedStages: manualStages,
          });
          close();
          showToast('Material agregado a la lista');
        } catch (err) {
          showToast(err.message || 'No se pudo agregar');
          btn.disabled = false;
          btn.textContent = 'Agregar material';
        }
      };
    }
  );
}

function openPromoteDraftModal(list, inventoryItems = [], projectInventoryItems = []) {
  const activeInv = (inventoryItems || [])
    .filter((it) => it && !it.deleted && it.id)
    .slice()
    .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));
  const invById = new Map(activeInv.map((it) => [it.id, it]));
  const lines = Array.isArray(list.items) ? list.items : [];
  const initialMap = {};
  for (const line of lines) {
    initialMap[line.id] = autoMatchConsumableLineToInventory(line, activeInv, projectInventoryItems);
  }

  openModal(
    'Vincular planilla con stock',
    `<div class="list-stack">
      <div class="muted" style="font-size:12.5px;">Asocia cada ítem con su registro en Bodega / Inventario para descontar el consumo acumulado.</div>
      <div class="list-stack" style="max-height:330px;overflow-y:auto;">
        ${lines
          .map((line) => {
            const total = Math.round(
              (line.logs || []).reduce((s, l) => s + Math.max(0, Number(l?.quantity) || 0), 0) * 100
            ) / 100;
            const unitMeta = inventoryUnitMeta(line.unit);
            const preId = initialMap[line.id] || '';
            return `
              <div class="card-subtle" style="padding:10px;">
                <div style="font-weight:700;font-size:13.5px;">${esc(line.name)}</div>
                <div class="muted" style="font-size:11.5px;margin-bottom:6px;">
                  Consumo acumulado: <strong>${formatInventoryQty(total)} ${esc(unitMeta.shortLabel)}</strong>
                  ${line.brand ? ` · ${esc(line.brand)}` : ''}${line.code ? ` · Cód. ${esc(line.code)}` : ''}
                </div>
                <select class="select" data-promote-select="${esc(line.id)}">
                  <option value="">— Sin vínculo en Bodega (no descuenta stock) —</option>
                  ${activeInv
                    .map(
                      (it) => `<option value="${esc(it.id)}" ${it.id === preId ? 'selected' : ''}>${esc(it.name)}${it.brand ? ` · ${esc(it.brand)}` : ''}${it.code ? ` (${esc(it.code)})` : ''} · Stock: ${formatInventoryQty(it.quantity)}</option>`
                    )
                    .join('')}
                </select>
              </div>
            `;
          })
          .join('')}
      </div>
      <div class="row-between" style="gap:8px;">
        <button type="button" class="btn btn-secondary" style="flex:1;" id="cl-prom-cancel">Cancelar</button>
        <button type="button" class="btn btn-primary" style="flex:1;" id="cl-prom-confirm">Confirmar y descontar</button>
      </div>
    </div>`,
    (body, close) => {
      body.querySelector('#cl-prom-cancel').onclick = close;
      const btn = body.querySelector('#cl-prom-confirm');
      btn.onclick = async () => {
        btn.disabled = true;
        btn.textContent = 'Procesando...';
        const resolvedLinksByLineId = {};
        body.querySelectorAll('[data-promote-select]').forEach((sel) => {
          resolvedLinksByLineId[sel.dataset.promoteSelect] = sel.value || '';
        });
        try {
          const summary = await promoteConsumableListToOriginal({
            list,
            resolvedLinksByLineId,
            inventoryById: invById,
          });
          close();
          showToast(
            `Planilla vinculada · ${summary.deductedLinesCount} descontado(s)` +
              (summary.unlinkedLinesCount > 0 ? ` · ${summary.unlinkedLinesCount} sin vínculo` : '')
          );
        } catch (err) {
          showToast(err.message || 'No se pudo vincular la planilla');
          btn.disabled = false;
          btn.textContent = 'Confirmar y descontar';
        }
      };
    }
  );
}

function openTemplatesAndPasteModal(list, cloudTemplates = [], inventoryItems = [], assignableScope = null) {
  const builtin = BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE;
  const userTemplates = Array.isArray(cloudTemplates) ? cloudTemplates : [];
  let tplStages = [];

  openModal(
    'Plantillas y carga rápida',
    `<div class="list-stack">
      ${
        assignableScope
          ? renderStageMultiSelectBlock('tpl-stages', `Pre-asignar ${assignableScope.categoryTitle}`, assignableScope.options, tplStages)
          : ''
      }
      <div class="card-subtle" style="padding:10px 12px;">
        <div class="row-between" style="gap:8px;">
          <div style="min-width:0;flex:1;">
            <div style="font-weight:800;font-size:13.5px;">📋 ${esc(builtin.name)}</div>
            <div class="muted" style="font-size:11.5px;">${esc(builtin.description)}</div>
          </div>
          <button type="button" class="btn btn-primary btn-sm" id="tpl-load-builtin">Cargar (${builtin.items.length})</button>
        </div>
      </div>

      ${
        userTemplates.length > 0
          ? `<div class="list-stack" style="gap:6px;">
              <div style="font-size:12px;font-weight:800;">Mis plantillas guardadas (${userTemplates.length})</div>
              ${userTemplates
                .map(
                  (t) => `<div class="card-subtle row-between" style="gap:8px;padding:8px 10px;">
                    <div style="min-width:0;flex:1;">
                      <div style="font-weight:700;font-size:13px;">${esc(t.name)}</div>
                      <div class="muted" style="font-size:11px;">${(t.items || []).length} materiales${t.categoryLabel ? ` · ${esc(t.categoryLabel)}` : ''}</div>
                    </div>
                    <div style="display:flex;gap:6px;">
                      <button type="button" class="btn btn-tonal btn-sm" data-tpl-load="${esc(t.id)}">Cargar</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-tpl-del="${esc(t.id)}" aria-label="Eliminar plantilla">🗑️</button>
                    </div>
                  </div>`
                )
                .join('')}
            </div>`
          : ''
      }

      <div class="field">
        <label>Pegar listado rápido (uno por línea, opcional "| unidad")</label>
        <textarea class="input" id="tpl-paste-area" rows="4" placeholder="Peel ply 450mm | MTS&#10;Duko | C/U&#10;Guante Multiflex | PAR"></textarea>
        <div class="muted" id="tpl-paste-preview" style="font-size:11px;margin-top:4px;">0 materiales detectados</div>
      </div>
      <label style="display:flex;align-items:center;gap:8px;font-size:12.5px;cursor:pointer;">
        <input type="checkbox" id="tpl-save-check" />
        <span>Guardar listado pegado como plantilla reutilizable</span>
      </label>
      <div class="field" id="tpl-save-name-wrap" style="display:none;">
        <input class="input" id="tpl-save-name" maxlength="100" placeholder="Nombre de la nueva plantilla..." />
      </div>
      <button type="button" class="btn btn-primary btn-block" id="tpl-paste-submit" disabled>Agregar a la planilla</button>

      ${
        (list?.items || []).length > 0
          ? `<div class="card-subtle list-stack" style="gap:6px;padding:10px;">
              <div style="font-size:12px;font-weight:800;">Guardar materiales actuales de esta lista como plantilla</div>
              <div class="row-between" style="gap:6px;">
                <input class="input" id="tpl-cur-name" style="flex:1;padding:6px 9px;font-size:12.5px;" maxlength="100" placeholder="Nombre plantilla..." value="${esc(list.name || '')}" />
                <button type="button" class="btn btn-tonal btn-sm" id="tpl-save-current">Guardar</button>
              </div>
            </div>`
          : ''
      }
    </div>`,
    (body, close) => {
      const pasteArea = body.querySelector('#tpl-paste-area');
      const previewEl = body.querySelector('#tpl-paste-preview');
      const saveChk = body.querySelector('#tpl-save-check');
      const saveWrap = body.querySelector('#tpl-save-name-wrap');
      const saveNameIn = body.querySelector('#tpl-save-name');
      const pasteSubmitBtn = body.querySelector('#tpl-paste-submit');

      if (assignableScope) {
        wireStageMultiSelectBlock(body, 'tpl-stages', tplStages, (next) => {
          tplStages = next;
        });
      }

      body.querySelector('#tpl-load-builtin')?.addEventListener('click', async (ev) => {
        const b = ev.currentTarget;
        b.disabled = true;
        b.textContent = 'Cargando...';
        try {
          const added = await bulkAddConsumableLines(list, builtin.items, inventoryItems, tplStages);
          close();
          showToast(added > 0 ? `Se agregaron ${added} material(es) de la plantilla` : 'Todos los materiales ya estaban en la planilla');
        } catch (err) {
          showToast(err?.message || 'No se pudo cargar la plantilla');
          b.disabled = false;
          b.textContent = `Cargar (${builtin.items.length})`;
        }
      });

      body.querySelectorAll('[data-tpl-load]').forEach((btn) => {
        btn.addEventListener('click', async () => {
          const tpl = userTemplates.find((t) => t.id === btn.dataset.tplLoad);
          if (!tpl) return;
          btn.disabled = true;
          try {
            const added = await bulkAddConsumableLines(list, tpl.items || [], inventoryItems, tplStages);
            close();
            showToast(added > 0 ? `Se agregaron ${added} material(es)` : 'Todos los materiales ya estaban cargados');
          } catch (err) {
            showToast(err?.message || 'Error cargando plantilla');
            btn.disabled = false;
          }
        });
      });

      body.querySelectorAll('[data-tpl-del]').forEach((btn) => {
        btn.addEventListener('click', async () => {
          const tid = btn.dataset.tplDel;
          try {
            await deleteConsumableTemplate(tid);
            btn.closest('.card-subtle')?.remove();
            showToast('Plantilla eliminada');
          } catch (err) {
            showToast(err?.message || 'No se pudo eliminar');
          }
        });
      });

      saveChk?.addEventListener('change', () => {
        saveWrap.style.display = saveChk.checked ? '' : 'none';
      });

      pasteArea?.addEventListener('input', () => {
        const parsed = parseQuickConsumableTextLines(pasteArea.value);
        previewEl.textContent = `${parsed.length} material${parsed.length === 1 ? '' : 'es'} detectado${parsed.length === 1 ? '' : 's'}`;
        pasteSubmitBtn.disabled = parsed.length === 0;
      });

      pasteSubmitBtn?.addEventListener('click', async () => {
        const parsed = parseQuickConsumableTextLines(pasteArea.value);
        if (parsed.length === 0) return;
        pasteSubmitBtn.disabled = true;
        pasteSubmitBtn.textContent = 'Agregando...';
        try {
          const added = await bulkAddConsumableLines(list, parsed, inventoryItems, tplStages);
          if (saveChk?.checked) {
            const tName = String(saveNameIn?.value || '').trim() || `Plantilla ${list.name || 'terreno'}`;
            await saveConsumableTemplate({ name: tName, items: parsed });
          }
          close();
          showToast(`Se agregaron ${added} material(es) a la planilla`);
        } catch (err) {
          showToast(err?.message || 'No se pudo agregar listado');
          pasteSubmitBtn.disabled = false;
          pasteSubmitBtn.textContent = 'Agregar a la planilla';
        }
      });

      body.querySelector('#tpl-save-current')?.addEventListener('click', async (ev) => {
        const b = ev.currentTarget;
        const tName = String(body.querySelector('#tpl-cur-name')?.value || '').trim();
        if (!tName) {
          showToast('Ingresa un nombre para la plantilla');
          return;
        }
        b.disabled = true;
        try {
          await saveConsumableTemplate({ name: tName, items: list.items || [] });
          showToast('Plantilla guardada en la nube');
          b.disabled = false;
        } catch (err) {
          showToast(err?.message || 'No se pudo guardar plantilla');
          b.disabled = false;
        }
      });
    }
  );
}

export function bindConsumableListsEvents(root, getState, { setState }) {
  const clRoot = root.querySelector('#cl-root');
  if (!clRoot) return;

  const updateBatchButtonDom = (listId) => {
    const saveBtn = clRoot.querySelector('#cl-save-batch-btn');
    if (!saveBtn || !listId) return;
    const sessionMap = getSessionDraftMap(listId, dailyDateKey);
    let cnt = 0;
    for (const v of sessionMap.values()) {
      if (parsePositiveDraftQty(v.quantity) > 0) cnt++;
    }
    saveBtn.disabled = cnt === 0;
    saveBtn.textContent = `Guardar consumos del día (${cnt})`;
  };

  clRoot.addEventListener('input', (e) => {
    const t = e.target;
    const state = getState();
    const listId = state.selectedConsumableListId || '';
    if (t.id === 'cl-daily-process') {
      dailyProcessName = t.value;
    } else if (t.id === 'cl-daily-search') {
      dailySearch = t.value;
      setState({});
    } else if (t.dataset?.dailyQtyLine && listId) {
      const lineId = t.dataset.dailyQtyLine;
      const sessionMap = getSessionDraftMap(listId, dailyDateKey);
      const prev = getLineDraft(sessionMap, lineId);
      sessionMap.set(lineId, { ...prev, quantity: t.value });
      const rowEl = t.closest('.cl-daily-row');
      if (rowEl) rowEl.classList.toggle('has-qty', parsePositiveDraftQty(t.value) > 0);
      updateBatchButtonDom(listId);
    } else if (t.dataset?.clDailyNote && listId) {
      const lineId = t.dataset.clDailyNote;
      const sessionMap = getSessionDraftMap(listId, dailyDateKey);
      const prev = getLineDraft(sessionMap, lineId);
      sessionMap.set(lineId, { ...prev, note: t.value });
    } else if (t.id === 'cl-quick-name' && listId) {
      getQuickAddDraft(listId).name = t.value;
    } else if (t.id === 'cl-quick-qty' && listId) {
      getQuickAddDraft(listId).qty = t.value;
    }
  });

  clRoot.addEventListener('change', (e) => {
    const t = e.target;
    const state = getState();
    const listId = state.selectedConsumableListId || '';
    if (t.id === 'cl-daily-date') {
      dailyDateKey = t.value || currentTodayDateKey();
      setState({});
    } else if (t.id === 'cl-quick-unit' && listId) {
      getQuickAddDraft(listId).unit = t.value || 'Unid';
    }
  });

  clRoot.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-cl-action]');
    if (!btn) return;
    const act = btn.dataset.clAction;
    const state = getState();
    const access = resolveInventoryAccessProfile(
      state.projects,
      state.capabilities,
      state.userEmail,
      state.userUid
    );
    const isReadOnlyRole = !!access.isOfficialBodegueroOnly;
    const eligibleProjects = eligibleConsumableProjectsForUser(
      state.projects,
      state.capabilities,
      state.userEmail,
      state.userUid
    );
    const viewableProjects = viewableConsumableProjectsForUser(
      state.projects,
      state.capabilities,
      state.userEmail,
      state.userUid
    );
    const editableIds = new Set(eligibleProjects.map((p) => p.id));
    const requireCanEditList = (list) => {
      if (isReadOnlyRole || !list?.projectId || !editableIds.has(list.projectId)) {
        showToast(
          isReadOnlyRole
            ? 'El Bodeguero oficial solo puede visualizar las listas de consumibles.'
            : 'Solo puedes modificar listas de proyectos en los que estás asignado.'
        );
        return false;
      }
      return true;
    };
    const scopeForList = (list) => {
      const p = viewableProjects.find((pr) => pr.id === list?.projectId) || null;
      const tasks = state.tasksByProject?.[list?.projectId] || [];
      return resolveConsumableAssignableScope(p, tasks);
    };
    const allLists = collectAllConsumableLists(state);
    const invById = new Map((state.inventoryItems || []).map((it) => [it.id, it]));

    if (act === 'back-to-inventory') {
      setState({ showConsumableListsView: false, selectedConsumableListId: '' });
    } else if (act === 'back-to-lists') {
      setState({ selectedConsumableListId: '' });
    } else if (act === 'filter-project') {
      selectedConsumableProjectFilter = btn.dataset.pid || '';
      setState({});
    } else if (act === 'open-excel-export') {
      openInventoryExcelExportModal(state, btn.dataset.pid || selectedConsumableProjectFilter || '');
    } else if (act === 'set-detail-tab') {
      activeDetailTab = btn.dataset.tab === 'add' ? 'add' : 'list';
      setState({});
    } else if (act === 'filter-list-stage') {
      listStageFilter = btn.dataset.stage ?? '';
      setState({});
    } else if (act === 'toggle-line-logs') {
      const lineId = btn.dataset.lineId;
      if (!lineId) return;
      if (expandedLogLineIds.has(lineId)) expandedLogLineIds.delete(lineId);
      else expandedLogLineIds.add(lineId);
      setState({});
    } else if (act === 'toggle-batch-stage') {
      const st = btn.dataset.stage || '';
      selectedBatchStages = toggleLabelInList(selectedBatchStages, st);
      setState({});
    } else if (act === 'toggle-daily-only-qty') {
      dailyOnlyWithQty = !dailyOnlyWithQty;
      setState({});
    } else if (act === 'toggle-daily-note') {
      const lid = btn.dataset.lid;
      const lineId = btn.dataset.lineId;
      if (!lid || !lineId) return;
      const sessionMap = getSessionDraftMap(lid, dailyDateKey);
      const prev = getLineDraft(sessionMap, lineId);
      sessionMap.set(lineId, { ...prev, noteExpanded: !prev.noteExpanded });
      setState({});
    } else if (act === 'daily-step') {
      const lid = btn.dataset.lid;
      const lineId = btn.dataset.lineId;
      const delta = Number(btn.dataset.delta || 0);
      if (!lid || !lineId || !delta) return;
      const sessionMap = getSessionDraftMap(lid, dailyDateKey);
      const prev = getLineDraft(sessionMap, lineId);
      const cur = parsePositiveDraftQty(prev.quantity);
      const next = Math.max(0, Math.round((cur + delta) * 100) / 100);
      sessionMap.set(lineId, { ...prev, quantity: next > 0 ? String(next) : '' });
      setState({});
    } else if (act === 'assign-stages') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      const line = target?.items?.find((i) => i.id === btn.dataset.lineId);
      if (target && line && requireCanEditList(target)) {
        openAssignStagesModal(target, line, scopeForList(target));
      }
    } else if (act === 'quick-add-line') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (!target || !requireCanEditList(target)) return;
      const qDraft = getQuickAddDraft(target.id);
      if (!String(qDraft.name || '').trim()) {
        showToast('Escribe el nombre del material rápido');
        return;
      }
      const qVal = parsePositiveDraftQty(qDraft.qty);
      btn.disabled = true;
      try {
        await quickAddConsumableLineAndMaybeRecord({
          list: target,
          name: qDraft.name,
          unit: qDraft.unit || 'Unid',
          initialQuantity: qVal,
          dateKey: dailyDateKey,
          displayDate: formatDisplayDate(dailyDateKey),
          processName: dailyProcessName,
          assignedStages: selectedBatchStages,
          actorName: state.userDisplayName || state.userEmail,
        });
        quickAddByListId.set(target.id, { name: '', unit: qDraft.unit || 'Unid', qty: '' });
        showToast(qVal > 0 ? 'Material agregado y consumo anotado' : 'Material agregado a la planilla');
      } catch (err) {
        showToast(err?.message || 'No se pudo agregar material rápido');
      } finally {
        btn.disabled = false;
      }
    } else if (act === 'save-daily-batch') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (!target || !requireCanEditList(target)) return;
      const sessionMap = getSessionDraftMap(target.id, dailyDateKey);
      const draftInputs = [];
      for (const line of target.items || []) {
        const d = getLineDraft(sessionMap, line.id);
        const q = parsePositiveDraftQty(d.quantity);
        if (q > 0) {
          draftInputs.push({
            lineItemId: line.id,
            quantity: q,
            processName: dailyProcessName,
            assignedStages: selectedBatchStages,
            note: d.note || '',
          });
        }
      }
      if (draftInputs.length === 0) {
        showToast('Ingresa al menos una cantidad mayor a cero');
        return;
      }
      btn.disabled = true;
      btn.textContent = 'Guardando...';
      try {
        const saved = await recordConsumableUsageBatch({
          list: target,
          dateKey: dailyDateKey,
          displayDate: formatDisplayDate(dailyDateKey),
          defaultProcessName: dailyProcessName,
          defaultAssignedStages: selectedBatchStages,
          draftInputs,
          actorName: state.userDisplayName || state.userEmail,
        });
        dailyDraftsBySessionKey.delete(`${target.id}_${dailyDateKey}`);
        showToast(`Se guardaron ${saved} consumo(s) del día`);
      } catch (err) {
        showToast(err?.message || 'No se pudieron guardar los consumos');
        btn.disabled = false;
        updateBatchButtonDom(target.id);
      }
    } else if (act === 'open-templates') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (target && requireCanEditList(target)) {
        openTemplatesAndPasteModal(
          target,
          state.consumableTemplates || [],
          state.inventoryItems || [],
          scopeForList(target)
        );
      }
    } else if (act === 'new-list') {
      if (isReadOnlyRole || eligibleProjects.length === 0) {
        showToast(
          isReadOnlyRole
            ? 'El Bodeguero oficial solo tiene acceso de lectura en listas de consumibles.'
            : 'Necesitas estar asignado a un proyecto activo para crear una lista.'
        );
        return;
      }
      openConsumableListModal(eligibleProjects, null, { setState });
    } else if (act === 'edit-list') {
      e.stopPropagation();
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (target && requireCanEditList(target)) {
        openConsumableListModal(eligibleProjects, target, { setState });
      }
    } else if (act === 'open-list') {
      if (e.target.closest('button')) return;
      activeDetailTab = 'list';
      listStageFilter = '';
      selectedBatchStages = [];
      setState({ selectedConsumableListId: btn.dataset.lid || '' });
    } else if (act === 'delete-list') {
      e.stopPropagation();
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (!target || !requireCanEditList(target)) return;
      openModal(
        'Eliminar lista',
        `<div class="list-stack">
          <p style="margin:0;">¿Eliminar la lista <strong>${esc(target.name)}</strong>?</p>
          <div class="row-between" style="gap:10px;">
            <button type="button" class="btn btn-secondary" style="flex:1;" id="cl-del-cancel">Cancelar</button>
            <button type="button" class="btn btn-danger" style="flex:1;" id="cl-del-confirm">Eliminar</button>
          </div>
        </div>`,
        (body, close) => {
          body.querySelector('#cl-del-cancel').onclick = close;
          body.querySelector('#cl-del-confirm').onclick = async () => {
            try {
              await deleteConsumableList(target.projectId, target.id);
              close();
              if (state.selectedConsumableListId === target.id) {
                setState({ selectedConsumableListId: '' });
              }
              showToast('Lista eliminada');
            } catch (err) {
              showToast(err.message || 'No se pudo eliminar la lista');
            }
          };
        }
      );
    } else if (act === 'add-consumables') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (target && requireCanEditList(target)) {
        openPickConsumablesModal(
          target,
          state.inventoryItems || [],
          state.projectInventoryByProject?.[target.projectId] || [],
          scopeForList(target)
        );
      }
    } else if (act === 'add-manual-line') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (target && requireCanEditList(target)) {
        openManualConsumableModal(target, scopeForList(target));
      }
    } else if (act === 'promote-draft') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (target && target.draft && requireCanEditList(target)) {
        openPromoteDraftModal(
          target,
          state.inventoryItems || [],
          state.projectInventoryByProject?.[target.projectId] || []
        );
      }
    } else if (act === 'change-unit') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      const line = target?.items?.find((i) => i.id === btn.dataset.lineId);
      if (target && line && requireCanEditList(target)) openChangeUnitModal(target, line);
    } else if (act === 'record-usage') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      const line = target?.items?.find((i) => i.id === btn.dataset.lineId);
      if (target && line && requireCanEditList(target)) {
        const liveInv = invById.get(line.inventoryItemId) || null;
        const projInv =
          (state.projectInventoryByProject?.[target.projectId] || []).find(
            (p) => (p.inventoryItemId || p.id) === line.inventoryItemId
          ) || null;
        openRecordUsageModal(target, line, liveInv, state.userDisplayName || state.userEmail, projInv, scopeForList(target));
      }
    } else if (act === 'remove-line') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      const line = target?.items?.find((i) => i.id === btn.dataset.lineId);
      if (!target || !line || !requireCanEditList(target)) return;
      openModal(
        'Quitar de la lista',
        `<div class="list-stack">
          <p style="margin:0;">¿Quitar <strong>${esc(line.name)}</strong> de esta lista?</p>
          <div class="row-between" style="gap:10px;">
            <button type="button" class="btn btn-secondary" style="flex:1;" id="cl-rm-cancel">Cancelar</button>
            <button type="button" class="btn btn-danger" style="flex:1;" id="cl-rm-confirm">Quitar</button>
          </div>
        </div>`,
        (body, close) => {
          body.querySelector('#cl-rm-cancel').onclick = close;
          body.querySelector('#cl-rm-confirm').onclick = async () => {
            try {
              await removeItemFromConsumableList(target, line.id);
              close();
              showToast('Consumible quitado de la lista');
            } catch (err) {
              showToast(err.message || 'No se pudo quitar');
            }
          };
        }
      );
    } else if (act === 'delete-log') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      const line = target?.items?.find((i) => i.id === btn.dataset.lineId);
      const logId = btn.dataset.logId;
      if (!target || !line || !logId || !requireCanEditList(target)) return;
      const shouldRestore = !target.draft && !!line.inventoryItemId;
      openModal(
        'Eliminar registro de consumo',
        `<div class="list-stack">
          <p style="margin:0;">${shouldRestore ? '¿Eliminar este registro de consumo y devolver la cantidad al stock de Bodega?' : '¿Eliminar este registro de consumo de esta planilla?'}</p>
          <div class="row-between" style="gap:10px;">
            <button type="button" class="btn btn-secondary" style="flex:1;" id="cl-dl-cancel">Cancelar</button>
            <button type="button" class="btn btn-danger" style="flex:1;" id="cl-dl-confirm">${shouldRestore ? 'Eliminar y devolver' : 'Eliminar'}</button>
          </div>
        </div>`,
        (body, close) => {
          body.querySelector('#cl-dl-cancel').onclick = close;
          body.querySelector('#cl-dl-confirm').onclick = async () => {
            try {
              await deleteConsumableUsageLog({
                list: target,
                lineItemId: line.id,
                logId,
                restoreInventoryStock: shouldRestore,
              });
              close();
              showToast(shouldRestore ? 'Registro eliminado y stock devuelto' : 'Registro eliminado');
            } catch (err) {
              showToast(err.message || 'No se pudo eliminar registro');
            }
          };
        }
      );
    }
  });
}
