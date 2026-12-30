# XHSTT SpainSchool, phase 1 and phase 2 wave 1

Run on 2026-12-30. The engine solves the part of the XHSTT
[SpainSchool](https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/)
instance that its model expresses, and an own evaluator scores the result with
the XHSTT cost function. Phase 1 changed no model constraint, verifier rule or
solver. Wave 1 of phase 2 changed the [formalization](formalization.md), the
Verifier and the solvers for S3: Teachers and Class groups take weighted
Undesired sets. The results below are those of wave 1.

The evaluator reproduces the cost of all five solutions shipped with the
instance, among them FET's (infeasibility 3, objective 5966) and the best
published ones (infeasibility 0, objective 335).

The instance's licence does not allow redistribution, so it is not committed:
`./gradlew :engine:xhsttRun` downloads it into `engine/build/xhstt/`, checks
its SHA-256, solves it and prints the figures below. `./gradlew check` does not
need it.

## Mapping

One event is one Lesson with as many Sessions of length 1 as its duration.
Classes are Class groups without Divisions and teachers are Teachers. XHSTT has
no capacities, so every Room takes any audience.
The result has 227 Lessons, 443 Sessions, 70 Teachers, 22 Class groups and 2
Rooms; the extra ones come from preassigned rooms:

- **A Session holds one Room.** 17 events need a gym (GIM) and a court (PISTA)
  at once. The role whose rooms have fewer unavailable times is kept (GIM), and
  GIM1 and GIM2 are the two Rooms. PISTA is dropped.
- **Preassigned PISTA1 and PISTA2** (`Event360`, `Event725`) are never assigned
  by the solver, so each is a Teacher: it cannot clash and keeps its
  unavailable times.
- **Preassigned GIM1 and GIM2** (`Event360`) must keep the solver from giving
  those Rooms away. Each is held by a placeholder Lesson with its own Teacher
  and Class group, in a Simultaneous block with the event. A placeholder takes
  any Room of the type, which is exact here because `Event360` preassigns both
  gyms; an event preassigning only some Rooms of a type has them listed as
  dropped from AvoidClashes.

The import lists what it drops, with the number of points of application, and
rejects shapes it cannot map at all (a resource without a required
AvoidClashes, rooms that would need two Room types, days of unequal length).

| XHSTT constraint | Required / weight | Outcome | Dropped points |
|---|---|---|---|
| AssignTime | hard | expressed (H4) | — |
| SplitEvents (duration 1) | hard | expressed (Session length 1) | — |
| AvoidClashes | hard | expressed (H1–H3) | — |
| AvoidUnavailableTimes, teachers and preassigned PISTA | hard | expressed (H5) | — |
| AssignResource GIM, PreferResources GIM | hard | expressed (H4, H6/H7) | — |
| AssignResource PISTA | hard | post-solve | 17 events |
| PreferResources PISTA | hard | post-solve | 17 events |
| SpreadEvents `courses` (≤ 1 a day) | hard | expressed (S2, weight 1000) | — |
| SpreadEvents `links` | soft 100 | dropped | 75 groups |
| SpreadEvents `MWF_100` / `MWF_95` | soft 10 / 5 | dropped | 12 / 45 groups |
| SpreadEvents `TWT_100` / `TWT_95` | soft 10 / 10 | dropped | 4 / 2 groups |
| SpreadEvents `95_2` / `50_3` / `80_3` / `100_3` | soft 5 / 1 / 3 / 10 | dropped | 49 / 4 / 2 / 70 groups |
| AvoidUnavailableTimes `last-hour` (classes) | soft 100 | expressed (S3, one Undesired set of weight 100 per class) | — |
| ClusterBusyTimes (6 constraints) | soft 100 | expressed (S5, one maximum of days of weight 100 per teacher) | — |
| LimitBusyTimes (≤ 6 a day) | soft 100 | expressed (S6, a daily maximum of weight 100 on 66 teachers) | — |

In total 11 of 79 constraints are dropped, 297 points: 2 of the 62 hard ones
and 9 of the 17 soft ones.

**Busy-time limits as Teacher limits.** A ClusterBusyTimes or LimitBusyTimes
maps when its time groups are the Days, each once, and it has no minimum: its
Linear cost is then the S5 or S6 deviation times its weight. A required one
becomes a hard limit (H11, H12). On a Class group or a Room, or in any other
shape, it is dropped.

**Soft AvoidUnavailableTimes as S3.** On a class or a teacher it becomes an
Undesired set with the constraint's weight; on a Room it is dropped, as is a
hard one on a class. `last-hour` gives 20 Class groups one set of weight 100.
A Class group pays each occupied Period of the set once, as XHSTT counts a busy
time of a resource.

**Hard SpreadEvents as S2.** The two mean the same here: each event group of
`courses` is one event with 0–1 starts on each Day, and the 80 events it leaves
out last one period, so S2 cannot penalize them. S2 weighs 1000 and
`last-hour` 100. S2 is still soft and does not dominate in theory: an excess
that saved more than ten last-hour Periods would pay off, and the evaluator
would count it as infeasibility. None of these runs left one. The placeholder
Lessons of `Event360` count its spread three times in our score.

**Post-solve.** Each PISTA role is then filled with a court that is free and
available at the Session's time, without moving anything. The figures are given
with and without it.

## Results

Apple M4, 10 cores, macOS 27.2.1, one JVM, no other build or test ran
alongside. Time limit 60 s. `uptime` load averages (1 / 5 / 15 min) went from
2.09 / 11.00 / 13.43 before the first solve to 7.18 / 11.26 / 13.44 after the
last. The 5 and 15 minute averages still carried load tests run minutes earlier
on another branch.

| Solve | `uptime` before → after | Status, time | Our score | XHSTT without post-solve | with post-solve |
|---|---|---|---|---|---|
| Greedy | 2.09 11.00 13.43 → 2.09 11.00 13.43 | `UNKNOWN`, 0.2 s | — | — | — |
| CP-SAT 1 | 2.00 10.54 13.23 → 4.24 10.86 13.33 | `OPTIMAL`, 5.7 s | 0 | 33 / 4928 | 7 / 4928 |
| CP-SAT 2 | 4.24 10.86 13.33 → 5.02 10.91 13.33 | `OPTIMAL`, 4.3 s | 0 | 33 / 4705 | 4 / 4705 |
| CP-SAT 3 | 5.02 10.91 13.33 → 7.18 11.26 13.44 | `OPTIMAL`, 4.3 s | 0 | 33 / 4888 | 3 / 4888 |
| FET 5.16.0 (shipped) | | | | 3 / 5966 | |
| Best published (shipped) | | | | 0 / 335 | |

Costs are infeasibility / objective. Every timetable passed the Verifier with
no hard violation and a Soft score equal to the solver's objective. All solves
proved optimality in under 6 s, so other time limits were not measured. Greedy
has no backtracking and found no complete timetable.

The objective fell from 13539–13632 in phase 1 to 4705–4928. It now beats FET's
5966, but it is still about 14 times the best published 335, and infeasibility
is no better than FET's: 3 in one run, 4 and 7 in the others. Of the instance's
soft constraints the solver sees only `last-hour`: a timetable that keeps it and
the hard daily limit of `courses` scores 0, and the rest of its XHSTT objective
is incidental.

### Cost by constraint

| Constraint | Cost in runs 1 / 2 / 3 |
|---|---|
| AvoidUnavailableTimes `last-hour` | 0 / 0 / 0 |
| SpreadEvents `links` | 2700 / 2300 / 2500 |
| SpreadEvents `100_3` | 780 / 910 / 930 |
| ClusterBusyTimes (all six) | 900 / 900 / 900 |
| SpreadEvents `MWF_95` | 270 / 260 / 260 |
| SpreadEvents, the other six | 278 / 335 / 298 |
| LimitBusyTimes | 0 / 0 / 0 |

### The remaining infeasibility

Without post-solve, 33 is the duration of the 17 events whose PISTA is left
unassigned. With it, 7, 4 and 3 Sessions stay open, against 1 in phase 1:

| Run | Left open |
|---|---|
| 1 | `Event329` `Dijous_6`; `Event333` `Dilluns_6`; `Event335` `Dimarts_6`; `Event339` `Dimecres_6`; `Event356` `Dimarts_6`, `Dimecres_6`; `Event362` `Dilluns_6` |
| 2 | `Event333` `Dilluns_6`; `Event341` `Dijous_6`; `Event345` `Dimarts_6`; `Event362` `Dimarts_6` |
| 3 | `Event333` `Dilluns_6`; `Event356` `Dimarts_6`; `Event362` `Dilluns_1` |

The PISTA role is not in the model, so the solver does not keep a court free for
these events. Avoiding the last Period leaves classes fewer times, which likely
packs PISTA events into times where no court is free and available; 13 of the 14
open Sessions are in the sixth Period. How many stay open depends on the
timetable found, so `XhsttRunTest` asserts only fewer than 33 with post-solve,
and that `last-hour` costs 0, the same as our S3.

## Phase 2

Wave 1 did the Undesired sets of Class groups, which express `last-hour`. What
remains, by what each would recover, infeasibility first:

1. **Two Rooms per Session** (a list of required Room types): the only hard gap
   left, and the cause of the infeasibility of 3–7.
2. **SpreadEvents over groups of events and sets of days**, with minimum and
   maximum (about 3800–4000, of which `links` 2300–2700).

Wave 2 did the Teacher limits, which express ClusterBusyTimes (a maximum of
days, 900 before) and LimitBusyTimes (a daily maximum, PRD D3).

The soft ones need a weight per constraint: today only S3 and the Teacher
limits have one.
