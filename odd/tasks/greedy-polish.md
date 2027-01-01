# Greedy repair polish (review notes of #32)

Branch `fix/greedy-repair-polish` from `origin/main` (33da5d1), worktree `.worktrees/greedy-polish`. Front 2 of wave 4. Siblings: front 1 `perf/spainschool-formulation` (`odd/tasks/spainschool-formulation.md`), front 3 `fix/review-leftovers` (`odd/tasks/review-leftovers.md`). Background: `odd/tasks/greedy-repair.md`.

## Specs

- S1 User item verbatim (L1): "2. Pulido de greedy (avisos de la review del #32)."
- S2 (L1): "Test de determinismo sobre un horario efectivamente reparado." Same input, same output, on an instance whose construction gets stuck or ends with a hard violation, so the result comes from the repair phase (asserted in the test, not assumed).
- S3 (L1): "Test del corte por límite de tiempo y por cancelación dentro de la reparación." Both stops happen while the repair is running (asserted) and give `UNKNOWN` as specified in `odd/tasks/greedy-repair.md` S3.
- S4 (L1): "CpSatSolverTest.theGreedyWarmStartTakesAtMostAQuarterOfTheTimeLimit depende del reloj en sus dos cotas: hacerlo determinista."
- S5 (L1): "Legibilidad de Repair.bestMove (prueba mutando PartialTimetable y deshaciendo) y del efecto oculto de shortfall en PartialTimetable." Behavior unchanged: same moves and same output for the same input (the existing greedy tests and SpainSchool 0 / 6367 keep holding).
- S6 (L1): "Instancias infactibles grandes: greedy gasta su 25 % antes de que CP-SAT demuestre la infactibilidad. ¿Hay alguna señal barata para cortar antes?" Answer with evidence: measure the case, and add a cut only if a signal is cheap and never stops a repair that would have succeeded (no new false `UNKNOWN` on the existing feasible instances and seeds).

Non-goals: greedy soft-cost improvement (front 1, T4); CP-SAT model or parameters; web, CSV and UI.

## Tasks

- [x] T1 S2: determinism test on a repaired timetable. Route: worker. Commit: 9c3ea4f. Evidence: `GreedyRepairTest.repairsTheSameTimetableEveryTime` (random problem 149; five solves, each asserted to enter the repair). RED with `new Random()` in `Repair`: "Expected size: 1 but was: 5". GREEN with the seed back.
- [x] T2 S3: time-limit and cancellation stops inside the repair. Route: worker. Commit: 9c3ea4f. Evidence: `isUnknownWhenTheTimeLimitEndsDuringTheRepair` and `isUnknownWhenCancelledDuringTheRepair` stop at the 20th poll of the repair (fake clock, real `Cancellation`). RED with a repair that polls but ignores the answer: 1872 polls instead of 20 or 21. GREEN restored.
- [x] T3 S4: deterministic warm-start share test (no wall-clock bound). Route: worker. Commit: 408fc27. Evidence: `theGreedyWarmStartGetsAQuarterOfTheTimeLimitAndCpSatWhatRemains` replaces the old test. RED with a share of limit / 2 ("[30M]" instead of "[15M]"), with CP-SAT given the whole limit (3600.0 > 3599.95) and with CP-SAT given 3/4 of it (2700.0 not greater than 2700.0). GREEN restored.
- [x] T4 S5: readable `Repair.bestMove` and explicit shortfall in `PartialTimetable`, behavior unchanged. Route: worker. Risk: item 3 (greedy runs in every solve of the web app). Commit: 6f4895d. Evidence: engine tests pass; differential check against 33da5d1 identical (L5).
- [x] T5 S6: early cut on large infeasible instances, or the measured reason why there is none. Route: worker. Risk: item 3. Commit: this document only. Evidence: no cut (L6, L7).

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
- L5 (2027-01-01) T4 differential check, not committed: base (33da5d1) and new greedy, both instrumented to hash every applied move, every random draw (bound and value) and every removal towards a minimum. 13,101 runs (5,100 `RandomProblems`, 8,000 generated problems with hard and soft spread rules, Teacher limits, Rooms, blocks and Pins, and SpainSchool): status, timetable, objective and trace identical in all; 6,425 `FEASIBLE`, 6,676 `UNKNOWN`, 1,855 with repair moves. The 37 greedy tests of the base commit (476 solves) also gave identical traces. SpainSchool 0 / 6367 in 303 moves.
- L6 (2027-01-01) T5, 47 large instances (394–503 Sessions, sizes REFERENCE and REFERENCE_HARD, seeds 1–3), greedy with a 15 s limit (the share of 60 s) and CP-SAT alone with 60 s; 10 cores shared with other builds, load 12–43, one run each. Flagged by pre-validation: Pin clash, Block without common start and Double period without start end greedy in 13–175 ms; Room over demand makes it use 13.1–15 s (CP-SAT proves it in 3.3–14.4 s). Not flagged: three Lessons for two shared Slots ("hall"), greedy gives up by stall in 0.8–2.2 s (CP-SAT 0.3–1.2 s); computer room Lessons squeezed into two Days, 2.2–5.7 s (CP-SAT 1.0–3.3 s). The rest (6 instances with a daily Teacher limit) turned out feasible.
- L7 (2027-01-01) T5 decision: no cut. (a) Pre-validation would be exact, since each check is a necessary condition, but the web app already refuses a Problem with a finding before it solves (`SolveService.start`), so the only cases that used the whole share never reach greedy there. (b) A tighter stall bound is not safe: of 975 successful repairs on 8,000 constrained problems, the longest stall was 94.65 moves per group (2,461 moves, 26 groups), and 14, 8, 7, 5 and 3 of them stalled for more than 1, 5, 10, 20 and 50 moves per group, so a lower bound than 100 would turn them into `UNKNOWN`. The unflagged cases already stop below the share. No code change.
- L8 (2027-01-01) Checks at 408fc27: `./gradlew check` first failed in `:app:test` (12 tests of `RequestLimitsApiTest`: 404 or a non-JSON body instead of the API's answer) with other builds running; the class alone then passed, and `./gradlew check --continue` was `BUILD SUCCESSFUL` (engine 435 tests, 1 skipped; app 184). `./gradlew :engine:xhsttTest`: 10 tests pass, greedy `FEASIBLE` 0 / 6367 in 699 ms (load about 8).
