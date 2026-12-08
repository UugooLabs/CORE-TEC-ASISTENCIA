import { INVENTORY_CATEGORIES, inventoryCategoryMeta } from './models.js';
import {
  deleteInventoryItem,
  saveInventoryItem,
  updateInventoryItemQuantity,
} from './repository.js';
import { compressImageToDataUrl, esc, openModal, showToast } from './ui-helpers.js';

function isDarkThemeActive() {
  return typeof document !== 'undefined' && document.documentElement?.getAttribute('data-theme') === 'dark';
}

function renderInventoryContentHtml(state) {
  const items = state.inventoryItems || [];
  const selectedCatId = state.selectedInventoryCategory || null;
  const search = String(state.inventorySearch || '').trim();
  const cleanSearch = search.toLowerCase();
  const dark = isDarkThemeActive();

  if (!selectedCatId && !cleanSearch) {
    return `
      <div class="inv-cat-grid" id="inv-category-grid">
        ${INVENTORY_CATEGORIES.map((cat) => {
          const catItems = items.filter((it) => it.category === cat.id);
          const totalUnits = catItems.reduce((sum, it) => sum + (Number(it.quantity) || 0), 0);
          const bg = dark ? cat.bgDark : cat.bgLight;
          return `
            <button type="button" class="inv-cat-card" data-inv-action="pick-category" data-cat-id="${esc(cat.id)}">
              <div class="inv-cat-circle" style="background:${bg};border-color:${cat.color};color:${cat.color};">
                <span>${cat.icon}</span>
              </div>
              <div class="inv-cat-title">${esc(cat.label)}</div>
              <div class="inv-cat-stats">${catItems.length} artículo${catItems.length === 1 ? '' : 's'} · ${totalUnits} uds.</div>
            </button>
          `;
        }).join('')}
      </div>
    `;
  }

  const activeCatMeta = selectedCatId ? inventoryCategoryMeta(selectedCatId) : null;
  const filtered = items
    .filter((it) => {
      if (selectedCatId && it.category !== selectedCatId) return false;
      if (!cleanSearch) return true;
      return (
        String(it.name || '').toLowerCase().includes(cleanSearch) ||
        String(it.code || '').toLowerCase().includes(cleanSearch) ||
        String(it.notes || '').toLowerCase().includes(cleanSearch)
      );
    })
    .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));

  return `
    <div class="chips-scroll" style="margin-bottom:4px;">
      <button type="button" class="chip ${!selectedCatId ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="">Todas (${items.length})</button>
      ${INVENTORY_CATEGORIES.map((cat) => {
        const count = items.filter((it) => it.category === cat.id).length;
        return `<button type="button" class="chip ${selectedCatId === cat.id ? 'selected' : ''}" data-inv-action="pick-category" data-cat-id="${esc(cat.id)}">${cat.icon} ${esc(cat.shortLabel)} (${count})</button>`;
      }).join('')}
    </div>

    <button type="button" class="btn btn-primary btn-block" data-inv-action="add-item">
      + Agregar ${activeCatMeta ? `en ${esc(activeCatMeta.label)}` : 'al inventario'}
    </button>

    ${
      filtered.length === 0
        ? `<div class="card" style="text-align:center;padding:28px 16px;">
            <div style="font-size:32px;margin-bottom:6px;">${activeCatMeta ? activeCatMeta.icon : '📦'}</div>
            <div style="font-weight:800;font-size:15.5px;margin-bottom:4px;">${cleanSearch ? 'Sin coincidencias en inventario' : 'Categoría sin artículos'}</div>
            <div class="muted">${cleanSearch ? 'Prueba con otro nombre o código.' : 'Presiona el botón superior para sumar el primer artículo con su foto, código y stock.'}</div>
          </div>`
        : `<div class="inv-product-grid">
            ${filtered
              .map((item) => {
                const cat = inventoryCategoryMeta(item.category);
                const bg = dark ? cat.bgDark : cat.bgLight;
                const qty = Math.max(0, Number(item.quantity) || 0);
                return `
                  <article class="inv-product-card" data-item-id="${esc(item.id)}">
                    <div class="inv-product-media" style="background:${bg};">
                      ${
                        item.photoUrl
                          ? `<img src="${esc(item.photoUrl)}" alt="${esc(item.name)}" loading="lazy" />`
                          : `<span class="inv-product-fallback" style="color:${cat.color};">${cat.icon}</span>`
                      }
                      <span class="inv-stock-pill ${qty === 0 ? 'is-empty' : ''}">${qty} uds.</span>
                    </div>
                    <div class="inv-product-body">
                      <div class="inv-product-name" title="${esc(item.name)}">${esc(item.name)}</div>
                      ${
                        item.code
                          ? `<div class="inv-product-code">Cód. ${esc(item.code)}</div>`
                          : `<div class="inv-product-code is-muted">${esc(cat.shortLabel)}</div>`
                      }
                      ${
                        item.notes
                          ? `<div class="inv-product-notes">${esc(item.notes)}</div>`
                          : ''
                      }
                    </div>
                    <div class="inv-product-footer">
                      <div class="inv-qty-stepper">
                        <button type="button" class="inv-step-btn" data-inv-action="step-qty" data-id="${esc(item.id)}" data-delta="-1" ${qty <= 0 ? 'disabled' : ''} aria-label="Restar 1">−</button>
                        <span class="inv-step-val">${qty}</span>
                        <button type="button" class="inv-step-btn" data-inv-action="step-qty" data-id="${esc(item.id)}" data-delta="1" aria-label="Sumar 1">+</button>
                      </div>
                      <div class="inv-card-actions">
                        <button type="button" class="btn btn-tonal btn-sm" style="flex:1;" data-inv-action="edit-item" data-id="${esc(item.id)}">Editar</button>
                        <button type="button" class="btn btn-secondary btn-sm" data-inv-action="delete-item" data-id="${esc(item.id)}" aria-label="Eliminar artículo">🗑️</button>
                      </div>
                    </div>
                  </article>
                `;
              })
              .join('')}
          </div>`
    }
  `;
}

export function renderInventoryView(state) {
  const selectedCat = state.selectedInventoryCategory
    ? inventoryCategoryMeta(state.selectedInventoryCategory)
    : null;
  const totalItems = (state.inventoryItems || []).length;
  const totalUnits = (state.inventoryItems || []).reduce((s, it) => s + (Number(it.quantity) || 0), 0);

  return `
    <div class="list-stack" id="inv-root" style="padding-bottom:64px;">
      <div class="row-between" style="gap:8px;">
        <button type="button" class="btn btn-tonal btn-sm" data-inv-action="${selectedCat ? 'pick-category' : 'close-inventory'}" data-cat-id="">
          ← ${selectedCat ? 'Categorías' : 'Proyectos'}
        </button>
        <div style="min-width:0;flex:1;text-align:center;">
          <div style="font-size:15.5px;font-weight:800;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
            ${selectedCat ? `${selectedCat.icon} ${esc(selectedCat.label)}` : '📦 Inventario'}
          </div>
          <div class="muted" style="font-size:11px;">${totalItems} artículo${totalItems === 1 ? '' : 's'} · ${totalUnits} uds.</div>
        </div>
        <button type="button" class="btn btn-primary btn-sm" data-inv-action="add-item">+ Nuevo</button>
      </div>

      <div class="field" style="margin-bottom:2px;">
        <input class="input" id="inv-search-input" type="search" value="${esc(state.inventorySearch || '')}" placeholder="Buscar por nombre, código o detalle..." />
      </div>

      <div id="inv-dynamic-content" class="list-stack">
        ${renderInventoryContentHtml(state)}
      </div>
    </div>
  `;
}

export function openInventoryItemModal(existingItem = null, defaultCategory = 'CONSUMIBLES') {
  const isEdit = !!existingItem?.id;
  let currentPhotoUrl = existingItem?.photoUrl || '';
  const initialCat = inventoryCategoryMeta(existingItem?.category || defaultCategory).id;

  openModal(
    isEdit ? 'Editar artículo de inventario' : 'Nuevo artículo de inventario',
    `<form id="inv-item-form" class="list-stack">
      <div class="field">
        <label>Nombre *</label>
        <input class="input" id="inv-name" required maxlength="80" value="${esc(existingItem?.name || '')}" placeholder="Ej. Arnés de seguridad / Guantes" />
      </div>
      <div class="grid-2">
        <div class="field">
          <label>Código</label>
          <input class="input" id="inv-code" maxlength="40" value="${esc(existingItem?.code || '')}" placeholder="Ej. INV-042" />
        </div>
        <div class="field">
          <label>Cantidad *</label>
          <input class="input" id="inv-qty" type="number" min="0" max="1000000" required value="${existingItem ? Math.max(0, Number(existingItem.quantity) || 0) : 1}" />
        </div>
      </div>
      <div class="field">
        <label>Categoría *</label>
        <select class="select" id="inv-cat">
          ${INVENTORY_CATEGORIES.map(
            (cat) => `<option value="${esc(cat.id)}" ${cat.id === initialCat ? 'selected' : ''}>${cat.icon} ${esc(cat.label)}</option>`
          ).join('')}
        </select>
      </div>
      <div class="card-subtle">
        <div style="font-size:12.5px;font-weight:700;margin-bottom:6px;">Foto del artículo</div>
        <div style="display:flex;align-items:center;gap:10px;">
          <div id="inv-photo-preview" class="inv-modal-preview">
            ${
              currentPhotoUrl
                ? `<img src="${esc(currentPhotoUrl)}" alt="Vista previa" />`
                : `<span class="muted">Sin foto</span>`
            }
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
        <input class="input" id="inv-notes" maxlength="200" value="${esc(existingItem?.notes || '')}" placeholder="Ubicación, talla o estado..." />
      </div>
      <button class="btn btn-primary btn-block" type="submit" id="inv-submit-btn">
        ${isEdit ? 'Guardar cambios' : 'Agregar al inventario'}
      </button>
    </form>`,
    (body, close) => {
      const previewEl = body.querySelector('#inv-photo-preview');
      const clearPhotoBtn = body.querySelector('#inv-photo-clear');
      const fileInput = body.querySelector('#inv-photo-file');

      const refreshPreview = () => {
        if (previewEl) {
          previewEl.innerHTML = currentPhotoUrl
            ? `<img src="${esc(currentPhotoUrl)}" alt="Vista previa" />`
            : `<span class="muted">Sin foto</span>`;
        }
        if (clearPhotoBtn) {
          clearPhotoBtn.style.display = currentPhotoUrl ? 'inline-flex' : 'none';
        }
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
          await saveInventoryItem({
            id: existingItem?.id || '',
            name: body.querySelector('#inv-name').value,
            code: body.querySelector('#inv-code').value,
            category: body.querySelector('#inv-cat').value,
            quantity: Number(body.querySelector('#inv-qty').value || 0),
            photoUrl: currentPhotoUrl,
            notes: body.querySelector('#inv-notes').value,
          });
          close();
          showToast(isEdit ? 'Artículo actualizado' : 'Artículo agregado al inventario');
        } catch (err) {
          showToast(err.message || 'Error al guardar artículo');
          btn.disabled = false;
          btn.textContent = isEdit ? 'Guardar cambios' : 'Agregar al inventario';
        }
      };
    }
  );
}

export function bindInventoryEvents(root, getState, { setState }) {
  const invRoot = root.querySelector('#inv-root');
  if (!invRoot) return;

  const searchInput = invRoot.querySelector('#inv-search-input');
  searchInput?.addEventListener('input', () => {
    const state = getState();
    state.inventorySearch = searchInput.value;
    const dynamicEl = invRoot.querySelector('#inv-dynamic-content');
    if (dynamicEl) {
      dynamicEl.innerHTML = renderInventoryContentHtml(state);
    }
  });

  invRoot.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-inv-action]');
    if (!btn) return;
    const state = getState();
    const act = btn.dataset.invAction;

    if (act === 'close-inventory') {
      setState({ showInventoryView: false, selectedInventoryCategory: null, inventorySearch: '' });
    } else if (act === 'pick-category') {
      const catId = btn.dataset.catId || null;
      setState({ selectedInventoryCategory: catId });
    } else if (act === 'add-item') {
      openInventoryItemModal(null, state.selectedInventoryCategory || 'CONSUMIBLES');
    } else if (act === 'edit-item') {
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (item) openInventoryItemModal(item, item.category);
    } else if (act === 'step-qty') {
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (!item) return;
      const delta = Number(btn.dataset.delta || 0);
      const nextQty = Math.max(0, (Number(item.quantity) || 0) + delta);
      btn.disabled = true;
      try {
        await updateInventoryItemQuantity(item.id, nextQty);
      } catch (err) {
        showToast(err.message || 'No se pudo actualizar stock');
      } finally {
        btn.disabled = false;
      }
    } else if (act === 'delete-item') {
      const item = (state.inventoryItems || []).find((x) => x.id === btn.dataset.id);
      if (!item) return;
      openModal(
        'Eliminar artículo',
        `<div class="list-stack">
          <p style="margin:0;">¿Eliminar <strong>${esc(item.name)}</strong> del inventario?</p>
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
