import { act, render, screen } from '@testing-library/react';
import { expect, it } from 'vitest';
import { App } from './App';
import { fakeFetch } from './fake-fetch';
import { document } from './fixtures';

it('routes by the hash', async () => {
  fakeFetch({
    'GET /api/problems': { body: [{ id: 'p1', name: 'IES Ejemplo', createdAt: '2026-12-29T10:00:00Z' }] },
    'GET /api/problems/p1': { body: { id: 'p1', name: 'IES Ejemplo', document } },
    'GET /api/problems/p1/timetables': { body: [] },
    'GET /api/problems/p1/checks': { body: { findings: [] } },
  });
  window.location.hash = '';
  render(<App />);
  expect((await screen.findByRole('link', { name: 'IES Ejemplo' })).getAttribute('href')).toBe('#/problems/p1');

  act(() => {
    window.location.hash = '#/problems/p1';
    window.dispatchEvent(new HashChangeEvent('hashchange'));
  });

  expect(await screen.findByRole('button', { name: 'Generar horario' })).toBeDefined();
});
