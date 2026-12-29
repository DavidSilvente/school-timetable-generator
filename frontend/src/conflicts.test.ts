import { describe, expect, it } from 'vitest';
import type { HardConstraint, Violation } from './api';
import { describeViolation } from './conflicts';
import { document } from './fixtures';

const violation = (constraint: HardConstraint, extra: Partial<Violation> = {}): Violation => ({
  constraint, sessions: [{ lessonId: 'L1', index: 0 }], resourceIds: [], slot: null, ...extra,
});

describe('describeViolation', () => {
  it.each<[HardConstraint, string]>([
    ['TEACHER_CLASH', 'Profesor con dos sesiones a la vez'],
    ['STUDENT_CLASH', 'Alumnado con dos sesiones a la vez'],
    ['ROOM_CLASH', 'Aula ocupada por dos sesiones a la vez'],
    ['SESSION_ASSIGNMENT', 'Sesión sin asignar o asignada más de una vez'],
    ['TEACHER_UNAVAILABLE', 'Profesor no disponible'],
    ['ROOM_CAPACITY', 'Capacidad del aula insuficiente'],
    ['ROOM_TYPE', 'Tipo de aula incorrecto'],
    ['PIN', 'Bloqueo incumplido'],
    ['BLOCK_SIMULTANEITY', 'Desdoble u optativa no simultáneos'],
    ['SESSION_FIT', 'La sesión no cabe: sobrepasa el día o cruza un recreo'],
  ])('renders %s in Spanish', (constraint, title) => {
    expect(describeViolation(document, violation(constraint))).toBe(`${title}: Matemáticas (1º ESO A)`);
  });

  it('names the resource, the Slot and every Session', () => {
    const clash = violation('TEACHER_CLASH', {
      sessions: [{ lessonId: 'L1', index: 0 }, { lessonId: 'L2', index: 0 }],
      resourceIds: ['T1'],
      slot: { day: 0, period: 1 },
    });
    expect(describeViolation(document, clash)).toBe(
      'Profesor con dos sesiones a la vez (Ana, Lunes 2ª): Matemáticas (1º ESO A), Francés (1º A Francés)',
    );
  });

  it('says where a pinned Session has to be', () => {
    expect(describeViolation(document, violation('PIN', { slot: { day: 1, period: 0 } }))).toBe(
      'Bloqueo incumplido (debe estar en Martes 1ª): Matemáticas (1º ESO A)',
    );
  });

  it('names Student sets and Rooms, and leaves Block ids out', () => {
    expect(describeViolation(document, violation('STUDENT_CLASH', { resourceIds: ['1A'] }))).toContain('(1º ESO A):');
    expect(describeViolation(document, violation('ROOM_CLASH', { resourceIds: ['LAB1'] }))).toContain('(Laboratorio 1):');
    expect(describeViolation(document, violation('BLOCK_SIMULTANEITY', { resourceIds: ['B1'] }))).not.toContain('B1');
  });
});
