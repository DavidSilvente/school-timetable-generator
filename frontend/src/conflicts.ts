import type {
  ConflictGroup,
  Finding,
  HardConstraint,
  ProblemDocument,
  SessionRef,
  SlotRef,
  SoftConstraint,
  Violation,
} from './api';
import { nameOf } from './timetable';

export const softLabels: Record<SoftConstraint, string> = {
  GAPS: 'Huecos',
  SPREAD: 'Sesiones repetidas en el día',
  UNDESIRED_SLOTS: 'Periodos no deseados',
  CHANGES: 'Cambios respecto al horario de referencia',
};

const hardLabels: Record<HardConstraint, string> = {
  TEACHER_CLASH: 'Profesor con dos sesiones a la vez',
  STUDENT_CLASH: 'Alumnado con dos sesiones a la vez',
  ROOM_CLASH: 'Aula ocupada por dos sesiones a la vez',
  SESSION_ASSIGNMENT: 'Sesión sin asignar o asignada más de una vez',
  TEACHER_UNAVAILABLE: 'Profesor no disponible',
  ROOM_CAPACITY: 'Capacidad del aula insuficiente',
  ROOM_TYPE: 'Tipo de aula incorrecto',
  PIN: 'Bloqueo incumplido',
  BLOCK_SIMULTANEITY: 'Desdoble u optativa no simultáneos',
  SESSION_FIT: 'La sesión no cabe: sobrepasa el día o cruza un recreo',
};

export const slotName = (document: ProblemDocument, slot: SlotRef) =>
  `${document.grid.days[slot.day] ?? ''} ${document.grid.periods[slot.period]?.label ?? ''}`;

export function lessonName(document: ProblemDocument, lessonId: string): string {
  const lesson = document.lessons.find((l) => l.id === lessonId);
  if (!lesson) return lessonId;
  const sets = lesson.studentSetIds.map((id) => nameOf(document.studentSets, id));
  return `${nameOf(document.subjects, lesson.subjectId)} (${sets.join(', ')})`;
}

// What `resourceIds` holds depends on the constraint; a Block id means nothing to the user.
function resources(document: ProblemDocument, { constraint, resourceIds }: Violation): string[] {
  const items = {
    TEACHER_CLASH: document.teachers,
    TEACHER_UNAVAILABLE: document.teachers,
    STUDENT_CLASH: document.studentSets,
    ROOM_CLASH: document.rooms,
    ROOM_CAPACITY: document.rooms,
    ROOM_TYPE: document.rooms,
    PIN: document.rooms,
    SESSION_ASSIGNMENT: null,
    BLOCK_SIMULTANEITY: null,
    SESSION_FIT: null,
  }[constraint];
  return items ? resourceIds.map((id) => nameOf(items, id)) : [];
}

export function describeViolation(document: ProblemDocument, violation: Violation): string {
  const context = resources(document, violation);
  if (violation.slot) {
    const slot = slotName(document, violation.slot);
    // For a Pin the Slot is the required one, not the current one.
    context.push(violation.constraint === 'PIN' ? `debe estar en ${slot}` : slot);
  }
  const suffix = context.length > 0 ? ` (${context.join(', ')})` : '';
  const sessions = violation.sessions.map((s) => lessonName(document, s.lessonId)).join(', ');
  return `${hardLabels[violation.constraint]}${suffix}: ${sessions}`;
}

const list = new Intl.ListFormat('es-ES');

const count = (n: number | null, one: string, many: string) => `${n ?? '?'} ${n === 1 ? one : many}`;

export const pinName = (document: ProblemDocument, session: SessionRef) =>
  `${lessonName(document, session.lessonId)}, sesión ${session.index + 1}`;

// A cohort is a Class group and the Subgroups its students attend.
function cohortName(document: ProblemDocument, studentSetIds: string[]): string {
  const isSubgroup = (id: string) => Boolean(document.studentSets.find((s) => s.id === id)?.parentId);
  const names = (ids: string[]) => list.format(ids.map((id) => nameOf(document.studentSets, id)));
  const groups = studentSetIds.filter((id) => !isSubgroup(id));
  const subgroups = studentSetIds.filter(isSubgroup);
  if (groups.length === 0 || subgroups.length === 0) return names(studentSetIds);
  const label = subgroups.length === 1 ? 'con el subgrupo' : 'con los subgrupos';
  return `${names(groups)} (${label} ${names(subgroups)})`;
}

function blockName(document: ProblemDocument, blockId: string, lessonIds: string[] = []): string {
  const ids = lessonIds.length > 0 ? lessonIds : (document.blocks?.find((b) => b.id === blockId)?.lessonIds ?? []);
  if (ids.length === 0) return `el bloque ${blockId}`;
  return `el bloque ${blockId} (${list.format(ids.map((id) => lessonName(document, id)))})`;
}

function invalidRoomReason(document: ProblemDocument, session: SessionRef, roomId: string): string {
  const required = document.lessons.find((l) => l.id === session.lessonId)?.roomType;
  if (!required) return 'pero la materia no requiere aula';
  const room = document.rooms.find((r) => r.id === roomId);
  return room && room.type !== required ? `que no es del tipo «${required}»` : 'que no tiene capacidad suficiente';
}

export function describeFinding(document: ProblemDocument, finding: Finding): string {
  const { check, sessions, required, available, roomType } = finding;
  const teachers = (ids: string[]) => list.format(ids.map((id) => nameOf(document.teachers, id)));
  const rooms = list.format(finding.roomIds.map((id) => nameOf(document.rooms, id)));
  const lessons = list.format(finding.lessonIds.map((id) => lessonName(document, id)));
  const slot = finding.slot ? slotName(document, finding.slot) : '';
  const at = slot && ` (${slot})`;
  const type = `«${roomType ?? '?'}»`;
  const needs = finding.lessonIds.length > 1 ? 'necesitan' : 'necesita';

  switch (check) {
    case 'TEACHER_OVERLOAD':
      return `${teachers(finding.teacherIds)} tiene ${count(required, 'hora', 'horas')} de clase y solo ${count(available, 'franja disponible', 'franjas disponibles')}.`;
    case 'CLASS_GROUP_OVERLOAD':
      return `${cohortName(document, finding.studentSetIds)} tiene ${count(required, 'hora', 'horas')} de clase y la semana solo ${count(available, 'franja', 'franjas')}.`;
    case 'TEACHER_DOUBLES':
      return `${teachers(finding.teacherIds)} tiene ${count(required, 'clase doble', 'clases dobles')} y solo ${count(available, 'hueco de dos horas seguidas disponible', 'huecos de dos horas seguidas disponibles')}.`;
    case 'CLASS_GROUP_DOUBLES':
      return `${cohortName(document, finding.studentSetIds)} tiene ${count(required, 'clase doble', 'clases dobles')} y la semana solo ${count(available, 'hueco de dos horas seguidas', 'huecos de dos horas seguidas')}.`;
    case 'ROOM_TYPE_MISSING':
      return `${lessons} ${needs} un aula de tipo ${type} y no hay ninguna.`;
    case 'ROOM_CAPACITY_MISSING':
      return `${lessons} ${needs} un aula de tipo ${type} para ${count(required, 'alumno', 'alumnos')} y la mayor tiene capacidad para ${available ?? '?'}.`;
    case 'ROOM_TYPE_OVERLOAD':
      return `Las aulas de tipo ${type} solo ofrecen ${count(available, 'franja', 'franjas')} y las clases que las requieren suman ${count(required, 'hora', 'horas')}${lessons && `: ${lessons}`}.`;
    case 'SESSION_WITHOUT_START':
      return sessions
        .map((session) => {
          const lesson = document.lessons.find((l) => l.id === session.lessonId);
          const length = lesson?.sessionLengths[session.index];
          const duration = length === undefined ? '' : length === 1 ? ' (1 hora)' : ` (${length} horas seguidas)`;
          const ids = lesson?.teacherIds ?? finding.teacherIds;
          const who =
            ids.length > 1 ? `todo su profesorado (${teachers(ids)}) esté disponible` : `${teachers(ids)} esté disponible`;
          return `${pinName(document, session)}${duration}: no hay ningún momento en el que quepa y ${who}.`;
        })
        .join(' ');
    case 'BLOCK_WITHOUT_COMMON_START': {
      const blocks = list.format(finding.blockIds.map((id) => blockName(document, id, finding.lessonIds)));
      return `${blocks.charAt(0).toUpperCase()}${blocks.slice(1)} no tiene ningún momento común en el que quepan sus sesiones y todo su profesorado esté disponible.`;
    }
    case 'PIN_UNAVAILABLE':
      return `El pin de ${sessions.map((s) => pinName(document, s)).join(', ')}, ocupa ${slot}, cuando ${teachers(finding.teacherIds)} no está disponible.`;
    case 'PIN_DOES_NOT_FIT':
      return `El pin de ${sessions.map((s) => pinName(document, s)).join(', ')}${at}, no cabe: sobrepasa el día o cruza un recreo.`;
    case 'PIN_ROOM_INVALID':
      return sessions
        .map(
          (s) =>
            `El pin de ${pinName(document, s)}${at}, fija el aula ${rooms}, ${invalidRoomReason(document, s, finding.roomIds[0] ?? '')}.`,
        )
        .join(' ');
    case 'PIN_CLASH': {
      const pins = list.format(sessions.map((s) => `de ${pinName(document, s)},`));
      const groups = finding.studentSetIds.filter((id) => !document.studentSets.find((s) => s.id === id)?.parentId);
      const sets = groups.length > 0 ? groups : finding.studentSetIds;
      const shared: string[] = [];
      if (finding.teacherIds.length > 0) shared.push(`a ${teachers(finding.teacherIds)}`);
      if (sets.length > 0) shared.push(`alumnado de ${list.format(sets.map((id) => nameOf(document.studentSets, id)))}`);
      if (rooms) shared.push(`el aula ${rooms}`);
      return `Los pines ${pins} coinciden en ${slot}: comparten ${list.format(shared)}.`;
    }
  }
}

export function describeConflictGroup(document: ProblemDocument, { kind, entityId, sessionIndex }: ConflictGroup): string {
  switch (kind) {
    case 'TEACHER_AVAILABILITY':
      return `La disponibilidad de ${nameOf(document.teachers, entityId)}`;
    case 'LESSON_LOAD': {
      const sessions = document.lessons.find((l) => l.id === entityId)?.sessionLengths.length;
      const subject =
        sessions === 1 ? 'La sesión' : sessions === undefined ? 'Las sesiones' : `Las ${sessions} sesiones`;
      return `${subject} de ${lessonName(document, entityId)}`;
    }
    case 'ROOM_REQUIREMENT':
      return `El aula requerida por ${lessonName(document, entityId)}`;
    case 'PIN':
      return `El pin de ${pinName(document, { lessonId: entityId, index: sessionIndex ?? 0 })}`;
    case 'BLOCK':
      return `Que ${blockName(document, entityId)} vaya a la misma hora`;
    case 'TEACHER_CLASHES':
      return `Que ${nameOf(document.teachers, entityId)} no tenga dos clases a la vez`;
    case 'CLASS_GROUP_CLASHES':
      return `Que ${nameOf(document.studentSets, entityId)} no tenga dos clases a la vez`;
    case 'ROOM_CLASHES':
      return `Que el aula ${nameOf(document.rooms, entityId)} no tenga dos clases a la vez`;
  }
}
