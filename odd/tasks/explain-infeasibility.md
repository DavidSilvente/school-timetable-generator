# Explain why there is no timetable: pre-validation and conflict cores

Branch `feat/explain-infeasibility` from `main` (97acbb1). MVP iteration for PRD FR-3 (pre-validation) and FR-4 (infeasibility explanation): the engine already finds minimal conflict cores (`solver.diagnosis`, `CpSatDiagnoser`); this iteration adds the deterministic checks and takes both to the API and the UI in Spanish.

## Specs

- S1 FR-3 verbatim: "Deterministic checks before solving, e.g. a teacher's load exceeds their available periods, a group's load exceeds the week, no room of the required type exists, pinned sessions collide." AC: "each failed check names the entities involved and the reason, in plain Spanish."
- S2 FR-4 verbatim: "When the problem passes pre-validation but has no solution, return a conflict set of hard constraints with the entities involved." AC: "for deliberately infeasible synthetic instances, the reported set is infeasible by itself, and removing any one element makes it feasible (minimality), within a time limit."
- S3 Engine pre-validation (`com.schooltimetable.engine.validation`, no solver): `PreValidator.check(Problem) → List<Finding>`, deterministic order. Every check is a necessary condition of H1–H10, so a problem with a solution never gets a finding (sound). `Finding(Check check, List<String> teacherIds, List<String> studentSetIds, List<String> roomIds, List<String> lessonIds, List<String> blockIds, List<SessionId> sessions, Optional<String> roomType, OptionalInt required, OptionalInt available, Optional<Slot> slot)`; checks:
  - `TEACHER_OVERLOAD`: a Teacher's Session periods (`required`) > Slots minus their unavailable Slots (`available`).
  - `CLASS_GROUP_OVERLOAD`: the Session periods of one cohort (`studentSetIds` = the Class group and the Subgroups that define the cohort) > Slots.
  - `TEACHER_DOUBLES` / `CLASS_GROUP_DOUBLES`: Double periods (`required`) > disjoint pairs of consecutive Periods without a Break that are available (`available`; for a Teacher, both Periods available).
  - `ROOM_TYPE_MISSING`: a Lesson requires a Room type no Room has. `ROOM_CAPACITY_MISSING`: no Room of that type holds its students (`required` students, `available` largest capacity). `ROOM_TYPE_OVERLOAD`: periods requiring a Room type (`required`) > Rooms of that type × Slots (`available`).
  - `SESSION_WITHOUT_START`: a Session has no start where it fits and all its Teachers are available.
  - `BLOCK_WITHOUT_COMMON_START`: the Lessons of a Block share no such start for some Session length.
  - `PIN_UNAVAILABLE` (a Teacher unavailable in an occupied Slot), `PIN_DOES_NOT_FIT` (H10), `PIN_ROOM_INVALID` (wrong type, too small, or a Room on a Lesson without Room type), `PIN_CLASH` (two pinned Sessions share a Teacher, a cohort or a pinned Room in a Slot; `slot` and the shared resource).
- S4 API (Spanish Problem Details as before; findings and conflict groups are structured, Spanish text is rendered by the UI like Verifier violations):
  - `GET /api/problems/{id}/checks` → `200` `{"findings": [Finding JSON]}`; Finding JSON = `{"check", "teacherIds", "studentSetIds", "roomIds", "lessonIds", "blockIds", "sessions": [{"lessonId", "index"}], "roomType": "...|null", "required": n|null, "available": n|null, "slot": {"day", "period"}|null}`.
  - `POST /api/problems/{id}/solves` and `POST /api/timetables/{id}/regenerations` run the checks first; with findings they answer `422` Problem Details (title "El problema no se puede resolver", detail "Hay comprobaciones que fallan.") with the property `findings`, and start no solve.
  - When a solve or regeneration ends `INFEASIBLE`, the service runs the diagnosis with a limit of its own (10 s) and the `finished` event adds `"conflict": {"minimal": true|false, "groups": [{"kind", "entityId", "sessionIndex": n|null}]}`; `"conflict": null` for other statuses or when the diagnosis is `UNKNOWN`.
- S5 Frontend (Spanish):
  - Problem page: a "Comprobaciones" section from `GET /checks`: "Todas las comprobaciones pasan." or one line per finding naming entities by name (Teacher, group, Room, Subject + group for Lessons, Day + Period for Slots) and the reason with its numbers, e.g. "Ana García tiene 32 horas de clase y solo 30 franjas disponibles."
  - A `422` on Generar/Regenerar shows the same finding lines.
  - `INFEASIBLE` with `conflict`: "No existe ningún horario que cumpla todas las restricciones obligatorias. Estas restricciones no se pueden cumplir a la vez:" + one line per group in Spanish ("La disponibilidad de Ana García", "Las 3 sesiones de Matemáticas (1º ESO A)", "El pin de Lengua (1º ESO A), sesión 1", "Que 1º ESO A no tenga dos clases a la vez", ...), plus "(puede no ser el conjunto mínimo)" when `minimal` is false; without `conflict`, the current message.
- S6 Tests: engine — one positive example per check, and soundness: the planted synthetic instances (all sizes, several seeds) and their solved timetables' problems have no findings; each `InfeasibleInstances` variant gets its expected finding. API — checks endpoint, `422` with findings and no solve stored, an instance that passes the checks but is infeasible gets a `finished` event with a conflict whose groups name the entities (FR-4 AC minimality is already asserted by `CpSatDiagnoserTest`). Vitest — Spanish lines per check and per conflict kind, the `422` path, the non-minimal note.

Non-goals: translating the import-time document validation messages (FR-7), progress events, a diagnosis button on demand.

## Tasks

- T1 S3, S6 engine: `PreValidator`. Route: worker (parallel with T3). Commit: `feat(engine): pre-validate problems before solving` ✓ (RED 18 of 21 failed; GREEN 21/21, soundness test ~8 s; all four InfeasibleInstances variants caught)
- T2 S4, S6 backend. Route: worker after T1. Commit: `feat(app): refuse unsolvable problems and explain infeasible ones` ✓ (RED 9 of 70 failed; GREEN `./gradlew check`)
- T3 S5, S6 frontend against S4. Route: worker (parallel with T1). Commit: `feat(frontend): explain failed checks and conflicts in Spanish` ✓ (RED 35 failed of 80; GREEN Vitest 80/80, lint, build)

## Log

- L1 (user, after the PRD status table and PR #6): "vamos con el fr3 y fr4".
- L2 Decisions (agent): findings and conflict groups stay structured in engine and API and are rendered in Spanish by the UI, as Verifier violations are; checks must be sound (necessary conditions only), so a feasible problem never fails them; solves are refused with `422` when a check fails; the diagnosis runs automatically after an `INFEASIBLE` result.
- L3 Frontend assumptions to check against T1/T2: SESSION_WITHOUT_START and PIN_* always carry `sessions`; PIN_UNAVAILABLE `slot` is the occupied unavailable Slot, PIN_DOES_NOT_FIT `slot` is the Pin's start; PIN_ROOM_INVALID's reason is derived from the document; BLOCK_WITHOUT_COMMON_START does not say which length fails.
- L4 Worker decisions (T1), accepted: the frontend's field assumptions (L3) hold; one finding per cohort, per Pin and Teacher, per pair of Sessions and shared resource (lines may repeat for a Class group with several Divisions); PIN_ROOM_INVALID carries `required`/`available` only when the Room is too small; cohorts are re-derived in `validation` (a second copy of `SessionVariables`' rule, because validation must not depend on the OR-Tools package) — candidate for a shared model helper later.
- L5 Worker decisions (T2), accepted: response order 404, then 400 (body, timeLimitSeconds), then 422; the diagnosis runs on the single solve thread (can delay the next solve up to 10 s); a diagnoser exception ends the solve as `failed`; the old "infeasible problem finishes without a timetable" test used a Teacher overload, now refused with 422, so it was replaced by an instance that passes the checks (two Teachers available only in the same Slot, one Class group): conflict {TEACHER_AVAILABILITY T1, T2, LESSON_LOAD L1, L2, CLASS_GROUP_CLASHES 1A}, minimal.
