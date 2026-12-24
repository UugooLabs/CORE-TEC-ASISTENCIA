import {
  clampModalityForWorkType,
  normalizeEmail,
  normalizeTimeHhMm,
  normalizeUserCode,
  parseTimeToMinutes,
} from './models.js';

export const BITACORA_FAMILIES = {
  TERRENO_1XXX: { id: 'TERRENO_1XXX', prefix: '1xxx', label: 'Terreno / OT', shortLabel: '1xxx Terreno', color: '#16a34a' },
  PAUSAS_4XXX: { id: 'PAUSAS_4XXX', prefix: '4xxx', label: 'Pausa / Stand by', shortLabel: '4xxx Pausa', color: '#64748b' },
  INTERNAS_2XXX: { id: 'INTERNAS_2XXX', prefix: '2xxx', label: 'Bodega / Internas', shortLabel: '2xxx Internas', color: '#8b5cf6' },
  AUSENCIAS_3XXX: { id: 'AUSENCIAS_3XXX', prefix: '3xxx', label: 'Ausencia (Día completo)', shortLabel: '3xxx Ausencia', color: '#475569' },
  DESVIACION_0XXX: { id: 'DESVIACION_0XXX', prefix: '0xxx', label: 'Desviación en WTG', shortLabel: '0xxx Desv.', color: '#f59e0b' },
};

export const BITACORA_HOUR_TYPES = {
  NORMAL: { id: 'Normal', label: 'Hora normal' },
  ALMUERZO: { id: 'Almuerzo', label: 'Almuerzo (0,00 h)' },
  HE50: { id: 'HE50', label: 'Hora extra 50%' },
  HE100: { id: 'HE100', label: 'Hora extra 100%' },
  STANDBY: { id: 'StandBy', label: 'Stand by cliente' },
};

export const BITACORA_CODES = [
  // 1xxx Terreno
  { code: '1000', family: 'TERRENO_1XXX', label: 'Movilización', shortCode: '10', color: '#f97316', requiresWtgOt: true, hint: 'Charla de seguridad, AST, permisos y preparación' },
  { code: '1010', family: 'TERRENO_1XXX', label: 'Traslado WTG', shortCode: '10', color: '#3b82f6', requiresWtgOt: true, hint: 'Traslado a/desde o entre turbinas' },
  { code: '1100', family: 'TERRENO_1XXX', label: 'Tiempo en turbina', shortCode: '11', color: '#16a34a', requiresWtgOt: true, hint: 'Trabajo efectivo en pala o turbina' },
  { code: '1200', family: 'TERRENO_1XXX', label: 'Informes técnicos', shortCode: '12', color: '#06b6d4', requiresWtgOt: true, hint: 'Elaboración de informe técnico y registro fotográfico' },
  { code: '1900', family: 'TERRENO_1XXX', label: 'Desmovilización', shortCode: '19', color: '#ea580c', requiresWtgOt: true, hint: 'Orden de herramientas, documentos y cierre' },

  // 4xxx Pausas
  { code: '4100', family: 'PAUSAS_4XXX', label: 'Almuerzo', shortCode: '41', color: '#64748b', isLunch: true, defaultHourType: 'Almuerzo', hint: 'Colación / pausa (0,00 h efectivas)' },
  { code: '4200', family: 'PAUSAS_4XXX', label: 'Stand by', shortCode: '42', color: '#dc2626', requiresWtgOt: true, requiresClientBackup: true, defaultHourType: 'StandBy', hint: 'Espera por orden del cliente (exige respaldo)' },

  // 0xxx Desviaciones (sub-estado de 1100)
  { code: '0020', family: 'DESVIACION_0XXX', label: 'Falta grúa / permiso / repuestos', shortCode: '02', color: '#f59e0b', requiresWtgOt: true, isDeviation: true, hint: 'Espera dentro de WTG (máx. 2,00 h)' },
  { code: '0030', family: 'DESVIACION_0XXX', label: 'Clima adverso', shortCode: '03', color: '#f59e0b', requiresWtgOt: true, isDeviation: true, hint: 'Viento, lluvia o tormenta eléctrica (máx. 2,00 h)' },

  // 2xxx Internas
  { code: '2010', family: 'INTERNAS_2XXX', label: 'Tareas administrativas', shortCode: '20', color: '#8b5cf6', requiresCostCenter: true, hint: 'Oficina, rendiciones e informes internos' },
  { code: '2020', family: 'INTERNAS_2XXX', label: 'Bodega y taller', shortCode: '20', color: '#7c3aed', requiresCostCenter: true, hint: 'Inventario, kits, fabricación o preparación de piezas' },
  { code: '2030', family: 'INTERNAS_2XXX', label: 'Mantención de vehículo', shortCode: '20', color: '#8b5cf6', requiresCostCenter: true, hint: 'Limpieza, reparación o revisión técnica' },
  { code: '2040', family: 'INTERNAS_2XXX', label: 'Capacitación', shortCode: '20', color: '#9333ea', requiresCostCenter: true, hint: 'Cursos, inducciones y certificaciones' },
  { code: '2050', family: 'INTERNAS_2XXX', label: 'Viaje de larga distancia', shortCode: '20', color: '#6d28d9', requiresCostCenter: true, hint: 'Viaje entre regiones (centro de costo, sin OT)' },
  { code: '2060', family: 'INTERNAS_2XXX', label: 'Reunión', shortCode: '20', color: '#8b5cf6', requiresCostCenter: true, hint: 'Reuniones de equipo o coordinación' },
  { code: '2070', family: 'INTERNAS_2XXX', label: 'Reunión de seguridad', shortCode: '20', color: '#8b5cf6', requiresCostCenter: true, hint: 'Reunión o capacitación de seguridad' },
  { code: '2080', family: 'INTERNAS_2XXX', label: 'Tiempo indirecto en sitio', shortCode: '20', color: '#7c3aed', requiresCostCenter: true, hint: 'Supervisión / apoyo en parque sin WTG' },
  { code: '2090', family: 'INTERNAS_2XXX', label: 'Tiempo indirecto fuera de sitio', shortCode: '20', color: '#7c3aed', requiresCostCenter: true, hint: 'Supervisión / apoyo fuera de parque' },

  // 3xxx Ausencias
  { code: '3010', family: 'AUSENCIAS_3XXX', label: 'Licencia médica', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: 'Respaldo: Licencia médica' },
  { code: '3020', family: 'AUSENCIAS_3XXX', label: 'Exámenes médicos', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: 'Respaldo: Comprobante de atención' },
  { code: '3030', family: 'AUSENCIAS_3XXX', label: 'Vacaciones', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: 'Respaldo: Solicitud aprobada' },
  { code: '3040', family: 'AUSENCIAS_3XXX', label: 'Matrimonio o AUC', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: '5 días hábiles · Certificado' },
  { code: '3050', family: 'AUSENCIAS_3XXX', label: 'Nacimiento de hijo', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: '5 días pagados · Certificado nacimiento' },
  { code: '3060', family: 'AUSENCIAS_3XXX', label: 'Fallecimiento', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: 'Art. 66 · Certificado defunción' },
  { code: '3070', family: 'AUSENCIAS_3XXX', label: 'Accidente del trabajo', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: 'Ley 16.744 · Licencia mutualidad' },
  { code: '3090', family: 'AUSENCIAS_3XXX', label: 'Otros permisos', shortCode: '30', color: '#475569', requiresAbsenceBackup: true, hint: 'Citación o certificado legal' },
];

export const BITACORA_TEMPLATES = [
  {
    id: 'STANDARD_1_WTG',
    title: 'Jornada Estándar 1 WTG',
    subtitle: '08:00 a 17:00 · 8,00 h efectivas + 1h almuerzo',
    codesPreview: '1000 · 1010 · 1100 · 4100 · 1100 · 1010 · 1900',
  },
  {
    id: 'TWO_WTG_CHANGE',
    title: 'Cambio de WTG (2 OT)',
    subtitle: 'Divide mañana (OT A) y tarde (OT B) según secc. 11.1',
    codesPreview: '1000 · 1010(A) · 1100(A) · 1010(B) · 4100 · 1100(B) · 1010(B) · 1900(B)',
  },
  {
    id: 'BODEGA_BAD_WEATHER',
    title: 'Día Bodega / Mal Tiempo',
    subtitle: '2020 Bodega (8h) + 4100 Almuerzo · Bloquea HE y Stand by',
    codesPreview: '2020 (4h) · 4100 (1h) · 2020 (4h)',
  },
];

export function findBitacoraCode(code) {
  const c = String(code || '').trim();
  return BITACORA_CODES.find((item) => item.code === c) || BITACORA_CODES[0];
}

export function codesForBitacoraFamily(familyKey) {
  if (familyKey === 'PAUSAS_4XXX') {
    return BITACORA_CODES.filter((c) => c.family === 'PAUSAS_4XXX' || c.family === 'DESVIACION_0XXX');
  }
  return BITACORA_CODES.filter((c) => c.family === familyKey);
}

export function bitacoraDocId(dateKey, email) {
  const cleanDate = String(dateKey || '').trim();
  const cleanEmail = normalizeEmail(email).replace(/[^a-z0-9_-]/g, '_').slice(0, 80);
  return `${cleanDate}_${cleanEmail}` || 'bitacora_default';
}

export function initialActivityCodeForWorkType(workType, modality = 'NORMAL') {
  const wt = String(workType || 'PROYECTO').toUpperCase();
  const mod = String(modality || 'NORMAL').toUpperCase();
  if (wt === 'PROYECTO') return mod === 'STANDBY' ? '4200' : '1000';
  if (wt === 'BODEGA') return '2020';
  if (wt === 'VIAJE') return '2050';
  if (wt === 'CURSO') return '2040';
  return '2010';
}

export function roundMinutesToQuarterHour(totalMinutes) {
  const safe = Math.max(0, Math.min(23 * 60 + 45, Number(totalMinutes) || 0));
  return Math.max(0, Math.min(23 * 60 + 45, Math.round(safe / 15) * 15));
}

export function formatMinutesToHhMm(totalMinutes) {
  const safe = Math.max(0, Math.min(23 * 60 + 59, Math.round(Number(totalMinutes) || 0)));
  return `${String(Math.floor(safe / 60)).padStart(2, '0')}:${String(safe % 60).padStart(2, '0')}`;
}

export function snapHhMmToQuarterHour(rawHhMm) {
  const mins = parseTimeToMinutes(rawHhMm);
  if (mins == null) return normalizeTimeHhMm(rawHhMm);
  return formatMinutesToHhMm(roundMinutesToQuarterHour(mins));
}

export function stepQuarterHour(rawHhMm, deltaQuarters) {
  const base = parseTimeToMinutes(rawHhMm);
  const mins = base == null ? 8 * 60 : base;
  const next = Math.max(0, Math.min(23 * 60 + 45, mins + deltaQuarters * 15));
  return formatMinutesToHhMm(next);
}

export function formatHoursCommaDecimal(minutes) {
  const hrs = Math.max(0, Number(minutes) || 0) / 60;
  return hrs.toFixed(2).replace('.', ',');
}

export function normalizeHourType(raw, activityCode = '1100') {
  if (activityCode === '4100') return 'Almuerzo';
  if (activityCode === '4200') return 'StandBy';
  const clean = String(raw || '').trim().toUpperCase();
  if (clean === 'HE50') return 'HE50';
  if (clean === 'HE100') return 'HE100';
  if (clean === 'STANDBY') return 'StandBy';
  if (clean === 'ALMUERZO') return 'Almuerzo';
  return 'Normal';
}

export function normalizeBitacoraSegment(raw, idx = 0) {
  const activityCode = String(raw?.activityCode || '1100').trim().slice(0, 10) || '1100';
  const deviationCode = activityCode === '1100' && (raw?.deviationCode === '0020' || raw?.deviationCode === '0030')
    ? raw.deviationCode
    : '';
  const startTime = normalizeTimeHhMm(raw?.startTime || '');
  const endTime = normalizeTimeHhMm(raw?.endTime || '');
  return {
    id: String(raw?.id || `seg_${idx + 1}_${startTime.replace(':', '')}`).slice(0, 64),
    activityCode,
    deviationCode,
    hourType: normalizeHourType(raw?.hourType, activityCode),
    projectId: String(raw?.projectId || '').trim().slice(0, 128),
    projectName: String(raw?.projectName || '').trim().slice(0, 120),
    costCenter: String(raw?.costCenter || '').trim().slice(0, 120),
    wtg: String(raw?.wtg || '').trim().slice(0, 60),
    ot: String(raw?.ot || '').trim().slice(0, 60),
    startTime,
    endTime,
    isActive: !!raw?.isActive && !endTime,
    description: String(raw?.description || '').trim().slice(0, 240),
    backupNote: String(raw?.backupNote || '').trim().slice(0, 300),
    backupPhotoDataUrl: String(raw?.backupPhotoDataUrl || '').slice(0, 180000),
    supervisorAuthName: String(raw?.supervisorAuthName || '').trim().slice(0, 120),
    templateLockedNoHe: !!raw?.templateLockedNoHe,
  };
}

export function segmentDurationMinutes(seg) {
  const s = parseTimeToMinutes(seg?.startTime || '');
  const e = parseTimeToMinutes(seg?.endTime || '');
  if (s == null || e == null) return 0;
  return Math.max(0, e - s);
}

export function sortBitacoraSegments(segments = []) {
  return [...segments]
    .map((s, idx) => normalizeBitacoraSegment(s, idx))
    .sort((a, b) => {
      const sa = parseTimeToMinutes(a.startTime) ?? 9999;
      const sb = parseTimeToMinutes(b.startTime) ?? 9999;
      if (sa !== sb) return sa - sb;
      if (a.isActive !== b.isActive) return a.isActive ? 1 : -1;
      const ea = parseTimeToMinutes(a.endTime) ?? 9999;
      const eb = parseTimeToMinutes(b.endTime) ?? 9999;
      return ea - eb;
    });
}

export function applySection11TransferOtRules(segments = []) {
  const sorted = sortBitacoraSegments(segments);
  const fieldWithOt = sorted.filter((s) => s.activityCode === '1100' && (s.wtg || s.ot));
  const firstField = fieldWithOt[0] || null;
  const lastField = fieldWithOt[fieldWithOt.length - 1] || null;
  return sorted.map((seg, idx) => {
    if (seg.activityCode === '1000' && !seg.ot && firstField) {
      return { ...seg, wtg: seg.wtg || firstField.wtg, ot: firstField.ot };
    }
    if (seg.activityCode === '1010') {
      const nextField = sorted.slice(idx + 1).find((s) => s.activityCode === '1100' && (s.wtg || s.ot));
      const target = nextField || lastField || firstField;
      if (target && (!seg.ot || !seg.wtg)) {
        return { ...seg, wtg: seg.wtg || target.wtg, ot: seg.ot || target.ot };
      }
    }
    if (seg.activityCode === '1900' && lastField && (!seg.ot || !seg.wtg)) {
      return { ...seg, wtg: seg.wtg || lastField.wtg, ot: seg.ot || lastField.ot };
    }
    return seg;
  });
}

export function computeBitacoraDayTotals(segments = []) {
  const sorted = sortBitacoraSegments(segments);
  const absenceSeg = sorted.find((s) => s.activityCode.startsWith('3')) || null;
  let effectiveMinutes = 0;
  let normalMinutes = 0;
  let overtime50Minutes = 0;
  let overtime100Minutes = 0;
  let standbyMinutes = 0;
  let deviationMinutes = 0;
  let lunchMinutes = 0;
  const isBodegaNoHeLocked = sorted.some((s) => !!s.templateLockedNoHe);

  for (const seg of sorted) {
    const mins = segmentDurationMinutes(seg);
    if (seg.activityCode === '4100') {
      lunchMinutes += mins;
    } else if (!seg.activityCode.startsWith('3')) {
      effectiveMinutes += mins;
      if (seg.deviationCode === '0020' || seg.deviationCode === '0030') {
        deviationMinutes += mins;
      }
      if (seg.hourType === 'HE50') overtime50Minutes += mins;
      else if (seg.hourType === 'HE100') overtime100Minutes += mins;
      else if (seg.hourType === 'StandBy') standbyMinutes += mins;
      else normalMinutes += mins;
    }
  }

  return {
    effectiveMinutes,
    normalMinutes,
    overtime50Minutes,
    overtime100Minutes,
    standbyMinutes,
    deviationMinutes,
    lunchMinutes,
    isOverStandard8h: effectiveMinutes > 8 * 60 || overtime50Minutes > 0 || overtime100Minutes > 0,
    deviationWarning1h45: deviationMinutes >= 105,
    deviationReached2hCap: deviationMinutes >= 120,
    isFullDayAbsence: !!absenceSeg,
    absenceCode: absenceSeg ? absenceSeg.activityCode : '',
    isBodegaNoHeLocked,
  };
}

export function nextContextualActionsFor(segments = []) {
  const sorted = sortBitacoraSegments(segments);
  if (sorted.some((s) => s.activityCode.startsWith('3'))) return [];
  const active = [...sorted].reverse().find((s) => s.isActive) || sorted[sorted.length - 1] || null;
  if (!active) {
    return [
      { id: 'start_1000', code: '1000', title: 'Movilización', subtitle: '1000 · Charla / AST', color: '#f97316' },
      { id: 'start_1010', code: '1010', title: 'Ir a WTG', subtitle: '1010 · Traslado', color: '#3b82f6' },
      { id: 'start_1100', code: '1100', title: 'Tiempo Turbina', subtitle: '1100 · Terreno OT', color: '#16a34a' },
      { id: 'start_2020', code: '2020', title: 'Bodega / Interna', subtitle: '2020 · Costo CORE-TEC', color: '#7c3aed' },
    ];
  }
  if ((active.deviationCode === '0020' || active.deviationCode === '0030') && active.isActive) {
    return [
      { id: 'resume_1100', code: '1100', title: 'Retomar Turbina', subtitle: '1100 · Trabajo efectivo', color: '#16a34a', isReturnToWorkFromDeviation: true },
      { id: 'reassign_2020', code: '2020', title: 'Reasignar Bodega', subtitle: '2020 · Si > 2h', color: '#7c3aed' },
      { id: 'to_4200', code: '4200', title: 'Stand by', subtitle: '4200 · Exige respaldo', color: '#dc2626' },
      { id: 'finish_day', code: '1900', title: 'Fin Jornada', subtitle: '1010 + 1900 Desmov.', color: '#ea580c', closesDay: true, includesReturnTransfer: true },
    ];
  }
  switch (active.activityCode) {
    case '1000':
      return [
        { id: 'go_wtg_1010', code: '1010', title: 'Salir a WTG', subtitle: 'Inicia 1010 Traslado', color: '#3b82f6' },
        { id: 'enter_1100', code: '1100', title: 'Entrar a Turbina', subtitle: '1100 · Tiempo WTG', color: '#16a34a' },
        { id: 'to_4200', code: '4200', title: 'Stand by', subtitle: '4200 · Con respaldo', color: '#dc2626' },
        { id: 'finish_1900', code: '1900', title: 'Fin Jornada', subtitle: '1900 · Desmovilización', color: '#ea580c', closesDay: true },
      ];
    case '1010':
      return [
        { id: 'enter_1100', code: '1100', title: 'Entrar a Turbina', subtitle: '1100 · Trabajo WTG', color: '#16a34a' },
        { id: 'to_4100', code: '4100', title: 'Almuerzo', subtitle: '4100 (0,00 h)', color: '#64748b' },
        { id: 'to_4200', code: '4200', title: 'Stand by', subtitle: '4200 · Con respaldo', color: '#dc2626' },
        { id: 'finish_1900', code: '1900', title: 'Fin Jornada', subtitle: '1900 · Desmovilización', color: '#ea580c', closesDay: true },
      ];
    case '1100':
      return [
        { id: 'change_wtg_1010', code: '1010', title: '⇄ Cambiar WTG', subtitle: 'Inicia 1010 Traslado', color: '#3b82f6' },
        { id: 'dev_0030', code: '1100', deviationCode: '0030', title: '⚠ Desviación', subtitle: '0020 / 0030 (≤2h)', color: '#f59e0b' },
        { id: 'to_4100', code: '4100', title: 'Almuerzo', subtitle: '4100 (0,00 h)', color: '#64748b' },
        { id: 'finish_day', code: '1900', title: 'Fin Jornada', subtitle: '1010 + 1900 Desmov.', color: '#ea580c', closesDay: true, includesReturnTransfer: true },
      ];
    case '4100':
      return [
        { id: 'back_1100', code: '1100', title: 'Volver a Turbina', subtitle: '1100 · Continuar WTG', color: '#16a34a' },
        { id: 'to_1200', code: '1200', title: 'Informes', subtitle: '1200 · Reporte técnico', color: '#06b6d4' },
        { id: 'to_2020', code: '2020', title: 'Bodega / Taller', subtitle: '2020 · Tarea interna', color: '#7c3aed' },
        { id: 'finish_day', code: '1900', title: 'Fin Jornada', subtitle: '1010 + 1900 Desmov.', color: '#ea580c', closesDay: true },
      ];
    case '1200':
    case '4200':
      return [
        { id: 'back_1100', code: '1100', title: 'Tiempo Turbina', subtitle: '1100 · Terreno OT', color: '#16a34a' },
        { id: 'to_1010', code: '1010', title: 'Traslado WTG', subtitle: '1010 · Cambio / regreso', color: '#3b82f6' },
        { id: 'to_4100', code: '4100', title: 'Almuerzo', subtitle: '4100 (0,00 h)', color: '#64748b' },
        { id: 'finish_1900', code: '1900', title: 'Fin Jornada', subtitle: '1900 · Desmovilización', color: '#ea580c', closesDay: true },
      ];
    default:
      return [
        { id: 'to_4100', code: '4100', title: 'Almuerzo', subtitle: '4100 (0,00 h)', color: '#64748b' },
        { id: 'to_1200', code: '1200', title: 'Informes', subtitle: '1200 · Informes técnicos', color: '#06b6d4' },
        { id: 'to_1100', code: '1100', title: 'Tiempo Turbina', subtitle: '1100 · Terreno OT', color: '#16a34a' },
        { id: 'finish_1900', code: '1900', title: 'Cerrar Jornada', subtitle: 'Cerrar tramo actual', color: '#ea580c', closesDay: true },
      ];
  }
}

export function buildBitacoraTemplateSegments({
  templateId,
  projectId = '',
  projectName = '',
  wtg1 = 'WTG 01',
  ot1 = 'OT-001',
  wtg2 = '',
  ot2 = '',
  repairDescription = 'Reparación en turbina',
}) {
  const cleanWtg1 = String(wtg1 || '').trim() || 'WTG 01';
  const cleanOt1 = String(ot1 || '').trim() || 'OT-001';
  const cleanWtg2 = String(wtg2 || '').trim() || cleanWtg1;
  const cleanOt2 = String(ot2 || '').trim() || cleanOt1;
  const desc = String(repairDescription || '').trim() || 'Reparación en turbina';

  if (templateId === 'TWO_WTG_CHANGE') {
    return [
      normalizeBitacoraSegment({ id: 'tpl2_1000', activityCode: '1000', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '08:00', endTime: '08:30', description: 'Charla, AST y preparación' }),
      normalizeBitacoraSegment({ id: 'tpl2_1010_1', activityCode: '1010', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '08:30', endTime: '09:00', description: `Traslado a ${cleanWtg1}` }),
      normalizeBitacoraSegment({ id: 'tpl2_1100_1', activityCode: '1100', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '09:00', endTime: '12:00', description: desc }),
      normalizeBitacoraSegment({ id: 'tpl2_1010_2', activityCode: '1010', projectId, projectName, costCenter: projectName, wtg: cleanWtg2, ot: cleanOt2, startTime: '12:00', endTime: '12:30', description: `Traslado a ${cleanWtg2}` }),
      normalizeBitacoraSegment({ id: 'tpl2_4100', activityCode: '4100', hourType: 'Almuerzo', projectId, projectName, costCenter: projectName, wtg: cleanWtg2, ot: cleanOt2, startTime: '12:30', endTime: '13:30', description: 'Almuerzo' }),
      normalizeBitacoraSegment({ id: 'tpl2_1100_2', activityCode: '1100', projectId, projectName, costCenter: projectName, wtg: cleanWtg2, ot: cleanOt2, startTime: '13:30', endTime: '16:00', description: desc }),
      normalizeBitacoraSegment({ id: 'tpl2_1010_3', activityCode: '1010', projectId, projectName, costCenter: projectName, wtg: cleanWtg2, ot: cleanOt2, startTime: '16:00', endTime: '16:30', description: `Regreso desde ${cleanWtg2}` }),
      normalizeBitacoraSegment({ id: 'tpl2_1900', activityCode: '1900', projectId, projectName, costCenter: projectName, wtg: cleanWtg2, ot: cleanOt2, startTime: '16:30', endTime: '17:00', description: 'Desmovilización y registro' }),
    ];
  }

  if (templateId === 'BODEGA_BAD_WEATHER') {
    const cc = projectName || 'Bodega Central';
    return [
      normalizeBitacoraSegment({ id: 'tpl3_2020_am', activityCode: '2020', projectId, projectName, costCenter: cc, startTime: '08:00', endTime: '12:00', description: 'Trabajo en bodega / taller por mal tiempo', templateLockedNoHe: true }),
      normalizeBitacoraSegment({ id: 'tpl3_4100', activityCode: '4100', hourType: 'Almuerzo', projectId, projectName, costCenter: cc, startTime: '12:00', endTime: '13:00', description: 'Almuerzo', templateLockedNoHe: true }),
      normalizeBitacoraSegment({ id: 'tpl3_2020_pm', activityCode: '2020', projectId, projectName, costCenter: cc, startTime: '13:00', endTime: '17:00', description: 'Preparación de kits y herramientas en bodega', templateLockedNoHe: true }),
    ];
  }

  return [
    normalizeBitacoraSegment({ id: 'tpl_1000', activityCode: '1000', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '08:00', endTime: '08:30', description: 'Charla, AST y preparación' }),
    normalizeBitacoraSegment({ id: 'tpl_1010_a', activityCode: '1010', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '08:30', endTime: '09:00', description: `Traslado a ${cleanWtg1}` }),
    normalizeBitacoraSegment({ id: 'tpl_1100_am', activityCode: '1100', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '09:00', endTime: '13:00', description: desc }),
    normalizeBitacoraSegment({ id: 'tpl_4100', activityCode: '4100', hourType: 'Almuerzo', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '13:00', endTime: '14:00', description: 'Almuerzo' }),
    normalizeBitacoraSegment({ id: 'tpl_1100_pm', activityCode: '1100', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '14:00', endTime: '16:00', description: desc }),
    normalizeBitacoraSegment({ id: 'tpl_1010_b', activityCode: '1010', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '16:00', endTime: '16:30', description: 'Regreso a bodega' }),
    normalizeBitacoraSegment({ id: 'tpl_1900', activityCode: '1900', projectId, projectName, costCenter: projectName, wtg: cleanWtg1, ot: cleanOt1, startTime: '16:30', endTime: '17:00', description: 'Orden y registro de horas' }),
  ];
}

export function computeClassicAttendanceSyncSummary(segments = [], fallbackProjectId = '') {
  const sorted = sortBitacoraSegments(segments);
  const absence = sorted.find((s) => s.activityCode.startsWith('3'));
  if (absence) {
    const spec = findBitacoraCode(absence.activityCode);
    return {
      entryTime: '',
      lunchTime: '',
      exitTime: '',
      workType: 'CASA',
      modality: 'NORMAL',
      projectId: absence.projectId || fallbackProjectId,
      isOpenShift: false,
      absenceNote: `${absence.activityCode} ${spec.label}`.slice(0, 150),
    };
  }

  const nonAbsence = sorted.filter((s) => !s.activityCode.startsWith('3') && !!normalizeTimeHhMm(s.startTime));
  if (nonAbsence.length === 0) {
    return {
      entryTime: '',
      lunchTime: '',
      exitTime: '',
      workType: 'PROYECTO',
      modality: 'NORMAL',
      projectId: fallbackProjectId,
      isOpenShift: false,
      absenceNote: '',
    };
  }

  const entryTime = nonAbsence[0]?.startTime || '';
  const lunchSeg = nonAbsence.find((s) => s.activityCode === '4100');
  const lunchTime = lunchSeg?.startTime || '';
  const hasActiveOpen = nonAbsence.some((s) => s.isActive || !normalizeTimeHhMm(s.endTime));
  let exitTime = '';
  if (!hasActiveOpen) {
    let maxEndMin = -1;
    for (const s of nonAbsence) {
      const m = parseTimeToMinutes(s.endTime);
      if (m != null && m > maxEndMin) {
        maxEndMin = m;
        exitTime = s.endTime;
      }
    }
  }

  const hasField1xxx = nonAbsence.some((s) => s.activityCode.startsWith('1'));
  const hasStandby = nonAbsence.some((s) => s.activityCode === '4200');
  const internalSeg = nonAbsence.find((s) => s.activityCode.startsWith('2')) || null;

  let workType = 'PROYECTO';
  if (!hasField1xxx && !hasStandby && internalSeg) {
    if (internalSeg.activityCode === '2020') workType = 'BODEGA';
    else if (internalSeg.activityCode === '2050') workType = 'VIAJE';
    else if (internalSeg.activityCode === '2040') workType = 'CURSO';
    else workType = 'OFICINA';
  }

  const modality = clampModalityForWorkType(
    workType,
    workType === 'PROYECTO' && !hasField1xxx && hasStandby ? 'STANDBY' : 'NORMAL',
  );

  const primaryProjectId =
    nonAbsence.find((s) => s.activityCode === '1100' && s.projectId)?.projectId ||
    nonAbsence.find((s) => s.projectId)?.projectId ||
    fallbackProjectId;

  return {
    entryTime: normalizeTimeHhMm(entryTime),
    lunchTime: normalizeTimeHhMm(lunchTime),
    exitTime: normalizeTimeHhMm(exitTime),
    workType,
    modality,
    projectId: primaryProjectId,
    isOpenShift: hasActiveOpen,
    absenceNote: '',
  };
}

export function normalizeDailyBitacora(id, raw = {}) {
  const entries = Array.isArray(raw.entries)
    ? sortBitacoraSegments(raw.entries)
    : [];
  return {
    id: String(id || raw.id || ''),
    ownerId: String(raw.ownerId || ''),
    sourceProjectId: String(raw.sourceProjectId || ''),
    userId: String(raw.userId || ''),
    userEmail: normalizeEmail(raw.userEmail || ''),
    userName: String(raw.userName || '').trim(),
    userCode: normalizeUserCode(raw.userCode || ''),
    dateKey: String(raw.dateKey || ''),
    displayDate: String(raw.displayDate || raw.dateKey || ''),
    monthKey: String(raw.monthKey || ''),
    primaryProjectId: String(raw.primaryProjectId || ''),
    primaryProjectName: String(raw.primaryProjectName || ''),
    primaryCostCenter: String(raw.primaryCostCenter || ''),
    entryTime: normalizeTimeHhMm(raw.entryTime || ''),
    lunchTime: normalizeTimeHhMm(raw.lunchTime || ''),
    exitTime: normalizeTimeHhMm(raw.exitTime || ''),
    totalEffectiveMinutes: Number(raw.totalEffectiveMinutes || 0),
    deviationMinutes: Number(raw.deviationMinutes || 0),
    standbyMinutes: Number(raw.standbyMinutes || 0),
    overtime50Minutes: Number(raw.overtime50Minutes || 0),
    overtime100Minutes: Number(raw.overtime100Minutes || 0),
    isFullDayAbsence: !!raw.isFullDayAbsence,
    absenceCode: String(raw.absenceCode || ''),
    syncedWorkType: String(raw.syncedWorkType || 'PROYECTO'),
    syncedModality: String(raw.syncedModality || 'NORMAL'),
    markedByEmail: normalizeEmail(raw.markedByEmail || ''),
    markedByName: String(raw.markedByName || ''),
    approvedByEmail: normalizeEmail(raw.approvedByEmail || ''),
    approvedByName: String(raw.approvedByName || ''),
    updatedAtMillis: Number(raw.updatedAtMillis || 0),
    entries,
  };
}
