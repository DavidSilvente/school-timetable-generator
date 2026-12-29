import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { fakeFetch } from '../fake-fetch';
import { document } from '../fixtures';
import { ProblemPage } from './ProblemPage';

class FakeEventSource {
  static readonly CLOSED = 2;
  static last: FakeEventSource;
  readyState = 0;
  closed = false;
  private listeners = new Map<string, (event: { data: string }) => void>();
  constructor(readonly url: string) {
    FakeEventSource.last = this;
  }
  addEventListener(type: string, listener: (event: { data: string }) => void) {
    this.listeners.set(type, listener);
  }
  close() {
    this.closed = true;
  }
  emit(type: string, data: unknown) {
    this.listeners.get(type)?.({ data: JSON.stringify(data) });
  }
}

beforeEach(() => {
  vi.stubGlobal('EventSource', FakeEventSource);
  window.location.hash = '#/problems/p1';
});

async function generate() {
  const fetch = fakeFetch({
    'GET /api/problems/p1': { body: { id: 'p1', name: 'IES Ejemplo', document } },
    'GET /api/problems/p1/timetables': { body: [] },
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
  ['failed', { detail: 'El motor ha fallado.' }, 'No se ha podido generar el horario: El motor ha fallado.'],
])('reports a %s event in Spanish', async (type, data, message) => {
  await generate();
  act(() => {
    FakeEventSource.last.emit(type, data);
  });
  expect(screen.getByRole('alert').textContent).toBe(message);
  expect(screen.queryByText('Generando…')).toBeNull();
});
