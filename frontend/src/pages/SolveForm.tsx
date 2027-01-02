import { useEffect, useState, type SyntheticEvent } from 'react';
import {
  ApiError,
  cancelSolve,
  watchSolve,
  type Conflict,
  type Finding,
  type ProblemDocument,
  type Progress,
} from '../api';
import { describeConflictGroup, describeFinding } from '../conflicts';
import { errorText } from '../useLoad';

const noTimetable = {
  INFEASIBLE: 'No existe ningún horario que cumpla todas las restricciones obligatorias.',
  UNKNOWN: 'No se ha encontrado un horario en el tiempo límite. Pruebe con más segundos.',
};

type Outcome = { message: string } | { findings: Finding[] } | { conflict: Conflict };

function OutcomeAlert({ outcome, document }: { outcome: Outcome; document: ProblemDocument }) {
  if ('message' in outcome) return <p role="alert">{outcome.message}</p>;
  const [title, lines] =
    'findings' in outcome
      ? ['No se puede generar el horario:', outcome.findings.map((f) => describeFinding(document, f))]
      : [
          `${noTimetable.INFEASIBLE} Estas restricciones no se pueden cumplir a la vez:`,
          outcome.conflict.groups.map((g) => describeConflictGroup(document, g)),
        ];
  return (
    <div role="alert">
      <p>{title}</p>
      <ul>
        {lines.map((line, index) => (
          <li key={index}>{line}</li>
        ))}
      </ul>
      {'conflict' in outcome && !outcome.conflict.minimal && <p>(puede no ser el conjunto mínimo)</p>}
    </div>
  );
}

function progressLine({ objective, solutions, elapsedMillis }: Progress) {
  const count = `${solutions} ${solutions === 1 ? 'solución' : 'soluciones'}`;
  return `Mejor solución: penalización ${objective} (${count}, ${Math.floor(elapsedMillis / 1000)} s)`;
}

interface Props {
  document: ProblemDocument;
  submitLabel: string;
  busyLabel: string;
  start: (timeLimitSeconds: number) => Promise<{ solveId: string }>;
}

/** Starts a solve with a time limit and opens the timetable it produces. */
export function SolveForm({ document, submitLabel, busyLabel, start }: Props) {
  const [timeLimit, setTimeLimit] = useState('120');
  const [solving, setSolving] = useState(false);
  const [solveId, setSolveId] = useState<string>();
  const [outcome, setOutcome] = useState<Outcome>();
  const [progress, setProgress] = useState<Progress>();
  const [stopping, setStopping] = useState(false);
  const [stopError, setStopError] = useState<string>();

  useEffect(() => {
    if (!solveId) return;
    return watchSolve(solveId, (event) => {
      if (event.type === 'progress') {
        setProgress(event);
        return;
      }
      setSolving(false);
      if (event.type === 'failed') {
        setOutcome({ message: event.detail });
      } else if (event.timetableId) {
        window.location.hash = `#/timetables/${event.timetableId}`;
      } else if (event.cancelled) {
        setOutcome({ message: 'Se detuvo antes de encontrar un horario.' });
      } else if (event.status === 'INFEASIBLE' && event.conflict) {
        setOutcome({ conflict: event.conflict });
      } else {
        setOutcome({ message: noTimetable[event.status === 'INFEASIBLE' ? 'INFEASIBLE' : 'UNKNOWN'] });
      }
    });
  }, [solveId]);

  async function submit(event: SyntheticEvent) {
    event.preventDefault();
    setSolving(true);
    setOutcome(undefined);
    setSolveId(undefined);
    setProgress(undefined);
    setStopping(false);
    setStopError(undefined);
    try {
      setSolveId((await start(Number(timeLimit))).solveId);
    } catch (error) {
      setSolving(false);
      const findings = error instanceof ApiError ? error.findings : undefined;
      setOutcome(findings ? { findings } : { message: errorText(error) });
    }
  }

  async function stop(id: string) {
    setStopping(true);
    setStopError(undefined);
    try {
      await cancelSolve(id);
    } catch (error) {
      setStopping(false);
      setStopError(errorText(error));
    }
  }

  return (
    <>
      <form onSubmit={(event) => void submit(event)}>
        <label>
          Tiempo límite (segundos)
          <input
            type="number"
            min={1}
            max={120}
            required
            value={timeLimit}
            onChange={(event) => {
              setTimeLimit(event.target.value);
            }}
          />
        </label>
        <button type="submit" disabled={solving}>
          {submitLabel}
        </button>
      </form>
      {solving && (
        <>
          <p role="status">{busyLabel}</p>
          {progress && <p>{progressLine(progress)}</p>}
          {solveId && (
            <button type="button" disabled={stopping} onClick={() => void stop(solveId)}>
              {stopping ? 'Deteniendo…' : 'Detener'}
            </button>
          )}
          {stopError && <p role="alert">{stopError}</p>}
        </>
      )}
      {outcome && <OutcomeAlert outcome={outcome} document={document} />}
    </>
  );
}
