# XHSTT SpainSchool — phase 2, wave 2, front B: spread rules over Lesson groups and Day sets

Branch `feat/xhstt-wave2-spread-rules` from `origin/main` (f69434d), worktree `.worktrees/xhstt-wave2-spread`. Follows `odd/tasks/xhstt-phase2-wave1.md` and `docs/xhstt.md` § Phase 2 item 2. Sibling fronts A (Room roles), C (Teacher limits) and D (engine polish) run in parallel on their own branches.

## Specs

- S1 User items verbatim (L1): "2. SpreadEvents sobre grupos de eventos y conjuntos de días, con mínimo y máximo, con peso por restricción (~3700 de coste)." and "5. SPREAD_WEIGHT (1000) no domina a last-hour (100) en teoría."
- S2 User decisions verbatim: L2 "Hard vs soft" and "Web/CSV".
- S3 Model: a Problem carries 0..n spread rules. A rule names a group of Lessons and a list of (Day set, minimum, maximum); it counts the Sessions of the group starting on a Day of each set (a Double period counts once, as in S2) and its deviation is Σ over sets of max(0, min − count) + max(0, count − max). A rule is either hard (deviation must be 0: a model constraint, checked by the Verifier as a hard violation and a diagnosis-mode group with its Spanish rendering) or soft with its own positive weight (Soft term weight × deviation, unless XHSTT's cost function for the mapped constraints differs; then express the cost function they use and document it). The global S2 with w2 stays as it is for the web.
- S4 `docs/formalization.md`, the Verifier (with score breakdown so totals still add up), CP-SAT and greedy change together and agree (same Soft score as objective; property/unit tests covering min, max, multiple Day sets, hard and soft).
- S5 XhsttImport maps every SpreadEvents of SpainSchool to spread rules with their exact weight: `courses` becomes a hard rule (no longer S2 at weight 1000, which resolves item 5), and `links`, `MWF_100`, `MWF_95`, `TWT_100`, `TWT_95`, `95_2`, `50_3`, `80_3`, `100_3` soft rules; the dropped list and the mapping table lose those rows. Our score of each mapped term equals XhsttEvaluator's cost for that constraint on the same solution (test). Update the figures pinned in XhsttRunTest.
- S6 Backward compatibility: a Problem without spread rules scores and solves exactly as today; existing tests keep passing unchanged.
- S7 Web app, JSON, CSV and UI: out of scope (L2 "Web/CSV"); they compile and behave as today. Docs: PRD D3 follow-up dated 2026-12-30 (wave 2, front B; web/CSV follow-up), GLOSSARY if a term is introduced, docs/xhstt.md mapping table and § Phase 2 (the parent measures `xhsttRun` and writes the results section).

Non-goals: Room roles, Teacher limits (fronts A, C); web/CSV/UI.

## Tasks

- T1 S3–S7 model, formalization, verifier, CP-SAT, greedy, diagnosis, XhsttImport, XhsttRunTest. Route: worker. Risk: item 3 (shared objective, verifier and diagnosis code used by every solve). Commits: `feat(engine): add spread rules to the model and the Verifier` (dce7ec7), `feat(engine): solve and diagnose spread rules` (9525a94), `feat(engine): import XHSTT SpreadEvents as spread rules` (c167357); 928 authored lines, past the ~400-line slice: one PR in three reviewable commits. Evidence: RED 15/357 failed (e.g. `costsTheExcessAndTheShortfallOfEveryDaySet`, `s2ASoftSpreadRuleCostsItsExcessAndShortfall`, `aHardSpreadRuleAgainstTheLoadOfItsLesson`, `isUnknownWhenItMissesAHardSpreadMinimum`, `scoresEachSpreadConstraintAsTheEvaluatorDoes`); GREEN `./gradlew check` BUILD SUCCESSFUL (engine 357, 0 failed, 1 skipped; app 179) after one rerun of the load-sensitive `withALimitTooShortForCpSatItReturnsTheGreedyTimetable` (fixed on front D, PR #27); `xhsttTest` 6/6; `xhsttRun` correctness only, loaded machine: CP-SAT `FEASIBLE` 3/3, our score 437 / 434 / 532, XHSTT 33 / 1137, 934, 1232 without post-solve, 5, 8, 3 with it; `courses`, `links`, `last-hour` 0. 408 rules (145 hard); dropped 18 → 9 constraints, 369 → 106 points. XhsttRunTest no longer asserts `OPTIMAL` and `last-hour` = 0 (no longer proved within 60 s on the loaded machine; to recheck in T2). Independent verify (gentle-ai-verify, second attempt after a quota cut): no blocker; items 1-5 met. Brute force on 220 tiny problems: CP-SAT OPTIMAL at the enumerated minimum in 129, INFEASIBLE exactly in the other 91, objective = Verifier total; greedy incremental cost = Verifier marginal on 6449 moves; S6 differential on 59 problems without rules byte-identical (Verifier, greedy, CP-SAT protos, diagnosis); XhsttImport mapping exact (408 rules, 145 hard), per-constraint cost = evaluator on 400 random tiny instances (2506 non-zero soft) and on SpainSchool; `SPREAD_WEIGHT` no longer used. Advisories: property generators use hard minimum 0 only (hard minimum pinned by hand-written tests); Problem.checkSpreadRule throws IllegalArgumentException (engine callers only); `startsWith(id + "/")` in XhsttRunTest could confuse prefix ids.
- T3 Verifier follow-ups: `test(engine): pin spread rules against brute force and the XHSTT evaluator` (e6d7a87) ✓: SpreadBruteForceTest (100 tiny problems against full enumeration, hard minimum > 0 included: CP-SAT, diagnosis, greedy), PartialTimetableSpreadTest (incremental cost = Verifier marginal), XhsttSpreadCostTest (200 random tiny instances vs XhsttEvaluator) and the SpainSchool comparison in the xhstt tag; advisory A3 fixed (exact rule ids in XhsttRunTest). Each assertion fails under a production mutation (reverted); `./gradlew check :engine:xhsttTest --rerun-tasks` BUILD SUCCESSFUL (engine 360, xhstt 7), +2.2 s to check; `:engine:xhsttRun` BUILD SUCCESSFUL after A3 (correctness only, CP-SAT `FEASIBLE` 3/3, XHSTT with post-solve 6 / 1091, 6 / 1372, 5 / 1176).
- [x] T2 timed `xhsttRun` (parent, no other build alongside, `uptime` before/after) and docs/xhstt.md results. Route: parent (docs by worker). Evidence: `./gradlew :engine:xhsttRun --rerun` at c167357, 2026-12-30 23:10-23:13, Apple M4, load `3.04 9.10 12.93` → `22.64 15.49 14.84` (only the test JVM busy, 700-740 % CPU), exit 0; CP-SAT `FEASIBLE` 3/3 at 60 s, our score 447 / 406 / 420, XHSTT 33 / 1347, 1106, 1220 without post-solve, 6, 6, 5 with it; `courses`, `links`, `last-hour` 0. docs/xhstt.md rewritten; `git diff --check` only (no build or test). Commit pending: parent.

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
- L3 Merge of origin/feat/xhstt-wave2-teacher-limits (f7a722c: front C, PR #29, which already holds main a8a5579 with fronts A, PR #28, and D, PR #27) into this branch (038ab99, 2026-12-30). The hard spread rule is renumbered H11 → H13 (H11/H12 are C's Teacher limits) in enums, Verifier, formalization, PRD §4 and GLOSSARY; soft spread stays under S2. XhsttImport combines A's Room roles and closing Lessons, C's busy-time limits and B's spread rules: nothing is dropped. Closing Lessons are in no spread rule and cost nothing (XhsttSpainSchoolTest). XhsttRunTest keeps no `OPTIMAL` / `last-hour` = 0 assertion (front A's, restored by the merge) since CP-SAT ends FEASIBLE here. PartialTimetableSpreadTest now also carries soft Teacher limits. T1/T2 figures above predate the merge. Evidence: `./gradlew check :engine:xhsttTest --rerun-tasks` BUILD SUCCESSFUL (engine 422, 0 failed, 1 skipped; app 179; xhstt 9); `:engine:xhsttRun` correctness only on a loaded machine: CP-SAT FEASIBLE 3/3, XHSTT 0 / 951, 0 / 765, 0 / 577, our score equal to the XHSTT objective. The combined timed run is pending.
