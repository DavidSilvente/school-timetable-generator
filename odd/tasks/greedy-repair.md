# Greedy repair: a complete, feasible fallback on real instances

Branch `feat/greedy-repair` from `origin/main` (77205a7), worktree `.worktrees/greedy-repair`. Front 2 of the wave that follows XHSTT phase 2 wave 2 (`docs/xhstt.md`). Sibling front 1 (CP-SAT time diagnosis and tuning) runs on `perf/xhstt-cpsat-search`.

## Specs

- S1 User items verbatim (L1): "2. Greedy completo en SpainSchool.", "Hoy greedy da UNKNOWN en SpainSchool porque no hace backtracking.", "Si CP-SAT no encuentra nada dentro del límite, el usuario se queda sin horario (FR-1 AC2: \"returns the best solution found\")." and "Objetivo: que el respaldo devuelva un horario completo y factible en instancias reales y sirva de warm start."
- S2 User decision verbatim (L2 "Greedy time"): "Fase rápida + reparación ≤ 25 % (Recomendado)" — "Igual que hoy si completa; si no, repara hasta un 25 % del límite y deja el resto a CP-SAT. Con 10 s: 2,5 s como mucho."
- S3 GreedySolver keeps today's construction as its fast phase: when that phase ends with a timetable the Verifier accepts, the result is the same timetable as today. When the construction gets stuck (a unit with no feasible start) or ends with a hard violation (for example a hard spread minimum, H13), it repairs (backtracking or conflict-directed unassignment and reinsertion) until the timetable is complete with no hard violation, and returns it `FEASIBLE`; if its time limit or a cancellation stops it first, it returns `UNKNOWN` as today. It also gives up with `UNKNOWN` after 100 moves per group of Sessions in a row without fewer unplaced groups plus missed hard minimums than ever before. Same input, same output when it finishes before the limit.
- S4 CpSatSolver gives its greedy warm start at most 25 % of its time limit (S2); every second greedy does not use stays for CP-SAT. FR-1 AC2 keeps holding: when CP-SAT finds nothing, the solve returns the greedy timetable, and elapsed stays within the limit.
- S5 SpainSchool (`xhstt` tag, `./gradlew :engine:xhsttTest`): greedy alone with a 15 s limit (25 % of 60 s) returns a complete timetable with no Verifier violation and XHSTT infeasibility 0. `xhsttRun` prints it as a timed figure (parent, S6).
- S6 Docs: GreedySolver javadoc; `docs/formalization.md` § 5 "Warm start" (the 25 % budget); `docs/xhstt.md` Results (greedy row, measured by the parent with no other build alongside); any doc that states greedy has no backtracking or its runtime.

Non-goals: partial timetables when even the repair fails; web, CSV and UI changes; CP-SAT parameters (front 1).

## Tasks

- T1 S3–S5: repair phase in GreedySolver, 25 % warm-start budget in CpSatSolver, tests (unit tests on small stuck instances, the existing greedy and CP-SAT tests unchanged, SpainSchool in the `xhstt` tag), docs of S6 except the timed figure. Route: worker. Risk: item 3 (greedy and the warm start run in every solve of the web app).
  - Done: a639691 (repair), eada75f (25 % share). RED: 5 stuck instances `UNKNOWN` on the base construction; give-up test took 1 min 0 s; budget test gave CP-SAT 0.0 s; equal-limit spread rules `UNKNOWN`. GREEN: `./gradlew check` and `:engine:xhsttTest` pass. SpainSchool greedy: `FEASIBLE`, XHSTT 0 / 6367, 0.76 s (load ~18).
  - Give-up bound: SpainSchool (445 groups) needs 304 moves, longest stall 9; the factor is 100 per group (44 500 moves). Largest ratio seen among the greedy tests' repairs: 83 moves on 64 groups (1.3 per group).
  - `./gradlew check --rerun-tasks`: 178 s on 77205a7, 171 s with the change (load 11–21).
  - Fix 7989361 (independent verification, advisory F1 elevated by the parent): RED `tiny(new Random(92))` and its `GreedyRepairTest` case `UNKNOWN`. GREEN: both `FEASIBLE`; one uncommitted run of `SpreadBruteForceTest` over 3000 seeds had 0 false `UNKNOWN` (68 s with build); `./gradlew check` (151 s) and `:engine:xhsttTest` pass, SpainSchool greedy 0 / 6367 in 0.71 s.
- [x] T2 timed `xhsttRun` with greedy (parent, no other build alongside, CPU sampled), `docs/xhstt.md` greedy figures. Route: parent. Evidence: `./gradlew :engine:xhsttRun --rerun` on ef5a253, 2026-12-31 02:59-03:03, load 2.20 → 30.95, test JVM 688 %, others median 44 %: greedy `FEASIBLE` 0.9 s, 0 / 6367; CP-SAT `FEASIBLE` 0 / 970, 1182, 1011. Control runs (scratch harness, same quiet conditions, 60 s): this branch with hint 953, 736, 677 and without 1209, 797, 1165; `main` 949, 1102, 742. The hint does not degrade CP-SAT; the spread of 60 s runs does (L7).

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
- L3 Parent decision (2026-12-31): option A, stall give-up, within the L2 upper bound. S3 amended with the third stop condition.
- L4 (2026-12-31) `GreedySolverTest#isUnknownWhenItMissesAHardSpreadMinimum` asserted `UNKNOWN` on an instance S3 requires to repair; it is now `repairsAMissedHardSpreadMinimum`. The other existing tests are unchanged.
- L5 (2026-12-31) Repair is an iterative forward search over the groups of Sessions that share a start, with conflict-based statistics and fixed-seed tie-breaks (`Repair`). The warm-start share is floored at 1 ns, since `SolveOptions` rejects zero.
- L6 (2026-12-31) `Repair.bestMove` priced removals and the hard shortfall alike, so a tie let the soft cost keep a start that missed a minimum, and the search cycled until the stall. The shortfall now outweighs any removals (7989361).
- L7 Parent (2026-12-31): the first quiet run of this branch (CP-SAT 970–1182 vs 594–766 in docs/xhstt.md from 2026-12-30) looked like a regression from the new greedy hint. Alternating runs with and without the hint on this branch and three runs of `main` the same morning showed the same spread (677–1209 vs 742–1102), mostly `last-hour`; the hint stays.
