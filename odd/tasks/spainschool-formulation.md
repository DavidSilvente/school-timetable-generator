# SpainSchool formulation: closing the gap to 335

Branch `perf/spainschool-formulation` from `origin/main` (33da5d1), worktree `.worktrees/spainschool-formulation`. Front 1 of wave 4 (after XHSTT wave 3, `odd/tasks/xhstt-wave3-search.md`, `odd/tasks/greedy-repair.md`). Siblings: front 2 `fix/greedy-repair-polish` (`odd/tasks/greedy-polish.md`), front 3 `fix/review-leftovers` (`odd/tasks/review-leftovers.md`).

## Specs

- S1 User item verbatim (L1): "1. Formulación para cerrar la brecha de SpainSchool (446 → 335)." and "Hipótesis a probar primero, contra la base y alternando corridas:".
- S1a (L1): "a) romper la simetría entre Sessions intercambiables de una misma Lesson (misma duración): ordenar sus días o sus Slots de inicio;"
- S1b (L1): "b) vecindarios o decisiones a nivel de día para las spread rules (MWF, pares de días consecutivos), por ejemplo una estrategia de decisión o un hint de días;"
- S1c (L1): "c) un hint de mejor calidad: greedy da 6367, así que ¿vale minimizar las spread rules blandas en la reparación o en una pasada de mejora?" Decision (L2 "Greedy pass"): "Sí, dentro del mismo 25 % (Recomendado)" — "La pasada de mejora entra solo si gana en mean y best frente a la base. CP-SAT sigue teniendo ≥ 75 %. Si CP-SAT no encuentra nada, el usuario se queda con el horario mejorado."
- S2 (L1): "Formalization, Verifier y CP-SAT tienen que seguir de acuerdo." Every CP-SAT timetable passes the Verifier, the solver objective equals the Verifier's Soft score, and each XHSTT constraint costs what our matching term costs (XhsttRunTest, `./gradlew check`).
- S3 (L1): "Ningún cambio puede hacer perder pruebas de OPTIMAL en el benchmark (SMALL, MEDIUM, REFERENCE): correr :engine:benchmark antes y después."
- S4 (L1): "Hoy el arnés de experimentos (XhsttSearchExperiment) está en /tmp/xhstt-wave3/ y no está en el repo. Decidir si entra como test con tag propio (fuera de check) o se descarta." Decision (L2 "Harness"): "Test con tag y tarea propia, fuera de check (Recomendado)" — "Por ejemplo `./gradlew :engine:xhsttExperiment -Pvariant=… -PxhsttLimitSeconds=…`. Hace reproducibles los números de docs/xhstt.md; no corre en check ni en xhsttRun."
- S5 Measurement protocol (L1): "Los benchmarks y xhsttRun miden tiempos: correlos sin otros builds en paralelo y anotá la carga.", "Registrá también el estado de energía en cada tanda (pmset -g batt y pmset -g | grep lowpowermode). Las corridas con Low Power Mode activado no se comparan con las que lo tienen apagado.", "Muestreá la CPU para distinguir la carga de CP-SAT (~780–960 % sin bajo consumo) de carga externa.", "A 60 s la dispersión entre corridas es grande: compará variantes alternando corridas, al menos 3 por variante, y confirmá a 300 s." and "Ningún bash de un worker debe pasar de 20 min." Decision (L2 "Power"): timed batches on AC power with Low Power Mode off. Adoption: a variant is adopted only if it beats the base on mean and best at 60 s (≥ 3 alternating runs each) and again at 300 s, and S3 holds (the wave 3 criterion, `odd/tasks/xhstt-wave3-search.md` L4).

Non-goals: CP-SAT parameters already rejected in wave 3 (docs/xhstt.md "Search and formulation experiments"); web, CSV and UI.

## Tasks

- [x] T1 S4: the harness enters the repository as a test with its own tag (not `xhsttRun`, not `xhstt`), run by its own Gradle task `xhsttExperiment` outside `check`; variants and limits chosen by Gradle properties; prints per-run status, objective, best bound, XHSTT cost by constraint and Verifier agreement. Route: worker. Evidence: L5. Commit: 4c81b70.
- [x] T2 S1a, S2: symmetry breaking between interchangeable Sessions of one Lesson, as a harness-selectable variant. Route: worker. Risk: item 3 (the CP-SAT model serves every solve of the web app). Evidence: L6, L8. Commit: 89dec4c.
- [x] T3 S1b, S2: day-level decisions for the spread rules (decision strategy and/or day hint), as a harness-selectable variant. Route: worker. Risk: item 3. Evidence: L7, L8. Commit: f8dbb96.
- [x] T4 S1c, S2: greedy soft improvement pass within the 25 % warm-start share, as a harness-selectable variant. Waits for front 2 (it rewrites `Repair.bestMove` and `PartialTimetable` shortfall); built on top of front 2's branch or merge. Route: worker. Risk: item 3. Evidence: L16, L17. Commit: 9fc90dd, 0f31690, ef117d8.
- [x] T9 S1, S1b, S2, S3: a large neighbourhood search after the plain CP-SAT run (L10), as a harness-selectable variant. Branch `perf/spainschool-lns`, merged here when done. Route: worker. Risk: item 3, and item 4 (cancellation and time limit of several solves). Evidence: L12-L14. Commit: 2979ef2 and the test commit after it.
- T5 S5: interleaved timed rounds, base against each variant, 60 s × ≥ 3, then 300 s × 3 for the winners. Route: parent (no other build on the machine). Commit: docs with T7.
- T6 S3: `:engine:benchmark` before and after, interleaved (main, branch, branch, main). Route: parent. Commit: docs with T7.
- T7 S1, S2, S3: adopted variants become unconditional (formalization, tests, docs); rejected variants leave no production toggle; docs/xhstt.md records every round with load, power and CPU. Route: worker. Commit: —.
- T8 S5: final quiet `./gradlew :engine:xhsttRun --rerun` of the branch. Route: parent. Commit: docs.

## Log


- L1 User request verbatim (2026-12-31): "Seguimos puliendo el motor (school-timetable-generator). main está en 33da5d1 con la ola 3 mergeada:
- #32: greedy con reparación.
  - Mantiene la construcción de siempre y, si se traba o deja una violación dura, repara (iterative forward search).
  - Abandona tras 100 movimientos por grupo sin progreso, por límite o por cancelación.
  - CP-SAT le da como mucho el 25 % del límite.
  - SpainSchool: FEASIBLE en 0,9 s, XHSTT 0 / 6367, y sirve de hint.
- #33: diagnóstico de tiempo de CP-SAT, sin cambios en el motor.
  - SpainSchool: 0 / 511–667 a 120 s, 432–555 a 300 s, 446–451 a 600 s (estancado). El mejor publicado da 0 / 335.
  - Cota inferior de CP-SAT: 220–268.
  - Rechazados, con números en docs/xhstt.md (\"Time limits\"): un Boolean por Session y Day en los conteos, linearization_level 2, num_full_subsolvers 3 y num_full_subsolvers 1 (mejora SpainSchool, pero SMALL 1 y 3 del benchmark dejan de llegar a OPTIMAL en 10 s).
  - xhsttRun acepta -PxhsttLimitSeconds.
- #34: la web resuelve 60 s por defecto (máximo 120 s); el e2e fija 10 s en el formulario.

Estado de SpainSchool: el coste que queda está en SpreadEvents 100_3 (100–110 contra 40–50 de las soluciones a 335), MWF_95 (215–250 contra 205) y MWF_100 (90–130 contra 80–90). last-hour varía mucho a 60 s (100–700) y es lo que más dispersa los resultados cortos.

Contexto a leer primero:
- docs/xhstt.md (Results, Greedy repair, Time limits) y docs/formalization.md § 4–5.
- odd/tasks/xhstt-wave3-search.md y odd/tasks/greedy-repair.md (Logs).
- engine/src/main/java/.../solver/cpsat/{TimetableModel,SessionVariables,CpSatSolver}.java y solver/greedy/Repair.java.

Frentes de esta ola:
1. Formulación para cerrar la brecha de SpainSchool (446 → 335).
   - Hipótesis a probar primero, contra la base y alternando corridas:
     a) romper la simetría entre Sessions intercambiables de una misma Lesson (misma duración): ordenar sus días o sus Slots de inicio;
     b) vecindarios o decisiones a nivel de día para las spread rules (MWF, pares de días consecutivos), por ejemplo una estrategia de decisión o un hint de días;
     c) un hint de mejor calidad: greedy da 6367, así que ¿vale minimizar las spread rules blandas en la reparación o en una pasada de mejora?
   - Formalization, Verifier y CP-SAT tienen que seguir de acuerdo.
   - Ningún cambio puede hacer perder pruebas de OPTIMAL en el benchmark (SMALL, MEDIUM, REFERENCE): correr :engine:benchmark antes y después.
   - Hoy el arnés de experimentos (XhsttSearchExperiment) está en /tmp/xhstt-wave3/ y no está en el repo. Decidir si entra como test con tag propio (fuera de check) o se descarta.
2. Pulido de greedy (avisos de la review del #32).
   - Test de determinismo sobre un horario efectivamente reparado.
   - Test del corte por límite de tiempo y por cancelación dentro de la reparación.
   - CpSatSolverTest.theGreedyWarmStartTakesAtMostAQuarterOfTheTimeLimit depende del reloj en sus dos cotas: hacerlo determinista.
   - Legibilidad de Repair.bestMove (prueba mutando PartialTimetable y deshaciendo) y del efecto oculto de shortfall en PartialTimetable.
   - Instancias infactibles grandes: greedy gasta su 25 % antes de que CP-SAT demuestre la infactibilidad. ¿Hay alguna señal barata para cortar antes?
3. Avisos pendientes de reviews anteriores (un PR chico).
   - La pre-validación no detecta [GIM, GIM] con un solo gimnasio ni un Pin con la misma Room en dos roles.
   - RoomChoices cuesta n^k.
   - Un AssignResource blando se importaría como duro.
   - Problem.checkSpreadRule lanza IllegalArgumentException.

Antes de lanzar, preguntame juntas las decisiones de producto abiertas, si las hay.
Igual que antes: un worktree, una rama y un PR por frente, desde main actualizado.
Los benchmarks y xhsttRun miden tiempos: correlos sin otros builds en paralelo y anotá la carga.
- Registrá también el estado de energía en cada tanda (pmset -g batt y pmset -g | grep lowpowermode). Las corridas con Low Power Mode activado no se comparan con las que lo tienen apagado.
- Muestreá la CPU para distinguir la carga de CP-SAT (~780–960 % sin bajo consumo) de carga externa.
- A 60 s la dispersión entre corridas es grande: compará variantes alternando corridas, al menos 3 por variante, y confirmá a 300 s.
- Ningún bash de un worker debe pasar de 20 min.
Avisame de cada frente en cuanto esté listo para PR.

Pendientes conocidos, fuera de esta ola:
- Web/CSV de las olas 1 y 2: Undesired sets de Class groups, varios Room types (\"roomTypes\" en el JSON), spread rules, límites por Teacher y textos en español de SPREAD_RULE y TEACHER_MAX_* en el frontend.
- Decisiones de producto: NFR-3 en CI y los AC de FR-8 y FR-10–13.
- :app:test falló una vez por SSL con PostgreSQL; no volvió a aparecer."
- L2 User decisions (2026-12-31), chosen options verbatim with the text they were offered with:
  - Harness: "Test con tag y tarea propia, fuera de check (Recomendado)" — "Por ejemplo `./gradlew :engine:xhsttExperiment -Pvariant=… -PxhsttLimitSeconds=…`. Hace reproducibles los números de docs/xhstt.md; no corre en check ni en xhsttRun."
  - Greedy pass (hypothesis c): "Sí, dentro del mismo 25 % (Recomendado)" — "La pasada de mejora entra solo si gana en mean y best frente a la base. CP-SAT sigue teniendo ≥ 75 %. Si CP-SAT no encuentra nada, el usuario se queda con el horario mejorado."
  - Soft AssignResource: "Descartarlo y listarlo con sus puntos (Recomendado)" — "Mismo criterio que con cualquier restricción que no se puede expresar: aparece en la tabla de descartadas y nunca endurece el modelo. SpainSchool no cambia (los suyos son duros)."
  - Power: "Enchufado y LPM apagado (Recomendado)" — "Igual que la ronda 2 en adelante de la ola 3 (JVM ~780–960 %). Si detecto batería o Low Power Mode activado, freno esa tanda."
- L3 Parent (2026-12-31 17:24): `pmset -g batt` "Battery Power, 95%; discharging", `lowpowermode 1`, load 1.64 1.63 1.83. Timed batches wait for AC power with Low Power Mode off (L2 "Power"). Engram memory tools are not available in this session, so there is no Engram mirror of this document.
- L4 Parent (2027-01-01 12:40): work stopped on 2026-12-31 at the weekly usage limit, before any code. User verbatim on resuming: "si, continua". Engram is available again, so this document is mirrored under `odd/<feature-name>/tasks`. Power now: battery 45 %, `lowpowermode 1`; the three fronts write code in parallel, timed batches still wait for AC power with Low Power Mode off (L2 "Power"). The `gentle-ai` binary is not on this machine's PATH, so there is no native review assessment.
- L5 T1 (2027-01-01, worker): `XhsttExperimentTest` (tag `xhsttExperiment`, package `solver.cpsat`) run by `./gradlew :engine:xhsttExperiment -Pvariant=base,<name>[,…] -Prounds=<n> -PxhsttLimitSeconds=<s> -PcpSatParams='<text>'`; `a+b` combines variants; the order rotates by one each round; logs in `engine/build/xhsttExperiment/<timestamp>/`. `-Pvariant=nope` fails with `Unknown variant "nope"; valid names: base` (no variant yet at that commit). A run with `-Prounds=2` at 15 s printed two verified lines. Variants are the package-private enum `ModelVariant`, passed through a package-private `CpSatSolver` constructor; no production code can choose one. The default model is byte-identical to 33da5d1: same serialized CpModel proto for SpainSchool and 801 other models (100 seeds of the random, spread, multi-role and tiny generators, with and without `countChanges`), checked with a scratch dumper against main sources from `git show 33da5d1`.
- L6 T2 (2027-01-01, worker): `symmetry-slots` and `symmetry-days`. Wording for the formalization: "Two Sessions of one Lesson are interchangeable when they have the same length, neither has a Pin, and, when the changes term S4 is counted ($w_4 > 0$, or the two-phase solve), neither has a Reference assignment. They have equal domains and every constraint and term reads them together (H9 compares multisets of starts and lengths), so swapping their whole assignments, Rooms included, keeps feasibility and cost." Each group is ordered by index: `symmetry-slots` strictly by start Slot (they share the Lesson's Teachers, so H1 forbids equal starts), `symmetry-days` by Day, non-decreasing. Encoding: per Session a ladder "starts at position t or earlier" and the clauses later[t] ⇒ earlier[t − 1] (Slots) or earlier[t] (Days); it propagates bounds in both directions, which one linear comparison of start indices does not. The hint's Assignments are handed out again in start order within each group (also for phase 2). Diagnosis model unchanged. RED: 5 of the ordering tests failed with the constants doing nothing. The agreement test can fail: ordering every Session of a Lesson made `SYMMETRY_SLOTS, changes first, seed 2` end with objective 5 instead of 6. On SpainSchool, `symmetry-*+day-hint` logs "hint is complete and is feasible … 6367", so the reordered greedy hint satisfies the order.
- L7 T3 (2027-01-01, worker): `day-strategy`: one decision strategy on the x of the Lessons in a soft spread rule (Lessons with more Sessions first; Days 0, 2, 4, 1, 3; `CHOOSE_FIRST`, `SELECT_MAX_VALUE`), followed only by CP-SAT's `fixed` worker, which replaces `quick_restart_no_lp` among the 10 workers. A first version branched on a count per Lesson and Day: presolve removed the counts and the strategy with them (no "Search strategy" in the presolved model, no `fixed` worker), so it did nothing; `theDayStrategySurvivesPresolve` fails on that version. `day-hint`: after hinting x and z, one worker solves the model with the hinted variables fixed (at most 5 s, inside the time limit) and every variable of the solution becomes the hint; a hint that breaks a hard constraint stays partial. SpainSchool: base logs "hint is incomplete: 14430 of 21572", `day-hint` "complete and is feasible … 6367". No third variant. Limits to lift if `day-hint` is adopted: the completion solve ignores cancellation and does not take the solver supplier (nor `-PcpSatParams`). For a symmetry variant: with a Reference and $w_4 = 0$, Sessions of one Lesson may come back with their indices swapped.
- L8 Checks (2027-01-01, worker): `./gradlew check` successful (3 m 43 s, `:app` included); `./gradlew :engine:xhsttTest` successful. Smoke run, not a measurement (load 27–41), all five at 20 s: every run `FEASIBLE`, 0 violations, infeasibility 0, solver objective equal to the Verifier's. At 13:12 `pmset` showed AC power and `lowpowermode 0`.
- L9 Parent (2027-01-01 13:40-13:56), T5 first batch: 5 variants × 3 alternating rounds at 60 s on 3707808, AC power, `lowpowermode 0` in every sample, no other build; test JVM median 875 %, others mean 105 % (one 15 s sample at 387 % during the last run, symmetry-slots round 3). All 0 violations, XHSTT infeasibility 0. XHSTT cost:

  | Variant | Round 1 | Round 2 | Round 3 | Mean | Best |
  |---|---|---|---|---|---|
  | base | 687 | 917 | 916 | 840 | 687 |
  | symmetry-slots | 941 | 863 | 713 | 839 | 713 |
  | symmetry-days | 812 | 711 | 954 | 826 | 711 |
  | day-strategy | 1292 | 595 | 1047 | 978 | 595 |
  | day-hint | 735 | 606 | 657 | 666 | 606 |

  Only day-hint beats the base on mean and best (S5), so only it goes to 300 s. With three runs and this spread, the symmetry variants show no gain; they are not proved useless.
- L10 Parent (2027-01-01 16:20), why the cost stalls. Scratch analysis on 07c7219 (4 CP-SAT workers, loaded machine, not committed), asked for by the user ("dale") while the machine is in use. (1) The model accepts the four feasible published solutions and prices them exactly (357, 336, 335, 335), so the formulation is not what keeps us from 335. (2) The lower bound is weak: `100_3`, `MWF_95` and `MWF_100` cost 10, 0 and 0 alone and at most 145 together. (3) Neighbourhoods from our solutions, 10 s each: whole Class groups or Teachers almost never improve, 2-3 Days sometimes (5/9 and 6/9), a random half of the Sessions always (260 free: 9/9, mean gain 39; 170 free: 3/9, solved in 0.4 s). (4) Iterated, one run each: from 523, 240 s of plain CP-SAT give 462 and of random 230-Session neighbourhoods 425; from 462, random and 2-Day neighbourhoods reach 377 in 200 s, under the plateau of 446-451. So the gap is mostly search: T9. One run per condition, one instance.
- L11 Parent (2027-01-01), the 300 s batch of day-hint (3 alternating rounds, 14:00-14:31): base 581, 472, 492 (mean 515), day-hint 455, 452, 477 (mean 461). Not conclusive: other programs took CPU in several stretches (test JVM median 768 %, others up to 609 %; a Gradle build of another project, Docker, browsers), the quiet base of wave 3 had 472, 441, 460 (mean 458), and at 60 s within these runs the base was ahead (681, 735, 572 against 697, 736, 806). To be repeated on an idle machine.
- L12 T9 (2027-01-01, worker): variant `lns`. The plain run gets max(15 s, limit / 3); limits of 15 s or less never search. Unless it proved OPTIMAL or INFEASIBLE, steps follow on the rest: every Session but a freed part keeps its start (Rooms free, hint = the whole last solution), 5 s per step, accepted if not worse. Steps take turns: all Sessions of 2 random Days, and a random share of the Sessions (first 0.5; × 1.15 after a step that proved its optimum in under 2.5 s without gain, ÷ 1.15 after one that hit its limit), with the Sessions a Simultaneous block holds at one time freed together. Seed 0 for the choices; the result is not deterministic. Only a step that frees every Session and proves OPTIMAL gives OPTIMAL. A plain run without any timetable is started again on the rest of the limit. The two-phase changes-first solve is unchanged. The model is built once and only the domains of x change. Tests (`LargeNeighbourhoodSearchTest`): 5 of the first 6 failed with the constant doing nothing (the 15 s guard passed). `./gradlew check -x :app:test` and `:engine:xhsttTest` successful; `:app:test` left to CI (Docker closed on purpose to free memory).
- L13 T9 step cost on SpainSchool (2027-01-01, scratch program, loaded machine, load about 10-17): building the model 0.15 s once (21572 variables, 445 Sessions); per step, choosing and fixing under 0.01 s and the solve call about 0.04 s over CP-SAT's own wall time (presolve included); a 1 ms run returns in 0.04 s. 4 of 8 steps proved their optimum, in 0.4-2.3 s; the others hit 5 s.
- L14 T9 smoke run, not a measurement (2027-01-01 16:31, AC power, `lowpowermode 0`, load 14-28, other work on the machine): `-Pvariant=base,lns -PxhsttLimitSeconds=60`, one run each, both FEASIBLE, 0 violations, infeasibility 0. base 713 (60.1 s), lns 555 (60.0 s). Improving steps (s, freed Sessions, cost): 23.4/223/1145, 28.5/176/1090, 30.0/223/1002, 35.1/180/957, 36.2/223/952, 38.2/176/942, 39.1/223/927, 44.2/178/922, 45.2/223/917, 50.2/177/582, 51.3/223/571, 52.7/180/561, 54.3/223/556, 60.0/177/555. The harness prints the last step's bound (545) as the bound of an `lns` run and logs only that step: neither describes the whole Problem.
- L15 T9 wording for docs/formalization.md § 5, if `lns` is adopted (T7): "**Large neighbourhood search.** When the first CP-SAT run, limited to max(15 s, a third of the time limit), proves neither optimality nor infeasibility, the rest of the limit goes to short runs of the same model. Each keeps the start of every Session outside a neighbourhood equal to that of the best timetable, leaves Rooms free, and is accepted if its objective is not worse. Neighbourhoods are a random share of the Sessions, whose size adapts, or the Sessions of two random Days; Sessions that a Simultaneous block holds at one time are freed together. The bound of such a run says nothing about the Problem: the result is OPTIMAL only if a run that freed every Session proved it. Changes-first solves against a Reference timetable keep their two phases without this search."
- L16 T4 (2027-01-01, worker): `greedy-improve` (`solver/greedy/Improvement`). A move takes one random group to a random start, ejects at most 6 groups in the way and places them again at their cheapest start; a move that leaves a group out or misses a hard spread minimum is undone; late acceptance over the last 3 moves, fixed seed; it stops at score 0, after 20 moves per movable group without a new best, on the time limit or on cancellation. Only a package-private `GreedySolver` constructor turns it on; the test class `GreedyImprove` passes it as `warmStarter`. `PartialTimetable` checks clashes and availability without streams, and `tryAt` places a Session with one Room choice once; plain greedy gives identical status, objective and timetable hash as 07c7219 on SpainSchool, the 12 benchmark instances and 600 random Problems. RED: with the helper turned off, 5 of the `ImprovementTest` tests failed (one of them, `keepsAHardSpreadMinimum`, also for a mistake in the test, fixed afterwards). Checks: `./gradlew check -x :app:test` successful (`:app:test` left to CI, Docker closed on purpose); `./gradlew :engine:xhsttTest` successful. Smoke run, not a measurement (load 23 to 26), 20 s: `greedy-improve` greedy 747 in 4.9 s, then 722; `greedy-improve+day-hint` greedy 947 in 5.0 s (cut by its 5 s share under load), then 795; both `FEASIBLE`, 0 violations, infeasibility 0.
- L17 T4 tuning (2027-01-01, worker), indicative only, AC power, `lowpowermode 0`, load varying. Move budget and history were chosen by objective after a number of moves (up to 3 seeds): history 1 to 10 and ejection bounds 3 to 12 are within each other's spread; longer histories and a bound of 2 end higher. Another session's `cpsat.Why` experiment ran from about 15:46 to after 16:20 on this machine and overlapped this tuning, so its timings and that experiment's may both be disturbed. With the chosen constants (load about 9 to 15), SpainSchool: 6367 → 3928–4711 at 0.5 s, 2050–2967 at 1 s, about 1180 at 2 s, 747–862 at 5 s, end 747 after 5.0–5.8 s (plain greedy 0.2–0.6 s). With 100 moves per group it ended at 602–698 after 20–70 s. Benchmark instances, greedy alone → with the pass, and its time: SMALL 82–128 → 25–43, 0.08–0.13 s; MEDIUM 88–116 → 13–19, 0.19–0.30 s; REFERENCE 85–157 → 6–12, 0.37–0.62 s; REFERENCE_HARD 320–381 → 69–114, 0.8–1.9 s. MEDIUM does not end "well under 0.3 s", and with 100 per group the small instances took seconds for about half the cost; T5 and T6 decide. `:engine:benchmark` was not run.
- L18 Parent (2027-01-01): `perf/spainschool-lns` merged here. Both writers had numbered their entries from L10, so the greedy ones are now L16 and L17. The harness reports the bound and the CP-SAT log of the first run, which is the whole Problem; with `lns` the last one is a step.
- L19 Parent (2027-01-01 22:09-23:32), T5 long batch on fd2d883, machine idle after a restart, AC power, `lowpowermode 0`, order rotated per round, 0 % of samples disturbed in every round. All `FEASIBLE`, 0 violations, infeasibility 0. XHSTT cost by round:

  | Variant | 60 s × 5 | Mean | Best | 300 s × 3 | Mean | Best |
  |---|---|---|---|---|---|---|
  | base | 656, 1048, 585, 982, 577 | 770 | 577 | 436, 437, 447 | 440 | 436 |
  | greedy-improve | 531, 462, 616, 641, 621 | 574 | 462 | 420, 450, 436 | 435 | 420 |
  | lns | 491, 418, 547, 462, 527 | 489 | 418 | 367, 392, 369 | 376 | 367 |
  | greedy-improve+lns | 517, 482, 546, 537, 497 | 516 | 482 | 392, 422, 415 | 410 | 392 |

  `lns` alone wins on mean and best at both limits. The extra day-hint batch was stopped in its first round (power cut at home), so day-hint stays unconfirmed. Raw lines in `engine/build/measure/unattended-results.txt` (not committed).
