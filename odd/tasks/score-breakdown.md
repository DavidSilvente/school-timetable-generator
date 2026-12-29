# Score breakdown (FR-11)

Branch `feat/score-breakdown` from `feat/progress-cancellation` (c25eb1c), worktree `.worktrees/score-breakdown`, run in parallel with `feat/csv-import` (FR-7) and `feat/request-limits`. Today the verifier already reports one `SoftPenalty` per constraint, entity and day (`engine/.../verifier/SoftPenalty.java:11-17`), but the API's `softScore` has only `total` and `byConstraint` (`TimetableController.java:59`, `:188-208`) and the UI shows those totals (`TimetablePage.tsx:204-211`).

## Specs

- S1 FR-11 verbatim: "Show the soft score per constraint and the sessions/entities that cause each penalty."
- S2 UI, user choice verbatim: "Restricción expandible + resaltar sesiones (Recomendado)" — "Cada restricción se despliega en filas (entidad, día, nº, coste). Al elegir una fila se resaltan en la rejilla las sesiones que la causan." Preview chosen verbatim:
  ```
  Penalización 93
  ▾ Huecos del profesorado  40
     Ana · Lunes · 2 huecos · 20
     Luis · Jueves · 2 huecos · 20
  ▸ Sesiones repetidas en el día  30
  ▸ Periodos no deseados  23
  ```
- S3 API: every `softScore` the API returns (timetable view, versions, wherever `Score` is used) keeps `total` and `byConstraint` and gains `penalties`: one entry per verifier `SoftPenalty` with a cost above 0, `{"constraint", "entityKind", "entityId", "day", "count", "cost", "sessions": [{"lessonId", "index"}]}`, ordered by constraint (the `byConstraint` order), then cost descending, then entity id and day. The sum of `cost` per constraint equals `byConstraint`, and the sum of all equals `total`. `sessions` are the Sessions that cause the penalty, per `docs/formalization.md` §4: gaps (S1) the Sessions of that Teacher or Class group on that Day; spread (S2) the Sessions of that Lesson on that Day; undesired slots (S3) the Teacher's Sessions on that Day that occupy an undesired Period; changes (S4) the changed Session. The engine keeps no solver dependency in the verifier (ADR-0002); if the sessions are best computed in the verifier, `SoftPenalty` may gain them there.
- S4 UI (Spanish), the score panel of `TimetablePage`, as the preview: the total line "Penalización {total}"; one row per constraint with its Spanish name and value, and a toggle button (`aria-expanded`, ▸/▾) when it has penalties; expanded, one row per penalty "{entidad} · {día} · {count} {unidad} · {cost}" in the API order, with the entity's display name from the Problem (Teacher name, Class group name, Lesson as subject and groups) and unit forms singular/plural ("1 hueco"/"2 huecos" and the matching ones for the other constraints; a penalty without a day omits it). A penalty row is a button (`aria-pressed`): choosing it highlights in the grid the cards of its `sessions`, with a style distinct from the conflict highlight; choosing it again or another row clears or replaces the highlight. When the highlighted Sessions are not in the current grid view, the grid switches to the view of the penalty's Teacher or Class group when it has one. Saving, moving or regenerating clears the highlight.
- S5 Tests:
  - Engine (if `SoftPenalty` changes): sessions per constraint on a small hand-built instance, one test per constraint.
  - App/web: `penalties` shape and order; per-constraint sums equal `byConstraint` and the total; the sessions of each constraint on a known timetable; a zero-weight constraint emits no penalties.
  - Vitest: the preview rows (names, units singular/plural, costs, order), expand/collapse with `aria-expanded`, choosing a row highlights exactly its sessions and toggles off, view switch for a Teacher penalty, highlight cleared after a move.
  - Docs: README status line for FR-11.

Non-goals: editing weights from the panel, explaining hard violations here (already shown as conflicts), sorting or filtering controls.

## Tasks

- T1 S1–S5 engine (if needed), web, frontend and docs. Route: worker, background, parallel with FR-7 and limits (own worktree). Risk: none expected (additive field; `total` and `byConstraint` unchanged). Commit: `feat(app,frontend): show the soft score breakdown per entity`
- T2 Verification: functional check through the public API and the browser on Compose. Route: parent. Commit: docs evidence.

## Log

- L1 (user): "lanza en paralelo FR-7, FR-11 y los límites".
- L2 (user answers): CSV "Varios CSV a la vez, uno por entidad (Recomendado)"; FR-11 "Restricción expandible + resaltar sesiones (Recomendado)"; branches "Rama+worktree por feature sobre FR-6 (Recomendado)"; limits "lo que me recomiendes".
- L3 Decisions (agent): only penalties with cost above 0 are listed; the view switch keeps the highlight reachable; workers do not commit, the parent commits; Engram mirror unavailable in this session (no memory tools).
