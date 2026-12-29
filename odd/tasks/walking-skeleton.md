# Walking skeleton: import → generate → view grid → move → verify

Branch `feat/walking-skeleton`, stacked on `feat/spike-followups` (PR #4, needs `new CpSatSolver()`). Roadmap step 5: the thinnest end-to-end path through every layer of ADR-0004. Later MVP iterations widen each step (FR-3/5/6/7 CSV/10/11/12/13).

## Specs

- S1 Stack and modules: ADR-0004. Gradle modules `persistence`, `web`, `app` with a `spring-conventions` buildSrc plugin (Spring Boot 4.2 BOM from the version catalog), as in `/Users/davidsilvente/Developer/athlete-engine` (`buildSrc/src/main/kotlin/spring-conventions.gradle.kts`, `app/build.gradle.kts`, `Dockerfile`). `engine` stays framework-free (`verifyFrameworkFree`). `./gradlew check` stays the single build command and stays green.
- S2 Problem document (import format, JSON, ids are strings, Slots 0-based):
  ```json
  {
    "name": "IES Ejemplo",
    "grid": {"days": ["Lunes", "Martes"], "periods": [{"label": "1ª", "breakAfter": false}]},
    "teachers": [{"id": "T1", "name": "Ana", "unavailable": [{"day": 0, "period": 2}], "undesired": []}],
    "studentSets": [{"id": "1A", "name": "1º ESO A", "size": 25},
                    {"id": "1A-fr", "name": "1º A Francés", "size": 12, "parentId": "1A", "division": "idioma"}],
    "rooms": [{"id": "LAB1", "name": "Laboratorio 1", "capacity": 30, "type": "lab"}],
    "subjects": [{"id": "MAT", "name": "Matemáticas"}],
    "lessons": [{"id": "L1", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1A"], "sessionLengths": [1, 1, 2], "roomType": "lab"}],
    "blocks": [{"id": "B1", "lessonIds": ["L2", "L3"]}],
    "pins": [{"lessonId": "L1", "index": 0, "day": 0, "period": 0, "roomId": "LAB1"}],
    "weights": {"gaps": 1, "spread": 1, "undesiredSlots": 1, "changes": 1}
  }
  ```
  `parentId`, `division`, `roomType`, `roomId` are optional; `blocks`, `pins`, `unavailable`, `undesired` may be absent (empty); `weights` absent means all 1. It maps 1:1 to the engine model; the engine `Problem` constructor is the validation.
- S3 API (JSON, errors as Problem Details RFC 9457 with `title` and `detail` in Spanish):
  - `POST /api/problems` body S2 → `201` `{"id": "<uuid>", "name": ...}` with `Location`. Malformed JSON → `400`, detail names the line and column; a document the engine rejects → `400`, detail carries the engine message naming the offending id. Nothing is stored on a `400` (FR-7 AC: "invalid files are rejected with line-level errors and nothing is stored").
  - `GET /api/problems` → `[{"id", "name", "createdAt"}]`, newest first. `GET /api/problems/{id}` → `{"id", "name", "document": S2}`; unknown id → `404`.
  - `POST /api/problems/{id}/solves` body `{"timeLimitSeconds": 10}` (optional, 1–120, default 10) → `202` `{"solveId": "<uuid>"}`; the solve runs asynchronously with `CpSatSolver`.
  - `GET /api/solves/{solveId}/events` → `text/event-stream`: one event `finished` with data `{"status": "OPTIMAL|FEASIBLE|INFEASIBLE|UNKNOWN", "timetableId": "<uuid>|null"}` or `failed` with `{"detail"}`, then the stream completes. Subscribing after the solve ended still delivers the final event. Unknown solve → `404`.
  - `GET /api/timetables/{id}` → `{"id", "problemId", "solverStatus", "assignments": [{"lessonId", "index", "day", "period", "roomId": "...|null"}], "report": {"feasible", "violations": [{"constraint": "TEACHER_CLASH", "sessions": [{"lessonId", "index"}], "resourceIds": [], "slot": {"day", "period"}|null}], "softScore": {"total", "byConstraint": {"GAPS": 0, "SPREAD": 0, "UNDESIRED_SLOTS": 0, "CHANGES": 0}}}}` (`report` is `TimetableVerifier` on the stored Assignments). `GET /api/problems/{id}/timetables` → `[{"id", "solverStatus", "createdAt"}]`, newest first.
  - `PUT /api/timetables/{id}/assignments/{lessonId}/{index}` body `{"day", "period", "roomId": "...|null"}` → `200` with the timetable shape above, recomputed. The move is stored even when it breaks a hard constraint (FR-9 AC: "a manual move that breaks a hard constraint is shown as a conflict and named by the verifier"). Unknown Session or a Slot outside the grid → `400`, nothing stored.
- S4 Persistence: Flyway schema with `problem(id uuid, name, document jsonb, created_at)` and `timetable(id uuid, problem_id → problem, solver_status, assignments jsonb, created_at)`; JPA entities in `persistence`; `web` reaches persistence only through interfaces it owns or through `app` wiring (no `web → persistence` dependency, ADR-0004).
- S5 Frontend (`frontend/`, React + TypeScript + Vite, Spanish copy):
  - Problems page: list of imported problems; import by choosing a `.json` file; a `400` shows the `detail` text.
  - Problem page: "Generar horario" with a time limit (default 10 s); while solving shows "Generando…"; on `finished` opens the timetable; `INFEASIBLE`/`UNKNOWN` show a Spanish message; lists earlier timetables.
  - Timetable page: grid Days × Periods (Break shown after its Period) for one entity chosen by view (Grupo / Profesor / Aula) and entity selector; each Session card shows Subject name, Teachers and Room; a Double period spans two rows. Drag a card to another cell → `PUT` → grid and report refresh. Conflicts panel lists each hard violation in Spanish with the Sessions involved, and the cards involved are highlighted. Score panel shows the soft total and the per-constraint breakdown in Spanish.
- S6 Packaging and run: the Gradle build builds the SPA (pinned Node downloaded by the build) into the app jar; `docker compose up --build` starts PostgreSQL and the app at `http://localhost:8080`; README documents it. A sample document `samples/ies-pequeno.json` (the small synthetic instance) imports and solves.
- S7 Tests: backend integration test with Testcontainers PostgreSQL covering the S3 flow (import → solve → event → get → move into a clash → violation named) and each S3 error case; frontend unit tests (Vitest) for grid placement and the move request; a committed-sample test proving `samples/ies-pequeno.json` imports. Final manual check of the whole flow in the browser.

Non-goals: authentication (PRD §6), CSV import, pins from the grid, regeneration with minimal changes, progress events (FR-6), undo/redo, export, versioned edits (a move updates the timetable in place).

## Tasks

- T1 S1, S4, S2/S3 problems: module scaffold, Flyway schema, JPA, import API. Route: worker (backend). Commit: see T2 ✓ (RED 17/17 failed; GREEN 16/16)
- T2 S3 solves/timetables/moves, SSE. Route: same backend worker after T1. Commit: `feat(app): add the backend for the walking skeleton` ✓ (RED 20 of 36 failed; GREEN `./gradlew check`: app 37/0, engine 189/0)
- T3 S5: SPA against the S3 contract. Route: worker (frontend), parallel with T1–T2. Commit: d9baf6b ✓ (RED: stubs, 29/29 failed; GREEN: Vitest 32/32, lint and build clean; not yet tried in a browser)
- T4 S6, S7 integration: SPA in the jar, Dockerfile, Compose, sample, README, browser check. Route: worker (packaging, sample, README; RED: SampleApiTest NoSuchFile, SpaTest 404, Vitest 2 failed; GREEN: app 39/0, Vitest 33/33, Compose verified on port 8081 with curl) then parent (browser check, sample subject fix). Commit: c496794 and the sample fix ✓

## Log

- L1 (user, after PR #4 was published: "si publicaclo y con que seguimos?"; answers): "Paso 5: walking skeleton (recomendado)", "Spring Boot + JPA (recomendado)", "React + TypeScript + Vite (recomendado)", "PostgreSQL en Docker Compose (recomendado)".
- L2 Decisions (agent): module layout and conventions follow `athlete-engine` (engine/persistence/web/app, `spring-conventions`, Testcontainers, temurin Dockerfile), except JPA instead of its JDBC as the owner chose; Problem and Timetable stored as `jsonb` documents for the skeleton; SPA served from the jar (same origin); moves update in place.
- L3 Worker decisions (T3), accepted: native HTML5 drag and drop (no dependency; not keyboard or touch accessible), hash router (no Spring fallback route), a move keeps the Session's current Room, the Timetable page fetches the Problem document for labels; TypeScript 6.0 because typescript-eslint needs <6.1; jsdom needs Node ≥24.15 (T4 pins Node accordingly). Gap to fix in T4: cards in the Teacher and Room views do not show the Group.
- L4 Worker decisions (T1/T2), accepted: ports `ProblemStore`/`TimetableStore` in `web` exchange JSON strings, adapted in `app` by JPA stores; Spring Boot 4.2.1; one solve at a time (CP-SAT uses every core); strict import (unknown fields, non-integers, non-UTF-8 and partial `weights` are 400 with line/column or field path); a non-UUID id is 404; a move with an unknown `roomId` is stored and flagged by the Verifier. Known limits: concurrent PUTs on one timetable can lose a move; the solve registry is never purged; the packaged jar needs `--enable-native-access=ALL-UNNAMED`.
- L5 Browser check (parent, Compose on 127.0.0.1:8081 because 8080 is held by athlete-engine's container): list → problem → "Generar horario" → SSE `finished` → grid with "No hay conflictos" and score 16; a drag-and-drop move of a 1º ESO A Session onto Martes 1.ª was stored and named "Alumnado con dos sesiones a la vez" and "Profesor no disponible" with 2 cards highlighted, kept after reload; the Profesor view shows the groups on cards. Found and fixed: every plain Lesson of a Class group had the same Subject in the synthetic instances (subject chosen by global lesson count, interleaved over 6 groups); now per group (RED: 1A had 2 Subjects). Not checked: the file-input import in a real browser (covered by Vitest; the browser imported via the API), the README local-dev commands, `docker compose up` on port 8080. Engine validation messages in `detail` are English (e.g. "Lesson L1: unknown subject X"), a gap for FR-3.
- L6 Native reviews (each high-risk commit alone in a temporary worktree; the branch exceeds the reviewer budget): `review-87cdcf173bbdc950` on c496794 (packaging, Docker, Node build) approved with no findings; `review-28ae9248811a0756` on 1b920ff (backend) approved with 8 advisory findings: no request size limit on import, unbounded solve queue and registry without authentication, lost update on concurrent moves (two lenses), the null-slot test name promised coverage it lacked, problem listing loads every document. Independent verification: no blocker; S1–S5, S7 pass, S6 partial (Compose on 8080 and README dev commands not run). Fixed: the solve-failure message was shown twice (RED: "No se ha podido generar el horario: No se ha podido generar el horario."); a BLOCK_SIMULTANEITY violation now pins `"slot": null` (coverage of an existing contract, no RED) and the misleading test was renamed. Left for MVP iterations: request and queue limits, registry purge, optimistic locking on moves, paged listings, Spanish engine messages (FR-3), an id containing `/` may not be movable (unverified), pinned image digests and an app healthcheck.
