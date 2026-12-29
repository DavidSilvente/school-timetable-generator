# ADR-0001: Use Google OR-Tools CP-SAT as the scheduling solver

- Status: Accepted
- Date: 2026-12-29

## Context

The engine must generate feasible weekly timetables, optimize weighted soft
constraints, respect pinned sessions, re-solve with minimal changes, report
progress, stop on demand and explain infeasibility. Candidates evaluated during
research: Timefold Solver, OR-Tools CP-SAT, Choco-solver, JaCoP.

## Decision

Use OR-Tools CP-SAT (`com.google.ortools:ortools-java`) behind the engine's own
solver interface. No head-to-head solver benchmark will be run.

How CP-SAT covers the product needs:

| Need | CP-SAT mechanism |
|---|---|
| Pinned sessions | Fixed variables / restricted domains |
| Minimal-change re-solve | `addHint` from the previous timetable + change penalty in the objective |
| Progress and partial solutions | `CpSolverSolutionCallback` per improving solution |
| Cancellation | `stopSearch()` keeps the best solution found |
| Time limit | `max_time_in_seconds` |
| Infeasibility explanation | Hard constraints guarded by assumption literals + `sufficientAssumptionsForInfeasibility()`, shrunk towards a minimal core |

## Validation criteria

The decision is confirmed by the engine spike if all hold:

1. Reaches a feasible solution for the reference instance (a synthetic
   instance modeled on the Spanish XHSTT-ITC2011 instance, PRD §8) within 60 s.
2. Improves the soft score over a simple greedy construction baseline under the same time limit.
3. Returns a conflict core for deliberately infeasible synthetic instances.
4. Every returned solution passes the independent verifier.

If a criterion fails, this ADR is revisited with the measured evidence.

**Result (2026-12-29): confirmed.** Criteria 1, 3 and 4 held in the engine
spike ([spike report](../spike-report.md)). Criterion 2 held only at the
reference limit (60 s): CP-SAT's first solutions were worse than the greedy
baseline. Revisited with that evidence, the decision stands and CP-SAT is
seeded with the greedy timetable, keeping the better of the two; it is now
never worse than greedy and strictly better from 5 s on every benchmark
instance.

## Consequences

- The model is written with low-level boolean/integer variables; pruning
  variable domains (compatible rooms, availability) is required to keep the
  model size manageable. Splitting time and room assignment is a fallback.
- Hard constraints are real constraints, not penalties: there is no "hard
  score". Partial results for over-constrained problems need an explicit
  relaxation mode.
- Native binaries: Docker images must be glibc-based (Debian/Ubuntu), not Alpine.
- Multi-worker search is not deterministic; tests must assert invariants
  through the verifier, not exact solutions.
