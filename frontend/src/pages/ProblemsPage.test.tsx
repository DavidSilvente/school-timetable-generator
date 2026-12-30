import { fireEvent, render, screen, waitFor } from '@testing-library/react';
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

  await userEvent.upload(await screen.findByLabelText('Importar problema (.json o .csv)'), file);

  expect((await screen.findByRole('alert')).textContent).toBe('Profesor desconocido «T9» en la carga L1.');
  expect(fetch.mock.calls.find(([, init]) => init?.method === 'POST')?.[1]?.body).toBe(file);
});

const csv = (name: string) => new File(['name\n'], name, { type: 'text/csv' });

const fileInput = () => screen.findByLabelText('Importar problema (.json o .csv)');

const posts = (fetch: ReturnType<typeof fakeFetch>) =>
  fetch.mock.calls.filter(([, init]) => init?.method === 'POST').map(([, init]) => init as RequestInit);

it('accepts several .json or .csv files', async () => {
  fakeFetch({ 'GET /api/problems': { body: [] } });
  render(<ProblemsPage />);

  const input = (await fileInput()) as HTMLInputElement;

  expect(input.accept).toBe('.json,.csv');
  expect(input.multiple).toBe(true);
});

it('asks for a name and sends every CSV file with it as multipart', async () => {
  const fetch = fakeFetch({
    'GET /api/problems': { body: [] },
    'POST /api/problems': { status: 201, body: { id: 'p1', name: 'IES' } },
  });
  render(<ProblemsPage />);
  const files = [csv('days.csv'), csv('PERIODS.CSV')];

  await userEvent.upload(await fileInput(), files);
  const name = screen.getByLabelText<HTMLInputElement>('Nombre del problema');
  expect(name.required).toBe(true);
  expect(posts(fetch)).toHaveLength(0);
  await userEvent.type(name, 'IES');
  await userEvent.click(screen.getByRole('button', { name: 'Importar' }));

  await waitFor(() => {
    expect(screen.queryByLabelText('Nombre del problema')).toBeNull();
  });
  const [post] = posts(fetch);
  // The browser sets the multipart boundary itself.
  expect(post?.headers).toBeUndefined();
  const body = post?.body as FormData;
  expect(body.get('name')).toBe('IES');
  expect((body.getAll('files') as File[]).map((file) => file.name)).toEqual(['days.csv', 'PERIODS.CSV']);
});

it.each([
  ['a .json with a .csv', [new File(['{}'], 'ies.json'), csv('days.csv')]],
  ['several .json', [new File(['{}'], 'a.json'), new File(['{}'], 'b.json')]],
])('rejects %s without a request', async (_, files) => {
  const fetch = fakeFetch({ 'GET /api/problems': { body: [] } });
  render(<ProblemsPage />);

  await userEvent.upload(await fileInput(), files);

  expect((await screen.findByRole('alert')).textContent).toBe('Elige un archivo JSON o varios archivos CSV.');
  expect(screen.queryByLabelText('Nombre del problema')).toBeNull();
  expect(posts(fetch)).toHaveLength(0);
});

it('shows in Spanish why a JSON document is rejected', async () => {
  const detail = 'Carga L1: la materia «X» no existe.';
  fakeFetch({
    'GET /api/problems': { body: [] },
    'POST /api/problems': {
      status: 400,
      body: { title: 'Documento no válido', detail, code: 'LESSON_UNKNOWN_SUBJECT', params: { id: 'L1' } },
    },
  });
  render(<ProblemsPage />);

  await userEvent.upload(await fileInput(), new File(['{}'], 'ies.json'));

  expect((await screen.findByRole('alert')).textContent).toBe(detail);
});

it.each([
  [400, 'lessons.csv, línea 7: la materia «MAT2» no existe.'],
  [413, 'La petición supera el tamaño máximo de 5 MB.'],
])('shows the detail of a %i for CSV files and keeps the name', async (status, detail) => {
  fakeFetch({
    'GET /api/problems': { body: [] },
    'POST /api/problems': { status, body: { title: 'Error', detail } },
  });
  render(<ProblemsPage />);

  await userEvent.upload(await fileInput(), csv('lessons.csv'));
  await userEvent.type(screen.getByLabelText('Nombre del problema'), 'IES');
  await userEvent.click(screen.getByRole('button', { name: 'Importar' }));

  expect((await screen.findByRole('alert')).textContent).toBe(detail);
  await userEvent.upload(await fileInput(), csv('lessons.csv'));
  expect(screen.getByLabelText<HTMLInputElement>('Nombre del problema').value).toBe('IES');
  expect(screen.queryByRole('alert')).toBeNull();
});

it('forgets the chosen CSV files and any alert when the selection becomes empty', async () => {
  const fetch = fakeFetch({ 'GET /api/problems': { body: [] } });
  render(<ProblemsPage />);
  const input = await fileInput();
  const cancel = () => fireEvent.change(input, { target: { files: [] } });

  await userEvent.upload(input, csv('days.csv'));
  cancel();

  expect(screen.queryByLabelText('Nombre del problema')).toBeNull();
  expect(screen.queryByRole('button', { name: 'Importar' })).toBeNull();

  await userEvent.upload(input, [new File(['{}'], 'ies.json'), csv('days.csv')]);
  expect(screen.getByRole('alert')).toBeDefined();
  cancel();

  expect(screen.queryByRole('alert')).toBeNull();
  expect(posts(fetch)).toHaveLength(0);
});
