import {
  INVENTORY_UNITS,
  autoMatchConsumableLineToInventory,
  currentTodayDateKey,
  eligibleConsumableProjectsForUser,
  formatDisplayDate,
  formatInventoryQty,
  groupConsumableLogsByDate,
  inventoryCategoryMeta,
  inventoryUnitMeta,
  normalizeConsumableLineSequence,
  resolveInventoryAccessProfile,
  viewableConsumableProjectsForUser,
} from './models.js';
import {
  addItemsToConsumableList,
  addManualItemToConsumableList,
  changeConsumableLineUnit,
  createConsumableList,
  deleteConsumableList,
  deleteConsumableUsageLog,
  promoteConsumableListToOriginal,
  recordConsumableUsage,
  removeItemFromConsumableList,
  updateConsumableListMeta,
} from './repository.js';
import { esc, openModal, showToast } from './ui-helpers.js';

const PROCESS_SUGGESTIONS = [
  'Laminación de Pala',
  'Inspección y lijado',
  'Masilla y perfilado',
  'Pintura / Gelcoat',
  'Limpieza',
];

let selectedConsumableProjectFilter = '';

function isDarkThemeActive() {
  return typeof document !== 'undefined' && document.documentElement?.getAttribute('data-theme') === 'dark';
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

function resolveLineThumb(line, inventoryById) {
  const live = inventoryById.get(line?.inventoryItemId);
  return String(live?.photoUrl || line?.photoUrl || '').trim();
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
        ${
          canCreate
            ? `<button type="button" class="btn btn-primary btn-sm" data-cl-action="new-list">+ Nueva</button>`
            : `<span style="width:68px;"></span>`
        }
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
              <div class="muted" style="margin-bottom:14px;">${canCreate ? 'Crea listas por día o proceso para llevar el control exacto de insumos y descontar automáticamente del inventario de bodega.' : 'Todavía no hay listas registradas en los proyectos visibles.'}</div>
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
                      ${
                        list.draft
                          ? `<span class="badge badge-standby">📝 BORRADOR · Sin descuento</span>`
                          : ''
                      }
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
  const proj = viewableProjects.find((p) => p.id === list.projectId);
  const projTitle = proj
    ? proj.code
      ? `${proj.code} · ${proj.name}`
      : proj.name
    : list.projectCode
    ? `${list.projectCode} · ${list.projectName}`
    : list.projectName || 'Proyecto';

  const lines = normalizeConsumableLineSequence(Array.isArray(list.items) ? list.items : []);

  return `
    <div class="list-stack" id="cl-root" style="padding-bottom:74px;">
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
        ${
          canEditList
            ? `<button type="button" class="btn btn-tonal btn-sm" data-cl-action="edit-list" data-pid="${esc(list.projectId)}" data-lid="${esc(list.id)}" aria-label="Editar datos de lista">✏️</button>`
            : `<span style="width:40px;"></span>`
        }
      </div>

      ${
        list.draft
          ? `<div class="notice-box notice-box-warn">
              <div style="font-weight:800;margin-bottom:4px;">📝 BORRADOR PROVISIONAL · NO DESCUENTA STOCK</div>
              <div style="font-size:12px;margin-bottom:${canEditList ? '10px' : '0'};">Registra tus consumos e ítems manuales aquí. Cuando cargues los ítems en Bodega, presiona "Pasar a Original" para vincularlos y descontar el inventario acumulado.</div>
              ${
                canEditList
                  ? `<button type="button" class="btn btn-primary btn-block" data-cl-action="promote-draft" data-lid="${esc(list.id)}">
                      ✓ Pasar a Original y descontar stock
                    </button>`
                  : ''
              }
            </div>`
          : ''
      }

      ${
        !canEditList
          ? `<div class="notice-box notice-box-warn">🔒 ${isReadOnlyRole ? 'Vista solo lectura (Bodeguero oficial): solo el personal asignado al proyecto puede registrar consumos o editar esta lista.' : 'Solo los miembros editores asignados a este proyecto pueden modificar esta lista.'}</div>`
          : `<div class="list-stack" style="gap:8px;">
              <button type="button" class="btn btn-primary btn-block" data-cl-action="add-consumables" data-lid="${esc(list.id)}">
                + Agregar consumibles desde Bodega
              </button>
              ${
                list.draft
                  ? `<button type="button" class="btn btn-tonal btn-block" data-cl-action="add-manual-line" data-lid="${esc(list.id)}">
                      + Ítem provisional (sin estar en Bodega)
                    </button>`
                  : ''
              }
            </div>`
      }

      ${
        lines.length === 0
          ? `<div class="card" style="text-align:center;padding:28px 16px;">
              <div style="font-size:32px;margin-bottom:6px;">🧴</div>
              <div style="font-weight:800;font-size:15.5px;margin-bottom:4px;">Lista sin consumibles todavía</div>
              <div class="muted">${canEditList ? 'Agrega consumibles de Bodega o ítems provisionales en Borrador para comenzar a registrar consumos.' : 'El equipo del proyecto aún no ha agregado consumibles a esta lista.'}</div>
            </div>`
          : lines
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
                    </div>

                    <div class="cl-meta-row">
                      ${
                        canEditList
                          ? `<button type="button" class="chip is-unit-chip" data-cl-action="change-unit" data-lid="${esc(list.id)}" data-line-id="${esc(line.id)}">
                              📏 Unidad: <strong>${esc(unitMeta.label)}</strong> ▾
                            </button>`
                          : `<span class="badge">📏 Unidad: <strong>${esc(unitMeta.label)}</strong></span>`
                      }
                      ${
                        stockQty !== null
                          ? `<span class="badge ${stockQty <= 0 ? 'badge-rejected' : 'badge-approved'}">
                              ${stockOrigin}: ${formatInventoryQty(stockQty)} ${esc(unitMeta.shortLabel)}
                            </span>`
                          : `<span class="badge ${list.draft ? 'badge-standby' : ''}">${list.draft ? 'Provisional (sin vínculo)' : 'Sin vínculo en Bodega'}</span>`
                      }
                      ${
                        totalConsumed > 0
                          ? `<span class="badge badge-standby">Total: ${formatInventoryQty(totalConsumed)} ${esc(unitMeta.shortLabel)}</span>`
                          : ''
                      }
                    </div>

                    <div class="cl-days-wrap">
                      ${
                        groupedDays.length === 0
                          ? `<div class="muted" style="font-size:12px;">Sin consumo registrado todavía.</div>`
                          : groupedDays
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
                                        return `
                                          <div class="cl-log-row">
                                            <div style="min-width:0;flex:1;">
                                              <span style="font-weight:700;font-size:12.5px;">${formatInventoryQty(entry.quantity)} ${esc(entryUnit.shortLabel)}</span>
                                              ${
                                                entry.processName
                                                  ? `<span class="cl-proc-pill">${esc(entry.processName)}</span>`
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
                              .join('')
                      }
                    </div>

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
              <label>Modo de lista</label>
              <select class="select" id="cl-list-draft">
                <option value="false">Original (descuenta stock al registrar consumo)</option>
                <option value="true">Borrador provisional (no descuenta stock hasta pasarla a Original)</option>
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
              setState({ selectedConsumableListId: newId });
            }
            showToast(draft ? 'Borrador creado (sin descuento de stock)' : 'Lista creada');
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

function openPickConsumablesModal(list, inventoryItems, projectInventoryItems = []) {
  const existingInvIds = new Set((list?.items || []).map((i) => i.inventoryItemId));
  const projInvById = new Map((projectInventoryItems || []).map((it) => [it.inventoryItemId || it.id, it]));
  let search = '';
  let onlyConsumables = true;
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
      <div id="cl-pick-list" class="list-stack" style="max-height:320px;overflow-y:auto;"></div>
      <button type="button" class="btn btn-primary btn-block" id="cl-pick-confirm" disabled>Agregar seleccionados (0)</button>
    </div>`,
    (body, close) => {
      const listEl = body.querySelector('#cl-pick-list');
      const searchEl = body.querySelector('#cl-pick-search');
      const btnOnly = body.querySelector('#cl-pick-only-cons');
      const btnAll = body.querySelector('#cl-pick-all-inv');
      const confirmBtn = body.querySelector('#cl-pick-confirm');
      const dark = isDarkThemeActive();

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
          await addItemsToConsumableList(list, picked);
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

function openRecordUsageModal(list, line, liveInv, actorName, projInv = null) {
  const todayKey = currentTodayDateKey();
  const effectiveInv = projInv || liveInv;
  const stockOrigin = projInv ? 'Proyecto' : 'Bodega';
  const unitMeta = inventoryUnitMeta(line.unit || effectiveInv?.unit);
  const currentStock = effectiveInv ? Math.max(0, Number(effectiveInv.quantity) || 0) : null;
  const dark = isDarkThemeActive();
  const cat = inventoryCategoryMeta(effectiveInv?.category || 'CONSUMIBLES');
  const bg = dark ? cat.bgDark : cat.bgLight;
  const thumbUrl = String(effectiveInv?.photoUrl || liveInv?.photoUrl || line.photoUrl || '').trim();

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

      <div class="field">
        <label>Proceso / Etapa (opcional)</label>
        <input class="input" id="cl-use-process" maxlength="80" placeholder="Ej. Laminación de Pala" />
        <div class="chips-scroll" style="margin-top:6px;">
          ${PROCESS_SUGGESTIONS.map(
            (proc) => `<button type="button" class="chip" data-proc-pick="${esc(proc)}">${esc(proc)}</button>`
          ).join('')}
        </div>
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

      body.querySelectorAll('[data-proc-pick]').forEach((chip) => {
        chip.addEventListener('click', () => {
          procInput.value = chip.dataset.procPick || '';
        });
      });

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

function openManualConsumableModal(list) {
  openModal(
    'Agregar ítem provisional (Borrador)',
    `<form id="cl-manual-form" class="list-stack">
      <div class="muted" style="font-size:12.5px;">Úsalo mientras cargas este material en Bodega. Luego podrás vincularlo automáticamente al pasar a Original.</div>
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
      <button type="submit" class="btn btn-primary btn-block" id="cl-man-submit">Agregar al Borrador</button>
    </form>`,
    (body, close) => {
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
          });
          close();
          showToast('Ítem provisional agregado al Borrador');
        } catch (err) {
          showToast(err.message || 'No se pudo agregar');
          btn.disabled = false;
          btn.textContent = 'Agregar al Borrador';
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
    'Pasar Borrador a Original',
    `<div class="list-stack">
      <div class="muted" style="font-size:12.5px;">Vincula cada ítem con su registro real en Bodega / Inventario. Al confirmar, la lista pasará a Original y descontará el consumo acumulado de cada ítem vinculado.</div>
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
            `Lista pasada a Original · ${summary.deductedLinesCount} descontado(s)` +
              (summary.unlinkedLinesCount > 0 ? ` · ${summary.unlinkedLinesCount} sin vínculo` : '')
          );
        } catch (err) {
          showToast(err.message || 'No se pudo convertir la lista');
          btn.disabled = false;
          btn.textContent = 'Confirmar y descontar';
        }
      };
    }
  );
}

export function bindConsumableListsEvents(root, getState, { setState }) {
  const clRoot = root.querySelector('#cl-root');
  if (!clRoot) return;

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
    const allLists = collectAllConsumableLists(state);
    const invById = new Map((state.inventoryItems || []).map((it) => [it.id, it]));

    if (act === 'back-to-inventory') {
      setState({ showConsumableListsView: false, selectedConsumableListId: '' });
    } else if (act === 'back-to-lists') {
      setState({ selectedConsumableListId: '' });
    } else if (act === 'filter-project') {
      selectedConsumableProjectFilter = btn.dataset.pid || '';
      setState({});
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
          state.projectInventoryByProject?.[target.projectId] || []
        );
      }
    } else if (act === 'add-manual-line') {
      const target = allLists.find((l) => l.id === btn.dataset.lid);
      if (target && requireCanEditList(target)) {
        openManualConsumableModal(target);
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
        openRecordUsageModal(target, line, liveInv, state.userDisplayName || state.userEmail, projInv);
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
          <p style="margin:0;">${shouldRestore ? '¿Eliminar este registro de consumo y devolver la cantidad al stock de Bodega?' : '¿Eliminar este registro de consumo del Borrador?'}</p>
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
