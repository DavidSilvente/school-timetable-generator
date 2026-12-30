# XHSTT SpainSchool — phase 2, wave 2, front A: several Rooms per Session

Branch `feat/xhstt-wave2-room-roles` from `origin/main` (f69434d), worktree `.worktrees/xhstt-wave2-rooms`. Follows `odd/tasks/xhstt-phase2-wave1.md` and `docs/xhstt.md` § Phase 2 item 1. Sibling fronts B (spread rules), C (Teacher limits) and D (engine polish) run in parallel on their own branches.

## Specs

- S1 User item verbatim (L1): "1. Dos Rooms por Session (una lista de Room types requeridos): es lo único duro que falta y la causa de la infeasibility 3–7 que deja el rol PISTA tras el post-solve."
- S2 User decisions verbatim: L2 "Two Rooms" and "Web/CSV".
- S3 Model: a Lesson requires an ordered list of Room types σ_{s,1..k} (k ≥ 0; the same type may repeat); each entry is a role of its Sessions. H4: exactly one Room per role. H7: the Room of role i has type σ_{s,i}. H6: each role's Room holds the Session's audience, as today for the single Room. H3: a Room hosts at most one (Session, role) per occupied Period, so one Room never covers two roles of the same Session. A Pin may fix the Room of any role; a Reference assignment carries one Room per role; S4 counts a Session as changed if its start or any referenced role Room changed (still at most 1 per Session). Diagnosis mode: the "Room requirement of Lesson l" group covers every role. Greedy and pre-validation (room demand per type) follow the same rules.
- S4 Backward compatibility: a Lesson with zero or one Room type behaves exactly as today in model, Verifier, CP-SAT, greedy, diagnosis and their messages (same scores, same findings); existing tests keep passing unchanged.
- S5 `docs/formalization.md` (§1 sets, §2 z_{s,i,r}, §3 H3/H4/H6/H7/H8, §4 S4, §5 diagnosis groups, §6 if sizes change), the Verifier and CP-SAT change together and agree (same Soft score as objective; property/unit tests including a two-role case).
- S6 XhsttImport: an event needing a gym and a court at once becomes a Lesson with both Room types (GIM, PISTA); PISTA1/PISTA2 become Rooms of type PISTA; preassigned courts/gyms map to the matching role (Pin or what keeps the solver from giving them away), replacing the PISTA-as-Teacher and placeholder-Lesson workarounds where the new model covers them; the post-solve PISTA filling goes away if nothing needs it; the dropped list and the import's rejection of "rooms that would need two Room types" change accordingly. Update the figures pinned in XhsttRunTest (dropped counts, infeasibility; expected 0 if the run shows it).
- S7 Web app, web/app JSON, CSV and UI: out of scope (L2 "Web/CSV"). They keep a single Room type and must compile and behave exactly as today; the PRD records multi-role Rooms in the web as a follow-up.
- S8 Docs: GLOSSARY (Room type / role term if introduced), PRD D2 follow-up dated 2026-12-30 (wave 2, front A), docs/xhstt.md mapping table and § Phase 2 (the parent measures `xhsttRun` and writes the results section).

Non-goals: spread rules, Teacher limits (fronts B, C); web/CSV/UI; XhsttEvaluator changes unless a two-room solution export needs them.

## Tasks

- T1 S3–S7 model, formalization, verifier, CP-SAT, greedy, validation, diagnosis, XhsttImport, XhsttRunTest. Route: worker. Risk: item 3 (shared Room code used by the web, CSV and every solve). Commits: `feat(engine): require a list of Room types per Lesson and verify each role` (611629f), `feat(engine): solve and diagnose several Rooms per Session` (ee2750b), `feat(engine): give each role its Room in greedy, pre-validation and move targets` (722bbe0), `feat(engine): import SpainSchool's gyms and courts as Room roles` (8f69c98); 1506 authored lines, past the ~400-line slice: one PR in four reviewable commits. Evidence: RED 25/366 failed with the list API scaffolded on the first role (e.g. `reportsOneRoomCoveringTwoRolesOfASession`, `assignsOneRoomPerRole`, `givesEveryRoleItsOwnRoom`, `closesAnUnavailableRoomWithAPinnedLesson`); the two-role property test had no RED (scaffold agreed by ignoring role 2); GREEN `./gradlew check` BUILD SUCCESSFUL (engine 366, 0 failed, 1 skipped; app 179); `xhsttTest`, `xhsttRun` BUILD SUCCESSFUL, correctness only (CP-SAT `OPTIMAL` 3/3, our score 0, XHSTT infeasibility 0, objective 3817 / 4707 / 3448; 231 Lessons, 445 Sessions, 68 Teachers, 22 Class groups, 4 Rooms; 335 dropped points, none hard). Decisions: PISTA1/PISTA2 unavailability as 6 pinned closing Lessons; a preassigned Room adds a role of its existing Room type, not its own Room type; post-solve removed. Independent verify (gentle-ai-verify): no blocker; S3-S8 met; differential base vs HEAD identical where deterministic (31 OPTIMAL, 6 INFEASIBLE, 18 diagnoses); advisories A1 PreValidator misses [GIM,GIM] with one gym (CP-SAT and diagnosis catch it), A2 greedy UNKNOWN on 2/80 feasible multi-role problems, A3 Pin with extra roles throws a plain IllegalArgumentException (engine callers only), A5 RoomChoices n^k. Its durable tests: `test(engine): pin multi-role pins and references and the closed SpainSchool courts` (46c5d44): multiRoleProblemsPassTheVerifierWithTheSameScore (40 seeds, 0-3 roles, per-role Pins and References, CP-SAT and greedy) and theClosingLessonsHoldTheUnavailableRoomsAndStayOutOfTheSolution; each assertion fails under a production mutation (reverted); `./gradlew check` and `:engine:xhsttTest` BUILD SUCCESSFUL.
- T3 Verifier follow-ups: durable regression tests (46c5d44) ✓.
- T2 S8 timed `xhsttRun` (parent, no other build alongside, `uptime` before/after) and docs/xhstt.md results ✓. Route: parent (measurement), worker (docs). Evidence: `./gradlew --rerun-tasks :engine:xhsttRun` at 46c5d44 on 2026-12-30, Apple M4, 10 cores, macOS 27.2.1, first of three branches run in series: BUILD SUCCESSFUL; greedy `UNKNOWN` 0.3 s; CP-SAT `OPTIMAL` 3/3 in 9.2 / 8.2 / 5.4 s, our score 0, XHSTT 0 / 4998, 0 / 4481, 0 / 3909; load (1/5/15 min) 2.88 / 6.94 / 11.17 at launch, 4.02 / 6.93 / 11.07 before the first solve, 9.42 / 7.82 / 11.22 after the last (5 and 15 min carried earlier parallel verification runs).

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
- L3 Parent reading of L2 (to confirm with the user): the preview line "JSON: \"roomType\" (se sigue aceptando) | \"roomTypes\": [...]" and the "Web/CSV" decision ("Las reglas nuevas (spread, límites, dos Rooms) también quedan fuera de la web/CSV") pull apart, since the Problem JSON is the web import. Taken as: the engine model carries the list; the web/app JSON keeps accepting only "roomType" unchanged; "roomTypes" in the web JSON joins the web/CSV follow-up (S7).
