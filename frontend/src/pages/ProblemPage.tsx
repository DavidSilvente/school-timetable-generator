import { useCallback } from 'react';
import { getProblem, listTimetables, startSolve, type SolveStatus } from '../api';
import { formatDate } from '../format';
import { useLoad } from '../useLoad';
import { SolveForm } from './SolveForm';

const statusLabels: Record<SolveStatus, string> = {
  OPTIMAL: 'Óptimo',
  FEASIBLE: 'Válido',
  INFEASIBLE: 'Sin solución',
  UNKNOWN: 'Sin resultado',
};

export function ProblemPage({ problemId }: { problemId: string }) {
  const problem = useLoad(useCallback(() => getProblem(problemId), [problemId]));
  const timetables = useLoad(useCallback(() => listTimetables(problemId), [problemId]));
  const error = problem.error ?? timetables.error;
  return (
    <>
      <h1>{problem.data?.name ?? 'Problema'}</h1>
      {problem.data && (
        <SolveForm
          submitLabel="Generar horario"
          busyLabel="Generando…"
          start={(timeLimitSeconds) => startSolve(problemId, timeLimitSeconds)}
        />
      )}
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
