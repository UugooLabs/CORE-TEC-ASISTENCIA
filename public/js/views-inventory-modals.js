import {
  INVENTORY_AREAS,
  INVENTORY_CATEGORIES,
  INVENTORY_CONDITIONS,
  INVENTORY_CONTROL_REASONS,
  INVENTORY_CONTROL_TYPES,
  INVENTORY_EGRESO_REASONS,
  INVENTORY_INGRESO_REASONS,
  INVENTORY_UNITS,
  PROJECT_INVENTORY_ORIGINS,
  formatInventoryQty,
  inventoryAreaMeta,
  inventoryCategoryMeta,
  inventoryCategorySupportsCondition,
  inventoryConditionMeta,
  inventoryControlTypeMeta,
  inventoryUnitMeta,
} from './models.js';
import { parseInventoryExcelBuffer } from './inventory-excel.js';
import { downloadInventoryExcelWorkbook } from './inventory-excel-export.js';
import {
  assignInventoryItemsGroup,
  importExcelInventoryWithBackup,
  registerDirectProjectInventoryEntry,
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
      <div class="grid-2">
        <div class="field">
          <label>Cantidad (${esc(unitMeta.shortLabel)}) *</label>
          <input class="input" id="wh-ing-qty" type="number" step="0.01" min="0.01" max="1000000" required value="1" />
        </div>
        <div class="field">
          <label>Motivo ingreso *</label>
          <select class="select" id="wh-ing-reason">
            ${INVENTORY_INGRESO_REASONS.map(
              (r) => `<option value="${esc(r.id)}">${esc(r.label)}</option>`
            ).join('')}
          </select>
        </div>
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
      <div class="grid-2">
        <div class="field">
          <label>N° Guía / Factura</label>
          <input class="input" id="wh-ing-doc" maxlength="60" placeholder="Ej. FAC-4821" />
        </div>
        <div class="field">
          <label>Proveedor / Proyecto</label>
          <input class="input" id="wh-ing-counterparty" maxlength="80" placeholder="Ej. Sika / Parque" />
        </div>
      </div>
      <div class="field">
        <label>Observación (opcional)</label>
        <input class="input" id="wh-ing-notes" maxlength="200" placeholder="Detalle rápido..." />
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
            reason: body.querySelector('#wh-ing-reason').value,
            documentRef: body.querySelector('#wh-ing-doc').value,
            counterparty: body.querySelector('#wh-ing-counterparty').value,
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
  const defaultReason = hasProjs ? 'DESPACHO_PROYECTO' : 'VENTA';
  const defaultDest = hasProjs ? 'PROYECTO' : 'OTRO';

  openModal(
    `Salida de Bodega · ${item.name}`,
    `<form id="wh-egreso-form" class="list-stack">
      <div class="muted">Disponible en Bodega: <strong>${formatInventoryQty(item.quantity)} ${esc(unitMeta.shortLabel)}</strong></div>
      <div class="grid-2">
        <div class="field">
          <label>Motivo salida *</label>
          <select class="select" id="wh-egr-reason">
            ${INVENTORY_EGRESO_REASONS.map(
              (r) => `<option value="${esc(r.id)}" ${r.id === defaultReason ? 'selected' : ''}>${esc(r.label)}</option>`
            ).join('')}
          </select>
        </div>
        <div class="field">
          <label>Destino *</label>
          <select class="select" id="wh-egr-dest-type">
            ${hasProjs ? `<option value="PROYECTO" ${defaultDest === 'PROYECTO' ? 'selected' : ''}>Hacia Proyecto</option>` : ''}
            <option value="OTRO" ${defaultDest === 'OTRO' ? 'selected' : ''}>Externo / Venta / Otro</option>
          </select>
        </div>
      </div>
      <div class="field" id="wh-egr-proj-wrap" style="${defaultDest === 'PROYECTO' ? '' : 'display:none;'}">
        <label>Proyecto destino *</label>
        <select class="select" id="wh-egr-proj">
          ${activeProjects
            .map((p) => `<option value="${esc(p.id)}">${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`)
            .join('')}
        </select>
      </div>
      <div class="field" id="wh-egr-other-wrap" style="${defaultDest === 'OTRO' ? '' : 'display:none;'}">
        <label>Detalle destino *</label>
        <input class="input" id="wh-egr-detail" maxlength="120" placeholder="Ej. Cliente / Proveedor / Merma" />
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Cantidad (${esc(unitMeta.shortLabel)}) *</label>
          <input class="input" id="wh-egr-qty" type="number" step="0.01" min="0.01" max="${Math.max(0.01, Number(item.quantity) || 0)}" required value="1" />
        </div>
        <div class="field">
          <label>N° Guía / Factura</label>
          <input class="input" id="wh-egr-doc" maxlength="60" placeholder="Ej. GD-204" />
        </div>
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Cliente / Contraparte</label>
          <input class="input" id="wh-egr-counterparty" maxlength="80" placeholder="Opcional" />
        </div>
        <div class="field">
          <label>Observación</label>
          <input class="input" id="wh-egr-notes" maxlength="200" placeholder="Turno o detalle" />
        </div>
      </div>
      <button class="btn btn-primary btn-block" type="submit" id="wh-egr-submit">Confirmar salida</button>
    </form>`,
    (body, close) => {
      const reasonSelect = body.querySelector('#wh-egr-reason');
      const destSelect = body.querySelector('#wh-egr-dest-type');
      const projWrap = body.querySelector('#wh-egr-proj-wrap');
      const otherWrap = body.querySelector('#wh-egr-other-wrap');

      const syncDestVisibility = () => {
        const isProj = destSelect.value === 'PROYECTO';
        projWrap.style.display = isProj ? '' : 'none';
        otherWrap.style.display = isProj ? 'none' : '';
      };

      reasonSelect?.addEventListener('change', () => {
        const meta = INVENTORY_EGRESO_REASONS.find((r) => r.id === reasonSelect.value);
        if (meta) {
          const targetDest = meta.defaultDest === 'PROYECTO' && hasProjs ? 'PROYECTO' : 'OTRO';
          destSelect.value = targetDest;
          syncDestVisibility();
        }
      });
      destSelect?.addEventListener('change', syncDestVisibility);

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
            reason: reasonSelect.value,
            documentRef: body.querySelector('#wh-egr-doc').value,
            counterparty: body.querySelector('#wh-egr-counterparty').value,
            notes: body.querySelector('#wh-egr-notes').value,
            actorName,
          });
          close();
          showToast('Salida registrada correctamente');
        } catch (err) {
          showToast(err.message || 'No se pudo registrar la salida');
          btn.disabled = false;
          btn.textContent = 'Confirmar salida';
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

export function openDirectProjectEntryModal({
  project = null,
  projects = [],
  catalogItems = [],
  savedBrands = [],
  actorName = '',
}) {
  const activeProjects = (projects || []).filter((p) => p && !p.deleted);
  const initialProject = project || activeProjects[0] || null;
  if (!initialProject) {
    showToast('No hay proyectos activos disponibles.');
    return;
  }

  const directOrigins = PROJECT_INVENTORY_ORIGINS.filter((o) => o.id !== 'BODEGA_DESPACHO');
  const sortedCatalog = [...(catalogItems || [])]
    .filter((c) => c && !c.deleted)
    .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));
  let selectedCatalogItem = null;

  openModal(
    'Ingreso directo a Proyecto',
    `<form id="dir-proj-entry-form" class="list-stack">
      <div class="notice-box" style="font-size:12px;">
        Agrega material o equipo al stock del proyecto <strong>sin descontar Bodega Central</strong>.
      </div>
      ${
        activeProjects.length > 1
          ? `<div class="field">
              <label>Proyecto *</label>
              <select class="select" id="dir-proj-id">
                ${activeProjects
                  .map(
                    (p) => `<option value="${esc(p.id)}" ${p.id === initialProject.id ? 'selected' : ''}>${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`
                  )
                  .join('')}
              </select>
            </div>`
          : `<div class="muted" style="font-size:12.5px;">Proyecto: <strong>${esc(initialProject.name)}</strong></div>`
      }
      <div class="field">
        <label>Origen del material *</label>
        <div class="chips-scroll" id="dir-origin-chips">
          ${directOrigins
            .map(
              (o, i) =>
                `<button type="button" class="chip ${i === 0 ? 'selected' : ''}" data-dir-origin="${esc(o.id)}">${esc(o.label)}</button>`
            )
            .join('')}
        </div>
        <input type="hidden" id="dir-origin-val" value="${esc(directOrigins[0].id)}" />
      </div>
      ${
        sortedCatalog.length > 0
          ? `<div class="field">
              <label>Tomar referencia de Bodega (opc.)</label>
              <select class="select" id="dir-catalog-pick">
                <option value="">-- Escribir ítem manualmente --</option>
                ${sortedCatalog
                  .map(
                    (c) => `<option value="${esc(c.id)}">${esc(c.name)}${c.code ? ` (${esc(c.code)})` : ''}</option>`
                  )
                  .join('')}
              </select>
            </div>`
          : ''
      }
      <div class="field">
        <label>Nombre del ítem *</label>
        <input class="input" id="dir-name" required maxlength="80" placeholder="Ej. Guantes Nitrilo / Resina" />
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Cantidad *</label>
          <input class="input" id="dir-qty" type="number" step="0.01" min="0.01" max="1000000" required value="1" />
        </div>
        <div class="field">
          <label>Unidad *</label>
          <select class="select" id="dir-unit">
            ${INVENTORY_UNITS.map((u) => `<option value="${esc(u.id)}">${esc(u.label)}</option>`).join('')}
          </select>
        </div>
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Categoría *</label>
          <select class="select" id="dir-cat">
            ${INVENTORY_CATEGORIES.map(
              (c) => `<option value="${esc(c.id)}" ${c.id === 'CONSUMIBLES' ? 'selected' : ''}>${c.icon} ${esc(c.label)}</option>`
            ).join('')}
          </select>
        </div>
        <div class="field">
          <label>Código / Ref.</label>
          <input class="input" id="dir-code" maxlength="40" placeholder="Opcional" />
        </div>
      </div>
      <div class="field" id="dir-cond-wrap" style="display:none;">
        <label>Estado físico</label>
        <select class="select" id="dir-cond">
          ${INVENTORY_CONDITIONS.map(
            (c) => `<option value="${esc(c.id)}" ${c.id === 'BUENO' ? 'selected' : ''}>${esc(c.label)}</option>`
          ).join('')}
        </select>
      </div>
      <div class="field">
        <label>Marca (opcional)</label>
        <input class="input" id="dir-brand" maxlength="60" placeholder="Ej. 3M, Sika..." />
        ${
          savedBrands.length > 0
            ? `<div class="chips-scroll" style="margin-top:6px;" id="dir-brand-chips">
                ${savedBrands.slice(0, 12).map((b) => `<button type="button" class="chip" data-dir-brand="${esc(b)}">${esc(b)}</button>`).join('')}
              </div>`
            : ''
        }
      </div>
      <div class="grid-2">
        <div class="field">
          <label>N° Guía / Boleta / OC</label>
          <input class="input" id="dir-doc" maxlength="60" placeholder="Ej. FAC-9012" />
        </div>
        <div class="field">
          <label>Proveedor / Origen</label>
          <input class="input" id="dir-supplier" maxlength="80" placeholder="Ej. Ferretería Sur / Bodega" />
        </div>
      </div>
      <div class="field">
        <label>Notas (opcional)</label>
        <input class="input" id="dir-notes" maxlength="200" placeholder="Observación en terreno..." />
      </div>
      <button type="submit" class="btn btn-primary btn-block" id="dir-submit-btn">Registrar en Proyecto</button>
    </form>`,
    (body, close) => {
      const originHidden = body.querySelector('#dir-origin-val');
      const catSel = body.querySelector('#dir-cat');
      const condWrap = body.querySelector('#dir-cond-wrap');
      const nameIn = body.querySelector('#dir-name');
      const codeIn = body.querySelector('#dir-code');
      const unitSel = body.querySelector('#dir-unit');
      const brandIn = body.querySelector('#dir-brand');
      const catalogPick = body.querySelector('#dir-catalog-pick');

      body.querySelector('#dir-origin-chips')?.addEventListener('click', (ev) => {
        const chip = ev.target.closest('[data-dir-origin]');
        if (!chip) return;
        originHidden.value = chip.dataset.dirOrigin || 'BODEGA_SIN_DESCUENTO';
        body.querySelectorAll('#dir-origin-chips .chip').forEach((el) => el.classList.remove('selected'));
        chip.classList.add('selected');
      });

      const syncCondVis = () => {
        condWrap.style.display = inventoryCategorySupportsCondition(catSel.value) ? '' : 'none';
      };
      catSel?.addEventListener('change', syncCondVis);

      catalogPick?.addEventListener('change', () => {
        const found = sortedCatalog.find((c) => c.id === catalogPick.value) || null;
        selectedCatalogItem = found;
        if (found) {
          nameIn.value = found.name || '';
          codeIn.value = found.code || '';
          catSel.value = inventoryCategoryMeta(found.category).id;
          unitSel.value = inventoryUnitMeta(found.unit).id;
          brandIn.value = found.brand || '';
          syncCondVis();
        }
      });

      body.querySelector('#dir-brand-chips')?.addEventListener('click', (ev) => {
        const chip = ev.target.closest('[data-dir-brand]');
        if (!chip) return;
        brandIn.value = chip.dataset.dirBrand || '';
      });

      body.querySelector('#dir-proj-entry-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#dir-submit-btn');
        btn.disabled = true;
        btn.textContent = 'Guardando...';
        try {
          const targetPid = body.querySelector('#dir-proj-id')?.value || initialProject.id;
          const targetProj = activeProjects.find((p) => p.id === targetPid) || initialProject;
          const catVal = catSel.value;
          await registerDirectProjectInventoryEntry({
            project: targetProj,
            catalogItem: selectedCatalogItem,
            name: nameIn.value,
            code: codeIn.value,
            category: catVal,
            quantity: Number(body.querySelector('#dir-qty').value || 0),
            unit: unitSel.value,
            brand: brandIn.value,
            condition: inventoryCategorySupportsCondition(catVal) ? body.querySelector('#dir-cond').value : '',
            originType: originHidden.value,
            documentRef: body.querySelector('#dir-doc').value,
            supplierName: body.querySelector('#dir-supplier').value,
            notes: body.querySelector('#dir-notes').value,
            actorName,
          });
          close();
          showToast(`Material ingresado a ${targetProj.name} (sin descontar Bodega)`);
        } catch (err) {
          showToast(err?.message || 'No se pudo registrar el ingreso directo');
          btn.disabled = false;
          btn.textContent = 'Registrar en Proyecto';
        }
      };
    }
  );
}

export function openInventoryExcelExportModal(state, preselectedProjectId = '') {
  const activeProjects = (state?.projects || []).filter((p) => p && !p.deleted);
  const allWh = state?.inventoryItems || [];
  const allMov = state?.inventoryMovements || [];
  const projInvMap = state?.projectInventoryByProject || {};
  const allProjInv = Object.values(projInvMap).flat();
  const allConsumables = (
    Array.isArray(state?.consumableLists)
      ? state.consumableLists
      : Object.values(state?.consumableListsByProject || {}).flat()
  ).filter((l) => l && !l.deleted);

  const initialProj = activeProjects.some((p) => p.id === preselectedProjectId) ? preselectedProjectId : '';

  openModal(
    'Exportar a Excel',
    `<form id="inv-excel-export-form" class="list-stack">
      <div class="muted" style="font-size:12px;">Marca o desmarca las hojas que deseas incluir en el libro Excel:</div>
      ${
        activeProjects.length > 0
          ? `<div class="field">
              <label>Alcance por proyecto</label>
              <select class="select" id="exp-scope-proj">
                <option value="">Todos los proyectos (${activeProjects.length})</option>
                ${activeProjects
                  .map(
                    (p) => `<option value="${esc(p.id)}" ${p.id === initialProj ? 'selected' : ''}>${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</option>`
                  )
                  .join('')}
              </select>
            </div>`
          : ''
      }
      <div class="card-subtle list-stack" style="gap:8px;">
        <label class="inv-exp-check">
          <input type="checkbox" id="exp-summary" checked />
          <div><strong>Resumen Ejecutivo</strong><div class="muted" style="font-size:11px;">KPIs, alertas y totales por origen</div></div>
        </label>
        <label class="inv-exp-check">
          <input type="checkbox" id="exp-warehouse" checked />
          <div><strong id="exp-wh-lbl">Stock Bodega Central (${allWh.length})</strong><div class="muted" style="font-size:11px;">Catálogo, mínimos, ubicaciones y vencimientos</div></div>
        </label>
        <label class="inv-exp-subcheck" id="exp-wh-zero-wrap">
          <input type="checkbox" id="exp-wh-zero" checked />
          <span>Incluir ítems con stock 0</span>
        </label>
        <label class="inv-exp-check">
          <input type="checkbox" id="exp-movements" checked />
          <div><strong id="exp-mov-lbl">Movimientos (${allMov.length})</strong><div class="muted" style="font-size:11px;">Ingresos, ventas, despachos, doc. y origen</div></div>
        </label>
        <label class="inv-exp-subcheck" id="exp-mov-30d-wrap">
          <input type="checkbox" id="exp-mov-30d" />
          <span>Solo últimos 30 días</span>
        </label>
        <label class="inv-exp-check">
          <input type="checkbox" id="exp-project-inv" checked />
          <div><strong id="exp-proj-lbl">Inventario por Proyecto (${allProjInv.length})</strong><div class="muted" style="font-size:11px;">Bodega, Bodega s/desc, Compra directa y conciliación</div></div>
        </label>
        <label class="inv-exp-check">
          <input type="checkbox" id="exp-consumables" checked />
          <div><strong id="exp-cons-lbl">Planillas Consumibles (${allConsumables.length})</strong><div class="muted" style="font-size:11px;">Consumos diarios por turbina, fecha y proceso</div></div>
        </label>
      </div>
      <div class="modal-actions-2">
        <button type="button" class="btn btn-secondary" id="exp-cancel-btn">Cancelar</button>
        <button type="submit" class="btn btn-primary" id="exp-download-btn">📊 Descargar Excel</button>
      </div>
    </form>`,
    (body, close) => {
      const projSel = body.querySelector('#exp-scope-proj');
      const chkSummary = body.querySelector('#exp-summary');
      const chkWh = body.querySelector('#exp-warehouse');
      const chkWhZero = body.querySelector('#exp-wh-zero');
      const whZeroWrap = body.querySelector('#exp-wh-zero-wrap');
      const chkMov = body.querySelector('#exp-movements');
      const chkMov30 = body.querySelector('#exp-mov-30d');
      const mov30Wrap = body.querySelector('#exp-mov-30d-wrap');
      const chkProjInv = body.querySelector('#exp-project-inv');
      const chkCons = body.querySelector('#exp-consumables');
      const dlBtn = body.querySelector('#exp-download-btn');

      const refreshCounts = () => {
        const pid = projSel?.value || '';
        const incZero = !!chkWhZero?.checked;
        const only30 = !!chkMov30?.checked;
        const cutoff = Date.now() - 30 * 86400000;

        const whCnt = allWh.filter((it) => incZero || Number(it?.quantity || 0) > 0).length;
        const movCnt = allMov.filter((m) => {
          const pOk = !pid || m?.projectId === pid;
          const ms = Number(m?.createdAtMillis || 0) || (m?.createdAt?.seconds ? Number(m.createdAt.seconds) * 1000 : 0);
          return pOk && (!only30 || ms <= 0 || ms >= cutoff);
        }).length;
        const projCnt = allProjInv.filter((it) => !pid || it?.projectId === pid).length;
        const consCnt = allConsumables.filter((l) => !pid || l?.projectId === pid).length;

        body.querySelector('#exp-wh-lbl').textContent = `Stock Bodega Central (${whCnt})`;
        body.querySelector('#exp-mov-lbl').textContent = `Movimientos (${movCnt})`;
        body.querySelector('#exp-proj-lbl').textContent = `Inventario por Proyecto (${projCnt})`;
        body.querySelector('#exp-cons-lbl').textContent = `Planillas Consumibles (${consCnt})`;

        if (whZeroWrap) whZeroWrap.style.display = chkWh.checked ? 'flex' : 'none';
        if (mov30Wrap) mov30Wrap.style.display = chkMov.checked ? 'flex' : 'none';

        const anyChecked =
          chkSummary.checked || chkWh.checked || chkMov.checked || chkProjInv.checked || chkCons.checked;
        dlBtn.disabled = !anyChecked;
      };

      [projSel, chkSummary, chkWh, chkWhZero, chkMov, chkMov30, chkProjInv, chkCons].forEach((el) =>
        el?.addEventListener('change', refreshCounts)
      );
      refreshCounts();

      body.querySelector('#exp-cancel-btn').onclick = close;
      body.querySelector('#inv-excel-export-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const options = {
          includeSummary: !!chkSummary.checked,
          includeWarehouseStock: !!chkWh.checked,
          includeZeroStockItems: !!chkWhZero.checked,
          includeMovements: !!chkMov.checked,
          movementsLast30DaysOnly: !!chkMov30.checked,
          includeProjectInventory: !!chkProjInv.checked,
          includeConsumables: !!chkCons.checked,
          selectedProjectId: projSel?.value || '',
        };
        if (
          !options.includeSummary &&
          !options.includeWarehouseStock &&
          !options.includeMovements &&
          !options.includeProjectInventory &&
          !options.includeConsumables
        ) {
          showToast('Marca al menos una hoja para exportar.');
          return;
        }
        dlBtn.disabled = true;
        dlBtn.textContent = 'Generando Excel...';
        try {
          await downloadInventoryExcelWorkbook(
            {
              inventoryItems: allWh,
              inventoryMovements: allMov,
              projectInventoryItems: allProjInv,
              consumableLists: allConsumables,
              projects: activeProjects,
            },
            options
          );
          close();
          showToast('Libro Excel generado');
        } catch (err) {
          showToast(err?.message || 'No se pudo generar el Excel');
          dlBtn.disabled = false;
          dlBtn.textContent = '📊 Descargar Excel';
        }
      };
    }
  );
}

