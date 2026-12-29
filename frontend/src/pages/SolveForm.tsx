import { useEffect, useState, type SyntheticEvent } from 'react';
import { watchSolve } from '../api';
import { errorText } from '../useLoad';

const noTimetable = {
  INFEASIBLE: 'No existe ningún horario que cumpla todas las restricciones obligatorias.',
  UNKNOWN: 'No se ha encontrado un horario en el tiempo límite. Pruebe con más segundos.',
};

interface Props {
  submitLabel: string;
  busyLabel: string;
  start: (timeLimitSeconds: number) => Promise<{ solveId: string }>;
}

/** Starts a solve with a time limit and opens the timetable it produces. */
export function SolveForm({ submitLabel, busyLabel, start }: Props) {
  const [timeLimit, setTimeLimit] = useState('10');
  const [solving, setSolving] = useState(false);
  const [solveId, setSolveId] = useState<string>();
  const [message, setMessage] = useState<string>();

  useEffect(() => {
    if (!solveId) return;
    return watchSolve(solveId, (event) => {
      setSolving(false);
      if (event.type === 'failed') {
        setMessage(event.detail);
      } else if (event.timetableId) {
        window.location.hash = `#/timetables/${event.timetableId}`;
      } else {
        setMessage(noTimetable[event.status === 'INFEASIBLE' ? 'INFEASIBLE' : 'UNKNOWN']);
      }
    });
  }, [solveId]);

  async function submit(event: SyntheticEvent) {
    event.preventDefault();
    setSolving(true);
    setMessage(undefined);
    try {
      setSolveId((await start(Number(timeLimit))).solveId);
    } catch (error) {
      setSolving(false);
      setMessage(errorText(error));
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
      {solving && <p role="status">{busyLabel}</p>}
      {message && <p role="alert">{message}</p>}
    </>
  );
}
