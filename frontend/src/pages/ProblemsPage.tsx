import { useState, type ChangeEvent, type SyntheticEvent } from 'react';
import { importCsvProblem, importProblem, listProblems } from '../api';
import { formatDate } from '../format';
import { errorText, useLoad } from '../useLoad';

export function ProblemsPage() {
  const { data: problems, error: loadError, setData } = useLoad(listProblems);
  const [importError, setImportError] = useState<string>();

  const [csvFiles, setCsvFiles] = useState<{ files: File[]; input: HTMLInputElement }>();
  const [name, setName] = useState('');
  const [sending, setSending] = useState(false);

  async function send(input: HTMLInputElement, request: () => Promise<unknown>) {
    setSending(true);
    try {
      await request();
      setName('');
      setData(await listProblems());
    } catch (error) {
      setImportError(errorText(error));
    }
    // Lets the same files be chosen again after correcting them.
    input.value = '';
    setCsvFiles(undefined);
    setSending(false);
  }

  function choose(event: ChangeEvent<HTMLInputElement>) {
    const input = event.currentTarget;
    const files = [...(input.files ?? [])];
    const [first] = files;
    setImportError(undefined);
    setCsvFiles(undefined);
    // A cancelled file dialog leaves the input empty.
    if (!first) return;
    const named = (extension: string) => (file: File) => file.name.toLowerCase().endsWith(extension);
    if (files.every(named('.csv'))) {
      setCsvFiles({ files, input });
    } else if (files.length === 1) {
      void send(input, () => importProblem(first));
    } else {
      setImportError('Elige un archivo JSON o varios archivos CSV.');
      input.value = '';
    }
  }

  function submit(event: SyntheticEvent) {
    event.preventDefault();
    if (!csvFiles) return;
    setImportError(undefined);
    void send(csvFiles.input, () => importCsvProblem(name, csvFiles.files));
  }

  const error = importError ?? loadError;
  return (
    <>
      <h1>Problemas</h1>
      <label className="import">
        Importar problema (.json o .csv)
        <input type="file" accept=".json,.csv" multiple onChange={choose} />
      </label>
      {csvFiles && (
        <form onSubmit={submit}>
          <label>
            Nombre del problema
            <input
              type="text"
              required
              value={name}
              onChange={(event) => {
                setName(event.target.value);
              }}
            />
          </label>
          <button type="submit" disabled={sending}>
            Importar
          </button>
        </form>
      )}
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
