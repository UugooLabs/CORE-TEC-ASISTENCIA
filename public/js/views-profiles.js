import {
  ADMIN_TIERS,
  APPROVAL_RESOLUTION_STATUS,
  APPROVAL_STATUS,
  APPROVAL_TYPES,
  ASSIGNABLE_ROLES,
  ATTENDANCE_REMINDER_PRESETS,
  COLLABORATOR_ROLES,
  EDITABLE_BUILT_IN_WORK_TYPES,
  ROLE_PREVIEW_OPTIONS,
  STANDALONE_BODEGA_PROJECT_ID,
  STANDALONE_OFICINA_PROJECT_ID,
  WORK_TYPES,
  approvalNotificationKey,
  buildAppReleaseShareText,
  canAccessExpenseModuleForUser,
  codeForWorkType,
  computeUserMonthlyProfileStats,
  countPendingExpenseTabBadges,
  createStandaloneAttendanceProject,
  currentTodayDateKey,
  deduplicateExpenseAuthorizations,
  defaultOvertimePolicy,
  defaultReminderConfig,
  disableExpenseSectionForAll,
  effectiveIsApproverAdmin,
  formatClpCurrency,
  formatIsoDateShortDisplay,
  formatLunchWindow,
  formatMonthTitleEs,
  formatRecordLocationSummary,
  isExpenseSectionVisibleForUser,
  isProjectAttendanceExempt,
  isStandaloneAttendanceProjectId,
  labelForWorkType,
  normalizeAppRelease,
  normalizeCodeCatalog,
  normalizeEmail,
  normalizePolicy,
  normalizeReminderConfig,
  normalizeWorkspaceExpenseSettings,
  pendingApprovalQueueKeySet,
  predefinedProjectCrewMembers,
  recordBelongsToUser,
  resolveAssignedProjectForAttendanceMember,
  resolveConciseCargoLabel,
  resolveProfileDisplayName,
  resolveWorkerProfileForIdentity,
  resolvedCodeForRecord,
  resolvedPlaceForRecord,
  roleForProject,
  sanitizeIsoDateKey,
} from './models.js';
import {
  approveAttendanceRequest,
  collectLiveBackupBundle,
  createCloudBackup,
  createProject,
  deleteCloudBackup,
  deleteWorkerProfile,
  enqueuePendingApprovalAction,
  isTransientOfflineError,
  loadCloudBackupBundle,
  migrateOwnAccountEmail,
  publishWorkspaceAppRelease,
  rejectAttendanceRequest,
  restoreBackupBundle,
  restoreCloudBackup,
  setWorkspaceAppReleaseNotificationsEnabled,
  updateOwnWorkerCertificationsAndLicense,
  updateOwnWorkerProfilePhoto,
  updateProjectDetails,
  updateWorkspaceCodeCatalog,
  updateWorkspaceExpenseSettings,
  upsertWorkerProfile,
} from './repository.js';
import {
  parsePortableBackupJson,
  summarizeBackupBundle,
} from './backup.js';
import {
  compressImageToDataUrl,
  esc,
  openModal,
  renderAvatar,
  showToast,
} from './ui-helpers.js';
import { openPastDateModal } from './views-attendance.js';
import { openTrashProjectsModal } from './views-projects.js';

function shiftProfileMonthKey(monthKey, delta) {
  const [yStr, mStr] = String(monthKey || currentTodayDateKey().slice(0, 7)).split('-');
  const d = new Date(Number(yStr) || new Date().getFullYear(), (Number(mStr) || 1) - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

function roleVisualClass(conciseCargo) {
  if (conciseCargo === 'Administrativo' || conciseCargo === 'Corporativo') return 'role-admin';
  if (conciseCargo === 'Invitado') return 'role-viewer';
  return 'role-worker';
}

export function renderProfilesTab(state) {
  const activeProjects = state.projects.filter((p) => !p.deleted);
  const allApprovals = Object.values(state.approvalsByProject).flat();
  const caps = state.capabilities;
  const isCorporateOnly = caps.effectiveAdminTier === 'CORPORATE';

  // Unread confirmations for my requests
  const unreadMine = allApprovals
    .filter(
      (r) =>
        normalizeEmail(r.requesterEmail) === state.userEmail &&
        r.status !== 'PENDING' &&
        !state.acknowledgedApprovalKeys.includes(approvalNotificationKey(r))
    )
    .sort((a, b) => (b.resolvedAtMillis || 0) - (a.resolvedAtMillis || 0));

  let inboxRequests = [];
  let inboxTitle = 'Mis Solicitudes';

  if (isCorporateOnly) {
    inboxRequests = allApprovals.filter((r) => normalizeEmail(r.requesterEmail) === state.userEmail);
    inboxTitle = 'Mis Confirmaciones';
  } else if (caps.canApproveAllAttendanceRequests) {
    inboxRequests = allApprovals.filter((r) => {
      if (isStandaloneAttendanceProjectId(r.projectId)) return true;
      const p = activeProjects.find((pr) => pr.id === r.projectId);
      return (p && effectiveIsApproverAdmin(p, caps, state.userEmail, state.userUid)) || normalizeEmail(r.requesterEmail) === state.userEmail;
    });
    inboxTitle = 'Bandeja';
  } else {
    inboxRequests = allApprovals.filter((r) => normalizeEmail(r.requesterEmail) === state.userEmail);
  }

  const hasInboxContent =
    caps.canApproveSupervisorInbox ||
    isCorporateOnly ||
    inboxRequests.length > 0;

  const queuedApprovalKeys = pendingApprovalQueueKeySet();
  const offlineQueuedCount = queuedApprovalKeys.size;
  const todayKey = currentTodayDateKey();

  const hasPendingActionable =
    !isCorporateOnly &&
    caps.canApproveSupervisorInbox &&
    inboxRequests.some(
      (r) =>
        !queuedApprovalKeys.has(`${r.projectId}_${r.id}`) &&
        canResolveApprovalRequest(r, activeProjects, caps, state)
    );

  const pendingCount = inboxRequests.filter(
    (r) =>
      !queuedApprovalKeys.has(`${r.projectId}_${r.id}`) &&
      canResolveApprovalRequest(r, activeProjects, caps, state)
  ).length;

  const activeInboxFilter = state.inboxHistoryFilter || 'ALL';
  const matchesInboxFilter = (req) => {
    if (activeInboxFilter === 'ALL') return true;
    const wt = String(req?.workType || 'PROYECTO').trim().toUpperCase();
    if (activeInboxFilter === 'OFICINA') return wt === 'OFICINA' || req?.projectId === STANDALONE_OFICINA_PROJECT_ID;
    if (activeInboxFilter === 'BODEGA') return wt === 'BODEGA' || req?.projectId === STANDALONE_BODEGA_PROJECT_ID;
    if (activeInboxFilter === 'PROYECTO') {
      return !isStandaloneAttendanceProjectId(req?.projectId) && wt !== 'OFICINA' && wt !== 'BODEGA';
    }
    return true;
  };
  const pendingInbox = inboxRequests.filter(
    (r) => r.status === 'PENDING' && !queuedApprovalKeys.has(`${r.projectId}_${r.id}`)
  );
  const resolvedInboxAll = inboxRequests.filter((r) => r.status !== 'PENDING');
  const filteredResolvedInbox = resolvedInboxAll.filter(matchesInboxFilter);
  const inboxFilterTabs = [
    { id: 'ALL', label: 'Todos' },
    { id: 'PROYECTO', label: 'Proyecto' },
    { id: 'OFICINA', label: 'Oficina' },
    { id: 'BODEGA', label: 'Bodega' },
  ];

  const renderInboxSection = () => `
    <div class="card">
      <button type="button" class="row-between" style="width:100%;background:none;border:none;padding:2px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-inbox">
        <div style="display:flex;align-items:center;gap:8px;min-width:0;">
          <div class="section-title">${esc(inboxTitle)}${inboxRequests.length > 0 ? ` (${inboxRequests.length})` : ''}</div>
          ${pendingCount > 0 ? `<span class="badge badge-amber">${pendingCount} pend.</span>` : ''}
        </div>
        <span style="font-size:14px;font-weight:800;flex-shrink:0;margin-left:8px;">${state.inboxExpanded ? '▲' : '▼'}</span>
      </button>
      ${
        state.inboxExpanded
          ? `<div style="margin-top:10px;border-top:1px solid var(--outline-variant);padding-top:10px;" class="list-stack">
              ${
                offlineQueuedCount > 0
                  ? `<div class="card-subtle" style="border-color:#d97706;background:rgba(217,119,6,0.1);font-size:12px;font-weight:600;color:#b45309;">
                      ${offlineQueuedCount} resolución(es) en cola offline · prevalecerá quien apruebe primero con red
                    </div>`
                  : ''
              }
              ${
                pendingInbox.length > 0
                  ? `<div class="list-stack">
                      ${pendingInbox
                        .map((r) => renderApprovalCard(r, activeProjects, caps, state, todayKey))
                        .join('')}
                    </div>`
                  : ''
              }
              <div>
                <div style="font-weight:800;font-size:13px;margin-bottom:6px;">Historial reciente (${filteredResolvedInbox.length})</div>
                <div class="chips-row" style="margin-bottom:8px;">
                  ${inboxFilterTabs
                    .map(
                      (tab) => `<button type="button" class="chip ${activeInboxFilter === tab.id ? 'selected' : ''}" data-action="set-inbox-filter" data-filter="${tab.id}">${esc(tab.label)}</button>`
                    )
                    .join('')}
                </div>
                ${
                  filteredResolvedInbox.length === 0
                    ? `<div class="muted" style="text-align:center;padding:12px;">Sin solicitudes en esta categoría.</div>`
                    : `<div class="list-stack">
                        ${filteredResolvedInbox
                          .slice(0, 30)
                          .map((r) => renderApprovalCard(r, activeProjects, caps, state))
                          .join('')}
                      </div>`
                }
              </div>
            </div>`
          : ''
      }
    </div>
  `;

  // Self unified profile/ficha data
  const cards = buildWorkerDirectoryCards(state, activeProjects);
  const selfCard =
    cards.find((c) => c.email === state.userEmail) || {
      email: state.userEmail,
      displayName: state.userDisplayName || state.userEmail.split('@')[0],
      photoUrl: state.userPhotoUrl || resolveKnownGooglePhoto(state.userEmail, state, activeProjects),
      userCode: '',
      role: caps.isAnyAdminEffective ? 'ADMIN' : 'EDITOR',
      roleLabel: caps.isAnyAdminEffective ? 'Administrativo' : 'Mi Ficha',
      isAdmin: caps.isAnyAdminEffective,
      ficha: null,
    };
  const selfAssignments = activeProjects
    .filter((p) => (p.memberEmails || []).some((e) => normalizeEmail(e) === state.userEmail))
    .map((p) => ({ project: p, role: roleForProject(p, state.userEmail, state.userUid) }));
  const selfConciseCargo = resolveConciseCargoLabel(state.userEmail, selfAssignments, state.workerProfiles);
  const selfTierLabel = selfConciseCargo === 'Administrativo'
    ? `Administrativo · ${ADMIN_TIERS[caps.effectiveAdminTier || 'NORMAL']?.shortLabel || 'Gold'}`
    : selfConciseCargo;

  // Monthly labor summary for docked self section
  const allRecords = Object.values(state.attendanceByProject || {}).flat();
  const monthKey = state.attSelectedMonth || currentTodayDateKey().slice(0, 7);
  const policyByProject = {};
  activeProjects.forEach((p) => {
    policyByProject[p.id] = normalizePolicy(p.overtimePolicy || defaultOvertimePolicy());
  });
  if (state.workspaceSchedules) {
    Object.entries(state.workspaceSchedules).forEach(([k, v]) => {
      if (v) policyByProject[k] = normalizePolicy(v);
    });
  }
  const selfStats = computeUserMonthlyProfileStats({
    allRecords,
    monthKey,
    targetUserEmail: state.userEmail,
    targetDisplayName: selfCard.displayName,
    defaultPolicy: defaultOvertimePolicy(),
    policyByProject,
    projects: activeProjects,
    workerProfiles: state.workerProfiles,
  });

  // Collaborator fichas excluding self (visible to Platinum / Gold admins)
  const otherFichas = (state.workerProfiles || [])
    .filter((w) => {
      const em = normalizeEmail(w.email);
      return em && em !== state.userEmail;
    })
    .sort((a, b) => String(a.displayName || a.email).localeCompare(String(b.displayName || b.email)));

  // Collaborators across projects for 3x4 cards
  const projectCollabEntries = buildProjectCollaboratorDirectory(state, activeProjects);
  const selfRoleClass = roleVisualClass(selfConciseCargo);
  const selfMonthTitle = formatMonthTitleEs(monthKey);
  const needsNotifPrompt =
    typeof Notification !== 'undefined' && Notification.permission === 'default';

  return `
    <div class="list-stack">
      <div class="profile-header-row">
        <div class="profile-page-title">Perfil</div>
        ${caps.isPlatinumEffective ? '<span class="badge badge-green">Respaldos 24h</span>' : ''}
      </div>

      ${
        needsNotifPrompt
          ? `<div class="card-subtle" style="display:flex;align-items:center;justify-content:space-between;gap:10px;border-radius:16px;">
              <div style="font-weight:700;font-size:13.5px;min-width:0;flex:1;">🔔 Activar notificaciones</div>
              <button type="button" class="btn btn-tonal btn-sm" data-action="request-notification-perm">Activar</button>
            </div>`
          : ''
      }

      ${
        unreadMine.length > 0
          ? `<div class="card" style="border-color:var(--primary);">
              <div class="row-between" style="margin-bottom:8px;">
                <strong style="font-size:14.5px;">Confirmaciones recientes (${unreadMine.length})</strong>
                <button class="btn btn-tonal btn-sm" data-action="ack-all-confirmations">Marcar leídas</button>
              </div>
              <div class="list-stack">
                ${unreadMine
                  .slice(0, 5)
                  .map((r) => {
                    const approved = r.status === 'APPROVED';
                    return `<div class="banner ${approved ? 'banner-approved' : 'banner-rejected'}" style="padding:9px 11px;">
                      <div class="row-between">
                        <strong>${approved ? '✓ Aprobada' : '✕ Rechazada'} · ${esc(r.projectName)}</strong>
                        <span class="muted" style="color:inherit;">${esc(r.displayDate || r.dateKey)}</span>
                      </div>
                      <div style="font-size:12.5px;">
                        ${esc(APPROVAL_TYPES[r.requestType]?.label || r.requestType)} · ${esc(r.targetUserName || r.targetUserEmail)}
                        ${r.resolvedByName ? `<br/>Por: ${esc(r.resolvedByName)} (Administrativo)` : ''}
                        ${r.resolutionNote ? `<br/><strong>Motivo:</strong> ${esc(r.resolutionNote)}` : ''}
                      </div>
                    </div>`;
                  })
                  .join('')}
              </div>
            </div>`
          : ''
      }

      ${hasInboxContent && hasPendingActionable ? renderInboxSection() : ''}

      <div class="card self-profile-card ${selfRoleClass}">
        <button type="button" style="display:flex;align-items:center;gap:14px;width:100%;background:none;border:none;padding:0;margin-bottom:8px;text-align:left;cursor:pointer;color:inherit;" data-action="open-ficha" data-email="${esc(state.userEmail)}">
          <div class="avatar-ring ${selfRoleClass}">
            ${renderAvatar(selfCard.photoUrl, selfCard.displayName, true)}
          </div>
          <div style="flex:1;min-width:0;">
            <div style="font-weight:800;font-size:17px;line-height:1.2;">${esc(selfCard.displayName)}</div>
            <div class="muted" style="font-size:12.5px;word-break:break-all;">${esc(state.userEmail)}</div>
            <div style="display:flex;gap:5px;flex-wrap:wrap;margin-top:6px;">
              <span class="badge ${selfCard.isAdmin ? 'badge-amber' : 'badge-green'}">${esc(selfTierLabel)}</span>
              ${selfCard.userCode ? `<span class="badge">Cód. ${esc(selfCard.userCode)}</span>` : ''}
            </div>
          </div>
          <span class="muted" style="font-size:18px;font-weight:800;flex-shrink:0;">›</span>
        </button>

        ${
          (selfCard.ficha && (selfCard.ficha.irataLevel || selfCard.ficha.gwoCert || selfCard.ficha.driverLicense)) || selfAssignments.length > 0
            ? `<div class="chips-row" style="margin-bottom:6px;">
                ${selfCard.ficha?.irataLevel ? `<span class="badge badge-green">🛡 ${esc(selfCard.ficha.irataLevel)}${selfCard.ficha.irataRenewalDate ? ` (${esc(selfCard.ficha.irataRenewalDate)})` : ''}</span>` : ''}
                ${selfCard.ficha?.gwoCert ? `<span class="badge badge-amber">🎓 ${esc(selfCard.ficha.gwoCert)}${selfCard.ficha.gwoRenewalDate ? ` (${esc(selfCard.ficha.gwoRenewalDate)})` : ''}</span>` : ''}
                ${selfCard.ficha?.driverLicense ? `<span class="badge">🚗 Lic. ${esc(selfCard.ficha.driverLicense)}</span>` : ''}
                ${selfAssignments.length > 0 ? `<span class="badge badge-green">${selfAssignments.length} proyecto${selfAssignments.length === 1 ? '' : 's'}</span>` : ''}
              </div>`
            : ''
        }
        <div style="border-top:1px solid var(--outline-variant);padding-top:10px;">
          <button type="button" class="row-between" style="width:100%;background:none;border:none;padding:4px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-self-labor-ficha">
            <div style="min-width:0;flex:1;">
              <div style="font-weight:800;font-size:13.5px;">📅 Mi Ficha Laboral · ${esc(selfMonthTitle)}</div>
              <div class="muted" style="font-size:12px;">
                Proy ${selfStats.projectDaysCount}d · Bod ${selfStats.bodegaDaysCount}d · Casa ${selfStats.casaDaysCount}d${selfStats.standbyDaysCount > 0 ? ` · SB ${selfStats.standbyDaysCount}d` : ''}
              </div>
            </div>
            <span style="font-size:14px;font-weight:800;margin-left:8px;">${state.selfLaborFichaExpanded ? '▲' : '▼'}</span>
          </button>
          ${
            state.selfLaborFichaExpanded
              ? `<div style="margin-top:10px;" class="list-stack">
                  <div class="att-month-bar">
                    <button type="button" class="att-month-nav-btn" data-action="prev-prof-month" aria-label="Mes anterior">◀</button>
                    <div class="att-month-title" style="font-size:14px;">${esc(selfMonthTitle)}</div>
                    <button type="button" class="att-month-nav-btn" data-action="next-prof-month" aria-label="Mes siguiente">▶</button>
                  </div>
                  ${renderProfileCalendarBlockHtml(selfStats, state, activeProjects, {
                    selectedDateKey: state.selfCalSelectedDateKey || '',
                    calAction: 'select-self-cal-day',
                    detailId: 'self-cal-day-detail',
                    targetEmail: state.userEmail,
                  })}
                  <button class="btn btn-secondary btn-sm btn-block" data-action="open-ficha" data-email="${esc(state.userEmail)}">Ver ficha completa</button>
                </div>`
              : ''
          }
        </div>
      </div>

      ${
        canAccessExpenseModuleForUser(state.workspaceExpenseSettings, state.userEmail)
          ? `<div class="card" style="padding:14px;">
              <div class="row-between" style="gap:10px;align-items:center;">
                <div style="display:flex;align-items:center;gap:10px;min-width:0;flex:1;">
                  <span style="font-size:24px;">💼</span>
                  <div style="min-width:0;flex:1;">
                    <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
                      <span style="font-weight:800;font-size:15px;">Billetera y Gastos</span>
                      ${
                        (() => {
                          const totalBadges = countPendingExpenseTabBadges({
                            userEmail: state.userEmail,
                            settings: state.workspaceExpenseSettings,
                            authorizations: state.expenseAuthorizations,
                            advances: state.expenseAdvances,
                          });
                          return totalBadges > 0
                            ? `<span class="badge badge-amber">${totalBadges} pendiente${totalBadges === 1 ? '' : 's'}</span>`
                            : '';
                        })()
                      }
                    </div>
                    <div class="muted" style="font-size:12px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(
                      [
                        `Saldo ${formatClpCurrency(state.expenseWallet?.balanceClp || 0)}`,
                        `${(state.expenseReports || []).length} rendición(es)`,
                        state.userExpenseProfile?.signatureDataUrl ? 'Firma guardada' : 'Sin firma',
                      ]
                        .filter(Boolean)
                        .join(' · ')
                    )}</div>
                  </div>
                </div>
                <button type="button" class="btn btn-primary btn-sm" data-action="open-expense-reports">Abrir</button>
              </div>
            </div>`
          : ''
      }

      ${hasInboxContent && !hasPendingActionable ? renderInboxSection() : ''}

      ${
        caps.canManageWorkerProfiles
          ? `<div class="card">
              <button type="button" class="row-between" style="width:100%;background:none;border:none;padding:2px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-fichas">
                <div class="section-title">Fichas (${otherFichas.length})</div>
                <span style="font-size:14px;font-weight:800;">${state.fichasExpanded ? '▲' : '▼'}</span>
              </button>
              ${
                state.fichasExpanded
                  ? `<div style="margin-top:12px;border-top:1px solid var(--outline-variant);padding-top:12px;">
                      <button class="btn btn-primary btn-sm btn-block" style="margin-bottom:10px;" data-action="new-worker-ficha">+ Nueva ficha</button>
                      ${
                        otherFichas.length === 0
                          ? `<div class="muted" style="text-align:center;padding:12px;">Sin fichas registradas.</div>`
                          : `<div class="list-stack">
                              ${otherFichas
                                .map((f) => renderCollaboratorFichaCardHtml(f, state, activeProjects))
                                .join('')}
                            </div>`
                      }
                    </div>`
                  : ''
              }
            </div>`
          : ''
      }

      <div class="prof-section-head">
        <span style="font-size:18px;">👥</span>
        <div class="section-title">Equipo (${projectCollabEntries.length})</div>
      </div>
      ${
        projectCollabEntries.length === 0
          ? `<div class="card" style="padding:14px;"><div class="muted" style="text-align:center;">Sin colaboradores registrados.</div></div>`
          : `<div class="collab-grid-3">
              ${projectCollabEntries
                .map((entry) => {
                  const isSelf = entry.email === state.userEmail;
                  const cRoleCls = roleVisualClass(entry.conciseCargo);
                  const badgeCls =
                    cRoleCls === 'role-admin' ? 'badge-amber' : cRoleCls === 'role-viewer' ? '' : 'badge-green';
                  return `<button type="button" class="collab-card-3x4 ${isSelf ? 'is-self' : ''}" data-action="open-ficha" data-email="${esc(entry.email)}">
                    <div class="avatar-ring is-sm ${cRoleCls}">
                      ${renderAvatar(entry.photoUrl, entry.displayName, false)}
                    </div>
                    <div class="collab-name">${esc(isSelf ? `${entry.displayName} (Tú)` : entry.displayName)}</div>
                    <span class="badge ${badgeCls}" style="max-width:100%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(entry.conciseCargo)}</span>
                  </button>`;
                })
                .join('')}
            </div>`
      }

      ${caps.canManageWorkerProfiles ? renderCodesProjectsSettingsCard(state, activeProjects, caps) : ''}

      ${renderShiftReminderSettingsCard(state)}

      ${caps.isPlatinumEffective ? renderBackupRecoveryCard(state) : ''}

      ${caps.isPlatinumEffective ? renderAppReleasePublisherCard(state) : ''}

      ${caps.isPlatinumEffective ? renderExpenseVisibilitySettingsCard(state) : ''}

      <div class="card">
        <div class="section-header" style="margin-bottom:8px;">
          <div>
            <div class="section-title">Apariencia (Claro / Oscuro)</div>
          </div>
        </div>
        <div class="segmented-3">
          <button type="button" class="segmented-btn ${(state.themeMode || 'light') === 'system' ? 'selected' : ''}" data-action="set-theme" data-theme-val="system">📱 Sistema</button>
          <button type="button" class="segmented-btn ${state.themeMode === 'light' ? 'selected' : ''}" data-action="set-theme" data-theme-val="light">☀️ Claro</button>
          <button type="button" class="segmented-btn ${state.themeMode === 'dark' ? 'selected' : ''}" data-action="set-theme" data-theme-val="dark">🌙 Oscuro</button>
        </div>
      </div>

      ${
        caps.canRotateRoles
          ? `<div class="card" style="${caps.isPreviewActive ? 'border-color:var(--tertiary);border-width:1.5px;' : ''}">
              <div class="row-between" style="margin-bottom:8px;">
                <div style="min-width:0;flex:1;">
                  <div class="section-title">⇄ Rotación de Roles</div>
                  ${caps.isPreviewActive ? `<div class="section-subtitle" style="color:var(--primary);">Vista: ${esc(caps.activePreview.label)}</div>` : ''}
                </div>
                ${caps.isPreviewActive ? `<button type="button" class="btn btn-tonal btn-sm" data-shell-action="reset-role">Restaurar</button>` : ''}
              </div>
              <div class="chips-row">
                ${ROLE_PREVIEW_OPTIONS.map((opt) => {
                  const isSel = !caps.activePreview ? opt.id === 'ADMIN_PLATINUM' : caps.activePreview.id === opt.id;
                  return `<button type="button" class="chip ${isSel ? 'selected' : ''}" data-action="pick-role-preview" data-preview-id="${esc(opt.id)}">${esc(opt.shortLabel)}</button>`;
                }).join('')}
              </div>
            </div>`
          : ''
      }

      <div style="padding-top:4px;">
        <button type="button" class="btn-signout-outline" data-shell-action="sign-out">↪ Cerrar sesión</button>
      </div>
    </div>
  `;
}

function renderCodesProjectsSettingsCard(state, activeProjects, caps) {
  const expanded = !!state.settingsCodesExpanded;
  const catalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const customActivities = catalog.customActivities || [];
  const trashedCount = (state.projects || []).filter((p) => p.deleted).length;
  return `
    <div class="card">
      <button type="button" class="row-between" style="width:100%;background:none;border:none;padding:2px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-settings-codes">
        <div class="section-title">Ajustes · Códigos y Proyectos</div>
        <span style="font-size:14px;font-weight:800;">${expanded ? '▲' : '▼'}</span>
      </button>
      ${
        expanded
          ? `<div style="margin-top:12px;border-top:1px solid var(--outline-variant);padding-top:12px;" class="list-stack">
              <div class="card-subtle">
                <div style="font-weight:800;font-size:13.5px;margin-bottom:8px;">Códigos de asistencia globales</div>
                <form id="settings-builtin-codes-form" class="list-stack">
                  ${EDITABLE_BUILT_IN_WORK_TYPES.map((wtKey) => {
                    const baseLabel = WORK_TYPES[wtKey]?.label || wtKey;
                    const curCode = codeForWorkType(catalog, wtKey);
                    const curLabel = labelForWorkType(catalog, wtKey);
                    return `<div style="display:grid;grid-template-columns:90px 1fr;gap:8px;align-items:end;">
                      <div class="field" style="margin:0;">
                        <label>Cód. ${esc(baseLabel)}</label>
                        <input class="input" data-builtin-code="${wtKey}" value="${esc(curCode)}" maxlength="30" />
                      </div>
                      <div class="field" style="margin:0;">
                        <label>Nombre visible</label>
                        <input class="input" data-builtin-label="${wtKey}" value="${esc(curLabel)}" maxlength="60" required />
                      </div>
                    </div>`;
                  }).join('')}
                  <button class="btn btn-primary btn-sm btn-block" type="submit" style="margin-top:4px;">Guardar códigos base</button>
                </form>
              </div>

              <div class="card-subtle">
                <div class="row-between" style="margin-bottom:8px;">
                  <div style="font-weight:800;font-size:13.5px;">Actividades personalizadas (${customActivities.length})</div>
                  <button class="btn btn-tonal btn-sm" type="button" data-action="add-custom-activity">+ Agregar</button>
                </div>
                ${
                  customActivities.length === 0
                    ? `<div class="muted">Sin actividades personalizadas. Agrega una para usarla al marcar asistencia.</div>`
                    : `<div class="list-stack">
                        ${customActivities
                          .map(
                            (act) => `<div class="card" style="padding:10px;" data-custom-row="${esc(act.id)}">
                              <div class="row-between">
                                <div>
                                  <strong>${esc(act.code)} · ${esc(act.label)}</strong>
                                </div>
                                <button class="btn btn-danger btn-sm" type="button" data-action="delete-custom-activity" data-act-id="${esc(act.id)}">Eliminar</button>
                              </div>
                            </div>`
                          )
                          .join('')}
                      </div>`
                }
              </div>

              <div class="card-subtle">
                <div class="row-between" style="margin-bottom:8px;">
                  <div style="font-weight:800;font-size:13.5px;">Proyectos (${activeProjects.length})</div>
                  ${caps.isPlatinumEffective ? `<button class="btn btn-primary btn-sm" type="button" data-action="settings-new-project">+ Nuevo proyecto</button>` : ''}
                </div>
                ${
                  activeProjects.length === 0
                    ? `<div class="muted">No hay proyectos activos.</div>`
                    : `<div class="list-stack">
                        ${activeProjects
                          .map(
                            (p) => `<div class="card" style="padding:10px;">
                              <div class="row-between">
                                <div style="min-width:0;flex:1;">
                                  <div style="font-weight:700;">${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}</div>
                                  <div class="muted">${esc(p.siteName || 'Parque eólico')}${p.displaced ? ' · Desplazado (fuera de casa)' : ''}${(p.startDate || p.endDate) ? ` · ${esc(formatIsoDateShortDisplay(p.startDate) || '—')} a ${esc(formatIsoDateShortDisplay(p.endDate) || '—')}` : ''}</div>
                                </div>
                                <button class="btn btn-secondary btn-sm" type="button" data-action="settings-edit-project" data-id="${esc(p.id)}">Editar</button>
                              </div>
                            </div>`
                          )
                          .join('')}
                      </div>`
                }
                ${
                  caps.isPlatinumEffective
                    ? `<button class="btn btn-secondary btn-sm btn-block" type="button" style="margin-top:10px;" data-action="settings-open-trash">🗑️ Papelera de proyectos (${trashedCount})</button>`
                    : ''
                }
              </div>
            </div>`
          : ''
      }
    </div>
  `;
}

function renderCollaboratorFichaCardHtml(ficha, state, activeProjects) {
  const cleanEmail = normalizeEmail(ficha.email);
  const photoUrl = ficha.photoUrl || resolveKnownGooglePhoto(cleanEmail, state, activeProjects);
  const memberProjs = activeProjects.filter((p) =>
    (p.memberEmails || []).some((e) => normalizeEmail(e) === cleanEmail)
  );
  const roleShort =
    ficha.role === 'ADMIN' || ficha.role === 'OWNER'
      ? `Administrativo · ${ADMIN_TIERS[ficha.adminTier || 'NORMAL']?.shortLabel || 'Gold'}`
      : COLLABORATOR_ROLES[ficha.role]?.shortLabel || 'Técnico';
  const contractEndFmt = formatIsoDateShortDisplay(ficha.contractEndDate);
  const assignByProjId = new Map(
    (Array.isArray(ficha.projectAssignments) ? ficha.projectAssignments : []).map((a) => [a.projectId, a])
  );
  const projDisplayList = memberProjs.map((p) => {
    const base = p.code ? `${p.code} · ${p.name}` : p.name;
    const pa = assignByProjId.get(p.id);
    const sFmt = formatIsoDateShortDisplay(pa?.startDate);
    const eFmt = formatIsoDateShortDisplay(pa?.endDate);
    return sFmt || eFmt ? `${base} [${sFmt || '—'} - ${eFmt || '—'}]` : base;
  });

  return `
    <div class="card-subtle" style="cursor:pointer;" data-action="open-ficha" data-email="${esc(cleanEmail)}">
      <div style="display:flex;align-items:center;gap:12px;margin-bottom:8px;">
        ${renderAvatar(photoUrl, ficha.displayName || cleanEmail, false)}
        <div style="flex:1;min-width:0;">
          <div style="font-weight:800;font-size:14.5px;line-height:1.2;">${esc(ficha.displayName || cleanEmail.split('@')[0])}</div>
          <div class="muted" style="font-size:12px;word-break:break-all;">${esc(cleanEmail)}</div>
          <div style="display:flex;gap:5px;flex-wrap:wrap;margin-top:4px;">
            <span class="badge ${ficha.role === 'ADMIN' || ficha.role === 'OWNER' ? 'badge-amber' : 'badge-green'}">${esc(roleShort)}</span>
            ${(ficha.role === 'ADMIN' || ficha.role === 'OWNER') && (ficha.adminTier || 'NORMAL') !== 'CORPORATE' && ficha.canApproveAttendance === false ? `<span class="badge badge-standby">Sin aprob. asistencia</span>` : ''}
            ${ficha.userCode ? `<span class="badge">Cód. ${esc(ficha.userCode)}</span>` : ''}
            ${ficha.temporaryWarehouseKeeper ? `<span class="badge badge-bodega">Bod. temp</span>` : ''}
          </div>
        </div>
        <span class="muted" style="font-weight:800;">›</span>
      </div>
      ${
        ficha.irataLevel || ficha.gwoCert || ficha.driverLicense || contractEndFmt
          ? `<div style="display:flex;gap:5px;flex-wrap:wrap;margin-bottom:6px;">
              ${ficha.irataLevel ? `<span class="badge badge-green">IRATA: ${esc(ficha.irataLevel)}${ficha.irataRenewalDate ? ` · ${esc(ficha.irataRenewalDate)}` : ''}</span>` : ''}
              ${ficha.gwoCert ? `<span class="badge badge-amber">GWO: ${esc(ficha.gwoCert)}${ficha.gwoRenewalDate ? ` · ${esc(ficha.gwoRenewalDate)}` : ''}</span>` : ''}
              ${ficha.driverLicense ? `<span class="badge">Lic. ${esc(ficha.driverLicense)}</span>` : ''}
              ${contractEndFmt ? `<span class="badge">Fin contrato: ${esc(contractEndFmt)}</span>` : ''}
            </div>`
          : ''
      }
      ${
        projDisplayList.length === 0
          ? `<span class="badge">Sin proyecto</span>`
          : `<div class="muted" style="font-size:11.5px;"><strong>Proyectos:</strong> ${esc(projDisplayList.join(', '))}</div>`
      }
    </div>
  `;
}

function renderShiftReminderSettingsCard(state) {
  const expanded = !!state.reminderSettingsExpanded;
  const cfg = normalizeReminderConfig(state.reminderConfig);
  const activeProjects = (state.projects || []).filter((p) => !p.deleted);
  const mutedSet = new Set(cfg.mutedProjectIds || []);
  const matchingPreset = ATTENDANCE_REMINDER_PRESETS.find(
    (p) =>
      cfg.enabled &&
      cfg.entryBeforeMinutes === p.entryBeforeMinutes &&
      cfg.entryAfterMinutes === p.entryAfterMinutes &&
      cfg.entryAfterRepeatMinutes === p.entryAfterRepeatMinutes &&
      cfg.exitBeforeMinutes === p.exitBeforeMinutes &&
      cfg.exitAfterRepeatMinutes === p.exitAfterRepeatMinutes
  );

  const inSummary = [
    cfg.entryBeforeMinutes > 0 ? `${cfg.entryBeforeMinutes}m antes` : '',
    cfg.entryAfterMinutes > 0 ? `${cfg.entryAfterMinutes}m después` : '',
    cfg.entryAfterRepeatMinutes > 0 ? `cada ${cfg.entryAfterRepeatMinutes}m` : '',
  ]
    .filter(Boolean)
    .join(' / ') || 'desactivado';
  const outSummary = [
    cfg.exitBeforeMinutes > 0 ? `${cfg.exitBeforeMinutes}m antes` : '',
    cfg.exitAfterRepeatMinutes > 0 ? `cada ${cfg.exitAfterRepeatMinutes}m` : '',
  ]
    .filter(Boolean)
    .join(' / ') || 'desactivado';
  const mutedPart = mutedSet.size > 0 ? ` · ${mutedSet.size} proy. sil.` : '';
  const summary = cfg.enabled
    ? `Ingreso: ${inSummary} · Salida: ${outSummary}${mutedPart}`
    : 'Recordatorios desactivados';
  const needsWebPerm =
    typeof Notification !== 'undefined' && Notification.permission !== 'granted';

  return `
    <div class="card">
      <button type="button" class="row-between" style="width:100%;background:none;border:none;padding:2px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-reminder-settings">
        <div>
          <div class="section-title">Notificaciones de jornada</div>
          <div class="section-subtitle">${esc(summary)}</div>
        </div>
        <span style="font-size:14px;font-weight:800;">${expanded ? '▲' : '▼'}</span>
      </button>
      ${
        expanded
          ? `<div style="margin-top:12px;border-top:1px solid var(--outline-variant);padding-top:12px;" class="list-stack">
              ${
                needsWebPerm
                  ? `<div class="banner banner-pending" style="display:flex;align-items:center;justify-content:space-between;gap:8px;font-size:12px;">
                      <span>Permiso de notificaciones del navegador pendiente.</span>
                      <button type="button" class="btn btn-tonal btn-sm" data-action="request-notification-perm">Activar permiso</button>
                    </div>`
                  : ''
              }
              <form id="settings-reminder-form" class="list-stack">
                <label class="card-subtle" style="display:flex;align-items:center;justify-content:space-between;gap:10px;cursor:pointer;">
                  <strong style="font-size:13px;">Recordatorios de ingreso y salida</strong>
                  <input type="checkbox" id="rem-enabled" ${cfg.enabled ? 'checked' : ''} />
                </label>
                <div>
                  <div style="font-size:12.5px;font-weight:700;margin-bottom:6px;">Frecuencia rápida</div>
                  <div class="chips-row">
                    ${ATTENDANCE_REMINDER_PRESETS.map(
                      (p) => `<button type="button" class="chip ${matchingPreset?.id === p.id ? 'selected' : ''}" data-action="apply-reminder-preset" data-preset="${esc(p.id)}">${esc(p.label)}</button>`
                    ).join('')}
                  </div>
                </div>
                <div class="grid-2">
                  <div class="field" style="margin:0;">
                    <label>Antes de ingreso (min)</label>
                    <input class="input" type="number" min="0" max="120" id="rem-entry-before" value="${cfg.entryBeforeMinutes}" />
                  </div>
                  <div class="field" style="margin:0;">
                    <label>Tras ingreso si no marca (min)</label>
                    <input class="input" type="number" min="0" max="120" id="rem-entry-after" value="${cfg.entryAfterMinutes}" />
                  </div>
                </div>
                <div class="field" style="margin:0;">
                  <label>Repetir ingreso si no marca (cada N min)</label>
                  <input class="input" type="number" min="0" max="180" id="rem-entry-repeat" value="${cfg.entryAfterRepeatMinutes}" />
                </div>
                <div class="grid-2">
                  <div class="field" style="margin:0;">
                    <label>Antes de salida (min)</label>
                    <input class="input" type="number" min="0" max="120" id="rem-exit-before" value="${cfg.exitBeforeMinutes}" />
                  </div>
                  <div class="field" style="margin:0;">
                    <label>Repetir tras salida (min)</label>
                    <input class="input" type="number" min="0" max="180" id="rem-exit-repeat" value="${cfg.exitAfterRepeatMinutes}" />
                  </div>
                </div>
                ${
                  activeProjects.length > 0
                    ? `<div style="border-top:1px solid var(--outline-variant);padding-top:10px;">
                        <div style="font-size:12.5px;font-weight:700;margin-bottom:8px;">Silenciar por proyecto</div>
                        <div class="chips-row">
                          ${activeProjects
                            .map((proj) => {
                              const muted = mutedSet.has(proj.id);
                              const exempt = isProjectAttendanceExempt(proj, state.userEmail);
                              const title = `${proj.code ? `${proj.code} · ` : ''}${proj.name}${exempt ? ' (No marca)' : ''}`;
                              return `<label class="chip ${muted ? 'selected' : ''}" style="cursor:pointer;">
                                <input type="checkbox" data-rem-mute-proj="${esc(proj.id)}" ${muted ? 'checked' : ''} style="margin-right:4px;" />
                                <span>${esc(title)}</span>
                              </label>`;
                            })
                            .join('')}
                        </div>
                      </div>`
                    : ''
                }
                <div class="grid-2" style="margin-top:4px;">
                  <button class="btn btn-secondary btn-sm" type="button" data-action="reset-reminder-config">Por defecto</button>
                  <button class="btn btn-primary btn-sm" type="submit">Guardar</button>
                </div>
              </form>
            </div>`
          : ''
      }
    </div>
  `;
}

function renderBackupRecoveryCard(state) {
  const backups = Array.isArray(state.backups) ? state.backups : [];
  const expanded = !!state.backupsExpanded;
  const formatDate = (ms) => {
    if (!ms) return 'Sin fecha';
    try {
      return new Intl.DateTimeFormat('es-CL', {
        day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
      }).format(new Date(ms));
    } catch {
      return new Date(ms).toLocaleString();
    }
  };
  const lastMs = backups[0]?.createdAtMillis || 0;

  return `
    <div class="card">
      <button class="row-between" style="width:100%;background:none;border:none;padding:2px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-backups">
        <div>
          <div class="section-title">Copias de respaldo y recuperación</div>
          <div class="section-subtitle">${lastMs ? `Último: ${esc(formatDate(lastMs))}` : 'Auto cada 24h · Archivo .json'} · ${backups.length} en nube</div>
        </div>
        <span style="font-size:14px;font-weight:800;">${expanded ? '▲' : '▼'}</span>
      </button>

      ${
        expanded
          ? `<div style="margin-top:12px;border-top:1px solid var(--outline-variant);padding-top:12px;">
              <div class="list-stack" style="margin-bottom:12px;">
                <button class="btn btn-primary btn-block" data-action="create-cloud-backup">Crear respaldo en la nube ahora</button>
                <div class="grid-2">
                  <button class="btn btn-tonal btn-sm" data-action="export-backup-json">Exportar .json</button>
                  <label class="btn btn-secondary btn-sm" style="cursor:pointer;display:flex;align-items:center;justify-content:center;gap:4px;">
                    Recuperar .json
                    <input type="file" accept=".json,application/json" id="import-backup-file" style="display:none;" />
                  </label>
                </div>
              </div>

              ${
                backups.length === 0
                  ? `<div class="muted" style="text-align:center;padding:8px;">Aún no hay respaldos en la nube.</div>`
                  : `<div class="list-stack">
                      ${backups
                        .slice(0, 12)
                        .map(
                          (b) => `<div class="card-subtle">
                            <div class="row-between" style="gap:8px;">
                              <div>
                                <strong style="font-size:13.5px;">${esc(b.label || formatDate(b.createdAtMillis))}</strong>
                                <div class="muted">${b.projectCount || 0} proyectos · ${b.taskCount || 0} turbinas/palas</div>
                              </div>
                              <div style="display:flex;gap:6px;flex-shrink:0;">
                                <button class="btn btn-primary btn-sm" data-action="restore-cloud-backup" data-backup-id="${esc(b.id)}">Recuperar</button>
                                <button class="btn btn-tonal btn-sm" data-action="export-cloud-backup" data-backup-id="${esc(b.id)}" title="Exportar JSON">⬇</button>
                                <button class="btn btn-danger btn-sm" data-action="delete-cloud-backup" data-backup-id="${esc(b.id)}" title="Eliminar">🗑</button>
                              </div>
                            </div>
                          </div>`
                        )
                        .join('')}
                    </div>`
              }
            </div>`
          : ''
      }
    </div>
  `;
}

function renderAppReleasePublisherCard(state) {
  const expanded = !!state.appReleaseExpanded;
  const rel = normalizeAppRelease(state.appRelease);
  const formatDate = (ms) => {
    if (!ms) return '';
    try {
      return new Intl.DateTimeFormat('es-CL', {
        day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
      }).format(new Date(ms));
    } catch {
      return '';
    }
  };
  const notifActive = rel ? rel.notificationsEnabled !== false : true;
  return `
    <div class="card">
      <button type="button" class="row-between" style="width:100%;background:none;border:none;padding:2px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-app-release">
        <div>
          <div class="section-title">Actualización APK Android (Platinum)</div>
          <div class="section-subtitle" style="${rel && !notifActive ? 'color:var(--error);font-weight:700;' : ''}">${
            rel
              ? `Publicada: v${esc(rel.latestVersionName)} (cód. ${rel.latestVersionCode})${rel.mandatory ? ' · Obligatoria' : ''}${!notifActive ? ' · Notif. desactivada' : ''}`
              : 'Publicar versión nueva del APK para el equipo'
          }</div>
        </div>
        <span style="font-size:14px;font-weight:800;">${expanded ? '▲' : '▼'}</span>
      </button>
      ${
        expanded
          ? `<div style="margin-top:12px;border-top:1px solid var(--outline-variant);padding-top:12px;" class="list-stack">
              ${
                rel && !notifActive
                  ? `<div class="att-modal-notice is-warn">🔕 Notificación desactivada: los usuarios ya no verán el aviso de actualización para esta versión.</div>`
                  : ''
              }
              ${
                rel
                  ? `<div class="card-subtle list-stack" style="gap:6px;">
                      <div style="font-weight:700;font-size:13px;">v${esc(rel.latestVersionName)} (código ${rel.latestVersionCode})${rel.mandatory ? ' · Obligatoria' : ''}</div>
                      <a href="${esc(rel.apkDownloadUrl)}" target="_blank" rel="noopener noreferrer" style="font-size:12px;word-break:break-all;">${esc(rel.apkDownloadUrl)}</a>
                      ${rel.releaseNotes ? `<div style="font-size:12.5px;">${esc(rel.releaseNotes)}</div>` : ''}
                      ${rel.publishedAtMillis ? `<div class="muted" style="font-size:11.5px;">${esc(formatDate(rel.publishedAtMillis))} · ${esc(rel.publishedByEmail)}</div>` : ''}
                    </div>`
                  : ''
              }
              ${
                rel
                  ? `<button type="button" class="btn ${notifActive ? 'btn-danger' : 'btn-tonal'} btn-block" data-action="toggle-app-release-notifications" data-next-enabled="${notifActive ? 'false' : 'true'}">
                      ${notifActive ? '🔕 Desactivar notificación de actualización' : '🔔 Reactivar notificación de actualización'}
                    </button>`
                  : ''
              }
              <button type="button" class="btn btn-primary btn-block" data-action="open-publish-app-release">
                ${rel ? 'Publicar nueva versión APK' : 'Publicar actualización APK'}
              </button>
              ${
                rel
                  ? `<button type="button" class="btn btn-tonal btn-sm btn-block" data-action="copy-app-release-notice">Copiar aviso para Telegram / WhatsApp</button>`
                  : ''
              }
            </div>`
          : ''
      }
    </div>
  `;
}

function renderExpenseVisibilitySettingsCard(state) {
  const cfg = normalizeWorkspaceExpenseSettings(state.workspaceExpenseSettings);
  const byUserValues = Object.values(cfg.expenseEnabledByUser || {});
  const enabledCount = byUserValues.filter((v) => v === true).length;
  const disabledCount = byUserValues.filter((v) => v === false).length;
  const statusLabel = cfg.expenseSectionEnabled
    ? disabledCount > 0
      ? `Visible globalmente (${disabledCount} usuario(s) oculto(s))`
      : 'Visible para todos los usuarios'
    : enabledCount > 0
      ? `Oculta globalmente (${enabledCount} usuario(s) habilitado(s))`
      : 'Oculta para todos los usuarios';
  return `
    <div class="card">
      <div class="row-between" style="gap:10px;align-items:flex-start;margin-bottom:10px;">
        <div>
          <div class="section-title">Visibilidad Rendición de Gastos (Platinum)</div>
          <div class="section-subtitle" style="color:${cfg.expenseSectionEnabled ? 'var(--primary)' : 'var(--error)'};font-weight:700;">
            ${cfg.expenseSectionEnabled ? '👁️' : '🙈'} ${esc(statusLabel)}
          </div>
        </div>
      </div>
      <div class="muted" style="font-size:12.5px;margin-bottom:10px;">
        Controla si Rendición de Gastos aparece para todos o solo para usuarios seleccionados en APK y Web.
      </div>
      <button type="button" class="btn btn-primary btn-block" data-action="open-expense-visibility-modal">
        Configurar visibilidad (Todos / Usuario)
      </button>
    </div>
  `;
}

function openExpenseVisibilitySettingsModal(state, activeProjects) {
  let workingSettings = normalizeWorkspaceExpenseSettings(state.workspaceExpenseSettings);
  let selectedProfileEmail = '__ALL__';

  const eligibleProfiles = (() => {
    const byEmail = new Map();
    for (const wp of state.workerProfiles || []) {
      const em = normalizeEmail(wp?.email);
      if (!em || !em.includes('@')) continue;
      byEmail.set(em, {
        email: em,
        displayName: (wp.displayName || '').trim() || em.split('@')[0],
        photoUrl: wp.photoUrl || '',
      });
    }
    for (const proj of activeProjects || []) {
      for (const emRaw of proj?.memberEmails || []) {
        const em = normalizeEmail(emRaw);
        if (!em || !em.includes('@') || byEmail.has(em)) continue;
        const prof = proj?.memberProfiles?.[em] || {};
        byEmail.set(em, {
          email: em,
          displayName: (prof.displayName || '').trim() || em.split('@')[0],
          photoUrl: prof.photoUrl || '',
        });
      }
    }
    return [...byEmail.values()].sort((a, b) => a.displayName.localeCompare(b.displayName));
  })();

  const currentVisible = () =>
    selectedProfileEmail === '__ALL__'
      ? workingSettings.expenseSectionEnabled !== false
      : isExpenseSectionVisibleForUser(workingSettings, selectedProfileEmail);

  openModal(
    'Visibilidad Rendición de Gastos',
    `<form id="exp-vis-form" class="list-stack">
      <div class="marking-profile-strip" id="exp-vis-profile-strip"></div>
      <div id="exp-vis-selected-label" style="font-size:13px;font-weight:800;color:var(--primary);"></div>
      <label class="gs-switch-row ${currentVisible() ? 'is-active' : ''}" id="exp-vis-switch-row">
        <span style="display:flex;flex-direction:column;gap:2px;min-width:0;">
          <strong style="font-size:13.5px;">Mostrar Rendición de Gastos</strong>
          <span class="muted" id="exp-vis-hint" style="font-size:11.5px;"></span>
        </span>
        <span class="gs-switch-control">
          <input type="checkbox" class="gs-switch-input" id="exp-vis-toggle" />
          <span class="gs-switch-track" aria-hidden="true"></span>
        </span>
      </label>
      <div style="display:flex;justify-content:flex-end;">
        <button type="button" class="btn btn-tonal btn-sm" id="exp-vis-reset-user" style="display:none;">Restablecer a regla global</button>
      </div>
      <button class="btn btn-danger btn-block" type="button" id="exp-vis-disable-all">Desactivar para todos</button>
      <button class="btn btn-primary btn-block" type="submit" id="exp-vis-save">Guardar</button>
    </form>`,
    (body, close) => {
      const stripEl = body.querySelector('#exp-vis-profile-strip');
      const selectedLabelEl = body.querySelector('#exp-vis-selected-label');
      const switchRowEl = body.querySelector('#exp-vis-switch-row');
      const toggleCb = body.querySelector('#exp-vis-toggle');
      const hintEl = body.querySelector('#exp-vis-hint');
      const resetUserBtn = body.querySelector('#exp-vis-reset-user');
      const disableAllBtn = body.querySelector('#exp-vis-disable-all');
      const formEl = body.querySelector('#exp-vis-form');
      const saveBtn = body.querySelector('#exp-vis-save');

      const syncUi = () => {
        if (stripEl) {
          const allDot = workingSettings.expenseSectionEnabled !== false ? '#15803d' : '#dc2626';
          const allBtnHtml = `<button type="button" class="marking-profile-btn${selectedProfileEmail === '__ALL__' ? ' is-selected' : ''}" data-exp-vis-profile="__ALL__">
            <span class="marking-profile-dot" style="background:${allDot};"></span>
            <span class="avatar" style="background:var(--primary);color:var(--on-primary);">👥</span>
            <span class="marking-profile-name">Todos</span>
          </button>`;
          const profHtml = eligibleProfiles
            .map((p) => {
              const vis = isExpenseSectionVisibleForUser(workingSettings, p.email);
              const dot = vis ? '#15803d' : '#dc2626';
              return `<button type="button" class="marking-profile-btn${selectedProfileEmail === p.email ? ' is-selected' : ''}" data-exp-vis-profile="${esc(p.email)}" title="${esc(p.displayName)}">
                <span class="marking-profile-dot" style="background:${dot};"></span>
                ${renderAvatar(p.photoUrl, p.displayName, false)}
                <span class="marking-profile-name">${esc(p.displayName.split(' ')[0] || p.displayName)}</span>
              </button>`;
            })
            .join('');
          stripEl.innerHTML = allBtnHtml + profHtml;
          stripEl.querySelectorAll('[data-exp-vis-profile]').forEach((el) => {
            el.onclick = () => {
              selectedProfileEmail = el.dataset.expVisProfile || '__ALL__';
              syncUi();
            };
          });
        }
        const vis = currentVisible();
        if (toggleCb) toggleCb.checked = vis;
        if (switchRowEl) switchRowEl.classList.toggle('is-active', vis);
        if (selectedLabelEl) {
          if (selectedProfileEmail === '__ALL__') {
            selectedLabelEl.textContent = 'Editando: Configuración general (Todos)';
          } else {
            const prof = eligibleProfiles.find((p) => p.email === selectedProfileEmail);
            selectedLabelEl.textContent = `Editando: ${prof?.displayName || selectedProfileEmail}`;
          }
        }
        if (hintEl) {
          if (selectedProfileEmail === '__ALL__') {
            hintEl.textContent = vis
              ? 'Activa por defecto para todo el equipo.'
              : 'Oculta por defecto (solo la verán usuarios habilitados).';
          } else {
            const hasOverride =
              typeof workingSettings.expenseEnabledByUser?.[selectedProfileEmail] === 'boolean';
            const suffix = hasOverride ? ' · Regla individual' : ' · Hereda global';
            hintEl.textContent = `${vis ? 'Visible para este usuario' : 'Oculta para este usuario'}${suffix}`;
          }
        }
        if (resetUserBtn) {
          const hasOverride =
            selectedProfileEmail !== '__ALL__' &&
            typeof workingSettings.expenseEnabledByUser?.[selectedProfileEmail] === 'boolean';
          resetUserBtn.style.display = hasOverride ? 'inline-flex' : 'none';
        }
      };

      toggleCb?.addEventListener('change', () => {
        const nextChecked = !!toggleCb.checked;
        workingSettings = withExpenseSectionVisibility(
          workingSettings,
          selectedProfileEmail === '__ALL__' ? '' : selectedProfileEmail,
          nextChecked
        );
        syncUi();
      });

      resetUserBtn?.addEventListener('click', () => {
        if (selectedProfileEmail === '__ALL__') return;
        const nextMap = { ...(workingSettings.expenseEnabledByUser || {}) };
        delete nextMap[selectedProfileEmail];
        workingSettings = {
          ...workingSettings,
          expenseEnabledByUser: nextMap,
        };
        syncUi();
      });

      disableAllBtn?.addEventListener('click', () => {
        workingSettings = disableExpenseSectionForAll(workingSettings);
        syncUi();
        showToast('Rendición de Gastos oculta para todos. Pulsa Guardar.');
      });

      formEl.onsubmit = async (ev) => {
        ev.preventDefault();
        if (saveBtn) {
          saveBtn.disabled = true;
          saveBtn.textContent = 'Guardando…';
        }
        try {
          await updateWorkspaceExpenseSettings(workingSettings, activeProjects);
          close();
          showToast('Visibilidad de Rendición de Gastos guardada');
        } catch (err) {
          showToast(err?.message || 'No se pudo guardar la visibilidad');
          if (saveBtn) {
            saveBtn.disabled = false;
            saveBtn.textContent = 'Guardar';
          }
        }
      };

      syncUi();
    }
  );
}

function openPublishAppReleaseModal(state, activeProjects) {
  const cur = normalizeAppRelease(state.appRelease);
  const suggestedCode = (cur?.latestVersionCode || 1) + 1;
  const suggestedName = cur?.latestVersionName || `1.${suggestedCode}`;
  openModal(
    'Publicar actualización APK',
    `<form id="publish-release-form" class="list-stack">
      <div class="grid-2">
        <div class="field" style="margin:0;">
          <label>Código de versión *</label>
          <input class="input" type="number" min="1" max="1000000" id="rel-code" value="${suggestedCode}" required />
        </div>
        <div class="field" style="margin:0;">
          <label>Nombre versión *</label>
          <input class="input" id="rel-name" maxlength="40" value="${esc(suggestedName)}" placeholder="1.1" required />
        </div>
      </div>
      <div class="field" style="margin:0;">
        <label>Enlace HTTPS de descarga del APK *</label>
        <input class="input" type="url" id="rel-url" maxlength="500" value="${esc(cur?.apkDownloadUrl || '')}" placeholder="https://github.com/.../AvanceWTG.apk" required />
      </div>
      <div class="field" style="margin:0;">
        <label>Novedades / notas (opcional)</label>
        <textarea class="textarea" id="rel-notes" maxlength="400" rows="3" placeholder="Mejoras en asistencia y correcciones...">${esc(cur?.releaseNotes || '')}</textarea>
      </div>
      <label class="card-subtle" style="display:flex;align-items:center;justify-content:space-between;gap:10px;cursor:pointer;">
        <strong style="font-size:13px;">Actualización obligatoria</strong>
        <input type="checkbox" id="rel-mandatory" ${cur?.mandatory ? 'checked' : ''} />
      </label>
      <button class="btn btn-primary btn-block" type="submit" id="rel-submit">Publicar en Firebase</button>
    </form>`,
    (body, close) => {
      body.querySelector('#publish-release-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#rel-submit');
        const code = Number(body.querySelector('#rel-code').value);
        const name = body.querySelector('#rel-name').value.trim();
        const url = body.querySelector('#rel-url').value.trim();
        const notes = body.querySelector('#rel-notes').value.trim();
        const mandatory = !!body.querySelector('#rel-mandatory').checked;
        btn.disabled = true;
        btn.textContent = 'Publicando…';
        try {
          await publishWorkspaceAppRelease(
            {
              latestVersionCode: code,
              latestVersionName: name,
              apkDownloadUrl: url,
              releaseNotes: notes,
              mandatory,
            },
            activeProjects
          );
          close();
          showToast(`Actualización v${name} publicada para Android`);
        } catch (err) {
          showToast(err.message || 'No se pudo publicar la actualización');
          btn.disabled = false;
          btn.textContent = 'Publicar en Firebase';
        }
      };
    }
  );
}

function canResolveApprovalRequest(req, activeProjects, caps, state) {
  const proj = resolveApprovalProject(req, activeProjects, state);
  const isStandalone = isStandaloneAttendanceProjectId(req.projectId);
  return (
    req.status === 'PENDING' &&
    proj &&
    caps.effectiveAdminTier !== 'CORPORATE' &&
    (isStandalone
      ? caps.canApproveAllAttendanceRequests
      : effectiveIsApproverAdmin(proj, caps, state.userEmail, state.userUid))
  );
}

function resolveApprovalProject(req, activeProjects, state) {
  const realProj = activeProjects.find((p) => p.id === req.projectId);
  if (realProj) return realProj;
  if (isStandaloneAttendanceProjectId(req.projectId)) {
    return createStandaloneAttendanceProject({
      isCorporate: req.projectId === STANDALONE_OFICINA_PROJECT_ID,
      ownerId: req.ownerId,
      ownerEmail: req.requesterEmail,
      adminEmails: [...(req.adminEmails || []), state.userEmail],
      adminTiers: req.adminTiers || {},
    });
  }
  return null;
}

export function renderTimePillsHtml({ entryTime = '', exitTime = '', lunchTime = '' } = {}) {
  const cleanEntry = String(entryTime || '').trim();
  const cleanExit = String(exitTime || '').trim();
  const cleanLunch = String(lunchTime || '').trim();
  return `<div class="att-time-pills">
    <span class="att-time-pill is-entry">➔ Ing ${esc(cleanEntry || '—')}</span>
    <span class="att-time-pill is-exit">⇠ Sal ${esc(cleanExit || '—')}</span>
    ${cleanLunch ? `<span class="att-time-pill is-lunch">☕ ${esc(formatLunchWindow(cleanLunch))}</span>` : ''}
  </div>`;
}

function renderApprovalCard(req, activeProjects, caps, state, todayKey = currentTodayDateKey()) {
  const proj = resolveApprovalProject(req, activeProjects, state);
  const typeMeta = APPROVAL_TYPES[req.requestType] || APPROVAL_TYPES.ENTRY;
  const statusMeta = APPROVAL_STATUS[req.status] || APPROVAL_STATUS.PENDING;
  const badgeCls =
    req.status === 'APPROVED' ? 'badge-green' : req.status === 'REJECTED' ? 'badge-red' : 'badge-amber';
  const isPastDate = req.status === 'PENDING' && !!(req.dateKey && req.dateKey < todayKey);

  const isStandalone = isStandaloneAttendanceProjectId(req.projectId);
  const canResolve =
    req.status === 'PENDING' &&
    proj &&
    caps.effectiveAdminTier !== 'CORPORATE' &&
    (isStandalone
      ? caps.canApproveAllAttendanceRequests
      : effectiveIsApproverAdmin(proj, caps, state.userEmail, state.userUid));
  const requesterLabel = req.requesterName || req.requesterEmail || '';
  const targetLabel = req.targetUserName || req.targetUserEmail || '';
  const showRequester = requesterLabel && requesterLabel.toLowerCase() !== targetLabel.toLowerCase();

  return `
    <div class="card-subtle" style="${req.status === 'REJECTED' ? 'border-color:var(--error);background:var(--error-bg);' : ''}">
      <div class="row-between" style="margin-bottom:4px;gap:6px;flex-wrap:wrap;">
        <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
          <strong>${esc(typeMeta.label)}</strong>
          ${isPastDate ? `<span class="badge badge-amber">Fecha anterior</span>` : ''}
        </div>
        <span class="badge ${badgeCls}">${esc(statusMeta.label)}</span>
      </div>
      <div style="font-size:13px;font-weight:700;">${esc(req.projectName)} · ${esc(req.displayDate || req.dateKey)}</div>
      <div class="muted" style="color:inherit;opacity:0.85;">
        ${esc(targetLabel)}${showRequester ? ` · ${esc(requesterLabel)}` : ''}
      </div>
      ${
        req.workType === 'CASA'
          ? `<div class="att-time-pills"><span class="att-time-pill">🏠 001 · En casa</span></div>`
          : `${renderTimePillsHtml({ entryTime: req.entryTime, exitTime: req.exitTime, lunchTime: req.lunchTime })}
             <div class="muted" style="font-size:11.5px;margin-top:3px;">${req.workType === 'PROYECTO' && req.modality === 'STANDBY' ? 'Standby' : 'Normal'}</div>`
      }
      ${
        req.resolvedByName || req.resolutionNote
          ? `<div class="muted" style="font-size:11.5px;margin-top:3px;">
              ${req.resolvedByName ? `${esc(req.resolvedByName)}` : ''}
              ${req.resolutionNote ? `${req.resolvedByName ? ' · ' : ''}<strong>Motivo:</strong> ${esc(req.resolutionNote)}` : ''}
            </div>`
          : ''
      }
      ${
        canResolve
          ? `<div class="grid-2" style="margin-top:8px;">
              <button class="btn btn-primary btn-sm" data-action="approve-req" data-project="${esc(req.projectId)}" data-req="${esc(req.id)}">Aprobar</button>
              <button class="btn btn-danger btn-sm" data-action="reject-req" data-project="${esc(req.projectId)}" data-req="${esc(req.id)}">Rechazar</button>
            </div>`
          : ''
      }
    </div>
  `;
}

function resolveKnownGooglePhoto(emailLower, state, activeProjects) {
  const clean = normalizeEmail(emailLower);
  if (!clean) return '';
  if (clean === state.userEmail && state.userPhotoUrl) return state.userPhotoUrl;
  const fromFicha = (state.workerProfiles || []).find((w) => normalizeEmail(w.email) === clean && w.photoUrl)?.photoUrl;
  if (fromFicha) return fromFicha;
  for (const p of activeProjects || []) {
    const mp = (p.memberProfiles || []).find((m) => normalizeEmail(m.email) === clean && m.photoUrl);
    if (mp?.photoUrl) return mp.photoUrl;
  }
  return '';
}

function buildWorkerDirectoryCards(state, activeProjects) {
  const map = new Map();
  const canManageFichas = state.capabilities.canManageWorkerProfiles;

  for (const w of state.workerProfiles || []) {
    const em = normalizeEmail(w.email);
    if (!em) continue;
    if (!canManageFichas && em !== state.userEmail) continue;
    map.set(em, {
      email: em,
      displayName: w.displayName || em.split('@')[0],
      photoUrl: w.photoUrl || resolveKnownGooglePhoto(em, state, activeProjects),
      userCode: String(w.userCode || '').trim(),
      role: w.role || 'EDITOR',
      roleLabel: COLLABORATOR_ROLES[w.role]?.shortLabel || 'Técnico',
      isAdmin: w.role === 'ADMIN' || w.role === 'OWNER',
      ficha: w,
    });
  }

  for (const p of activeProjects) {
    for (const mp of p.memberProfiles || []) {
      const em = normalizeEmail(mp.email);
      if (!em) continue;
      if (!canManageFichas && em !== state.userEmail) continue;
      if (!map.has(em)) {
        map.set(em, {
          email: em,
          displayName: resolveProfileDisplayName(em, mp.displayName, state.workerProfiles, activeProjects),
          photoUrl: mp.photoUrl || resolveKnownGooglePhoto(em, state, activeProjects),
          userCode: '',
          role: mp.role || 'EDITOR',
          roleLabel: COLLABORATOR_ROLES[mp.role]?.shortLabel || 'Integrante',
          isAdmin: mp.role === 'ADMIN' || mp.role === 'OWNER',
          ficha: null,
        });
      }
    }
  }

  if (!map.has(state.userEmail)) {
    map.set(state.userEmail, {
      email: state.userEmail,
      displayName: state.userDisplayName || state.userEmail.split('@')[0],
      photoUrl: state.userPhotoUrl || '',
      userCode: '',
      role: state.capabilities.isAnyAdminEffective ? 'ADMIN' : 'EDITOR',
      roleLabel: state.capabilities.isAnyAdminEffective ? 'Administrativo' : 'Mi Ficha',
      isAdmin: state.capabilities.isAnyAdminEffective,
      ficha: null,
    });
  }

  return [...map.values()].sort((a, b) => a.displayName.localeCompare(b.displayName));
}

function buildProjectCollaboratorDirectory(state, activeProjects) {
  const byEmail = new Map();
  for (const proj of activeProjects || []) {
    const members = [...new Set([...(proj.memberEmails || []), proj.ownerEmail].map(normalizeEmail).filter(Boolean))];
    for (const em of members) {
      const role = roleForProject(proj, em, em === state.userEmail ? state.userUid : '');
      const mp = (proj.memberProfiles || []).find((m) => normalizeEmail(m.email) === em);
      if (!byEmail.has(em)) {
        const displayName = resolveProfileDisplayName(em, mp?.displayName || '', state.workerProfiles, activeProjects);
        const photoUrl = resolveKnownGooglePhoto(em, state, activeProjects) || mp?.photoUrl || '';
        byEmail.set(em, {
          email: em,
          displayName,
          photoUrl,
          projectAssignments: [{ project: proj, role }],
        });
      } else {
        byEmail.get(em).projectAssignments.push({ project: proj, role });
      }
    }
  }
  for (const wp of state.workerProfiles || []) {
    const em = normalizeEmail(wp?.email);
    if (!em || byEmail.has(em)) continue;
    const displayName = resolveProfileDisplayName(em, wp.displayName || '', state.workerProfiles, activeProjects);
    const photoUrl = wp.photoUrl || resolveKnownGooglePhoto(em, state, activeProjects) || '';
    byEmail.set(em, {
      email: em,
      displayName,
      photoUrl,
      projectAssignments: [],
    });
  }
  return [...byEmail.values()]
    .map((entry) => ({
      ...entry,
      conciseCargo: resolveConciseCargoLabel(entry.email, entry.projectAssignments, state.workerProfiles),
    }))
    .sort((a, b) => {
      const aSelf = a.email === state.userEmail ? 1 : 0;
      const bSelf = b.email === state.userEmail ? 1 : 0;
      if (aSelf !== bSelf) return bSelf - aSelf;
      return a.displayName.localeCompare(b.displayName);
    });
}

export function bindProfilesEvents(root, getState, { ackAllConfirmations, setState, setThemeMode, saveReminderConfig }) {
  root.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-action]');
    if (!btn) return;
    const state = getState();
    const activeProjects = state.projects.filter((p) => !p.deleted);
    const allApprovals = Object.values(state.approvalsByProject).flat();
    const action = btn.dataset.action;

    if (action === 'ack-all-confirmations') {
      const keys = allApprovals
        .filter((r) => normalizeEmail(r.requesterEmail) === state.userEmail && r.status !== 'PENDING')
        .map(approvalNotificationKey);
      ackAllConfirmations(keys);
      showToast('Confirmaciones marcadas como leídas');
    } else if (action === 'approve-req') {
      const req = allApprovals.find((r) => r.id === btn.dataset.req && r.projectId === btn.dataset.project);
      const proj = req ? resolveApprovalProject(req, activeProjects, state) : null;
      if (proj && req) {
        try {
          if (!state.isOnline) {
            enqueuePendingApprovalAction({
              requestId: req.id,
              projectId: req.projectId,
              projectName: req.projectName,
              action: 'APPROVE',
              actorEmail: state.userEmail,
              actorName: state.userDisplayName,
            });
            setState({});
            showToast('Sin conexión · aprobación en cola offline (prevalece quien apruebe primero con red)');
            return;
          }
          const res = await approveAttendanceRequest(proj, req, state.workerProfiles, state.workspaceCodeCatalog);
          if (res?.status === APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED) {
            showToast(`Ya fue resuelta online por ${res.resolvedByName || res.resolvedByEmail || 'otro administrador'}`);
          } else {
            showToast('Solicitud aprobada');
          }
        } catch (err) {
          if (isTransientOfflineError(err)) {
            enqueuePendingApprovalAction({
              requestId: req.id,
              projectId: req.projectId,
              projectName: req.projectName,
              action: 'APPROVE',
              actorEmail: state.userEmail,
              actorName: state.userDisplayName,
            });
            setState({});
            showToast('Sin conexión · aprobación en cola offline (prevalece quien apruebe primero con red)');
          } else {
            showToast(err.message);
          }
        }
      }
    } else if (action === 'reject-req') {
      const req = allApprovals.find((r) => r.id === btn.dataset.req && r.projectId === btn.dataset.project);
      const proj = req ? resolveApprovalProject(req, activeProjects, state) : null;
      if (proj && req) {
        openModal(
          'Rechazar solicitud',
          `<form id="reject-form">
            <div class="field"><label>Motivo del rechazo (opcional)</label><textarea class="textarea" id="rj-reason" placeholder="Ej. Horario fuera de turno asignado"></textarea></div>
            <button class="btn btn-danger btn-block" type="submit">Confirmar rechazo</button>
          </form>`,
          (body, close) => {
            body.querySelector('#reject-form').onsubmit = async (ev) => {
              ev.preventDefault();
              const reason = body.querySelector('#rj-reason').value;
              try {
                if (!state.isOnline) {
                  enqueuePendingApprovalAction({
                    requestId: req.id,
                    projectId: req.projectId,
                    projectName: req.projectName,
                    action: 'REJECT',
                    reason,
                    actorEmail: state.userEmail,
                    actorName: state.userDisplayName,
                  });
                  close();
                  setState({});
                  showToast('Sin conexión · rechazo en cola offline (prevalece quien resuelva primero con red)');
                  return;
                }
                const res = await rejectAttendanceRequest(proj, req, reason, state.workerProfiles);
                close();
                if (res?.status === APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED) {
                  showToast(`Ya fue resuelta online por ${res.resolvedByName || res.resolvedByEmail || 'otro administrador'}`);
                } else {
                  showToast('Solicitud rechazada');
                }
              } catch (err) {
                if (isTransientOfflineError(err)) {
                  enqueuePendingApprovalAction({
                    requestId: req.id,
                    projectId: req.projectId,
                    projectName: req.projectName,
                    action: 'REJECT',
                    reason,
                    actorEmail: state.userEmail,
                    actorName: state.userDisplayName,
                  });
                  close();
                  setState({});
                  showToast('Sin conexión · rechazo en cola offline (prevalece quien resuelva primero con red)');
                } else {
                  showToast(err.message);
                }
              }
            };
          }
        );
      }
    } else if (action === 'new-worker-ficha') {
      openEditFichaModal(null, state, activeProjects);
    } else if (action === 'open-ficha') {
      openWorkerFichaDetailModal(btn.dataset.email, state, activeProjects);
    } else if (action === 'create-cloud-backup') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede gestionar respaldos');
      if (activeProjects.length === 0) {
        showToast('No hay proyectos activos para respaldar');
        return;
      }
      try {
        showToast('Creando respaldo en la nube...');
        await createCloudBackup('MANUAL', activeProjects);
        showToast('Copia de respaldo creada');
      } catch (err) {
        showToast(err.message || 'Error al crear respaldo');
      }
    } else if (action === 'export-backup-json') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede exportar respaldos');
      if (activeProjects.length === 0) {
        showToast('No hay proyectos activos para exportar');
        return;
      }
      try {
        showToast('Preparando archivo .json...');
        const bundle = await collectLiveBackupBundle(activeProjects, true);
        downloadBackupBundleJson(bundle);
        const s = summarizeBackupBundle(bundle);
        showToast(`Respaldo descargado (${s.projectCount} proy. · ${s.taskCount} elem. · ${s.attendanceCount} asist.)`);
      } catch (err) {
        showToast(err.message || 'No se pudo exportar el respaldo');
      }
    } else if (action === 'export-cloud-backup') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede gestionar respaldos');
      const backupId = btn.dataset.backupId;
      if (!backupId) return;
      try {
        const bundle = await loadCloudBackupBundle(backupId);
        downloadBackupBundleJson(bundle);
        showToast('Respaldo descargado (.json)');
      } catch (err) {
        showToast(err.message || 'No se pudo exportar este respaldo');
      }
    } else if (action === 'restore-cloud-backup') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede restaurar respaldos');
      const backup = (state.backups || []).find((b) => b.id === btn.dataset.backupId);
      if (!backup) return;
      openBackupRecoveryModal({
        title: 'Recuperar respaldo en la nube',
        subtitle: `${backup.projectCount || 0} proyectos · ${backup.taskCount || 0} turbinas/palas desde "${backup.label || ''}".`,
        projectNames: [],
        onConfirm: async (mode) => {
          const summary = await restoreCloudBackup(backup.id, mode);
          showToast(formatWebRestoreSummary(summary));
        },
      });
    } else if (action === 'toggle-backups') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede gestionar respaldos');
      setState?.({ backupsExpanded: !state.backupsExpanded });
    } else if (action === 'toggle-app-release') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede publicar actualizaciones APK');
      setState?.({ appReleaseExpanded: !state.appReleaseExpanded });
    } else if (action === 'open-publish-app-release') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede publicar actualizaciones APK');
      openPublishAppReleaseModal(state, activeProjects);
    } else if (action === 'toggle-app-release-notifications') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede gestionar notificaciones APK');
      const nextEnabled = btn.dataset.nextEnabled !== 'false';
      btn.disabled = true;
      try {
        await setWorkspaceAppReleaseNotificationsEnabled(nextEnabled, activeProjects);
        showToast(nextEnabled ? 'Notificación de actualización APK reactivada' : 'Notificación de actualización APK desactivada para todos');
      } catch (err) {
        btn.disabled = false;
        showToast(err?.message || 'No se pudo actualizar el estado de la notificación');
      }
    } else if (action === 'open-expense-visibility-modal') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede cambiar la visibilidad de Rendición de Gastos');
      openExpenseVisibilitySettingsModal(state, activeProjects);
    } else if (action === 'copy-app-release-notice') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede gestionar actualizaciones APK');
      const rel = normalizeAppRelease(state.appRelease);
      if (!rel) return showToast('Primero publica una versión APK');
      const msg = buildAppReleaseShareText({
        versionCode: rel.latestVersionCode,
        versionName: rel.latestVersionName,
        apkDownloadUrl: rel.apkDownloadUrl,
        releaseNotes: rel.releaseNotes,
        mandatory: rel.mandatory,
        publishedByLabel: state.userDisplayName || state.userEmail,
      });
      try {
        await navigator.clipboard.writeText(msg);
        showToast('Aviso copiado para Telegram / WhatsApp');
      } catch {
        showToast('Copiado no disponible en este navegador');
      }
    } else if (action === 'prev-prof-month') {
      const cur = state.attSelectedMonth || currentTodayDateKey().slice(0, 7);
      setState?.({ attSelectedMonth: shiftProfileMonthKey(cur, -1) });
    } else if (action === 'next-prof-month') {
      const cur = state.attSelectedMonth || currentTodayDateKey().slice(0, 7);
      setState?.({ attSelectedMonth: shiftProfileMonthKey(cur, 1) });
    } else if (action === 'pick-role-preview') {
      if (!state.capabilities?.canRotateRoles) return;
      const pid = btn.dataset.previewId || '';
      setState?.({ activePreviewId: pid === 'ADMIN_PLATINUM' || !pid ? null : pid });
    } else if (action === 'toggle-inbox') {
      setState?.({ inboxExpanded: !state.inboxExpanded });
    } else if (action === 'open-expense-reports') {
      if (!canAccessExpenseModuleForUser(state.workspaceExpenseSettings, state.userEmail)) {
        return showToast('Rendición de Gastos está oculta por configuración de Platinum');
      }
      setState?.({ activeTab: 'expenses', showExpenseReportsView: true, editingExpenseReport: null });
    } else if (action === 'set-inbox-filter') {
      const nextFilter = btn.dataset.filter || 'ALL';
      setState?.({ inboxHistoryFilter: nextFilter });
    } else if (action === 'toggle-fichas') {
      setState?.({ fichasExpanded: !state.fichasExpanded });
    } else if (action === 'toggle-settings-codes') {
      setState?.({ settingsCodesExpanded: !state.settingsCodesExpanded });
    } else if (action === 'toggle-reminder-settings') {
      setState?.({ reminderSettingsExpanded: !state.reminderSettingsExpanded });
    } else if (action === 'request-notification-perm') {
      if (typeof Notification !== 'undefined' && typeof Notification.requestPermission === 'function') {
        try {
          const perm = await Notification.requestPermission();
          setState?.({});
          showToast(perm === 'granted' ? 'Permiso activado' : 'Permiso no concedido');
        } catch {
          showToast('No se pudo solicitar el permiso');
        }
      }
    } else if (action === 'apply-reminder-preset') {
      const preset = ATTENDANCE_REMINDER_PRESETS.find((p) => p.id === btn.dataset.preset);
      if (!preset) return;
      const form = root.querySelector('#settings-reminder-form');
      const mutedIds = form
        ? [...form.querySelectorAll('[data-rem-mute-proj]:checked')].map((el) => el.dataset.remMuteProj).filter(Boolean)
        : normalizeReminderConfig(state.reminderConfig).mutedProjectIds;
      const nextCfg = normalizeReminderConfig({
        enabled: true,
        entryBeforeMinutes: preset.entryBeforeMinutes,
        entryAfterMinutes: preset.entryAfterMinutes,
        entryAfterRepeatMinutes: preset.entryAfterRepeatMinutes,
        exitBeforeMinutes: preset.exitBeforeMinutes,
        exitAfterRepeatMinutes: preset.exitAfterRepeatMinutes,
        mutedProjectIds: mutedIds,
      });
      saveReminderConfig?.(nextCfg);
      showToast(`Frecuencia aplicada: ${preset.label}`);
    } else if (action === 'reset-reminder-config') {
      const cur = normalizeReminderConfig(state.reminderConfig);
      const defCfg = { ...defaultReminderConfig(), mutedProjectIds: cur.mutedProjectIds };
      saveReminderConfig?.(defCfg);
      showToast('Recordatorios restablecidos (10/5/0/10/20 min)');
    } else if (action === 'toggle-self-labor-ficha') {
      setState?.({ selfLaborFichaExpanded: !state.selfLaborFichaExpanded });
    } else if (action === 'select-self-cal-day') {
      const dk = btn.dataset.calDate || '';
      const nextDk = state.selfCalSelectedDateKey === dk ? '' : dk;
      setState?.({ selfCalSelectedDateKey: nextDk });
    } else if (action === 'cal-register-hours' || action === 'cal-modify-hours') {
      const dk = btn.dataset.calDate || '';
      const targetEmail = normalizeEmail(btn.dataset.targetEmail || state.userEmail);
      launchRegisterHoursFromCalendar(dk, targetEmail, state, activeProjects, action === 'cal-modify-hours');
    } else if (action === 'add-custom-activity') {
      openAddCustomActivityModal(state, activeProjects);
    } else if (action === 'delete-custom-activity') {
      const actId = btn.dataset.actId;
      if (!actId) return;
      const curCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
      const nextCatalog = {
        ...curCatalog,
        customActivities: (curCatalog.customActivities || []).filter((a) => a.id !== actId),
      };
      try {
        await updateWorkspaceCodeCatalog(nextCatalog, activeProjects);
        showToast('Actividad personalizada eliminada');
      } catch (err) {
        showToast(err.message || 'Error al eliminar actividad');
      }
    } else if (action === 'settings-new-project') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede crear proyectos');
      openSettingsNewProjectModal();
    } else if (action === 'settings-edit-project') {
      const p = activeProjects.find((x) => x.id === btn.dataset.id);
      if (p) openSettingsEditProjectModal(p);
    } else if (action === 'settings-open-trash') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum tiene acceso a la papelera');
      openTrashProjectsModal(state);
    } else if (action === 'set-theme') {
      setThemeMode?.(btn.dataset.themeVal);
    } else if (action === 'change-self-email') {
      if (!state.capabilities?.isPlatinumEffective) {
        return showToast('Solo Administrativo Platinum puede actualizar su correo');
      }
      openChangeSelfEmailModal(state, activeProjects);
    } else if (action === 'delete-cloud-backup') {
      if (!state.capabilities?.isPlatinumEffective) return showToast('Solo Administrativo Platinum puede eliminar respaldos');
      const backupId = btn.dataset.backupId;
      if (!backupId) return;
      try {
        await deleteCloudBackup(backupId);
        showToast('Respaldo eliminado');
      } catch (err) {
        showToast(err.message || 'No se pudo eliminar');
      }
    }
  });

  root.addEventListener('submit', async (e) => {
    const remForm = e.target.closest('#settings-reminder-form');
    if (remForm) {
      e.preventDefault();
      const mutedIds = [...remForm.querySelectorAll('[data-rem-mute-proj]:checked')]
        .map((el) => el.dataset.remMuteProj)
        .filter(Boolean);
      const nextCfg = normalizeReminderConfig({
        enabled: !!remForm.querySelector('#rem-enabled')?.checked,
        entryBeforeMinutes: Number(remForm.querySelector('#rem-entry-before')?.value || 0),
        entryAfterMinutes: Number(remForm.querySelector('#rem-entry-after')?.value || 0),
        entryAfterRepeatMinutes: Number(remForm.querySelector('#rem-entry-repeat')?.value || 0),
        exitBeforeMinutes: Number(remForm.querySelector('#rem-exit-before')?.value || 0),
        exitAfterRepeatMinutes: Number(remForm.querySelector('#rem-exit-repeat')?.value || 0),
        mutedProjectIds: mutedIds,
      });
      saveReminderConfig?.(nextCfg);
      showToast(nextCfg.enabled ? 'Frecuencia de notificaciones guardada' : 'Recordatorios desactivados');
      return;
    }
    const form = e.target.closest('#settings-builtin-codes-form');
    if (!form) return;
    e.preventDefault();
    const state = getState();
    const activeProjects = state.projects.filter((p) => !p.deleted);
    const curCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
    const nextActivityCodes = {};
    for (const wtKey of EDITABLE_BUILT_IN_WORK_TYPES) {
      const c = form.querySelector(`[data-builtin-code="${wtKey}"]`)?.value?.trim() || '';
      const l = form.querySelector(`[data-builtin-label="${wtKey}"]`)?.value?.trim() || WORK_TYPES[wtKey].label;
      nextActivityCodes[wtKey] = { code: c, label: l };
    }
    try {
      await updateWorkspaceCodeCatalog(
        { activityCodes: nextActivityCodes, customActivities: curCatalog.customActivities || [] },
        activeProjects
      );
      showToast('Códigos globales guardados');
    } catch (err) {
      showToast(err.message || 'No se pudieron guardar los códigos');
    }
  });

  root.addEventListener('change', async (e) => {
    const fileInput = e.target.closest('#import-backup-file');
    if (!fileInput) return;
    if (!getState()?.capabilities?.isPlatinumEffective) {
      fileInput.value = '';
      return showToast('Solo Administrativo Platinum puede importar respaldos');
    }
    const file = fileInput.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      const bundle = parsePortableBackupJson(text);
      const s = summarizeBackupBundle(bundle);
      openBackupRecoveryModal({
        title: 'Recuperar desde archivo',
        subtitle: `${s.projectCount} proyectos · ${s.taskCount} turbinas/palas · ${s.attendanceCount} asistencias · ${s.crewCount} cuadrillas · ${s.workerProfileCount} fichas`,
        projectNames: (bundle.projects || []).map((p) => `${p.code ? `${p.code} · ` : ''}${p.name} (${p.tasks?.length || 0} elem.)`),
        onConfirm: async (mode) => {
          const summary = await restoreBackupBundle(bundle, mode);
          showToast(formatWebRestoreSummary(summary));
        },
      });
    } catch (err) {
      showToast(err.message || 'Archivo de respaldo inválido');
    } finally {
      fileInput.value = '';
    }
  });
}

function openAddCustomActivityModal(state, activeProjects) {
  openModal(
    'Nueva actividad personalizada',
    `<form id="custom-act-form" class="list-stack">
      <div class="field"><label>Código obligatorio *</label><input class="input" id="ca-code" maxlength="30" placeholder="Ej. 007" required /></div>
      <div class="field"><label>Nombre de actividad *</label><input class="input" id="ca-label" maxlength="60" placeholder="Ej. Inspección drones" required /></div>
      <button class="btn btn-primary btn-block" type="submit">Agregar actividad</button>
    </form>`,
    (body, close) => {
      body.querySelector('#custom-act-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const code = body.querySelector('#ca-code').value.trim().slice(0, 30);
        const label = body.querySelector('#ca-label').value.trim().slice(0, 60);
        if (!code || !label) return showToast('Código y nombre son obligatorios');
        const curCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
        const nextAct = {
          id: `act_${Date.now().toString(36)}`,
          code,
          label,
        };
        try {
          await updateWorkspaceCodeCatalog(
            {
              activityCodes: curCatalog.activityCodes || {},
              customActivities: [...(curCatalog.customActivities || []), nextAct].slice(0, 30),
            },
            activeProjects
          );
          close();
          showToast('Actividad agregada');
        } catch (err) {
          showToast(err.message || 'No se pudo agregar la actividad');
        }
      };
    }
  );
}

function openSettingsNewProjectModal() {
  openModal(
    'Nuevo Proyecto',
    `<form id="settings-new-proj-form">
      <div class="field"><label>Código obligatorio *</label><input class="input" id="snp-code" placeholder="Ej. P-014" required /></div>
      <div class="field"><label>Nombre del proyecto *</label><input class="input" id="snp-name" placeholder="Ej. Parque Eólico Sur" required /></div>
      <div class="field"><label>Parque / Ubicación</label><input class="input" id="snp-site" placeholder="Ej. Zona Norte" /></div>
      <div class="field"><label>Tipo de trabajo</label>
        <select class="select" id="snp-type">
          <option value="POLIPASTO">Certificación de Polipasto</option>
          <option value="REPARACION">Reparación de Palas</option>
          <option value="LIMPIEZA">Limpieza de Turbinas</option>
        </select>
      </div>
      <div class="grid-2">
        <div class="field"><label>Fecha de inicio</label><input class="input" type="date" id="snp-start" /></div>
        <div class="field"><label>Fecha de fin</label><input class="input" type="date" id="snp-end" /></div>
      </div>
      <label class="card-subtle" style="display:flex;align-items:flex-start;gap:10px;margin-bottom:12px;cursor:pointer;">
        <input type="checkbox" id="snp-displaced" style="margin-top:3px;" />
        <div>
          <strong style="font-size:13px;">Desplazado (fuera de casa)</strong>
          <div class="muted">Días sin marca = proyecto (0:00)</div>
        </div>
      </label>
      <button class="btn btn-primary btn-block" type="submit">Crear proyecto</button>
    </form>`,
    (body, close) => {
      body.querySelector('#settings-new-proj-form').onsubmit = async (ev) => {
        ev.preventDefault();
        try {
          await createProject({
            code: body.querySelector('#snp-code').value,
            name: body.querySelector('#snp-name').value,
            siteName: body.querySelector('#snp-site').value,
            projectType: body.querySelector('#snp-type').value,
            displaced: !!body.querySelector('#snp-displaced')?.checked,
            startDate: sanitizeIsoDateKey(body.querySelector('#snp-start')?.value),
            endDate: sanitizeIsoDateKey(body.querySelector('#snp-end')?.value),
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

function openSettingsEditProjectModal(project) {
  openModal(
    'Editar Código / Proyecto',
    `<form id="settings-edit-proj-form">
      <div class="field"><label>Código *</label><input class="input" id="sep-code" value="${esc(project.code || '')}" required /></div>
      <div class="field"><label>Nombre *</label><input class="input" id="sep-name" value="${esc(project.name || '')}" required /></div>
      <div class="field"><label>Parque / Ubicación</label><input class="input" id="sep-site" value="${esc(project.siteName || '')}" /></div>
      <div class="grid-2">
        <div class="field"><label>Fecha de inicio</label><input class="input" type="date" id="sep-start" value="${esc(sanitizeIsoDateKey(project.startDate))}" /></div>
        <div class="field"><label>Fecha de fin</label><input class="input" type="date" id="sep-end" value="${esc(sanitizeIsoDateKey(project.endDate))}" /></div>
      </div>
      <label class="card-subtle" style="display:flex;align-items:flex-start;gap:10px;margin-bottom:12px;cursor:pointer;">
        <input type="checkbox" id="sep-displaced" ${project.displaced ? 'checked' : ''} style="margin-top:3px;" />
        <div>
          <strong style="font-size:13px;">Desplazado (fuera de casa)</strong>
          <div class="muted">Días sin marca = proyecto (0:00)</div>
        </div>
      </label>
      <button class="btn btn-primary btn-block" type="submit">Guardar cambios</button>
    </form>`,
    (body, close) => {
      body.querySelector('#settings-edit-proj-form').onsubmit = async (ev) => {
        ev.preventDefault();
        try {
          await updateProjectDetails(project.id, {
            code: body.querySelector('#sep-code').value,
            name: body.querySelector('#sep-name').value,
            siteName: body.querySelector('#sep-site').value,
            displaced: !!body.querySelector('#sep-displaced')?.checked,
            startDate: sanitizeIsoDateKey(body.querySelector('#sep-start')?.value),
            endDate: sanitizeIsoDateKey(body.querySelector('#sep-end')?.value),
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

function openChangeSelfEmailModal(state, activeProjects) {
  const canMigrateSelf = !!state.capabilities?.isPlatinumEffective;
  const selfFicha = (state.workerProfiles || []).find((w) => normalizeEmail(w.email) === state.userEmail) || null;
  openModal(
    'Actualizar / Cambiar correo',
    `<form id="change-email-form" class="list-stack">
      <div class="muted" style="font-size:12.5px;"><strong>Cuenta actual:</strong> ${esc(state.userEmail)}</div>
      ${
        canMigrateSelf
          ? `<div style="font-size:13px;">Transfiere tu ficha, proyectos y asistencias al nuevo correo.</div>
             <div class="field"><label>Nuevo correo Google *</label><input class="input" type="email" id="new-account-email-input" placeholder="nuevo.correo@gmail.com" required /></div>
             <button class="btn btn-primary btn-block" type="submit" id="confirm-change-email-btn">Migrar cuenta</button>`
          : `<div class="role-lock-pill">🔒 Solo Admin Platinum</div>`
      }
    </form>`,
    (body, close) => {
      const form = body.querySelector('#change-email-form');
      if (!form || !canMigrateSelf) return;
      form.onsubmit = async (ev) => {
        ev.preventDefault();
        const btn = body.querySelector('#confirm-change-email-btn');
        const nextEmail = body.querySelector('#new-account-email-input')?.value || '';
        btn.disabled = true;
        btn.textContent = 'Migrando...';
        try {
          const baseProfile = selfFicha || {
            email: state.userEmail,
            displayName: state.userDisplayName || state.userEmail.split('@')[0],
            photoUrl: state.userPhotoUrl || '',
            role: 'ADMIN',
            adminTier: state.capabilities.effectiveAdminTier || 'NORMAL',
          };
          await migrateOwnAccountEmail(nextEmail, baseProfile, activeProjects);
          close();
          showToast(`Cuenta migrada a ${normalizeEmail(nextEmail)}`);
        } catch (err) {
          showToast(err.message || 'No se pudo migrar el correo');
          btn.disabled = false;
          btn.textContent = 'Migrar cuenta';
        }
      };
    }
  );
}

function downloadBackupBundleJson(bundle) {
  const json = JSON.stringify(bundle, null, 2);
  const blob = new Blob([json], { type: 'application/json;charset=utf-8' });
  const now = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  const fileName = `avance_wtg_respaldo_${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}_${pad(now.getHours())}${pad(now.getMinutes())}.json`;
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  setTimeout(() => {
    a.remove();
    URL.revokeObjectURL(url);
  }, 500);
}

function formatWebRestoreSummary(summary) {
  const parts = [`${summary.projectCount} proy.`];
  if (summary.taskCount > 0) parts.push(`${summary.taskCount} elem.`);
  if (summary.attendanceCount > 0) parts.push(`${summary.attendanceCount} asist.`);
  if (summary.crewCount > 0) parts.push(`${summary.crewCount} cuadrillas`);
  if (summary.workerProfileCount > 0) parts.push(`${summary.workerProfileCount} fichas`);
  return `Respaldo recuperado (${parts.join(' · ')})`;
}

function openBackupRecoveryModal({ title, subtitle, projectNames, onConfirm }) {
  openModal(
    title,
    `<form id="recover-form" class="list-stack">
      <div class="muted">${esc(subtitle)}</div>
      ${
        projectNames.length > 0
          ? `<div class="card-subtle" style="font-size:12.5px;">
              ${projectNames.slice(0, 4).map((n) => `<div>• ${esc(n)}</div>`).join('')}
              ${projectNames.length > 4 ? `<div class="muted">...y ${projectNames.length - 4} más</div>` : ''}
            </div>`
          : ''
      }
      <label class="card-subtle" style="display:flex;gap:8px;align-items:flex-start;cursor:pointer;">
        <input type="radio" name="restoreMode" value="RESTORE_IN_PLACE" checked />
        <div>
          <strong style="font-size:13px;">Restaurar originales</strong>
          <div class="muted">Recupera proyectos eliminados con su ID original y actualiza los que administras.</div>
        </div>
      </label>
      <label class="card-subtle" style="display:flex;gap:8px;align-items:flex-start;cursor:pointer;">
        <input type="radio" name="restoreMode" value="RESTORE_AS_COPIES" />
        <div>
          <strong style="font-size:13px;">Recuperar como copias nuevas</strong>
          <div class="muted">Crea proyectos nuevos sin sobrescribir tus proyectos actuales.</div>
        </div>
      </label>
      <button class="btn btn-primary btn-block" type="submit" id="recover-submit-btn">Recuperar ahora</button>
    </form>`,
    (body, close) => {
      body.querySelector('#recover-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const submitBtn = body.querySelector('#recover-submit-btn');
        const mode = body.querySelector('input[name="restoreMode"]:checked')?.value || 'RESTORE_IN_PLACE';
        submitBtn.disabled = true;
        submitBtn.textContent = 'Recuperando...';
        try {
          await onConfirm(mode);
          close();
        } catch (err) {
          showToast(err.message || 'Error al recuperar respaldo');
          submitBtn.disabled = false;
          submitBtn.textContent = 'Recuperar ahora';
        }
      };
    }
  );
}

const CAL_CATEGORY_META = {
  PROJECT: { label: 'Proyecto', shortTag: 'Proy' },
  WORK_100: { label: 'Proyecto', shortTag: 'Proy' },
  PROJECT_CASA_SPLIT: { label: 'Proyecto (sin horas) / Casa', shortTag: 'P/C' },
  STANDBY: { label: 'Standby', shortTag: 'SB' },
  OFICINA: { label: 'Oficina (005)', shortTag: 'Ofic' },
  BODEGA: { label: 'Bodega (002)', shortTag: 'Bod' },
  VIAJE: { label: 'Viaje (003)', shortTag: 'Viaje' },
  CURSO: { label: 'Curso (004)', shortTag: 'Curso' },
  CONGRESO: { label: 'Congreso (006)', shortTag: 'Cong' },
  CUSTOM: { label: 'Actividad', shortTag: 'Act.' },
  CASA: { label: 'En casa (001)', shortTag: 'Casa' },
  FUTURE: { label: 'Sin marcar', shortTag: '' },
};

export function launchRegisterHoursFromCalendar(dateKey, targetEmail, state, activeProjects, forceModify = false) {
  if (!dateKey || dateKey > currentTodayDateKey()) {
    showToast('No puedes registrar horas en fechas futuras');
    return;
  }
  const cleanTarget = normalizeEmail(targetEmail || state.userEmail);
  const targetProf = resolveWorkerProfileForIdentity(state.workerProfiles, cleanTarget);
  const memberObj = {
    email: cleanTarget,
    displayName: targetProf?.displayName || cleanTarget.split('@')[0],
    userCode: targetProf?.userCode || '',
  };
  const allRecords = Object.values(state.attendanceByProject || {}).flat();
  const existingRec =
    allRecords.find(
      (r) =>
        r.dateKey === dateKey &&
        !String(r.id || '').startsWith('auto_') &&
        recordBelongsToUser(r, cleanTarget === state.userEmail ? state.userUid : '', cleanTarget, targetProf?.userCode || '', state.workerProfiles) &&
        (!!String(r.entryTime || '').trim() ||
          !!String(r.exitTime || '').trim() ||
          String(r.workType || '').toUpperCase() === 'CASA')
    ) || null;
  const isModifyMode = forceModify || !!existingRec;
  const isSoloRestricted = !!state.capabilities?.isSoloRestrictedAttendance;
  const isCorp = !!state.capabilities?.isCorporateSolo;
  const isTargetCorp =
    targetProf?.role === 'ADMIN' && String(targetProf?.adminTier || '').toUpperCase() === 'CORPORATE';
  const forceCorporateOficina = isCorp || isTargetCorp;
  const codeCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const resolvedProjId = forceCorporateOficina
    ? STANDALONE_OFICINA_PROJECT_ID
    : resolveAssignedProjectForAttendanceMember(
        cleanTarget,
        existingRec?.projectId || state.selectedAttendanceProjectId || '',
        activeProjects,
        state.workerProfiles
      );
  const isStandaloneTarget = forceCorporateOficina || isStandaloneAttendanceProjectId(resolvedProjId);
  const realProj = !isStandaloneTarget ? activeProjects.find((p) => p.id === resolvedProjId) || null : null;
  const targetProject =
    isSoloRestricted || isStandaloneTarget || !realProj
      ? createStandaloneAttendanceProject({
          isCorporate: forceCorporateOficina || resolvedProjId === STANDALONE_OFICINA_PROJECT_ID,
          ownerId: state.userUid,
          ownerEmail: state.userEmail,
          adminEmails: [state.userEmail],
          adminTiers: {},
          codeCatalog,
        })
      : realProj;
  const roster =
    isSoloRestricted || isStandaloneTarget
      ? [memberObj]
      : predefinedProjectCrewMembers(
          targetProject,
          [memberObj],
          state.workerProfiles,
          state.userEmail,
          state.userDisplayName,
          !!state.workerProfilesLoaded
        );
  const isApprover = isSoloRestricted
    ? false
    : isStandaloneTarget
    ? !!state.capabilities?.canApproveAllAttendanceRequests
    : effectiveIsApproverAdmin(targetProject, state.capabilities, state.userEmail, state.userUid);
  const myRole = isSoloRestricted
    ? isCorp
      ? 'ADMIN'
      : 'BODEGUERO'
    : roleForProject(targetProject, state.userEmail, state.userUid);
  const rawInitialWt =
    existingRec?.workType ||
    (resolvedProjId === STANDALONE_OFICINA_PROJECT_ID
      ? 'OFICINA'
      : resolvedProjId === STANDALONE_BODEGA_PROJECT_ID
      ? 'BODEGA'
      : 'PROYECTO');
  const clampedInitialWt =
    forceCorporateOficina && rawInitialWt === 'PROYECTO' ? 'OFICINA' : rawInitialWt;
  openPastDateModal(targetProject, [memberObj], roster, state, isApprover, myRole, {
    initialDateKey: dateKey,
    initialMemberEmails: [cleanTarget],
    initialWorkType: clampedInitialWt,
    existingRecord: existingRec,
    isModifyMode,
  });
}

export function renderCalendarDayDetailHtml(dayEntry, state, activeProjects, targetEmail = '') {
  if (!dayEntry) return '';
  const projectsById = new Map((activeProjects || []).map((p) => [p.id, p]));
  const codeCatalog = normalizeCodeCatalog(state?.workspaceCodeCatalog);
  const workerProfiles = state?.workerProfiles || [];
  const catMeta = CAL_CATEGORY_META[dayEntry.category] || { label: dayEntry.category, shortTag: '' };
  const canRegisterDate = dayEntry.dateKey <= currentTodayDateKey();
  const canSeeLocation = !!state?.capabilities?.isNonCorporateAdmin;
  const hasRealRegistered = (dayEntry.records || []).some(
    (r) =>
      !String(r.id || '').startsWith('auto_') &&
      (!!String(r.entryTime || '').trim() ||
        !!String(r.exitTime || '').trim() ||
        String(r.workType || '').toUpperCase() === 'CASA')
  );

  let recordsHtml = '';
  if (!dayEntry.records || dayEntry.records.length === 0) {
    recordsHtml = `<div class="muted" style="font-size:12px;">${
      dayEntry.category === 'FUTURE'
        ? 'Sin registro.'
        : dayEntry.category === 'PROJECT_CASA_SPLIT'
        ? 'Sin horas registradas.'
        : 'En casa.'
    }</div>`;
  } else {
    recordsHtml = dayEntry.records
      .map((rec) => {
        const wt = String(rec.workType || 'PROYECTO').toUpperCase();
        const code = resolvedCodeForRecord(rec, projectsById, codeCatalog);
        const placeName = resolvedPlaceForRecord(rec, projectsById, codeCatalog);
        const place = code ? `[${code}] ${placeName}` : placeName;
        const modSeg = wt === 'PROYECTO' && String(rec.modality || '').toUpperCase() === 'STANDBY' ? ' · Standby' : '';
        const marker =
          String(rec.markedByEmail || '').toLowerCase() === 'sistema'
            ? rec.markedByName || 'Automático'
            : rec.markedByEmail || rec.markedByName
            ? resolveProfileDisplayName(rec.markedByEmail, rec.markedByName, workerProfiles, activeProjects)
            : '';
        const ms = Number(rec.markedAtMillis || 0) || Number(rec.updatedAtMillis || 0);
        const tsStr =
          ms > 0
            ? new Intl.DateTimeFormat('es-CL', {
                day: '2-digit',
                month: '2-digit',
                year: 'numeric',
                hour: '2-digit',
                minute: '2-digit',
              }).format(new Date(ms))
            : '';
        const auditLine = marker || tsStr ? `${marker || ''}${marker && tsStr ? ' · ' : ''}${tsStr}` : '';
        const locSummary = canSeeLocation ? formatRecordLocationSummary(rec) : '';
        return `<div style="padding-top:4px;">
          <div style="font-size:12.5px;font-weight:700;">${esc(place)}${esc(modSeg)}</div>
          ${
            wt === 'CASA'
              ? `<div class="muted" style="font-size:12px;">${esc(rec.note || 'En casa')}</div>`
              : renderTimePillsHtml({ entryTime: rec.entryTime, exitTime: rec.exitTime, lunchTime: rec.lunchTime })
          }
          ${auditLine ? `<div class="muted" style="font-size:11.5px;margin-top:2px;">${esc(auditLine)}</div>` : ''}
          ${locSummary ? `<div style="font-size:11.5px;color:var(--primary);margin-top:2px;">📍 ${esc(locSummary)}</div>` : ''}
        </div>`;
      })
      .join('');
  }

  return `<div class="card-subtle" style="margin-top:8px;border:1px solid var(--outline-variant);">
    <div style="font-weight:800;font-size:13px;margin-bottom:4px;">${esc(dayEntry.displayDate)} · ${esc(catMeta.label)}</div>
    ${
      dayEntry.hasMissingExit
        ? `<div class="att-modal-notice is-error" style="margin:6px 0;">⚠️ Falta salida</div>`
        : ''
    }
    ${recordsHtml}
    ${
      canRegisterDate
        ? hasRealRegistered
          ? `<button type="button" class="btn btn-secondary btn-sm btn-block" style="margin-top:8px;" data-action="cal-modify-hours" data-cal-date="${esc(dayEntry.dateKey)}" data-target-email="${esc(targetEmail || state?.userEmail || '')}">✏️ Modificar fecha</button>`
          : `<button type="button" class="btn btn-tonal btn-sm btn-block" style="margin-top:8px;" data-action="cal-register-hours" data-cal-date="${esc(dayEntry.dateKey)}" data-target-email="${esc(targetEmail || state?.userEmail || '')}">📅 Registrar horas</button>`
        : ''
    }
  </div>`;
}

export function renderProfileCalendarBlockHtml(stats, state, activeProjects, opts = {}) {
  const firstDow = stats.calendarDays[0]?.dayOfWeekMondayFirst || 1;
  const calPad = [...Array(firstDow - 1).fill(null), ...stats.calendarDays];
  while (calPad.length % 7 !== 0) calPad.push(null);
  const selectedDk = opts.selectedDateKey || '';
  const selectedDay = selectedDk ? stats.calendarDays.find((d) => d.dateKey === selectedDk) || null : null;
  const actionAttr = opts.calAction ? `data-action="${esc(opts.calAction)}"` : '';
  const targetEmail = opts.targetEmail || '';

  return `
    <div>
      <div style="font-weight:700;font-size:13px;margin-bottom:6px;">Calendario · ${esc(formatMonthTitleEs(stats.monthKey))}</div>
      <div class="chips-row" style="margin-bottom:6px;font-size:11px;">
        <span class="badge badge-green">Proyecto</span>
        <span class="badge cal-PROJECT_CASA_SPLIT">Proy. s/hrs</span>
        <span class="badge badge-missing-exit">Falta salida</span>
        <span class="badge badge-oficina">Oficina</span>
        <span class="badge badge-bodega">Bodega</span>
        <span class="badge badge-standby">Standby</span>
        <span class="badge badge-casa">Casa</span>
      </div>
      <div class="calendar-grid">
        ${['L', 'M', 'X', 'J', 'V', 'S', 'D'].map((d) => `<div class="cal-head">${d}</div>`).join('')}
        ${calPad
          .map((cell) => {
            if (!cell) return `<div class="cal-cell cal-FUTURE"></div>`;
            const catClass = cell.category === 'WORK_100' ? 'PROJECT' : cell.category;
            const meta = CAL_CATEGORY_META[cell.category] || { shortTag: '' };
            const selClass = selectedDk && cell.dateKey === selectedDk ? ' is-selected' : '';
            const missingExitClass = cell.hasMissingExit ? ' cal-missing-exit' : '';
            return `<button type="button" class="cal-cell cal-${catClass}${missingExitClass}${selClass}" data-cal-date="${esc(cell.dateKey)}" ${actionAttr}>
              <span class="cal-day">${cell.dayOfMonth}</span>
              ${meta.shortTag ? `<span>${esc(meta.shortTag)}</span>` : ''}
            </button>`;
          })
          .join('')}
      </div>
      <div id="${esc(opts.detailId || 'cal-day-detail')}">${renderCalendarDayDetailHtml(selectedDay, state, activeProjects, targetEmail)}</div>
    </div>
  `;
}

export function openWorkerFichaDetailModal(targetEmail, state, activeProjects) {
  const cleanEmail = normalizeEmail(targetEmail);
  const ficha = (state.workerProfiles || []).find((w) => normalizeEmail(w.email) === cleanEmail) || null;
  const displayName = resolveProfileDisplayName(cleanEmail, ficha?.displayName || '', state.workerProfiles, activeProjects);
  const photoUrl = ficha?.photoUrl || resolveKnownGooglePhoto(cleanEmail, state, activeProjects);
  const isOwn = cleanEmail === state.userEmail;
  const canEditAll = !!state.capabilities.canManageWorkerProfiles;
  const showMonthlyStats = isOwn || canEditAll;

  const allRecords = Object.values(state.attendanceByProject).flat();
  const monthKey = state.attSelectedMonth || currentTodayDateKey().slice(0, 7);
  const policyByProject = {};
  activeProjects.forEach((p) => {
    policyByProject[p.id] = normalizePolicy(p.overtimePolicy || defaultOvertimePolicy());
  });
  if (state.workspaceSchedules) {
    Object.entries(state.workspaceSchedules).forEach(([k, v]) => {
      if (v) policyByProject[k] = normalizePolicy(v);
    });
  }
  const stats = showMonthlyStats
    ? computeUserMonthlyProfileStats({
        allRecords,
        monthKey,
        targetUserEmail: cleanEmail,
        targetDisplayName: displayName,
        targetUserCode: ficha?.userCode || '',
        defaultPolicy: defaultOvertimePolicy(),
        policyByProject,
        projects: activeProjects,
        workerProfiles: state.workerProfiles,
      })
    : null;

  const memberProjects = activeProjects.filter((p) => (p.memberEmails || []).some((e) => normalizeEmail(e) === cleanEmail));
  const detailAssignMap = new Map(
    (Array.isArray(ficha?.projectAssignments) ? ficha.projectAssignments : []).map((a) => [a.projectId, a])
  );
  const memberProjectNamesWithDates = memberProjects.map((p) => {
    const base = p.code ? `${p.code} · ${p.name}` : p.name;
    const pa = detailAssignMap.get(p.id);
    const sFmt = formatIsoDateShortDisplay(pa?.startDate);
    const eFmt = formatIsoDateShortDisplay(pa?.endDate);
    return sFmt || eFmt ? `${base} [${sFmt || '—'} - ${eFmt || '—'}]` : base;
  });
  const detailContractEndFmt = formatIsoDateShortDisplay(ficha?.contractEndDate);
  let selectedDateKey = '';

  openModal(
    `Ficha · ${displayName}`,
    `<div class="list-stack">
      <div class="row-between">
        <div style="display:flex;align-items:center;gap:12px;">
          ${renderAvatar(photoUrl, displayName, true)}
          <div>
            <div style="font-weight:800;font-size:16px;">${esc(displayName)}</div>
            <div class="muted">${esc(cleanEmail)}</div>
            <div style="margin-top:4px;display:flex;gap:4px;flex-wrap:wrap;">
              ${ficha?.userCode ? `<span class="badge">Cód. ${esc(ficha.userCode)}</span>` : ''}
              <span class="badge badge-green">${esc(COLLABORATOR_ROLES[ficha?.role || 'EDITOR']?.shortLabel || 'Técnico')}</span>
              ${ficha?.role === 'ADMIN' && ficha?.adminTier ? `<span class="badge badge-amber">${esc(ADMIN_TIERS[ficha.adminTier]?.shortLabel || ficha.adminTier)}</span>` : ''}
              ${(ficha?.role === 'ADMIN' || ficha?.role === 'OWNER') && (ficha?.adminTier || 'NORMAL') !== 'CORPORATE' && ficha?.canApproveAttendance === false ? `<span class="badge badge-standby">Solo solicita (sin aprobación)</span>` : ''}
              ${ficha?.temporaryWarehouseKeeper ? `<span class="badge badge-bodega">Bodeguero temporal</span>` : ''}
            </div>
          </div>
        </div>
        ${canEditAll ? `<button class="btn btn-tonal btn-sm" id="ficha-edit-btn">Editar ficha</button>` : ''}
      </div>

      ${
        isOwn || canEditAll
          ? `<div class="card-subtle">
              <div class="row-between" style="flex-wrap:wrap;gap:8px;">
                <span style="font-size:12.5px;font-weight:700;">Foto y cuenta</span>
                <div style="display:flex;gap:6px;flex-wrap:wrap;">
                  <label class="btn btn-secondary btn-sm" style="cursor:pointer;">
                    Cambiar foto
                    <input type="file" accept="image/*" id="ficha-photo-input" style="display:none;" />
                  </label>
                  ${isOwn && state.capabilities?.isPlatinumEffective ? `<button type="button" class="btn btn-tonal btn-sm" id="ficha-change-email-btn">Actualizar correo</button>` : ''}
                </div>
              </div>
            </div>`
          : ''
      }

      <div class="card-subtle">
        <div class="row-between" style="margin-bottom:6px;gap:8px;flex-wrap:wrap;">
          <div style="font-weight:700;font-size:13px;">Certificaciones y Proyectos</div>
          ${isOwn && !canEditAll ? `<button type="button" class="btn btn-tonal btn-sm" id="ficha-edit-certs-btn">Editar cert. y licencia</button>` : ''}
        </div>
        <div class="muted">
          <strong>Proyectos:</strong> ${esc(memberProjectNamesWithDates.join(', ') || 'Sin proyecto asignado')}<br/>
          ${detailContractEndFmt ? `<strong>Fin contrato:</strong> ${esc(detailContractEndFmt)}<br/>` : ''}
          <strong>IRATA:</strong> ${esc(ficha?.irataLevel || '—')}${ficha?.irataRenewalDate ? ` (Renov: ${esc(ficha.irataRenewalDate)})` : ''}<br/>
          <strong>GWO:</strong> ${esc(ficha?.gwoCert || '—')}${ficha?.gwoRenewalDate ? ` (Renov: ${esc(ficha.gwoRenewalDate)})` : ''}<br/>
          <strong>Licencia conducir:</strong> ${esc(ficha?.driverLicense || '—')}
          ${ficha?.notes ? `<br/><strong>Notas:</strong> ${esc(ficha.notes)}` : ''}
        </div>
      </div>

      ${
        showMonthlyStats && stats
          ? `<div class="att-month-bar">
              <button type="button" class="att-month-nav-btn" id="ficha-prev-month" aria-label="Mes anterior">◀</button>
              <div class="att-month-title" style="font-size:15px;">${esc(formatMonthTitleEs(monthKey))}</div>
              <button type="button" class="att-month-nav-btn" id="ficha-next-month" aria-label="Mes siguiente">▶</button>
            </div>
            ${renderProfileCalendarBlockHtml(stats, state, activeProjects, {
              selectedDateKey,
              detailId: 'ficha-cal-day-detail',
              targetEmail: cleanEmail,
            })}`
        : ''
      }
      <div class="modal-sticky-actions">
        ${canEditAll ? `<button type="button" class="btn btn-tonal" style="flex:1;" id="ficha-footer-edit-btn">Editar ficha</button>` : ''}
        <button type="button" class="btn btn-secondary" style="flex:1;" id="ficha-footer-close-btn">Cerrar</button>
      </div>
    </div>`,
    (body, close) => {
      const bindCalDetailRegisterBtn = () => {
        body.querySelectorAll('#ficha-cal-day-detail [data-action="cal-register-hours"], #ficha-cal-day-detail [data-action="cal-modify-hours"]').forEach((regBtn) => {
          regBtn.addEventListener('click', () => {
            const dk = regBtn.dataset.calDate || '';
            const em = regBtn.dataset.targetEmail || cleanEmail;
            const isMod = regBtn.dataset.action === 'cal-modify-hours';
            close();
            launchRegisterHoursFromCalendar(dk, em, state, activeProjects, isMod);
          });
        });
      };
      body.querySelectorAll('.cal-cell[data-cal-date]').forEach((cellBtn) => {
        cellBtn.addEventListener('click', () => {
          const dk = cellBtn.dataset.calDate || '';
          selectedDateKey = selectedDateKey === dk ? '' : dk;
          body.querySelectorAll('.cal-cell[data-cal-date]').forEach((b) => {
            b.classList.toggle('is-selected', selectedDateKey && b.dataset.calDate === selectedDateKey);
          });
          const dayEntry = selectedDateKey && stats
            ? stats.calendarDays.find((d) => d.dateKey === selectedDateKey) || null
            : null;
          const detailEl = body.querySelector('#ficha-cal-day-detail');
          if (detailEl) {
            detailEl.innerHTML = renderCalendarDayDetailHtml(dayEntry, state, activeProjects, cleanEmail);
            bindCalDetailRegisterBtn();
          }
        });
      });
      bindCalDetailRegisterBtn();
      body.querySelector('#ficha-prev-month')?.addEventListener('click', () => {
        openWorkerFichaDetailModal(
          targetEmail,
          { ...state, attSelectedMonth: shiftProfileMonthKey(monthKey, -1) },
          activeProjects
        );
      });
      body.querySelector('#ficha-next-month')?.addEventListener('click', () => {
        openWorkerFichaDetailModal(
          targetEmail,
          { ...state, attSelectedMonth: shiftProfileMonthKey(monthKey, 1) },
          activeProjects
        );
      });
      const triggerEditFicha = () => {
        close();
        openEditFichaModal(ficha || { email: cleanEmail, displayName, photoUrl }, state, activeProjects);
      };
      body.querySelector('#ficha-edit-btn')?.addEventListener('click', triggerEditFicha);
      body.querySelector('#ficha-footer-edit-btn')?.addEventListener('click', triggerEditFicha);
      body.querySelector('#ficha-footer-close-btn')?.addEventListener('click', close);
      body.querySelector('#ficha-edit-certs-btn')?.addEventListener('click', () => {
        close();
        openEditSelfCertificationsModal(ficha, state, activeProjects, displayName);
      });
      body.querySelector('#ficha-change-email-btn')?.addEventListener('click', () => {
        close();
        openChangeSelfEmailModal(state, activeProjects);
      });
      body.querySelector('#ficha-photo-input')?.addEventListener('change', async (ev) => {
        const file = ev.target.files?.[0];
        if (!file) return;
        try {
          const dataUrl = await compressImageToDataUrl(file);
          if (isOwn && !canEditAll) {
            await updateOwnWorkerProfilePhoto(ficha, dataUrl, activeProjects, displayName);
          } else {
            await upsertWorkerProfile(
              { ...(ficha || { email: cleanEmail, displayName }), photoUrl: dataUrl },
              activeProjects,
              null,
              '',
              state.workerProfiles
            );
          }
          close();
          showToast('Foto de perfil actualizada');
        } catch (err) {
          showToast(err.message);
        }
      });
    }
  );
}

function openEditFichaModal(ficha, state, activeProjects) {
  const isNew = !ficha?.id;
  const cleanEmailLower = normalizeEmail(ficha?.email || '');
  const adminProjs = activeProjects.filter(
    (p) =>
      p.ownerId === state.userUid ||
      normalizeEmail(p.ownerEmail) === state.userEmail ||
      (p.adminEmails || []).some((e) => normalizeEmail(e) === state.userEmail)
  );
  const preselectedIds = new Set(
    cleanEmailLower
      ? adminProjs
          .filter((p) => (p.memberEmails || []).some((e) => normalizeEmail(e) === cleanEmailLower))
          .map((p) => p.id)
      : []
  );

  const existingWithFicha = new Set((state.workerProfiles || []).map((w) => normalizeEmail(w.email)));
  const collabSuggestions = [];
  const seenEmails = new Set();
  for (const p of activeProjects) {
    for (const mp of p.memberProfiles || []) {
      const em = normalizeEmail(mp.email);
      if (!em || seenEmails.has(em) || (isNew && existingWithFicha.has(em))) continue;
      seenEmails.add(em);
      collabSuggestions.push({
        email: em,
        displayName: mp.displayName || em.split('@')[0],
        photoUrl: mp.photoUrl || resolveKnownGooglePhoto(em, state, activeProjects),
        role: mp.role || 'EDITOR',
      });
    }
  }

  let currentPhotoUrl = ficha?.photoUrl || resolveKnownGooglePhoto(cleanEmailLower, state, activeProjects);
  const existingAssignMap = new Map(
    (Array.isArray(ficha?.projectAssignments) ? ficha.projectAssignments : []).map((a) => [a.projectId, a])
  );

  openModal(
    isNew ? 'Nueva ficha de usuario' : `Editar ficha · ${ficha.displayName}`,
    `<form id="ficha-form">
      <div class="card-subtle" style="display:flex;align-items:center;gap:12px;margin-bottom:10px;">
        <div id="ff-avatar-preview">${renderAvatar(currentPhotoUrl, ficha?.displayName || cleanEmailLower || 'N', true)}</div>
        <div style="flex:1;min-width:0;">
          <div style="font-weight:700;font-size:13px;" id="ff-photo-status">
            ${currentPhotoUrl ? 'Foto vinculada' : 'Foto de Google automática'}
          </div>
        </div>
      </div>
      ${
        isNew && collabSuggestions.length > 0
          ? `<div class="field">
              <label>Colaboradores con cuenta Google</label>
              <div class="chips-row" id="ff-suggestions">
                ${collabSuggestions
                  .slice(0, 8)
                  .map(
                    (c) => `<button type="button" class="chip" data-suggest-email="${esc(c.email)}">
                      ${esc(c.displayName)}
                    </button>`
                  )
                  .join('')}
              </div>
            </div>`
          : ''
      }
      <div class="field"><label>Nombre completo *</label><input class="input" id="ff-name" value="${esc(ficha?.displayName || '')}" required /></div>
      <div class="grid-2">
        <div class="field"><label>Correo Google acoplado *</label><input class="input" type="email" id="ff-email" value="${esc(ficha?.email || '')}" required /></div>
        <div class="field"><label>Código usuario (opcional)</label><input class="input" id="ff-user-code" maxlength="30" value="${esc(ficha?.userCode || '')}" placeholder="Ej. TEC-014" /></div>
      </div>
      <div class="grid-2">
        <div class="field"><label>Categoría / Rol</label>
          <select class="select" id="ff-role">
            ${ASSIGNABLE_ROLES.map((r) => `<option value="${r}" ${(ficha?.role || 'EDITOR') === r ? 'selected' : ''}>${COLLABORATOR_ROLES[r].shortLabel}</option>`).join('')}
          </select>
        </div>
        <div class="field"><label>Nivel Administrativo</label>
          <select class="select" id="ff-tier">
            <option value="NORMAL" ${(ficha?.adminTier || 'NORMAL') === 'NORMAL' ? 'selected' : ''}>Gold</option>
            <option value="CORPORATE" ${ficha?.adminTier === 'CORPORATE' ? 'selected' : ''}>Corporativo</option>
            <option value="PLATINUM" ${ficha?.adminTier === 'PLATINUM' ? 'selected' : ''}>Platinum</option>
          </select>
        </div>
      </div>
      <div class="card-subtle" id="ff-can-approve-wrap" style="margin-bottom:10px;padding:10px 12px;display:${(ficha?.role || 'EDITOR') === 'ADMIN' && (ficha?.adminTier || 'NORMAL') !== 'CORPORATE' ? 'block' : 'none'};">
        <label style="display:flex;align-items:flex-start;gap:10px;cursor:${state.capabilities?.isPlatinumEffective ? 'pointer' : 'default'};margin:0;">
          <input type="checkbox" id="ff-can-approve" ${ficha?.canApproveAttendance !== false ? 'checked' : ''} ${state.capabilities?.isPlatinumEffective ? '' : 'disabled'} style="margin-top:3px;width:18px;height:18px;" />
          <span>
            <strong style="display:block;font-size:13.5px;">Puede aprobar asistencias</strong>
            <span class="muted" style="font-size:12px;">${state.capabilities?.isPlatinumEffective ? 'Si está desactivado, sus marcas pasan a Pendiente de aprobación.' : 'Solo Administrativo Platinum puede cambiar esta autorización.'}</span>
          </span>
        </label>
      </div>
      <div class="card-subtle" style="margin-bottom:10px;padding:10px 12px;">
        <label style="display:flex;align-items:flex-start;gap:10px;cursor:pointer;margin:0;">
          <input type="checkbox" id="ff-temp-bod" ${ficha?.temporaryWarehouseKeeper ? 'checked' : ''} style="margin-top:3px;width:18px;height:18px;" />
          <span>
            <strong style="display:block;font-size:13.5px;">Bodeguero temporal</strong>
            <span class="muted" style="font-size:12px;">Otorga permisos de Bodega.</span>
          </span>
        </label>
      </div>
      <div class="field"><label>Fecha término de contrato (opcional)</label><input class="input" type="date" id="ff-contract-end" value="${esc(sanitizeIsoDateKey(ficha?.contractEndDate))}" /></div>
      ${
        adminProjs.length > 0
          ? `<div class="field">
              <label>Proyectos asignados (opcional)</label>
              <div class="list-stack" id="ff-projects-wrap">
                ${adminProjs
                  .map((p) => {
                    const checked = preselectedIds.has(p.id);
                    const pa = existingAssignMap.get(p.id) || {};
                    return `<div class="card-subtle" style="padding:8px 10px;">
                      <label class="chip ${checked ? 'selected' : ''}" style="cursor:pointer;">
                        <input type="checkbox" value="${esc(p.id)}" ${checked ? 'checked' : ''} style="display:none;" />
                        <span>${checked ? '✓ ' : ''}${esc(p.code ? `${p.code} · ${p.name}` : p.name)}</span>
                      </label>
                      <div class="grid-2" data-assign-dates="${esc(p.id)}" style="margin-top:8px;${checked ? 'display:grid;' : 'display:none;'}">
                        <div class="field" style="margin:0;"><label>Inicio asign.</label><input class="input" type="date" data-assign-start="${esc(p.id)}" value="${esc(sanitizeIsoDateKey(pa.startDate))}" /></div>
                        <div class="field" style="margin:0;"><label>Fin asign.</label><input class="input" type="date" data-assign-end="${esc(p.id)}" value="${esc(sanitizeIsoDateKey(pa.endDate))}" /></div>
                      </div>
                    </div>`;
                  })
                  .join('')}
              </div>
            </div>`
          : ''
      }
      <div class="grid-2">
        <div class="field"><label>IRATA (ej. L2)</label><input class="input" id="ff-irata" value="${esc(ficha?.irataLevel || '')}" /></div>
        <div class="field"><label>Renovación IRATA</label><input class="input" type="date" id="ff-irata-date" value="${esc(ficha?.irataRenewalDate || '')}" /></div>
      </div>
      <div class="grid-2">
        <div class="field"><label>GWO (ej. BST & ART)</label><input class="input" id="ff-gwo" value="${esc(ficha?.gwoCert || '')}" /></div>
        <div class="field"><label>Renovación GWO</label><input class="input" type="date" id="ff-gwo-date" value="${esc(ficha?.gwoRenewalDate || '')}" /></div>
      </div>
      <div class="field"><label>Licencia de conducir</label><input class="input" id="ff-lic" value="${esc(ficha?.driverLicense || '')}" /></div>
      <div class="field"><label>Notas</label><textarea class="textarea" id="ff-notes">${esc(ficha?.notes || '')}</textarea></div>
      <div class="modal-sticky-actions">
        <button class="btn btn-primary btn-block" type="submit">Guardar ficha</button>
        ${!isNew ? `<button class="btn btn-danger" type="button" id="ff-delete">Eliminar</button>` : ''}
      </div>
    </form>`,
    (body, close) => {
      const emailInput = body.querySelector('#ff-email');
      const nameInput = body.querySelector('#ff-name');
      const roleSel = body.querySelector('#ff-role');
      const tierSel = body.querySelector('#ff-tier');
      const canApproveWrap = body.querySelector('#ff-can-approve-wrap');
      const previewEl = body.querySelector('#ff-avatar-preview');
      const statusEl = body.querySelector('#ff-photo-status');

      const syncCanApproveVisibility = () => {
        if (!canApproveWrap) return;
        const showApproverToggle = roleSel.value === 'ADMIN' && tierSel.value !== 'CORPORATE';
        canApproveWrap.style.display = showApproverToggle ? 'block' : 'none';
      };
      roleSel?.addEventListener('change', syncCanApproveVisibility);
      tierSel?.addEventListener('change', syncCanApproveVisibility);
      syncCanApproveVisibility();

      const refreshPreview = () => {
        const em = normalizeEmail(emailInput.value);
        const resolved = ficha?.photoUrl || resolveKnownGooglePhoto(em, state, activeProjects);
        currentPhotoUrl = resolved;
        previewEl.innerHTML = renderAvatar(resolved, nameInput.value || em || 'N', true);
        if (statusEl) statusEl.textContent = resolved ? 'Foto de perfil vinculada' : 'Foto de Google automática';
      };

      emailInput.addEventListener('input', refreshPreview);
      nameInput.addEventListener('input', refreshPreview);

      body.querySelectorAll('[data-suggest-email]').forEach((chip) => {
        chip.onclick = () => {
          const picked = collabSuggestions.find((c) => c.email === chip.dataset.suggestEmail);
          if (!picked) return;
          emailInput.value = picked.email;
          if (!nameInput.value.trim()) nameInput.value = picked.displayName;
          roleSel.value = picked.role === 'OWNER' ? 'ADMIN' : picked.role;
          syncCanApproveVisibility();
          refreshPreview();
        };
      });

      body.querySelectorAll('#ff-projects-wrap input[type="checkbox"]').forEach((cb) => {
        cb.onchange = () => {
          const chip = cb.closest('.chip');
          const span = chip?.querySelector('span');
          const p = adminProjs.find((pr) => pr.id === cb.value);
          const labelText = p ? (p.code ? `${p.code} · ${p.name}` : p.name) : cb.value;
          chip?.classList.toggle('selected', cb.checked);
          if (span) span.textContent = `${cb.checked ? '✓ ' : ''}${labelText}`;
          const datesRow = cb.closest('.card-subtle')?.querySelector(`[data-assign-dates="${cb.value}"]`);
          if (datesRow) datesRow.style.display = cb.checked ? 'grid' : 'none';
        };
      });
      body.querySelector('#ff-delete')?.addEventListener('click', async () => {
        try {
          await deleteWorkerProfile(ficha.id);
          close();
          showToast('Ficha eliminada');
        } catch (err) {
          showToast(err.message);
        }
      });
      body.querySelector('#ficha-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const pickedProjIds = [...body.querySelectorAll('#ff-projects-wrap input[type="checkbox"]:checked')].map((cb) => cb.value);
        const projectAssignments = pickedProjIds.map((pid) => ({
          projectId: pid,
          startDate: sanitizeIsoDateKey(body.querySelector(`[data-assign-start="${pid}"]`)?.value),
          endDate: sanitizeIsoDateKey(body.querySelector(`[data-assign-end="${pid}"]`)?.value),
        }));
        const cleanTypedEmail = normalizeEmail(emailInput.value);
        const finalPhoto = currentPhotoUrl || resolveKnownGooglePhoto(cleanTypedEmail, state, activeProjects);
        try {
          await upsertWorkerProfile(
            {
              ...(ficha || {}),
              displayName: nameInput.value,
              email: emailInput.value,
              photoUrl: finalPhoto,
              role: roleSel.value,
              adminTier: body.querySelector('#ff-tier').value,
              canApproveAttendance: state.capabilities?.isPlatinumEffective
                ? body.querySelector('#ff-can-approve')?.checked !== false
                : ficha?.canApproveAttendance !== false,
              temporaryWarehouseKeeper: !!body.querySelector('#ff-temp-bod')?.checked,
              userCode: body.querySelector('#ff-user-code')?.value || '',
              contractEndDate: sanitizeIsoDateKey(body.querySelector('#ff-contract-end')?.value),
              projectAssignments,
              irataLevel: body.querySelector('#ff-irata').value,
              irataRenewalDate: body.querySelector('#ff-irata-date').value,
              gwoCert: body.querySelector('#ff-gwo').value,
              gwoRenewalDate: body.querySelector('#ff-gwo-date').value,
              driverLicense: body.querySelector('#ff-lic').value,
              notes: body.querySelector('#ff-notes').value,
            },
            activeProjects,
            pickedProjIds,
            cleanEmailLower,
            state.workerProfiles
          );
          if (typeof window !== 'undefined' && typeof window.dispatchEvent === 'function') {
            window.dispatchEvent(new CustomEvent('avance:ficha-saved'));
          }
          close();
          showToast(
            cleanEmailLower && cleanTypedEmail && cleanEmailLower !== cleanTypedEmail
              ? `Correo actualizado y datos migrados a ${cleanTypedEmail}`
              : 'Ficha guardada'
          );
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openEditSelfCertificationsModal(ficha, state, activeProjects, fallbackName = '') {
  openModal(
    'Mis Certificaciones y Licencia',
    `<form id="self-certs-form" class="list-stack">
      <div class="grid-2">
        <div class="field"><label>IRATA (ej. L1, L2, L3)</label><input class="input" id="sc-irata" maxlength="30" value="${esc(ficha?.irataLevel || '')}" placeholder="Ej. IRATA L2" /></div>
        <div class="field"><label>Renovación IRATA</label><input class="input" type="date" id="sc-irata-date" value="${esc(sanitizeIsoDateKey(ficha?.irataRenewalDate))}" /></div>
      </div>
      <div class="grid-2">
        <div class="field"><label>GWO (ej. BST & ART)</label><input class="input" id="sc-gwo" maxlength="60" value="${esc(ficha?.gwoCert || '')}" placeholder="Ej. GWO BST + ART" /></div>
        <div class="field"><label>Renovación GWO</label><input class="input" type="date" id="sc-gwo-date" value="${esc(sanitizeIsoDateKey(ficha?.gwoRenewalDate))}" /></div>
      </div>
      <div class="field"><label>Licencia de conducir</label><input class="input" id="sc-lic" maxlength="60" value="${esc(ficha?.driverLicense || '')}" placeholder="Ej. Clase B" /></div>
      <button class="btn btn-primary btn-block" type="submit" id="sc-save-btn">Guardar cambios</button>
    </form>`,
    (body, close) => {
      body.querySelector('#self-certs-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const saveBtn = body.querySelector('#sc-save-btn');
        saveBtn.disabled = true;
        saveBtn.textContent = 'Guardando...';
        try {
          await updateOwnWorkerCertificationsAndLicense(
            ficha,
            {
              irataLevel: body.querySelector('#sc-irata').value,
              irataRenewalDate: sanitizeIsoDateKey(body.querySelector('#sc-irata-date').value) || body.querySelector('#sc-irata-date').value,
              gwoCert: body.querySelector('#sc-gwo').value,
              gwoRenewalDate: sanitizeIsoDateKey(body.querySelector('#sc-gwo-date').value) || body.querySelector('#sc-gwo-date').value,
              driverLicense: body.querySelector('#sc-lic').value,
            },
            activeProjects,
            fallbackName
          );
          close();
          showToast('Certificaciones y licencia actualizadas');
        } catch (err) {
          showToast(err.message || 'No se pudieron actualizar tus certificaciones');
          saveBtn.disabled = false;
          saveBtn.textContent = 'Guardar cambios';
        }
      };
    }
  );
}

