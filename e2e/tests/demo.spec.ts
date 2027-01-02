import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { expect, test } from '@playwright/test';

const samplePath = fileURLToPath(new URL('../../samples/ies-pequeno.json', import.meta.url));

interface Sample {
  grid: { days: string[]; periods: { label: string }[] };
  teachers: { name: string; unavailable: { day: number; period: number }[] }[];
  lessons: { sessionLengths: number[] }[];
}

// The moved Session: single hours of a whole Class group, in no special Room.
const subject = 'Inglés';
const teacher = 'Ana García';
const group = '1º ESO A';

test('PRD §8 demo: import, generate, score, move, conflict, pin, regenerate, export', async ({ page }) => {
  const sample = JSON.parse(await readFile(samplePath, 'utf8')) as Sample;
  const { days, periods } = sample.grid;
  const unavailable = sample.teachers.find((t) => t.name === teacher)!.unavailable;

  const conflicts = page.getByRole('region', { name: 'Conflictos' });
  const score = page.getByRole('region', { name: 'Puntuación' });
  const cards = page.getByRole('button', { name: new RegExp(`^${subject}, ${teacher}, `) });

  await test.step('import', async () => {
    await page.goto('/');
    await expect(page.getByText('Todavía no hay problemas importados.')).toBeVisible();
    await page.getByLabel('Importar problema (.json o .csv)').setInputFiles(samplePath);
    await page.getByRole('link', { name: 'IES Pequeño' }).click();
    await expect(page.getByText('Todas las comprobaciones pasan.')).toBeVisible();
  });

  await test.step('generate', async () => {
    // The web default is 120 s; the demo keeps each solve at 10 s (playwright.config.ts).
    await page.getByLabel('Tiempo límite (segundos)').fill('10');
    await page.getByRole('button', { name: 'Generar horario' }).click();
    await expect(page.getByRole('heading', { name: 'Horario', exact: true })).toBeVisible();
    await expect(page.getByRole('combobox', { name: /^Grupo/ }).locator('option:checked')).toHaveText(group);
    await expect(cards).toHaveCount(3);
  });

  await test.step('inspect score', async () => {
    await expect(score.getByText(/^Penalización \d+$/)).toBeVisible();
    await expect(conflicts.getByText('No hay conflictos.')).toBeVisible();
  });

  // Onto another subject of the group, at an hour the teacher can attend so that the Pin is valid.
  const sourceName = (await cards.first().getAttribute('aria-label'))!;
  let target: { day: number; period: number } | undefined;
  for (const [day, dayName] of days.entries()) {
    for (const [period, { label }] of periods.entries()) {
      if (unavailable.some((slot) => slot.day === day && slot.period === period)) continue;
      const occupant = page.getByRole('button', {
        name: new RegExp(`^(Lengua|Matemáticas|Ciencias|Geografía e Historia), .*, ${RegExp.escape(`${dayName} ${label}`)}$`),
      });
      if ((await occupant.count()) > 0) {
        target = { day, period };
        break;
      }
    }
    if (target) break;
  }
  expect(target, 'a slot where the move creates a clash').toBeDefined();
  const { day, period } = target!;
  const slot = `${days[day]} ${periods[period]!.label}`;
  const movedName = `${subject}, ${teacher}, ${slot}`;
  const moved = page.getByRole('button', { name: new RegExp(`^${RegExp.escape(movedName)}(,|$)`) });
  const clash = conflicts
    .getByRole('listitem')
    .filter({ hasText: `Alumnado con dos sesiones a la vez (${group}, ${slot})` })
    .filter({ hasText: `${subject} (${group})` });

  await test.step('move a session and see the conflict', async () => {
    // Not dragTo: a card covers the cell until the drag has started, which dragTo refuses up front.
    await cards.first().hover();
    // Measured after hover(), which may scroll the page.
    const cell = (await page.getByTestId(`cell-${day}-${period}`).boundingBox())!;
    await page.mouse.down();
    const drop = [cell.x + cell.width / 2, cell.y + cell.height / 2] as const;
    await page.mouse.move(...drop, { steps: 10 });
    // A second dragover, now that the cards of the grid let the pointer through.
    await page.mouse.move(...drop);
    await page.mouse.up();
    await expect(moved).toHaveAccessibleName(`${movedName}, con conflicto`);
    await expect(page.getByRole('button', { name: sourceName, exact: true })).toHaveCount(0);
    await expect(clash).toBeVisible();
  });

  await test.step('pin', async () => {
    await moved.locator('..').getByRole('button', { name: 'Fijar' }).click();
    await expect(moved).toHaveAccessibleName(`${movedName}, con conflicto, fijada`);
    await expect(moved.locator('..').getByRole('button', { name: 'Soltar' })).toBeVisible();
  });

  await test.step('regenerate with minimal changes', async () => {
    const previous = page.url();
    await page.getByLabel('Tiempo límite (segundos)').fill('10');
    await page.getByRole('button', { name: 'Regenerar' }).click();
    await expect(page.getByText(/Regenerado a partir de horario anterior · \d+ (sesión cambiada|sesiones cambiadas)/)).toBeVisible();
    expect(page.url()).not.toBe(previous);
    await expect(moved).toHaveAccessibleName(`${movedName}, fijada`);
    await expect(conflicts.getByText('No hay conflictos.')).toBeVisible();
    await expect(score.getByText(/^Penalización \d+$/)).toBeVisible();
  });

  await test.step('export CSV', async () => {
    const downloading = page.waitForEvent('download');
    await page.getByRole('link', { name: 'Exportar CSV' }).click();
    const download = await downloading;
    const lines = (await readFile(await download.path(), 'utf8')).split('\r\n');
    const sessions = sample.lessons.reduce((total, lesson) => total + lesson.sessionLengths.length, 0);
    expect(lines[0]).toBe('﻿Día;Franja;Asignatura;Grupos;Profesores;Aula');
    expect(lines.at(-1)).toBe('');
    expect(lines.slice(1, -1)).toHaveLength(sessions);
    expect(lines).toContain(`${days[day]};${periods[period]!.label};${subject};${group};${teacher};`);
  });
});
