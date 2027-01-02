import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { App } from '../App';
import type { Penalty, ProblemDocument, SoftConstraint, Timetable } from '../api';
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
  expect(screen.getByText('Penalización 3')).toBeDefined();
  expect(screen.getByText('Huecos 2')).toBeDefined();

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

async function regenerate(routes: Parameters<typeof fakeFetch>[0] = {}) {
  vi.stubGlobal('EventSource', FakeEventSource);
  window.location.hash = '#/timetables/tt1';
  const fetch = fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': problem(),
    'POST /api/timetables/tt1/regenerations': { status: 202, body: { solveId: 's2' } },
    ...routes,
  });
  render(<TimetablePage timetableId="tt1" />);
  await userEvent.click(await screen.findByRole('button', { name: 'Regenerar' }));
  expect(await screen.findByText('Regenerando…')).toBeDefined();
  expect(FakeEventSource.last.url).toBe('/api/solves/s2/events');
  const post = fetch.mock.calls.find(([, init]) => init?.method === 'POST');
  expect(post?.[0]).toBe('/api/timetables/tt1/regenerations');
  expect(post?.[1]?.body).toBe('{"timeLimitSeconds":120}');
  expect(post?.[1]?.headers).toEqual({ 'Content-Type': 'application/json' });
  return fetch;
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

it.each([
  ['with a timetable', 'tt2', '#/timetables/tt2'],
  ['without a timetable', null, '#/timetables/tt1'],
])('shows the progress of a regeneration and stops it %s', async (_, timetableId, hash) => {
  const fetch = await regenerate({ 'POST /api/solves/s2/cancellation': { status: 204, body: null } });
  act(() => {
    FakeEventSource.last.emit('progress', { objective: 80, solutions: 1, elapsedMillis: 1500 });
  });
  expect(screen.getByText('Mejor solución: penalización 80 (1 solución, 1 s)')).toBeDefined();
  await userEvent.click(screen.getByRole('button', { name: 'Detener' }));
  expect(fetch.mock.calls.at(-1)).toEqual(['/api/solves/s2/cancellation', { method: 'POST' }]);
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Deteniendo…' }).disabled).toBe(true);
  act(() => {
    FakeEventSource.last.emit('finished', {
      status: timetableId ? 'FEASIBLE' : 'UNKNOWN',
      timetableId,
      conflict: null,
      cancelled: true,
    });
  });
  expect(window.location.hash).toBe(hash);
  if (!timetableId) {
    expect(screen.getByRole('alert').textContent).toBe('Se detuvo antes de encontrar un horario.');
  }
});

it('lets the user retry a failed cancellation of a regeneration', async () => {
  await regenerate({
    'POST /api/solves/s2/cancellation': { status: 500, body: { detail: 'No se ha podido detener.' } },
  });
  await userEvent.click(screen.getByRole('button', { name: 'Detener' }));
  expect((await screen.findByRole('alert')).textContent).toBe('No se ha podido detener.');
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Detener' }).disabled).toBe(false);
  expect(FakeEventSource.last.closed).toBe(false);
});

const regenerated = (changes: number): Timetable => ({
  ...timetable,
  basedOn: 'tt0',
  report: {
    ...timetable.report,
    softScore: {
      total: changes,
      byConstraint: { GAPS: 0, SPREAD: 0, UNDESIRED_SLOTS: 0, CHANGES: changes },
      penalties: [],
    },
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

const button = (name: string) => screen.getByRole<HTMLButtonElement>('button', { name });
const at = (when: string) => screen.findByRole('button', { name: new RegExp(`^Matemáticas, Ana, ${when}`) });
const puts = (fetch: ReturnType<typeof fakeFetch>) =>
  fetch.mock.calls.filter(([, init]) => init?.method === 'PUT').map(([, init]) => init?.body);

async function dragMaths(from: string, cell: string) {
  fireEvent.dragStart(await at(from), { dataTransfer });
  fireEvent.drop(screen.getByTestId(cell));
}

const movePath = 'PUT /api/timetables/tt1/assignments/L1/0';
const monday1 = '{"day":0,"period":0,"roomId":null}';
const monday2 = '{"day":0,"period":1,"roomId":null}';
const tuesday1 = '{"day":1,"period":0,"roomId":null}';
const movedTo = (day: number, period: number) => ({
  body: {
    ...timetable,
    assignments: timetable.assignments.map((a) => (a.lessonId === 'L1' && a.index === 0 ? { ...a, day, period } : a)),
  },
});

async function openWithMoves(extra: Parameters<typeof fakeFetch>[0] = {}) {
  const routes: Parameters<typeof fakeFetch>[0] = {
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/problems/p1': problem(),
    [movePath]: movedTo(0, 1),
    ...extra,
  };
  const fetch = fakeFetch(routes);
  render(<TimetablePage timetableId="tt1" />);
  await at('Lunes 1ª');
  return { routes, fetch };
}

it('undoes and redoes a move with the buttons', async () => {
  const { routes, fetch } = await openWithMoves();
  expect(button('Deshacer').disabled).toBe(true);
  expect(button('Rehacer').disabled).toBe(true);

  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');
  expect(button('Deshacer').disabled).toBe(false);
  expect(button('Rehacer').disabled).toBe(true);

  routes[movePath] = movedTo(0, 0);
  await userEvent.click(button('Deshacer'));
  await at('Lunes 1ª');
  expect(button('Deshacer').disabled).toBe(true);
  expect(button('Rehacer').disabled).toBe(false);

  routes[movePath] = movedTo(0, 1);
  await userEvent.click(button('Rehacer'));
  await at('Lunes 2ª');
  expect(button('Deshacer').disabled).toBe(false);
  expect(button('Rehacer').disabled).toBe(true);
  expect(puts(fetch)).toEqual([monday2, monday1, monday2]);
});

it.each([
  ['Ctrl', { ctrlKey: true }],
  ['Cmd', { metaKey: true }],
])('undoes with %s+Z and redoes adding Shift', async (_, modifier) => {
  const { routes, fetch } = await openWithMoves();
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');

  routes[movePath] = movedTo(0, 0);
  fireEvent.keyDown(globalThis.document.body, { key: 'z', ...modifier });
  await at('Lunes 1ª');

  routes[movePath] = movedTo(0, 1);
  fireEvent.keyDown(globalThis.document.body, { key: 'Z', shiftKey: true, ...modifier });
  await at('Lunes 2ª');
  expect(puts(fetch)).toEqual([monday2, monday1, monday2]);
});

it('ignores the shortcuts while a text field has the focus', async () => {
  const { fetch } = await openWithMoves();
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');

  fireEvent.keyDown(screen.getByLabelText('Nombre de la versión'), { key: 'z', ctrlKey: true });
  fireEvent.keyDown(screen.getByLabelText('Tiempo límite (segundos)'), { key: 'z', metaKey: true });

  expect(puts(fetch)).toEqual([monday2]);
  expect(button('Deshacer').disabled).toBe(false);
});

it('sends one request when undo is repeated before the answer arrives', async () => {
  const { routes, fetch } = await openWithMoves();
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');

  routes[movePath] = movedTo(0, 0);
  fireEvent.keyDown(globalThis.document.body, { key: 'z', ctrlKey: true });
  fireEvent.keyDown(globalThis.document.body, { key: 'z', ctrlKey: true });
  await at('Lunes 1ª');
  expect(puts(fetch)).toEqual([monday2, monday1]);
});

it('forgets the undone moves after a new move', async () => {
  const { routes, fetch } = await openWithMoves();
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');
  routes[movePath] = movedTo(0, 0);
  await userEvent.click(button('Deshacer'));
  await at('Lunes 1ª');

  routes[movePath] = movedTo(1, 0);
  await dragMaths('Lunes 1ª', 'cell-1-0');
  await at('Martes 1ª');

  expect(button('Rehacer').disabled).toBe(true);
  expect(button('Deshacer').disabled).toBe(false);
  expect(puts(fetch)).toEqual([monday2, monday1, tuesday1]);
});

it('keeps both histories and shows the detail when undo or redo fails', async () => {
  const { routes, fetch } = await openWithMoves();
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');
  routes[movePath] = movedTo(1, 0);
  await dragMaths('Lunes 2ª', 'cell-1-0');
  await at('Martes 1ª');
  routes[movePath] = movedTo(0, 1);
  await userEvent.click(button('Deshacer'));
  await at('Lunes 2ª');

  routes[movePath] = { status: 400, body: { detail: 'Casilla fuera de la rejilla.' } };
  for (const name of ['Deshacer', 'Rehacer']) {
    await userEvent.click(button(name));
    expect((await screen.findByRole('alert')).textContent).toBe('Casilla fuera de la rejilla.');
    expect(button('Deshacer').disabled).toBe(false);
    expect(button('Rehacer').disabled).toBe(false);
    await at('Lunes 2ª');
  }

  // The retries send the same positions as the failed attempts.
  routes[movePath] = movedTo(1, 0);
  await userEvent.click(button('Rehacer'));
  await at('Martes 1ª');
  expect(screen.queryByRole('alert')).toBeNull();
  expect(puts(fetch)).toEqual([monday2, tuesday1, monday2, monday1, tuesday1, tuesday1]);
});

it('does not record a rejected move', async () => {
  await openWithMoves({ [movePath]: { status: 400, body: { detail: 'Casilla fuera de la rejilla.' } } });
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await screen.findByRole('alert');
  expect(button('Deshacer').disabled).toBe(true);
});

it('does not record pins', async () => {
  const { routes } = await openWithMoves({ 'PUT /api/problems/p1/pins/L1/0': { body: { pins: [] } } });
  routes['GET /api/problems/p1'] = pinned;
  const card = await at('Lunes 1ª');
  await userEvent.click(slotOf(card).getByRole('button', { name: 'Fijar' }));
  await slotOf(card).findByRole('button', { name: 'Soltar' });
  expect(button('Deshacer').disabled).toBe(true);
  expect(button('Rehacer').disabled).toBe(true);
});

it('clears the history when the page changes timetable', async () => {
  window.location.hash = '#/timetables/tt1';
  fakeFetch({
    'GET /api/timetables/tt1': { body: timetable },
    'GET /api/timetables/tt2': { body: { ...timetable, id: 'tt2' } },
    'GET /api/problems/p1': problem(),
    [movePath]: movedTo(0, 1),
  });
  render(<App />);
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');
  expect(button('Deshacer').disabled).toBe(false);

  act(() => {
    window.location.hash = '#/timetables/tt2';
    window.dispatchEvent(new HashChangeEvent('hashchange'));
  });
  await at('Lunes 1ª');
  expect(button('Deshacer').disabled).toBe(true);
});

it('saves a version and links to it', async () => {
  const { fetch } = await openWithMoves({
    'POST /api/timetables/tt1/versions': { status: 201, body: { ...timetable, id: 'v1', name: 'Borrador' } },
  });
  await userEvent.type(screen.getByLabelText('Nombre de la versión'), '  Borrador ');
  await userEvent.click(button('Guardar versión'));

  const link = await screen.findByRole('link', { name: 'Ver versión' });
  expect(link.getAttribute('href')).toBe('#/timetables/v1');
  expect(link.parentElement?.textContent).toBe('Versión «Borrador» guardada. Ver versión');
  const post = fetch.mock.calls.find(([, init]) => init?.method === 'POST');
  expect(post?.[0]).toBe('/api/timetables/tt1/versions');
  expect(post?.[1]?.body).toBe('{"name":"  Borrador "}');
  expect(post?.[1]?.headers).toEqual({ 'Content-Type': 'application/json' });
});

it('shows the detail when the version is rejected', async () => {
  await openWithMoves({
    'POST /api/timetables/tt1/versions': { status: 400, body: { detail: 'Falta el campo obligatorio name.' } },
  });
  await userEvent.click(button('Guardar versión'));

  expect((await screen.findByRole('alert')).textContent).toBe('Falta el campo obligatorio name.');
  expect(screen.queryByRole('link', { name: 'Ver versión' })).toBeNull();
});

it.each([null, 'Borrador'])('links to the CSV export (name: %s)', async (name) => {
  await openWithMoves({ 'GET /api/timetables/tt1': { body: { ...timetable, name } } });
  const link = screen.getByRole('link', { name: 'Exportar CSV' });
  expect(link.getAttribute('href')).toBe('/api/timetables/tt1/export.csv');
  expect(link.hasAttribute('download')).toBe(true);
});

it('shows a version read-only', async () => {
  const { fetch } = await openWithMoves({
    'GET /api/timetables/tt1': { body: { ...timetable, name: 'Borrador' } },
  });
  expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Versión «Borrador»');
  expect(screen.getByText('Solo lectura.')).toBeDefined();
  expect((await at('Lunes 1ª')).getAttribute('draggable')).toBe('false');
  for (const name of ['Fijar', 'Soltar', 'Deshacer', 'Rehacer', 'Guardar versión']) {
    expect(screen.queryByRole('button', { name })).toBeNull();
  }
  expect(screen.queryByLabelText('Nombre de la versión')).toBeNull();
  expect(button('Regenerar')).toBeDefined();

  fireEvent.keyDown(globalThis.document.body, { key: 'z', ctrlKey: true });
  expect(puts(fetch)).toEqual([]);
});

const penalty = (
  constraint: SoftConstraint,
  entityKind: Penalty['entityKind'],
  entityId: string,
  day: number | null,
  count: number,
  cost: number,
  ...sessions: [string, number][]
): Penalty => ({
  constraint, entityKind, entityId, day, count, cost,
  sessions: sessions.map(([lessonId, index]) => ({ lessonId, index })),
});

const scored: Timetable = {
  ...timetable,
  report: {
    ...timetable.report,
    softScore: {
      total: 93,
      byConstraint: { GAPS: 40, SPREAD: 30, UNDESIRED_SLOTS: 23, CHANGES: 0 },
      penalties: [
        penalty('GAPS', 'TEACHER', 'T1', 0, 2, 20, ['L1', 0], ['L2', 0]),
        penalty('GAPS', 'TEACHER', 'T2', 3, 2, 20, ['L3', 0], ['L4', 0]),
        penalty('SPREAD', 'LESSON', 'L1', 0, 1, 30, ['L1', 0]),
        penalty('UNDESIRED_SLOTS', 'CLASS_GROUP', '1B', 1, 1, 23, ['L4', 0]),
      ],
    },
  },
};
const week = problem({ grid: { ...document.grid, days: ['Lunes', 'Martes', 'Miércoles', 'Jueves'] } });

async function openScore(report: Timetable = scored, routes: Parameters<typeof fakeFetch>[0] = {}) {
  fakeFetch({ 'GET /api/timetables/tt1': { body: report }, 'GET /api/problems/p1': week, ...routes });
  render(<TimetablePage timetableId="tt1" />);
  return within(await screen.findByRole('region', { name: 'Puntuación' }));
}

const rows = (panel: Awaited<ReturnType<typeof openScore>>) =>
  panel.queryAllByRole('button', { pressed: false }).concat(panel.queryAllByRole('button', { pressed: true }))
    .map((row) => row.textContent);
const toggle = (name: string) => button(name);
const highlightedCards = () =>
  [...globalThis.document.querySelectorAll('.card.highlight')].map((card) => card.getAttribute('aria-label')).sort();

it('expands each constraint into its penalties in the API order', async () => {
  const panel = await openScore();
  expect(panel.getByText('Penalización 93')).toBeDefined();
  expect(panel.getAllByRole('listitem').map((item) => item.textContent)).toEqual([
    '▸ Huecos 40',
    '▸ Sesiones repetidas en el día 30',
    '▸ Periodos no deseados 23',
    'Cambios respecto al horario de referencia 0',
  ]);
  expect(panel.queryByRole('button', { name: /^Cambios/ })).toBeNull();
  const gaps = toggle('Huecos 40');
  expect(gaps.getAttribute('aria-expanded')).toBe('false');
  expect(panel.queryByRole('button', { name: /^Ana/ })).toBeNull();

  await userEvent.click(gaps);
  expect(gaps.getAttribute('aria-expanded')).toBe('true');
  expect(gaps.textContent).toBe('▾ Huecos 40');
  expect(rows(panel)).toEqual(['Ana · Lunes · 2 huecos · 20', 'Luis · Jueves · 2 huecos · 20']);

  await userEvent.click(gaps);
  expect(gaps.getAttribute('aria-expanded')).toBe('false');
  expect(panel.queryByRole('button', { name: /^Ana/ })).toBeNull();
});

it.each([
  ['GAPS', 'TEACHER', 'T1', 0, 1, 'Huecos', 'Ana · Lunes · 1 hueco · 7'],
  ['GAPS', 'CLASS_GROUP', '1A', 1, 3, 'Huecos', '1º ESO A · Martes · 3 huecos · 7'],
  ['SPREAD', 'LESSON', 'L1', 0, 1, 'Sesiones repetidas en el día', 'Matemáticas (1º ESO A) · Lunes · 1 sesión repetida · 7'],
  ['SPREAD', 'LESSON', 'L1', 0, 2, 'Sesiones repetidas en el día', 'Matemáticas (1º ESO A) · Lunes · 2 sesiones repetidas · 7'],
  ['UNDESIRED_SLOTS', 'TEACHER', 'T2', 0, 1, 'Periodos no deseados', 'Luis · Lunes · 1 periodo no deseado · 7'],
  ['UNDESIRED_SLOTS', 'TEACHER', 'T2', 0, 2, 'Periodos no deseados', 'Luis · Lunes · 2 periodos no deseados · 7'],
  ['CHANGES', 'SESSION', 'L1#1', null, 1, 'Cambios respecto al horario de referencia', 'Matemáticas (1º ESO A), sesión 2 · 1 cambio · 7'],
] as const)('names the %s penalty of a %s with its unit', async (constraint, kind, id, day, count, label, row) => {
  const panel = await openScore({
    ...timetable,
    report: {
      ...timetable.report,
      softScore: {
        total: 7,
        byConstraint: { GAPS: 0, SPREAD: 0, UNDESIRED_SLOTS: 0, CHANGES: 0, [constraint]: 7 },
        penalties: [penalty(constraint, kind, id, day, count, 7, ['L1', 1])],
      },
    },
  });
  await userEvent.click(toggle(`${label} 7`));
  expect(rows(panel)).toEqual([row]);
});

it('highlights exactly the sessions of the chosen penalty and toggles them off', async () => {
  await openScore();
  await userEvent.click(toggle('Huecos 40'));
  await userEvent.click(toggle('Sesiones repetidas en el día 30'));
  const ana = button('Ana · Lunes · 2 huecos · 20');
  const spread = button('Matemáticas (1º ESO A) · Lunes · 1 sesión repetida · 30');
  expect(highlightedCards()).toEqual([]);

  await userEvent.click(ana);
  expect(ana.getAttribute('aria-pressed')).toBe('true');
  expect(highlightedCards()).toEqual(['Francés, Ana, Lunes 2ª', 'Matemáticas, Ana, Lunes 1ª']);

  await userEvent.click(spread);
  expect(ana.getAttribute('aria-pressed')).toBe('false');
  expect(spread.getAttribute('aria-pressed')).toBe('true');
  expect(highlightedCards()).toEqual(['Matemáticas, Ana, Lunes 1ª']);

  await userEvent.click(spread);
  expect(spread.getAttribute('aria-pressed')).toBe('false');
  expect(highlightedCards()).toEqual([]);
});

const viewed = () => [
  screen.getByLabelText<HTMLSelectElement>('Vista').value,
  screen.getByLabelText<HTMLSelectElement>(/^(Grupo|Profesor|Aula)$/).value,
];

it('switches to the view of the Teacher or Class group when its sessions are not shown', async () => {
  await openScore();
  await userEvent.click(toggle('Huecos 40'));
  await userEvent.click(toggle('Periodos no deseados 23'));

  // Every session is in the Class group view already.
  await userEvent.click(button('Ana · Lunes · 2 huecos · 20'));
  expect(viewed()).toEqual(['group', '1A']);

  await userEvent.click(button('Luis · Jueves · 2 huecos · 20'));
  expect(viewed()).toEqual(['teacher', 'T2']);
  expect(highlightedCards()).toEqual([
    'Alemán, 1º A Alemán, Luis, Lunes 2ª',
    'Biología, 1º ESO B, Luis, Laboratorio 1, Lunes 1ª',
  ]);

  await userEvent.click(button('1º ESO B · Martes · 1 periodo no deseado · 23'));
  expect(viewed()).toEqual(['teacher', 'T2']);
  fireEvent.change(screen.getByLabelText('Vista'), { target: { value: 'group' } });
  await userEvent.click(button('1º ESO B · Martes · 1 periodo no deseado · 23'));
  await userEvent.click(button('1º ESO B · Martes · 1 periodo no deseado · 23'));
  expect(viewed()).toEqual(['group', '1B']);
  expect(highlightedCards()).toEqual(['Biología, Luis, Laboratorio 1, Lunes 1ª']);
});

async function highlightSpread(routes: Parameters<typeof fakeFetch>[0] = {}) {
  await openScore(scored, routes);
  await userEvent.click(toggle('Sesiones repetidas en el día 30'));
  const row = button('Matemáticas (1º ESO A) · Lunes · 1 sesión repetida · 30');
  await userEvent.click(row);
  expect(highlightedCards()).toHaveLength(1);
  return row;
}

const cleared = (row: HTMLElement) => {
  expect(highlightedCards()).toEqual([]);
  expect(row.getAttribute('aria-pressed')).toBe('false');
};

it('clears the highlight after a move', async () => {
  const row = await highlightSpread({
    [movePath]: { body: { ...scored, assignments: movedTo(0, 1).body.assignments } },
  });
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');
  cleared(row);
});

it('clears the highlight when a version is saved', async () => {
  const row = await highlightSpread({
    'POST /api/timetables/tt1/versions': { status: 201, body: { ...scored, id: 'v1', name: 'Borrador' } },
  });
  await userEvent.click(button('Guardar versión'));
  await screen.findByRole('link', { name: 'Ver versión' });
  cleared(row);
});

it('clears the highlight when regenerating', async () => {
  vi.stubGlobal('EventSource', FakeEventSource);
  const row = await highlightSpread({
    'POST /api/timetables/tt1/regenerations': { status: 202, body: { solveId: 's2' } },
  });
  await userEvent.click(button('Regenerar'));
  cleared(row);
});

// Monday 1ª is where L1#0 is; Monday 2ª is free and Tuesday 1ª would break a Hard constraint.
const targetsPath = 'GET /api/timetables/tt1/assignments/L1/0/targets';
const targets = {
  body: [
    { day: 0, period: 0, valid: true, roomId: null },
    { day: 0, period: 1, valid: true, roomId: 'LAB1' },
    { day: 1, period: 0, valid: false, roomId: null },
  ],
};
const marks = (cell: string) => [...screen.getByTestId(cell).classList].filter((c) => c !== 'cell');
const announced = () => globalThis.document.querySelector('[aria-live="polite"]')?.textContent;
const marked = () => globalThis.document.querySelectorAll('.cell.valid, .cell.invalid, .cell.cursor');

it('marks valid and invalid cells while dragging', async () => {
  const { fetch } = await openWithMoves({ [targetsPath]: targets });
  const card = await at('Lunes 1ª');
  expect(marked()).toHaveLength(0);

  fireEvent.dragStart(card, { dataTransfer });

  await waitFor(() => {
    expect(marks('cell-0-1')).toEqual(['valid']);
  });
  expect(marks('cell-1-0')).toEqual(['invalid']);
  expect(puts(fetch)).toEqual([]);

  fireEvent.dragEnd(card);
  expect(marked()).toHaveLength(0);
});

it('drops on a valid cell with the proposed room', async () => {
  const { fetch } = await openWithMoves({ [targetsPath]: targets });
  await dragMaths('Lunes 1ª', 'cell-0-1');
  await at('Lunes 2ª');

  expect(puts(fetch)).toEqual(['{"day":0,"period":1,"roomId":"LAB1"}']);
  expect(marked()).toHaveLength(0);
});

it('drops on an invalid cell, moving the session and showing the conflict', async () => {
  const conflicting: Timetable = { ...movedTo(1, 0).body, report: moved.report };
  const { fetch } = await openWithMoves({ [targetsPath]: targets, [movePath]: { body: conflicting } });
  fireEvent.dragStart(await at('Lunes 1ª'), { dataTransfer });
  await waitFor(() => {
    expect(marks('cell-1-0')).toEqual(['invalid']);
  });
  fireEvent.drop(screen.getByTestId('cell-1-0'));

  await at('Martes 1ª, con conflicto');
  expect(within(screen.getByRole('region', { name: 'Conflictos' })).getByRole('listitem')).toBeDefined();
  expect(puts(fetch)).toEqual([tuesday1]);
  expect(announced()).toBe('Matemáticas movida a Martes 1ª, con conflicto.');
});

it.each(['{Enter}', ' '])('picks up with "%s", moves with the arrows and drops with Enter', async (key) => {
  const { fetch } = await openWithMoves({ [targetsPath]: targets });
  (await at('Lunes 1ª')).focus();

  await userEvent.keyboard(key);
  expect(announced()).toBe(
    'Matemáticas levantada en Lunes 1ª. Flechas para moverla, Intro para soltarla y Escape para cancelar.',
  );
  await waitFor(() => {
    expect(marks('cell-0-1')).toEqual(['valid']);
  });
  expect(marks('cell-0-0')).toEqual(['valid', 'cursor']);

  // The grid has no Day before the first one.
  await userEvent.keyboard('{ArrowLeft}{ArrowRight}');
  expect(marks('cell-1-0')).toEqual(['invalid', 'cursor']);
  expect(announced()).toBe('Martes 1ª: casilla no válida.');
  await userEvent.keyboard('{ArrowLeft}{ArrowDown}');
  expect(marks('cell-0-1')).toEqual(['valid', 'cursor']);
  expect(announced()).toBe('Lunes 2ª: casilla válida.');
  await userEvent.keyboard('{ArrowUp}{ArrowDown}');
  expect(puts(fetch)).toEqual([]);

  await userEvent.keyboard('{Enter}');
  await at('Lunes 2ª');
  expect(puts(fetch)).toEqual(['{"day":0,"period":1,"roomId":"LAB1"}']);
  expect(announced()).toBe('Matemáticas movida a Lunes 2ª.');
  expect(marked()).toHaveLength(0);
  expect(globalThis.document.activeElement).toBe(await at('Lunes 2ª'));
});

it('cancels a picked up session with Escape or by leaving it', async () => {
  const { fetch } = await openWithMoves({ [targetsPath]: targets });
  const card = await at('Lunes 1ª');
  card.focus();

  await userEvent.keyboard('{Enter}{ArrowDown}{Escape}');
  expect(announced()).toBe('Movimiento cancelado.');
  expect(marked()).toHaveLength(0);

  await userEvent.keyboard('{Enter}{ArrowDown}');
  await userEvent.tab();
  expect(announced()).toBe('Movimiento cancelado.');
  expect(marked()).toHaveLength(0);
  expect(puts(fetch)).toEqual([]);
});

it('does not pick up a session with a mouse click', async () => {
  await openWithMoves();
  await userEvent.click(await at('Lunes 1ª'));
  expect(marked()).toHaveLength(0);
  expect(announced()).toBe('');
});

it.each([
  ['pinned session', { 'GET /api/problems/p1': pinned }],
  ['saved version', { 'GET /api/timetables/tt1': { body: { ...timetable, name: 'Borrador' } } }],
])('does not pick up a %s', async (_, routes) => {
  const { fetch } = await openWithMoves(routes);
  (await at('Lunes 1ª')).focus();
  await userEvent.keyboard('{Enter}{ArrowDown}{Enter}');

  expect(marked()).toHaveLength(0);
  expect(announced()).toBe('');
  expect(fetch.mock.calls.some(([path]) => path.endsWith('/targets'))).toBe(false);
});

it('shows the detail when the targets cannot be loaded and still lets the session move', async () => {
  const { fetch } = await openWithMoves({ [targetsPath]: { status: 500, body: { detail: 'Error interno.' } } });
  (await at('Lunes 1ª')).focus();
  await userEvent.keyboard('{Enter}');
  expect((await screen.findByRole('alert')).textContent).toBe('Error interno.');

  await userEvent.keyboard('{ArrowDown}{Enter}');
  await at('Lunes 2ª');
  expect(puts(fetch)).toEqual([monday2]);
});
