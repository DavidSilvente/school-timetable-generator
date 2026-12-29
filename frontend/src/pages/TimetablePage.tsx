import { useCallback, useState } from 'react';
import { getProblem, getTimetable, moveSession, type SlotRef, type SoftConstraint } from '../api';
import { describeViolation, softLabels } from '../conflicts';
import { entities, placeSessions, sessionKey, type Card, type View } from '../timetable';
import { errorText, useLoad } from '../useLoad';
import { TimetableGrid } from './TimetableGrid';

const viewLabels: Record<View, string> = { group: 'Grupo', teacher: 'Profesor', room: 'Aula' };

async function load(timetableId: string) {
  const timetable = await getTimetable(timetableId);
  return { timetable, problem: await getProblem(timetable.problemId) };
}

export function TimetablePage({ timetableId }: { timetableId: string }) {
  const { data, error: loadError, setData } = useLoad(useCallback(() => load(timetableId), [timetableId]));
  const [view, setView] = useState<View>('group');
  const [selected, setSelected] = useState<string>();
  const [moveError, setMoveError] = useState<string>();

  if (!data) return loadError ? <p role="alert">{loadError}</p> : <p role="status">Cargando…</p>;

  const { timetable, problem } = data;
  const { document } = problem;
  const options = entities(document, view);
  const entityId = selected ?? options[0]?.id ?? '';
  const { cards, lanes } = placeSessions(document, timetable.assignments, view, entityId);
  const { violations, softScore } = timetable.report;
  const conflicts = new Set(violations.flatMap((v) => v.sessions.map(sessionKey)));

  async function move(card: Card, target: SlotRef) {
    setMoveError(undefined);
    try {
      const updated = await moveSession(timetableId, card, { ...target, roomId: card.roomId });
      setData({ problem, timetable: updated });
    } catch (error) {
      setMoveError(errorText(error));
    }
  }

  return (
    <>
      <p>
        <a href={`#/problems/${problem.id}`}>← {problem.name}</a>
      </p>
      <h1>Horario</h1>
      <div className="selectors">
        <label>
          Vista
          <select
            value={view}
            onChange={(event) => {
              setView(event.target.value as View);
              setSelected(undefined);
            }}
          >
            {Object.entries(viewLabels).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label>
          {viewLabels[view]}
          <select
            value={entityId}
            onChange={(event) => {
              setSelected(event.target.value);
            }}
          >
            {options.map((option) => (
              <option key={option.id} value={option.id}>
                {option.name}
              </option>
            ))}
          </select>
        </label>
      </div>
      {moveError && <p role="alert">{moveError}</p>}
      <TimetableGrid
        grid={document.grid}
        cards={cards}
        lanes={lanes}
        conflicts={conflicts}
        showStudentSets={view !== 'group'}
        onMove={(card, target) => void move(card, target)}
      />
      <div className="panels">
        <section aria-labelledby="conflicts-title">
          <h2 id="conflicts-title">Conflictos</h2>
          {violations.length === 0 ? (
            <p>No hay conflictos.</p>
          ) : (
            <ul>
              {violations.map((violation, index) => (
                <li key={index}>{describeViolation(document, violation)}</li>
              ))}
            </ul>
          )}
        </section>
        <section aria-labelledby="score-title">
          <h2 id="score-title">Puntuación</h2>
          <p>Puntuación total: {softScore.total}</p>
          <p>
            <small>Cuanto menor, mejor.</small>
          </p>
          <ul>
            {(Object.keys(softLabels) as SoftConstraint[]).map((constraint) => (
              <li key={constraint}>
                {softLabels[constraint]}: {softScore.byConstraint[constraint]}
              </li>
            ))}
          </ul>
        </section>
      </div>
    </>
  );
}
