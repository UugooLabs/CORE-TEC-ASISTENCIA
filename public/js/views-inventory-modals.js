import {
  INVENTORY_AREAS,
  INVENTORY_CATEGORIES,
  INVENTORY_CONDITIONS,
  INVENTORY_CONTROL_REASONS,
  INVENTORY_CONTROL_TYPES,
  INVENTORY_UNITS,
  formatInventoryQty,
  inventoryAreaMeta,
  inventoryCategoryMeta,
  inventoryCategorySupportsCondition,
  inventoryConditionMeta,
  inventoryControlTypeMeta,
  inventoryUnitMeta,
} from './models.js';
import { parseInventoryExcelBuffer } from './inventory-excel.js';
import {
  assignInventoryItemsGroup,
  importExcelInventoryWithBackup,
  registerWarehouseDevolucion,
  registerWarehouseEgreso,
  registerWarehouseIngreso,
  resolveInventoryCartRequest,
  restoreInventoryBackup,
  saveInventoryItem,
  submitInventoryCartRequest,
} from './repository.js';
import { compressImageToDataUrl, esc, openModal, showToast } from './ui-helpers.js';

export function openWarehouseItemModal(
  existingItem = null,
  defaultCategory = 'CONSUMIBLES',
  savedBrands = [],
  actorName = '',
  existingGroups = []
) {
  const isEdit = !!existingItem?.id;
  let currentPhotoUrl = existingItem?.photoUrl || '';
  const initialCat = inventoryCategoryMeta(existingItem?.category || defaultCategory).id;
  const initialUnit = inventoryUnitMeta(existingItem?.unit).id;
  const initialArea = inventoryAreaMeta(existingItem?.area).id;
  const initialCond = inventoryConditionMeta(existingItem?.condition, initialCat)?.id || 'BUENO';
  const initialCtrl = inventoryControlTypeMeta(existingItem?.controlType).id;
  const initialReason = String(existingItem?.controlReason || (initialCtrl === 'CONTROLADO' ? 'BOTH' : '')).toUpperCase();
  const initialAlertDays = Number.isFinite(Number(existingItem?.expiryAlertDays))
    ? Math.max(1, Math.min(365, Math.round(Number(existingItem.expiryAlertDays))))
    : 30;

  openModal(
    isEdit ? 'Editar ítem de Bodega' : 'Nuevo ítem · Ingreso a Bodega',
    `<form id="inv-item-form" class="list-stack">
      <div class="field">
        <label>Nombre *</label>
        <input class="input" id="inv-name" required maxlength="80" value="${esc(existingItem?.name || '')}" placeholder="Ej. Resina Epóxica / Guantes" />
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Código del ítem</label>
          <input class="input" id="inv-code" maxlength="40" value="${esc(existingItem?.code || '')}" placeholder="Ej. BOD-042" />
        </div>
        <div class="field">
          <label>${isEdit ? 'Cantidad actual *' : 'Ingreso inicial *'}</label>
          <input class="input" id="inv-qty" type="number" step="0.01" min="0" max="1000000" required value="${existingItem ? Math.max(0, Number(existingItem.quantity) || 0) : 1}" />
        </div>
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Stock mínimo alerta</label>
          <input class="input" id="inv-min-stock" type="number" step="0.01" min="0" max="1000000" value="${Math.max(0, Number(existingItem?.minStock) || 0)}" />
        </div>
        <div class="field">
          <label>Categoría *</label>
          <select class="select" id="inv-cat">
            ${INVENTORY_CATEGORIES.map(
              (cat) => `<option value="${esc(cat.id)}" ${cat.id === initialCat ? 'selected' : ''}>${cat.icon} ${esc(cat.label)}</option>`
            ).join('')}
          </select>
        </div>
      </div>

      <div class="field" id="inv-condition-wrap" style="${inventoryCategorySupportsCondition(initialCat) ? '' : 'display:none;'}">
        <label>Estado físico</label>
        <select class="select" id="inv-condition">
          ${INVENTORY_CONDITIONS.map(
            (c) => `<option value="${esc(c.id)}" ${c.id === initialCond ? 'selected' : ''}>${esc(c.label)}</option>`
          ).join('')}
        </select>
      </div>
      <div class="notice-box notice-box-warn" id="inv-condition-none-note" style="${inventoryCategorySupportsCondition(initialCat) ? 'display:none;' : ''}">
        Los consumibles no llevan estado físico (Nuevo/Bueno/Dañado).
      </div>

      <div class="grid-2">
        <div class="field">
          <label>Tipo de control</label>
          <select class="select" id="inv-control-type">
            ${INVENTORY_CONTROL_TYPES.map(
              (ct) => `<option value="${esc(ct.id)}" ${ct.id === initialCtrl ? 'selected' : ''}>${esc(ct.label)}</option>`
            ).join('')}
          </select>
        </div>
        <div class="field" id="inv-control-reason-wrap" style="${initialCtrl === 'CONTROLADO' ? '' : 'display:none;'}">
          <label>Motivo control</label>
          <select class="select" id="inv-control-reason">
            ${INVENTORY_CONTROL_REASONS.filter((r) => r.id !== '').map(
              (r) => `<option value="${esc(r.id)}" ${r.id === initialReason ? 'selected' : ''}>${esc(r.label)}</option>`
            ).join('')}
          </select>
        </div>
      </div>

      <div class="grid-2">
        <div class="field">
          <label>Unidad de Medida *</label>
          <select class="select" id="inv-unit">
            ${INVENTORY_UNITS.map(
              (u) => `<option value="${esc(u.id)}" ${u.id === initialUnit ? 'selected' : ''}>${esc(u.label)}</option>`
            ).join('')}
          </select>
        </div>
        <div class="field">
          <label>Área *</label>
          <select class="select" id="inv-area">
            ${INVENTORY_AREAS.map(
              (a) => `<option value="${esc(a.id)}" ${a.id === initialArea ? 'selected' : ''}>${esc(a.label)}</option>`
            ).join('')}
          </select>
        </div>
      </div>

      <div class="field">
        <label>Marca</label>
        <input class="input" id="inv-brand" maxlength="60" value="${esc(existingItem?.brand || '')}" placeholder="Ej. 3M, Sika, Petzl..." />
        ${
          savedBrands.length > 0
            ? `<div class="chips-scroll" style="margin-top:6px;" id="inv-brand-chips">
                ${savedBrands
                  .map(
                    (b) => `<button type="button" class="chip ${String(existingItem?.brand || '').trim().toLowerCase() === b.toLowerCase() ? 'selected' : ''}" data-brand-pick="${esc(b)}">${esc(b)}</button>`
                  )
                  .join('')}
              </div>`
            : ''
        }
      </div>

      <div class="grid-2">
        <div class="field">
          <label>Ubicación en Bodega</label>
          <input class="input" id="inv-location" maxlength="60" value="${esc(existingItem?.location || '')}" placeholder="Ej. A3, 2A, C4" />
        </div>
        <div class="field">
          <label>Grupo similares (opc.)</label>
          <input class="input" id="inv-group" maxlength="80" value="${esc(existingItem?.groupName || '')}" placeholder="Ej. Mosquetones" />
        </div>
      </div>
      ${
        existingGroups.length > 0
          ? `<div class="chips-scroll" style="margin-top:-6px;" id="inv-group-chips">
              ${existingGroups
                .map(
                  (g) => `<button type="button" class="chip ${String(existingItem?.groupName || '').trim().toLowerCase() === g.toLowerCase() ? 'selected' : ''}" data-group-pick="${esc(g)}">🗂️ ${esc(g)}</button>`
                )
                .join('')}
            </div>`
          : ''
      }

      <div class="grid-2">
        <div class="field">
          <label>Fecha fábrica (opc.)</label>
          <input class="input" id="inv-mfg-date" type="date" value="${esc(existingItem?.manufacturingDate || '')}" />
        </div>
        <div class="field">
          <label>Vencimiento (opc.)</label>
          <input class="input" id="inv-exp-date" type="date" value="${esc(existingItem?.expiryDate || '')}" />
        </div>
      </div>

      <div class="field" id="inv-alert-days-wrap" style="${existingItem?.expiryDate ? '' : 'display:none;'}">
        <label>Días aviso antes de vencer</label>
        <input class="input" id="inv-alert-days" type="number" min="1" max="365" value="${initialAlertDays}" />
      </div>

      <div class="card-subtle">
        <div style="font-size:12.5px;font-weight:700;margin-bottom:6px;">Foto del artículo</div>
        <div style="display:flex;align-items:center;gap:10px;">
          <div id="inv-photo-preview" class="inv-modal-preview">
            ${currentPhotoUrl ? `<img src="${esc(currentPhotoUrl)}" alt="Vista previa" />` : `<span class="muted">Sin foto</span>`}
          </div>
          <div class="list-stack" style="flex:1;">
            <label class="btn btn-tonal btn-sm" style="cursor:pointer;">
              📷 Elegir foto
              <input type="file" accept="image/*" id="inv-photo-file" style="display:none;" />
            </label>
            <button type="button" class="btn btn-secondary btn-sm" id="inv-photo-clear" ${currentPhotoUrl ? '' : 'style="display:none;"'}>Quitar foto</button>
          </div>
        </div>
      </div>

      <div class="field">
        <label>Notas (opcional)</label>
        <input class="input" id="inv-notes" maxlength="200" value="${esc(existingItem?.notes || '')}" placeholder="Ubicación, talla o detalle..." />
      </div>

      <button class="btn btn-primary btn-block" type="submit" id="inv-submit-btn">
        ${isEdit ? 'Guardar cambios' : 'Registrar ingreso'}
      </button>
    </form>`,
    (body, close) => {
      const catSelect = body.querySelector('#inv-cat');
      const condWrap = body.querySelector('#inv-condition-wrap');
      const condNoneNote = body.querySelector('#inv-condition-none-note');
      const ctrlSelect = body.querySelector('#inv-control-type');
      const ctrlReasonWrap = body.querySelector('#inv-control-reason-wrap');
      const expInput = body.querySelector('#inv-exp-date');
      const alertDaysWrap = body.querySelector('#inv-alert-days-wrap');

      catSelect?.addEventListener('change', () => {
        const supports = inventoryCategorySupportsCondition(catSelect.value);
        condWrap.style.display = supports ? '' : 'none';
        condNoneNote.style.display = supports ? 'none' : '';
      });
      ctrlSelect?.addEventListener('change', () => {
        ctrlReasonWrap.style.display = ctrlSelect.value === 'CONTROLADO' ? '' : 'none';
      });
      expInput?.addEventListener('change', () => {
        alertDaysWrap.style.display = expInput.value ? '' : 'none';
      });

      const previewEl = body.querySelector('#inv-photo-preview');
      const clearPhotoBtn = body.querySelector('#inv-photo-clear');
      const fileInput = body.querySelector('#inv-photo-file');
      const brandInput = body.querySelector('#inv-brand');
      const brandChips = body.querySelector('#inv-brand-chips');
      const groupInput = body.querySelector('#inv-group');
      const groupChips = body.querySelector('#inv-group-chips');

      brandChips?.addEventListener('click', (ev) => {
        const chip = ev.target.closest('[data-brand-pick]');
        if (!chip) return;
        brandInput.value = chip.dataset.brandPick || '';
        brandChips.querySelectorAll('.chip').forEach((el) => el.classList.remove('selected'));
        chip.classList.add('selected');
      });

      groupChips?.addEventListener('click', (ev) => {
        const chip = ev.target.closest('[data-group-pick]');
        if (!chip) return;
        groupInput.value = chip.dataset.groupPick || '';
        groupChips.querySelectorAll('.chip').forEach((el) => el.classList.remove('selected'));
        chip.classList.add('selected');
      });

      const refreshPreview = () => {
        previewEl.innerHTML = currentPhotoUrl
          ? `<img src="${esc(currentPhotoUrl)}" alt="Vista previa" />`
          : `<span class="muted">Sin foto</span>`;
        clearPhotoBtn.style.display = currentPhotoUrl ? 'inline-flex' : 'none';
      };

      fileInput?.addEventListener('change', async (ev) => {
        const file = ev.target.files?.[0];
        if (!file) return;
        try {
          currentPhotoUrl = await compressImageToDataUrl(file, 420, 260000);
          refreshPreview();
        } catch (err) {
          showToast(err.message || 'No se pudo procesar la foto');
        } finally {
          ev.target.value = '';
        }
      });

      clearPhotoBtn?.addEventListener('click', () => {
        currentPhotoUrl = '';
        refreshPreview();
      });

      body.querySelector('#inv-item-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#inv-submit-btn');
        btn.disabled = true;
        btn.textContent = 'Guardando...';
        try {
          const catVal = catSelect.value;
          const ctrlVal = ctrlSelect.value;
          await saveInventoryItem({
            id: existingItem?.id || '',
            name: body.querySelector('#inv-name').value,
            code: body.querySelector('#inv-code').value,
            category: catVal,
            quantity: Number(body.querySelector('#inv-qty').value || 0),
            minStock: Number(body.querySelector('#inv-min-stock').value || 0),
            unit: body.querySelector('#inv-unit').value,
            brand: body.querySelector('#inv-brand').value,
            area: body.querySelector('#inv-area').value,
            location: body.querySelector('#inv-location').value,
            groupName: body.querySelector('#inv-group').value,
            condition: inventoryCategorySupportsCondition(catVal) ? body.querySelector('#inv-condition').value : '',
            controlType: ctrlVal,
            controlReason: ctrlVal === 'CONTROLADO' ? body.querySelector('#inv-control-reason').value : '',
            manufacturingDate: body.querySelector('#inv-mfg-date').value,
            expiryDate: body.querySelector('#inv-exp-date').value,
            expiryAlertDays: Number(body.querySelector('#inv-alert-days').value || 30),
            photoUrl: currentPhotoUrl,
            notes: body.querySelector('#inv-notes').value,
            actorName,
          });
          close();
          showToast(isEdit ? 'Ítem actualizado' : 'Ingreso registrado en Bodega');
        } catch (err) {
          showToast(err.message || 'Error al guardar ítem');
          btn.disabled = false;
          btn.textContent = isEdit ? 'Guardar cambios' : 'Registrar ingreso';
        }
      };
    }
  );
}

export function openWarehouseIngresoModal(item, actorName = '') {
  const unitMeta = inventoryUnitMeta(item.unit);
  const supportsCond = inventoryCategorySupportsCondition(item.category);
  const currentCond = inventoryConditionMeta(item.condition, item.category)?.id || 'BUENO';

  openModal(
    `Ingreso a Bodega · ${item.name}`,
    `<form id="wh-ingreso-form" class="list-stack">
      <div class="muted">Stock actual: <strong>${formatInventoryQty(item.quantity)} ${esc(unitMeta.shortLabel)}</strong></div>
      <div class="field">
        <label>Cantidad que ingresa (${esc(unitMeta.shortLabel)}) *</label>
        <input class="input" id="wh-ing-qty" type="number" step="0.01" min="0.01" max="1000000" required value="1" />
      </div>
      ${
        supportsCond
          ? `<div class="field">
              <label>Estado físico</label>
              <select class="select" id="wh-ing-cond">
                ${INVENTORY_CONDITIONS.map(
                  (c) => `<option value="${esc(c.id)}" ${c.id === currentCond ? 'selected' : ''}>${esc(c.label)}</option>`
                ).join('')}
              </select>
            </div>`
          : ''
      }
      <div class="field">
        <label>Nota / Guía (opcional)</label>
        <input class="input" id="wh-ing-notes" maxlength="200" placeholder="Ej. Compra factura #123" />
      </div>
      <button class="btn btn-primary btn-block" type="submit" id="wh-ing-submit">Confirmar ingreso</button>
    </form>`,
    (body, close) => {
      body.querySelector('#wh-ingreso-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#wh-ing-submit');
        btn.disabled = true;
        btn.textContent = 'Registrando...';
        try {
          await registerWarehouseIngreso({
            item,
            addQuantity: Number(body.querySelector('#wh-ing-qty').value || 0),
            newCondition: supportsCond ? body.querySelector('#wh-ing-cond').value : null,
            notes: body.querySelector('#wh-ing-notes').value,
            actorName,
          });
          close();
          showToast('Ingreso registrado en Bodega');
        } catch (err) {
          showToast(err.message || 'No se pudo registrar ingreso');
          btn.disabled = false;
          btn.textContent = 'Confirmar ingreso';
        }
      };
    }
  );
}

export function openWarehouseEgresoModal(item, activeProjects = [], actorName = '') {
  const unitMeta = inventoryUnitMeta(item.unit);
  const hasProjs = activeProjects.length > 0;
  openModal(
    `Egreso de Bodega · ${item.name}`,
    `<form id="wh-egreso-form" class="list-stack">
      <div class="muted">Disponible en Bodega: <strong>${formatInventoryQty(item.quantity)} ${esc(unitMeta.shortLabel)}</strong></div>
      <div class="field">
        <label>Tipo de destino *</label>
        <select class="select" id="wh-egr-dest-type">
          ${hasProjs ? `<option value="PROYECTO" selected>Hacia Proyecto</option>` : ''}
          <option value="OTRO" ${!hasProjs ? 'selected' : ''}>Otro destino</option>
        </select>
      </div>
      <div class="field" id="wh-egr-proj-wrap" style="${hasProjs ? '' : 'display:none;'}">
        <label>Proyecto destino *</label>
        <select class="select" id="wh-egr-proj">
          ${activeProjects
            .map((p) => `<option value="${esc(p.id)}">${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`)
            .join('')}
        </select>
      </div>
      <div class="field" id="wh-egr-other-wrap" style="${hasProjs ? 'display:none;' : ''}">
        <label>Detalle destino *</label>
        <input class="input" id="wh-egr-detail" maxlength="120" placeholder="Ej. Taller externo / Prueba" />
      </div>
      <div class="field">
        <label>Cantidad a egresar (${esc(unitMeta.shortLabel)}) *</label>
        <input class="input" id="wh-egr-qty" type="number" step="0.01" min="0.01" max="${Math.max(0.01, Number(item.quantity) || 0)}" required value="1" />
      </div>
      <div class="field">
        <label>Observación (opcional)</label>
        <input class="input" id="wh-egr-notes" maxlength="200" placeholder="Ej. Despacho cuadrilla turno A" />
      </div>
      <button class="btn btn-primary btn-block" type="submit" id="wh-egr-submit">Confirmar egreso</button>
    </form>`,
    (body, close) => {
      const destSelect = body.querySelector('#wh-egr-dest-type');
      const projWrap = body.querySelector('#wh-egr-proj-wrap');
      const otherWrap = body.querySelector('#wh-egr-other-wrap');
      destSelect?.addEventListener('change', () => {
        const isProj = destSelect.value === 'PROYECTO';
        projWrap.style.display = isProj ? '' : 'none';
        otherWrap.style.display = isProj ? 'none' : '';
      });
      body.querySelector('#wh-egreso-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#wh-egr-submit');
        btn.disabled = true;
        btn.textContent = 'Procesando...';
        try {
          const destType = destSelect.value;
          const projId = body.querySelector('#wh-egr-proj')?.value || '';
          const project = destType === 'PROYECTO' ? activeProjects.find((p) => p.id === projId) || null : null;
          await registerWarehouseEgreso({
            item,
            project,
            destinationType: destType,
            destinationDetail: body.querySelector('#wh-egr-detail').value,
            outQuantity: Number(body.querySelector('#wh-egr-qty').value || 0),
            notes: body.querySelector('#wh-egr-notes').value,
            actorName,
          });
          close();
          showToast('Egreso registrado correctamente');
        } catch (err) {
          showToast(err.message || 'No se pudo registrar egreso');
          btn.disabled = false;
          btn.textContent = 'Confirmar egreso';
        }
      };
    }
  );
}

export function openWarehouseDevolucionModal({
  initialItem = null,
  catalogItems = [],
  projectInventoryByProject = {},
  activeProjects = [],
  actorName = '',
}) {
  const firstItem = initialItem || catalogItems[0] || null;
  const firstCat = firstItem?.category || 'HERRAMIENTAS';
  const supportsCondInitial = inventoryCategorySupportsCondition(firstCat);
  const initialCond = inventoryConditionMeta(firstItem?.condition, firstCat)?.id || 'BUENO';

  openModal(
    'Registrar devolución',
    `<form id="wh-dev-form" class="list-stack">
      <div class="field">
        <label>Artículo *</label>
        <select class="select" id="wh-dev-item">
          ${catalogItems
            .map(
              (it) => `<option value="${esc(it.id)}" ${it.id === firstItem?.id ? 'selected' : ''}>${esc(it.name)}${it.code ? ` (${esc(it.code)})` : ''}</option>`
            )
            .join('')}
        </select>
      </div>
      <div class="field">
        <label>Destino de la devolución *</label>
        <select class="select" id="wh-dev-target">
          <option value="BODEGA" selected>Vuelve a Bodega</option>
          ${activeProjects.length > 0 ? `<option value="PROYECTO">Queda en Proyecto</option>` : ''}
        </select>
      </div>
      ${
        activeProjects.length > 0
          ? `<div class="field">
              <label id="wh-dev-proj-label">Proyecto de origen / destino</label>
              <select class="select" id="wh-dev-proj">
                ${activeProjects
                  .map((p) => `<option value="${esc(p.id)}">${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`)
                  .join('')}
              </select>
            </div>`
          : ''
      }
      <div class="field">
        <label>Cantidad devuelta *</label>
        <input class="input" id="wh-dev-qty" type="number" step="0.01" min="0.01" max="1000000" required value="1" />
      </div>
      <div class="field" id="wh-dev-cond-wrap" style="${supportsCondInitial ? '' : 'display:none;'}">
        <label>Estado físico al devolver</label>
        <select class="select" id="wh-dev-cond">
          ${INVENTORY_CONDITIONS.map(
            (c) => `<option value="${esc(c.id)}" ${c.id === initialCond ? 'selected' : ''}>${esc(c.label)}</option>`
          ).join('')}
        </select>
      </div>
      <div class="field">
        <label>Observación (opcional)</label>
        <input class="input" id="wh-dev-notes" maxlength="200" placeholder="Ej. Requiere revisión o limpieza" />
      </div>
      <button class="btn btn-primary btn-block" type="submit" id="wh-dev-submit">Confirmar devolución</button>
    </form>`,
    (body, close) => {
      const itemSelect = body.querySelector('#wh-dev-item');
      const condWrap = body.querySelector('#wh-dev-cond-wrap');
      itemSelect?.addEventListener('change', () => {
        const chosen = catalogItems.find((x) => x.id === itemSelect.value);
        condWrap.style.display = inventoryCategorySupportsCondition(chosen?.category) ? '' : 'none';
      });
      body.querySelector('#wh-dev-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#wh-dev-submit');
        btn.disabled = true;
        btn.textContent = 'Registrando...';
        try {
          const item = catalogItems.find((x) => x.id === itemSelect.value) || initialItem;
          const projId = body.querySelector('#wh-dev-proj')?.value || '';
          const project = activeProjects.find((p) => p.id === projId) || null;
          const projInvList = projId ? projectInventoryByProject[projId] || [] : [];
          const projInvItem = projInvList.find((pi) => pi.inventoryItemId === item?.id) || null;
          const supportsCond = inventoryCategorySupportsCondition(item?.category);
          await registerWarehouseDevolucion({
            item,
            project,
            projectInvItem,
            returnQuantity: Number(body.querySelector('#wh-dev-qty').value || 0),
            returnToTarget: body.querySelector('#wh-dev-target').value,
            newCondition: supportsCond ? body.querySelector('#wh-dev-cond').value : null,
            notes: body.querySelector('#wh-dev-notes').value,
            actorName,
          });
          close();
          showToast('Devolución registrada');
        } catch (err) {
          showToast(err.message || 'No se pudo registrar devolución');
          btn.disabled = false;
          btn.textContent = 'Confirmar devolución';
        }
      };
    }
  );
}

export function openResolveInventoryRequestModal({
  request,
  catalogById,
  activeProjects,
  actorName = '',
  actorRole = '',
}) {
  const lines = Array.isArray(request.lines) ? request.lines : [];
  openModal(
    `Revisar pedido · ${request.projectName || 'Proyecto'}`,
    `<div class="list-stack">
      <div class="muted" style="font-size:12px;">
        Solicitante: <strong>${esc(request.requesterName || request.requesterEmail)}</strong>
        ${request.turbineNumber ? ` · WTG ${esc(request.turbineNumber)}` : ''}
      </div>
      ${lines
        .map((line) => {
          const catItem = !line.isNewItemRequest ? catalogById.get(line.inventoryItemId) : null;
          const unitMeta = inventoryUnitMeta(line.unit);
          const suggested = catItem ? Math.min(Number(line.requestedQty) || 0, Math.max(0, Number(catItem.quantity) || 0)) : Number(line.requestedQty) || 0;
          return `
            <div class="card-subtle list-stack" style="gap:6px;">
              <div class="row-between">
                <strong style="font-size:13.5px;">${line.isNewItemRequest ? '🆕 ' : ''}${esc(line.name)}</strong>
                <span class="muted" style="font-size:11.5px;">Ped: ${formatInventoryQty(line.requestedQty)} ${esc(unitMeta.shortLabel)}</span>
              </div>
              <div class="muted" style="font-size:11px;">
                ${catItem ? `Stock en Bodega: ${formatInventoryQty(catItem.quantity)} ${esc(unitMeta.shortLabel)}` : 'Ítem nuevo sugerido para alta en Bodega'}
              </div>
              <div class="field" style="margin-bottom:0;">
                <label>Cantidad a despachar (${esc(unitMeta.shortLabel)})</label>
                <input class="input" type="number" step="0.01" min="0" max="1000000" data-req-line-qty="${esc(line.id)}" value="${Math.max(0, Math.round(suggested * 100) / 100)}" />
              </div>
            </div>
          `;
        })
        .join('')}
      <div class="field">
        <label>Nota de despacho / motivo</label>
        <input class="input" id="wh-req-res-note" maxlength="280" placeholder="Opcional al despachar; recomendado si rechaza" />
      </div>
      <div class="modal-actions-2">
        <button type="button" class="btn btn-danger" id="wh-req-reject-btn">Rechazar</button>
        <button type="button" class="btn btn-primary" id="wh-req-approve-btn">Aprobar y despachar</button>
      </div>
    </div>`,
    (body, close) => {
      const approveBtn = body.querySelector('#wh-req-approve-btn');
      const rejectBtn = body.querySelector('#wh-req-reject-btn');
      const noteInput = body.querySelector('#wh-req-res-note');

      approveBtn.onclick = async () => {
        approveBtn.disabled = true;
        rejectBtn.disabled = true;
        approveBtn.textContent = 'Despachando...';
        try {
          const approvedQtyByLineId = {};
          body.querySelectorAll('[data-req-line-qty]').forEach((inp) => {
            approvedQtyByLineId[inp.dataset.reqLineQty] = Number(inp.value || 0);
          });
          await resolveInventoryCartRequest({
            request,
            approvedQtyByLineId,
            rejectRequest: false,
            resolutionNote: noteInput.value,
            actorName,
            actorRole,
            currentCatalog: [...catalogById.values()],
            activeProjects,
          });
          close();
          showToast('Solicitud aprobada y despachada');
        } catch (err) {
          showToast(err.message || 'No se pudo despachar');
          approveBtn.disabled = false;
          rejectBtn.disabled = false;
          approveBtn.textContent = 'Aprobar y despachar';
        }
      };

      rejectBtn.onclick = async () => {
        approveBtn.disabled = true;
        rejectBtn.disabled = true;
        rejectBtn.textContent = 'Rechazando...';
        try {
          await resolveInventoryCartRequest({
            request,
            approvedQtyByLineId: {},
            rejectRequest: true,
            resolutionNote: noteInput.value,
            actorName,
            actorRole,
            currentCatalog: [...catalogById.values()],
            activeProjects,
          });
          close();
          showToast('Solicitud rechazada');
        } catch (err) {
          showToast(err.message || 'No se pudo rechazar');
          approveBtn.disabled = false;
          rejectBtn.disabled = false;
          rejectBtn.textContent = 'Rechazar';
        }
      };
    }
  );
}

export function openInventoryCartModal({ state, eligibleProjects, defaultProjectId, setState, savedBrands = [] }) {
  const cart = Array.isArray(state.inventoryCart) ? [...state.inventoryCart] : [];
  openModal(
    `Carrito de pedido (${cart.length})`,
    `<div class="list-stack" id="inv-cart-modal-body">
      ${
        cart.length === 0
          ? `<div class="list-stack" style="padding:10px 4px;">
              <div class="muted" style="text-align:center;padding:8px;">Tu carrito está vacío. Agrega artículos desde el catálogo de Bodega o solicita un ítem nuevo que no exista todavía.</div>
              <button type="button" class="btn btn-primary btn-block" id="cart-empty-go-catalog">📦 Ir al catálogo de Bodega</button>
              <button type="button" class="btn btn-tonal btn-block" id="cart-empty-suggest-new">🆕 Solicitar ítem nuevo</button>
            </div>`
          : `<form id="inv-cart-form" class="list-stack">
              <div class="field">
                <label>Proyecto destino *</label>
                <select class="select" id="cart-proj-id" required>
                  ${eligibleProjects
                    .map(
                      (p) => `<option value="${esc(p.id)}" ${p.id === defaultProjectId ? 'selected' : ''}>${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`
                    )
                    .join('')}
                </select>
              </div>
              <div class="list-stack" id="cart-lines-wrap"></div>
              <div class="grid-2">
                <div class="field">
                  <label>N° Turbina (opc.)</label>
                  <input class="input" id="cart-turbine" maxlength="60" placeholder="Ej. WTG-04" />
                </div>
                <div class="field">
                  <label>Notas (opc.)</label>
                  <input class="input" id="cart-notes" maxlength="240" placeholder="Turno o urgencia" />
                </div>
              </div>
              <div class="modal-actions-2">
                <button type="button" class="btn btn-secondary" id="cart-clear-btn">Vaciar</button>
                <button type="submit" class="btn btn-primary" id="cart-submit-btn">Enviar pedido</button>
              </div>
            </form>`
      }
    </div>`,
    (body, close) => {
      if (cart.length === 0) {
        body.querySelector('#cart-empty-go-catalog')?.addEventListener('click', () => {
          close();
          setState({
            dualInventoryMode: 'project',
            projectInvSubTab: 'warehouse',
            showConsumableListsView: false,
          });
        });
        body.querySelector('#cart-empty-suggest-new')?.addEventListener('click', () => {
          close();
          openSuggestNewItemModal({
            savedBrands,
            defaultCategory: state.selectedInventoryCategory || 'CONSUMIBLES',
            state,
            setState,
          });
        });
        return;
      }
      const linesWrap = body.querySelector('#cart-lines-wrap');

      const renderLines = () => {
        const current = Array.isArray(state.inventoryCart) ? state.inventoryCart : [];
        if (current.length === 0) {
          close();
          return;
        }
        linesWrap.innerHTML = current
          .map((line) => {
            const unitMeta = inventoryUnitMeta(line.unit);
            return `
              <div class="card-subtle row-between" style="gap:8px;">
                <div style="min-width:0;flex:1;">
                  <div style="font-size:13px;font-weight:800;">${line.isNewItemRequest ? '🆕 ' : ''}${esc(line.name)}</div>
                  <div class="muted" style="font-size:11px;">${esc(unitMeta.label)}</div>
                </div>
                <div style="display:flex;align-items:center;gap:4px;">
                  <button type="button" class="inv-step-btn" data-cart-step="-1" data-line-id="${esc(line.id)}">−</button>
                  <strong style="min-width:28px;text-align:center;font-size:13px;">${formatInventoryQty(line.requestedQty)}</strong>
                  <button type="button" class="inv-step-btn" data-cart-step="1" data-line-id="${esc(line.id)}">+</button>
                  <button type="button" class="btn btn-secondary btn-sm" data-cart-rm="${esc(line.id)}" aria-label="Quitar">🗑️</button>
                </div>
              </div>
            `;
          })
          .join('');
      };

      linesWrap.addEventListener('click', (ev) => {
        const stepBtn = ev.target.closest('[data-cart-step]');
        if (stepBtn) {
          const lineId = stepBtn.dataset.lineId;
          const delta = Number(stepBtn.dataset.cartStep || 0);
          const next = (state.inventoryCart || [])
            .map((l) =>
              l.id === lineId
                ? { ...l, requestedQty: Math.round(((Number(l.requestedQty) || 0) + delta) * 100) / 100 }
                : l
            )
            .filter((l) => l.requestedQty > 0);
          setState({ inventoryCart: next });
          renderLines();
          return;
        }
        const rmBtn = ev.target.closest('[data-cart-rm]');
        if (rmBtn) {
          const lineId = rmBtn.dataset.cartRm;
          const next = (state.inventoryCart || []).filter((l) => l.id !== lineId);
          setState({ inventoryCart: next });
          renderLines();
        }
      });

      body.querySelector('#cart-clear-btn').onclick = () => {
        setState({ inventoryCart: [] });
        close();
        showToast('Carrito vaciado');
      };

      body.querySelector('#inv-cart-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#cart-submit-btn');
        btn.disabled = true;
        btn.textContent = 'Enviando...';
        try {
          const pid = body.querySelector('#cart-proj-id').value;
          const project = eligibleProjects.find((p) => p.id === pid);
          await submitInventoryCartRequest({
            project,
            turbineNumber: body.querySelector('#cart-turbine').value,
            lines: state.inventoryCart || [],
            notes: body.querySelector('#cart-notes').value,
            requesterName: state.userDisplayName || state.userEmail,
            requesterRole: state.capabilities?.statusLabel || 'Proyecto',
          });
          setState({ inventoryCart: [], projectInvSubTab: 'requests' });
          close();
          showToast('Solicitud enviada a Bodega');
        } catch (err) {
          showToast(err.message || 'No se pudo enviar la solicitud');
          btn.disabled = false;
          btn.textContent = 'Enviar pedido';
        }
      };

      renderLines();
    }
  );
}

export function openSuggestNewItemModal({ savedBrands = [], defaultCategory = 'CONSUMIBLES', state, setState }) {
  openModal(
    'Solicitar ítem nuevo a Bodega',
    `<form id="suggest-new-item-form" class="list-stack">
      <div class="muted" style="font-size:12px;">
        Si el artículo aún no existe en Bodega, agrégalo al carrito para que el Bodeguero lo cree y despache.
      </div>
      <div class="field">
        <label>Nombre del ítem *</label>
        <input class="input" id="sug-name" required maxlength="80" placeholder="Ej. Cinta teflón 25mm" />
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Cantidad *</label>
          <input class="input" id="sug-qty" type="number" step="0.01" min="0.01" max="1000000" required value="1" />
        </div>
        <div class="field">
          <label>Código / Ref.</label>
          <input class="input" id="sug-code" maxlength="40" placeholder="Opcional" />
        </div>
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Categoría</label>
          <select class="select" id="sug-cat">
            ${INVENTORY_CATEGORIES.map(
              (c) => `<option value="${esc(c.id)}" ${c.id === defaultCategory ? 'selected' : ''}>${c.icon} ${esc(c.label)}</option>`
            ).join('')}
          </select>
        </div>
        <div class="field">
          <label>Unidad</label>
          <select class="select" id="sug-unit">
            ${INVENTORY_UNITS.map((u) => `<option value="${esc(u.id)}">${esc(u.label)}</option>`).join('')}
          </select>
        </div>
      </div>
      <div class="field">
        <label>Marca sugerida</label>
        <input class="input" id="sug-brand" maxlength="60" placeholder="Opcional" />
      </div>
      <div class="field">
        <label>Detalle / especificación</label>
        <input class="input" id="sug-notes" maxlength="200" placeholder="Ej. Uso en laminación pala B" />
      </div>
      <button type="submit" class="btn btn-primary btn-block">Agregar al carrito</button>
    </form>`,
    (body, close) => {
      body.querySelector('#suggest-new-item-form').onsubmit = (ev) => {
        ev.preventDefault();
        const name = body.querySelector('#sug-name').value.trim();
        const qty = Math.round(Number(body.querySelector('#sug-qty').value || 0) * 100) / 100;
        if (!name || !(qty > 0)) return;
        const newLine = {
          id: `line_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
          isNewItemRequest: true,
          inventoryItemId: '',
          name: name.slice(0, 80),
          code: body.querySelector('#sug-code').value.trim().slice(0, 40),
          category: inventoryCategoryMeta(body.querySelector('#sug-cat').value).id,
          unit: inventoryUnitMeta(body.querySelector('#sug-unit').value).id,
          brand: body.querySelector('#sug-brand').value.trim().slice(0, 60),
          requestedQty: qty,
          approvedQty: 0,
          notes: body.querySelector('#sug-notes').value.trim().slice(0, 200),
        };
        const next = [...(state.inventoryCart || []), newLine].slice(0, 50);
        setState({ inventoryCart: next });
        close();
        showToast(`Solicitud "${newLine.name}" agregada al carrito`);
      };
    }
  );
}

function formatBackupTimestamp(millis) {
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

export function openExcelImportFlow({ actorName = '', existingItemCount = 0 } = {}) {
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = '.xlsx,.csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,text/csv';
  input.onchange = async () => {
    const file = input.files?.[0];
    if (!file) return;
    try {
      const buffer = await file.arrayBuffer();
      const parseResult = await parseInventoryExcelBuffer(buffer, file.name);
      openExcelPreviewModal({ parseResult, actorName, existingItemCount });
    } catch (err) {
      showToast(err?.message || 'No se pudo leer el archivo Excel/CSV');
    }
  };
  input.click();
}

function openExcelPreviewModal({ parseResult, actorName = '', existingItemCount = 0 }) {
  const errs = (parseResult.issues || []).filter((i) => i.severity === 'ERROR');
  const warns = (parseResult.issues || []).filter((i) => i.severity === 'WARN');
  const mappedEntries = Object.entries(parseResult.mappedColumns || {});
  const previewRows = (parseResult.parsedRows || []).slice(0, 6);

  openModal(
    'Vista previa · Carga desde Excel',
    `<div class="list-stack">
      <div class="inv-excel-summary">
        <div style="font-weight:800;font-size:13.5px;">📄 ${esc(parseResult.fileName)}</div>
        <div class="muted" style="font-size:12px;">
          Hoja detectada: <strong>${esc(parseResult.sheetName)}</strong> (encabezados fila ${parseResult.headerRowNumber})
        </div>
        <div style="display:flex;flex-wrap:wrap;gap:6px;margin-top:4px;">
          <span class="badge badge-approved">✓ ${parseResult.parsedRows.length} ítems listos</span>
          <span class="badge badge-pending">🏷️ ${parseResult.uniqueBrands.length} marcas</span>
          ${warns.length > 0 ? `<span class="badge badge-standby">⚠️ ${warns.length} avisos</span>` : ''}
          ${errs.length > 0 ? `<span class="badge badge-rejected">⛔ ${errs.length} errores</span>` : ''}
        </div>
      </div>

      <div class="notice-box" style="font-size:12px;">
        🔒 <strong>Backup automático previo:</strong> Antes de importar los nuevos ítems se guardará una copia de seguridad completa de los ${existingItemCount} artículos actuales para poder deshacer en cualquier momento.
      </div>

      ${
        mappedEntries.length > 0
          ? `<div class="card-subtle">
              <div style="font-weight:700;font-size:12px;margin-bottom:4px;">Columnas reconocidas automáticamente:</div>
              <div style="display:flex;flex-wrap:wrap;gap:4px;">
                ${mappedEntries
                  .map(([k, v]) => `<span class="badge badge-pending">${esc(k)}: ${esc(v)}</span>`)
                  .join('')}
              </div>
            </div>`
          : ''
      }

      ${
        previewRows.length > 0
          ? `<div class="card-subtle list-stack" style="gap:4px;">
              <div style="font-weight:700;font-size:12px;">Muestra de filas a ingresar (sin foto inicial):</div>
              ${previewRows
                .map(({ rowNumber, item }) => {
                  const u = inventoryUnitMeta(item.unit);
                  return `<div class="inv-req-line-row" style="font-size:11.5px;">
                    <span style="min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">F${rowNumber}: <strong>${esc(item.name)}</strong>${item.brand ? ` · ${esc(item.brand)}` : ''}${item.location ? ` · 📍${esc(item.location)}` : ''}</span>
                    <strong>${formatInventoryQty(item.quantity)} ${esc(u.shortLabel)}</strong>
                  </div>`;
                })
                .join('')}
            </div>`
          : ''
      }

      <label style="display:flex;align-items:flex-start;gap:8px;font-size:12.5px;cursor:pointer;">
        <input type="checkbox" id="excel-replace-existing" style="margin-top:3px;" />
        <span><strong>Reemplazar inventario actual</strong> (borra los artículos anteriores después de crear el Backup; si no se marca, se suman al catálogo).</span>
      </label>

      <div class="modal-actions-2">
        <button type="button" class="btn btn-secondary" id="excel-cancel-btn">Cancelar</button>
        <button type="button" class="btn btn-primary" id="excel-confirm-btn">Crear Backup e Importar</button>
      </div>
    </div>`,
    (body, close) => {
      const cancelBtn = body.querySelector('#excel-cancel-btn');
      const confirmBtn = body.querySelector('#excel-confirm-btn');
      const replaceChk = body.querySelector('#excel-replace-existing');
      cancelBtn.onclick = close;
      confirmBtn.onclick = async () => {
        confirmBtn.disabled = true;
        cancelBtn.disabled = true;
        confirmBtn.textContent = 'Respaldando e importando...';
        try {
          const report = await importExcelInventoryWithBackup({
            parseResult,
            replaceExisting: !!replaceChk?.checked,
            actorName,
          });
          close();
          openExcelImportReportModal(report);
        } catch (err) {
          showToast(err?.message || 'Error al importar Excel');
          confirmBtn.disabled = false;
          cancelBtn.disabled = false;
          confirmBtn.textContent = 'Crear Backup e Importar';
        }
      };
    }
  );
}

function openExcelImportReportModal(report) {
  const hasFatal = !!report?.fatalError;
  const failed = report?.failedRows || [];
  const warns = report?.warnings || [];

  openModal(
    hasFatal ? 'Error al importar Excel' : 'Informe de carga desde Excel',
    `<div class="list-stack">
      ${
        hasFatal
          ? `<div class="banner banner-rejected">${esc(report.fatalError)}</div>`
          : `<div class="inv-excel-summary">
              <div style="font-weight:800;font-size:14px;">✓ Carga completada (${esc(report.sourceFileName)})</div>
              <div class="inv-req-line-row"><span>Artículos ingresados:</span><strong>${report.importedCount}</strong></div>
              <div class="inv-req-line-row"><span>Movimientos de INGRESO creados:</span><strong>${report.movementsCreated}</strong></div>
              <div class="inv-req-line-row"><span>Marcas registradas:</span><strong>${report.brandsRegistered}</strong></div>
              ${report.replacedPreviousCount > 0 ? `<div class="inv-req-line-row"><span>Ítems previos reemplazados:</span><strong>${report.replacedPreviousCount}</strong></div>` : ''}
              <div class="muted" style="font-size:11.5px;">ID Backup de seguridad: ${esc(report.backupId || 'N/A')}</div>
            </div>`
      }
      ${
        failed.length > 0
          ? `<div class="card-subtle list-stack" style="gap:4px;max-height:150px;overflow:auto;">
              <strong style="font-size:12px;color:#DC2626;">⛔ Filas con error (${failed.length}):</strong>
              ${failed
                .slice(0, 25)
                .map((f) => `<div style="font-size:11.5px;">F${f.rowNumber} · ${esc(f.itemName)}: ${esc(f.message)}</div>`)
                .join('')}
            </div>`
          : ''
      }
      ${
        warns.length > 0
          ? `<div class="card-subtle list-stack" style="gap:4px;max-height:140px;overflow:auto;">
              <strong style="font-size:12px;">⚠️ Observaciones (${warns.length}):</strong>
              ${warns
                .slice(0, 25)
                .map((w) => `<div style="font-size:11.5px;">F${w.rowNumber} · ${esc(w.itemName)}: ${esc(w.message)}</div>`)
                .join('')}
            </div>`
          : ''
      }
      <div class="list-stack">
        ${
          report?.backupId
            ? `<button type="button" class="btn btn-danger btn-block" id="excel-undo-backup-btn">↩️ Deshacer carga (Restaurar Backup)</button>`
            : ''
        }
        <button type="button" class="btn btn-primary btn-block" id="excel-report-ok-btn">Aceptar</button>
      </div>
    </div>`,
    (body, close) => {
      body.querySelector('#excel-report-ok-btn').onclick = close;
      const undoBtn = body.querySelector('#excel-undo-backup-btn');
      if (undoBtn) {
        undoBtn.onclick = async () => {
          undoBtn.disabled = true;
          undoBtn.textContent = 'Restaurando Backup previo...';
          try {
            const count = await restoreInventoryBackup(report.backupId);
            close();
            showToast(`Inventario restaurado (${count} artículos previos)`);
          } catch (err) {
            showToast(err?.message || 'No se pudo restaurar el Backup');
            undoBtn.disabled = false;
            undoBtn.textContent = '↩️ Deshacer carga (Restaurar Backup)';
          }
        };
      }
    }
  );
}

export function openInventoryBackupsModal(backups = []) {
  openModal(
    `Respaldos de Bodega (${backups.length})`,
    `<div class="list-stack">
      <div class="muted" style="font-size:12px;">
        Cada carga desde Excel guarda automáticamente una copia previa del inventario. Puedes restaurar cualquier punto anterior aquí.
      </div>
      ${
        backups.length === 0
          ? `<div class="card-subtle" style="text-align:center;padding:20px;">
              <div style="font-weight:700;">Sin respaldos previos</div>
              <div class="muted" style="font-size:12px;">Se crearán automáticamente al cargar inventario desde Excel.</div>
            </div>`
          : backups
              .map(
                (b) => `<div class="card-subtle list-stack" style="gap:6px;">
                  <div class="row-between" style="gap:8px;">
                    <strong style="font-size:13px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">📄 ${esc(b.sourceFileName || 'Respaldo Excel')}</strong>
                    <span class="badge badge-pending">${Number(b.itemCount || 0)} ítems</span>
                  </div>
                  <div class="muted" style="font-size:11.5px;">
                    ${esc(formatBackupTimestamp(b.createdAtMillis))} · Por ${esc(b.createdByName || b.createdByEmail || 'Usuario')}
                  </div>
                  ${
                    Number(b.restoredAtMillis || 0) > 0
                      ? `<div class="muted" style="font-size:11px;">✓ Restaurado el ${esc(formatBackupTimestamp(b.restoredAtMillis))}</div>`
                      : ''
                  }
                  <button type="button" class="btn btn-tonal btn-sm" data-bkp-restore="${esc(b.id)}">↩️ Restaurar este punto</button>
                </div>`
              )
              .join('')
      }
    </div>`,
    (body, close) => {
      body.querySelectorAll('[data-bkp-restore]').forEach((btn) => {
        btn.onclick = async () => {
          const backupId = btn.dataset.bkpRestore;
          btn.disabled = true;
          btn.textContent = 'Restaurando...';
          try {
            const count = await restoreInventoryBackup(backupId);
            close();
            showToast(`Inventario restaurado (${count} artículos)`);
          } catch (err) {
            showToast(err?.message || 'Error al restaurar respaldo');
            btn.disabled = false;
            btn.textContent = '↩️ Restaurar este punto';
          }
        };
      });
    }
  );
}

export function openGroupAssignModal(items = [], existingGroups = []) {
  const sortedItems = [...(items || [])].sort((a, b) =>
    String(a?.name || '').localeCompare(String(b?.name || ''))
  );
  openModal(
    'Agrupar ítems similares',
    `<form id="inv-group-assign-form" class="list-stack">
      <div class="muted" style="font-size:12px;">
        Los ítems con el mismo nombre ya se agrupan automáticamente. Usa esta opción para agrupar códigos distintos bajo un grupo manual (ej. "Mosquetones") o dejar el campo vacío para desagrupar.
      </div>
      <div class="field">
        <label>Nombre del grupo</label>
        <input class="input" id="grp-assign-name" maxlength="80" placeholder="Ej. Mosquetones o Cintillos" />
        ${
          existingGroups.length > 0
            ? `<div class="chips-scroll" style="margin-top:6px;" id="grp-assign-chips">
                ${existingGroups
                  .map((g) => `<button type="button" class="chip" data-grp-pick="${esc(g)}">${esc(g)}</button>`)
                  .join('')}
              </div>`
            : ''
        }
      </div>
      <div class="card-subtle list-stack" style="gap:6px;max-height:240px;overflow:auto;">
        <div style="font-size:12px;font-weight:700;">Selecciona los ítems (${sortedItems.length}):</div>
        ${
          sortedItems.length === 0
            ? `<div class="muted" style="font-size:12px;">No hay artículos en el catálogo.</div>`
            : sortedItems
                .map(
                  (it) => `<label style="display:flex;align-items:center;gap:8px;font-size:12.5px;cursor:pointer;">
                    <input type="checkbox" class="grp-item-chk" value="${esc(it.id)}" />
                    <span style="min-width:0;flex:1;">
                      <strong>${esc(it.name)}</strong>
                      ${it.brand ? ` · ${esc(it.brand)}` : ''}
                      ${it.code ? ` · ${esc(it.code)}` : ''}
                      ${it.groupName ? ` <span class="badge badge-pending">${esc(it.groupName)}</span>` : ''}
                    </span>
                  </label>`
                )
                .join('')
        }
      </div>
      <button type="submit" class="btn btn-primary btn-block" id="grp-assign-submit">Guardar agrupación</button>
    </form>`,
    (body, close) => {
      const grpInput = body.querySelector('#grp-assign-name');
      body.querySelector('#grp-assign-chips')?.addEventListener('click', (ev) => {
        const chip = ev.target.closest('[data-grp-pick]');
        if (!chip) return;
        grpInput.value = chip.dataset.grpPick || '';
      });

      body.querySelector('#inv-group-assign-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const selectedIds = [...body.querySelectorAll('.grp-item-chk:checked')].map((el) => el.value);
        if (selectedIds.length === 0) {
          showToast('Selecciona al menos un artículo.');
          return;
        }
        const btn = body.querySelector('#grp-assign-submit');
        btn.disabled = true;
        btn.textContent = 'Guardando...';
        try {
          const updated = await assignInventoryItemsGroup(selectedIds, grpInput.value);
          close();
          showToast(
            grpInput.value.trim()
              ? `${updated} ítem(s) agrupados en "${grpInput.value.trim()}"`
              : `${updated} ítem(s) sin grupo manual`
          );
        } catch (err) {
          showToast(err?.message || 'Error al agrupar ítems');
          btn.disabled = false;
          btn.textContent = 'Guardar agrupación';
        }
      };
    }
  );
}

