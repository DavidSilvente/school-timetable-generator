# Domain model, CP-SAT formalization and independent verifier

Branch `feat/domain-model-verifier` from `main`. Roadmap step 3: the domain model and its mathematical formalization written together, with the independent verifier (PRD FR-2) as the executable specification of H1–H10 and S1–S4. No solver code in this feature (that is step 4, the engine spike).

## Specs

- S1 Glossary and domain model: every term of PRD §3–§4 defined once in `GLOSSARY.md`, with the modeling decisions (student groups/subgroups/divisions, optional room, simultaneous blocks, pins) and their invariants.
- S2 Formalization: `docs/formalization.md` states sets, parameters, decision variables, H1–H10 and S1–S4 as linear/boolean constraints, the objective, the CP-SAT mapping (domain pruning, assumption literals for diagnosis) and the equivalences the verifier relies on.
- S3 Build: Gradle multi-project with an `engine` module that is framework-free (ADR-0002), Java 25, the same conventions as the owner's other projects; `./gradlew check` passes.
- S4 Domain model code: immutable model of PRD §3; an invalid problem (unknown reference, duplicate id, overlapping audience in one lesson, block with different session lengths, ...) is rejected at construction with a message naming the offending id.
- S5 Verifier hard constraints: given a problem and a timetable, report every violation of H1–H10 with the constraint, sessions, resources and slot involved (PRD FR-2).
- S6 Verifier soft score: per-constraint, per-entity breakdown of S1–S4 with configurable integer weights; total = sum of the breakdown (PRD FR-2, FR-11).
- S7 Property tests (fixed-seed `java.util.Random`, no jqwik): the report does not depend on input order; the pairwise student-overlap rule agrees with the cohort formulation used by the model; the gap count agrees with the idle-flag formulation used by the model.

## Tasks

- T1 S1–S2: glossary, ADR-0003 (student sets), formalization. Route: inline. Commit: —
- T2 S3: Gradle build and engine module. Route: inline. Commit: —
- T3 S4: domain model and problem validation. Route: inline. Commit: —
- T4 S5: verifier hard constraints. Route: inline. Commit: —
- T5 S6: verifier soft score. Route: inline. Commit: —
- T6 S7: property tests. Route: inline. Commit: —

## Log

- L1 (user, after the plan "3. Modelo de dominio y formalización CP-SAT juntos, con el verificador como especificación ejecutable"): "vale vamos con ello".
- L2 Decision (owner's precedent in athlete-engine `odd/tasks/domain-invariants.md`): jqwik rejected ("maintenance mode, JUnit Platform 1.x, anti-AI usage clause"); property tests use fixed-seed `java.util.Random`. PRD FR-2 updated accordingly.
