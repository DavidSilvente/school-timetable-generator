# Rerun the reference-hard benchmark on an idle machine

Branch `docs/reference-hard-rerun` from `origin/main` (a6bb75a).

## Specs

- S1 User choice verbatim: "Repetir benchmark de reference-hard" — "~25 min con la máquina libre (sin otros builds en paralelo); actualiza el spike-report."
- S2 Why: the numbers in `docs/spike-report.md` section "Harder reference instance" were measured at load average 20–38 with three other Gradle builds in parallel (PR #15 caveat: "Repeat on an idle machine before comparing times and scores").
- S3 Run `./gradlew :engine:benchmark` three times, sequentially, with no other build or load-generating process started by you; record `uptime` before and after each run. If the load average before a run is above ~4 (other activity on the machine), wait and note it rather than measuring under load.
- S4 Update the "Harder reference instance" section in `docs/spike-report.md` with the idle-machine results (same tables/metrics: feasibility, time to first feasible, score per limit and run, greedy baseline, optimality proofs, NFR-3 verdict) and the load conditions. Keep the earlier loaded-machine numbers, clearly labelled as such, or summarise them in one line; compare the two. Do not change code or the engine.

## Tasks

- T1 S1–S4. Route: worker (context backstop). Commit: `docs: rerun the reference-hard benchmark on an idle machine` ✓ (3 runs BUILD SUCCESSFUL, 464/412/410 s, load before each run 3.3–3.8)

## Log

- L1 User: "perfecto, vamos a arreglar eso si" → selected "Repetir benchmark de reference-hard".
- L2 Evidence: idle NFR-3 9/9, first feasible by 5 s at the latest; no optimality proved at 60 s; 60 s scores idle seed 1 90–123, seed 2 230–413, seed 3 161–168 (loaded: 130–192, 333–579, 154–264).
