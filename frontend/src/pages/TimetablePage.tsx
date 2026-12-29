import { useCallback, useRef, useState } from 'react';
import {
  exportCsvPath,
  getProblem,
  getTimetable,
  moveSession,
  pinSession,
  startRegeneration,
  unpinSession,
  type Penalty,
  type ProblemDocument,
  type SessionRef,
  type SlotRef,
  type Timetable,
} from '../api';
import { describeViolation } from '../conflicts';
import { emptyHistory, record, redone, undone, type Position } from '../history';
import { entities, placeSessions, sessionKey, type Card, type View } from '../timetable';
import { errorText, useLoad } from '../useLoad';
import { HistoryButtons } from './HistoryButtons';
import { SaveVersionForm } from './SaveVersionForm';
import { penaltyKey, ScorePanel } from './ScorePanel';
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
  const [history, setHistory] = useState(emptyHistory);
  // The Penalty whose Sessions are highlighted in the grid.
  const [chosen, setChosen] = useState<string>();
  // Overlapping moves would be sent from a stale history.
  const moving = useRef(false);

  if (!data) return loadError ? <p role="alert">{loadError}</p> : <p role="status">Cargando…</p>;

  const { timetable, problem } = data;
  const { document } = problem;
  const options = entities(document, view);
  const entityId = selected ?? options[0]?.id ?? '';
  const { cards, lanes } = placeSessions(document, timetable.assignments, view, entityId);
  const { violations, softScore } = timetable.report;
  const conflicts = new Set(violations.flatMap((v) => v.sessions.map(sessionKey)));
  const pinned = new Set((document.pins ?? []).map(sessionKey));

  const causing = softScore.penalties.find((penalty) => penaltyKey(penalty) === chosen);
  const highlighted = new Set(causing?.sessions.map(sessionKey));

  const version = timetable.name;

  function choose(penalty: Penalty) {
    const key = penaltyKey(penalty);
    if (key === chosen) {
      setChosen(undefined);
      return;
    }
    setChosen(key);
    const shown = new Set(cards.map(sessionKey));
    if (penalty.sessions.every((session) => shown.has(sessionKey(session)))) return;
    // A Lesson or Session Penalty names no Teacher or Class group, so the view stays.
    if (penalty.entityKind === 'TEACHER' || penalty.entityKind === 'CLASS_GROUP') {
      setView(penalty.entityKind === 'TEACHER' ? 'teacher' : 'group');
      setSelected(penalty.entityId);
    }
  }

  async function send(session: SessionRef, position: Position, onSuccess: () => void) {
    if (moving.current) return;
    moving.current = true;
    setActionError(undefined);
    setChosen(undefined);
    try {
      const updated = await moveSession(timetableId, session, position);
      setData({ problem, timetable: updated });
      onSuccess();
    } catch (error) {
      setActionError(errorText(error));
    }
    moving.current = false;
  }

  function move({ lessonId, index, day, period, roomId }: Card, target: SlotRef) {
    const session = { lessonId, index };
    const to = { ...target, roomId };
    void send(session, to, () => {
      setHistory((current) => record(current, { session, from: { day, period, roomId }, to }));
    });
  }

  function undo() {
    const last = history.undo.at(-1);
    if (!last) return;
    void send(last.session, last.from, () => {
      setHistory(undone);
    });
  }

  function redo() {
    const next = history.redo.at(-1);
    if (!next) return;
    void send(next.session, next.to, () => {
      setHistory(redone);
    });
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
      <h1>{version === null ? 'Horario' : `Versión «${version}»`}</h1>
      {version !== null && <p>Solo lectura.</p>}
      <Origin timetable={timetable} document={document} />
      <SolveForm
        document={document}
        submitLabel="Regenerar"
        busyLabel="Regenerando…"
        start={(timeLimitSeconds) => {
          setChosen(undefined);
          return startRegeneration(timetableId, timeLimitSeconds);
        }}
      />
      <p>
        <a href={exportCsvPath(timetableId)} download>
          Exportar CSV
        </a>
      </p>
      {version === null && (
        <SaveVersionForm
          timetableId={timetableId}
          onSave={() => {
            setChosen(undefined);
          }}
        />
      )}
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
      {version === null && (
        <HistoryButtons canUndo={history.undo.length > 0} canRedo={history.redo.length > 0} onUndo={undo} onRedo={redo} />
      )}
      {actionError && <p role="alert">{actionError}</p>}
      <TimetableGrid
        grid={document.grid}
        cards={cards}
        lanes={lanes}
        conflicts={conflicts}
        pinned={pinned}
        highlighted={highlighted}
        showStudentSets={view !== 'group'}
        readOnly={version !== null}
        onMove={move}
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
        <ScorePanel document={document} softScore={softScore} chosen={chosen} onChoose={choose} />
      </div>
    </>
  );
}
