# XHSTT SpainSchool, phase 1

Run on 2026-12-30. The engine solves the part of the XHSTT
[SpainSchool](https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/)
instance that its model already expresses, and an own evaluator scores the
result with the XHSTT cost function. Phase 1 changed no model constraint,
verifier rule or solver. Phase 2, wave 1, added weighted Undesired sets for
Teachers and Class groups ([formalization](formalization.md), S3).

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
| ClusterBusyTimes (6 constraints) | soft 100 | dropped | 1 resource each |
| LimitBusyTimes (≤ 6 a day) | soft 100 | dropped | 66 teachers |

In total 18 of 79 constraints are dropped, 369 points: 2 of the 62 hard ones
and 16 of the 17 soft ones. Any soft AvoidUnavailableTimes on a class or a
teacher becomes an Undesired set with the constraint's weight; on a Room it is
dropped, as is a hard one on a class.

**Hard SpreadEvents as S2.** The two mean the same here: each event group of
`courses` is one event with 0–1 starts on each Day, and the 80 events it leaves
out last one period, so S2 cannot penalize them. S2 weighs 1000, ten
times `last-hour`; it is still soft, so a run could leave an excess, which the
evaluator would count as infeasibility. None did. The placeholder Lessons of
`Event360` count its spread three times in our score.

**Post-solve.** Each PISTA role is then filled with a court that is free and
available at the Session's time, without moving anything. The figures are given
with and without it.

## Results

Measured before `last-hour` was mapped to S3 (phase 1 mapping); pending a new
timed run.

Apple M4, 10 cores, macOS 27.2.1, one JVM, no other build or test started
alongside. Time limit 60 s. `uptime` load averages (1 / 5 / 15 min) went from
4.23 / 3.95 / 4.26 before the first solve to 3.90 / 3.89 / 4.24 after the last.

| Solve | `uptime` before → after | Status, time | Our score | XHSTT without post-solve | with post-solve |
|---|---|---|---|---|---|
| Greedy | 4.23 3.95 4.26 → 4.23 3.95 4.26 | `UNKNOWN`, 0.2 s | — | — | — |
| CP-SAT 1 | 3.98 3.90 4.24 → 3.98 3.90 4.24 | `OPTIMAL`, 1.7 s | 0 | 33 / 13539 | 1 / 13539 |
| CP-SAT 2 | 3.98 3.90 4.24 → 3.98 3.90 4.24 | `OPTIMAL`, 1.4 s | 0 | 33 / 13632 | 1 / 13632 |
| CP-SAT 3 | 3.98 3.90 4.24 → 3.90 3.89 4.24 | `OPTIMAL`, 1.5 s | 0 | 33 / 13632 | 1 / 13632 |
| FET 5.16.0 (shipped) | | | | 3 / 5966 | |
| Best published (shipped) | | | | 0 / 335 | |

Costs are infeasibility / objective. Every timetable passed the Verifier with
no hard violation and a Soft score equal to the solver's objective. All solves
proved optimality in under 2 s, so other time limits were not measured. Greedy
has no backtracking and found no complete timetable.

The objective is far from 335 and worse than FET's because the solver does not
see any soft constraint of the instance: every timetable with no repeated
subject in a day scores 0 for it, and the XHSTT objective of the one it returns
is incidental.

### Cost by constraint

| Constraint | Cost in runs 1 / 2 / 3 |
|---|---|
| AvoidUnavailableTimes `last-hour` | 9000 / 9100 / 9100 |
| SpreadEvents `links` | 2300 / 2200 / 2200 |
| SpreadEvents `100_3` | 880 / 850 / 850 |
| ClusterBusyTimes (all six) | 800 / 900 / 900 |
| SpreadEvents `MWF_95` | 275 / 280 / 280 |
| SpreadEvents, the other six | 284 / 302 / 302 |
| LimitBusyTimes | 0 / 0 / 0 |

### The remaining infeasibility

Without post-solve, 33 is the duration of the 17 events whose PISTA is left
unassigned. With it, one Session stays open in all three runs: `Event335` at
`Dijous_7`, the time at which `Event725` holds both PISTA1 and PISTA2. The
solver cannot see the clash because the PISTA role is not in the model.

## Phase 2

By what each would recover, infeasibility first:

1. **Two Rooms per Session** (a list of required Room types): the only hard
   gap left.
2. **SpreadEvents over groups of events and sets of days**, with minimum and
   maximum (about 3700, of which `links` 2200).
3. **ClusterBusyTimes**: a maximum number of days per Teacher (about 900).
4. **A daily maximum of periods per Teacher** (PRD D3): costs 0 in these runs,
   but nothing stops the other terms from pushing a Teacher above it.

All soft ones need a weight per constraint: today only S3 has one.
