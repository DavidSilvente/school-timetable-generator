# Engine spike report

Validation of [ADR-0001](adr/0001-use-or-tools-cp-sat.md) (OR-Tools CP-SAT),
roadmap step 4. Run on 2026-12-29.

## Verdict

CP-SAT is confirmed. In the spike, CP-SAT beat the greedy baseline only at
the reference limit (60 s). A follow-up seeds CP-SAT with the greedy timetable
and keeps the better of the two; CP-SAT is now never worse than greedy and
strictly better from 5 s on every instance ([follow-up](#follow-up-greedy-warm-start)).

| # | Criterion (ADR-0001) | Verdict | Evidence |
|---|---|---|---|
| 1 | Feasible solution for the reference instance within 60 s | Confirmed | `AT_MOST_ONE`: feasible by 5 s on all 3 seeds, optimal in 11–26 s on all 3 |
| 2 | Improves the soft score over a greedy baseline under the same time limit | Confirmed after the follow-up | Spike: worse than greedy at short limits (reference at 5 s: 430–442 vs 85–157). With the greedy warm start: never worse at any limit, strictly better from 5 s on all 9 instances; reference at 60 s 0 / 2 / 0 vs 85 / 157 / 114 |
| 3 | Conflict core for deliberately infeasible instances | Confirmed | 7 of 7 tested contradictions return a minimal core in 0.3–3.7 s (`CpSatDiagnoserTest`); an overload of Double periods still ends `UNKNOWN` |
| 4 | Every returned solution passes the independent verifier | Confirmed | 69 runs, every returned timetable feasible and `objective == SoftScore.total()` |

## Setup

- Apple M4, 10 cores, macOS 27.2.1, Java 25.0.5.1, OR-Tools 9.15.6755,
  CP-SAT with its default worker count. Load average 3.4 before the run and
  29.6 after. No other build ran, so the load is the benchmark itself
  (CP-SAT runs one search worker per core); timings are of a fully loaded
  machine. The numbers in this section and below are of the spike; the
  follow-up section has its own rerun.
- Command: `./gradlew :engine:benchmark` (about 9 min; not part of `check`).
  Raw tables are written to `engine/build/benchmark/results.md`.
- Instances: `SyntheticInstances` (test fixtures), three sizes × seeds 1–3,
  feasible by construction from a planted timetable. All four soft weights
  are non-zero; there is no reference timetable, so S4 is always 0.
- Solvers: `GreedySolver` once (deterministic), `CpSatSolver` in both H1–H3
  encodings under a ladder of time limits: 1, 5, 10 s (small, medium) and
  1, 5, 15, 60 s (reference).
- Time to first feasible is approximated by the smallest limit in the ladder
  that returns a timetable (progress events are FR-6, out of scope).

## Criterion 2: CP-SAT against greedy

Soft score (lower is better) at the largest limit of each size:

| Size, limit | Greedy (seeds 1 / 2 / 3) | `AT_MOST_ONE` | `NO_OVERLAP` |
|---|---|---|---|
| Small, 10 s | 93 / 82 / 128 | 8 / 2 / 2 | 78 / 66 / 79 |
| Medium, 10 s | 88 / 116 / 106 | **115** / 3 / 38 | 311 / 474 / 502 |
| Reference, 60 s | 85 / 157 / 114 | 0 / 2 / 0 | 53 / 62 / 44 |

Greedy finishes in under 0.1 s with a good score. CP-SAT's first solutions are
much worse (medium at 1 s: 801–877) and need several seconds to pass it. On
medium seed 1, 10 s is not enough (115 vs 88).

The follow-up below fixes this with a greedy warm start.

## Encodings of H1–H3 (formalization §5)

`AT_MOST_ONE` beats `NO_OVERLAP` on every instance and limit:

- First feasible on the reference instance: 5 s vs 15 s (`NO_OVERLAP`
  returns `UNKNOWN` at 1 s on every size).
- Final score: 0 / 2 / 0 vs 53 / 62 / 44 at 60 s; only `AT_MOST_ONE` proves
  optimality.

Decision: `AT_MOST_ONE` is the only encoding; `NO_OVERLAP` was removed in
the follow-up.

## Criterion 3: conflict cores

`CpSatDiagnoserTest` builds one infeasible variant per injected contradiction
(`InfeasibleInstances`, small instance, seed 1). For each one, the test checks
FR-4 by re-solving: the core is infeasible by itself, and removing any one
group makes it feasible.

| Injected contradiction | Minimal core | Time |
|---|---|---|
| Two Pins clash on a Teacher | `PIN` × 2, `TEACHER_CLASHES` | 0.3–0.7 s |
| Block whose Teachers share no available start | `BLOCK`, `TEACHER_AVAILABILITY` × 2, `LESSON_LOAD` | 0.5–0.7 s |
| Teacher with no two consecutive free Periods for a Double | `TEACHER_AVAILABILITY`, `LESSON_LOAD` | 0.6–0.7 s |
| Room demand of 36 periods for 35 Room-Slots | `ROOM_CLASHES` plus `LESSON_LOAD` and `ROOM_REQUIREMENT` of each Lesson of that Room type | 2.8–3.2 s |

| Teacher with 36 one-period Lessons in 35 Slots | `TEACHER_CLASHES` + `LESSON_LOAD` × 36 | 2.1 s |
| Class group with 36 one-period Lessons in 35 Slots | `CLASS_GROUP_CLASHES` + `LESSON_LOAD` × 36 | 2.2 s |
| Teacher with 30 Lessons and 29 available Slots | `TEACHER_CLASHES`, `TEACHER_AVAILABILITY` + `LESSON_LOAD` × 30 | 1.8 s |

Times include the test's own minimality check. The last three cases were
added after the independent verification found that plain overloads ended
`UNKNOWN`; redundant counts now prove them (formalization §5).

Known gap: more Double periods than pairs of consecutive Periods without a
Break (16 Doubles where 15 fit) still ends `UNKNOWN` within 10 s. The
diagnosis does not claim a core it has not proved, so the result is honest
but unhelpful; FR-3 pre-validation can catch this count before solving.

## Model size

The reference instance has 225 Lessons (an XHSTT "event" is a Lesson) and
394 Sessions, not the "about 225 Sessions" first estimated in
[formalization §6](formalization.md#6-size).

| Size | Lessons | Sessions | Session periods | Start variables (unpruned / after H10 / after H5) | Room variables |
|---|---|---|---|---|---|
| Small | 63 | 117 | 132 | 4,095 / 3,945 / ~2,960 | 21 |
| Medium | 130 | 240 | 270 | 8,400 / 8,100 / ~6,130 | 42 |
| Reference | 225 | 394 | 439 | 13,790 / 13,340 / ~10,080 | 56 |

## Caveats

- **The reference instance is easy.** 439 Session periods over 66 Teachers is
  6–7 periods per Teacher per week, and CP-SAT reaches a score of 0 on two
  seeds. It matches the published size of XHSTT-ITC2011 Spanish, not its
  difficulty. A harder variant (heavier Teacher loads, more Blocks) would test
  criterion 1 better.
  See [Harder reference instance](#harder-reference-instance).
- Synthetic instances only; one machine; three seeds.
- Multi-worker CP-SAT is not deterministic: a rerun gives other scores. Tests
  assert invariants through the Verifier, not exact values (ADR-0001).
- S4 (changes against a reference) is not exercised by the benchmark; it is
  covered by `CpSatSolverTest`.

## Follow-up: greedy warm start

Without a Reference timetable, `CpSatSolver` now runs the greedy baseline
first (under 0.1 s, charged to the time limit), passes its timetable to
CP-SAT as `addHint`, and returns the greedy timetable when CP-SAT has none or
a worse one. (Greedy has since gained a repair phase for when its construction
gets stuck, and a share of at most 25 % of the time limit; see
[formalization](formalization.md) § 5.) The hint alone was not enough: in a first rerun CP-SAT still
returned `UNKNOWN` at 1 s on the reference instance and 701 vs 116 at 1 s on
medium seed 2. An `INFEASIBLE` proof is never replaced.

Rerun with `AT_MOST_ONE` only (`./gradlew :engine:benchmark`, 2 min 31 s,
load average 7.9 before and 16.3 after), soft score per limit, seeds 1 / 2 / 3:

| Size | Greedy | CP-SAT 1 s | 5 s | 10 s / 15 s | 60 s |
|---|---|---|---|---|---|
| Small | 93 / 82 / 128 | 73 / 30 / 95 | 24 / 7 / 22 | 0 / 2 / 16 (10 s) | — |
| Medium | 88 / 116 / 106 | 88 / 116 / 106 | 0 / 33 / 31 | 0 / 16 / 0 (10 s) | — |
| Reference | 85 / 157 / 114 | 85 / 157 / 114 | 22 / 102 / 26 | 0 / 2 / 0 (15 s) | 0 / 2 / 0 |

- Never worse than greedy at any limit; at 1 s on medium and reference the
  result is the greedy timetable itself.
- The reference instance now has a timetable at 1 s (it was `UNKNOWN`) and
  is solved to optimality within 15 s on all three seeds.
- Every returned timetable passed the Verifier with `objective ==
  SoftScore.total()` (criterion 4).

## Harder reference instance

Run on 2026-12-30, on top of the warm-started solver; the engine was not tuned.
`REFERENCE_HARD` is a fourth size in `SyntheticInstances`, next to
`REFERENCE`, which stays the PRD §8 instance and the baseline comparable with
the sections above. Same Time grid, 4 Rooms, 21 Class groups, 66 Teachers,
soft weights and seeds; feasible by construction from a planted timetable
(tested with the Verifier on seeds 0–9). The other sizes generate the same
instances as before.

| Measured, seeds 1–3 | Reference | Harder reference |
|---|---|---|
| Lessons | 225 | 253 |
| Sessions | 394 | 500 |
| Session periods | 439 | 549 |
| Periods per Teacher, average (min–max) | 6.65 (6–7) | 8.32 (8–9), +25% |
| Simultaneous blocks | 15 (7 Elective, 8 lab split) | 30 (20 Elective, 10 lab split) |
| Double periods | 45 | 49 |
| Start variables after H10 and H5 | 10,070–10,099 | 12,826–12,981 |
| Room variables | 56 | 64 |

The blocks do not double kind by kind: a split holds both labs for a Double
period, and at most 15 Doubles fit in a week. 10 splits always fit wherever
they land; the other blocks are Electives, and 15 one-period Lessons were
removed to keep the load at +25%.

### NFR-3 verdict

**Met.** Measured on an idle machine (see load conditions), CP-SAT returned a
feasible timetable for the harder instance within 60 s in 9 of 9 solves
(3 seeds × 3 runs), at the latest by the 5 s limit. The margin in quality is
gone, though: no solve was proved optimal (the reference instance: 9 of 9 at
60 s), and the 60 s score stays far from 0.

- First feasible, by smallest limit of the ladder: 1 s on seeds 1 and 3 (the
  greedy timetable itself). On seed 2 the greedy baseline finds no timetable,
  so there is no warm start: `UNKNOWN` at 1 s, feasible at 5 s in all three
  runs.
- CP-SAT was never worse than greedy, and strictly better at 60 s on all
  seeds in all runs. Greedy took under 0.2 s per solve.
- Optimality proofs on the reference instance: 9 of 9 at 60 s and 8 of 9 at
  15 s. On the harder one: none at any limit.

### Soft score over time

Idle machine. Lower is better. A cell with three values gives runs 1 / 2 / 3; a
single value was the same in all three; `none` is `UNKNOWN`.

Reference:

| Seed | Greedy | CP-SAT 1 s | 5 s | 15 s | 60 s |
|---|---|---|---|---|---|
| 1 | 85 | 85 | 46 / 0 / 14 | 0 | 0 |
| 2 | 157 | 157 | 89 / 93 / 84 | 2 | 2 |
| 3 | 114 | 114 | 62 / 60 / 60 | 0 / 8 / 0 | 0 |

Harder reference:

| Seed | Greedy | CP-SAT 1 s | 5 s | 15 s | 60 s |
|---|---|---|---|---|---|
| 1 | 323 | 323 | 284 / 293 / 289 | 191 / 189 / 200 | 90 / 123 / 123 |
| 2 | none | none | 1014 / 924 / 963 | 580 / 506 / 493 | 413 / 230 / 330 |
| 3 | 381 | 381 | 350 / 361 / 348 | 252 / 230 / 231 | 168 / 161 / 162 |

Multi-worker CP-SAT is not deterministic: at 60 s seed 2 still ranges over
230–413 between runs with similar starting load, while seeds 1 and 3 range over
90–123 and 161–168.

### Comparison with the loaded-machine run

An earlier measurement of the same code was taken while other Gradle builds ran
in sibling worktrees (1 min load average 21–33 before each run). Harder
reference, range over its three runs against the idle ones:

| Seed | 15 s loaded | 15 s idle | 60 s loaded | 60 s idle |
|---|---|---|---|---|
| 1 | 226–296 | 189–200 | 130–192 | 90–123 |
| 2 | 578–1032 | 493–580 | 333–579 | 230–413 |
| 3 | 279–372 | 230–252 | 154–264 | 161–168 |

Scores are lower on the idle machine and vary less, although the best loaded
60 s result of seed 3 (154) beat all idle ones. Seed 2 was first feasible at
5 s in every idle run; loaded, one run needed 15 s. The NFR-3 verdict and the
lack of optimality proofs on the harder instance are the same in both.

### Load conditions

Apple M4, 10 cores, macOS 27.2.1, Java 25.0.5.1. `./gradlew :engine:benchmark`
three times in sequence, each started once the 1 min load average had dropped to
4 or less, with no other build, test or container started alongside (ordinary
desktop applications stayed open).

| Run | Wall time | `uptime` 1 / 5 / 15 min, before | after | Load average in results.md, before / after |
|---|---|---|---|---|
| 1 | 7 min 44 s | 3.82 / 8.06 / 15.61 | 28.70 / 22.72 / 20.10 | 12.2 / 28.7 |
| 2 | 6 min 52 s | 3.49 / 14.25 / 17.06 | 34.26 / 25.15 / 20.93 | 3.5 / 34.3 |
| 3 | 6 min 50 s | 3.30 / 14.46 / 17.23 | 27.93 / 22.55 / 20.10 | 3.3 / 27.9 |

The high load after each run comes from the benchmark's own solver workers, not
from other work. Run 1 also compiled the project from scratch, which is why
results.md, written when the benchmark itself starts, shows 12.2 before. The 5
and 15 min averages were still decaying from earlier activity.

All three runs passed the benchmark's criterion 4 assertion (every returned
timetable feasible and `objective == SoftScore.total()`). Each run also covers
the small and medium sizes; `engine/build/benchmark/results.md` holds the raw
rows of the last run only.

## Raw results (spike)

### Instances

| size | seed | Teachers | Class groups | Lessons | Sessions | Session periods | Blocks | start vars unpruned | after H10 | after H10 and H5 | Room vars |
|---|---|---|---|---|---|---|---|---|---|---|---|
| SMALL | 1 | 10 | 6 | 63 | 117 | 132 | 5 | 4095 | 3945 | 2951 | 21 |
| SMALL | 2 | 10 | 6 | 63 | 117 | 132 | 5 | 4095 | 3945 | 3003 | 21 |
| SMALL | 3 | 10 | 6 | 63 | 117 | 132 | 5 | 4095 | 3945 | 2936 | 21 |
| MEDIUM | 1 | 30 | 12 | 130 | 240 | 270 | 10 | 8400 | 8100 | 6064 | 42 |
| MEDIUM | 2 | 30 | 12 | 130 | 240 | 270 | 10 | 8400 | 8100 | 6197 | 42 |
| MEDIUM | 3 | 30 | 12 | 130 | 240 | 270 | 10 | 8400 | 8100 | 6123 | 42 |
| REFERENCE | 1 | 66 | 21 | 225 | 394 | 439 | 15 | 13790 | 13340 | 10084 | 56 |
| REFERENCE | 2 | 66 | 21 | 225 | 394 | 439 | 15 | 13790 | 13340 | 10099 | 56 |
| REFERENCE | 3 | 66 | 21 | 225 | 394 | 439 | 15 | 13790 | 13340 | 10070 | 56 |

### Runs

Soft score columns are weighted costs from the Verifier.

| size | seed | solver | limit s | status | elapsed s | objective | Verifier | total | S1 | S2 | S3 | S4 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| SMALL | 1 | greedy | 10 | FEASIBLE | 0.06 | 93 | feasible | 93 | 52 | 21 | 20 | 0 |
| SMALL | 1 | AT_MOST_ONE | 1 | FEASIBLE | 1.18 | 70 | feasible | 70 | 0 | 36 | 34 | 0 |
| SMALL | 1 | AT_MOST_ONE | 5 | FEASIBLE | 5.07 | 38 | feasible | 38 | 0 | 0 | 38 | 0 |
| SMALL | 1 | AT_MOST_ONE | 10 | FEASIBLE | 10.09 | 8 | feasible | 8 | 4 | 0 | 4 | 0 |
| SMALL | 1 | NO_OVERLAP | 1 | UNKNOWN | 0.92 | - | - | - | - | - | - | - |
| SMALL | 1 | NO_OVERLAP | 5 | FEASIBLE | 5.03 | 128 | feasible | 128 | 64 | 36 | 28 | 0 |
| SMALL | 1 | NO_OVERLAP | 10 | FEASIBLE | 10.04 | 78 | feasible | 78 | 32 | 18 | 28 | 0 |
| SMALL | 2 | greedy | 10 | FEASIBLE | 0.04 | 82 | feasible | 82 | 40 | 6 | 36 | 0 |
| SMALL | 2 | AT_MOST_ONE | 1 | FEASIBLE | 1.05 | 26 | feasible | 26 | 0 | 0 | 26 | 0 |
| SMALL | 2 | AT_MOST_ONE | 5 | OPTIMAL | 4.41 | 2 | feasible | 2 | 0 | 0 | 2 | 0 |
| SMALL | 2 | AT_MOST_ONE | 10 | OPTIMAL | 8.75 | 2 | feasible | 2 | 0 | 0 | 2 | 0 |
| SMALL | 2 | NO_OVERLAP | 1 | UNKNOWN | 0.90 | - | - | - | - | - | - | - |
| SMALL | 2 | NO_OVERLAP | 5 | FEASIBLE | 5.03 | 117 | feasible | 117 | 56 | 27 | 34 | 0 |
| SMALL | 2 | NO_OVERLAP | 10 | FEASIBLE | 10.04 | 66 | feasible | 66 | 28 | 12 | 26 | 0 |
| SMALL | 3 | greedy | 10 | FEASIBLE | 0.03 | 128 | feasible | 128 | 52 | 42 | 34 | 0 |
| SMALL | 3 | AT_MOST_ONE | 1 | FEASIBLE | 1.04 | 46 | feasible | 46 | 0 | 0 | 46 | 0 |
| SMALL | 3 | AT_MOST_ONE | 5 | FEASIBLE | 5.04 | 5 | feasible | 5 | 0 | 3 | 2 | 0 |
| SMALL | 3 | AT_MOST_ONE | 10 | OPTIMAL | 8.36 | 2 | feasible | 2 | 0 | 0 | 2 | 0 |
| SMALL | 3 | NO_OVERLAP | 1 | UNKNOWN | 0.91 | - | - | - | - | - | - | - |
| SMALL | 3 | NO_OVERLAP | 5 | FEASIBLE | 5.04 | 152 | feasible | 152 | 88 | 30 | 34 | 0 |
| SMALL | 3 | NO_OVERLAP | 10 | FEASIBLE | 10.11 | 79 | feasible | 79 | 0 | 51 | 28 | 0 |
| MEDIUM | 1 | greedy | 10 | FEASIBLE | 0.05 | 88 | feasible | 88 | 44 | 12 | 32 | 0 |
| MEDIUM | 1 | AT_MOST_ONE | 1 | FEASIBLE | 1.08 | 877 | feasible | 877 | 772 | 21 | 84 | 0 |
| MEDIUM | 1 | AT_MOST_ONE | 5 | FEASIBLE | 5.12 | 218 | feasible | 218 | 72 | 102 | 44 | 0 |
| MEDIUM | 1 | AT_MOST_ONE | 10 | FEASIBLE | 10.33 | 115 | feasible | 115 | 20 | 87 | 8 | 0 |
| MEDIUM | 1 | NO_OVERLAP | 1 | UNKNOWN | 0.80 | - | - | - | - | - | - | - |
| MEDIUM | 1 | NO_OVERLAP | 5 | FEASIBLE | 5.07 | 556 | feasible | 556 | 360 | 132 | 64 | 0 |
| MEDIUM | 1 | NO_OVERLAP | 10 | FEASIBLE | 10.11 | 311 | feasible | 311 | 136 | 141 | 34 | 0 |
| MEDIUM | 2 | greedy | 10 | FEASIBLE | 0.04 | 116 | feasible | 116 | 56 | 24 | 36 | 0 |
| MEDIUM | 2 | AT_MOST_ONE | 1 | FEASIBLE | 1.09 | 860 | feasible | 860 | 724 | 42 | 94 | 0 |
| MEDIUM | 2 | AT_MOST_ONE | 5 | FEASIBLE | 5.11 | 125 | feasible | 125 | 8 | 105 | 12 | 0 |
| MEDIUM | 2 | AT_MOST_ONE | 10 | FEASIBLE | 10.10 | 3 | feasible | 3 | 0 | 3 | 0 | 0 |
| MEDIUM | 2 | NO_OVERLAP | 1 | UNKNOWN | 0.68 | - | - | - | - | - | - | - |
| MEDIUM | 2 | NO_OVERLAP | 5 | FEASIBLE | 5.07 | 562 | feasible | 562 | 356 | 126 | 80 | 0 |
| MEDIUM | 2 | NO_OVERLAP | 10 | FEASIBLE | 10.08 | 474 | feasible | 474 | 336 | 78 | 60 | 0 |
| MEDIUM | 3 | greedy | 10 | FEASIBLE | 0.06 | 106 | feasible | 106 | 40 | 30 | 36 | 0 |
| MEDIUM | 3 | AT_MOST_ONE | 1 | FEASIBLE | 1.09 | 801 | feasible | 801 | 696 | 15 | 90 | 0 |
| MEDIUM | 3 | AT_MOST_ONE | 5 | FEASIBLE | 5.16 | 68 | feasible | 68 | 0 | 0 | 68 | 0 |
| MEDIUM | 3 | AT_MOST_ONE | 10 | FEASIBLE | 10.11 | 38 | feasible | 38 | 4 | 12 | 22 | 0 |
| MEDIUM | 3 | NO_OVERLAP | 1 | UNKNOWN | 0.72 | - | - | - | - | - | - | - |
| MEDIUM | 3 | NO_OVERLAP | 5 | FEASIBLE | 5.07 | 713 | feasible | 713 | 596 | 63 | 54 | 0 |
| MEDIUM | 3 | NO_OVERLAP | 10 | FEASIBLE | 10.10 | 502 | feasible | 502 | 284 | 150 | 68 | 0 |
| REFERENCE | 1 | greedy | 60 | FEASIBLE | 0.06 | 85 | feasible | 85 | 40 | 15 | 30 | 0 |
| REFERENCE | 1 | AT_MOST_ONE | 1 | UNKNOWN | 1.11 | - | - | - | - | - | - | - |
| REFERENCE | 1 | AT_MOST_ONE | 5 | FEASIBLE | 5.19 | 442 | feasible | 442 | 328 | 36 | 78 | 0 |
| REFERENCE | 1 | AT_MOST_ONE | 15 | OPTIMAL | 13.27 | 0 | feasible | 0 | 0 | 0 | 0 | 0 |
| REFERENCE | 1 | AT_MOST_ONE | 60 | OPTIMAL | 11.20 | 0 | feasible | 0 | 0 | 0 | 0 | 0 |
| REFERENCE | 1 | NO_OVERLAP | 1 | UNKNOWN | 1.09 | - | - | - | - | - | - | - |
| REFERENCE | 1 | NO_OVERLAP | 5 | UNKNOWN | 5.24 | - | - | - | - | - | - | - |
| REFERENCE | 1 | NO_OVERLAP | 15 | FEASIBLE | 15.18 | 694 | feasible | 694 | 508 | 72 | 114 | 0 |
| REFERENCE | 1 | NO_OVERLAP | 60 | FEASIBLE | 60.33 | 53 | feasible | 53 | 8 | 15 | 30 | 0 |
| REFERENCE | 2 | greedy | 60 | FEASIBLE | 0.09 | 157 | feasible | 157 | 60 | 27 | 70 | 0 |
| REFERENCE | 2 | AT_MOST_ONE | 1 | UNKNOWN | 0.99 | - | - | - | - | - | - | - |
| REFERENCE | 2 | AT_MOST_ONE | 5 | FEASIBLE | 5.15 | 430 | feasible | 430 | 240 | 138 | 52 | 0 |
| REFERENCE | 2 | AT_MOST_ONE | 15 | FEASIBLE | 15.19 | 85 | feasible | 85 | 16 | 57 | 12 | 0 |
| REFERENCE | 2 | AT_MOST_ONE | 60 | OPTIMAL | 26.43 | 2 | feasible | 2 | 0 | 0 | 2 | 0 |
| REFERENCE | 2 | NO_OVERLAP | 1 | UNKNOWN | 1.13 | - | - | - | - | - | - | - |
| REFERENCE | 2 | NO_OVERLAP | 5 | UNKNOWN | 5.26 | - | - | - | - | - | - | - |
| REFERENCE | 2 | NO_OVERLAP | 15 | FEASIBLE | 15.18 | 1221 | feasible | 1221 | 968 | 117 | 136 | 0 |
| REFERENCE | 2 | NO_OVERLAP | 60 | FEASIBLE | 60.18 | 62 | feasible | 62 | 4 | 18 | 40 | 0 |
| REFERENCE | 3 | greedy | 60 | FEASIBLE | 0.05 | 114 | feasible | 114 | 44 | 24 | 46 | 0 |
| REFERENCE | 3 | AT_MOST_ONE | 1 | UNKNOWN | 1.12 | - | - | - | - | - | - | - |
| REFERENCE | 3 | AT_MOST_ONE | 5 | FEASIBLE | 5.12 | 387 | feasible | 387 | 168 | 153 | 66 | 0 |
| REFERENCE | 3 | AT_MOST_ONE | 15 | OPTIMAL | 13.61 | 0 | feasible | 0 | 0 | 0 | 0 | 0 |
| REFERENCE | 3 | AT_MOST_ONE | 60 | OPTIMAL | 12.92 | 0 | feasible | 0 | 0 | 0 | 0 | 0 |
| REFERENCE | 3 | NO_OVERLAP | 1 | UNKNOWN | 1.02 | - | - | - | - | - | - | - |
| REFERENCE | 3 | NO_OVERLAP | 5 | UNKNOWN | 5.14 | - | - | - | - | - | - | - |
| REFERENCE | 3 | NO_OVERLAP | 15 | FEASIBLE | 15.15 | 581 | feasible | 581 | 352 | 99 | 130 | 0 |
| REFERENCE | 3 | NO_OVERLAP | 60 | FEASIBLE | 60.19 | 44 | feasible | 44 | 0 | 18 | 26 | 0 |
