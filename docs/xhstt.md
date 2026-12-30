# XHSTT SpainSchool, phase 1 and phase 2 waves 1 and 2 (front C)

Run on 2026-12-30. The engine solves the part of the XHSTT
[SpainSchool](https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/)
instance that its model expresses, and an own evaluator scores the result with
the XHSTT cost function. Phase 1 changed no model constraint, verifier rule or
solver. Wave 1 of phase 2 changed the [formalization](formalization.md), the
Verifier and the solvers for S3: Teachers and Class groups take weighted
Undesired sets. Front C of wave 2 changed them for Teacher limits: a maximum of
busy days (S5, H11) and of busy Periods a day (S6, H12). The results below are
those of this front alone on main. Front A (Room roles, PR #28) and front B
(spread rules) are on separate branches, and the figures change when they
combine.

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
alongside: the run waited for a 1 minute load below 3, and a CPU sampler every
15 s showed only the test JVM busy. Time limit 60 s. `uptime` load averages
(1 / 5 / 15 min) went from 2.91 / 12.36 / 14.62 before the first solve to
10.27 / 13.09 / 14.79 after the last. The 5 and 15 minute averages still carried
earlier runs.

| Solve | `uptime` before → after | Status, time | Our score | XHSTT without post-solve | with post-solve |
|---|---|---|---|---|---|
| Greedy | 2.91 12.36 14.62 → 2.91 12.36 14.62 | `UNKNOWN`, 0.3 s | — | — | — |
| CP-SAT 1 | 3.36 12.15 14.52 → 6.85 12.73 14.71 | `OPTIMAL`, 8.0 s | 0 | 33 / 4200 | 7 / 4200 |
| CP-SAT 2 | 6.85 12.73 14.71 → 9.24 12.94 14.75 | `OPTIMAL`, 10.4 s | 0 | 33 / 3414 | 6 / 3414 |
| CP-SAT 3 | 9.24 12.94 14.75 → 10.27 13.09 14.79 | `OPTIMAL`, 8.5 s | 0 | 33 / 2956 | 9 / 2956 |
| FET 5.16.0 (shipped) | | | | 3 / 5966 | |
| Best published (shipped) | | | | 0 / 335 | |

Costs are infeasibility / objective. Every timetable passed the Verifier with
no hard violation and a Soft score equal to the solver's objective. All solves
proved optimality in under 11 s, so other time limits were not measured. Greedy
has no backtracking and found no complete timetable.

Against wave 1, the objective went from 4705–4928 to 2956–4200, and
ClusterBusyTimes from 900 to 0. It beats FET's 5966 but is still about 9 to 13
times the best published 335. Infeasibility after post-solve went from 3–7 to
6–9, worse than FET's 3 in every run, and solve times from 4.3–5.7 s to
8.0–10.4 s. Of the instance's soft constraints the solver now sees `last-hour`,
ClusterBusyTimes and LimitBusyTimes: a timetable that keeps them and the hard
daily limit of `courses` scores 0, and the rest of its XHSTT objective, all
SpreadEvents, is incidental.

### Cost by constraint

| Constraint | Cost in runs 1 / 2 / 3 |
|---|---|
| AvoidUnavailableTimes `last-hour` | 0 / 0 / 0 |
| ClusterBusyTimes (all six) | 0 / 0 / 0 |
| LimitBusyTimes | 0 / 0 / 0 |
| SpreadEvents `links` | 2700 / 2100 / 1600 |
| SpreadEvents `100_3` | 950 / 800 / 750 |
| SpreadEvents `MWF_95` | 265 / 240 / 285 |
| SpreadEvents, the other six | 285 / 274 / 321 |

### The remaining infeasibility

Without post-solve, 33 is the duration of the 17 events whose PISTA is left
unassigned. With it, 7, 6 and 9 Sessions stay open, against 7, 4 and 3 in
wave 1 and 1 in phase 1:

| Run | Left open |
|---|---|
| 1 | `Event329` `Dimarts_6`, `Dijous_6`; `Event347` `Dilluns_6`, `Dimarts_6`; `Event349` `Dijous_6`; `Event358` `Divendres_5`, `Dilluns_6` |
| 2 | `Event333` `Dilluns_6`; `Event335` `Divendres_5`; `Event345` `Dijous_6`; `Event358` `Divendres_5`; `Event366` `Dijous_1`; `Event546` `Dimarts_6` |
| 3 | `Event329` `Dimarts_6`, `Dijous_6`; `Event339` `Dimecres_6`, `Dilluns_6`; `Event343` `Dilluns_6`, `Dijous_6`; `Event347` `Dimarts_6`; `Event356` `Dimecres_6`; `Event366` `Dilluns_3` |

The PISTA role is not in the model, so the solver does not keep a court free for
these events. Avoiding the last Period leaves classes fewer times, which likely
packs PISTA events into times where no court is free and available; 17 of the 22
open Sessions are in the sixth Period. How many stay open depends on the
timetable found, so `XhsttRunTest` asserts only fewer than 33 with post-solve,
that `last-hour` costs 0, and that each Teacher limit term of our score is the
XHSTT cost of the constraint it maps.

## Phase 2

Wave 1 did the Undesired sets of Class groups, which express `last-hour`. The
items of wave 2:

1. **Two Rooms per Session** (a list of required Room types): the only hard gap
   left on this branch, and the cause of the infeasibility of 6–9. Front A,
   PR #28.
2. **SpreadEvents over groups of events and sets of days**, with minimum and
   maximum (about 3000–4200 in these runs, of which `links` 1600–2700).
   Front B.
3. **A maximum of days per Teacher**, which expresses ClusterBusyTimes (900
   before): done in front C.
4. **A maximum of Periods a day per Teacher** (PRD D3), which expresses
   LimitBusyTimes: done in front C.

The soft ones need a weight per constraint: on this branch only S3 and the
Teacher limits have one.
