# Save versions, export to CSV, undo and redo moves

Branch `feat/versions-export-undo` from `main` (f3e44ef). MVP iteration for PRD FR-12 (persist and export) and FR-13 (undo/redo). Timetables are already stored per solve and regeneration; a manual move overwrites the Assignments of its Timetable in place (`TimetableStore.replaceAssignments`).

## Specs

- S1 FR-12 verbatim: "Save timetable versions; export a timetable to CSV."
- S2 FR-13 verbatim: "Undo/redo of manual edits in the editor."
- S3 Versions, user choice verbatim: "Instantánea con nombre, solo lectura (Recomendado)" — "«Guardar versión» copia el horario actual a una versión inmutable con nombre; se lista en el problema, se abre, se exporta y se puede regenerar desde ella; mover en ella da 409." API:
  - Migration `V3`: nullable `timetable.name text`. A Timetable with a name is a saved Version; without one it is a working Timetable as today.
  - `POST /api/timetables/{id}/versions` with `{"name": "..."}` → `201` with the new Version's `TimetableView`. The Version copies the source's `solverStatus`, Assignments and `basedOn` (so its report, CHANGES included, equals the source's at that moment) and gets a new id and `createdAt`. The name is trimmed; `400` Spanish Problem Details when it is missing or blank ("Falta el campo obligatorio name.") or longer than 100 characters ("El nombre no puede tener más de 100 caracteres."); `404` for an unknown source. Saving a Version of a Version is allowed; duplicate names are allowed.
  - `TimetableView` and `TimetableSummary` (`GET /api/problems/{id}/timetables`) gain `"name": "...|null"`.
  - `PUT /api/timetables/{id}/assignments/{lessonId}/{index}` on a Version → `409` Problem Details (title "Conflicto", detail "Las versiones guardadas no se pueden modificar.") and its Assignments stay unchanged. `POST /api/timetables/{id}/regenerations` on a Version works as on any Timetable and creates a working Timetable `basedOn` the Version.
- S4 CSV, user choice verbatim: "Una fila por sesión (Recomendado)" — "Día; Franja; Asignatura; Grupos; Profesores; Aula — con nombres, separador ';' y UTF-8 con BOM para que Excel en español lo abra bien." Preview chosen verbatim:
  ```
  Día;Franja;Asignatura;Grupos;Profesores;Aula
  Lunes;1ª;Matemáticas;1º ESO A;Ana García;Aula 1
  Lunes;2ª;Lengua;1º ESO A;Luis Pérez;Aula 1
  ```
  API: `GET /api/timetables/{id}/export.csv` → `200`, `Content-Type: text/csv;charset=UTF-8`, `Content-Disposition: attachment; filename="horario.csv"`, body = UTF-8 BOM + header line + one line per Assignment, lines ending in CRLF; `404` for an unknown Timetable. Works for working Timetables and Versions. Columns: Day name (`grid.days`), Period label of the start (a Session longer than one Period: start and last label joined by " – ", e.g. "1ª – 2ª"), Subject name, the Lesson's Student set names and Teacher names in Lesson order joined by ", ", Room name (empty when none). Rows sorted by day, period, Subject name, lessonId, index. A field containing `;`, `"`, CR or LF is quoted with `"` and its quotes doubled.
- S5 Undo/redo, user choice verbatim: "Solo movimientos, historial en la página (Recomendado)" — "Botones Deshacer/Rehacer y Ctrl+Z / Ctrl+Mayús+Z; deshacer reenvía la posición anterior (día, franja, aula). Se pierde al recargar o cambiar de horario." Frontend: on a working Timetable page, buttons "Deshacer" and "Rehacer" (disabled when there is nothing to undo/redo) and Ctrl+Z / Cmd+Z (undo), Ctrl+Shift+Z / Cmd+Shift+Z (redo), ignored while focus is in a text field. Each successful move pushes (session, from {day, period, roomId}, to {day, period, roomId}); undo sends the `PUT` with `from`, redo with `to`; a new move clears the redo stack; pin/unpin do not enter the history. A failed undo/redo shows the error (`role="alert"`) and leaves both stacks as they were. The history is cleared when the page changes Timetable.
- S6 Versions and export in the UI (Spanish):
  - Working Timetable page: a "Guardar versión" form (text field labelled "Nombre de la versión", button "Guardar versión"); on success "Versión «X» guardada." with a link "Ver versión" to `#/timetables/{versionId}`; a `400` shows its detail.
  - Every Timetable page: a link "Exportar CSV" to `/api/timetables/{id}/export.csv` with `download`.
  - Version page: heading "Versión «X»" and "Solo lectura."; the grid neither drags nor toggles pins, no undo/redo and no "Guardar versión"; "Regenerar" stays.
  - Problem page timetable list: a Version shows its name.
- S7 Tests: API — create a Version (copy equals source, name trimmed, `400` cases, `404`), list and get carry `name`, `409` on moving a Version with Assignments unchanged, regeneration from a Version, CSV bytes for a small Problem (BOM, header, a double Session, a Session without Room, a quoted field, CRLF, order), `404` on export. Vitest — save form (success link and `400`), export link, version page read-only, undo/redo (buttons, shortcuts, redo cleared by a new move, failure keeps stacks, pins not recorded). Docs: GLOSSARY "Version", README status.

Non-goals: optimistic locking on concurrent edits and binding regenerations to a document revision (left from `pin-and-regenerate` L7), deleting or renaming Versions, server-side history, undo of pins.

## Tasks

- T1 S1, S3, S4, S7 backend (persistence, web, app tests, GLOSSARY, README). Route: worker (parallel with T2). Risk: item 1 (Flyway migration on the stored `timetable` table). Commit: pending.
- T2 S2, S5, S6, S7 frontend against S3/S4. Route: worker (parallel with T1). Commit: pending.
- T3 Independent verification of T1 (item 1), browser check of S4–S6 on Compose. Route: `gentle-ai-verify` + parent. Commit: docs evidence.

## Log

- L1 (user): "vamos con fr-12 y fr-13".
- L2 (user answers): versions "Instantánea con nombre, solo lectura (Recomendado)"; CSV "Una fila por sesión (Recomendado)"; undo "Solo movimientos, historial en la página (Recomendado)".
- L3 Decisions (agent): a Version is a row of `timetable` with a name, copying `basedOn` so its report matches the source; the report of any Timetable is still computed against the current Problem (Pins may change it), only Assignments are frozen; the CSV is built server-side so the UI only links to it; Engram mirror unavailable in this session (no memory tools).
