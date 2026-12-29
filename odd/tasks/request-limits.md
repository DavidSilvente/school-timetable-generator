# Request and solve limits

Branch `feat/request-limits` from `feat/progress-cancellation` (c25eb1c), worktree `.worktrees/request-limits`, run in parallel with `feat/csv-import` (FR-7) and `feat/score-breakdown` (FR-11). Left for MVP iterations in `odd/tasks/walking-skeleton.md` L6: "request and queue limits, registry purge" (native review advisories: "no request size limit on import, unbounded solve queue and registry without authentication"). Today any body size is read, `SolveService` queues every solve on one executor and keeps every solve in `solves` forever (`SolveService.java:48-51`).

## Specs

- S1 Scope, user answer verbatim: "lo que me recomiendes". Agent recommendation applied: body size limit, bounded solve queue, registry purge. Paged listings are left out (no evidence of a current need; it would change the listing contract).
- S2 Body size: a request body to `/api/**` larger than 5 MB is rejected with `413` Spanish Problem Details, `detail` "La petición supera el tamaño máximo de 5 MB.", whether it declares a `Content-Length` or is sent chunked, before the body is parsed; nothing is stored. Bodies up to 5 MB behave as today. (`feat/csv-import` uses the same message for its multipart parts.)
- S3 Bounded queue: at most 10 solves wait (queued, not yet running; the running one does not count). One more solve or regeneration request is rejected with `429` Spanish Problem Details, `detail` "Hay demasiadas resoluciones en espera. Inténtalo más tarde.", without a `solveId` and without storing anything. A solve that finishes, fails or is cancelled while queued frees its place at once. The validation order of the existing endpoints is kept (404, 400, 422 before 429).
- S4 Registry purge: a solve is forgotten 1 hour after it ends (finished, failed or cancelled). After that, `GET /api/solves/{id}/events` and `POST /api/solves/{id}/cancellation` answer as for an unknown solve (`404` "No existe la resolución {solveId}."). Running and queued solves are never purged; subscribers connected when the solve ends receive the final event as today (S6 of `odd/tasks/progress-cancellation.md` unchanged). The stored Timetable is not affected. Tests drive the time through an injected clock or scheduler, never by sleeping an hour.
- S5 UI: the `429` and `413` `detail` reach the user through the existing error paths (`role="alert"`) of "Generar horario", "Regenerar" and the import; change the frontend only if a path does not show the `detail`.
- S6 Tests:
  - App/web: 5 MB + 1 byte with `Content-Length` and chunked → `413` exact detail, problem list unchanged; exactly 5 MB accepted (or rejected only for its content); 11th queued solve → `429` exact detail, no new solve; a regeneration likewise; a cancelled queued solve frees its place; purge: an ended solve still answers within the hour and is `404` after it, a running or queued one is kept; existing FR-6 and solve tests pass.
  - Docs: README line on the limits.

Non-goals: authentication or per-client rate limiting, paged listings, configurable limits, limits on the number of entities in a Problem.

## Tasks

- T1 S1–S6 web/app (and frontend only if S5 needs it), docs. Route: worker, background, parallel with FR-7 and FR-11 (own worktree). Risk: item 2 (guards against oversized input and unbounded work) and item 4 (registry and queue shared across threads). Commit: `feat(app): limit request size, queued solves and solve retention`
- T2 Independent verification (items 2 and 4) and native review of the T1 commit. Route: `gentle-ai-verify` + parent. Commit: docs evidence.

## Log

- L1 (user): "lanza en paralelo FR-7, FR-11 y los límites".
- L2 (user answers): CSV "Varios CSV a la vez, uno por entidad (Recomendado)"; FR-11 "Restricción expandible + resaltar sesiones (Recomendado)"; branches "Rama+worktree por feature sobre FR-6 (Recomendado)"; limits "lo que me recomiendes".
- L3 Decisions (agent): 5 MB body limit, 10 queued solves, 1 hour retention, fixed values (no configuration key: no requirement for one); workers do not commit, the parent commits; Engram mirror unavailable in this session (no memory tools).
- L4 Worker decisions (T1), accepted: 5 MB = 5 × 1024 × 1024 bytes; a `BodyLimitFilter` on `/api/*` checks a declared `Content-Length` and reads a chunked body into memory up to 5 MB + 1 before the application; before the `413` the rest of the body is read so the client gets the answer; titles «Petición demasiado grande» and «Demasiadas peticiones»; the queue is the `ArrayBlockingQueue(10)` of a one-thread `ThreadPoolExecutor` (no own counter; a place is freed when the thread takes the task or by `executor.remove` on a queued cancel; `start()`/`cancel()` synchronized in `Solve` so one path finishes it); a solve is registered only when the queue accepts it; the purge runs on create and lookup (no scheduled thread) and only removes ended solves; the previous `Solve`/`SolveService` constructors stay for `SolveDeliveryTest`, Spring uses the new one with a `Clock` bean. S5 checked by reading (`apiError` takes `detail`; `SolveForm` and `ProblemsPage` show it in `role="alert"`). RED 7 of 10 (`RequestLimitsApiTest`); GREEN `./gradlew check` (app 110, engine 226).
- L5 Parent adjustments: the drain before the `413` was unbounded (an endless sender held a thread): now at most 64 MB, then `Connection: close`; a chunked multipart body is no longer buffered (Tomcat reads parts from the original request, so FR-7's CSV parts would be empty) and is bounded by the multipart limits of `feat/csv-import` S6, to test when the branches are integrated. GREEN `./gradlew check`.
