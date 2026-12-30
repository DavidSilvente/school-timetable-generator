# XHSTT SpainSchool — phase 2, wave 2, front C: Teacher limits (days per week, periods per day)

Branch `feat/xhstt-wave2-teacher-limits` from `origin/main` (f69434d), worktree `.worktrees/xhstt-wave2-limits`. Follows `odd/tasks/xhstt-phase2-wave1.md`, `docs/xhstt.md` § Phase 2 items 3–4 and PRD D3. Sibling fronts A (Room roles), B (spread rules) and D (engine polish) run in parallel on their own branches.

## Specs

- S1 User items verbatim (L1): "3. ClusterBusyTimes: un máximo de días por Teacher (~900)." and "4. Máximo de periodos por día por Teacher (PRD D3): blando con peso; hoy cuesta 0, pero no hay nada que lo impida."
- S2 User decisions verbatim: L2 "Hard vs soft" and "Web/CSV".
- S3 Model: a Teacher carries 0..n limits, each hard or soft with its own positive weight: a maximum of busy Days (a Day is busy when the Teacher teaches in any of its Periods) and a maximum of busy Periods per Day. Deviation = Σ of the excess (days above the maximum; per Day, Periods above the maximum). Hard: model constraint, Verifier hard violation, diagnosis-mode group with its Spanish rendering. Soft: weight × deviation, unless XHSTT's cost function for the mapped constraints differs; then express the one they use and document it. A minimum is added only if a mapped SpainSchool constraint has one.
- S4 `docs/formalization.md`, the Verifier (with score breakdown so totals still add up), CP-SAT and greedy change together and agree (same Soft score as objective; property/unit tests for both limits, hard and soft).
- S5 XhsttImport maps the six ClusterBusyTimes (weight 100, one Teacher each) and LimitBusyTimes (≤ 6 a day, weight 100, 66 Teachers) to Teacher limits with their exact weights and time groups; the dropped list and mapping table lose those rows. Our score of each mapped term equals XhsttEvaluator's cost for that constraint on the same solution (test). Update the figures pinned in XhsttRunTest.
- S6 Backward compatibility: a Problem without Teacher limits scores and solves exactly as today; existing tests keep passing unchanged.
- S7 Web app, JSON, CSV and UI: out of scope (L2 "Web/CSV"). Docs: PRD §6 and D3 updated as its 2026-12-30 follow-up announced ("Entra en la fase 2 y actualiza PRD §6 y D3"), with the web/CSV follow-up; GLOSSARY if a term is introduced; docs/xhstt.md mapping table and § Phase 2 (the parent measures `xhsttRun` and writes the results section).

Non-goals: Room roles, spread rules (fronts A, B); web/CSV/UI.

## Tasks

- T1 S3–S7 model, formalization, verifier, CP-SAT, greedy, diagnosis, XhsttImport, XhsttRunTest, PRD. Route: worker. Risk: item 3 (shared objective, verifier and diagnosis code used by every solve). Commits: `feat(engine): add Teacher limits to the model and the Verifier` (d397869), `feat(engine): enforce Teacher limits in CP-SAT, greedy and diagnosis` (eb02c7b), `feat(engine): import XHSTT busy-time limits as Teacher limits` (38d7636); 1064 authored lines, past the ~400-line slice: one PR in three reviewable commits. Evidence: RED 20/366 failed (TeacherLimitsTest 5, CpSatTeacherLimitsTest 4, GreedySolverTest 4, CpSatDiagnoserTest 2, XhsttImportTest 3, property tests 2); GREEN `./gradlew check` BUILD SUCCESSFUL (engine 366, 0 failed, 1 skipped; app 179); `xhsttTest`, `xhsttRun` BUILD SUCCESSFUL, correctness only (CP-SAT `OPTIMAL` 3/3, our score 0, XHSTT 33 / 2703, 3837, 4162 without post-solve, 5, 5, 4 with it; ClusterBusyTimes, LimitBusyTimes, `last-hour` 0). Dropped 18 → 11 constraints, 369 → 297 points. Pending: Spanish rendering of TEACHER_MAX_DAYS / TEACHER_MAX_PERIODS in frontend (web follow-up, L3). Independent verify (gentle-ai-verify): no blocker; S3-S7 met; differential on 23 problems without limits identical (CP model protos hash-equal; CP-SAT FEASIBLE objectives differ only by time limit and load). Its durable tests: `test(engine): pin tight Teacher limits and non-zero XHSTT limit costs` (700373d): TeacherLimitsAgreementTest (40 tight cases, +7-11 s to check), three XhsttImportTest cases, XhsttSpainSchoolTest on a perturbed solution (ClusterBusyTimes and LimitBusyTimes costs > 0 equal the evaluator's); each assertion fails under a production mutation (reverted); `./gradlew check :engine:xhsttTest` BUILD SUCCESSFUL (engine 370, app 179, xhstt 7).
- T3 Verifier follow-ups: durable regression tests (700373d) ✓.
- T2 timed `xhsttRun` (parent, no other build alongside, `uptime` before/after) and docs/xhstt.md results ✓. Route: parent (measurement), worker (docs). Evidence: `./gradlew :engine:xhsttRun --rerun` on 700373d, 2026-12-30 23:07-23:09, Apple M4, 10 cores, macOS 27.2.1, started at 1-min load < 3, a 15 s CPU sampler showed only the test JVM; BUILD SUCCESSFUL; greedy `UNKNOWN` 0.3 s; CP-SAT `OPTIMAL` 3/3 in 8.0 / 10.4 / 8.5 s, our score 0; XHSTT objective 4200 / 3414 / 2956, infeasibility 33 without post-solve, 7 / 6 / 9 with it; ClusterBusyTimes, LimitBusyTimes, `last-hour` 0. An earlier run under residual load from another branch is not reported.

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
- L3 Merge of origin/main (a8a5579: fronts A, PR #28, and D, PR #27) into this branch (a58e114, 2026-12-30): conflicts in SessionVariables, PartialTimetable.canPlace (per-role Room list plus H11/H12), CpSatSolverPropertyTest, XhsttRunTest, XhsttSpainSchoolTest (the perturbed solution now fills every Room role), PRD follow-ups and docs/xhstt.md; closing Lessons use limitless placeholder Teachers, so they count against no Teacher limit and no XHSTT cost. T1/T2 figures above (297 dropped points, post-solve infeasibility) predate the merge: combined A+C has no post-solve, 9 of 79 constraints and 263 points dropped. Evidence: `./gradlew check` BUILD SUCCESSFUL (engine 406, 0 failed, 1 skipped; app 179), `:engine:xhsttTest` 8/8, `:engine:xhsttRun` correctness only: CP-SAT OPTIMAL 3/3, our score 0, XHSTT 0 / 3735, 0 / 2983, 0 / 3333. docs/xhstt.md keeps front A's measured results; the combined run is pending a measurement.
