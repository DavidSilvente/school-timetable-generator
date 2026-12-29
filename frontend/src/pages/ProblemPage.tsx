import { useCallback, useEffect, useState, type SyntheticEvent } from 'react';
import { getProblem, listTimetables, startSolve, watchSolve, type SolveStatus } from '../api';
import { formatDate } from '../format';
import { errorText, useLoad } from '../useLoad';

const statusLabels: Record<SolveStatus, string> = {
  OPTIMAL: 'Óptimo',
  FEASIBLE: 'Válido',
  INFEASIBLE: 'Sin solución',
  UNKNOWN: 'Sin resultado',
};

const noTimetable = {
  INFEASIBLE: 'No existe ningún horario que cumpla todas las restricciones obligatorias.',
  UNKNOWN: 'No se ha encontrado un horario en el tiempo límite. Pruebe con más segundos.',
};

export function ProblemPage({ problemId }: { problemId: string }) {
  const problem = useLoad(useCallback(() => getProblem(problemId), [problemId]));
  const timetables = useLoad(useCallback(() => listTimetables(problemId), [problemId]));
  const [timeLimit, setTimeLimit] = useState('10');
  const [solving, setSolving] = useState(false);
  const [solveId, setSolveId] = useState<string>();
  const [message, setMessage] = useState<string>();

  useEffect(() => {
    if (!solveId) return;
    return watchSolve(solveId, (event) => {
      setSolving(false);
      if (event.type === 'failed') {
        setMessage(`No se ha podido generar el horario: ${event.detail}`);
      } else if (event.timetableId) {
        window.location.hash = `#/timetables/${event.timetableId}`;
      } else {
        setMessage(noTimetable[event.status === 'INFEASIBLE' ? 'INFEASIBLE' : 'UNKNOWN']);
      }
    });
  }, [solveId]);

  async function generate(event: SyntheticEvent) {
    event.preventDefault();
    setSolving(true);
    setMessage(undefined);
    try {
      setSolveId((await startSolve(problemId, Number(timeLimit))).solveId);
    } catch (error) {
      setSolving(false);
      setMessage(errorText(error));
    }
  }

  const error = message ?? problem.error ?? timetables.error;
  return (
    <>
      <h1>{problem.data?.name ?? 'Problema'}</h1>
      {problem.data && (
        <form onSubmit={(event) => void generate(event)}>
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
            Generar horario
          </button>
        </form>
      )}
      {solving && <p role="status">Generando…</p>}
      {error && <p role="alert">{error}</p>}
      <h2>Horarios generados</h2>
      {timetables.data?.length === 0 && <p>Todavía no hay horarios.</p>}
      <ul>
        {timetables.data?.map((timetable) => (
          <li key={timetable.id}>
            <a href={`#/timetables/${timetable.id}`}>Horario del {formatDate(timetable.createdAt)}</a>{' '}
            <small>{statusLabels[timetable.solverStatus]}</small>
          </li>
        ))}
      </ul>
    </>
  );
}
