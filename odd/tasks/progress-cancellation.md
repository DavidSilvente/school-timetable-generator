# Progress and cancellation of solves

Branch `feat/progress-cancellation` from `main` (c35405d). MVP iteration for PRD FR-6. Today a solve or regeneration runs on `SolveService`'s single-thread executor and `GET /api/solves/{solveId}/events` sends one final event (`finished` or `failed`); the UI only shows "Generando horario…"/"Regenerando…".

## Specs

- S1 FR-6 verbatim: "The engine emits improving solutions while solving and can be stopped on demand." AC verbatim: "cancelling returns the best solution found so far."
- S2 Progress, user choice verbatim: "Penalización y tiempo de la mejor solución (Recomendado)" — "Eventos SSE 'progress' con penalización, nº de soluciones y segundos; el horario se guarda solo al terminar o detener." Preview chosen verbatim:
  ```
  Generando horario…
  Mejor solución: penalización 1240 (3 soluciones, 4 s)
  [Detener]
  ```
- S3 Stop, user choice verbatim: "Se guarda y se abre como cualquier resultado (Recomendado)" — "Se guarda como horario FEASIBLE y se navega a él, igual que al terminar. Sin solución aún: «Se detuvo antes de encontrar un horario.»"
- S4 Scope, user choice verbatim: "Sí, generar y regenerar (Recomendado)" — "Ambos usan el mismo SolveForm y el mismo SolveService; regenerar en modo cambios-primero informa la penalización ponderada."
- S5 Engine (framework-free, ADR-0002; no solver types leak into the model or verifier):
  - A solve can take a progress listener and a cancellation handle; `Solver.solve(Problem, SolveOptions)` keeps its behaviour (no listener, never cancelled). The cancellation handle is thread-safe: `cancel()` may be called from any thread, before, during or after the solve, any number of times.
  - Progress: each time the best complete Timetable so far changes, the listener receives `(objective, solutions, elapsed)`: the weighted S1–S4 sum of that Timetable (`docs/formalization.md`), the count of such improvements so far (1, 2, …) and the time since the solve started. The greedy warm-start Timetable counts as the first improvement when it is adopted. In changes-first mode (regeneration) "best" follows the lexicographic order (changes, then weighted sum) and the reported objective is still the weighted sum, so it may rise. The listener runs on the solving thread; a listener that throws does not lose the solve.
  - Cancellation stops the search promptly (CP-SAT `stopSearch`), skips any later phase (phase 2 of changes-first, CP-SAT after the greedy start) and returns the best Timetable found so far: the one of the last progress event, with status `FEASIBLE` (`OPTIMAL` only if it was already proved), or `UNKNOWN` without a Timetable when none was found. Cancelled before the solve starts: `UNKNOWN` at once, no greedy run. A cancelled solve never reports `INFEASIBLE` unless it was proved. Pinned Sessions never move (FR-5 AC still holds after a cancel).
  - Without cancellation the result is as today; when it carries a Timetable, its objective equals the last progress event's.
- S6 API:
  - `GET /api/solves/{solveId}/events` sends zero or more `progress` events, then exactly one final event (`finished` or `failed`), then completes. `progress` data: `{"objective": 1240, "solutions": 3, "elapsedMillis": 4012}`. A subscriber that connects while the solve runs first receives the latest `progress` (if any), then the later ones; one that connects after the end receives the latest `progress` (if any) and the final event. Several subscribers may watch the same solve.
  - `finished` data gains `"cancelled": true|false` (true exactly when the cancellation arrived before the solve ended). A cancelled solve with a Timetable stores it like any other (`solverStatus` `FEASIBLE`, or `OPTIMAL` if proved, same `basedOn` rules) and `finished` carries its `timetableId`; without one, `timetableId` is null and `status` `UNKNOWN`. No diagnosis runs for a cancelled solve.
  - `POST /api/solves/{solveId}/cancellation` (no body) → `204` for a known solve, queued, running or already finished (idempotent; no effect after the end); `404` Spanish Problem Details "No existe la resolución {solveId}." for an unknown one. A queued solve cancelled before it starts finishes with `UNKNOWN`, `cancelled: true`, without running the solver. Applies to solves and regenerations alike (S4).
  - Non-goal: cancelling the infeasibility diagnosis (FR-4) once the solver proved `INFEASIBLE`; it keeps its 10 s limit.
- S7 UI (Spanish), in `SolveForm` for "Generar horario" and "Regenerar" (S4):
  - While solving: the existing busy line (`role="status"`) plus, after the first `progress`, "Mejor solución: penalización {objective} ({solutions} soluciones, {s} s)" with "1 solución" in the singular and `s` = whole seconds of `elapsedMillis`, rounded down. A button "Detener" (`type="button"`) sends the cancellation; after the click it shows "Deteniendo…" and is disabled until the final event.
  - On `finished` with a `timetableId` (cancelled or not): navigate to the Timetable as today. Cancelled without a Timetable: `role="alert"` "Se detuvo antes de encontrar un horario." A failed cancellation request shows its error (`role="alert"`), re-enables "Detener" and keeps watching the solve.
- S8 Tests:
  - Engine: progress objectives never rise in plain mode and the last one equals the result's objective; solutions count 1, 2, …; cancel from the listener at the first progress returns a Timetable with that objective, valid for the verifier (no hard violation), well before the time limit; cancel before the solve → `UNKNOWN` without Timetable; cancel during a regeneration keeps pinned Sessions in place and skips phase 2; a throwing listener does not lose the result; `cancel()` from another thread while CP-SAT runs returns promptly with the best so far.
  - API: the event stream of a solve has `progress` events (shape above) before `finished` with `cancelled: false`; cancellation `204` on running, queued and finished solves, `404` unknown; a cancelled solve stores and returns its Timetable (`finished.cancelled: true`, `timetableId` readable through `GET /api/timetables/{id}`); a queued solve cancelled before it starts finishes `UNKNOWN`, cancelled, without Timetable; a late subscriber receives the latest progress and the final event.
  - Vitest: progress line (plural, singular, seconds rounded down), "Detener" sends the cancellation and shows "Deteniendo…", navigation after a cancelled `finished` with Timetable, the alert without Timetable, failed cancellation re-enables the button, the same in "Regenerar".
  - Docs: GLOSSARY entry for the cancellation/progress terms if the glossary defines solve terms; README status line for FR-6.

Non-goals: live grid preview (S2 alternative not chosen), cancelling the diagnosis, persisting progress, cancelling on page close.

## Tasks

- T1 S1, S4–S6, S8 backend (engine, web, app tests, GLOSSARY, README). Route: worker, background, parallel with T2. Risk: item 4 (cancellation and SSE emitters across threads). Commit: `feat(engine,app): report solve progress and cancel solves`
- T2 S2–S4, S7, S8 frontend against S6. Route: worker, background, parallel with T1. Commit: `feat(frontend): show solve progress and stop solves`
- T3 Independent verification of T1 (item 4), browser check of S7 on Compose. Route: `gentle-ai-verify` + parent. Commit: docs evidence.

## Log

- L1 (user): "vamos con la FR-6".
- L2 (user answers): progress "Penalización y tiempo de la mejor solución (Recomendado)"; stop "Se guarda y se abre como cualquier resultado (Recomendado)"; scope "Sí, generar y regenerar (Recomendado)".
- L3 Decisions (agent): the web layer knows it requested the cancellation, so `SolveResult` needs no cancelled flag unless the engine worker finds one necessary; workers do not commit (shared worktree, parallel writers), the parent commits each unit; Engram mirror unavailable in this session (no memory tools); `gentle-ai` CLI not on PATH here, RDD state read through the review tools.
