import { useState, type ChangeEvent } from 'react';
import { importProblem, listProblems } from '../api';
import { formatDate } from '../format';
import { errorText, useLoad } from '../useLoad';

export function ProblemsPage() {
  const { data: problems, error: loadError, setData } = useLoad(listProblems);
  const [importError, setImportError] = useState<string>();

  async function upload(event: ChangeEvent<HTMLInputElement>) {
    const input = event.currentTarget;
    const file = input.files?.[0];
    if (!file) return;
    setImportError(undefined);
    try {
      await importProblem(file);
      setData(await listProblems());
    } catch (error) {
      setImportError(errorText(error));
    } finally {
      // Lets the same file be chosen again after correcting it.
      input.value = '';
    }
  }

  const error = importError ?? loadError;
  return (
    <>
      <h1>Problemas</h1>
      <label className="import">
        Importar problema (.json)
        <input type="file" accept=".json,application/json" onChange={(event) => void upload(event)} />
      </label>
      {error && <p role="alert">{error}</p>}
      {problems?.length === 0 && <p>Todavía no hay problemas importados.</p>}
      <ul>
        {problems?.map((problem) => (
          <li key={problem.id}>
            <a href={`#/problems/${problem.id}`}>{problem.name}</a> <small>{formatDate(problem.createdAt)}</small>
          </li>
        ))}
      </ul>
    </>
  );
}
