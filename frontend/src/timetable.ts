import type { Assignment, Grid, ProblemDocument, SessionRef } from './api';

export type View = 'group' | 'teacher' | 'room';

export interface Card extends SessionRef {
  day: number;
  period: number;
  /** Grid row and row span, counting Break rows; rows start at 0. */
  row: number;
  rowSpan: number;
  /** Column inside the Day, so that simultaneous Sessions sit side by side. */
  lane: number;
  span: number;
  roomId: string | null;
  subject: string;
  teachers: string[];
  room: string | null;
  studentSets: string[];
}

export type Row = { kind: 'period'; period: number; label: string } | { kind: 'break' };

export const sessionKey = (session: SessionRef) => `${session.lessonId}#${session.index}`;

export function entities(document: ProblemDocument, view: View): { id: string; name: string }[] {
  switch (view) {
    case 'group':
      return document.studentSets.filter((set) => !set.parentId);
    case 'teacher':
      return document.teachers;
    case 'room':
      return document.rooms;
  }
}

export function gridRows(grid: Grid): Row[] {
  return grid.periods.flatMap((period, index): Row[] => {
    const row: Row = { kind: 'period', period: index, label: period.label };
    return period.breakAfter ? [row, { kind: 'break' }] : [row];
  });
}

export function nameOf(items: { id: string; name: string }[], id: string): string {
  return items.find((item) => item.id === id)?.name ?? id;
}

export function placeSessions(
  document: ProblemDocument,
  assignments: Assignment[],
  view: View,
  entityId: string,
): { cards: Card[]; lanes: number[] } {
  const rows = gridRows(document.grid);
  const rowOf = (period: number) => rows.findIndex((r) => r.kind === 'period' && r.period === period);
  const group = new Set(
    document.studentSets.filter((s) => s.id === entityId || s.parentId === entityId).map((s) => s.id),
  );

  const cards = assignments.flatMap((assignment): Card[] => {
    const lesson = document.lessons.find((l) => l.id === assignment.lessonId);
    const length = lesson?.sessionLengths[assignment.index];
    if (!lesson || length === undefined) return [];
    const shown = {
      group: lesson.studentSetIds.some((id) => group.has(id)),
      teacher: lesson.teacherIds.includes(entityId),
      room: assignment.roomId === entityId,
    }[view];
    if (!shown) return [];
    // A manual move may leave a Double across a Break or past the last Period.
    const last = Math.min(assignment.period + length, document.grid.periods.length) - 1;
    const row = rowOf(assignment.period);
    return [
      {
        ...assignment,
        row,
        rowSpan: rowOf(last) - row + 1,
        lane: 0,
        span: 1,
        subject: nameOf(document.subjects, lesson.subjectId),
        teachers: lesson.teacherIds.map((id) => nameOf(document.teachers, id)),
        room: assignment.roomId === null ? null : nameOf(document.rooms, assignment.roomId),
        studentSets: lesson.studentSetIds.map((id) => nameOf(document.studentSets, id)),
      },
    ];
  });
  cards.sort((a, b) => a.day - b.day || a.row - b.row);

  const lanes = document.grid.days.map((_, day) => {
    const ends: number[] = [];
    const ofDay = cards.filter((card) => card.day === day);
    for (const card of ofDay) {
      const free = ends.findIndex((end) => end <= card.row);
      card.lane = free === -1 ? ends.length : free;
      ends[card.lane] = card.row + card.rowSpan;
    }
    const count = Math.max(1, ends.length);
    for (const card of ofDay) {
      const beside = ofDay
        .filter((o) => o.lane > card.lane && o.row < card.row + card.rowSpan && card.row < o.row + o.rowSpan)
        .map((o) => o.lane);
      card.span = Math.min(count, ...beside) - card.lane;
    }
    return count;
  });
  return { cards, lanes };
}
