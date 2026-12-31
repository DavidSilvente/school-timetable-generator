# CP-SAT on SpainSchool: time diagnosis and search tuning

Branch `perf/xhstt-cpsat-search` from `origin/main` (77205a7), worktree `.worktrees/xhstt-wave3-search`. Front 1 of the wave that follows XHSTT phase 2 wave 2 (`docs/xhstt.md`). Sibling front 2 (greedy repair) runs on `feat/greedy-repair`.

## Specs

- S1 User items verbatim (L1): "1. Diagnóstico de tiempo y afinado de CP-SAT.", "Primero medir xhsttRun con límites de 120, 300 y 600 s, para ver si el coste baja hacia 335 (es cuestión de tiempo) o se estanca (es la formulación).", "Según el resultado, atacar la formulación de la desviación de las spread rules o la búsqueda (parámetros, LNS, warm start)." and "Formalization, verifier y CP-SAT tienen que seguir de acuerdo."
- S2 User decisions verbatim (L2 "Web limit" and "Measurement").
- S3 Measurement protocol (L1): "Los benchmarks y xhsttRun miden tiempos: correlos cuando no haya otros builds en paralelo y anotá la carga de la máquina. CP-SAT sube la carga por sí mismo cuando agota el límite (~720 % de CPU); muestreá la CPU para distinguirlo de carga externa." `./gradlew :engine:xhsttRun -PxhsttLimitSeconds=<s>` sets the limit (60 s by default).
- S4 Agreement (L1): "Formalization, verifier y CP-SAT tienen que seguir de acuerdo." Every CP-SAT timetable passes the Verifier, the solver objective equals the Verifier's Soft score, and each XHSTT constraint costs what our matching term costs (XhsttRunTest assertions, `./gradlew check`).

## Tasks

- [x] T1 S1, S3: `-PxhsttLimitSeconds` for `xhsttRun`; timed runs at 120, 300 and 600 s, 3 CP-SAT runs each, CPU sampled every 15 s. Route: parent. Evidence: L3. Commit: with T2.
- [x] T2 S1, S2, S4: from L3, search and formulation experiments with the scratch harness (CP-SAT parameters; explicit per-Session Day Booleans for the spread-rule counts; leaner soft encodings only where the solver objective still equals the Verifier's Soft score). Keep a change only if interleaved runs against the baseline lower the XHSTT objective; `docs/xhstt.md` gets the time-limit curve and a proposal for the web limit (S2), measured also at 10 and 30 s. Route: worker (context backstop). Risk: item 3 (the CP-SAT model and parameters serve every solve of the web app). Status: done; no parameter or model change adopted (L4, L5, L6). Evidence: L5, L6.
- [x] T3 quiet timed `xhsttRun` of the final branch (parent, no other build alongside, CPU sampled). Route: parent. Evidence: `./gradlew :engine:xhsttRun --rerun` on c7479a3, 2026-12-31 15:56-15:59, AC power, lowpowermode 0, load 2.80 → 21.53, test JVM 783 %, others median 23 %: greedy `UNKNOWN` 0.2 s; CP-SAT `FEASIBLE` 0 / 557, 563, 666; docs/xhstt.md "Final code, 60 s" and the web-limit proposal updated.

## Log

- L1 User request verbatim (2026-12-31): "Seguimos puliendo el motor (school-timetable-generator). main está en 992c181 con la ola 2 de la fase 2 de XHSTT mergeada:
- #27: pulido del motor:
  - el test de fallback de greedy ya no depende de la carga;
  - el tope de carga de soluciones XHSTT cobra 1+R por evento ausente;
  - hay test de elapsed ≤ límite (FR-1 AC2) y minimalidad de FR-4 con las semillas 1–4.
- #28 (A): varias Rooms por Session (Room roles). Ya no hay post-solve de PISTA y la infeasibility XHSTT es 0.
- #29 (C): límites por Teacher, duros (H11 y H12) o blandos (S5 y S6): máximo de días y máximo de periodos por día.
- #30 (B): spread rules sobre grupos de Lessons y conjuntos de Days, con mínimo y máximo, duras (H13) o blandas con peso. `courses` es dura.
- #31 (si ya está mergeado): docs/xhstt.md con la medición combinada.

Estado de SpainSchool (docs/xhstt.md): ya no se descarta nada.
- Con A+B+C, CP-SAT termina FEASIBLE a los 60 s (ya no demuestra el óptimo), con XHSTT 0 / 594–766.
- Comparación: FET da 3 / 5966 y el mejor publicado 0 / 335.
- Coste que queda: MWF_95 ~250, 100_3 110–260, MWF_100 ~115 y last-hour 0–200 (ya no está garantizado a 0). El resto suma 36 como mucho.

Contexto a leer primero:
- docs/xhstt.md (Results y Phase 2) y docs/formalization.md.
- odd/tasks/xhstt-wave2-{rooms,spread,teacher-limits}.md (Logs).
- engine/src/test/.../xhstt/XhsttRunTest.java.

Frentes de esta ola:
1. Diagnóstico de tiempo y afinado de CP-SAT.
   - Primero medir xhsttRun con límites de 120, 300 y 600 s, para ver si el coste baja hacia 335 (es cuestión de tiempo) o se estanca (es la formulación).
   - Según el resultado, atacar la formulación de la desviación de las spread rules o la búsqueda (parámetros, LNS, warm start).
   - Formalization, verifier y CP-SAT tienen que seguir de acuerdo.
2. Greedy completo en SpainSchool.
   - Hoy greedy da UNKNOWN en SpainSchool porque no hace backtracking.
   - Si CP-SAT no encuentra nada dentro del límite, el usuario se queda sin horario (FR-1 AC2: \"returns the best solution found\").
   - Objetivo: que el respaldo devuelva un horario completo y factible en instancias reales y sirva de warm start.

Antes de lanzar, preguntame juntas las decisiones de producto abiertas, si las hay (por ejemplo, el límite de tiempo por defecto o si vale empeorar el tiempo de greedy).
Igual que antes: un worktree, una rama y un PR por frente, desde main actualizado.
Los benchmarks y xhsttRun miden tiempos: correlos cuando no haya otros builds en paralelo y anotá la carga de la máquina. CP-SAT sube la carga por sí mismo cuando agota el límite (~720 % de CPU); muestreá la CPU para distinguirlo de carga externa.
Avisame de cada frente en cuanto esté listo para PR.

Pendientes conocidos, fuera de esta ola:
- Web/CSV de las olas 1 y 2: Undesired sets de Class groups, varios Room types (\"roomTypes\" en el JSON va acá), spread rules, límites por Teacher y textos en español de SPREAD_RULE y TEACHER_MAX_* en el frontend.
- Avisos de las reviews:
  - la pre-validación no detecta [GIM, GIM] con un solo gimnasio ni un Pin con la misma Room en dos roles;
  - RoomChoices cuesta n^k;
  - un AssignResource blando se importaría como duro;
  - Problem.checkSpreadRule lanza IllegalArgumentException.
- Decisiones de producto: NFR-3 en CI y los AC de FR-8 y FR-10–13.
- :app:test falló una vez por SSL con PostgreSQL; no volvió a aparecer."
- L2 User decisions (2026-12-31), chosen options verbatim with the text they were offered with:
  - Web limit: "Decidir con la medición (Recomendado)" — "El frente 1 propone cifras con la curva 120/300/600 s; solo se cambia defecto/máximo si la curva lo justifica, en ese PR."
  - Greedy time: "Fase rápida + reparación ≤ 25 % (Recomendado)" — "Igual que hoy si completa; si no, repara hasta un 25 % del límite y deja el resto a CP-SAT. Con 10 s: 2,5 s como mucho."
  - Measurement: "3 por límite, ~52 min (Recomendado)" — "Mismo criterio que docs/xhstt.md (3 corridas); la variación entre corridas ya fue de 594 a 766."
- L3 T1 measurement (parent, 2026-12-31):
  Command: `./gradlew :engine:xhsttRun --rerun -PxhsttLimitSeconds=<L>` in .worktrees/xhstt-wave3-search on 77205a7 plus the uncommitted -PxhsttLimitSeconds change (build.gradle.kts + XhsttRunTest). Apple M4, 10 cores. Each run: greedy + 3 CP-SAT solves. Each limit started once the 1-min load was < 3. CPU sampled every 15 s (/tmp/xhstt-wave3/cpu.log, 233 samples): test JVM mean 641 % while solving; all other processes p50 51 %, p90 186 %, max 475 % (desktop apps: WindowServer, WebKit, ChatGPT, WhatsApp, brief Virtualization 174 %); no other build. The load average rises to 23-58 from CP-SAT's own 10 workers.

  | Limit | start / end | uptime before first CP-SAT → after last | CP-SAT status | XHSTT (infeasibility / objective), runs 1-3 |
  |---|---|---|---|---|
  | 60 s (docs/xhstt.md, 2026-12-30) | | | FEASIBLE ×3 | 0/766, 0/654, 0/594 |
  | 120 s | 00:24:40-00:30:58 | 2.17 2.39 4.42 → 58.62 28.00 15.12 | FEASIBLE ×3 | 0/667, 0/511, 0/549 |
  | 300 s | 00:35:18-00:50:36 | 2.63 12.23 11.46 → 23.48 26.69 23.80 | FEASIBLE ×3 | 0/555, 0/432, 0/474 |
  | 600 s | 00:53:16-01:23:29 | 3.16 15.86 19.80 → 31.31 29.76 27.88 | FEASIBLE ×3 | 0/447, 0/446, 0/451 |

  Greedy: UNKNOWN in 0.4 s at every limit. Every CP-SAT timetable: no Verifier violation, our score = solver objective = XHSTT objective.

  Cost by constraint (non-zero only; runs 1-3):
  - 120 s: MWF_95 215/250/250, 100_3 130/170/180, MWF_100 110/80/90, last-hour 100 (run 1), ClusterBusyTimes_305 100 (one run), 95_2 10/10/15, TWT_100 10, 80_3 3, 50_3 2/1/1.
  - 300 s: MWF_95 235/235/255, 100_3 100/80/90, MWF_100 100/100/110, last-hour 100 (run 1), TWT_100 10/10/10, 95_2 5/5/5, 80_3 3/3, 50_3 2/2/1.
  - 600 s: MWF_95 215/235/250, 100_3 100/110/100, MWF_100 130/90/90, TWT_100 10 (one run), 95_2 10 (one run), 50_3 2/1/1; last-hour 0 in all three.

  Shipped best solutions (XhsttSpainSchoolTest output): Lectio 2016-01-04 0/335 = MWF_100 80 + MWF_95 205 + 100_3 50; Dudek 2026 0/335 = MWF_100 90 + MWF_95 205 + 100_3 40; Lectio 2014 0/336; Lectio 0/357.

  Shape of the gap constraints (from the XML): MWF_100 (12 groups, w10) and MWF_95 (45 groups, w5): Day sets Mon, Wed, Fri each min 1 max 1. 100_3 (70 groups, w10): consecutive-Day pairs Mon-Tue, Tue-Wed, Wed-Thu, Thu-Fri each min 0 max 1; groups of 2-4 Sessions.

  Reading: the cost falls with time (60 s mean 671, 120 s 576, 300 s 487) but flattens at 446-451 by 600 s, still 33 % above 335. The gap at 600 s is mostly 100_3 (100-110 vs 40-50) and MWF_95 (215-250 vs 205), MWF_100 (90-130 vs 80-90).

  CP-SAT log, one 120 s run with default parameters (scratch harness XhsttSearchExperiment, log in /tmp/xhstt-wave3/exp-base120-1.log): 10 workers; 21,572 variables, 9,791 constraints; objective 507, best bound 220 (from the reduced_costs LP worker, reached at 66 s); first solution at 1.8 s (feasibility jump), 929 by 16 s, 596 by 35 s; LNS calls are few (graph_var 34/156, graph_arc 31/109 improving/calls in 120 s). No hint (greedy UNKNOWN). So the optimum is in [220, 335] and time alone plateaus: search and formulation both matter.
- L4 T2 partial (worker, 2026-12-31):
  - Model variants rejected on loaded 120 s runs: per-Session Day Booleans in spread counts (976, 600, 651) and the same plus an "any" Boolean for minimum 1 (1236, 1238, 1606), against default 507, 687, 547, 695. Scratch code reverted, never committed.
  - `linearization_level: 2` (500, 645) and `num_full_subsolvers: 3` (552, 439; bound 0) undecided; no parameter adopted.
  - 10 s (4107, 3506, 2637) and 30 s (1575, 1779, 1342) measured only under load; S2 still needs quiet points. docs/xhstt.md holds the web proposal (default 60 s, keep maximum 120 s); SolveController/SolveForm unchanged.
  - Measurement stopped by parent decision: the Mac was on battery (27 %) with `lowpowermode 1`. No run was made in that state by this worker.
  - Ready for relaunch: untracked harness engine/src/test/java/com/schooltimetable/engine/solver/cpsat/XhsttSearchExperiment.java; /tmp/xhstt-wave3/plan-r1..r4.txt (one interleaved 120 s round each: default, `linearization_level: 2`, `num_full_subsolvers: 3`, `num_full_subsolvers: 1`) and plan-web.txt (10 and 30 s, 3 each). Copy one to plan.txt per call; record `pmset -g batt` and `pmset -g | grep lowpowermode` per batch. Then the best one or two against default at 300 s x 3; adopt only if mean and best both win at both limits.
- L5 T2 quiet comparison (parent, 2026-12-31), harness XhsttSearchExperiment, AC power. Round r1 ran with lowpowermode 1 (test JVM ~640 % CPU) and is not comparable; from r2 on lowpowermode 0 (test JVM ~960 %). Each round interleaves the variants; launched with 1-min load < 3, nothing else running.
  - 120 s, r1 (lowpowermode 1): base 744, linearization_level 2 468, num_full_subsolvers 3 472, num_full_subsolvers 1 452.
  - 120 s, r2-r4 (lowpowermode 0): base 497, 460, 476 (mean 478, best 460, bound 135-250); num_full_subsolvers 1: 414, 442, 397 (mean 418, best 397, bound 0); num_full_subsolvers 3: 452, 482, 422 (mean 452, best 422, bound 0); linearization_level 2: 509, 611, 475 (mean 532, best 475) -> rejected.
  - 300 s, interleaved, 10:35 (base run 1) and 14:48-15:14 (load 2.87 -> 14.94, 64 % charging, lowpowermode 0): base 472, 441, 460 (mean 458, best 441, bound 243-268); num_full_subsolvers 1: 444, 411, 427 (mean 427, best 411, bound 20).
  - Web points, default params, lowpowermode 0: 10 s 1381, 1458, 1533; 30 s 1056, 910, 755.
  Every run: FEASIBLE, 0 Verifier violations, XHSTT infeasibility 0, our objective = XHSTT objective.
  Reading: num_full_subsolvers 1 beats the default on mean and best at 120 s and 300 s (about -60 and -30); it leaves fewer full-problem workers, so the best bound stays at 0-20 instead of ~250. To adopt it, check that it still proves OPTIMAL where the default does (small instances, tests, benchmark).
- L6 T2 adoption check for `num_full_subsolvers: 1` (worker, 2026-12-31): **rejected**, no code change.
  - With the line in `CpSatSolver.solverFor` plus a test pinning it, `./gradlew check` passed (the untracked harness moved aside: it fails `spotlessJavaCheck`). Both were removed after the decision.
  - `./gradlew :engine:benchmark`, order without, with, with, without; AC power, lowpowermode 0, 1-min load < 3 at each start. CP-SAT rows `OPTIMAL`: without 18, 18; with 12, 17.
  - Small seed 1, 10 s: without OPTIMAL 0 (9.94 s), 0 (1.87 s); with FEASIBLE 4, 2. Small seed 3, 10 s: without OPTIMAL 2 (3.77 s), 2 (3.37 s); with FEASIBLE 8, 12. Small seed 2, 10 s: without OPTIMAL 2, 2; with FEASIBLE 8, OPTIMAL 2.
  - Raw tables: /tmp/xhstt-wave3/bench-{before,before2,after,after2}.md.
  - Not run: `:engine:xhsttTest` and `:engine:xhsttRun` (engine code identical to d637e2a).
  - The harness carries `@Tag("xhsttRun")`: a plain `./gradlew :engine:xhsttRun` in this worktree also runs it (T3: move it aside or filter to XhsttRunTest).
- L7 Parent (2026-12-31): pmset shows lowpowermode 1 for both battery and AC settings until the user plugged in; the machine was on battery since 2026-12-30 19:28, so every run before round 2 of the T2 comparison had Low Power Mode on, and every run from round 2 on had it off. Front 1 changes no engine code: the branch delivers the diagnosis, `-PxhsttLimitSeconds` and the web-limit proposal (default 10 s → 60 s, maximum 120 s), which needs the user's decision.
