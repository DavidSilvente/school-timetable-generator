import { useState, type SyntheticEvent } from 'react';
import { saveVersion, type Timetable } from '../api';
import { errorText } from '../useLoad';

export function SaveVersionForm({ timetableId, onSave }: { timetableId: string; onSave: () => void }) {
  const [name, setName] = useState('');
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState<Timetable>();
  const [error, setError] = useState<string>();

  async function submit(event: SyntheticEvent) {
    event.preventDefault();
    onSave();
    setSaving(true);
    setSaved(undefined);
    setError(undefined);
    try {
      setSaved(await saveVersion(timetableId, name));
    } catch (error) {
      setError(errorText(error));
    }
    setSaving(false);
  }

  return (
    <>
      <form onSubmit={(event) => void submit(event)}>
        <label>
          Nombre de la versión
          <input
            type="text"
            value={name}
            onChange={(event) => {
              setName(event.target.value);
            }}
          />
        </label>
        <button type="submit" disabled={saving}>
          Guardar versión
        </button>
      </form>
      {saved && (
        <p role="status">
          Versión «{saved.name}» guardada. <a href={`#/timetables/${saved.id}`}>Ver versión</a>
        </p>
      )}
      {error && <p role="alert">{error}</p>}
    </>
  );
}
