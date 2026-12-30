import type { KeyboardEvent } from 'react';
import type { Grid, SlotRef, Target } from '../api';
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
  /** The Session being moved; only a keyboard move has a cursor. */
  lifted: { card: Card; cursor?: SlotRef } | undefined;
  targets: Target[] | undefined;
  onLift: (card: Card, cursor?: SlotRef) => void;
  onSteer: (cursor: SlotRef) => void;
  onDrop: (target: SlotRef) => void;
  onCancel: () => void;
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
  lifted,
  targets,
  onLift,
  onSteer,
  onDrop,
  onCancel,
  onTogglePin,
}: Props) {
  const cursor = lifted?.cursor;
  const rows = gridRows(grid);
  // CSS grid lines: column 1 holds the Period labels and row 1 the Day names.
  const columns = lanes.map((_, day) => 2 + lanes.slice(0, day).reduce((sum, n) => sum + n, 0));

  function cellClass(day: number, period: number) {
    const here = (slot: SlotRef) => slot.day === day && slot.period === period;
    const target = targets?.find(here);
    return ['cell', target && (target.valid ? 'valid' : 'invalid'), cursor && here(cursor) && 'cursor']
      .filter(Boolean)
      .join(' ');
  }

  function steer(event: KeyboardEvent, { day, period }: SlotRef) {
    if (event.key === 'Escape') {
      onCancel();
      return;
    }
    const step = {
      ArrowLeft: [-1, 0],
      ArrowRight: [1, 0],
      ArrowUp: [0, -1],
      ArrowDown: [0, 1],
    }[event.key];
    if (!step) return;
    // The arrows move the Session, not the page.
    event.preventDefault();
    const [days = 0, periods = 0] = step;
    onSteer({
      day: Math.max(0, Math.min(day + days, grid.days.length - 1)),
      period: Math.max(0, Math.min(period + periods, grid.periods.length - 1)),
    });
  }

  return (
    <div
      className={['grid', lifted && 'lifting', lifted && !cursor && 'dragging'].filter(Boolean).join(' ')}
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
                className={cellClass(day, row.period)}
                data-testid={`cell-${day}-${row.period}`}
                style={{ gridRow: r + 2, gridColumn: `${columns[day]} / span ${lanes[day]}` }}
                onDragOver={(event) => {
                  event.preventDefault();
                }}
                onDrop={(event) => {
                  event.preventDefault();
                  onDrop({ day, period: row.period });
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
        const movable = !readOnly && !isPinned;
        const isLifted = lifted !== undefined && sessionKey(lifted.card) === sessionKey(card);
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
            className={isLifted ? 'slot lifted' : 'slot'}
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
              draggable={movable}
              onDragStart={(event) => {
                // Firefox does not start a drag without data.
                event.dataTransfer.setData('text/plain', sessionKey(card));
                onLift(card);
              }}
              onDragEnd={onCancel}
              onClick={(event) => {
                // Detail 0 is Enter, Space or assistive technology, never the mouse.
                if (!movable || event.detail !== 0) return;
                if (isLifted && cursor) onDrop(cursor);
                else onLift(card, { day: card.day, period: card.period });
              }}
              onKeyDown={(event) => {
                if (isLifted && cursor) steer(event, cursor);
              }}
              onBlur={() => {
                if (isLifted && cursor) onCancel();
              }}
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
