import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { FakeEventSource } from '../fake-event-source';
import { fakeFetch } from '../fake-fetch';
import { document, infeasible, overload, unsolvable } from '../fixtures';
import { ProblemPage } from './ProblemPage';

beforeEach(() => {
  vi.stubGlobal('EventSource', FakeEventSource);
  window.location.hash = '#/problems/p1';
});

const pageRoutes = {
  'GET /api/problems/p1': { body: { id: 'p1', name: 'IES Ejemplo', document } },
  'GET /api/problems/p1/timetables': { body: [] },
  'GET /api/problems/p1/checks': { body: { findings: [] } },
};

async function generate() {
  const fetch = fakeFetch({
    ...pageRoutes,
    'POST /api/problems/p1/solves': { status: 202, body: { solveId: 's1' } },
  });
  render(<ProblemPage problemId="p1" />);
  await userEvent.click(await screen.findByRole('button', { name: 'Generar horario' }));
  expect(await screen.findByText('Generando…')).toBeDefined();
  expect(FakeEventSource.last.url).toBe('/api/solves/s1/events');
  expect(fetch.mock.calls.find(([, init]) => init?.method === 'POST')?.[1]?.body).toBe('{"timeLimitSeconds":10}');
}

it('opens the timetable when the solve finishes', async () => {
  await generate();
  act(() => {
    FakeEventSource.last.emit('finished', { status: 'FEASIBLE', timetableId: 'tt1' });
  });
  expect(window.location.hash).toBe('#/timetables/tt1');
  expect(FakeEventSource.last.closed).toBe(true);
});

it.each([
  ['finished', { status: 'INFEASIBLE', timetableId: null }, 'No existe ningún horario que cumpla todas las restricciones obligatorias.'],
  ['finished', { status: 'UNKNOWN', timetableId: null }, 'No se ha encontrado un horario en el tiempo límite. Pruebe con más segundos.'],
  ['failed', { detail: 'No se ha podido generar el horario.' }, 'No se ha podido generar el horario.'],
])('reports a %s event in Spanish', async (type, data, message) => {
  await generate();
  act(() => {
    FakeEventSource.last.emit(type, data);
  });
  expect(screen.getByRole('alert').textContent).toBe(message);
  expect(screen.queryByText('Generando…')).toBeNull();
});

it.each([
  [true, ''],
  [false, '(puede no ser el conjunto mínimo)'],
])('lists the conflicting constraints (minimal: %s)', async (minimal, note) => {
  await generate();
  act(() => {
    FakeEventSource.last.emit('finished', infeasible(minimal));
  });
  const alert = screen.getByRole('alert');
  expect(within(alert).getAllByRole('listitem').map((item) => item.textContent)).toEqual([
    'La disponibilidad de Ana',
    'Las 2 sesiones de Matemáticas (1º ESO A)',
  ]);
  expect(alert.textContent).toBe(
    'No existe ningún horario que cumpla todas las restricciones obligatorias. Estas restricciones no se pueden cumplir a la vez:' +
      `La disponibilidad de AnaLas 2 sesiones de Matemáticas (1º ESO A)${note}`,
  );
});

it('shows the failed checks when the solve is rejected', async () => {
  fakeFetch({ ...pageRoutes, 'POST /api/problems/p1/solves': unsolvable });
  render(<ProblemPage problemId="p1" />);
  await userEvent.click(await screen.findByRole('button', { name: 'Generar horario' }));
  const alert = await screen.findByRole('alert');
  expect(alert.textContent).toBe(
    'No se puede generar el horario:Ana tiene 32 horas de clase y solo 30 franjas disponibles.',
  );
  expect(screen.queryByText('Generando…')).toBeNull();
});

it('says that every check passes', async () => {
  fakeFetch(pageRoutes);
  render(<ProblemPage problemId="p1" />);
  const checks = screen.getByRole('region', { name: 'Comprobaciones' });
  expect(await within(checks).findByText('Todas las comprobaciones pasan.')).toBeDefined();
  expect(within(checks).queryByRole('listitem')).toBeNull();
});

it('lists the failed checks', async () => {
  fakeFetch({ ...pageRoutes, 'GET /api/problems/p1/checks': { body: { findings: [overload] } } });
  render(<ProblemPage problemId="p1" />);
  const checks = screen.getByRole('region', { name: 'Comprobaciones' });
  expect((await within(checks).findByRole('listitem')).textContent).toBe(
    'Ana tiene 32 horas de clase y solo 30 franjas disponibles.',
  );
  expect(within(checks).queryByText('Todas las comprobaciones pasan.')).toBeNull();
});

it('shows the name of a saved version in the timetable list', async () => {
  const summary = { solverStatus: 'OPTIMAL', createdAt: '2026-01-05T10:00:00Z', basedOn: null };
  fakeFetch({
    ...pageRoutes,
    'GET /api/problems/p1/timetables': {
      body: [
        { ...summary, id: 'v1', name: 'Borrador' },
        { ...summary, id: 'tt1', name: null },
      ],
    },
  });
  render(<ProblemPage problemId="p1" />);
  const version = await screen.findByRole('link', { name: 'Versión «Borrador»' });
  expect(version.getAttribute('href')).toBe('#/timetables/v1');
  expect(screen.getByRole('link', { name: /^Horario del / }).getAttribute('href')).toBe('#/timetables/tt1');
});
