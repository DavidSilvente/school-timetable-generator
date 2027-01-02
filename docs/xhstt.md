# XHSTT SpainSchool, phase 1 and phase 2 wave 2: several Rooms, Teacher limits and spread rules

Run on 2026-12-30. The engine solves the XHSTT
[SpainSchool](https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/)
instance, all of whose constraints its model now expresses, and an own evaluator
scores the result with the XHSTT cost function. Phase 1 changed no model
constraint, verifier rule or solver. Phase 2 changed the
[formalization](formalization.md), the Verifier and the solvers, and wave 2 is
complete. Together with wave 1, they now express:

- **Room roles**: a Lesson may require several Rooms, one per role.
- **Spread rules** (H13 and S2) over groups of Lessons and sets of days, hard or
  weighted.
- **Teacher limits**: a maximum of busy days (S5, H11) and of busy Periods a day
  (S6, H12), hard or weighted.
- **Weighted Undesired sets** (S3) on Teachers and Class groups, from wave 1.

The evaluator reproduces the cost of all five solutions shipped with the
instance, among them FET's (infeasibility 3, objective 5966) and the best
published ones (infeasibility 0, objective 335).

The instance's licence does not allow redistribution, so it is not committed:
`./gradlew :engine:xhsttRun` downloads it into `engine/build/xhstt/`, checks
its SHA-256, solves it and prints the figures below. `./gradlew check` does not
need it.

To measure the neighbourhood search, `./gradlew :engine:xhsttExperiment` solves
the instance with both solvers, interleaved and with the order rotated between
rounds:

```
./gradlew :engine:xhsttExperiment -Pvariant=default,plain -Prounds=3 -PxhsttLimitSeconds=60
```

`default` solves as production does and `plain` is one CP-SAT run, without the
[neighbourhood search](#neighbourhood-search-and-rejected-variants) after it; an
unknown name lists the valid ones. `-PcpSatParams='linearization_level: 2'` adds
CP-SAT parameters to every run. Each run prints one line and saves the CP-SAT log
of its first run under `engine/build/xhsttExperiment/`. It is not part of `check`
or `xhsttRun`.

## Mapping

One event is one Lesson with as many Sessions of length 1 as its duration.
Classes are Class groups without Divisions and teachers are Teachers. XHSTT has
no capacities, so every Room takes any audience.
The result has 231 Lessons, 445 Sessions, 68 Teachers, 22 Class groups and 4
Rooms (GIM1, GIM2, PISTA1, PISTA2); 6 of the Lessons, with 2 of the Teachers and
Class groups, only close a court.

- **Room roles.** Each role to assign is a required Room type named after it:
  17 events need a gym (GIM) and a court (PISTA) at once.
- **Soft AssignResource.** The model cannot leave a role empty at a cost, so a
  soft AssignResource is dropped and listed. A role that only a soft one asks to
  assign is not required: our solutions leave it unassigned, and the evaluator
  charges it. A hard one on the same role still requires it, and a role without
  any AssignResource is required as well. A soft PreferResources is dropped
  too: only a hard one narrows the Rooms a role may take. SpainSchool has only
  hard ones.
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

The runs of this section and of [Time limits](#time-limits) measured one CP-SAT
run per solve. Production now follows it with a neighbourhood search, measured
[below](#neighbourhood-search-and-rejected-variants).

`./gradlew :engine:xhsttRun --rerun` on 6a09593, whose tree is identical to
`main` at 992c181. Apple M4, 10 cores, macOS 27.2.1, one JVM, no other build or
test ran alongside. Time limit 60 s. The run was launched once the 1 minute load
average was below 3; the 5 and 15 minute averages still carried earlier load.
During the solves the load rose to about 25: CP-SAT runs its workers for the
whole limit.

| Solve | `uptime` before → after (1 / 5 / 15 min) | Status, time | Our score | XHSTT cost |
|---|---|---|---|---|
| Greedy | 3.05 10.35 12.42 → 3.05 10.35 12.42 | `UNKNOWN`, 0.4 s | — | — |
| CP-SAT 1 | 2.97 10.09 12.31 → 19.12 13.36 13.37 | `FEASIBLE`, 60.3 s | 766 | 0 / 766 |
| CP-SAT 2 | 19.12 13.36 13.37 → 25.63 16.32 14.48 | `FEASIBLE`, 60.1 s | 654 | 0 / 654 |
| CP-SAT 3 | 25.63 16.32 14.48 → 24.53 17.71 15.12 | `FEASIBLE`, 60.1 s | 594 | 0 / 594 |
| FET 5.16.0 (shipped) | | | | 3 / 5966 |
| Best published (shipped) | | | | 0 / 335 |

Costs are infeasibility / objective. Every CP-SAT timetable passed the Verifier
with no hard violation and a Soft score equal to the solver's objective, and in
these three runs it also equals the XHSTT objective. CP-SAT no longer proves
optimality within 60 s; longer limits are under [Time limits](#time-limits). In that run greedy
had no backtracking and found no complete timetable; it has since gained a
repair phase ([formalization](formalization.md) § 5, Warm start), measured
below.

### Greedy repair

`./gradlew :engine:xhsttRun --rerun` on `feat/greedy-repair` (ef5a253) on
2026-12-31, same machine on battery with Low Power Mode on, no other build or test alongside, launched with the
1 minute load below 3. CPU sampled every 15 s: the test JVM averaged 688 %,
every other process 44 % (median, 152 % at most).

| Solve | `uptime` before → after (1 / 5 / 15 min) | Status, time | Our score | XHSTT cost |
|---|---|---|---|---|
| Greedy | 2.20 2.67 4.73 → 2.20 2.67 4.73 | `FEASIBLE`, 0.9 s | 6367 | 0 / 6367 |
| CP-SAT 1 | 2.08 2.63 4.69 → 15.90 6.45 5.97 | `FEASIBLE`, 60.2 s | 970 | 0 / 970 |
| CP-SAT 2 | 15.90 6.45 5.97 → 21.09 9.57 7.17 | `FEASIBLE`, 60.2 s | 1182 | 0 / 1182 |
| CP-SAT 3 | 21.09 9.57 7.17 → 30.95 14.38 9.12 | `FEASIBLE`, 60.1 s | 1011 | 0 / 1011 |

Greedy now returns a complete timetable with no hard violation, so a solve
always has one to return and CP-SAT starts from its hint. The CP-SAT figures
are worse than the 594–766 above, but that is the spread of 60 s runs, not the
hint: in the same quiet conditions, `main` (77205a7) gave 949, 1102 and 742,
and this branch, alternating runs with and without the hint, gave 953, 736 and
677 with it and 1209, 797 and 1165 without it. Most of the spread is
`last-hour`, from 100 to 700 in these runs.

| Stage | XHSTT objective | Infeasibility |
|---|---|---|
| Phase 1 | 13539–13632 | 1 after its PISTA post-solve |
| Phase 2 wave 1 | 4705–4928 | 3–7 after its PISTA post-solve |
| Phase 2 wave 2 | 594–766 | 0, with no post-solve |

The three runs are below FET on both figures and 1.8 to 2.3 times the objective
of the best published solution.

### Cost by constraint

| Constraint | Weight | Run 1 | Run 2 | Run 3 |
|---|---|---|---|---|
| SpreadEvents `MWF_95` | 5 | 250 | 255 | 230 |
| SpreadEvents `100_3` | 10 | 160 | 260 | 110 |
| SpreadEvents `MWF_100` | 10 | 120 | 110 | 120 |
| AvoidUnavailableTimes `last-hour` | 100 | 200 | 0 | 100 |
| SpreadEvents `95_2` | 5 | 25 | 15 | 20 |
| SpreadEvents `TWT_100` | 10 | 10 | 10 | 10 |
| SpreadEvents `80_3` | 3 | 0 | 3 | 3 |
| SpreadEvents `50_3` | 1 | 1 | 1 | 1 |
| SpreadEvents `links`, `TWT_95` | 100, 10 | 0 | 0 | 0 |
| SpreadEvents `courses` | hard | 0 | 0 | 0 |
| ClusterBusyTimes (all six) | 100 | 0 | 0 | 0 |
| LimitBusyTimes | 100 | 0 | 0 | 0 |
| **Total** | | **766** | **654** | **594** |

### Time limits

Measured on 77205a7 (2026-12-31), same machine, with
`./gradlew :engine:xhsttRun --rerun -PxhsttLimitSeconds=<s>`: greedy plus three
CP-SAT runs per limit, each limit started once the 1 minute load average was
below 3. CPU was sampled every 15 s: the test JVM averaged 641 % while solving,
all other processes together had a median of 51 % (p90 186 %, maximum 475 %,
desktop applications), and no other build ran. The load average rises to 23–58
from CP-SAT's own 10 workers.

| Limit | XHSTT objective, runs 1–3 | Mean |
|---|---|---|
| 60 s (table above, 2026-12-30) | 766, 654, 594 | 671 |
| 120 s | 667, 511, 549 | 576 |
| 300 s | 555, 432, 474 | 487 |
| 600 s | 447, 446, 451 | 448 |

Every run was `FEASIBLE` with infeasibility 0, and every timetable passed the
Verifier with our score equal to the solver's and the XHSTT objective. Greedy
ended `UNKNOWN` in 0.4 s at every limit.

| Constraint | 120 s | 300 s | 600 s |
|---|---|---|---|
| SpreadEvents `MWF_95` | 215 / 250 / 250 | 235 / 235 / 255 | 215 / 235 / 250 |
| SpreadEvents `100_3` | 130 / 170 / 180 | 100 / 80 / 90 | 100 / 110 / 100 |
| SpreadEvents `MWF_100` | 110 / 80 / 90 | 100 / 100 / 110 | 130 / 90 / 90 |
| AvoidUnavailableTimes `last-hour` | 100 / 0 / 0 | 100 / 0 / 0 | 0 / 0 / 0 |

The rest is 100 of one ClusterBusyTimes_305 in one 120 s run and at most 30 per
run in `95_2`, `TWT_100`, `80_3` and `50_3`.

Time helps up to about 600 s and then the cost flattens at 446–451, still 33 %
above 335. There the gap to the best published solutions is mostly `100_3`
(100–110 against 40–50), `MWF_95` (215–250 against 205) and `MWF_100` (90–130
against 80–90). The best bound CP-SAT proved in a 120 s run is 220, so the
optimum lies between 220 and 335: more time for one CP-SAT run does not close the
gap. The [neighbourhood search](#neighbourhood-search-and-rejected-variants) does
in part, with 367–392 at 300 s.

#### 10 and 30 s

Default parameters, quiet machine on AC power, low power mode off (2026-12-31),
with a harness that is not committed.

| Limit | XHSTT objective, runs 1–3 | Mean |
|---|---|---|
| 10 s | 1381, 1458, 1533 | 1457 |
| 30 s | 1056, 910, 755 | 907 |

#### Search and formulation experiments

None of these parameter or model changes is adopted. Parameters were compared on 2026-12-31
on AC power with low power mode off, interleaving the variants, each batch
started with the 1 minute load average below 3 and nothing else running. A first
120 s round ran in low power mode and is left out. Every run was `FEASIBLE`
with no Verifier violation, infeasibility 0 and our objective equal to the XHSTT
objective.

| Variant | Limit | XHSTT objective, runs 1–3 | Mean | Best | Best bound |
|---|---|---|---|---|---|
| Default | 120 s | 497, 460, 476 | 478 | 460 | 135–250 |
| `num_full_subsolvers: 1` | 120 s | 414, 442, 397 | 418 | 397 | 0 |
| `num_full_subsolvers: 3` | 120 s | 452, 482, 422 | 452 | 422 | 0 |
| `linearization_level: 2` | 120 s | 509, 611, 475 | 532 | 475 | |
| Default | 300 s | 472, 441, 460 | 458 | 441 | 243–268 |
| `num_full_subsolvers: 1` | 300 s | 444, 411, 427 | 427 | 411 | 20 |

- `linearization_level: 2` is **rejected**: worse than the default on mean and
  best.
- `num_full_subsolvers: 1` is **rejected** although it lowers the SpainSchool
  mean by 60 at 120 s and 31 at 300 s. The parameter would apply to every solve
  of the web app, and on `./gradlew :engine:benchmark` it loses optimality
  proofs (below). `num_full_subsolvers: 3` gains less and was not benchmarked.

The benchmark ran twice without and twice with `num_full_subsolvers: 1`
(order: without, with, with, without), same machine and conditions:

| Benchmark | Without, runs 1 / 2 | With, runs 1 / 2 |
|---|---|---|
| `OPTIMAL` solves (of the CP-SAT rows) | 18 / 18 | 12 / 17 |
| Small seed 1, 10 s | `OPTIMAL` 0 / 0 | `FEASIBLE` 4 / 2 |
| Small seed 3, 10 s | `OPTIMAL` 2 / 2 | `FEASIBLE` 8 / 12 |

On the harder reference instance the scores moved both ways and stayed
inconclusive.

Model variants were compared earlier, on 120 s runs with another build job on
the machine (1 minute load average 29–50), against default runs of 507, 687, 547
and 695. Both are **rejected**: one Boolean per Session and Day in spread counts
gave 976, 600 and 651, and the same plus an "any" Boolean for minimum 1 gave
1236, 1238 and 1606.

The spread between measurement days is large. Three further default runs at 60 s on a
quiet machine (2026-12-31) gave 949, 1102 and 742, against 766, 654 and 594 the
day before. Both days ran on battery with macOS Low Power Mode on, so the power
mode does not explain it; it is the spread of 60 s runs.

#### Final code, 60 s

`./gradlew :engine:xhsttRun --rerun` on c7479a3 (engine code identical to
`main` at 77205a7, before greedy repair), 2026-12-31 15:56–15:59, on AC power with Low Power Mode off,
nothing else running, launched with the 1 minute load at 2.95. CPU sampled every
15 s: the test JVM averaged 783 %, every other process 23 % (median, 50 % at
most). Greedy `UNKNOWN` in 0.2 s; CP-SAT `FEASIBLE` at 60 s, 0 / 557, 0 / 563
and 0 / 666 (load 2.80 → 21.53), each with no Verifier violation and our score
equal to the XHSTT objective. Runs with Low Power Mode off (from round 2 of the
comparison on) are not comparable with the earlier ones, which had it on and
gave CP-SAT about two thirds of the CPU.

#### Web time limit (proposal)

The web app solves for 10 s by default and accepts 1 to 120 s. Nothing is
changed here. Proposed:

- **Default 60 s** instead of 10 s for an instance of this size: with Low Power
  Mode off, the mean falls from 1457 at 10 s and 907 at 30 s to 595 at 60 s
  (557, 563, 666) and 478 at 120 s. The
  user can stop a solve early and keep the best timetable.
- **Keep the 120 s maximum** unless longer unattended solves are wanted: in the
  time-limit runs above, 600 s lowers the mean from 576 to 448 (22 % less) for
  five times the wait.

The default became 60 s. Since 2027-01-02 it is 120 s, still the maximum: with the
neighbourhood search the mean falls from 489 at 60 s to 407 at 120 s
([below](#neighbourhood-search-and-rejected-variants)).

### Neighbourhood search and rejected variants

**Why the cost stalls.** A scratch analysis (2027-01-01, on 07c7219, 4 CP-SAT
workers, loaded machine, not committed; one run per condition):

- The model accepts the four feasible published solutions and prices them
  exactly (357, 336, 335, 335), so the formulation is not what keeps us from 335.
- The lower bound is weak: `100_3`, `MWF_95` and `MWF_100` cost 10, 0 and 0
  alone and at most 145 together.
- From our own timetables, in 10 s runs that keep all but a neighbourhood fixed,
  whole Class groups or Teachers almost never improved, 2–3 Days sometimes (5 of
  9 and 6 of 9 runs) and a random half of the Sessions always (260 free: 9 of 9,
  mean gain 39; 170 free: 3 of 9, solved in 0.4 s).
- Iterated, from 523, 240 s of one CP-SAT run gave 462 and of random
  neighbourhoods of 230 Sessions 425; from 462, random and 2-Day neighbourhoods
  reached 377 in 200 s, under the plateau of 446–451.

So the gap is mostly search. Production now runs the plain CP-SAT run on a third
of the limit (at least 15 s) and then the neighbourhood search of
[formalization](formalization.md) § 5; limits of 15 s or less are one plain run
as before. On SpainSchool a step takes about 0.04 s over CP-SAT's own time, and
4 of 8 steps proved their optimum in 0.4–2.3 s, the others hitting their 5 s.

**Measurements.** In the tables below, `base` is the plain run (`plain` in the
task above), `lns` the neighbourhood search, which is now the default, and the
other variants were removed. XHSTT cost of each run, mean and best; every run was
`FEASIBLE` with no Verifier violation and infeasibility 0.

First round, 60 s, three alternating rounds on 3707808 (2027-01-01 13:40–13:56),
AC power, Low Power Mode off, no other build; the test JVM's CPU median was 875 %
and that of all other processes together 105 % (one 15 s sample at 387 % during
the last run, `symmetry-slots` round 3):

| Variant | Round 1 | Round 2 | Round 3 | Mean | Best |
|---|---|---|---|---|---|
| `base` | 687 | 917 | 916 | 840 | 687 |
| `symmetry-slots` | 941 | 863 | 713 | 839 | 713 |
| `symmetry-days` | 812 | 711 | 954 | 826 | 711 |
| `day-strategy` | 1292 | 595 | 1047 | 978 | 595 |
| `day-hint` | 735 | 606 | 657 | 666 | 606 |

`day-hint` at 300 s, three alternating rounds (2027-01-01 14:00–14:31). **Not
conclusive:** other programs took CPU in several stretches (test JVM median
768 %, others up to 609 %: a build of another project, Docker, browsers).

| Variant | Round 1 | Round 2 | Round 3 | Mean | Best |
|---|---|---|---|---|---|
| `base` | 581 | 472 | 492 | 515 | 472 |
| `day-hint` | 455 | 452 | 477 | 461 | 452 |

At 60 s within those runs the base was ahead (681, 735 and 572 against 697, 736
and 806).

Last batch, on fd2d883 (2027-01-01 22:09–23:32), machine idle after a restart,
AC power, Low Power Mode off, order rotated per round, no disturbed CPU sample in
any round:

| Variant | 60 s × 5 | Mean | Best | 300 s × 3 | Mean | Best |
|---|---|---|---|---|---|---|
| `base` | 656, 1048, 585, 982, 577 | 770 | 577 | 436, 437, 447 | 440 | 436 |
| `greedy-improve` | 531, 462, 616, 641, 621 | 574 | 462 | 420, 450, 436 | 435 | 420 |
| `lns` | 491, 418, 547, 462, 527 | 489 | 418 | 367, 392, 369 | 376 | 367 |
| `greedy-improve+lns` | 517, 482, 546, 537, 497 | 516 | 482 | 392, 422, 415 | 410 | 392 |

A variant had to beat the base on mean and best at 60 s and again at 300 s.
`lns` is adopted: it does, and it also beats `greedy-improve+lns`. Rejected:

- `symmetry-slots` and `symmetry-days` (interchangeable Sessions of a Lesson in
  the order of their start Slots or Days): no gain at 60 s (means 839 and 826
  against 840, bests 713 and 711 against 687). Three runs with this spread do not
  prove them useless.
- `day-strategy` (a decision strategy on the Days of the Lessons under soft
  spread rules): mean 978 against 840.
- `day-hint` (a hint of every variable, not only of starts and Rooms): ahead in
  the first round, not confirmed at 300 s (the batch above was disturbed and its
  repetition was stopped). It was not measured together with `lns`.
- `greedy-improve` (a pass after greedy that lowers the soft score within its
  share of the limit): ahead of the base, behind `lns` (574 and 435 against 489
  and 376), and worse together with it than `lns` alone.

#### Final code

2027-01-02 12:17–13:38, AC power, Low Power Mode off, no other build. The code is
ea6c89d; "before" is d1e2ecc, the same engine without the neighbourhood search.

`:engine:xhsttRun` at 60 s: greedy `UNKNOWN`, CP-SAT 559, 426 and 575 (mean 520),
infeasibility 0. At 120 s, the web's maximum, three alternating rounds:

| Variant | 120 s × 3 | Mean | Best |
|---|---|---|---|
| `plain` | 481, 436, 655 | 524 | 436 |
| `default` | 414, 392, 416 | 407 | 392 |

`:engine:benchmark`, in the order before, after, after, before (4 % of the CPU
samples disturbed in the first, none in the others). Every CP-SAT timetable
passed the Verifier. The search acts only above 15 s, which is where
`REFERENCE_HARD`, never proved optimal, gains. Soft score at 60 s:

| `REFERENCE_HARD` | Before | After |
|---|---|---|
| Seed 1 | 91, 83 | 22, 10 |
| Seed 2 | 127, 89 | 67, 41 |
| Seed 3 | 148, 146 | 18, 39 |

`OPTIMAL` rows, out of 42: 18 and 17 before, 16 and 19 after. `REFERENCE` at 15
and 60 s and `MEDIUM` at 5 and 10 s were proved in all four runs. The rows that
vary are `SMALL` and `REFERENCE` seed 2 at 10 s or less, where the solver does
what it did before. `SMALL` seeds 1 and 3 at 10 s, both missed in the first
"after" run, were repeated 12 times per version, alternating: 17 of 24 proved
before (7 and 10) and 17 of 24 after (9 and 8).

### Courts

The gyms and courts are Room roles, so the solver keeps both free for the 17
events that need them together, and infeasibility is 0. `XhsttRunTest` asserts
the figures of the mapping (408 spread rules, 145 of them hard, the Undesired
sets, 72 Teacher limits and no dropped constraint). For each CP-SAT run it
asserts that there is a timetable with no hard violation and infeasibility 0,
that our score equals the solver's objective, and that our S3, each SpreadEvents
constraint and each Teacher limit term cost what the evaluator charges. It does
not assert `OPTIMAL`, and `last-hour` is no longer guaranteed to cost 0: it cost
200, 0 and 100 in these runs.

## Phase 2

Wave 1 did the Undesired sets of Class groups, which express `last-hour`. Wave 2
did the four items that followed it:

1. **Two Rooms per Session** (a list of required Room types), the only hard gap
   left and the cause of wave 1's infeasibility. Done.
2. **SpreadEvents over groups of events and sets of days**, with minimum and
   maximum. Done: `courses` is now a hard rule, so the Soft weight of S2 no
   longer has to dominate `last-hour`.
3. **A maximum of days per Teacher**, which expresses ClusterBusyTimes. Done.
4. **A maximum of Periods a day per Teacher** (PRD D3), which expresses
   LimitBusyTimes. Done.

Nothing is left to express; what remains is cost, 259 to 431 above the best
published 335. By the runs above it lies in SpreadEvents `MWF_95` (230–255),
`100_3` (110–260) and `MWF_100` (110–120), in `last-hour` (0–200) and, 36 at
most in all, in `95_2`, `TWT_100`, `80_3` and `50_3`.
