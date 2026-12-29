# CI, pin and regenerate with minimal changes

Branch `feat/pin-and-regenerate` from `main` (5a0a3ab). First MVP iteration after the walking skeleton: GitHub Actions CI (PRD §8), pin/unpin from the grid (FR-10) and regenerate from the current timetable with minimal changes (FR-5). Completes the demo's "pin → regenerate with minimal changes".

## Specs

- S1 CI (PRD §8: "All acceptance criteria above pass in CI"): `.github/workflows/ci.yml` runs `./gradlew check` on every push and pull request, on `ubuntu-latest` with Temurin 25 (Testcontainers uses the runner's Docker; Gradle downloads Node). No other job.
- S2 Engine, minimal changes first (owner's decision L2): `SolveOptions` gains `boolean minimizeChangesFirst` (default `false`; `new SolveOptions(Duration)` keeps working). With it and a Reference timetable, `CpSatSolver` first minimizes the number of changed Sessions (a Session changes when its start, or its Room when the Lesson needs one and the Reference has one, differs from the Reference, as in S4), then, with that number fixed as an upper bound, minimizes the weighted S1–S4 objective; both phases share the time limit. `objective` stays the weighted S1–S4 value so it equals `SoftScore.total()`. Without a Reference the option changes nothing. FR-5 AC, verbatim: "pinned sessions never move" and "with an unchanged problem, regeneration changes no session" — the second holds even when the Reference is not optimal for S1–S3.
- S3 Pins API (FR-10), pins live in the Problem document (S2 of `odd/tasks/walking-skeleton.md`):
  - `PUT /api/problems/{id}/pins/{lessonId}/{index}` body `{"day", "period", "roomId": "...|null"}` → `200` with the Problem's `pins` list; replaces an existing Pin of that Session.
  - `DELETE /api/problems/{id}/pins/{lessonId}/{index}` → `204`; deleting a Session without Pin is also `204`.
  - The new document is validated by the engine `Problem` constructor; a rejection is `400` with the engine message, unknown problem `404`; nothing is stored on `400`/`404`.
- S4 Regenerate API (FR-5): `POST /api/timetables/{id}/regenerations` body `{"timeLimitSeconds": 10}` (1–120, default 10) → `202` `{"solveId"}`; the solve uses the Problem's current document (with its Pins) and this timetable as Reference, with `minimizeChangesFirst`; events as `GET /api/solves/{solveId}/events`; the new timetable is a new row with `basedOn` = the source timetable (Flyway V2 adds `timetable.based_on uuid null` → `timetable`).
  - `GET /api/timetables/{id}` adds `"basedOn": "<uuid>|null"` and, when `basedOn` is set, computes `report` with that timetable as Reference, so `softScore.byConstraint.CHANGES` counts the changed Sessions × weight; the listing `GET /api/problems/{id}/timetables` adds `basedOn`.
- S5 Frontend (Spanish):
  - Each card has a pin toggle ("Fijar" / "Soltar", with an icon and `aria-label`); pinning uses the card's current day, period and Room in the timetable shown; a pinned card shows a pin mark and is not draggable.
  - Timetable page: "Regenerar" with a time limit (default 10 s), "Regenerando…", opens the new timetable on `finished`, Spanish messages for `INFEASIBLE`/`UNKNOWN`/`failed` as in "Generar horario".
  - A timetable with `basedOn` shows "Regenerado a partir de" with a link to the source and the number of changed Sessions.
- S6 Tests: the FR-5 ACs as API tests (regenerate an unchanged problem from a non-optimal FEASIBLE timetable → zero changed Sessions; pin a Session elsewhere, regenerate → the pinned Session is at the Pin and the other Sessions move only as needed), engine tests for S2 (both ACs, objective equals Verifier total, option without Reference changes nothing), the S3/S4 error cases with "nothing stored", Vitest for pin toggle, regenerate flow and the changes line.

Non-goals: versioned edits, undo, pins on a timetable rather than the Problem, partial regeneration of a subset.

## Tasks

- T1 S1: CI workflow. Route: inline. Risk: item 5 (CI), own commit. Commit: see `ci: run ./gradlew check` ✓ (YAML parses; action majors exist: checkout v7.0.1, setup-java v6.3.0, gradle/actions v6.5.0; first real run when the branch is pushed)
- T2 S2: engine minimal-changes-first. Route: worker (parallel with T4). Commit: `feat(engine): minimize changes first when regenerating` ✓ (RED 2 of 32 failed; GREEN `:engine:check` 194 tests, 0 failed; formalization §5 updated)
- T3 S3, S4, S6 backend: pins and regenerations API, V2 migration. Route: worker after T2. Commit: ba09d8b ✓ (RED 21 of 61 failed; GREEN app 61/0, engine 194/0, Vitest 45/45). Pins PUT answers `{"pins": [...]}`.
- T4 S5, S6 frontend. Route: worker (parallel with T2), against S3/S4. Commit: `feat(frontend): pin sessions and regenerate from the grid` ✓ (RED 11 failed of 45; GREEN Vitest 45/45, lint, build)

## Log

- L1 (user): "ya he hecho el merge, que falta por ahcer? vamos a verlo"; chose "CI + fijar y regenerar (FR-10, FR-5)".
- L2 (user decision on FR-5): "Mínimos cambios primero (recomendado)" — regenerate moves only what is needed to resolve conflicts and respect pins; among those solutions it picks the best score; free improvement stays with "Generar".
- L3 Decisions (agent): pins are part of the Problem document (they are solver input and survive regenerations); regeneration creates a new timetable linked by `basedOn`; minimal-changes-first is a two-phase CP-SAT solve, not a large S4 weight, so the reported objective keeps the Problem's weights.
- L4 Worker decisions (T4), accepted: card and pin toggle are siblings in a `.slot` (no nested buttons); the solve form is shared by Generar and Regenerar (`SolveForm`); "1 sesión cambiada" in singular, no count when the changes weight is 0; after pin/unpin the page reloads timetable and Problem; the backend must answer DELETE with 204 and send `basedOn` in both GETs.
- L5 Worker decisions (T2), accepted: phase 2 is hinted with the phase-1 solution; OPTIMAL only when both phases prove it; if phase 2 finds nothing in the remaining time the phase-1 solution is returned as FEASIBLE (untested: no deterministic trigger). Not measured: the phase split on the reference instance.
- L6 Browser check (parent, Compose on 127.0.0.1:8081): generate → move Lengua (1º ESO A) onto Martes 5.ª → "Alumnado con dos sesiones a la vez" → pin Geografía e Historia on Miércoles 2.ª ("fijada", not draggable, toggle "Soltar") → Regenerar → "Regenerado a partir de horario anterior · 1 sesión cambiada", "No hay conflictos", the pinned Session in place, Lengua back on Jueves 7.ª → Regenerar again → "0 sesiones cambiadas". Found and fixed on the way: the browser kept the previous release's index.html because every jar entry has the same fixed Last-Modified (1980); the index is now `no-cache` with a content ETag and hashed assets are cached for a year (`SpaConfiguration` in web; RED: SpaTest 2 failed, GREEN app 63/0).
