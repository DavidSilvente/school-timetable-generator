import { useEffect, useState } from 'react';
import { ApiError } from './api';

export const errorText = (error: unknown) =>
  error instanceof ApiError ? error.message : 'No se ha podido conectar con el servidor.';

/** Loads once per `load` identity; `load` must be stable. */
export function useLoad<T>(load: () => Promise<T>) {
  const [state, setState] = useState<{ data?: T; error?: string }>({});
  useEffect(() => {
    load().then(
      (data) => {
        setState({ data });
      },
      (error: unknown) => {
        setState({ error: errorText(error) });
      },
    );
  }, [load]);
  const setData = (data: T) => {
    setState({ data });
  };
  return { ...state, setData };
}
