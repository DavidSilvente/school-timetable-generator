import type { HardConstraint, ProblemDocument, SessionRef, SlotRef, SoftConstraint, Violation } from './api';
import { nameOf } from './timetable';

export const softLabels: Record<SoftConstraint, string> = {
  GAPS: 'Huecos',
  SPREAD: 'Sesiones de una materia en el mismo día',
  UNDESIRED_SLOTS: 'Franjas no deseadas',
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

function sessionName(document: ProblemDocument, session: SessionRef): string {
  const lesson = document.lessons.find((l) => l.id === session.lessonId);
  if (!lesson) return session.lessonId;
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
  const sessions = violation.sessions.map((s) => sessionName(document, s)).join(', ');
  return `${hardLabels[violation.constraint]}${suffix}: ${sessions}`;
}
