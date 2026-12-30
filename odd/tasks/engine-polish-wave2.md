# Engine polish after XHSTT wave 1 (wave 2, front D)

Branch `fix/engine-polish-wave2` from `origin/main` (f69434d), worktree `.worktrees/xhstt-wave2-polish`. Follows `odd/tasks/xhstt-phase2-wave1.md` L4–L6 and `docs/acceptance-coverage.md` § Gaps. Sibling fronts A, B, C (XHSTT model) run in parallel on their own branches.

## Specs

- S1 User item verbatim (L1): "6. Test sensible a la carga: CpSatSolverTest.withALimitTooShortForCpSatItReturnsTheGreedyTimetable falló una vez con NoSuchElementException." Find the cause from the code (where the exception can arise when CP-SAT finds nothing within the limit or the machine is loaded) and fix the cause, not only the test's limit; a test pins the fixed behaviour.
- S2 User item verbatim (L1): "7. El tope de carga de #24 cobra (1+R)×duración por cada evento ausente de la solución; sería O(R)." The solution-loading work bound (MAX_WORK, PR #24) charges an absent event what its work actually costs; a test pins that a solution with absent events within the bound loads and that the bound still rejects oversized input.
- S3 User item verbatim (L1): "9. Huecos de AC: FR-1 AC2 (no hay ningún test de elapsed ≤ límite en CP-SAT), minimalidad de FR-4 solo con SEED=1, NFR-3 fuera de CI, FR-8 y FR-10–13 sin AC." In this front: a CP-SAT test asserting that a solve ends within its configured time limit (with the tolerance the engine documents, if any) and returns the best solution found; minimality of FR-4 asserted on more seeds of the infeasible instances than SEED=1, within check's time budget. Update docs/acceptance-coverage.md (FR-1 AC2 status, gaps 1–2). NFR-3 in CI and ACs for FR-8, FR-10–13 need product decisions and stay listed as gaps.
- S4 User item verbatim (L1): "8. :app:test falló una vez (148/179) por SSL con PostgreSQL; vigilar." Watch only: record in the Log whether it recurs in this front's runs.

Non-goals: model changes (fronts A–C); CI workflow changes.

## Tasks

- T1 S1–S4. Route: worker. Risk: item 6 for S1 (a load-dependent failure no deterministic test catches today); S2 relaxes an input-size guard (item 2). Commits: `fix(engine): charge an absent XHSTT event its resources once` (36415dd, S2) ✓; `test(engine): pin the greedy fallback, the CP-SAT time limit and minimality on more seeds` (272f9f2, S1, S3) ✓ (RED 2/20: S1 `NoSuchElementException` at CpSatSolverTest.java:639 with the old test's limit at 1 ms, S2 `chargesAnAbsentEventItsResourcesOnceWhateverItsDuration` `XhsttFormatException`; GREEN `./gradlew check` BUILD SUCCESSFUL, engine 358 run 0 failed 1 skipped, app 179 0 failed, load 8–22 from parallel fronts; S3 adds ~12 s quiet / ~33 s loaded plus 3 s to check)

## Log

- L1 User request verbatim (2026-12-30): "Seguimos puliendo el motor (school-timetable-generator). main está en f69434d con los PRs #22–#26 mergeados:
- #25: XHSTT fase 2, ola 1. Undesired sets ponderados (0..n conjuntos (horas, peso)) para Teachers y Class groups.
  Una hora de clase cuenta una vez aunque haya varios Subgrupos a la vez.
  Las horas no deseadas de los profesores siguen pesando w3.
  Cambiaron juntos formalization, verifier, CP-SAT y greedy.
  XhsttImport mapea `last-hour` con peso 100.
  #26 agregó tests de seguimiento.
- #24: la carga de soluciones XHSTT tiene un tope de trabajo (MAX_WORK).
- #23: tope de 30 s en progressOfARegenerationEndsAtTheResult.
- #22: docs/acceptance-coverage.md (11 AC: 10 cubiertos, FR-1 AC2 parcial).

Estado de SpainSchool (docs/xhstt.md): CP-SAT llega a OPTIMAL en ~5 s, con coste XHSTT 3–7 / ~4700–4900.
Comparación: FET da 3 / 5966 y el mejor publicado 0 / 335.
Coste que queda: SpreadEvents `links` ~2300–2700, 100_3 ~800–900, ClusterBusyTimes 900, otros ~600.

Contexto a leer primero: docs/xhstt.md (sección Phase 2), odd/tasks/xhstt-phase2-wave1.md (Log L4–L6, pendientes), docs/formalization.md, docs/prd.md (seguimientos de D2/D3), docs/acceptance-coverage.md (Gaps).

Pendientes conocidos, para ir arreglando:
1. Dos Rooms por Session (una lista de Room types requeridos): es lo único duro que falta y la causa de la infeasibility 3–7 que deja el rol PISTA tras el post-solve.
2. SpreadEvents sobre grupos de eventos y conjuntos de días, con mínimo y máximo, con peso por restricción (~3700 de coste).
3. ClusterBusyTimes: un máximo de días por Teacher (~900).
4. Máximo de periodos por día por Teacher (PRD D3): blando con peso; hoy cuesta 0, pero no hay nada que lo impida.
5. SPREAD_WEIGHT (1000) no domina a last-hour (100) en teoría.
6. Test sensible a la carga: CpSatSolverTest.withALimitTooShortForCpSatItReturnsTheGreedyTimetable falló una vez con NoSuchElementException.
7. El tope de carga de #24 cobra (1+R)×duración por cada evento ausente de la solución; sería O(R).
8. :app:test falló una vez (148/179) por SSL con PostgreSQL; vigilar.
9. Huecos de AC: FR-1 AC2 (no hay ningún test de elapsed ≤ límite en CP-SAT), minimalidad de FR-4 solo con SEED=1, NFR-3 fuera de CI, FR-8 y FR-10–13 sin AC.

Propuesta para arrancar: XHSTT fase 2, ola 2. Antes de lanzar, preguntame juntas las decisiones de producto abiertas (alcance de la ola, cómo modelar las dos Rooms por Session, si la web/CSV de Undesired sets entra ya).
Igual que antes: un worktree, una rama y un PR por frente, desde main actualizado.
Los benchmarks y xhsttRun miden tiempos: correlos cuando no haya otros builds en paralelo y anotá la carga de la máquina.
Avisame de cada frente en cuanto esté listo para PR."
- L2 User decisions (2026-12-30): the chosen options, quoted verbatim with the text they were offered with:
  - Scope (all four): "A · Dos Rooms por Session (Recomendado)" — "Es lo único duro que falta. Elimina el post-solve de PISTA y la infeasibility de 3–7."; "B · SpreadEvents generalizado (Recomendado)" — "Grupos de Lessons × conjunto de Days, con mín/máx y peso por regla (~3700 de coste: links, 100_3, MWF…)."; "C · Límites por Teacher (Recomendado)" — "Máximo de días (ClusterBusyTimes, 900) y máximo de periodos por día (D3). Comparten la forma: un límite y un peso."; "D · Pulido del motor (Recomendado)" — "Puntos 6, 7 y 9: test sensible a la carga, tope O(R) de #24, test elapsed ≤ límite (FR-1 AC2). Va en un PR chico."
  - Two Rooms: "Lista de Room types por Lesson (Recomendado)" — "σ_s pasa a ser una lista; z_{s,i,r} por rol; H3/H6/H7 por rol; el Pin y la Reference pasan a llevar una Room por rol. El JSON acepta el campo viejo de un solo tipo." Preview: "Lesson.requiredRoomTypes: [GIM, PISTA] / H4: Σ_r z_{s,i,r} = 1 por rol i / H3: una Room no puede cubrir dos roles a la vez / H7: type_r = σ_{s,i} / JSON: \"roomType\" (se sigue aceptando) | \"roomTypes\": [...] / Web/CSV: siguen con un solo tipo (seguimiento)"
  - Web/CSV: "Sigue de seguimiento (Recomendado)" — "La ola 2 es solo del motor, como la ola 1. Las reglas nuevas (spread, límites, dos Rooms) también quedan fuera de la web/CSV."
  - Hard vs soft: "Cada regla dura o blanda+peso (Recomendado)" — "Como XHSTT: una regla dura es una restricción del modelo (y la ve el diagnóstico). `courses` pasa a ser dura, así que el punto 5 queda resuelto de raíz. El S2 global sigue igual para la web."
- L3 T1 (2026-12-30). S1: the `NoSuchElementException` came from the test's greedy baseline (`objective().orElseThrow()`), run under the same 1 s limit; greedy returns UNKNOWN when it does not finish in time (reproduced with 1 ms). The solver already returns UNKNOWN there, as its time limit requires, so only tests changed. S4: the `:app:test` PostgreSQL SSL failure did not recur in one `./gradlew check` run (179/179, load average 8–22).
