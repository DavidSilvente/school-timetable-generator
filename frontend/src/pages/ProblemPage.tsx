import { useCallback } from 'react';
import { getChecks, getProblem, listTimetables, startSolve, type SolveStatus } from '../api';
import { describeFinding } from '../conflicts';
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
  const checks = useLoad(useCallback(() => getChecks(problemId), [problemId]));
  const error = problem.error ?? timetables.error ?? checks.error;
  const findings = checks.data?.findings;
  const document = problem.data?.document;
  return (
    <>
      <h1>{problem.data?.name ?? 'Problema'}</h1>
      {problem.data && (
        <SolveForm
          document={problem.data.document}
          submitLabel="Generar horario"
          busyLabel="Generando…"
          start={(timeLimitSeconds) => startSolve(problemId, timeLimitSeconds)}
        />
      )}
      {error && <p role="alert">{error}</p>}
      <section aria-labelledby="checks-title">
        <h2 id="checks-title">Comprobaciones</h2>
        {findings?.length === 0 && <p>Todas las comprobaciones pasan.</p>}
        {document && findings && findings.length > 0 && (
          <ul>
            {findings.map((finding, index) => (
              <li key={index}>{describeFinding(document, finding)}</li>
            ))}
          </ul>
        )}
      </section>
      <h2>Horarios generados</h2>
      {timetables.data?.length === 0 && <p>Todavía no hay horarios.</p>}
      <ul>
        {timetables.data?.map((timetable) => (
          <li key={timetable.id}>
            <a href={`#/timetables/${timetable.id}`}>
              {timetable.name === null ? `Horario del ${formatDate(timetable.createdAt)}` : `Versión «${timetable.name}»`}
            </a>{' '}
            <small>{statusLabels[timetable.solverStatus]}</small>
          </li>
        ))}
      </ul>
    </>
  );
}
