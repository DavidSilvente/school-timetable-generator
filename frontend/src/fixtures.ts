import type { Check, Finding, ProblemDocument, Timetable } from './api';

export const document: ProblemDocument = {
  name: 'IES Ejemplo',
  grid: {
    days: ['Lunes', 'Martes'],
    periods: [
      { label: '1ª', breakAfter: false },
      { label: '2ª', breakAfter: true },
      { label: '3ª', breakAfter: false },
      { label: '4ª', breakAfter: false },
    ],
  },
  teachers: [
    { id: 'T1', name: 'Ana' },
    { id: 'T2', name: 'Luis' },
  ],
  studentSets: [
    { id: '1A', name: '1º ESO A', size: 25 },
    { id: '1A-fr', name: '1º A Francés', size: 12, parentId: '1A', division: 'idioma' },
    { id: '1A-de', name: '1º A Alemán', size: 13, parentId: '1A', division: 'idioma' },
    { id: '1B', name: '1º ESO B', size: 24 },
  ],
  rooms: [{ id: 'LAB1', name: 'Laboratorio 1', capacity: 30, type: 'lab' }],
  subjects: [
    { id: 'MAT', name: 'Matemáticas' },
    { id: 'FR', name: 'Francés' },
    { id: 'DE', name: 'Alemán' },
    { id: 'BIO', name: 'Biología' },
  ],
  lessons: [
    { id: 'L1', subjectId: 'MAT', teacherIds: ['T1'], studentSetIds: ['1A'], sessionLengths: [1, 2] },
    { id: 'L2', subjectId: 'FR', teacherIds: ['T1'], studentSetIds: ['1A-fr'], sessionLengths: [1] },
    { id: 'L3', subjectId: 'DE', teacherIds: ['T2'], studentSetIds: ['1A-de'], sessionLengths: [1] },
    { id: 'L4', subjectId: 'BIO', teacherIds: ['T2'], studentSetIds: ['1B'], sessionLengths: [1], roomType: 'lab' },
  ],
  blocks: [{ id: 'B1', lessonIds: ['L2', 'L3'] }],
};

export const timetable: Timetable = {
  id: 'tt1',
  problemId: 'p1',
  solverStatus: 'OPTIMAL',
  basedOn: null,
  name: null,
  assignments: [
    { lessonId: 'L1', index: 0, day: 0, period: 0, roomId: null },
    { lessonId: 'L1', index: 1, day: 1, period: 2, roomId: null },
    { lessonId: 'L2', index: 0, day: 0, period: 1, roomId: null },
    { lessonId: 'L3', index: 0, day: 0, period: 1, roomId: null },
    { lessonId: 'L4', index: 0, day: 0, period: 0, roomId: 'LAB1' },
  ],
  report: {
    feasible: true,
    violations: [],
    softScore: { total: 3, byConstraint: { GAPS: 2, SPREAD: 1, UNDESIRED_SLOTS: 0, CHANGES: 0 }, penalties: [] },
  },
};

export const finding = (check: Check, extra: Partial<Finding> = {}): Finding => ({
  check, teacherIds: [], studentSetIds: [], roomIds: [], lessonIds: [], blockIds: [], sessions: [],
  roomType: null, required: null, available: null, slot: null, ...extra,
});

export const overload = finding('TEACHER_OVERLOAD', { teacherIds: ['T1'], required: 32, available: 30 });

export const unsolvable = {
  status: 422,
  body: { title: 'El problema no se puede resolver', detail: 'Hay comprobaciones que fallan.', findings: [overload] },
};

export const infeasible = (minimal: boolean) => ({
  status: 'INFEASIBLE',
  timetableId: null,
  conflict: {
    minimal,
    groups: [
      { kind: 'TEACHER_AVAILABILITY', entityId: 'T1', sessionIndex: null },
      { kind: 'LESSON_LOAD', entityId: 'L1', sessionIndex: null },
    ],
  },
});
