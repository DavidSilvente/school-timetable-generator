import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import type { ProblemDocument, Timetable } from '../api';
import { FakeEventSource } from '../fake-event-source';
import { fakeFetch } from '../fake-fetch';
import { document, infeasible, timetable, unsolvable } from '../fixtures';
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

const problem = (changed: Partial<ProblemDocument> = {}) => ({
  body: { id: 'p1', name: 'IES Ejemplo', document: { ...document, ...changed } },
});
const pinned = problem({ pins: [{ lessonId: 'L1', index: 0, day: 0, period: 0, roomId: null }] });
const mathsCard = /^Matemáticas, Ana, Lunes 1ª/;

// The pin toggle is a sibling of the card: a button cannot contain another one.
const slotOf = (card: HTMLElement) => within(card.parentElement as HTMLElement);

it('pins a card where it is shown and reloads the Problem and the timetable', async () => {
  const routes = {
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': problem(),
    'PUT /api/problems/p1/pins/L4/0': { body: [{ lessonId: 'L4', index: 0, day: 0, period: 0, roomId: 'LAB1' }] },
  };
  const fetch = fakeFetch(routes);
  render(<TimetablePage timetableId="tt1" />);
  fireEvent.change(await screen.findByLabelText('Vista'), { target: { value: 'room' } });
  const card = screen.getByRole('button', { name: /^Biología/ });
  expect(card.getAttribute('draggable')).toBe('true');
  expect(slotOf(card).queryByText('Fijada')).toBeNull();
  const toggle = slotOf(card).getByRole('button', { name: 'Fijar' });
  expect(toggle.getAttribute('title')).toBe('Fijar');
  expect(card.contains(toggle)).toBe(false);

  routes['GET /api/problems/p1'] = problem({ pins: [{ lessonId: 'L4', index: 0, day: 0, period: 0, roomId: 'LAB1' }] });
  routes['GET /api/timetables/tt1'] = { body: { ...timetable, report: moved.report } };
  await userEvent.click(toggle);

  expect(await slotOf(card).findByText('Fijada')).toBeDefined();
  expect(card.getAttribute('draggable')).toBe('false');
  expect(toggle.getAttribute('aria-label')).toBe('Soltar');
  expect(toggle.getAttribute('title')).toBe('Soltar');
  expect(globalThis.document.activeElement).toBe(toggle);
  expect(within(screen.getByRole('region', { name: 'Conflictos' })).getByRole('listitem')).toBeDefined();
  const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT');
  expect(put?.[0]).toBe('/api/problems/p1/pins/L4/0');
  expect(put?.[1]?.body).toBe('{"day":0,"period":0,"roomId":"LAB1"}');
  expect(put?.[1]?.headers).toEqual({ 'Content-Type': 'application/json' });
});

it('does not let a pinned card be dragged and unpins it', async () => {
  const routes = {
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': pinned,
    'DELETE /api/problems/p1/pins/L1/0': { status: 204, body: undefined },
  };
  const fetch = fakeFetch(routes);
  render(<TimetablePage timetableId="tt1" />);
  const card = await screen.findByRole('button', { name: mathsCard });
  expect(card.getAttribute('draggable')).toBe('false');
  expect(slotOf(card).getByText('Fijada')).toBeDefined();

  routes['GET /api/problems/p1'] = problem();
  await userEvent.click(slotOf(card).getByRole('button', { name: 'Soltar' }));

  expect(await slotOf(card).findByRole('button', { name: 'Fijar' })).toBeDefined();
  expect(slotOf(card).queryByText('Fijada')).toBeNull();
  expect(card.getAttribute('draggable')).toBe('true');
  expect(screen.queryByRole('alert')).toBeNull();
  expect(fetch.mock.calls.some(([path, init]) => init?.method === 'DELETE' && path === '/api/problems/p1/pins/L1/0')).toBe(
    true,
  );
});

it('shows the detail and leaves the card unpinned when the pin is rejected', async () => {
  fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': problem(),
    'PUT /api/problems/p1/pins/L1/0': { status: 400, body: { detail: 'Bloqueo no válido.' } },
  });
  render(<TimetablePage timetableId="tt1" />);
  const card = await screen.findByRole('button', { name: mathsCard });
  await userEvent.click(slotOf(card).getByRole('button', { name: 'Fijar' }));

  expect((await screen.findByRole('alert')).textContent).toBe('Bloqueo no válido.');
  expect(card.getAttribute('draggable')).toBe('true');
  expect(slotOf(card).queryByText('Fijada')).toBeNull();
});

async function regenerate() {
  vi.stubGlobal('EventSource', FakeEventSource);
  window.location.hash = '#/timetables/tt1';
  const fetch = fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': problem(),
    'POST /api/timetables/tt1/regenerations': { status: 202, body: { solveId: 's2' } },
  });
  render(<TimetablePage timetableId="tt1" />);
  await userEvent.click(await screen.findByRole('button', { name: 'Regenerar' }));
  expect(await screen.findByText('Regenerando…')).toBeDefined();
  expect(FakeEventSource.last.url).toBe('/api/solves/s2/events');
  const post = fetch.mock.calls.find(([, init]) => init?.method === 'POST');
  expect(post?.[0]).toBe('/api/timetables/tt1/regenerations');
  expect(post?.[1]?.body).toBe('{"timeLimitSeconds":10}');
  expect(post?.[1]?.headers).toEqual({ 'Content-Type': 'application/json' });
}

it('regenerates and opens the new timetable', async () => {
  await regenerate();
  act(() => {
    FakeEventSource.last.emit('finished', { status: 'OPTIMAL', timetableId: 'tt2' });
  });
  expect(window.location.hash).toBe('#/timetables/tt2');
  expect(FakeEventSource.last.closed).toBe(true);
});

it.each([
  ['finished', { status: 'INFEASIBLE', timetableId: null }, 'No existe ningún horario que cumpla todas las restricciones obligatorias.'],
  ['finished', { status: 'UNKNOWN', timetableId: null }, 'No se ha encontrado un horario en el tiempo límite. Pruebe con más segundos.'],
  ['failed', { detail: 'No se ha podido generar el horario.' }, 'No se ha podido generar el horario.'],
])('reports a %s regeneration event in Spanish', async (type, data, message) => {
  await regenerate();
  act(() => {
    FakeEventSource.last.emit(type, data);
  });
  expect(screen.getByRole('alert').textContent).toBe(message);
  expect(screen.queryByText('Regenerando…')).toBeNull();
  expect(window.location.hash).toBe('#/timetables/tt1');
});

const regenerated = (changes: number): Timetable => ({
  ...timetable,
  basedOn: 'tt0',
  report: {
    ...timetable.report,
    softScore: { total: changes, byConstraint: { GAPS: 0, SPREAD: 0, UNDESIRED_SLOTS: 0, CHANGES: changes } },
  },
});
const weights = (changes: number) => ({ weights: { gaps: 1, spread: 1, undesiredSlots: 1, changes } });

it.each([
  [4, weights(2), 'Regenerado a partir de horario anterior · 2 sesiones cambiadas'],
  [1, {}, 'Regenerado a partir de horario anterior · 1 sesión cambiada'],
  [0, {}, 'Regenerado a partir de horario anterior · 0 sesiones cambiadas'],
  [0, weights(0), 'Regenerado a partir de horario anterior'],
])('tells what a timetable was regenerated from (CHANGES %i)', async (changes, changed, line) => {
  fakeFetch({
    'GET /api/timetables/tt1': { body: regenerated(changes) },
    'GET /api/problems/p1': problem(changed),
  });
  render(<TimetablePage timetableId="tt1" />);
  const link = await screen.findByRole('link', { name: 'horario anterior' });
  expect(link.getAttribute('href')).toBe('#/timetables/tt0');
  expect(link.parentElement?.textContent).toBe(line);
});

it('shows no origin on a timetable that was not regenerated', async () => {
  fakeFetch({ 'GET /api/timetables/tt1': { body: timetable }, 'GET /api/problems/p1': problem() });
  render(<TimetablePage timetableId="tt1" />);
  await screen.findByRole('heading', { name: 'Horario' });
  expect(screen.queryByText(/Regenerado a partir de/)).toBeNull();
});

it('lists the conflicting constraints when the regeneration is infeasible', async () => {
  await regenerate();
  act(() => {
    FakeEventSource.last.emit('finished', infeasible(false));
  });
  const alert = screen.getByRole('alert');
  expect(within(alert).getAllByRole('listitem').map((item) => item.textContent)).toEqual([
    'La disponibilidad de Ana',
    'Las 2 sesiones de Matemáticas (1º ESO A)',
  ]);
  expect(within(alert).getByText('(puede no ser el conjunto mínimo)')).toBeDefined();
});

it('shows the failed checks when the regeneration is rejected', async () => {
  fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': problem(),
    'POST /api/timetables/tt1/regenerations': unsolvable,
  });
  render(<TimetablePage timetableId="tt1" />);
  await userEvent.click(await screen.findByRole('button', { name: 'Regenerar' }));
  expect((await screen.findByRole('alert')).textContent).toBe(
    'No se puede generar el horario:Ana tiene 32 horas de clase y solo 30 franjas disponibles.',
  );
  expect(screen.queryByText('Regenerando…')).toBeNull();
});
