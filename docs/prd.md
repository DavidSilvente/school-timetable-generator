# PRD — School Timetable Generator v1

- Status: Draft
- Date: 2026-12-29
- Owner: David Silvente

## 1. Goal

Build the first version of an academic planning platform whose core is a
robust, verifiable and explainable timetabling engine, plus a minimal web app
that shows the user staying in control: see, move, pin, regenerate and
understand the timetable.

v1 is a portfolio project. It optimizes for engineering depth (domain
modeling, combinatorial optimization, verification, explainability) over
breadth of management features.

## 2. Target user

**Primary persona: head of studies (jefatura de estudios) at a Spanish
secondary school (IES/ESO-Bachillerato).** Builds the weekly timetable once a
year and adjusts it during the course. Not technical. Needs a valid timetable,
wants to understand why something does not fit, and does not want a small
change to reshuffle the whole timetable.

Secondary: academies and private schools with simpler structures (no split
groups or electives).

## 3. Domain assumptions

No user interviews were run. These assumptions come from public sources
(regional regulations, school planning documents, vendor manuals, the Spanish
XHSTT-ITC2011 instance) and are explicit design decisions:

- A1. The timetable is a weekly cycle: Monday–Friday, a fixed list of discrete
  periods per day, with breaks between some periods. No dates, time zones or
  calendar exceptions.
- A2. A **session** is one class meeting of a subject for one or more student
  groups, with one or more teachers, in one room, lasting one period or two
  consecutive periods (double periods for labs and FP).
- A3. A subject has a weekly load per group (number of sessions per week).
- A4. **Split groups (desdobles):** one group is divided into subgroups that
  attend different sessions (different teacher/room) at the same time.
- A5. **Electives (optativas):** students from several groups split across
  elective subjects held simultaneously.
- A6. Both A4 and A5 are modeled as a **simultaneous block**: a set of
  sessions that must be scheduled in the same period.
- A7. Rooms have a capacity and a type (ordinary, lab, gym, computer room...);
  a lesson may require a room type. Lessons without one take place in the
  group's own classroom, which is not modeled.
- A8. Teachers have unavailable periods (hard) and undesired periods (soft).
  A preference for some periods is expressed as undesired periods elsewhere.
- A9. UI copy is in Spanish (target market); code and technical docs are in
  English.

## 4. Constraint model

### Hard constraints

| ID | Rule |
|---|---|
| H1 | A teacher attends at most one session per period. |
| H2 | A student group (or subgroup) attends at most one session per period. |
| H3 | A room hosts at most one session per period. |
| H4 | Each subject meets exactly its weekly load per group. |
| H5 | No session is scheduled in a period where any of its teachers is unavailable. |
| H6 | The room capacity is at least the number of students in the session. |
| H7 | A session gets a room exactly when its lesson requires a room type, and the room has that type. |
| H8 | Pinned sessions keep their period (and room, if pinned). |
| H9 | All sessions of a simultaneous block share the same period. |
| H10 | A double-period session occupies two consecutive periods of the same day, not separated by a break. |
| H11 | A teacher with a hard maximum of days teaches on no more days (engine only, §6). |
| H12 | A teacher with a hard daily maximum teaches no more periods on any day (engine only, §6). |
| H13 | The group of a hard spread rule starts, on each of its day sets, a number of sessions within its bounds (engine only, §6). |

### Soft constraints (weighted, configurable)

| ID | Rule |
|---|---|
| S1 | Minimize idle periods (gaps) in group and teacher days. |
| S2 | Spread a subject's sessions across the week (avoid the same subject twice a day). |
| S3 | Respect teacher preferred/undesired periods. |
| S4 | Minimize changes from a reference timetable (used on regeneration). |
| S5 | Respect a teacher's soft maximum of days (engine only, §6). |
| S6 | Respect a teacher's soft daily maximum of periods (engine only, §6). |

Weights are positive integers set per constraint. Scores are integers.

## 5. Scope v1

Each requirement has acceptance criteria (AC) that the walking skeleton and
iterations will be tested against.

### Engine

- **FR-1 Generate.** Given a valid problem, produce a timetable that satisfies
  H1–H10 and optimizes S1–S3.
  - AC: every returned solution passes the independent verifier.
  - AC: the run respects a configurable time limit and returns the best
    solution found.
- **FR-2 Independent verifier.** Pure Java, no solver dependency. Given a
  problem and a timetable, it reports every hard violation and the soft score
  breakdown per constraint and entity.
  - AC: the verifier's soft score equals the engine's objective for the same
    solution.
  - AC: property-based tests (fixed-seed `java.util.Random`, no jqwik) check
    invariants on random small problems.
- **FR-3 Pre-validation.** Deterministic checks before solving, e.g. a
  teacher's load exceeds their available periods, a group's load exceeds the
  week, no room of the required type exists, pinned sessions collide.
  - AC: each failed check names the entities involved and the reason, in plain
    Spanish.
- **FR-4 Infeasibility explanation.** When the problem passes pre-validation
  but has no solution, return a conflict set of hard constraints with the
  entities involved.
  - AC: for deliberately infeasible synthetic instances, the reported set is
    infeasible by itself, and removing any one element makes it feasible
    (minimality), within a time limit.
- **FR-5 Regenerate with minimal changes.** Re-solve after edits or pins,
  starting from the current timetable, penalizing changes (S4).
  - AC: pinned sessions never move.
  - AC: with an unchanged problem, regeneration changes no session.
- **FR-6 Progress and cancellation.** The engine emits improving solutions
  while solving and can be stopped on demand.
  - AC: cancelling returns the best solution found so far.

### Application

- **FR-7 Import.** Load a school's data (periods, teachers, groups, subjects,
  rooms, loads, availability, blocks) from CSV or JSON.
  - AC: invalid files are rejected with line-level errors and nothing is
    stored.
- **FR-8 Timetable grid.** Weekly grid with views per teacher, group and room.
- **FR-9 Manual editing.** Drag a session to another period/room; the grid
  shows valid and invalid targets while dragging and flags conflicts after
  dropping.
  - AC: a manual move that breaks a hard constraint is shown as a conflict and
    named by the verifier.
- **FR-10 Pin.** Pin/unpin individual sessions from the grid.
- **FR-11 Score breakdown.** Show the soft score per constraint and the
  sessions/entities that cause each penalty.
- **FR-12 Persist and export.** Save timetable versions; export a timetable to
  CSV.
- **FR-13 Undo/redo** of manual edits in the editor.

## 6. Non-goals (v1)

- Full CRUD forms for every entity (data enters through import).
- Authentication, roles and multiple schools.
- PDF/Excel export and print layouts.
- Generating and comparing multiple alternatives.
- Regional XML connectors (Séneca, Raíces, Delphos, Ítaca...).
- Duty periods (guardias) and substitutions.
- Multi-period calendars (FP/FCT).
- Reusable templates.
- Room travel minimization and daily load balancing as soft constraints.

In the engine only (XHSTT phase 2, [docs/xhstt.md](xhstt.md)), not yet in the
web app, JSON or CSV:

- Teacher limits: maximum days per week and maximum periods per day, each hard
  or weighted soft, including the Spanish text of their diagnosis groups.

## 7. Non-functional requirements

- NFR-1 The engine module has no dependency on Spring, JPA or Jackson (ADR-0002).
- NFR-2 Solving runs asynchronously; progress reaches the browser over SSE.
- NFR-3 Performance targets (validated in the engine spike, ADR-0001):
  feasible solution for the reference instance (§8) within 60 s; small
  synthetic instances (~10 teachers) within 10 s.
- NFR-4 Runs locally with Docker Compose (glibc-based images).

## 8. Success criteria for v1

- All acceptance criteria above pass in CI.
- A benchmark report: feasibility rate, time to first feasible, soft score
  over time versus a greedy baseline, on synthetic instances of three sizes.
  The **reference instance** is a synthetic instance modeled on the size and
  structure of the Spanish XHSTT-ITC2011 instance (35 periods, 66 teachers,
  4 rooms, 21 groups, ~225 events). It is an own benchmark. Separately, the
  XHSTT SpainSchool instance itself is imported and its XHSTT cost compared
  with published results ([docs/xhstt.md](xhstt.md)).
- A demo flow: import → generate → inspect score → move a session → see the
  conflict → pin → regenerate with minimal changes → export.

## 9. Risks

| Risk | Mitigation |
|---|---|
| Model size grows with sessions × periods × rooms | Prune domains by availability and room type; split time and room assignment if needed |
| Conflict cores too slow to minimize | Time-limit the minimization and report the non-minimal core with a flag |
| Scope creep in the UI | Non-goals above; new features need an explicit PRD change |

## 10. Decisions log

- D1 (2026-12-29). Double periods are in v1 (A2, H10).
- D2 (2026-12-29). The reference instance is synthetic, modeled on the Spanish
  XHSTT-ITC2011 instance; no XHSTT parser (§8).
- D3 (2026-12-29). Maximum periods per day per teacher is out of v1 (§6).
- D2 follow-up (2026-12-30). XHSTT SpainSchool is imported and scored, which
  replaces "no XHSTT parser". Chosen scope: "Fase 1 y decidir después
  (Recomendado)" — "Import + subconjunto duro + evaluador de coste XHSTT; con
  los números reales decidimos qué extensiones valen la pena." Comparison:
  "Sí, con evaluador propio (Recomendado)" — "Calcula el coste XHSTT de nuestro
  horario en local; cambia la frase de la PRD «results are not compared»."
- D3 follow-up (2026-12-30). Maximum periods per day per teacher is planned for
  phase 2: "Sí, como blanda con peso (Recomendado)" — "Como en XHSTT: el exceso
  penaliza. Entra en la fase 2 y actualiza PRD §6 y D3."
- D2 follow-up (2026-12-30, phase 2, wave 1). Teachers and Class groups take
  any number of Undesired sets, each with its own weight (S3): "Listas de horas
  no deseadas con su propio peso (Recomendado)" — "Cada Teacher/Class group
  tiene 0..n conjuntos (horas, peso); S3 suma peso × Periodo ocupado." A Class
  group pays a Period once, whatever its Subgroups. Engine only: "Solo motor en
  esta ola (Recomendado)". Follow-up: Class group Undesired slots in the web
  app and the CSV import, with Spanish messages for rejected ones. The other
  soft constraints of D3 keep their plan.
- D2 follow-up (2026-12-30, phase 2, wave 2, front A). A Lesson takes a list
  of required Room types, one Room per role: "Lista de Room types por Lesson
  (Recomendado)" — "σ_s pasa a ser una lista; z_{s,i,r} por rol; H3/H6/H7 por
  rol; el Pin y la Reference pasan a llevar una Room por rol. El JSON acepta el
  campo viejo de un solo tipo." Engine only: "Sigue de seguimiento
  (Recomendado)". Follow-up: several Room types per Lesson in the web app, the
  `roomTypes` field of the Problem JSON and the CSV import; until then they
  keep the single `roomType`.
- D3 follow-up (2026-12-30, phase 2, wave 2). Teachers carry any number of
  limits, a maximum of busy days or of busy periods per day, which supersedes
  "out of v1" for the engine: "C · Límites por Teacher (Recomendado)" —
  "Máximo de días (ClusterBusyTimes, 900) y máximo de periodos por día (D3).
  Comparten la forma: un límite y un peso." Hard or soft: "Cada regla dura o
  blanda+peso (Recomendado)". Engine only: "Sigue de seguimiento
  (Recomendado)" — "La ola 2 es solo del motor, como la ola 1." Follow-up:
  limits in the web app, JSON and CSV import, and the Spanish text of the
  diagnosis groups `TEACHER_MAX_DAYS` and `TEACHER_MAX_PERIODS` in the
  frontend.
- D2 follow-up (2026-12-30, phase 2, wave 2, front B). A Problem carries spread
  rules: bounds on the Sessions of a group of Lessons starting on each of some
  Day sets, each rule hard (H13) or soft with its own weight (S2): "Cada regla
  dura o blanda+peso (Recomendado)" — "Como XHSTT: una regla dura es una
  restricción del modelo (y la ve el diagnóstico). `courses` pasa a ser dura,
  así que el punto 5 queda resuelto de raíz. El S2 global sigue igual para la
  web." Engine only: "Sigue de seguimiento (Recomendado)". Follow-up: spread
  rules in the web app and the CSV import, including the Spanish rendering of
  their conflict group (`SPREAD_RULE`) and of their Penalties and violations.
