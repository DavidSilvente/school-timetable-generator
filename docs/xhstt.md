# XHSTT SpainSchool, phase 2 wave 2, front B

Run on 2026-12-30. The engine solves the part of the XHSTT
[SpainSchool](https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/)
instance that its model expresses, and an own evaluator scores the result with
the XHSTT cost function. Phase 1 changed no model constraint, verifier rule or
solver. Wave 1 of phase 2 changed the [formalization](formalization.md), the
Verifier and the solvers for S3: Teachers and Class groups take weighted
Undesired sets. Wave 2, front B, did the same for spread rules (H11 and S2)
over groups of Lessons and sets of days. The results below are those of this
front alone on main: front A (Room roles, PR #28) and front C (Teacher limits)
are on separate branches, and the figures will change when they are combined.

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
| SpreadEvents `courses` (≤ 1 a day) | hard | expressed (H11, 145 rules) | — |
| SpreadEvents `links` | soft 100 | expressed (S2, 75 rules) | — |
| SpreadEvents `MWF_100` / `MWF_95` | soft 10 / 5 | expressed (S2, 12 / 45 rules) | — |
| SpreadEvents `TWT_100` / `TWT_95` | soft 10 / 10 | expressed (S2, 4 / 2 rules) | — |
| SpreadEvents `95_2` / `50_3` / `80_3` / `100_3` | soft 5 / 1 / 3 / 10 | expressed (S2, 49 / 4 / 2 / 70 rules) | — |
| AvoidUnavailableTimes `last-hour` (classes) | soft 100 | expressed (S3, one Undesired set of weight 100 per class) | — |
| ClusterBusyTimes (6 constraints) | soft 100 | dropped | 1 resource each |
| LimitBusyTimes (≤ 6 a day) | soft 100 | dropped | 66 teachers |

In total 9 of 79 constraints are dropped, 106 points: 2 of the 62 hard ones
and 7 of the 17 soft ones.

**Soft AvoidUnavailableTimes as S3.** On a class or a teacher it becomes an
Undesired set with the constraint's weight; on a Room it is dropped, as is a
hard one on a class. `last-hour` gives 20 Class groups one set of weight 100.
A Class group pays each occupied Period of the set once, as XHSTT counts a busy
time of a resource.

**SpreadEvents as spread rules.** Each event group of each constraint is one
rule over the Lessons of its events, with one Day set per time group; every time
group of the instance is made of whole Days, and a constraint with one that is
not would be listed as dropped. A required constraint gives hard rules (H11), a
soft one rules with its weight (S2), so our cost of each constraint is the
evaluator's. The placeholder Lessons of `Event360` belong to no rule, and the
import leaves the Soft weight of S2 at 0.

**Post-solve.** Each PISTA role is then filled with a court that is free and
available at the Session's time, without moving anything. The figures are given
with and without it.

## Results

Apple M4, 10 cores, macOS 27.2.1, commit c167357, one JVM, run from 23:10 to
23:13 with no other build or test alongside, launched once the 1-minute load was
below 3. Time limit 60 s. `uptime` load averages (1 / 5 / 15 min) went from
3.04 / 9.10 / 12.93 before the first solve to 22.64 / 15.49 / 14.84 after the
last. A CPU sample every 15 s shows only the test JVM busy, at about
700–740 % CPU: the rise of the 1-minute load from about 3 to 22 is CP-SAT
itself, which uses all its workers for the whole limit because it does not prove
optimality.

| Solve | `uptime` before → after | Status, time | Our score | XHSTT without post-solve | with post-solve |
|---|---|---|---|---|---|
| Greedy | 3.04 9.10 12.93 → 3.04 9.10 12.93 | `UNKNOWN`, 0.2 s | — | — | — |
| CP-SAT 1 | 2.58 8.80 12.78 → 16.70 11.75 13.61 | `FEASIBLE`, 60.2 s | 447 | 33 / 1347 | 6 / 1347 |
| CP-SAT 2 | 16.70 11.75 13.61 → 20.59 13.72 14.22 | `FEASIBLE`, 60.1 s | 406 | 33 / 1106 | 6 / 1106 |
| CP-SAT 3 | 20.59 13.72 14.22 → 22.64 15.49 14.84 | `FEASIBLE`, 60.1 s | 420 | 33 / 1220 | 5 / 1220 |
| FET 5.16.0 (shipped) | | | | 3 / 5966 | |
| Best published (shipped) | | | | 0 / 335 | |

Costs are infeasibility / objective. Every CP-SAT timetable passed the Verifier
with no hard violation and a Soft score equal to the solver's objective. Greedy
has no backtracking and found no complete timetable. An earlier run of the same
tests (22:59–23:02, with load averages up to 56.70) also ended `FEASIBLE` at
60 s in all three solves, with 4 / 1435, 6 / 1170 and 8 / 1178 after post-solve.

CP-SAT no longer proves optimality within 60 s, where wave 1 proved it in under
6 s. `XhsttRunTest` therefore no longer asserts `OPTIMAL` or that `last-hour`
costs 0. For each CP-SAT run it asserts that there is a timetable with no hard
violation, that our score equals the solver's objective, that our cost of
`last-hour` and of each SpreadEvents constraint equals the evaluator's, and that
infeasibility is 33 without post-solve and lower with it. Other time limits were
not measured.

### Changes from wave 1

The XHSTT objective fell from 4705–4928 to 1106–1347: `links` went from
2300–2700 to 0, `100_3` from 780–930 to 40–80, and the hard `courses` stays
at 0. It is well below FET's 5966, but still 3.3 to 4 times the best published
335. Infeasibility after post-solve is 5–6 against 3–7 in wave 1, still worse
than FET's 3. Our score is no longer 0: it now counts the soft spread rules, and
equals the XHSTT objective without ClusterBusyTimes, which the model does not
express.

### Cost by constraint

| Constraint | Cost in runs 1 / 2 / 3 |
|---|---|
| AvoidUnavailableTimes `last-hour` | 0 / 0 / 0 |
| SpreadEvents `courses` | 0 / 0 / 0 |
| SpreadEvents `links` | 0 / 0 / 0 |
| SpreadEvents `100_3` | 80 / 40 / 60 |
| ClusterBusyTimes (all six) | 900 / 700 / 800 |
| SpreadEvents `MWF_95` | 215 / 235 / 210 |
| SpreadEvents, the other six | 152 / 131 / 150 |
| LimitBusyTimes | 0 / 0 / 0 |

### The remaining infeasibility

Without post-solve, 33 is the duration of the 17 events whose PISTA is left
unassigned. With it, 6, 6 and 5 Sessions stay open, against 1 in phase 1:

| Run | Left open |
|---|---|
| 1 | `Event345` `Dimarts_6`; `Event347` `Dijous_6`; `Event358` `Dilluns_6`; `Event364` `Dijous_6`; `Event366` `Dimecres_4`; `Event546` `Dimarts_6` |
| 2 | `Event337` `Dimarts_6`, `Dijous_2`; `Event339` `Dimecres_2`; `Event345` `Dijous_6`; `Event356` `Dijous_2`; `Event358` `Dimarts_6` |
| 3 | `Event329` `Dilluns_6`; `Event335` `Dimarts_6`; `Event339` `Dimecres_6`; `Event366` `Dimarts_6`; `Event546` `Dijous_6` |

The PISTA role is not in the model of this front, so the solver does not keep a
court free for these events. Avoiding the last Period leaves classes fewer
times, which likely packs PISTA events into times where no court is free and
available; 13 of the 17 open Sessions are in the sixth Period. How many stay
open depends on the timetable found, so `XhsttRunTest` asserts only fewer than
33 with post-solve.

## Phase 2

Wave 1 did the Undesired sets of Class groups, which express `last-hour`. The
items, ordered by what each would recover, infeasibility first:

1. **Two Rooms per Session** (a list of required Room types): the only hard gap
   left, and the cause of the infeasibility of 5–6. Front A, PR #28.
2. **SpreadEvents over groups of events and sets of days**, with minimum and
   maximum. Done in wave 2, front B. It also resolves the Soft weight of S2
   (1000) not dominating `last-hour` (100) in theory: `courses` is now a hard
   rule.
3. **ClusterBusyTimes**: a maximum number of days per Teacher (700–900 in these
   runs). Front C.
4. **A daily maximum of periods per Teacher** (PRD D3): costs 0 in these runs,
   but nothing stops the other terms from pushing a Teacher above it. Front C.

The soft ones need a weight per constraint: S3 and the spread rules have one.
