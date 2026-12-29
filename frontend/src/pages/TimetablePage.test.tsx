import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { expect, it } from 'vitest';
import type { Timetable } from '../api';
import { fakeFetch } from '../fake-fetch';
import { document, timetable } from '../fixtures';
import { TimetablePage } from './TimetablePage';

const dataTransfer = { setData: () => undefined };

const moved: Timetable = {
  ...timetable,
  assignments: timetable.assignments.map((a) => (a.lessonId === 'L1' && a.index === 0 ? { ...a, period: 1 } : a)),
  report: {
    feasible: false,
    violations: [{
      constraint: 'TEACHER_CLASH',
      sessions: [{ lessonId: 'L1', index: 0 }, { lessonId: 'L2', index: 0 }],
      resourceIds: ['T1'],
      slot: { day: 0, period: 1 },
    }],
    softScore: timetable.report.softScore,
  },
};

it('moves a card by drag and drop and shows the recomputed conflicts', async () => {
  const fetch = fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': { body: { id: 'p1', name: 'IES Ejemplo', document } },
    'PUT /api/timetables/tt1/assignments/L1/0': { body: moved },
  });
  render(<TimetablePage timetableId="tt1" />);
  const card = await screen.findByRole('button', { name: 'Matemáticas, Ana, Lunes 1ª' });
  expect(screen.getByText('No hay conflictos.')).toBeDefined();
  expect(screen.getByText('Puntuación total: 3')).toBeDefined();
  expect(screen.getByText('Huecos: 2')).toBeDefined();

  fireEvent.dragStart(card, { dataTransfer });
  fireEvent.drop(screen.getByTestId('cell-0-1'));

  const conflicts = screen.getByRole('region', { name: 'Conflictos' });
  await waitFor(() => {
    expect(within(conflicts).getByRole('listitem').textContent).toBe(
      'Profesor con dos sesiones a la vez (Ana, Lunes 2ª): Matemáticas (1º ESO A), Francés (1º A Francés)',
    );
  });
  const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT');
  expect(put?.[0]).toBe('/api/timetables/tt1/assignments/L1/0');
  expect(put?.[1]?.body).toBe('{"day":0,"period":1,"roomId":null}');
  const highlighted = (name: RegExp) => screen.getByRole('button', { name }).classList.contains('conflict');
  expect(highlighted(/^Matemáticas, Ana, Lunes 2ª, con conflicto/)).toBe(true);
  expect(highlighted(/^Francés/)).toBe(true);
  expect(highlighted(/^Alemán/)).toBe(false);
});

it('keeps the grid and shows the detail when the move is rejected', async () => {
  fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': { body: { id: 'p1', name: 'IES Ejemplo', document } },
    'PUT /api/timetables/tt1/assignments/L1/0': { status: 400, body: { detail: 'Casilla fuera de la rejilla.' } },
  });
  render(<TimetablePage timetableId="tt1" />);
  fireEvent.dragStart(await screen.findByRole('button', { name: 'Matemáticas, Ana, Lunes 1ª' }), { dataTransfer });
  fireEvent.drop(screen.getByTestId('cell-1-0'));

  expect((await screen.findByRole('alert')).textContent).toBe('Casilla fuera de la rejilla.');
  expect(screen.getByRole('button', { name: 'Matemáticas, Ana, Lunes 1ª' })).toBeDefined();
});

it('switches view and entity', async () => {
  fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': { body: { id: 'p1', name: 'IES Ejemplo', document } },
  });
  render(<TimetablePage timetableId="tt1" />);
  fireEvent.change(await screen.findByLabelText('Vista'), { target: { value: 'room' } });

  expect(screen.getByRole('button', { name: 'Biología, 1º ESO B, Luis, Laboratorio 1, Lunes 1ª' })).toBeDefined();
  expect(screen.queryByRole('button', { name: /^Matemáticas/ })).toBeNull();
});

it('shows the Group on the cards of the Teacher and Room views only', async () => {
  fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': { body: { id: 'p1', name: 'IES Ejemplo', document } },
  });
  render(<TimetablePage timetableId="tt1" />);
  const groupCard = await screen.findByRole('button', { name: 'Matemáticas, Ana, Lunes 1ª' });
  expect(within(groupCard).queryByText('1º ESO A')).toBeNull();

  const view = screen.getByLabelText('Vista');
  fireEvent.change(view, { target: { value: 'teacher' } });
  const teacherCard = screen.getByRole('button', { name: 'Francés, 1º A Francés, Ana, Lunes 2ª' });
  expect(within(teacherCard).getByText('1º A Francés')).toBeDefined();

  fireEvent.change(view, { target: { value: 'room' } });
  const roomCard = screen.getByRole('button', { name: /^Biología/ });
  expect(within(roomCard).getByText('1º ESO B')).toBeDefined();
});
