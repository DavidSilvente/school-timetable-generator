# Guided editing (FR-9)

Branch `feat/guided-editing` from `origin/main` (e883f62), worktree `.worktrees/guided-editing`. Completes PRD FR-9: valid/invalid drop targets while dragging, plus keyboard moves.

## Specs

- S1 User request verbatim: "FR-9 Edición guiada: al arrastrar, la grilla marca dónde se puede soltar una sesión (verde) y dónde no (rojo), con un endpoint que devuelva las casillas posibles de una sesión. De paso, mover sesiones con el teclado, porque hoy el arrastre no es accesible."
- S2 PRD FR-9 verbatim: "Drag a session to another period/room; the grid shows valid and invalid targets while dragging and flags conflicts after dropping." AC verbatim: "a manual move that breaks a hard constraint is shown as a conflict and named by the verifier."
- S3 Dropping on red, user choice verbatim: "Se permite y se marca el conflicto (Recomendado)" — "Lo pide la AC de FR-9 y la demo §8 («mover → ver el conflicto»). El rojo es un aviso, no un bloqueo."
- S4 Rooms, user choice verbatim: "Hora+sala: conserva o propone sala (Recomendado)" — "Verde si existe al menos una sala válida; al soltar se conserva la actual si sirve, si no la primera libre compatible."
- S5 Keyboard default announced to the user (not contradicted): "pasás por las sesiones con Tab. Enter o Espacio la levanta, las flechas la mueven entre casillas con el mismo verde/rojo, Enter la suelta y Escape cancela."
- S6 Endpoint: returns, for one session of a timetable, every possible start of the grid with whether it is valid and, when valid, the room(s) chosen per S4. "Valid" = moving only that session there creates no hard violation according to the existing verifier (same hard constraints as `docs/formalization.md`), with the rest of the timetable unchanged. Pinned sessions: follow existing pin semantics in the API (if moving a pinned session is rejected today, the endpoint says so consistently). Spanish Problem Details for errors, like the existing endpoints. The engine computes validity (framework-free, ADR-0002); the web layer only exposes it.
- S7 Tests: engine (valid/invalid per hard constraint kind, room choice per S4, 2-period sessions at end of day/day boundary, blocks if sessions in a simultaneous block are moved together today); API (shape, 404s); Vitest (green/red classes while dragging, dropping on red performs the move and shows the conflict, keyboard pick/move/drop/cancel, accessible announcements via `aria-live`). README status for FR-9; GLOSSARY if a new term appears.

Non-goals: undo changes beyond existing FR-13 behaviour, multi-session drag.

## Tasks

- T1 S1–S7 engine + web + frontend. Route: worker, background. Commit: `feat: highlight drop targets and move sessions with the keyboard` ✓ (RED engine 11/13, API 3/52, Vitest 10/59; GREEN `./gradlew check` BUILD SUCCESSFUL)

## Log

- L1 User request verbatim: "Lanza en paralelo, cada uno en su propio worktree, rama y PR, desde main actualizado: 1. FR-9 Edición guiada: al arrastrar, la grilla marca dónde se puede soltar una sesión (verde) y dónde no (rojo), con un endpoint que devuelva las casillas posibles de una sesión. De paso, mover sesiones con el teclado, porque hoy el arrastre no es accesible. [...] Si hay decisiones de producto abiertas, pregúntamelas todas juntas antes de lanzar. Avísame de cada frente en cuanto esté listo para PR, sin esperar a los demás."
- L2 Decisions: S3, S4; PRs: "Cada PR; abro yo los PR al terminar".
- L3 Worker evidence: validity = no Verifier violation involving the moved Session; pinned Sessions only valid at their pin and not draggable in the UI; a Session of a simultaneous block normally only valid in place (blocks are not moved together today). Not exercised in a real browser.
