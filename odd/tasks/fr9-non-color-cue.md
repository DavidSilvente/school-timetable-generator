# FR-9 drop targets without relying on color

Branch `feat/fr9-non-color-cue` from `origin/main` (a6bb75a).

## Specs

- S1 Finding reported to the user (manual browser check of FR-9): "las casillas válidas y las no válidas se distinguen solo por el color, verde y rojo muy suaves. Es justo la combinación que confunde a quien no distingue rojo y verde (WCAG 1.4.1). El lector de pantalla sí anuncia «casilla no válida», pero quien ve la pantalla no tiene otra pista. Sería un cambio chico de CSS: un ✓/✕ o un rayado en las rojas."
- S2 User choice verbatim: "Marca sin color en FR-9 (✓/✕ o rayado)".
- S3 Chosen cue: invalid cells (`.cell.invalid`) get a diagonal hatch over their red background, visible around the session cards that cover part of the cell; valid cells (`.cell.valid`) keep their green and show a small "✓" mark in a corner not covered by cards. Both decorative (CSS only, `aria-hidden` / pseudo-elements, no change to the screen-reader announcements). The existing keyboard cursor outline (`.cell.cursor`) stays distinguishable from both. Applies both while dragging with the mouse and during keyboard moves.
- S4 Tests: a Vitest case asserting the marks are present per state if they are DOM-observable (e.g. class or pseudo-element hook); otherwise state why CSS-only and verify in a real browser with Playwright via a screenshot. `./gradlew check` green.

## Tasks

- T1 S1–S4. Route: worker (context backstop). Commit: `fix(frontend): mark drop targets without relying on color` ✓ (CSS only, not observable in jsdom; checked in Chromium incl. grayscale; Vitest 136/136; `./gradlew check` BUILD SUCCESSFUL on 3rd run, 2 earlier runs failed load-sensitive engine tests)

## Log

- L1 User: "perfecto, vamos a arreglar eso si" → selected "Marca sin color en FR-9 (✓/✕ o rayado)", "Robustez de CI", "Repetir benchmark de reference-hard"; tag: "Sí, al final".
- L2 Evidence: invalid cells hatched, valid cells ✓ (decorative, empty alt text). Under the cursor on an occupied invalid cell the hatch makes the dimmed lifted text harder to read. Under load ~32, `CpSatSolverPropertyTest` and `SolveProgressAndCancellationTest.progressOfARegenerationEndsAtTheResult` failed; passed when load dropped.
