import { useState } from 'react';
import type { Penalty, ProblemDocument, Report, SoftConstraint } from '../api';
import { lessonName, pinName, softLabels } from '../conflicts';
import { nameOf } from '../timetable';

const units: Record<SoftConstraint, [one: string, many: string]> = {
  GAPS: ['hueco', 'huecos'],
  SPREAD: ['sesión repetida', 'sesiones repetidas'],
  UNDESIRED_SLOTS: ['periodo no deseado', 'periodos no deseados'],
  CHANGES: ['cambio', 'cambios'],
};

export const penaltyKey = ({ constraint, entityKind, entityId, day }: Penalty) =>
  JSON.stringify([constraint, entityKind, entityId, day]);

function entityName(document: ProblemDocument, { entityKind, entityId, sessions }: Penalty): string {
  switch (entityKind) {
    case 'TEACHER':
      return nameOf(document.teachers, entityId);
    case 'CLASS_GROUP':
      return nameOf(document.studentSets, entityId);
    case 'LESSON':
      return lessonName(document, entityId);
    case 'SESSION':
      return sessions[0] ? pinName(document, sessions[0]) : entityId;
  }
}

function describePenalty(document: ProblemDocument, penalty: Penalty): string {
  const { constraint, day, count, cost } = penalty;
  const [one, many] = units[constraint];
  return [
    entityName(document, penalty),
    day === null ? null : (document.grid.days[day] ?? ''),
    `${count} ${count === 1 ? one : many}`,
    cost,
  ]
    .filter((part) => part !== null)
    .join(' · ');
}

interface Props {
  document: ProblemDocument;
  softScore: Report['softScore'];
  chosen: string | undefined;
  onChoose: (penalty: Penalty) => void;
}

export function ScorePanel({ document, softScore, chosen, onChoose }: Props) {
  const [expanded, setExpanded] = useState<ReadonlySet<SoftConstraint>>(new Set());

  function toggle(constraint: SoftConstraint) {
    const next = new Set(expanded);
    if (!next.delete(constraint)) next.add(constraint);
    setExpanded(next);
  }

  return (
    <section aria-labelledby="score-title">
      <h2 id="score-title">Puntuación</h2>
      <p>Penalización {softScore.total}</p>
      <p>
        <small>Cuanto menor, mejor.</small>
      </p>
      <ul className="score">
        {(Object.keys(softLabels) as SoftConstraint[]).map((constraint) => {
          const penalties = softScore.penalties.filter((penalty) => penalty.constraint === constraint);
          const label = `${softLabels[constraint]} ${softScore.byConstraint[constraint]}`;
          const open = expanded.has(constraint);
          return (
            <li key={constraint}>
              {penalties.length === 0 ? (
                label
              ) : (
                <button
                  type="button"
                  aria-expanded={open}
                  onClick={() => {
                    toggle(constraint);
                  }}
                >
                  <span aria-hidden="true">{open ? '▾ ' : '▸ '}</span>
                  {label}
                </button>
              )}
              {open && penalties.length > 0 && (
                <ul>
                  {penalties.map((penalty) => {
                    const key = penaltyKey(penalty);
                    return (
                      <li key={key}>
                        <button
                          type="button"
                          aria-pressed={key === chosen}
                          onClick={() => {
                            onChoose(penalty);
                          }}
                        >
                          {describePenalty(document, penalty)}
                        </button>
                      </li>
                    );
                  })}
                </ul>
              )}
            </li>
          );
        })}
      </ul>
    </section>
  );
}
