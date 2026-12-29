import { useRef, useState } from 'react';
import type { Grid, SessionRef, SlotRef } from '../api';
import { gridRows, sessionKey, type Card } from '../timetable';

interface Props {
  grid: Grid;
  cards: Card[];
  lanes: number[];
  conflicts: Set<string>;
  pinned: Set<string>;
  highlighted: Set<string>;
  showStudentSets: boolean;
  readOnly: boolean;
  onMove: (card: Card, target: SlotRef) => void;
  onTogglePin: (card: Card) => void;
}

export function TimetableGrid({
  grid,
  cards,
  lanes,
  conflicts,
  pinned,
  highlighted,
  showStudentSets,
  readOnly,
  onMove,
  onTogglePin,
}: Props) {
  const dragged = useRef<SessionRef>(undefined);
  const [dragging, setDragging] = useState(false);
  const rows = gridRows(grid);
  // CSS grid lines: column 1 holds the Period labels and row 1 the Day names.
  const columns = lanes.map((_, day) => 2 + lanes.slice(0, day).reduce((sum, n) => sum + n, 0));

  function endDrag() {
    dragged.current = undefined;
    setDragging(false);
  }

  function drop(target: SlotRef) {
    const session = dragged.current;
    const card = session && cards.find((c) => sessionKey(c) === sessionKey(session));
    endDrag();
    if (card && (card.day !== target.day || card.period !== target.period)) onMove(card, target);
  }

  return (
    <div
      className={dragging ? 'grid dragging' : 'grid'}
      style={{
        gridTemplateRows: ['2rem', ...rows.map((row) => (row.kind === 'break' ? '1.75rem' : 'minmax(4.5rem, auto)'))].join(' '),
        gridTemplateColumns: `5rem ${lanes.map((n) => `repeat(${n}, minmax(${9 / n}rem, 1fr))`).join(' ')}`,
      }}
    >
      {grid.days.map((day, index) => (
        <div key={index} className="head" style={{ gridRow: 1, gridColumn: `${columns[index]} / span ${lanes[index]}` }}>
          {day}
        </div>
      ))}
      {rows.map((row, r) =>
        row.kind === 'break' ? (
          <div key={r} className="break" style={{ gridRow: r + 2, gridColumn: '1 / -1' }}>
            Recreo
          </div>
        ) : (
          [
            <div key={r} className="head" style={{ gridRow: r + 2, gridColumn: 1 }}>
              {row.label}
            </div>,
            ...grid.days.map((_, day) => (
              <div
                key={`${r}-${day}`}
                className="cell"
                data-testid={`cell-${day}-${row.period}`}
                style={{ gridRow: r + 2, gridColumn: `${columns[day]} / span ${lanes[day]}` }}
                onDragOver={(event) => {
                  event.preventDefault();
                }}
                onDrop={(event) => {
                  event.preventDefault();
                  drop({ day, period: row.period });
                }}
              />
            )),
          ]
        ),
      )}
      {cards.map((card) => {
        const conflict = conflicts.has(sessionKey(card));
        const isPinned = pinned.has(sessionKey(card));
        const pinAction = isPinned ? 'Soltar' : 'Fijar';
        const when = `${grid.days[card.day] ?? ''} ${grid.periods[card.period]?.label ?? ''}`;
        const studentSets = showStudentSets ? card.studentSets.join(', ') : null;
        const label = [
          card.subject,
          studentSets,
          card.teachers.join(', '),
          card.room,
          when,
          conflict ? 'con conflicto' : null,
          isPinned ? 'fijada' : null,
        ];
        return (
          <div
            key={sessionKey(card)}
            className="slot"
            style={{
              gridRow: `${card.row + 2} / span ${card.rowSpan}`,
              gridColumn: `${(columns[card.day] ?? 2) + card.lane} / span ${card.span}`,
            }}
          >
            <button
              type="button"
              className={[
                'card',
                conflict && 'conflict',
                isPinned && 'pinned',
                highlighted.has(sessionKey(card)) && 'highlight',
              ]
                .filter(Boolean)
                .join(' ')}
              aria-label={label.filter(Boolean).join(', ')}
              draggable={!readOnly && !isPinned}
              onDragStart={(event) => {
                // Firefox does not start a drag without data.
                event.dataTransfer.setData('text/plain', sessionKey(card));
                dragged.current = card;
                // Deferred: Chrome cancels a drag whose source changes during dragstart.
                setTimeout(() => {
                  setDragging(dragged.current !== undefined);
                });
              }}
              onDragEnd={endDrag}
            >
              <strong>{card.subject}</strong>
              {studentSets && <span>{studentSets}</span>}
              <span>{card.teachers.join(', ')}</span>
              {card.room && <span>{card.room}</span>}
              {isPinned && <small>Fijada</small>}
            </button>
            {!readOnly && (
              <button
                type="button"
                className="pin"
                aria-label={pinAction}
                title={pinAction}
                onClick={() => {
                  onTogglePin(card);
                }}
              >
                <svg viewBox="0 0 24 24" width="14" height="14" aria-hidden="true">
                  <path
                    d="M8 3h8l-1 7 3 4H6l3-4zM12 14v7"
                    fill={isPinned ? 'currentColor' : 'none'}
                    stroke="currentColor"
                    strokeWidth="2"
                    strokeLinejoin="round"
                  />
                </svg>
              </button>
            )}
          </div>
        );
      })}
    </div>
  );
}
