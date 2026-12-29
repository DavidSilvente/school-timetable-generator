import { describe, expect, it } from 'vitest';
import type { Check, ConflictGroup, Finding, HardConstraint, Violation } from './api';
import { describeConflictGroup, describeFinding, describeViolation } from './conflicts';
import { document, finding } from './fixtures';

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

const session = (lessonId: string, index = 0) => ({ lessonId, index });
const monday2 = { day: 0, period: 1 };
const maths = 'Matemáticas (1º ESO A)';
const french = 'Francés (1º A Francés)';

describe('describeFinding', () => {
  it.each<[Check, Partial<Finding>, string]>([
    ['TEACHER_OVERLOAD', { teacherIds: ['T1'], required: 32, available: 30 },
      'Ana tiene 32 horas de clase y solo 30 franjas disponibles.'],
    ['CLASS_GROUP_OVERLOAD', { studentSetIds: ['1A'], required: 9, available: 8 },
      '1º ESO A tiene 9 horas de clase y la semana solo 8 franjas.'],
    ['CLASS_GROUP_OVERLOAD', { studentSetIds: ['1A', '1A-fr'], required: 9, available: 8 },
      '1º ESO A (con el subgrupo 1º A Francés) tiene 9 horas de clase y la semana solo 8 franjas.'],
    ['TEACHER_DOUBLES', { teacherIds: ['T1'], required: 3, available: 1 },
      'Ana tiene 3 clases dobles y solo 1 hueco de dos horas seguidas disponible.'],
    ['CLASS_GROUP_DOUBLES', { studentSetIds: ['1A', '1A-fr', '1A-de'], required: 5, available: 4 },
      '1º ESO A (con los subgrupos 1º A Francés y 1º A Alemán) tiene 5 clases dobles y la semana solo 4 huecos de dos horas seguidas.'],
    ['ROOM_TYPE_MISSING', { lessonIds: ['L4'], roomType: 'gym' },
      'Biología (1º ESO B) necesita un aula de tipo «gym» y no hay ninguna.'],
    ['ROOM_CAPACITY_MISSING', { lessonIds: ['L4'], roomType: 'lab', required: 24, available: 20 },
      'Biología (1º ESO B) necesita un aula de tipo «lab» para 24 alumnos y la mayor tiene capacidad para 20.'],
    ['ROOM_TYPE_OVERLOAD', { roomType: 'lab', lessonIds: ['L4', 'L1'], required: 10, available: 8 },
      `Las aulas de tipo «lab» solo ofrecen 8 franjas y las clases que las requieren suman 10 horas: Biología (1º ESO B) y ${maths}.`],
    ['SESSION_WITHOUT_START', { sessions: [session('L1', 1)], lessonIds: ['L1'] },
      `${maths}, sesión 2 (2 horas seguidas): no hay ningún momento en el que quepa y Ana esté disponible.`],
    ['BLOCK_WITHOUT_COMMON_START', { blockIds: ['B1'], lessonIds: ['L2', 'L3'] },
      `El bloque B1 (${french} y Alemán (1º A Alemán)) no tiene ningún momento común en el que quepan sus sesiones y todo su profesorado esté disponible.`],
    ['PIN_UNAVAILABLE', { sessions: [session('L1')], teacherIds: ['T1'], slot: monday2 },
      `El pin de ${maths}, sesión 1, ocupa Lunes 2ª, cuando Ana no está disponible.`],
    ['PIN_DOES_NOT_FIT', { sessions: [session('L1', 1)], slot: monday2 },
      `El pin de ${maths}, sesión 2 (Lunes 2ª), no cabe: sobrepasa el día o cruza un recreo.`],
    ['PIN_ROOM_INVALID', { sessions: [session('L1')], roomIds: ['LAB1'], slot: monday2 },
      `El pin de ${maths}, sesión 1 (Lunes 2ª), fija el aula Laboratorio 1, pero la materia no requiere aula.`],
    ['PIN_CLASH', { sessions: [session('L1'), session('L2')], teacherIds: ['T1'], slot: monday2 },
      `Los pines de ${maths}, sesión 1, y de ${french}, sesión 1, coinciden en Lunes 2ª: comparten a Ana.`],
    ['PIN_CLASH', { sessions: [session('L1'), session('L2')], studentSetIds: ['1A', '1A-fr'], slot: monday2 },
      `Los pines de ${maths}, sesión 1, y de ${french}, sesión 1, coinciden en Lunes 2ª: comparten alumnado de 1º ESO A.`],
    ['PIN_CLASH', { sessions: [session('L4'), session('L1')], roomIds: ['LAB1'], slot: monday2 },
      `Los pines de Biología (1º ESO B), sesión 1, y de ${maths}, sesión 1, coinciden en Lunes 2ª: comparten el aula Laboratorio 1.`],
  ])('renders %s in Spanish', (check, extra, line) => {
    expect(describeFinding(document, finding(check, extra))).toBe(line);
  });

  it('says why a pinned Room is wrong', () => {
    const invalid = finding('PIN_ROOM_INVALID', { sessions: [session('L4')], roomIds: ['LAB1'], slot: monday2 });
    const withRoom = (type: string) => ({ ...document, rooms: [{ id: 'LAB1', name: 'Laboratorio 1', capacity: 10, type }] });
    const start = 'El pin de Biología (1º ESO B), sesión 1 (Lunes 2ª), fija el aula Laboratorio 1, ';
    expect(describeFinding(withRoom('gym'), invalid)).toBe(`${start}que no es del tipo «lab».`);
    expect(describeFinding(withRoom('lab'), invalid)).toBe(`${start}que no tiene capacidad suficiente.`);
  });

  it('falls back to the ids it does not know', () => {
    expect(describeFinding(document, finding('TEACHER_OVERLOAD', { teacherIds: ['T9'], required: 2, available: 1 }))).toBe(
      'T9 tiene 2 horas de clase y solo 1 franja disponible.',
    );
    expect(describeFinding(document, finding('ROOM_TYPE_MISSING', { lessonIds: ['L9'], roomType: 'gym' }))).toBe(
      'L9 necesita un aula de tipo «gym» y no hay ninguna.',
    );
  });
});

describe('describeConflictGroup', () => {
  it.each<[ConflictGroup['kind'], string, number | null, string]>([
    ['TEACHER_AVAILABILITY', 'T1', null, 'La disponibilidad de Ana'],
    ['LESSON_LOAD', 'L1', null, `Las 2 sesiones de ${maths}`],
    ['LESSON_LOAD', 'L2', null, `La sesión de ${french}`],
    ['LESSON_LOAD', 'L9', null, 'Las sesiones de L9'],
    ['ROOM_REQUIREMENT', 'L4', null, 'El aula requerida por Biología (1º ESO B)'],
    ['PIN', 'L1', 0, `El pin de ${maths}, sesión 1`],
    ['BLOCK', 'B1', null, `Que el bloque B1 (${french} y Alemán (1º A Alemán)) vaya a la misma hora`],
    ['TEACHER_CLASHES', 'T1', null, 'Que Ana no tenga dos clases a la vez'],
    ['CLASS_GROUP_CLASHES', '1A', null, 'Que 1º ESO A no tenga dos clases a la vez'],
    ['ROOM_CLASHES', 'LAB1', null, 'Que el aula Laboratorio 1 no tenga dos clases a la vez'],
  ])('renders %s of %s in Spanish', (kind, entityId, sessionIndex, line) => {
    expect(describeConflictGroup(document, { kind, entityId, sessionIndex })).toBe(line);
  });
});
