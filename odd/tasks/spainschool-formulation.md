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

- T1 S4: the harness enters the repository as a test with its own tag (not `xhsttRun`, not `xhstt`), run by its own Gradle task `xhsttExperiment` outside `check`; variants and limits chosen by Gradle properties; prints per-run status, objective, best bound, XHSTT cost by constraint and Verifier agreement. Route: worker. Commit: —.
- T2 S1a, S2: symmetry breaking between interchangeable Sessions of one Lesson, as a harness-selectable variant. Route: worker. Risk: item 3 (the CP-SAT model serves every solve of the web app). Commit: —.
- T3 S1b, S2: day-level decisions for the spread rules (decision strategy and/or day hint), as a harness-selectable variant. Route: worker. Risk: item 3. Commit: —.
- T4 S1c, S2: greedy soft improvement pass within the 25 % warm-start share, as a harness-selectable variant. Waits for front 2 (it rewrites `Repair.bestMove` and `PartialTimetable` shortfall); built on top of front 2's branch or merge. Route: worker. Risk: item 3. Commit: —.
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
