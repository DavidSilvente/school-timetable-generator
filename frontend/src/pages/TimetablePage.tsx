import { useCallback, useState } from 'react';
import {
  getProblem,
  getTimetable,
  moveSession,
  pinSession,
  startRegeneration,
  unpinSession,
  type ProblemDocument,
  type SlotRef,
  type SoftConstraint,
  type Timetable,
} from '../api';
import { describeViolation, softLabels } from '../conflicts';
import { entities, placeSessions, sessionKey, type Card, type View } from '../timetable';
import { errorText, useLoad } from '../useLoad';
import { SolveForm } from './SolveForm';
import { TimetableGrid } from './TimetableGrid';

const viewLabels: Record<View, string> = { group: 'Grupo', teacher: 'Profesor', room: 'Aula' };

async function load(timetableId: string) {
  const timetable = await getTimetable(timetableId);
  return { timetable, problem: await getProblem(timetable.problemId) };
}

function Origin({ timetable, document }: { timetable: Timetable; document: ProblemDocument }) {
  if (!timetable.basedOn) return null;
  const weight = document.weights?.changes ?? 1;
  // A zero weight hides how many Sessions changed.
  const changed = weight === 0 ? undefined : timetable.report.softScore.byConstraint.CHANGES / weight;
  return (
    <p>
      Regenerado a partir de <a href={`#/timetables/${timetable.basedOn}`}>horario anterior</a>
      {changed !== undefined && ` · ${changed} ${changed === 1 ? 'sesión cambiada' : 'sesiones cambiadas'}`}
    </p>
  );
}

export function TimetablePage({ timetableId }: { timetableId: string }) {
  const { data, error: loadError, setData } = useLoad(useCallback(() => load(timetableId), [timetableId]));
  const [view, setView] = useState<View>('group');
  const [selected, setSelected] = useState<string>();
  const [actionError, setActionError] = useState<string>();

  if (!data) return loadError ? <p role="alert">{loadError}</p> : <p role="status">Cargando…</p>;

  const { timetable, problem } = data;
  const { document } = problem;
  const options = entities(document, view);
  const entityId = selected ?? options[0]?.id ?? '';
  const { cards, lanes } = placeSessions(document, timetable.assignments, view, entityId);
  const { violations, softScore } = timetable.report;
  const conflicts = new Set(violations.flatMap((v) => v.sessions.map(sessionKey)));
  const pinned = new Set((document.pins ?? []).map(sessionKey));

  async function move(card: Card, target: SlotRef) {
    setActionError(undefined);
    try {
      const updated = await moveSession(timetableId, card, { ...target, roomId: card.roomId });
      setData({ problem, timetable: updated });
    } catch (error) {
      setActionError(errorText(error));
    }
  }

  async function togglePin(card: Card) {
    setActionError(undefined);
    try {
      if (pinned.has(sessionKey(card))) {
        await unpinSession(problem.id, card.lessonId, card.index);
      } else {
        const { day, period, roomId } = card;
        await pinSession(problem.id, card.lessonId, card.index, { day, period, roomId });
      }
      // The report depends on the Problem's Pins too.
      setData(await load(timetableId));
    } catch (error) {
      setActionError(errorText(error));
    }
  }

  return (
    <>
      <p>
        <a href={`#/problems/${problem.id}`}>← {problem.name}</a>
      </p>
      <h1>Horario</h1>
      <Origin timetable={timetable} document={document} />
      <SolveForm
        document={document}
        submitLabel="Regenerar"
        busyLabel="Regenerando…"
        start={(timeLimitSeconds) => startRegeneration(timetableId, timeLimitSeconds)}
      />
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
      {actionError && <p role="alert">{actionError}</p>}
      <TimetableGrid
        grid={document.grid}
        cards={cards}
        lanes={lanes}
        conflicts={conflicts}
        pinned={pinned}
        showStudentSets={view !== 'group'}
        onMove={(card, target) => void move(card, target)}
        onTogglePin={(card) => void togglePin(card)}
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
