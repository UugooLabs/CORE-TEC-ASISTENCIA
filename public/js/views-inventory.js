import {
  INVENTORY_CATEGORIES,
  INVENTORY_MOVEMENT_TYPES,
  INVENTORY_REQUEST_STATUSES,
  buildInventoryItemGroups,
  canDirectProjectEntryOnProject,
  eligibleConsumableProjectsForUser,
  evaluateInventoryItemAlerts,
  formatDisplayDate,
  formatInventoryQty,
  inventoryAreaMeta,
  inventoryCategoryMeta,
  inventoryCategorySupportsCondition,
  inventoryConditionMeta,
  inventoryControlTypeMeta,
  inventoryMovementReasonLabel,
  inventoryRequestStatusMeta,
  inventoryUnitMeta,
  normalizeEmail,
  projectInventoryOriginMeta,
  resolveInventoryAccessProfile,
  viewableConsumableProjectsForUser,
} from './models.js';
import {
  cancelInventoryCartRequest,
  deleteInventoryItem,
  toggleProjectInventoryReconciled,
} from './repository.js';
import { esc, openModal, showToast } from './ui-helpers.js';
import {
  bindConsumableListsEvents,
  collectAllConsumableLists,
  renderConsumableListsView,
} from './views-consumables.js';
import {
  openDirectProjectEntryModal,
  openExcelImportFlow,
  openGroupAssignModal,
  openInventoryBackupsModal,
  openInventoryCartModal,
  openInventoryExcelExportModal,
  openResolveInventoryRequestModal,
  openSuggestNewItemModal,
  openWarehouseDevolucionModal,
  openWarehouseEgresoModal,
  openWarehouseIngresoModal,
  openWarehouseItemModal,
} from './views-inventory-modals.js';

function isDarkThemeActive() {
  return typeof document !== 'undefined' && document.documentElement?.getAttribute('data-theme') === 'dark';
}

function collectSavedBrandNames(state) {
  const seen = new Map();
  const add = (raw) => {
    const clean = String(raw || '').trim();
    if (!clean) return;
    const key = clean.toLowerCase();
    if (!seen.has(key)) seen.set(key, clean);
  };
  for (const b of state?.inventoryBrands || []) add(b?.name);
  for (const it of state?.inventoryItems || []) add(it?.brand);
  return [...seen.values()].sort((a, b) => a.localeCompare(b));
}

function collectSavedGroupNames(state) {
  const seen = new Map();
  for (const it of state?.inventoryItems || []) {
    const clean = String(it?.groupName || '').trim();
    if (!clean) continue;
    const key = clean.toLowerCase();
    if (!seen.has(key)) seen.set(key, clean);
  }
  return [...seen.values()].sort((a, b) => a.localeCompare(b));
}

function renderInventoryGroupCardHtml(group, isExpanded, childrenCardsHtml) {
  const brandsText =
    group.distinctBrands.length > 0
      ? group.distinctBrands.slice(0, 3).join(', ') + (group.distinctBrands.length > 3 ? '…' : '')
      : '';
  const locsText =
    group.distinctLocations.length > 0
      ? group.distinctLocations.slice(0, 3).join(', ') + (group.distinctLocations.length > 3 ? '…' : '')
      : '';
  return `
    <article class="inv-group-card ${group.hasAnyAlert ? 'is-alert' : ''}">
      <button type="button" class="inv-group-header" data-inv-action="toggle-inv-group" data-group-key="${esc(group.key)}">
        <div style="min-width:0;flex:1;">
          <div class="inv-group-title">🗂️ ${esc(group.title)}</div>
          <div class="inv-group-meta">
            <span class="badge badge-approved">${group.items.length} ítems · ${esc(group.unitSummary)}</span>
            ${brandsText ? `<span class="inv-brand-tag">${esc(brandsText)}</span>` : ''}
            ${locsText ? `<span class="inv-loc-tag">📍 ${esc(locsText)}</span>` : ''}
            ${group.hasAnyAlert ? `<span class="badge badge-standby">🔔 Alerta</span>` : ''}
          </div>
        </div>
        <span class="inv-group-chevron">${isExpanded ? '▼' : '▶'}</span>
      </button>
      ${
        isExpanded
          ? `<div class="inv-group-children"><div class="inv-product-grid">${childrenCardsHtml}</div></div>`
          : ''
      }
    </article>
  `;
}

function resolveSelectedProjectId(state, eligibleProjects, activeProjects) {
  const pool = eligibleProjects.length > 0 ? eligibleProjects : activeProjects;
  const current = state.warehouseSelectedProjectId;
  if (current && pool.some((p) => p.id === current)) return current;
  if (state.selectedProjectId && pool.some((p) => p.id === state.selectedProjectId)) {
    return state.selectedProjectId;
  }
  return pool[0]?.id || '';
}

function resolveShowWarehouseCentralView(state, access, eligibleConsumableProjs) {
  if (access?.hasSeparatedDualInventoryViews) {
    const mode =
      state.dualInventoryMode === 'warehouse' || state.dualInventoryMode === 'project'
        ? state.dualInventoryMode
        : eligibleConsumableProjs.length > 0
        ? 'project'
        : 'warehouse';
    return mode === 'warehouse';
  }
  return !!access?.isWarehouseManager;
}

function renderDualModeToggleHtml(access, showWarehouseCentralView) {
  if (!access?.hasSeparatedDualInventoryViews) return '';
  return `
    <div class="inv-mode-toggle" role="tablist" aria-label="Cambiar entre Inventario de Proyecto y Bodega Central">
      <button type="button" class="inv-tab-btn ${!showWarehouseCentralView ? 'active' : ''}" data-inv-action="set-dual-mode" data-mode="project">🛠️ Inventario Proyecto</button>
      <button type="button" class="inv-tab-btn ${showWarehouseCentralView ? 'active' : ''}" data-inv-action="set-dual-mode" data-mode="warehouse">📦 Bodega Central</button>
    </div>
  `;
}

function formatMovementTimestamp(millis) {
  const ms = Number(millis || 0);
  if (!ms) return '';
  try {
    const d = new Date(ms);
    const pad = (n) => String(n).padStart(2, '0');
    return `${pad(d.getDate())}/${pad(d.getMonth() + 1)}/${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
  } catch {
    return '';
  }
}

function renderAlertBadgesForItem(item, alerts) {
  const chips = [];
  if (alerts.isExpired) {
    chips.push(`<span class="badge badge-rejected">Vencido${item.expiryDate ? ` (${esc(formatDisplayDate(item.expiryDate))})` : ''}</span>`);
  } else if (alerts.isExpiringSoon) {
    chips.push(`<span class="badge badge-standby">Vence en ${alerts.daysUntilExpiry}d</span>`);
  }
  if (alerts.isOutOfStock) {
    chips.push(`<span class="badge badge-rejected">Sin stock</span>`);
  } else if (alerts.isLowStock) {
    chips.push(`<span class="badge badge-standby">Bajo mín. (${formatInventoryQty(item.minStock)})</span>`);
  }
  return chips.join('');
}

function renderWarehouseAlertStripHtml(items, pendingRequestsCount) {
  let expiredCount = 0;
  let expiringSoonCount = 0;
  let lowOrEmptyCount = 0;
  let attentionCondCount = 0;
  let controlledAlertCount = 0;

  for (const it of items) {
    const a = evaluateInventoryItemAlerts(it);
    if (a.isExpired) expiredCount++;
    else if (a.isExpiringSoon) expiringSoonCount++;
    if (a.isOutOfStock || a.isLowStock) lowOrEmptyCount++;
    if (a.needsAttentionCondition) attentionCondCount++;
    if (a.isControlledAttention) controlledAlertCount++;
  }

  const totalAlerts =
    pendingRequestsCount + expiredCount + expiringSoonCount + lowOrEmptyCount + attentionCondCount;
  if (totalAlerts === 0) return '';

  const pills = [];
  if (pendingRequestsCount > 0) {
    pills.push(
      `<button type="button" class="chip selected" data-inv-action="set-wh-tab" data-tab="requests">🛒 ${pendingRequestsCount} pedido${pendingRequestsCount === 1 ? '' : 's'} pendiente${pendingRequestsCount === 1 ? '' : 's'}</button>`
    );
  }
  if (expiredCount > 0) {
    pills.push(
      `<button type="button" class="chip" data-inv-action="set-stock-filter" data-filter="ALERTS">⛔ ${expiredCount} vencido${expiredCount === 1 ? '' : 's'}</button>`
    );
  }
  if (expiringSoonCount > 0) {
    pills.push(
      `<button type="button" class="chip" data-inv-action="set-stock-filter" data-filter="ALERTS">⏳ ${expiringSoonCount} por vencer</button>`
    );
  }
  if (lowOrEmptyCount > 0) {
    pills.push(
      `<button type="button" class="chip" data-inv-action="set-stock-filter" data-filter="ALERTS">📉 ${lowOrEmptyCount} bajo/sin stock</button>`
    );
  }
  if (attentionCondCount > 0) {
    pills.push(
      `<button type="button" class="chip" data-inv-action="set-stock-filter" data-filter="ALERTS">⚠️ ${attentionCondCount} estado/daño</button>`
    );
  }
  if (controlledAlertCount > 0) {
    pills.push(
      `<button type="button" class="chip" data-inv-action="set-stock-filter" data-filter="CONTROLADO">🛡️ ${controlledAlertCount} controlado${controlledAlertCount === 1 ? '' : 's'} en alerta</button>`
    );
  }

  return `
    <div class="inv-alert-strip">
      <div class="row-between">
        <strong style="font-size:13px;">🔔 Alertas de Bodega</strong>
        <span class="muted" style="font-size:11px;">Toca para filtrar</span>
      </div>
      <div class="chips-scroll">${pills.join('')}</div>
    </div>
  `;
}

function renderWarehouseCatalogCardsHtml({
  items,
  selectedCatId,
  cleanSearch,
  stockFilter,
  access,
  showWarehouseCentralView,
  dark,
  state,
}) {
  const filtered = items
    .filter((it) => {
      if (selectedCatId && it.category !== selectedCatId) return false;
      const alerts = evaluateInventoryItemAlerts(it);
      if (stockFilter === 'CONTROLADO' && inventoryControlTypeMeta(it.controlType).id !== 'CONTROLADO') {
        return false;
      }
      if (stockFilter === 'ALERTS' && !alerts.hasAnyAlert) return false;
      if (!cleanSearch) return true;
      return (
        String(it.name || '').toLowerCase().includes(cleanSearch) ||
        String(it.code || '').toLowerCase().includes(cleanSearch) ||
        String(it.brand || '').toLowerCase().includes(cleanSearch) ||
        String(it.location || '').toLowerCase().includes(cleanSearch) ||
        String(it.groupName || '').toLowerCase().includes(cleanSearch) ||
        String(it.area || '').toLowerCase().includes(cleanSearch) ||
        String(it.notes || '').toLowerCase().includes(cleanSearch)
      );
    })
    .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));

  if (filtered.length === 0) {
    const activeCatMeta = selectedCatId ? inventoryCategoryMeta(selectedCatId) : null;
    return `
      <div class="card" style="text-align:center;padding:28px 16px;">
        <div style="font-size:32px;margin-bottom:6px;">${activeCatMeta ? activeCatMeta.icon : '📦'}</div>
        <div style="font-weight:800;font-size:15.5px;margin-bottom:4px;">${cleanSearch ? 'Sin coincidencias en Bodega' : 'Sin artículos en esta vista'}</div>
        <div class="muted">${cleanSearch ? 'Prueba con otro nombre, marca, ubicación o código.' : 'Ajusta el filtro o registra un nuevo ingreso a Bodega.'}</div>
      </div>
    `;
  }

  const cartQtyByInvId = new Map();
  for (const line of state.inventoryCart || []) {
    if (!line.isNewItemRequest && line.inventoryItemId) {
      cartQtyByInvId.set(
        line.inventoryItemId,
        (cartQtyByInvId.get(line.inventoryItemId) || 0) + (Number(line.requestedQty) || 0)
      );
    }
  }

  const renderCard = (item) => {
          const cat = inventoryCategoryMeta(item.category);
          const unitMeta = inventoryUnitMeta(item.unit);
          const areaMeta = inventoryAreaMeta(item.area);
          const bg = dark ? cat.bgDark : cat.bgLight;
          const qty = Math.max(0, Number(item.quantity) || 0);
          const qtyLabel = `${formatInventoryQty(qty)} ${unitMeta.shortLabel}`;
          const alerts = evaluateInventoryItemAlerts(item);
          const isControlled = inventoryControlTypeMeta(item.controlType).id === 'CONTROLADO';
          const condMeta = inventoryCategorySupportsCondition(item.category)
            ? inventoryConditionMeta(item.condition, item.category)
            : null;
          const inCartQty = cartQtyByInvId.get(item.id) || 0;

          return `
            <article class="inv-product-card" data-item-id="${esc(item.id)}">
              <div class="inv-product-media" style="background:${bg};">
                ${
                  item.photoUrl
                    ? `<img src="${esc(item.photoUrl)}" alt="${esc(item.name)}" loading="lazy" />`
                    : `<span class="inv-product-fallback" style="color:${cat.color};">${cat.icon}</span>`
                }
                ${isControlled ? `<span class="inv-controlled-pill">🛡️ Controlado</span>` : ''}
                <span class="inv-stock-pill ${qty <= 0 ? 'is-empty' : ''}">${esc(qtyLabel)}</span>
              </div>
              <div class="inv-product-body">
                <div class="inv-product-name" title="${esc(item.name)}">${esc(item.name)}</div>
                <div class="inv-meta-chips">
                  <span class="inv-area-tag">${esc(areaMeta.label)}</span>
                  ${item.location ? `<span class="inv-loc-tag">📍 ${esc(item.location)}</span>` : ''}
                  ${item.brand ? `<span class="inv-brand-tag">${esc(item.brand)}</span>` : ''}
                  ${
                    condMeta
                      ? `<span class="inv-cond-pill inv-cond-${esc(condMeta.tone)}">${esc(condMeta.label)}</span>`
                      : ''
                  }
                </div>
                ${renderAlertBadgesForItem(item, alerts)}
                ${
                  item.code
                    ? `<div class="inv-product-code">Cód. ${esc(item.code)}</div>`
                    : `<div class="inv-product-code is-muted">${esc(cat.shortLabel)}</div>`
                }
                ${
                  item.expiryDate && !alerts.isExpired && !alerts.isExpiringSoon
                    ? `<div class="inv-product-notes">Vence: ${esc(formatDisplayDate(item.expiryDate))}</div>`
                    : item.notes
                    ? `<div class="inv-product-notes">${esc(item.notes)}</div>`
                    : ''
                }
              </div>
              <div class="inv-product-footer">
                ${
                  showWarehouseCentralView && access.canEditWarehouse
                    ? `<div class="inv-mov-actions-3">
                        <button type="button" class="btn btn-tonal btn-sm" data-inv-action="wh-ingreso" data-id="${esc(item.id)}" title="Registrar ingreso">+Ing</button>
                        <button type="button" class="btn btn-tonal btn-sm" data-inv-action="wh-egreso" data-id="${esc(item.id)}" ${qty <= 0 ? 'disabled' : ''} title="Registrar egreso">-Egr</button>
                        <button type="button" class="btn btn-secondary btn-sm" data-inv-action="wh-devolucion-item" data-id="${esc(item.id)}" title="Registrar devolución">Dev</button>
                      </div>
                      <div class="inv-card-actions">
                        <button type="button" class="btn btn-tonal btn-sm" style="flex:1;" data-inv-action="edit-item" data-id="${esc(item.id)}">Editar</button>
                        <button type="button" class="btn btn-secondary btn-sm" data-inv-action="delete-item" data-id="${esc(item.id)}" aria-label="Eliminar artículo">🗑️</button>
                      </div>`
                    : access.canRequestViaCart
                    ? inCartQty > 0
                      ? `<div class="inv-stepper-row">
                          <button type="button" class="inv-step-btn" data-inv-action="cart-step" data-delta="-1" data-id="${esc(item.id)}" aria-label="Quitar uno">−</button>
                          <button type="button" class="inv-stepper-count" data-inv-action="open-cart">${formatInventoryQty(inCartQty)} en carrito</button>
                          <button type="button" class="inv-step-btn" data-inv-action="cart-step" data-delta="1" data-id="${esc(item.id)}" aria-label="Sumar uno">+</button>
                        </div>`
                      : `<button type="button" class="btn btn-primary btn-sm btn-block" data-inv-action="add-to-cart" data-id="${esc(item.id)}">
                          🛒 Agregar al carrito
                        </button>`
                    : `<div class="muted" style="font-size:11px;text-align:center;">Solo lectura</div>`
                }
              </div>
            </article>
          `;
  };

  const groups = buildInventoryItemGroups(filtered, state.inventoryGroupSimilar !== false);
  const expandedKeys = new Set(state.expandedInventoryGroupKeys || []);
  const groupedCards = groups
    .filter((g) => g.isGrouped)
    .map((g) => {
      const isExpanded = expandedKeys.has(g.key);
      return renderInventoryGroupCardHtml(
        g,
        isExpanded,
        isExpanded ? g.items.map(renderCard).join('') : ''
      );
    })
    .join('');
  const ungroupedCards = groups
    .filter((g) => !g.isGrouped)
    .map((g) => renderCard(g.items[0]))
    .join('');

  return `
    ${groupedCards ? `<div class="list-stack">${groupedCards}</div>` : ''}
    ${ungroupedCards ? `<div class="inv-product-grid">${ungroupedCards}</div>` : ''}
  `;
}

function renderWarehouseMovementsHtml(state) {
  const filter = state.warehouseMovementFilter || 'ALL';
  const cleanSearch = String(state.inventorySearch || '').trim().toLowerCase();
  const movements = (state.inventoryMovements || [])
    .filter((m) => {
      if (filter !== 'ALL' && m.movementType !== filter) return false;
      if (!cleanSearch) return true;
      const reasonLbl = inventoryMovementReasonLabel(m.movementReason || m.reason, m.movementType);
      return (
        String(m.itemName || '').toLowerCase().includes(cleanSearch) ||
        String(m.itemCode || '').toLowerCase().includes(cleanSearch) ||
        String(m.brand || '').toLowerCase().includes(cleanSearch) ||
        String(m.projectName || '').toLowerCase().includes(cleanSearch) ||
        String(m.destinationDetail || '').toLowerCase().includes(cleanSearch) ||
        String(m.documentRef || '').toLowerCase().includes(cleanSearch) ||
        String(m.counterparty || '').toLowerCase().includes(cleanSearch) ||
        reasonLbl.toLowerCase().includes(cleanSearch) ||
        String(m.performedByName || '').toLowerCase().includes(cleanSearch) ||
        String(m.notes || '').toLowerCase().includes(cleanSearch)
      );
    })
    .sort((a, b) => Number(b.createdAtMillis || 0) - Number(a.createdAtMillis || 0));

  return `
    <div class="chips-scroll">
      <button type="button" class="chip ${filter === 'ALL' ? 'selected' : ''}" data-inv-action="set-mov-filter" data-filter="ALL">Todos (${(state.inventoryMovements || []).length})</button>
      ${INVENTORY_MOVEMENT_TYPES.map((mt) => {
        const cnt = (state.inventoryMovements || []).filter((x) => x.movementType === mt.id).length;
        return `<button type="button" class="chip ${filter === mt.id ? 'selected' : ''}" data-inv-action="set-mov-filter" data-filter="${esc(mt.id)}">${mt.icon} ${esc(mt.label)} (${cnt})</button>`;
      }).join('')}
    </div>

    <div class="modal-actions-2">
      <button type="button" class="btn btn-tonal btn-sm" data-inv-action="wh-devolucion-general">
        ↩️ Devolución
      </button>
      <button type="button" class="btn btn-tonal btn-sm" data-inv-action="open-excel-export">
        📊 Exportar Excel
      </button>
    </div>

    ${
      movements.length === 0
        ? `<div class="card" style="text-align:center;padding:28px 16px;">
            <div style="font-size:32px;margin-bottom:6px;">📋</div>
            <div style="font-weight:800;font-size:15px;margin-bottom:4px;">Sin movimientos registrados</div>
            <div class="muted">Cada Ingreso, Egreso o Devolución quedará trazado en este historial.</div>
          </div>`
        : movements
            .map((m) => {
              const mt = INVENTORY_MOVEMENT_TYPES.find((x) => x.id === m.movementType) || INVENTORY_MOVEMENT_TYPES[0];
              const unitMeta = inventoryUnitMeta(m.unit);
              const reasonLbl = inventoryMovementReasonLabel(m.movementReason || m.reason, m.movementType);
              const noDeductCentral = m.affectWarehouseStock === false;
              const badgeCls =
                m.movementType === 'INGRESO'
                  ? 'badge-approved'
                  : m.movementType === 'EGRESO'
                  ? 'badge-standby'
                  : 'badge-pending';
              const destLabel =
                m.movementType === 'EGRESO'
                  ? m.destinationType === 'PROYECTO'
                    ? `Proyecto: ${m.projectCode ? `${m.projectCode} · ` : ''}${m.projectName || m.destinationDetail || ''}`
                    : `Destino: ${m.destinationDetail || 'Otro'}`
                  : m.movementType === 'DEVOLUCION'
                  ? m.returnToTarget === 'PROYECTO'
                    ? `Queda en Proyecto${m.projectName ? `: ${m.projectName}` : ''}`
                    : `Vuelve a Bodega${m.projectName ? ` (desde ${m.projectName})` : ''}`
                  : noDeductCentral
                  ? `Directo a Proyecto${m.projectName ? `: ${m.projectName}` : ''}`
                  : 'Ingreso a Bodega Central';

              const showCondChange =
                inventoryCategorySupportsCondition(m.itemCategory) && (m.previousCondition || m.newCondition);
              const prevCond = showCondChange ? inventoryConditionMeta(m.previousCondition, m.itemCategory) : null;
              const nextCond = showCondChange ? inventoryConditionMeta(m.newCondition, m.itemCategory) : null;
              const docCounterpartyParts = [
                m.documentRef ? `Doc: ${m.documentRef}` : '',
                m.counterparty ? m.counterparty : '',
              ].filter(Boolean);

              return `
                <article class="inv-mov-card">
                  <div class="row-between" style="gap:8px;flex-wrap:wrap;">
                    <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                      <span class="badge ${badgeCls}">${mt.icon} ${esc(reasonLbl)}</span>
                      ${noDeductCentral ? `<span class="inv-origin-pill">No descuenta Central</span>` : ''}
                    </div>
                    <strong style="font-size:13.5px;">${formatInventoryQty(m.quantity)} ${esc(unitMeta.shortLabel)}</strong>
                  </div>
                  <div style="font-weight:800;font-size:14px;">
                    ${esc(m.itemName)}${m.itemCode ? ` <span class="muted" style="font-weight:600;font-size:11.5px;">(${esc(m.itemCode)})</span>` : ''}
                  </div>
                  <div class="muted" style="font-size:12px;">${esc(destLabel)}</div>
                  ${
                    docCounterpartyParts.length > 0
                      ? `<div class="muted" style="font-size:11.5px;">🧾 ${esc(docCounterpartyParts.join(' · '))}</div>`
                      : ''
                  }
                  ${
                    showCondChange && nextCond
                      ? `<div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;font-size:11.5px;">
                          <span class="muted">Estado:</span>
                          ${prevCond && m.previousCondition ? `<span class="inv-cond-pill inv-cond-${esc(prevCond.tone)}">${esc(prevCond.label)}</span><span>→</span>` : ''}
                          ${m.newCondition ? `<span class="inv-cond-pill inv-cond-${esc(nextCond.tone)}">${esc(nextCond.label)}</span>` : ''}
                        </div>`
                      : ''
                  }
                  ${m.notes ? `<div style="font-size:12px;">📝 ${esc(m.notes)}</div>` : ''}
                  <div class="muted" style="font-size:11px;">
                    ${esc(m.performedByName || m.performedByEmail || 'Usuario')} · ${esc(formatMovementTimestamp(m.createdAtMillis))}
                  </div>
                </article>
              `;
            })
            .join('')
    }
  `;
}

function renderWarehouseRequestsHtml(state, access, showWarehouseCentralView = true) {
  const cleanSearch = String(state.inventorySearch || '').trim().toLowerCase();
  const isManager = showWarehouseCentralView && access.isWarehouseManager;
  const cartCount = (state.inventoryCart || []).length;
  const requests = (state.inventoryRequests || [])
    .filter((r) => {
      if (!isManager && normalizeEmail(r.requesterEmail) !== state.userEmail) {
        if (state.warehouseSelectedProjectId && r.projectId !== state.warehouseSelectedProjectId) return false;
      }
      if (!cleanSearch) return true;
      const lineMatch = (r.lines || []).some(
        (l) =>
          String(l.name || '').toLowerCase().includes(cleanSearch) ||
          String(l.code || '').toLowerCase().includes(cleanSearch)
      );
      return (
        lineMatch ||
        String(r.projectName || '').toLowerCase().includes(cleanSearch) ||
        String(r.requesterName || '').toLowerCase().includes(cleanSearch) ||
        String(r.turbineNumber || '').toLowerCase().includes(cleanSearch)
      );
    })
    .sort((a, b) => {
      const aPend = a.status === 'PENDING' ? 0 : 1;
      const bPend = b.status === 'PENDING' ? 0 : 1;
      if (aPend !== bPend) return aPend - bPend;
      return Number(b.createdAtMillis || 0) - Number(a.createdAtMillis || 0);
    });

  const projectCtaHtml =
    !isManager && access.canRequestViaCart
      ? `<div class="modal-actions-2">
          <button type="button" class="btn btn-primary btn-sm" data-inv-action="set-proj-tab" data-tab="warehouse">🛒 Hacer solicitud</button>
          <button type="button" class="btn btn-tonal btn-sm" data-inv-action="open-cart">Ver carrito (${cartCount})</button>
        </div>`
      : '';

  if (requests.length === 0) {
    return `
      ${projectCtaHtml}
      <div class="card" style="text-align:center;padding:28px 16px;">
        <div style="font-size:32px;margin-bottom:6px;">🛒</div>
        <div style="font-weight:800;font-size:15px;margin-bottom:4px;">Sin solicitudes de pedido</div>
        <div class="muted">${isManager ? 'Cuando un Técnico, Supervisor o Admin Gold envíe un carrito aparecerá aquí para aprobación y despacho.' : 'Arma tu carrito desde la pestaña Bodega para pedir herramientas, EPP o consumibles.'}</div>
      </div>
    `;
  }

  return `${projectCtaHtml}${requests
    .map((req) => {
      const stMeta = inventoryRequestStatusMeta(req.status);
      const badgeCls =
        req.status === 'PENDING'
          ? 'badge-pending'
          : req.status === 'REJECTED'
          ? 'badge-rejected'
          : 'badge-approved';
      const lines = Array.isArray(req.lines) ? req.lines : [];
      const isPending = req.status === 'PENDING';
      const canCancelOwn = isPending && normalizeEmail(req.requesterEmail) === state.userEmail;

      return `
        <article class="inv-req-card ${isPending ? 'is-pending' : ''}">
          <div class="row-between" style="gap:8px;">
            <span class="badge ${badgeCls}">${esc(stMeta.label)}</span>
            <span class="muted" style="font-size:11px;">${esc(formatMovementTimestamp(req.createdAtMillis))}</span>
          </div>
          <div style="font-weight:800;font-size:14px;">
            🏗️ ${esc(req.projectCode ? `${req.projectCode} · ` : '')}${esc(req.projectName || 'Proyecto')}${req.turbineNumber ? ` · 🌀 ${esc(req.turbineNumber)}` : ''}
          </div>
          <div class="muted" style="font-size:12px;">
            Solicitante: <strong>${esc(req.requesterName || req.requesterEmail)}</strong>
          </div>
          <div class="list-stack" style="gap:4px;margin-top:4px;">
            ${lines
              .map((line) => {
                const u = inventoryUnitMeta(line.unit);
                return `
                  <div class="inv-req-line-row">
                    <span>${line.isNewItemRequest ? '🆕 ' : '• '}${esc(line.name)}</span>
                    <strong>${formatInventoryQty(line.requestedQty)} ${esc(u.shortLabel)}${req.status === 'APPROVED_DISPATCHED' || req.status === 'PARTIAL_DISPATCHED' ? ` → Desp: ${formatInventoryQty(line.approvedQty)}` : ''}</strong>
                  </div>
                `;
              })
              .join('')}
          </div>
          ${req.notes ? `<div class="muted" style="font-size:12px;">📝 ${esc(req.notes)}</div>` : ''}
          ${req.resolutionNote ? `<div class="notice-box notice-box-warn" style="font-size:12px;">Respuesta: ${esc(req.resolutionNote)}</div>` : ''}
          ${
            isPending && isManager && access.canApproveRequests
              ? `<button type="button" class="btn btn-primary btn-sm btn-block" data-inv-action="resolve-request" data-req-id="${esc(req.id)}">
                  Revisar y despachar
                </button>`
              : canCancelOwn
              ? `<button type="button" class="btn btn-secondary btn-sm btn-block" data-inv-action="cancel-request" data-req-id="${esc(req.id)}">
                  Cancelar pedido
                </button>`
              : ''
          }
        </article>
      `;
    })
    .join('')}`;
}

function renderProjectInventoryTabHtml(state, selectedProjectId, access) {
  const dark = isDarkThemeActive();
  const cleanSearch = String(state.inventorySearch || '').trim().toLowerCase();
  const selectedCatId = state.selectedInventoryCategory || null;
  const items = selectedProjectId ? state.projectInventoryByProject?.[selectedProjectId] || [] : [];
  const cartCount = (state.inventoryCart || []).length;
  const selectedProjObj = (state.projects || []).find((p) => p.id === selectedProjectId && !p.deleted) || null;
  const canDirectOnProj =
    !!selectedProjObj &&
    canDirectProjectEntryOnProject(selectedProjObj, state.capabilities, state.userEmail, state.userUid);

  const filtered = items
    .filter((it) => {
      if (selectedCatId && it.category !== selectedCatId) return false;
      if (!cleanSearch) return true;
      return (
        String(it.name || '').toLowerCase().includes(cleanSearch) ||
        String(it.code || '').toLowerCase().includes(cleanSearch) ||
        String(it.brand || '').toLowerCase().includes(cleanSearch) ||
        String(it.location || '').toLowerCase().includes(cleanSearch) ||
        String(it.groupName || '').toLowerCase().includes(cleanSearch) ||
        String(it.documentRef || '').toLowerCase().includes(cleanSearch) ||
        String(it.supplierName || '').toLowerCase().includes(cleanSearch) ||
        String(it.notes || '').toLowerCase().includes(cleanSearch)
      );
    })
    .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));

  const renderProjCard = (item) => {
    const cat = inventoryCategoryMeta(item.category);
    const unitMeta = inventoryUnitMeta(item.unit);
    const bg = dark ? cat.bgDark : cat.bgLight;
    const qty = Math.max(0, Number(item.quantity) || 0);
    const isControlled = inventoryControlTypeMeta(item.controlType).id === 'CONTROLADO';
    const condMeta = inventoryCategorySupportsCondition(item.category)
      ? inventoryConditionMeta(item.condition, item.category)
      : null;
    const alerts = evaluateInventoryItemAlerts(item);
    const originMeta = projectInventoryOriginMeta(item.originType);
    const docSupplierText = [
      item.documentRef ? `Doc: ${item.documentRef}` : '',
      item.supplierName || '',
    ]
      .filter(Boolean)
      .join(' · ');

    return `
      <article class="inv-product-card">
        <div class="inv-product-media" style="background:${bg};">
          ${
            item.photoUrl
              ? `<img src="${esc(item.photoUrl)}" alt="${esc(item.name)}" loading="lazy" />`
              : `<span class="inv-product-fallback" style="color:${cat.color};">${cat.icon}</span>`
          }
          ${isControlled ? `<span class="inv-controlled-pill">🛡️ Controlado</span>` : ''}
          <span class="inv-stock-pill ${qty <= 0 ? 'is-empty' : ''}">${formatInventoryQty(qty)} ${esc(unitMeta.shortLabel)}</span>
        </div>
        <div class="inv-product-body">
          <div class="inv-product-name" title="${esc(item.name)}">${esc(item.name)}</div>
          <div class="inv-meta-chips">
            <span class="inv-origin-pill">${esc(originMeta.shortBadge)}</span>
            ${item.location ? `<span class="inv-loc-tag">📍 ${esc(item.location)}</span>` : ''}
            ${item.brand ? `<span class="inv-brand-tag">${esc(item.brand)}</span>` : ''}
            ${
              condMeta
                ? `<span class="inv-cond-pill inv-cond-${esc(condMeta.tone)}">${esc(condMeta.label)}</span>`
                : ''
            }
          </div>
          ${renderAlertBadgesForItem(item, alerts)}
          ${
            originMeta.id !== 'BODEGA_DESPACHO'
              ? canDirectOnProj
                ? `<button type="button" class="inv-reconcile-pill ${item.reconciledWithWarehouse ? 'is-done' : ''}" data-inv-action="toggle-proj-reconciled" data-pid="${esc(selectedProjectId)}" data-item-id="${esc(item.id)}" data-reconciled="${item.reconciledWithWarehouse ? 'true' : 'false'}">${item.reconciledWithWarehouse ? '✓ Conciliado' : 'Pendiente conciliar'}</button>`
                : `<span class="inv-reconcile-pill ${item.reconciledWithWarehouse ? 'is-done' : ''}">${item.reconciledWithWarehouse ? '✓ Conciliado' : 'Pendiente conciliar'}</span>`
              : ''
          }
          ${
            item.code
              ? `<div class="inv-product-code">Cód. ${esc(item.code)}</div>`
              : `<div class="inv-product-code is-muted">${esc(cat.shortLabel)}</div>`
          }
          ${docSupplierText ? `<div class="inv-product-notes">🧾 ${esc(docSupplierText)}</div>` : ''}
          ${item.notes ? `<div class="inv-product-notes">${esc(item.notes)}</div>` : ''}
        </div>
      </article>
    `;
  };

  const projGroups = buildInventoryItemGroups(filtered, state.inventoryGroupSimilar !== false);
  const expandedKeys = new Set(state.expandedInventoryGroupKeys || []);
  const groupedProjHtml = projGroups
    .filter((g) => g.isGrouped)
    .map((g) => {
      const isExpanded = expandedKeys.has(g.key);
      return renderInventoryGroupCardHtml(
        g,
        isExpanded,
        isExpanded ? g.items.map(renderProjCard).join('') : ''
      );
    })
    .join('');
  const ungroupedProjHtml = projGroups
    .filter((g) => !g.isGrouped)
    .map((g) => renderProjCard(g.items[0]))
    .join('');

  return `
    ${
      access.canRequestViaCart
        ? `<div class="card-subtle row-between" style="gap:10px;border-color:var(--primary);">
            <div style="min-width:0;flex:1;">
              <div style="font-size:13.5px;font-weight:800;">🛒 Hacer solicitud a Bodega</div>
              <div class="muted" style="font-size:11.5px;">Arma tu carrito con materiales del catálogo para enviar a tu proyecto.</div>
            </div>
            <button type="button" class="btn btn-primary btn-sm" data-inv-action="${cartCount > 0 ? 'open-cart' : 'set-proj-tab'}" data-tab="warehouse">
              ${cartCount > 0 ? `Ver carrito (${cartCount})` : 'Armar carrito'}
            </button>
          </div>`
        : ''
    }
    <div class="${canDirectOnProj ? 'modal-actions-2' : ''}">
      <button type="button" class="btn btn-tonal btn-sm ${canDirectOnProj ? '' : 'btn-block'}" data-inv-action="open-excel-export" data-proj-id="${esc(selectedProjectId)}">
        📊 Exportar Excel
      </button>
      ${
        canDirectOnProj
          ? `<button type="button" class="btn btn-primary btn-sm" data-inv-action="open-direct-entry" data-proj-id="${esc(selectedProjectId)}">
              + Ingreso directo
            </button>`
          : ''
      }
    </div>
    <div class="chips-scroll" style="margin-bottom:4px;">
      <button type="button" class="chip ${!selectedCatId ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="">Todas (${items.length})</button>
      <button type="button" class="chip ${state.inventoryGroupSimilar !== false ? 'selected' : ''}" data-inv-action="toggle-group-similar">🗂️ Agrupados</button>
      ${INVENTORY_CATEGORIES.map((cat) => {
        const cnt = items.filter((x) => x.category === cat.id).length;
        return `<button type="button" class="chip ${selectedCatId === cat.id ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="${esc(cat.id)}">${cat.icon} ${esc(cat.shortLabel)} (${cnt})</button>`;
      }).join('')}
    </div>

    ${
      filtered.length === 0
        ? `<div class="card" style="text-align:center;padding:28px 16px;">
            <div style="font-size:32px;margin-bottom:6px;">🛠️</div>
            <div style="font-weight:800;font-size:15.5px;margin-bottom:4px;">${items.length === 0 ? 'Sin stock asignado al proyecto' : 'Sin coincidencias'}</div>
            <div class="muted" style="margin-bottom:12px;">${items.length === 0 ? 'Solicita materiales desde la pestaña Bodega o registra un ingreso directo.' : 'Prueba con otra categoría o término de búsqueda.'}</div>
            <div class="list-stack" style="gap:8px;max-width:280px;margin:0 auto;">
              ${
                canDirectOnProj
                  ? `<button type="button" class="btn btn-primary btn-sm" data-inv-action="open-direct-entry" data-proj-id="${esc(selectedProjectId)}">+ Ingreso directo (sin descontar Bodega)</button>`
                  : ''
              }
              ${
                access.canRequestViaCart
                  ? `<button type="button" class="btn btn-tonal btn-sm" data-inv-action="set-proj-tab" data-tab="warehouse">Ir a Bodega y solicitar</button>`
                  : ''
              }
            </div>
          </div>`
        : `${groupedProjHtml ? `<div class="list-stack">${groupedProjHtml}</div>` : ''}${ungroupedProjHtml ? `<div class="inv-product-grid">${ungroupedProjHtml}</div>` : ''}`
    }
  `;
}

function renderInventoryDynamicContentHtml(state) {
  const access = resolveInventoryAccessProfile(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const dark = isDarkThemeActive();
  const items = state.inventoryItems || [];
  const selectedCatId = state.selectedInventoryCategory || null;
  const cleanSearch = String(state.inventorySearch || '').trim().toLowerCase();
  const stockFilter = state.warehouseStockFilter || 'ALL';
  const activeProjects = (state.projects || []).filter((p) => !p.deleted);
  const eligibleConsumableProjs = eligibleConsumableProjectsForUser(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const viewableConsumableProjs = viewableConsumableProjectsForUser(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const showWarehouseCentralView = resolveShowWarehouseCentralView(state, access, eligibleConsumableProjs);
  const visibleListsCount = collectAllConsumableLists(state).filter((l) =>
    viewableConsumableProjs.some((p) => p.id === l.projectId)
  ).length;
  const pendingRequestsCount = (state.inventoryRequests || []).filter((r) => r.status === 'PENDING').length;

  if (showWarehouseCentralView) {
    const subTab = state.warehouseSubTab || 'stock';
    if (subTab === 'movements') {
      return renderWarehouseMovementsHtml(state);
    }
    if (subTab === 'requests') {
      return renderWarehouseRequestsHtml(state, access, true);
    }

    const alertStrip = renderAlertStripWrapper(items, pendingRequestsCount);
    const hasDirectPerm = access.canDirectProjectEntry && activeProjects.length > 0;
    const warehouseToolsRow = access.canEditWarehouse
      ? `<div class="list-stack" style="gap:6px;">
          <div class="inv-actions-3">
            <button type="button" class="btn btn-tonal btn-sm" data-inv-action="open-excel-import">📊 Cargar Excel</button>
            <button type="button" class="btn btn-tonal btn-sm" data-inv-action="open-inv-backups">🕒 Backups (${(state.inventoryBackups || []).length})</button>
            <button type="button" class="btn btn-tonal btn-sm" data-inv-action="open-group-assign">🗂️ Agrupar</button>
          </div>
          <div class="${hasDirectPerm ? 'modal-actions-2' : ''}">
            <button type="button" class="btn btn-tonal btn-sm ${hasDirectPerm ? '' : 'btn-block'}" data-inv-action="open-excel-export">📤 Exportar Excel</button>
            ${
              hasDirectPerm
                ? `<button type="button" class="btn btn-tonal btn-sm" data-inv-action="open-direct-entry">+ Directo Proyecto</button>`
                : ''
            }
          </div>
        </div>`
      : `<button type="button" class="btn btn-tonal btn-sm btn-block" data-inv-action="open-excel-export">📤 Exportar Excel</button>`;

    if (!selectedCatId && !cleanSearch && stockFilter === 'ALL') {
      return `
        ${alertStrip}
        ${warehouseToolsRow}
        <div class="chips-scroll">
          <button type="button" class="chip selected" data-inv-action="set-stock-filter" data-filter="ALL">Todos (${items.length})</button>
          <button type="button" class="chip" data-inv-action="set-stock-filter" data-filter="CONTROLADO">🛡️ Controlados</button>
          <button type="button" class="chip" data-inv-action="set-stock-filter" data-filter="ALERTS">🔔 Con alertas</button>
          <button type="button" class="chip ${state.inventoryGroupSimilar !== false ? 'selected' : ''}" data-inv-action="toggle-group-similar">🗂️ Agrupados</button>
        </div>
        <div class="inv-cat-grid" id="inv-category-grid">
          ${INVENTORY_CATEGORIES.map((cat) => {
            const catItems = items.filter((it) => it.category === cat.id);
            const bg = dark ? cat.bgDark : cat.bgLight;
            return `
              <button type="button" class="inv-cat-card" data-inv-action="pick-category" data-cat-id="${esc(cat.id)}">
                <div class="inv-cat-circle" style="background:${bg};border-color:${cat.color};color:${cat.color};">
                  <span>${cat.icon}</span>
                </div>
                <div class="inv-cat-title">${esc(cat.label)}</div>
                <div class="inv-cat-stats">${catItems.length} artículo${catItems.length === 1 ? '' : 's'}</div>
              </button>
            `;
          }).join('')}
          ${
            access.canAccessConsumableLists
              ? `<button type="button" class="inv-cat-card is-consumables-entry" data-inv-action="open-consumable-lists">
                  <div class="inv-cat-circle" style="background:${dark ? '#14532D' : '#DCFCE7'};border-color:#15803D;color:#15803D;">
                    <span>📋</span>
                  </div>
                  <div class="inv-cat-title">Lista de consumibles${access.isOfficialBodegueroOnly ? ' (Lectura)' : ''}</div>
                  <div class="inv-cat-stats">${visibleListsCount} lista${visibleListsCount === 1 ? '' : 's'} · ${viewableConsumableProjs.length} proy.</div>
                </button>`
              : ''
          }
        </div>
        <div class="modal-actions-2">
          <button type="button" class="btn btn-tonal" data-inv-action="wh-devolucion-general">↩️ Devolución</button>
          <button type="button" class="btn btn-primary" data-inv-action="add-item">+ Nuevo ítem</button>
        </div>
      `;
    }

    const activeCatMeta = selectedCatId ? inventoryCategoryMeta(selectedCatId) : null;
    return `
      ${alertStrip}
      ${warehouseToolsRow}
      <div class="chips-scroll">
        <button type="button" class="chip ${stockFilter === 'ALL' ? 'selected' : ''}" data-inv-action="set-stock-filter" data-filter="ALL">Todos</button>
        <button type="button" class="chip ${stockFilter === 'CONTROLADO' ? 'selected' : ''}" data-inv-action="set-stock-filter" data-filter="CONTROLADO">🛡️ Controlados</button>
        <button type="button" class="chip ${stockFilter === 'ALERTS' ? 'selected' : ''}" data-inv-action="set-stock-filter" data-filter="ALERTS">🔔 Con alertas</button>
        <button type="button" class="chip ${state.inventoryGroupSimilar !== false ? 'selected' : ''}" data-inv-action="toggle-group-similar">🗂️ Agrupados</button>
      </div>
      <div class="chips-scroll" style="margin-bottom:2px;">
        <button type="button" class="chip ${!selectedCatId ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="">Todas (${items.length})</button>
        ${INVENTORY_CATEGORIES.map((cat) => {
          const count = items.filter((it) => it.category === cat.id).length;
          return `<button type="button" class="chip ${selectedCatId === cat.id ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="${esc(cat.id)}">${cat.icon} ${esc(cat.shortLabel)} (${count})</button>`;
        }).join('')}
      </div>
      <div class="modal-actions-2">
        <button type="button" class="btn btn-primary" data-inv-action="add-item">+ Ingreso ${activeCatMeta ? esc(activeCatMeta.shortLabel) : 'nuevo'}</button>
        <button type="button" class="btn btn-tonal" data-inv-action="wh-devolucion-general">↩️ Devolución</button>
      </div>
      ${renderWarehouseCatalogCardsHtml({
        items,
        selectedCatId,
        cleanSearch,
        stockFilter,
        access,
        showWarehouseCentralView: true,
        dark,
        state,
      })}
    `;
  }

  // Project user (Técnico / Supervisor / Gold / Separated Platinum or Bodeguero Temporal)
  const projSubTab = state.projectInvSubTab || 'project';
  const selectedProjectId = resolveSelectedProjectId(state, eligibleConsumableProjs, activeProjects);
  const cartCount = (state.inventoryCart || []).length;

  if (projSubTab === 'requests') {
    return renderWarehouseRequestsHtml(state, access, false);
  }
  if (projSubTab === 'project') {
    return renderProjectInventoryTabHtml(state, selectedProjectId, access);
  }

  const cartCtaBar = access.canRequestViaCart
    ? `<div class="modal-actions-2">
        <button type="button" class="btn btn-tonal btn-sm" data-inv-action="suggest-new-item">🆕 Ítem nuevo</button>
        <button type="button" class="btn ${cartCount > 0 ? 'btn-primary' : 'btn-tonal'} btn-sm" data-inv-action="open-cart">🛒 ${cartCount > 0 ? `Ver carrito (${cartCount})` : 'Carrito (0)'}</button>
      </div>`
    : '';

  // 'warehouse' tab for Project User: read-only Bodega Central catalog + cart requests
  if (!selectedCatId && !cleanSearch && stockFilter === 'ALL') {
    return `
      ${cartCtaBar}
      <div class="inv-cat-grid" id="inv-category-grid">
        ${INVENTORY_CATEGORIES.map((cat) => {
          const catItems = items.filter((it) => it.category === cat.id);
          const bg = dark ? cat.bgDark : cat.bgLight;
          return `
            <button type="button" class="inv-cat-card" data-inv-action="pick-category" data-cat-id="${esc(cat.id)}">
              <div class="inv-cat-circle" style="background:${bg};border-color:${cat.color};color:${cat.color};">
                <span>${cat.icon}</span>
              </div>
              <div class="inv-cat-title">${esc(cat.label)}</div>
              <div class="inv-cat-stats">${catItems.length} artículo${catItems.length === 1 ? '' : 's'}</div>
            </button>
          `;
        }).join('')}
        ${
          access.canAccessConsumableLists
            ? `<button type="button" class="inv-cat-card is-consumables-entry" data-inv-action="open-consumable-lists">
                <div class="inv-cat-circle" style="background:${dark ? '#14532D' : '#DCFCE7'};border-color:#15803D;color:#15803D;">
                  <span>📋</span>
                </div>
                <div class="inv-cat-title">Lista de consumibles</div>
                <div class="inv-cat-stats">${visibleListsCount} lista${visibleListsCount === 1 ? '' : 's'} · ${viewableConsumableProjs.length} proy.</div>
              </button>`
            : ''
        }
      </div>
    `;
  }

  return `
    ${cartCtaBar}
    <div class="chips-scroll">
      <button type="button" class="chip ${stockFilter === 'ALL' ? 'selected' : ''}" data-inv-action="set-stock-filter" data-filter="ALL">Todos</button>
      <button type="button" class="chip ${stockFilter === 'CONTROLADO' ? 'selected' : ''}" data-inv-action="set-stock-filter" data-filter="CONTROLADO">🛡️ Controlados</button>
      <button type="button" class="chip ${stockFilter === 'ALERTS' ? 'selected' : ''}" data-inv-action="set-stock-filter" data-filter="ALERTS">🔔 Con alertas</button>
      <button type="button" class="chip ${state.inventoryGroupSimilar !== false ? 'selected' : ''}" data-inv-action="toggle-group-similar">🗂️ Agrupados</button>
    </div>
    <div class="chips-scroll" style="margin-bottom:2px;">
      <button type="button" class="chip ${!selectedCatId ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="">Todas (${items.length})</button>
      ${INVENTORY_CATEGORIES.map((cat) => {
        const count = items.filter((it) => it.category === cat.id).length;
        return `<button type="button" class="chip ${selectedCatId === cat.id ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="${esc(cat.id)}">${cat.icon} ${esc(cat.shortLabel)} (${count})</button>`;
      }).join('')}
    </div>
    ${renderWarehouseCatalogCardsHtml({
      items,
      selectedCatId,
      cleanSearch,
      stockFilter,
      access,
      showWarehouseCentralView: false,
      dark,
      state,
    })}
  `;
}

function renderAlertStripWrapper(items, pendingRequestsCount) {
  return renderWarehouseAlertStripHtml(items, pendingRequestsCount);
}

export function renderInventoryView(state) {
  if (state.showConsumableListsView) {
    return renderConsumableListsView(state);
  }

  const access = resolveInventoryAccessProfile(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const eligibleProjs = eligibleConsumableProjectsForUser(
    state.projects,
    state.capabilities,
    state.userEmail,
    state.userUid
  );
  const showWarehouseCentralView = resolveShowWarehouseCentralView(state, access, eligibleProjs);
  const selectedCat = state.selectedInventoryCategory
    ? inventoryCategoryMeta(state.selectedInventoryCategory)
    : null;
  const totalItems = (state.inventoryItems || []).length;
  const pendingRequestsCount = (state.inventoryRequests || []).filter((r) => r.status === 'PENDING').length;

  if (showWarehouseCentralView) {
    const whTab = state.warehouseSubTab || 'stock';
    const isCatOpen = whTab === 'stock' && !!selectedCat;
    const isRootNav = !!state.capabilities?.hasBodegaNavTab;
    return `
      <div class="list-stack" id="inv-root" style="padding-bottom:68px;">
        <div class="row-between" style="gap:8px;">
          ${
            !isRootNav || isCatOpen
              ? `<button type="button" class="btn btn-tonal btn-sm" data-inv-action="${isCatOpen ? 'pick-category' : 'close-inventory'}" data-cat-id="">
                  ← ${isCatOpen ? 'Categorías' : 'Proyectos'}
                </button>`
              : `<div style="width:24px;"></div>`
          }
          <div style="min-width:0;flex:1;text-align:center;">
            <div style="font-size:15.5px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
              ${isCatOpen ? `${selectedCat.icon} ${esc(selectedCat.label)}` : '📦 Bodega Central'}
            </div>
            <div class="muted" style="font-size:11px;">${totalItems} ítem${totalItems === 1 ? '' : 's'} en catálogo</div>
          </div>
          <button type="button" class="btn btn-primary btn-sm" data-inv-action="add-item">+ Ingreso</button>
        </div>

        ${renderDualModeToggleHtml(access, true)}

        <div class="inv-tabs-3" role="tablist">
          <button type="button" class="inv-tab-btn ${whTab === 'stock' ? 'active' : ''}" data-inv-action="set-wh-tab" data-tab="stock">Stock</button>
          <button type="button" class="inv-tab-btn ${whTab === 'movements' ? 'active' : ''}" data-inv-action="set-wh-tab" data-tab="movements">Movimientos</button>
          <button type="button" class="inv-tab-btn ${whTab === 'requests' ? 'active' : ''}" data-inv-action="set-wh-tab" data-tab="requests">
            Pedidos${pendingRequestsCount > 0 ? ` (${pendingRequestsCount})` : ''}
          </button>
        </div>

        <div class="field" style="margin-bottom:2px;">
          <input class="input" id="inv-search-input" type="search" value="${esc(state.inventorySearch || '')}" placeholder="Buscar por nombre, marca, código o destino..." />
        </div>

        <div id="inv-dynamic-content" class="list-stack">
          ${renderInventoryDynamicContentHtml(state)}
        </div>
      </div>
    `;
  }

  const activeProjects = (state.projects || []).filter((p) => !p.deleted);
  const projectPool = eligibleProjs.length > 0 ? eligibleProjs : activeProjects;
  const selectedProjectId = resolveSelectedProjectId(state, eligibleProjs, activeProjects);
  const projTab = state.projectInvSubTab || 'project';
  const isCatOpen = projTab === 'warehouse' && !!selectedCat;
  const cartCount = (state.inventoryCart || []).length;
  const projItemsCount = selectedProjectId ? (state.projectInventoryByProject?.[selectedProjectId] || []).length : 0;

  const isRootNav = !!state.capabilities?.hasBodegaNavTab;
  return `
    <div class="list-stack" id="inv-root" style="padding-bottom:68px;">
      <div class="row-between" style="gap:8px;">
        ${
          !isRootNav || isCatOpen
            ? `<button type="button" class="btn btn-tonal btn-sm" data-inv-action="${isCatOpen ? 'pick-category' : 'close-inventory'}" data-cat-id="">
                ← ${isCatOpen ? 'Categorías' : 'Proyectos'}
              </button>`
            : `<div style="width:24px;"></div>`
        }
        <div style="min-width:0;flex:1;text-align:center;">
          <div style="font-size:15.5px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
            ${isCatOpen ? `${selectedCat.icon} ${esc(selectedCat.label)}` : '🛠️ Inventario de Proyecto'}
          </div>
          <div class="muted" style="font-size:11px;">${projItemsCount} en proyecto · ${totalItems} en Bodega</div>
        </div>
        ${
          access.canRequestViaCart
            ? `<button type="button" class="btn ${cartCount > 0 ? 'btn-primary' : 'btn-tonal'} btn-sm" data-inv-action="open-cart">🛒 ${cartCount}</button>`
            : `<span style="width:44px;"></span>`
        }
      </div>

      ${renderDualModeToggleHtml(access, false)}

      ${
        projectPool.length > 0 || access.canAccessConsumableLists
          ? `<div class="row-between" style="gap:8px;">
              ${
                projectPool.length > 0
                  ? `<select class="select" id="proj-inv-select" style="flex:1;">
                      ${projectPool
                        .map(
                          (p) => `<option value="${esc(p.id)}" ${p.id === selectedProjectId ? 'selected' : ''}>${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`
                        )
                        .join('')}
                    </select>`
                  : `<span style="flex:1;"></span>`
              }
              ${
                access.canAccessConsumableLists
                  ? `<button type="button" class="btn btn-tonal btn-sm" data-inv-action="open-consumable-lists">📋 Consumibles</button>`
                  : ''
              }
            </div>`
          : ''
      }

      <div class="inv-tabs-3" role="tablist">
        <button type="button" class="inv-tab-btn ${projTab === 'project' ? 'active' : ''}" data-inv-action="set-proj-tab" data-tab="project">En Proyecto</button>
        <button type="button" class="inv-tab-btn ${projTab === 'warehouse' ? 'active' : ''}" data-inv-action="set-proj-tab" data-tab="warehouse">Bodega</button>
        <button type="button" class="inv-tab-btn ${projTab === 'requests' ? 'active' : ''}" data-inv-action="set-proj-tab" data-tab="requests">
          Mis Pedidos${pendingRequestsCount > 0 ? ` (${pendingRequestsCount})` : ''}
        </button>
      </div>

      <div class="field" style="margin-bottom:2px;">
        <input class="input" id="inv-search-input" type="search" value="${esc(state.inventorySearch || '')}" placeholder="Buscar por nombre, marca o código..." />
      </div>

      <div id="inv-dynamic-content" class="list-stack">
        ${renderInventoryDynamicContentHtml(state)}
      </div>
    </div>
  `;
}

export function bindInventoryEvents(root, getState, { setState }) {
  const initialState = getState();
  if (initialState.showConsumableListsView) {
    bindConsumableListsEvents(root, getState, { setState });
    return;
  }

  const invRoot = root.querySelector('#inv-root');
  if (!invRoot) return;

  const searchInput = invRoot.querySelector('#inv-search-input');
  searchInput?.addEventListener('input', () => {
    const state = getState();
    state.inventorySearch = searchInput.value;
    const dynamicEl = invRoot.querySelector('#inv-dynamic-content');
    if (dynamicEl) {
      dynamicEl.innerHTML = renderInventoryDynamicContentHtml(state);
    }
  });

  const projSelect = invRoot.querySelector('#proj-inv-select');
  projSelect?.addEventListener('change', () => {
    setState({ warehouseSelectedProjectId: projSelect.value || null });
  });

  invRoot.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-inv-action]');
    if (!btn) return;
    const state = getState();
    const act = btn.dataset.invAction;
    const access = resolveInventoryAccessProfile(
      state.projects,
      state.capabilities,
      state.userEmail,
      state.userUid
    );
    const activeProjects = (state.projects || []).filter((p) => !p.deleted);
    const eligibleProjs = eligibleConsumableProjectsForUser(
      state.projects,
      state.capabilities,
      state.userEmail,
      state.userUid
    );
    const actorName = state.userDisplayName || state.userEmail || '';

    if (act === 'close-inventory') {
      setState({
        showInventoryView: false,
        showConsumableListsView: false,
        selectedConsumableListId: '',
        selectedInventoryCategory: null,
        inventorySearch: '',
      });
    } else if (act === 'open-consumable-lists') {
      setState({ showConsumableListsView: true, selectedConsumableListId: '' });
    } else if (act === 'set-dual-mode') {
      setState({
        dualInventoryMode: btn.dataset.mode === 'warehouse' ? 'warehouse' : 'project',
        selectedInventoryCategory: null,
        inventorySearch: '',
      });
    } else if (act === 'set-wh-tab') {
      setState({ warehouseSubTab: btn.dataset.tab || 'stock' });
    } else if (act === 'set-proj-tab') {
      setState({ projectInvSubTab: btn.dataset.tab || 'project' });
    } else if (act === 'set-stock-filter') {
      setState({ warehouseStockFilter: btn.dataset.filter || 'ALL' });
    } else if (act === 'set-mov-filter') {
      setState({ warehouseMovementFilter: btn.dataset.filter || 'ALL' });
    } else if (act === 'pick-category') {
      const catId = btn.dataset.catId || null;
      setState({ selectedInventoryCategory: catId });
    } else if (act === 'toggle-group-similar') {
      setState({ inventoryGroupSimilar: state.inventoryGroupSimilar === false });
    } else if (act === 'toggle-inv-group') {
      const key = btn.dataset.groupKey || '';
      if (!key) return;
      const cur = Array.isArray(state.expandedInventoryGroupKeys) ? state.expandedInventoryGroupKeys : [];
      const next = cur.includes(key) ? cur.filter((k) => k !== key) : [...cur, key];
      setState({ expandedInventoryGroupKeys: next });
    } else if (act === 'open-excel-import') {
      if (!access.canEditWarehouse) return;
      openExcelImportFlow({
        actorName,
        existingItemCount: (state.inventoryItems || []).length,
      });
    } else if (act === 'open-excel-export') {
      openInventoryExcelExportModal(state, btn.dataset.projId || '');
    } else if (act === 'open-direct-entry') {
      const allowedProjects = activeProjects.filter((p) =>
        canDirectProjectEntryOnProject(p, state.capabilities, state.userEmail, state.userUid)
      );
      if (!access.canDirectProjectEntry || allowedProjects.length === 0) {
        showToast('Solo Bodeguero, Platinum o Gold en su proyecto pueden registrar ingresos directos.');
        return;
      }
      const targetPid = btn.dataset.projId || state.warehouseSelectedProjectId || '';
      const initialProj = allowedProjects.find((p) => p.id === targetPid) || allowedProjects[0];
      openDirectProjectEntryModal({
        project: initialProj,
        projects: allowedProjects,
        catalogItems: state.inventoryItems || [],
        savedBrands: collectSavedBrandNames(state),
        actorName,
      });
    } else if (act === 'toggle-proj-reconciled') {
      const pid = btn.dataset.pid || '';
      const itemId = btn.dataset.itemId || '';
      const curReconciled = btn.dataset.reconciled === 'true';
      const targetProj = activeProjects.find((p) => p.id === pid);
      if (
        !targetProj ||
        !canDirectProjectEntryOnProject(targetProj, state.capabilities, state.userEmail, state.userUid)
      ) {
        showToast('Solo Bodeguero, Platinum o Gold pueden marcar conciliación.');
        return;
      }
      try {
        await toggleProjectInventoryReconciled(pid, itemId, !curReconciled);
        showToast(!curReconciled ? 'Marcado como conciliado con Bodega' : 'Marcado como pendiente de conciliar');
      } catch (err) {
        showToast(err?.message || 'No se pudo actualizar conciliación');
      }
    } else if (act === 'open-inv-backups') {
      if (!access.canEditWarehouse) return;
      openInventoryBackupsModal(state.inventoryBackups || []);
    } else if (act === 'open-group-assign') {
      if (!access.canEditWarehouse) return;
      openGroupAssignModal(state.inventoryItems || [], collectSavedGroupNames(state));
    } else if (act === 'add-item') {
      if (!access.canEditWarehouse) return;
      openWarehouseItemModal(
        null,
        state.selectedInventoryCategory || 'CONSUMIBLES',
        collectSavedBrandNames(state),
        actorName,
        collectSavedGroupNames(state)
      );
    } else if (act === 'edit-item') {
      if (!access.canEditWarehouse) return;
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (item) {
        openWarehouseItemModal(
          item,
          item.category,
          collectSavedBrandNames(state),
          actorName,
          collectSavedGroupNames(state)
        );
      }
    } else if (act === 'wh-ingreso') {
      if (!access.canRegisterMovements) return;
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (item) openWarehouseIngresoModal(item, actorName);
    } else if (act === 'wh-egreso') {
      if (!access.canRegisterMovements) return;
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (item) openWarehouseEgresoModal(item, activeProjects, actorName);
    } else if (act === 'wh-devolucion-item' || act === 'wh-devolucion-general') {
      if (!access.canRegisterMovements) return;
      const catalogItems = state.inventoryItems || [];
      if (catalogItems.length === 0) {
        showToast('No hay artículos en el catálogo para devolver');
        return;
      }
      const item = act === 'wh-devolucion-item' ? catalogItems.find((x) => x.id === btn.dataset.id) || null : null;
      openWarehouseDevolucionModal({
        initialItem: item,
        catalogItems,
        projectInventoryByProject: state.projectInventoryByProject || {},
        activeProjects,
        actorName,
      });
    } else if (act === 'resolve-request') {
      if (!access.canApproveRequests) return;
      const req = (state.inventoryRequests || []).find((r) => r.id === btn.dataset.reqId);
      if (!req) return;
      const catalogById = new Map((state.inventoryItems || []).map((it) => [it.id, it]));
      openResolveInventoryRequestModal({
        request: req,
        catalogById,
        activeProjects,
        actorName,
        actorRole: state.capabilities?.statusLabel || 'Bodega',
      });
    } else if (act === 'cancel-request') {
      const reqId = btn.dataset.reqId;
      if (!reqId) return;
      try {
        await cancelInventoryCartRequest(reqId);
        showToast('Pedido cancelado');
      } catch (err) {
        showToast(err.message || 'No se pudo cancelar el pedido');
      }
    } else if (act === 'open-cart') {
      if (!access.canRequestViaCart) return;
      const defaultPid = resolveSelectedProjectId(state, eligibleProjs, activeProjects);
      openInventoryCartModal({
        state,
        eligibleProjects: eligibleProjs.length > 0 ? eligibleProjs : activeProjects,
        defaultProjectId: defaultPid,
        setState,
        savedBrands: collectSavedBrandNames(state),
      });
    } else if (act === 'suggest-new-item') {
      if (!access.canRequestViaCart) return;
      openSuggestNewItemModal({
        savedBrands: collectSavedBrandNames(state),
        defaultCategory: state.selectedInventoryCategory || 'CONSUMIBLES',
        state,
        setState,
      });
    } else if (act === 'cart-step') {
      if (!access.canRequestViaCart) return;
      const itemId = btn.dataset.id;
      const delta = Number(btn.dataset.delta || 0);
      if (!itemId || !delta) return;
      const currentCart = Array.isArray(state.inventoryCart) ? [...state.inventoryCart] : [];
      const nextCart = currentCart
        .map((l) =>
          !l.isNewItemRequest && l.inventoryItemId === itemId
            ? { ...l, requestedQty: Math.round(((Number(l.requestedQty) || 0) + delta) * 100) / 100 }
            : l
        )
        .filter((l) => l.requestedQty > 0);
      setState({ inventoryCart: nextCart });
    } else if (act === 'add-to-cart') {
      if (!access.canRequestViaCart) return;
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (!item) return;
      const currentCart = Array.isArray(state.inventoryCart) ? [...state.inventoryCart] : [];
      const idx = currentCart.findIndex((l) => !l.isNewItemRequest && l.inventoryItemId === item.id);
      if (idx >= 0) {
        const nextQty = Math.round(((Number(currentCart[idx].requestedQty) || 0) + 1) * 100) / 100;
        currentCart[idx] = { ...currentCart[idx], requestedQty: nextQty };
      } else {
        currentCart.push({
          id: `line_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
          isNewItemRequest: false,
          inventoryItemId: item.id,
          name: item.name,
          code: item.code || '',
          category: item.category,
          unit: item.unit || 'Unid',
          brand: item.brand || '',
          requestedQty: 1,
          approvedQty: 0,
          notes: '',
        });
      }
      setState({ inventoryCart: currentCart.slice(0, 50) });
      showToast(`"${item.name}" agregado al carrito`);
    } else if (act === 'delete-item') {
      if (!access.canEditWarehouse) return;
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (!item) return;
      openModal(
        'Eliminar artículo',
        `<div class="list-stack">
          <p style="margin:0;">¿Eliminar <strong>${esc(item.name)}</strong> del catálogo de Bodega?</p>
          <div class="row-between" style="gap:10px;">
            <button type="button" class="btn btn-secondary" style="flex:1;" id="inv-del-cancel">Cancelar</button>
            <button type="button" class="btn btn-danger" style="flex:1;" id="inv-del-confirm">Eliminar</button>
          </div>
        </div>`,
        (body, close) => {
          body.querySelector('#inv-del-cancel').onclick = close;
          body.querySelector('#inv-del-confirm').onclick = async () => {
            try {
              await deleteInventoryItem(item.id);
              close();
              showToast('Artículo eliminado');
            } catch (err) {
              showToast(err.message || 'No se pudo eliminar');
            }
          };
        }
      );
    }
  });
}
