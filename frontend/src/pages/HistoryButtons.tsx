import { useEffect } from 'react';

interface Props {
  canUndo: boolean;
  canRedo: boolean;
  onUndo: () => void;
  onRedo: () => void;
}

/** The undo and redo buttons and their keyboard shortcuts. */
export function HistoryButtons({ canUndo, canRedo, onUndo, onRedo }: Props) {
  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (!(event.ctrlKey || event.metaKey) || event.altKey || event.key.toLowerCase() !== 'z') return;
      // A text field keeps its own undo.
      if (event.target instanceof Element && event.target.closest('input, textarea, [contenteditable]')) return;
      event.preventDefault();
      if (event.shiftKey) onRedo();
      else onUndo();
    }
    window.addEventListener('keydown', onKeyDown);
    return () => {
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [onUndo, onRedo]);

  return (
    <p>
      <button type="button" disabled={!canUndo} onClick={onUndo}>
        Deshacer
      </button>{' '}
      <button type="button" disabled={!canRedo} onClick={onRedo}>
        Rehacer
      </button>
    </p>
  );
}
