# End-to-end PRD §8 demo with Playwright

Branch `feat/e2e-demo` from `origin/main` (e883f62), worktree `.worktrees/e2e-demo`.

## Specs

- S1 User request verbatim: "Demo de la PRD §8 automatizada: test end-to-end con Playwright que recorra la demo completa en un navegador real (importar → generar → ver la puntuación → mover → ver el conflicto → fijar → regenerar → exportar), en una carpeta e2e/ con su propio job de CI."
- S2 PRD §8 verbatim: "A demo flow: import → generate → inspect score → move a session → see the conflict → pin → regenerate with minimal changes → export."
- S3 CI, user choice verbatim: "Cada PR; abro yo los PR al terminar" — "E2E (solo Chromium) en cada PR y push a main; cada frente termina con su PR abierto y te aviso."
- S4 `e2e/` is its own folder (own `package.json`, Playwright config, lockfile). It runs against the real app as the project runs it (find the documented way: Docker Compose and/or `./gradlew :app:bootRun` with the built SPA; reuse it, do not invent a new environment). One test walks the whole flow through the UI only, asserting at each step what the user sees: imported problem listed; generation finishes and the timetable shows; score visible; drag a session (Playwright drag) to a cell that creates a hard conflict and the conflict is shown and named; pin a session; regenerate and the pinned session stays put and the conflict is gone; export downloads a CSV whose content is checked. Use a sample under `samples/` (e.g. `ies-pequeno.json`) or a small fixture in `e2e/`.
- S5 New job in `.github/workflows/ci.yml` (or a separate workflow file if cleaner) running on pull_request and push to main, Chromium only, uploading the Playwright report/trace on failure. `./gradlew check` is unchanged.
- S6 Docs: README section on running the e2e locally.

Non-goals: covering the guided-editing (green/red) feature, other browsers, visual regression.

## Tasks

- T1 S1–S6. Route: worker, background. Commit: `test(e2e): automate the PRD demo flow with Playwright` ✓ (local `CI=1 npm test` passed 4 times; no product behaviour changed, so no RED)

## Log

- L1 User request verbatim: "Lanza en paralelo, cada uno en su propio worktree, rama y PR, desde main actualizado: [...] 3. Demo de la PRD §8 automatizada: test end-to-end con Playwright que recorra la demo completa en un navegador real (importar → generar → ver la puntuación → mover → ver el conflicto → fijar → regenerar → exportar), en una carpeta e2e/ con su propio job de CI. [...] Avísame de cada frente en cuanto esté listo para PR, sin esperar a los demás."
- L2 Decision: S3.
- L3 Worker evidence: Playwright starts the project's docker-compose.yml with `e2e/compose.e2e.yaml` (project `timetable-e2e`, port 18080, tmpfs database). Drag uses the mouse API (`dragTo` cannot drop on a cell covered by a session). Parent added `e2e` to `.dockerignore` so test reports do not invalidate the image cache.
