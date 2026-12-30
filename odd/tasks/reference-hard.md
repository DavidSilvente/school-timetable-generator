# Harder reference instance

Branch `feat/reference-hard` from `origin/main` (e883f62), worktree `.worktrees/reference-hard`.

## Specs

- S1 User request verbatim: "Instancia de referencia más difícil: más carga por profesor y más bloques, benchmark repetido y spike-report actualizado."
- S2 User choice verbatim: "Se añade como 'reference-hard' (Recomendado)" — "La de §8 sigue siendo la base comparable con el spike-report anterior; la difícil se suma al benchmark."
- S3 Default announced to the user (not contradicted): "la carga media por profesor sube un 25 % aprox. y los bloques se duplican, siempre que siga siendo factible. Si deja de cumplir NFR-3 (60 s), se documenta en el informe y no se ajusta el motor."
- S4 Add `reference-hard` next to the existing reference instance in the synthetic generator, same structure (35 periods, 4 rooms, 21 groups...), deterministic seed. Feasibility must hold by construction or be checked by the generator's existing means; state measured averages (load per teacher, blocks) vs the reference.
- S5 Benchmark: include `reference-hard` in `./gradlew :engine:benchmark`; "benchmark repetido" = run it repeatedly (several seeds/runs as the benchmark already supports or at least 3 runs) and report variance. Same metrics as §8: feasibility rate, time to first feasible, soft score over time vs greedy baseline. Run on this machine via the documented command; note load conditions like the current report does.
- S6 `docs/spike-report.md` updated with a new section for the harder instance (numbers, NFR-3 verdict), keeping previous results. Tests for the generator (sizes, load, block count, determinism).

Non-goals: tuning the engine.

## Tasks

- T1 S1–S6. Route: worker, background. Commit: `feat(engine): add a harder reference instance to the benchmark` ✓ (RED 3/20; GREEN generator tests; benchmark ×3 BUILD SUCCESSFUL; `./gradlew check` BUILD SUCCESSFUL)

## Log

- L1 User request verbatim: "Lanza en paralelo, cada uno en su propio worktree, rama y PR, desde main actualizado: [...] 4. Instancia de referencia más difícil: más carga por profesor y más bloques, benchmark repetido y spike-report actualizado. [...] Avísame de cada frente en cuanto esté listo para PR, sin esperar a los demás."
- L2 Decisions: S2; PRs: "Cada PR; abro yo los PR al terminar".
- L3 Worker evidence: load 6.65 → 8.32 per teacher (+25 %); blocks 15 → 30 (20 electives + 10 splits; the two labs cap doubles at 15/week, so splits only went 8 → 10). NFR-3 holds 9/9 (first feasible ≤ 15 s); no optimality proved at 60 s; greedy finds no timetable for seed 2. Machine load 20–38 during runs (concurrent builds).
