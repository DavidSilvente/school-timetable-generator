import type { Assignment, SessionRef } from './api';

export type Position = Omit<Assignment, keyof SessionRef>;

export interface Move {
  session: SessionRef;
  from: Position;
  to: Position;
}

export interface History {
  undo: Move[];
  redo: Move[];
}

export const emptyHistory: History = { undo: [], redo: [] };

export const record = (history: History, move: Move): History => ({ undo: [...history.undo, move], redo: [] });

export const undone = ({ undo, redo }: History): History => ({
  undo: undo.slice(0, -1),
  redo: [...redo, ...undo.slice(-1)],
});

export const redone = ({ undo, redo }: History): History => ({
  undo: [...undo, ...redo.slice(-1)],
  redo: redo.slice(0, -1),
});
