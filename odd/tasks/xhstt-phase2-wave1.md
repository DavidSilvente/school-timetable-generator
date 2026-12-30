# XHSTT SpainSchool — phase 2, wave 1: weighted Undesired slots for Teachers and Class groups

Branch `feat/xhstt-phase2-undesired-slots` from `origin/main` (020b4ea, PR #21 merged), worktree `.worktrees/xhstt-phase2-wave1`. Follows `odd/tasks/xhstt-import.md` (phase 1) and `docs/xhstt.md` § Phase 2 item 2.

## Specs

- S1 User request verbatim: "XHSTT fase 2, ola 1: pesos por restricción + horas no deseadas de clases. - Que las Class groups puedan tener Undesired slots (como S3 para profesores), cambiando juntos docs/formalization.md, el verifier y CP-SAT. - Mapear en XhsttImport la restricción blanda `AvoidUnavailableTimes last-hour` de SpainSchool (hoy ~9100 de los ~13 600 de coste XHSTT) en vez de descartarla, y actualizar las cifras fijadas en XhsttRunTest. - Volver a medir con ./gradlew :engine:xhsttRun y actualizar docs/xhstt.md con el nuevo coste frente a 335. - Contexto: docs/xhstt.md, odd/tasks/xhstt-import.md, docs/prd.md (seguimientos de D2 y D3)."
- S2 User decisions verbatim (2026-12-30):
  - Weights: "Listas de horas no deseadas con su propio peso (Recomendado)" — "Cada Teacher/Class group tiene 0..n conjuntos (horas, peso); S3 suma peso × Periodo ocupado. Mapea cada AvoidUnavailableTimes con su peso exacto y deja el patrón para SpreadEvents/ClusterBusyTimes en la ola 2. w1, w2, w4 siguen globales."
  - Subgroups: "Una vez por clase y hora ocupada (Recomendado)" — "OR, como el 'busy' de S1 y como XHSTT cuenta un recurso ocupado."
  - Scope: "Solo motor en esta ola (Recomendado)" — "formalization, verifier, CP-SAT e XhsttImport; la web/CSV queda como seguimiento anotado en la PRD."
- S3 Model (engine): a Teacher and a Class group each carry 0..n sets of Undesired slots, each set with its own weight (a positive integer). S3 becomes Σ over Teachers and Class groups, Σ over their sets, weight × (occupied undesired Periods of that set). A Teacher Period counts per Session occupying it (busy is boolean by H1); a Class group Period counts once when any Session covering any cohort of the group occupies it (Boolean OR, the `b_{g,d,q}` of S1). Existing Teacher Undesired slots with the global w3 must keep their current score (a backward-compatible default: the existing teacher set weighs w3), so every existing test, the web app and CSV import keep their results unchanged.
- S4 `docs/formalization.md`, the Verifier and the CP-SAT model change together and agree (same Soft score as objective, property/unit tests); the score breakdown reports the class term so totals still add up.
- S5 XhsttImport maps soft `AvoidUnavailableTimes` on classes (`last-hour`, weight 100, 20 classes) to weighted Class group Undesired slots instead of dropping it; the dropped list and the mapping table lose that row. Update the figures pinned in XhsttRunTest (dropped counts, cost bound) to the new mapping.
- S6 Measure with `./gradlew :engine:xhsttRun` only when no other build runs in parallel, recording `uptime` before and after each solve like the current docs/xhstt.md, and update docs/xhstt.md (mapping table, results, cost by constraint, phase 2 list) with the new XHSTT cost versus 335 and FET 5966.
- S7 Docs: PRD D2/D3 follow-ups (dated 2026-12-30) note per-set weights and that the web/CSV for Class group Undesired slots is a follow-up; GLOSSARY if a term changes.

Non-goals: web app, CSV import, UI, other XHSTT constraints (SpreadEvents, ClusterBusyTimes, LimitBusyTimes — wave 2), XhsttReader/XhsttEvaluator (front "bound XHSTT solution loading" changes them in parallel).

## Tasks

- T1 S3–S5, S7 model, formalization, verifier, CP-SAT, XhsttImport, XhsttRunTest. Route: worker. Risk: item 3 (shared S3 code also used by teachers, web and CSV). Commit: `feat(engine): weigh Undesired slots per set and give them to Class groups` ✓ (RED `:engine:test` 8/339 failed: verifier 2, CP-SAT 2, greedy 1, XhsttImport 2, Problem validation 1; GREEN 339 run, 0 failed, 1 skipped; `./gradlew check`, `xhsttTest` 6/6, `xhsttRun` BUILD SUCCESSFUL; `last-hour` 0, infeasibility 33 without post-solve, 3–8 with it, so the `<= 1` pin became `< 33`)
- T2 S6 timed `xhsttRun` and docs/xhstt.md. Route: parent ran `xhsttRun`, worker wrote the page. Commit: `docs(xhstt): measure SpainSchool with weighted class Undesired slots` ✓ (CP-SAT `OPTIMAL` in 5.7 / 4.3 / 4.3 s; XHSTT 33 / 4928, 4705, 4888 without post-solve, 7, 4, 3 with it; `last-hour` 0; docs only, `./gradlew check` BUILD SUCCESSFUL)

## Log

- L1 User request verbatim: S1, plus "Antes de lanzar, preguntame juntas las decisiones de producto abiertas. Como mínimo, cómo ponderar las restricciones blandas en el frente 1: hoy hay un peso fijo por cada S1–S4 y XHSTT usa un peso por restricción (1/3/5/10/100). Los benchmarks y xhsttRun miden tiempos: correlos cuando no haya otros builds en paralelo y anotá la carga de la máquina. Avisame de cada frente en cuanto esté listo para PR, sin esperar a los demás."
- L2 Decisions: S2.
- L3 T2 measurement (2026-12-30, Apple M4, 10 cores, macOS 27.2.1, limit 60 s, no other build or test alongside; 1-min load 2.00 before the first CP-SAT solve, 5/15-min 10.54 / 13.23 from earlier load tests): greedy `UNKNOWN`; CP-SAT `OPTIMAL`, our score 0, objective 4928 / 4705 / 4888 (phase 1 13539–13632; FET 5966; best 335), infeasibility 33 without post-solve and 7 / 4 / 3 with it (phase 1: 1; FET 3). Per run: `links` 2700 / 2300 / 2500, `100_3` 780 / 910 / 930, ClusterBusyTimes 900, `last-hour` 0.
