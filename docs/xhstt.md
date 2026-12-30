# XHSTT SpainSchool, phase 1 and phase 2 wave 2: several Rooms, Teacher limits and spread rules

Run on 2026-12-30. The engine solves the part of the XHSTT
[SpainSchool](https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/)
instance that its model expresses, and an own evaluator scores the result with
the XHSTT cost function. Phase 1 changed no model constraint, verifier rule or
solver. Wave 1 of phase 2 changed the [formalization](formalization.md), the
Verifier and the solvers for S3: Teachers and Class groups take weighted
Undesired sets. In wave 2, front A lets a Lesson require several Rooms, front B
added spread rules (H13 and S2) over groups of Lessons and sets of days, and
front C added Teacher limits: a maximum of busy days (S5, H11) and of busy
Periods a day (S6, H12).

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
The result has 231 Lessons, 445 Sessions, 68 Teachers, 22 Class groups and 4
Rooms (GIM1, GIM2, PISTA1, PISTA2); 6 of the Lessons, with 2 of the Teachers and
Class groups, only close a court.

- **Room roles.** Each role to assign is a required Room type named after it:
  17 events need a gym (GIM) and a court (PISTA) at once.
- **Preassigned Rooms** (`Event360`, `Event725`) add one role of their type each,
  so the solver cannot give them away. A role takes any Room of the type, which
  is exact here because both events preassign every Room of the types they use;
  an event preassigning only some Rooms of a type has them listed as dropped
  from AvoidClashes.
- **Unavailable courts.** The model has no unavailability of Rooms, so each
  unavailable time of PISTA1 and PISTA2 is a Lesson with its own Teacher and
  Class group, pinned there with that court (H8, H3).
- A preassigned resource that is never assigned is a Teacher: it
  cannot clash and keeps its unavailable times. SpainSchool has no such Room.

The import lists what it drops, with the number of points of application, and
rejects shapes it cannot map at all (a resource without a required
AvoidClashes, a room that two roles allow and so would need two Room types,
days of unequal length).

| XHSTT constraint | Required / weight | Outcome | Dropped points |
|---|---|---|---|
| AssignTime | hard | expressed (H4) | — |
| SplitEvents (duration 1) | hard | expressed (Session length 1) | — |
| AvoidClashes | hard | expressed (H1–H3) | — |
| AvoidUnavailableTimes, teachers | hard | expressed (H5) | — |
| AvoidUnavailableTimes, PISTA | hard | expressed (H8 and H3, pinned Lessons) | — |
| AssignResource GIM and PISTA, PreferResources GIM and PISTA | hard | expressed (H4, H6/H7, one Room per role) | — |
| SpreadEvents `courses` (≤ 1 a day) | hard | expressed (H13, 145 rules) | — |
| SpreadEvents `links` | soft 100 | expressed (S2, 75 rules) | — |
| SpreadEvents `MWF_100` / `MWF_95` | soft 10 / 5 | expressed (S2, 12 / 45 rules) | — |
| SpreadEvents `TWT_100` / `TWT_95` | soft 10 / 10 | expressed (S2, 4 / 2 rules) | — |
| SpreadEvents `95_2` / `50_3` / `80_3` / `100_3` | soft 5 / 1 / 3 / 10 | expressed (S2, 49 / 4 / 2 / 70 rules) | — |
| AvoidUnavailableTimes `last-hour` (classes) | soft 100 | expressed (S3, one Undesired set of weight 100 per class) | — |
| ClusterBusyTimes (6 constraints) | soft 100 | expressed (S5, one maximum of days of weight 100 per teacher) | — |
| LimitBusyTimes (≤ 6 a day) | soft 100 | expressed (S6, a daily maximum of weight 100 on 66 teachers) | — |

None of the 79 constraints is dropped.

**Busy-time limits as Teacher limits.** A ClusterBusyTimes or LimitBusyTimes
maps when its time groups are the Days, each once, and it has no minimum: its
Linear cost is then the S5 or S6 deviation times its weight. A required one
becomes a hard limit (H11, H12). On a Class group or a Room, or in any other
shape, it is dropped.

**Soft AvoidUnavailableTimes as S3.** On a class or a teacher it becomes an
Undesired set with the constraint's weight; on a Room it is dropped, as is a
hard one on a class, or on a Room preassigned without the rest of its type. `last-hour` gives 20 Class groups one set of weight 100.
A Class group pays each occupied Period of the set once, as XHSTT counts a busy
time of a resource.

**SpreadEvents as spread rules.** Each event group of each constraint is one
rule over the Lessons of its events, with one Day set per time group; every time
group of the instance is made of whole Days, and a constraint with one that is
not would be listed as dropped. A required constraint gives hard rules (H13), a
soft one rules with its weight (S2), so our cost of each constraint is the
evaluator's. The Lessons that only close a court belong to no rule, and the
import leaves the Soft weight of S2 at 0.

## Results

These figures are those of front A alone; the combined run of fronts A, B and C
is pending a measurement.

Apple M4, 10 cores, macOS 27.2.1, one JVM, no other build or test ran
alongside: this run was the first of three branches measured in series. Time
limit 60 s. The `uptime` load averages (1 / 5 / 15 min) were 2.88 / 6.94 / 11.17
when the run was launched, 4.02 / 6.93 / 11.07 before the first solve and
9.42 / 7.82 / 11.22 after the last. The 5 and 15 minute averages still carried
earlier parallel verification runs.

| Solve | `uptime` before → after | Status, time | Our score | XHSTT cost |
|---|---|---|---|---|
| Greedy | 4.02 6.93 11.07 → 4.02 6.93 11.07 | `UNKNOWN`, 0.3 s | — | — |
| CP-SAT 1 | 3.78 6.73 10.92 → 5.88 7.12 11.04 | `OPTIMAL`, 9.2 s | 0 | 0 / 4998 |
| CP-SAT 2 | 5.88 7.12 11.04 → 8.33 7.58 11.15 | `OPTIMAL`, 8.2 s | 0 | 0 / 4481 |
| CP-SAT 3 | 8.33 7.58 11.15 → 9.42 7.82 11.22 | `OPTIMAL`, 5.4 s | 0 | 0 / 3909 |
| FET 5.16.0 (shipped) | | | | 3 / 5966 |
| Best published (shipped) | | | | 0 / 335 |

Costs are infeasibility / objective. Every CP-SAT timetable passed the Verifier
with no hard violation and a Soft score equal to the solver's objective. All
solves proved optimality in under 10 s, so other time limits were not measured.
Greedy has no backtracking and found no complete timetable.

Against wave 1, infeasibility fell from 33 (3–7 after its PISTA post-solve,
which is gone) to 0 in all three runs, below FET's 3. The objective was
4705–4928 and is now 3909–4998: the ranges overlap, and these runs show no
change in it. It beats FET's 5966 but is still 12 to 15 times the best
published 335. Of the instance's soft constraints the solver sees only
`last-hour`: a timetable that keeps it and the hard daily limit of `courses`
scores 0, and the rest of its XHSTT objective is incidental.

### Cost by constraint

| Constraint | Cost in runs 1 / 2 / 3 |
|---|---|
| AvoidUnavailableTimes `last-hour` | 0 / 0 / 0 |
| SpreadEvents `links` | 2700 / 2100 / 1700 |
| SpreadEvents `100_3` | 850 / 840 / 850 |
| ClusterBusyTimes (all six) | 900 / 1000 / 800 |
| SpreadEvents `MWF_95` | 285 / 300 / 290 |
| SpreadEvents, the other six | 263 / 241 / 269 |
| LimitBusyTimes | 0 / 0 / 0 |

### Courts

The gyms and courts are now Room roles, so the solver keeps both free for the
17 events that need them together, and infeasibility is 0. For each CP-SAT run
`XhsttRunTest` asserts that there is a timetable with no hard violation and
infeasibility 0, that our score equals the solver's objective, and that our S3,
each SpreadEvents constraint and each Teacher limit term cost what the evaluator
charges. It does not assert `OPTIMAL` or that `last-hour` costs 0.

## Phase 2

Wave 1 did the Undesired sets of Class groups, which express `last-hour`. Wave 2
did the four items that followed it:

1. **Two Rooms per Session** (a list of required Room types), the only hard gap
   left and the cause of wave 1's infeasibility: front A.
2. **SpreadEvents over groups of events and sets of days**, with minimum and
   maximum: front B. `courses` is now a hard rule, so the Soft weight of S2 no
   longer has to dominate `last-hour`.
3. **A maximum of days per Teacher**, which expresses ClusterBusyTimes: front C.
4. **A maximum of Periods a day per Teacher** (PRD D3), which expresses
   LimitBusyTimes: front C.
