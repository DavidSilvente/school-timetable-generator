# Domain model, CP-SAT formalization and independent verifier

Branch `feat/domain-model-verifier` from `main`. Roadmap step 3: the domain model and its mathematical formalization written together, with the independent verifier (PRD FR-2) as the executable specification of H1–H10 and S1–S4. No solver code in this feature (that is step 4, the engine spike).

## Specs

- S1 Glossary and domain model: every term of PRD §3–§4 defined once in `GLOSSARY.md`, with the modeling decisions (student groups/subgroups/divisions, optional room, simultaneous blocks, pins) and their invariants.
- S2 Formalization: `docs/formalization.md` states sets, parameters, decision variables, H1–H10 and S1–S4 as linear/boolean constraints, the objective, the CP-SAT mapping (domain pruning, assumption literals for diagnosis) and the equivalences the verifier relies on.
- S3 Build: Gradle multi-project with an `engine` module that is framework-free (ADR-0002), Java 25, the same conventions as the owner's other projects; `./gradlew check` passes.
- S4 Domain model code: immutable model of PRD §3; an invalid problem (unknown reference, duplicate id, overlapping audience in one lesson, block with different session lengths, ...) is rejected at construction with a message naming the offending id.
  Records already drafted in `engine/src/main/java/com/schooltimetable/engine/model/` (no rule checks yet). `Problem` is a final class built from (TimeGrid, teachers, studentSets, rooms, subjects, lessons, blocks, pins, SoftWeights, Optional<Timetable> reference) that throws `IllegalArgumentException` naming the offending id for:
  - S4.1 empty days or periods; duplicate ids within teachers, student sets, rooms, subjects, lessons, blocks;
  - S4.2 a Teacher unavailable/undesired Slot outside the grid;
  - S4.3 a Student set with size ≤ 0; a Subgroup whose parent is unknown or is itself a Subgroup; a blank Division; a Subgroup larger than its Class group;
  - S4.4 a Room with capacity ≤ 0 or blank type;
  - S4.5 a Lesson with unknown Subject; no Teacher, unknown or repeated Teacher; no Student set, unknown Student set, or two Student sets that Overlap (GLOSSARY); no Session; a Session length other than 1 or 2; a blank required Room type;
  - S4.6 a Block with fewer than 2 Lessons, an unknown Lesson, a Lesson in two Blocks, or Lessons whose sorted Session lengths differ;
  - S4.7 a Pin on an unknown Session, two Pins on one Session, a start outside the grid, an unknown Room, or a Room on a Lesson without Room type;
  - S4.8 the Reference timetable is not validated (it may name Sessions removed since; they are ignored).
  Accepted on purpose (T3 worker finding): a Pin whose Session does not fit at its start, or whose Room has another type; the Verifier reports them as H10/H7 and pre-validation (FR-3) will flag them before solving.
  `Problem` exposes the Overlap rule (`overlaps(a, b)`), all Sessions in Lesson order, and lookups by id.
- S5 Verifier hard constraints: given a problem and a timetable, report every violation of H1–H10 with the constraint, sessions, resources and slot involved (PRD FR-2). Definitions: PRD §4 and `docs/formalization.md` §3. Rules:
  - S5.1 H4: one violation per Session with no Assignment, per Session with more than one (the first Assignment in list order is used by every other check), and per Assignment naming an unknown Session.
  - S5.2 H10: an Assignment whose start is outside the grid or does not fit (`TimeGrid.fits`) is a violation and takes no part in H1–H3, H5 and the soft score.
  - S5.3 H1/H2/H3: one violation per resource (Teacher; Class group or Subgroup pair via Overlap; Room) and occupied Slot where two or more Sessions meet, listing those Sessions.
  - S5.4 H5: one violation per Teacher and occupied unavailable Slot.
  - S5.5 H6: Room capacity < sum of the Session's Student set sizes. H7: a Lesson with Room type assigned no Room, an unknown Room, or a Room of another type; a Lesson without Room type assigned a Room.
  - S5.6 H8: the Assignment of a pinned Session differs from the Pin's start, or from its Room when the Pin has one (an unassigned pinned Session is H4 only). The violation carries what the Pin requires: its start as Slot and its Room, if any, as resource; the assigned values are in the Timetable.
  - S5.7 H9: for each Block whose Sessions are all assigned exactly once and fit, the multiset of (start, length) must be equal across its Lessons; otherwise one violation naming the Block and its Sessions.
  - S5.8 The report is structured (constraint, Sessions, resource ids, Slot), not text; Spanish rendering belongs to the UI.
- S6 Verifier soft score: per-constraint, per-entity breakdown of S1–S4 with configurable integer weights; total = sum of the breakdown (PRD FR-2, FR-11). Definitions: `docs/formalization.md` §4. A weight of 0 emits no Penalties. Penalty per (S1) Teacher or Class group and Day: span formula, a Class group is busy when any Session's Student set Overlaps it; (S2) Lesson and Day: max(0, sessions − 1); (S3) Teacher and Day: occupied undesired Periods; (S4) Session whose start or Room differs from the Reference (Sessions absent from the Reference, or unassigned, cost nothing). Cost = weight × count, as `long`.
- S7 Property tests (fixed-seed `java.util.Random`, no jqwik): the report does not depend on input order; the pairwise student-overlap rule agrees with the cohort formulation used by the model; the gap count agrees with the idle-flag formulation used by the model.

## Tasks

- T1 S1–S2: glossary, ADR-0003 (student sets), formalization. Route: inline. Commit: 3e9f263 ✓ (docs only; 417 lines, its own slice)
- T2 S3: Gradle build and engine module. Route: inline. Commit: 560531c ✓ (`./gradlew check` BUILD SUCCESSFUL)
- T3 S4: domain model and problem validation. Route: worker (context backstop). Commit: 38b1fbc ✓ (RED: 43 tests, 41 failed; GREEN: `:engine:check`, 43 tests, 0 failed)
- T4 S5: verifier hard constraints. Route: worker (context backstop). Commit: 563b8e6 ✓ (RED: 76 tests, 23 failed; GREEN: 76, 0 failed)
- T5 S6: verifier soft score. Route: worker, same as T4 (same class). Commit: 563b8e6 ✓ (RED: 90 tests, 7 failed; GREEN: `:engine:check`, 90 tests, 0 failed)
- T6 S7: property tests. Route: worker (context backstop). Commit: 643a751 ✓ (no meaningful RED: properties over implemented behavior; GREEN: `:engine:check`, 93 tests, 0 failed; order independence 500 seeds, overlap ≡ cohorts 500 seeds, gaps span ≡ flag form exhaustive n=1..8)

Slice: about 3,700 authored lines in 5 commits, past the ~400 advisory budget; the delivery shape (one PR or chained PRs per commit) is the owner's choice when publishing.

## Log

- L1 (user, after the plan "3. Modelo de dominio y formalización CP-SAT juntos, con el verificador como especificación ejecutable"): "vale vamos con ello".
- L7 PR #1 merged (a5db167). Review follow-ups on a second PR: `review-4c26aa28c096679c` R2-001 (H9 placements compared as a typed `Placement` key, not strings) and R3-001 (test pins a Subgroup taught twice plus an Overlapping Subgroup: two violations); `review-14ac47cd9b266c1b` R2-001 (`checkBlock` documents why incomplete Blocks are skipped) and R2-002 (property test names its Overlap oracle). Owner: "arregla esas dos sugerencias", "vale".
- L6 Native review `review-7272acdc6edcccf0` approved with 1 advisory finding (R3-001: a Lesson with a blank Room type was accepted and could only fail H7); owner: "arreglamos eso, hacemos un PR, y arreglas las erratas". S4.5 now rejects a blank required Room type.
- L5 Native review `review-475ed089a920fd7a` (whole branch) approved with 4 advisory findings; owner: "arregla esos cuatro primero". Fixed: R3-001 (tests pin that a Room of another type is still occupied, H3, and capacity-checked, H6), R2-002 (H7 condition split in two named cases), R2-003 (`HardViolation` documents resourceIds and slot per constraint), R2-001 (`checkStudentClashes` documents its three cases and why Subgroups of a group taught whole are skipped; formalization §3 notes the reporting shape).
- L4 Native review `review-87ff838a95250470` approved with 4 advisory findings; owner: "me parece bien vamos a arreglar eso primero". Fixed: R3-001 (SoftWeights tests), R2-001 (`checkClashes` renamed `checkOccupiedSlot`, it also runs H5), R3-002 (H8 carries the Pin's start and Room, S5.6); R2-002 was already fixed by b168938.
- L3 Worker decisions (T4/T5), accepted: H2 reports one violation per Class group taught whole in the Slot, else one per overlapping Subgroup pair; with duplicate Assignments the first in list order is used (S5.1), so the report depends on order only then; `SoftPenalty` carries an `EntityKind` (Teacher and Class group ids may coincide); S3 counts occupied Periods per Teacher (equals the formalization sum whenever H1 holds); a Room of another type still occupies the Room (H3) and is checked for capacity (H6).
- L2 Decision (owner's precedent in athlete-engine `odd/tasks/domain-invariants.md`): jqwik rejected ("maintenance mode, JUnit Platform 1.x, anti-AI usage clause"); property tests use fixed-seed `java.util.Random`. PRD FR-2 updated accordingly.
