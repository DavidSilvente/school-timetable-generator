# CI robustness

Branch `ci/e2e-robustness` from `origin/main` (a6bb75a).

## Specs

- S1 User choice verbatim: "Robustez de CI" — "Logs del servidor en el artefacto del E2E, las dos regex y el CpSatSolverPropertyTest de 500 ms. PR propio."
- S2 Review finding R4-e2e-no-server-logs verbatim: "Sugerencia: poner `stdout: 'pipe'` en el `webServer` o añadir un paso `if: failure()` que ejecute `docker compose -p timetable-e2e logs` y suba el resultado." When the e2e job fails, the uploaded artifact must contain the app and database logs.
- S3 Review finding R3-002 verbatim: "Las expresiones regulares se construyen escapando solo el primer punto con `label.replace('.', '\\\\.')`. `dayName` no se escapa, y la línea 67 repite el patrón con `movedName`. [...] sería más robusto escapar con una función general o comparar cadenas exactas." Fix in `e2e/tests/demo.spec.ts`.
- S4 `CpSatSolverPropertyTest.randomProblemsPassTheVerifierWithTheSameScore` failed once locally under heavy load: no case came out `INFEASIBLE` (some were `UNKNOWN`) with `SolveOptions(Duration.ofMillis(500))`, line 31; it asserts `statuses` contains `OPTIMAL` and `INFEASIBLE` (line 53). Make it not depend on machine load without weakening what it checks (every solution passes the verifier with the same score; both statuses are reached). Diagnose first (which random problems end UNKNOWN and why); acceptable fixes are e.g. a time limit that proves infeasibility deterministically or a fixed number of search workers, not dropping the assertion.
- S5 Also mention in the README e2e section that local runs leave the containers stopped and how to remove them (`docker compose -p timetable-e2e -f ../docker-compose.yml -f compose.e2e.yaml down -v`), a non-blocking finding from the previous e2e verification.

## Tasks

- T1 S1–S5. Route: worker (context backstop). Commits: `ci(e2e): keep server logs and escape selector regexes`, `test(engine): give the CP-SAT property test a load-proof cap` ✓ (S4 RED reproduced under load, GREEN at load 115; S2 forced failure produced compose.log; e2e passed; `./gradlew check` BUILD SUCCESSFUL on 2nd run)

## Log

- L1 User: "perfecto, vamos a arreglar eso si" → selected "Marca sin color en FR-9 (✓/✕ o rayado)", "Robustez de CI", "Repetir benchmark de reference-hard"; tag: "Sí, al final".
- L2 Evidence: S4 cause is wall-clock time: idle all 40 cases prove in <450 ms; with 80 busy processes on 10 cores 39 end UNKNOWN at 500 ms. Cap raised to 30 s, assertions unchanged; worst case 5 s at load 115. `SolveProgressAndCancellationTest.progressOfARegenerationEndsAtTheResult` (3 s limit) likely has the same cause; not changed (outside scope).
