# Engine spike: CP-SAT solver against ADR-0001

Branch `feat/engine-spike` from `main` (2f79d14). Roadmap step 4: validate ADR-0001 with a CP-SAT model of `docs/formalization.md`, a greedy baseline, a conflict core for infeasible instances and a benchmark on synthetic instances. Every solution is certified by the existing `TimetableVerifier`.

## Specs

- S1 Acceptance criteria, verbatim from `docs/adr/0001-use-or-tools-cp-sat.md` §Validation criteria:
  1. "Reaches a feasible solution for the reference instance (a synthetic instance modeled on the Spanish XHSTT-ITC2011 instance, PRD §8) within 60 s."
  2. "Improves the soft score over a simple greedy construction baseline under the same time limit."
  3. "Returns a conflict core for deliberately infeasible synthetic instances."
  4. "Every returned solution passes the independent verifier."
  "If a criterion fails, this ADR is revisited with the measured evidence."
- S2 Dependency: `com.google.ortools:ortools-java` 9.15.6755 (latest stable; 10.0.0-rc1 is a release candidate) in the version catalog, `implementation` scope of `engine`; `verifyFrameworkFree` still passes; a smoke test loads the native library (`Loader.loadNativeLibraries()`) and solves a trivial CP-SAT model on this machine (darwin-aarch64). No OR-Tools type appears in `model` or `verifier` (ADR-0002).
- S3 Solver contract (`com.schooltimetable.engine.solver`), the engine's internal solver interface of ADR-0002, with two implementations (CP-SAT and greedy) the benchmark compares:
  - `Solver#solve(Problem, SolveOptions) → SolveResult`; `SolveOptions(Duration timeLimit)`, positive limit.
  - `SolveResult(SolveStatus status, Optional<Timetable> timetable, OptionalLong objective, Duration elapsed)`; `SolveStatus` is `OPTIMAL` (proved), `FEASIBLE` (complete Timetable, optimality not proved), `INFEASIBLE` (proved no solution), `UNKNOWN` (no complete Timetable within the limit). A Timetable is present exactly for `OPTIMAL`/`FEASIBLE`, with one Assignment per Session; `objective` is the solver's own value of the weighted S1–S4 sum.
- S4 CP-SAT model (`com.schooltimetable.engine.solver.cpsat.CpSatSolver`): the optimization mode of `docs/formalization.md` §2–§5. Start variables only on pruned domains (H5, H8, H10: `TimeGrid.fits`), Room variables only for Lessons with a Room type and only for Rooms of that type with enough capacity (H6, H7) and the pinned Room (H8); `ExactlyOne` for H4; H1–H3 in two selectable encodings named in formalization §5: (a) `AtMostOne` over occupancy literals per resource and Slot, H2 per cohort; (b) interval variables and `NoOverlap` on the axis day·n + period; H9 by the multiset form per Session length; objective S1 (flag form), S2, S3, S4 with `SoftWeights`; Reference timetable seeds `addHint`; time limit = `max_time_in_seconds`. Status maps to S3.
  - S4.1 Every returned Timetable passes `TimetableVerifier` with no hard violation (ADR criterion 4).
  - S4.2 PRD FR-2 AC, verbatim: "the verifier's soft score equals the engine's objective for the same solution" (`SolveResult.objective` = `SoftScore.total()`), in both encodings.
  - S4.3 A problem whose Pins or Blocks make it infeasible returns `INFEASIBLE` (not a crash, not `UNKNOWN`) when proved within the limit.
  - S4.4 Unit tests build problems with `ProblemBuilder` and cover each of H1–H10 and S1–S4 by an instance where the constraint changes the result.
- S5 Greedy baseline (`com.schooltimetable.engine.solver.greedy.GreedySolver`), "a simple greedy construction baseline" (ADR criterion 2): deterministic, no search and no backtracking. Places Lessons most-constrained first (fewest feasible starts; a Block's Lessons placed together at the same starts), each Session at the feasible start and Room with the lowest increase of the weighted soft score, ties broken by Slot order then Room id. Returns `FEASIBLE` with the Timetable when every Session is placed, else `UNKNOWN`; `objective` is the Verifier's total of that Timetable. Every returned Timetable passes the Verifier.
- S6 Synthetic instances (test fixtures, `com.schooltimetable.engine.instances`): a deterministic generator (fixed seed) with three sizes (small ~10 Teachers, medium, reference), feasible by construction (a planted Timetable is generated first and the Lessons, availability and Rooms are derived so that the planted Timetable passes the Verifier). Reference shape from PRD §8 / `docs/research.md:136`: 35 Slots (5 Days × 7 Periods, Break after Period 3), 66 Teachers, 4 Rooms, 21 Class groups, ~225 Lessons ("events") totalling ~439 Session periods; with Split groups and Electives as Simultaneous blocks, Double periods, Room types, Teacher unavailable and undesired Slots. Plus deliberately infeasible instances: a feasible instance with one injected contradiction (Pin clash, Block whose Teachers share no available start, Teacher load above availability-compatible starts, Room demand above Room-Slots).
- S7 Diagnosis mode (`docs/formalization.md` §5 table "Diagnosis mode", PRD FR-4): hard constraints grouped by cause, each enforced under an assumption literal, domains not pruned; on infeasibility returns the conflict core as groups (kind + entity ids), shrunk by deletion under a time limit with a `minimal` flag. PRD FR-4 AC verbatim: "for deliberately infeasible synthetic instances, the reported set is infeasible by itself, and removing any one element makes it feasible (minimality), within a time limit." Spanish rendering is out of scope (UI).
- S8 Benchmark and report: a Gradle task outside `check` runs, per synthetic size and seed, CP-SAT (both encodings) and greedy under the same time limit (60 s for the reference instance) and records feasibility, time to first feasible, final soft score and verifier result; the results go to `docs/spike-report.md` and the ADR-0001 criteria are marked confirmed or revisited with that evidence. `./gradlew check` stays fast: tests there use small instances and limits ≤ 10 s (PRD NFR-3: "small synthetic instances (~10 teachers) within 10 s").

Non-goals of the spike: progress events and cancellation (FR-6), pre-validation (FR-3), Spanish rendering, the app.

## Tasks

- T1 S2, S3: OR-Tools dependency, native smoke test, solver contract. Route: inline. Risk: item 5 (new native dependency), own commit.
- T2 S4: CP-SAT model, both encodings. Route: worker (writer rule: independent of T3/T4).
- T3 S5: greedy baseline. Route: worker (parallel with T2, T4).
- T4 S6: synthetic instance generator. Route: worker (parallel with T2, T3).
- T5 S7: diagnosis mode. Route: after T2 and T4.
- T6 S8, S1: benchmark, `docs/spike-report.md`, ADR-0001 status. Route: after T2–T5.

## Log

- L1 (user): "empieza con el paso 4, el prototipo del motor".
- L2 Decisions (agent, from the documents): the spike code is the first version of the engine's solver package, not throwaway; the benchmark runs outside `check`; in the reference instance an XHSTT "event" is a Lesson (225 events, 439 total duration), so it has ~225 Lessons and more Sessions than the "about 225 Sessions" of `docs/formalization.md` §6, which T6 corrects with the measured size.
