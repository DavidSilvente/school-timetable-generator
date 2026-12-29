import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it } from 'vitest';
import { fakeFetch } from '../fake-fetch';
import { ProblemsPage } from './ProblemsPage';

it('sends the chosen file and shows the detail of a 400', async () => {
  const fetch = fakeFetch({
    'GET /api/problems': { body: [] },
    'POST /api/problems': {
      status: 400,
      body: { title: 'Documento no válido', detail: 'Profesor desconocido «T9» en la carga L1.' },
    },
  });
  render(<ProblemsPage />);
  const file = new File(['{}'], 'ies.json', { type: 'application/json' });

  await userEvent.upload(await screen.findByLabelText('Importar problema (.json)'), file);

  expect((await screen.findByRole('alert')).textContent).toBe('Profesor desconocido «T9» en la carga L1.');
  expect(fetch.mock.calls.find(([, init]) => init?.method === 'POST')?.[1]?.body).toBe(file);
});
