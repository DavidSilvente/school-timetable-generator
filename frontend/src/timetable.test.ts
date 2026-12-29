import { describe, expect, it } from 'vitest';
import type { Assignment } from './api';
import { document, timetable } from './fixtures';
import { entities, gridRows, placeSessions, type View } from './timetable';

const place = (view: View, id: string, assignments: Assignment[] = timetable.assignments) =>
  placeSessions(document, assignments, view, id);

const cells = (view: View, id: string) =>
  place(view, id).cards.map((c) => `${c.lessonId}#${c.index} ${c.day}/${c.period} r${c.row}+${c.rowSpan} l${c.lane}`);

describe('gridRows', () => {
  it('shows the Break after its Period', () => {
    expect(gridRows(document.grid).map((r) => (r.kind === 'period' ? r.label : 'Recreo'))).toEqual([
      '1ª', '2ª', 'Recreo', '3ª', '4ª',
    ]);
  });
});

describe('entities', () => {
  it('lists Class groups without Subgroups, Teachers and Rooms', () => {
    expect(entities(document, 'group').map((e) => e.name)).toEqual(['1º ESO A', '1º ESO B']);
    expect(entities(document, 'teacher').map((e) => e.name)).toEqual(['Ana', 'Luis']);
    expect(entities(document, 'room').map((e) => e.name)).toEqual(['Laboratorio 1']);
  });
});

describe('placeSessions', () => {
  it('puts a group view with its Subgroups, side by side when simultaneous', () => {
    expect(cells('group', '1A')).toEqual([
      'L1#0 0/0 r0+1 l0',
      'L2#0 0/1 r1+1 l0',
      'L3#0 0/1 r1+1 l1',
      'L1#1 1/2 r3+2 l0',
    ]);
    expect(place('group', '1A').lanes).toEqual([2, 1]);
  });

  it('widens a card over the lanes that are free beside it', () => {
    expect(place('group', '1A').cards.map((c) => c.span)).toEqual([2, 1, 1, 1]);
  });

  it('keeps other groups out', () => {
    expect(cells('group', '1B')).toEqual(['L4#0 0/0 r0+1 l0']);
  });

  it('places the Sessions of a Teacher', () => {
    expect(cells('teacher', 'T2')).toEqual(['L4#0 0/0 r0+1 l0', 'L3#0 0/1 r1+1 l0']);
  });

  it('places the Sessions assigned to a Room', () => {
    expect(cells('room', 'LAB1')).toEqual(['L4#0 0/0 r0+1 l0']);
  });

  it('describes each card with names', () => {
    expect(place('room', 'LAB1').cards[0]).toMatchObject({
      subject: 'Biología', teachers: ['Luis'], room: 'Laboratorio 1', studentSets: ['1º ESO B'],
    });
  });

  it('spans the Break row when a moved Double crosses it', () => {
    const moved = [{ lessonId: 'L1', index: 1, day: 0, period: 1, roomId: null }];
    expect(place('group', '1A', moved).cards[0]).toMatchObject({ row: 1, rowSpan: 3 });
  });

  it('clips a moved Double that runs past the last Period', () => {
    const moved = [{ lessonId: 'L1', index: 1, day: 0, period: 3, roomId: null }];
    expect(place('group', '1A', moved).cards[0]).toMatchObject({ row: 4, rowSpan: 1 });
  });
});
