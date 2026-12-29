# CSV import (FR-7)

Branch `feat/csv-import` from `feat/progress-cancellation` (c25eb1c), worktree `.worktrees/csv-import`, run in parallel with `feat/score-breakdown` (FR-11) and `feat/request-limits`. Today `POST /api/problems` takes only JSON (`ProblemController.java:52-56`, strict `JsonBodies`), and the UI accepts only `.json` (`ProblemsPage.tsx:32`).

## Specs

- S1 FR-7 verbatim: "Load a school's data (periods, teachers, groups, subjects, rooms, loads, availability, blocks) from CSV or JSON." AC verbatim: "invalid files are rejected with line-level errors and nothing is stored."
- S2 Shape, user choice verbatim: "Varios CSV a la vez, uno por entidad (Recomendado)" — "Se seleccionan juntos en el mismo input (multipart). Los errores dicen «archivo, línea N». Es lo natural al exportar desde una hoja de cálculo." Preview chosen verbatim:
  ```
  teachers.csv
  id;name;unavailable
  T1;Ana;Lunes 1.ª|Martes 2.ª

  Error: lessons.csv, línea 7: la materia «MAT2» no existe.
  ```
- S3 Format (agent design from S2):
  - One file per entity, recognised by file name (case-insensitive): `days.csv` (`name`), `periods.csv` (`label;breakAfter`), `teachers.csv` (`id;name;unavailable;undesired`), `studentSets.csv` (`id;name;size;parentId;division`), `rooms.csv` (`id;name;capacity;type`), `subjects.csv` (`id;name`), `lessons.csv` (`id;subjectId;teacherIds;studentSetIds;sessionLengths;roomType`), `blocks.csv` (`id;lessonIds`). Columns are the JSON field names of `ProblemDocument`; the order of rows gives the order of days and periods.
  - `;` separator (as the CSV export), UTF-8 with or without BOM, first row is the header, line 1 is the header. Double quotes allow `;` inside a cell. An empty cell is an absent optional field. Lists in one cell are separated by `|`. A slot in `unavailable`/`undesired` is written `{day name} {period label}`, as in the preview (`Lunes 1.ª`).
  - Required files: `days`, `periods`, `teachers`, `studentSets`, `subjects`, `lessons`. Optional: `rooms`, `blocks` (absent = none). Weights and pins are not part of the CSV import (defaults, as an absent field in JSON).
  - The exact format is documented for users (README or a doc linked from it), with a CSV set under `samples/` equivalent to `samples/ies-pequeno.json`.
- S4 API: `POST /api/problems` also accepts `multipart/form-data` with parts `files` (one or more CSV files) and `name` (the Problem name, required, 1–100 chars after trimming). Success as the JSON import (`201`, `Location`, `{"id","name"}`); the stored document is the same `ProblemDocument` a JSON import of the same data stores. The JSON import keeps its behaviour.
- S5 Errors: every rejection is `400` Spanish Problem Details and stores nothing (the problem list is unchanged). The `detail` names the file and line in the S2 form `{archivo}, línea {n}: {mensaje}`, e.g. "lessons.csv, línea 7: la materia «MAT2» no existe.", for every row-level error: wrong column count, a non-integer where a number is required, an unknown day or period in a slot, a duplicated id, and a reference to an id another file does not define (subject, teacher, student set, parent, lesson, room type when checked). File-level errors name the file without a line: unknown file name, missing required file, duplicated file, header with an unknown or missing required column (`{archivo}, línea 1: …`), non-UTF-8 content. Errors the engine raises after the CSV checks (`ProblemDocument.toProblem()`) name the file and line of the row that defines the entity when it can be found; otherwise the engine message as today. The first error found is reported.
- S6 Size: the multipart parts are limited to 5 MB per request; above it `413` Spanish Problem Details "La petición supera el tamaño máximo de 5 MB." (the same message `feat/request-limits` uses for JSON bodies), nothing stored.
- S7 UI (Spanish), `ProblemsPage`: the import input accepts `.json,.csv` and several files. One `.json` file imports as today. One or more `.csv` files show a required "Nombre del problema" field and an "Importar" button that sends them together. Mixing `.json` and `.csv`, or several `.json`, shows `role="alert"` "Elige un archivo JSON o varios archivos CSV." without a request. A `400`/`413` shows its `detail` in `role="alert"`.
- S9 Cross-site guard (parent, L5): a multipart `POST /api/problems` whose `Sec-Fetch-Site` header is present and is neither `same-origin` nor `none` is rejected with `403` Spanish Problem Details «Prohibido», `detail` «No se permite importar desde otro sitio.», nothing stored; without the header (curl) or `same-origin` it is accepted. The JSON import is unchanged (it already needs a CORS preflight).
- S8 Tests:
  - App/web: the `samples/` CSV set imports and stores the same document as `ies-pequeno.json` (compared through `GET /api/problems/{id}`); one test per S5 error kind asserting `400`, the exact `detail` and an unchanged problem list; `name` missing or blank → `400`; over 5 MB → `413` and nothing stored; JSON import unchanged (existing tests pass).
  - Vitest: CSV selection shows the name field and sends a multipart with every file and the name; the mixing alert; a `400` detail shown; one JSON file still imports as before.
  - Docs: README status/usage line for CSV import; GLOSSARY only if it defines import terms.

Non-goals: line numbers for semantic errors of JSON imports (JSON syntax errors already carry line and column), a ZIP upload, CSV for weights or pins, exporting a Problem to CSV, reporting more than the first error.

## Tasks

- T1 S1–S8 backend, frontend, sample set and docs. Route: worker, background, parallel with FR-11 and limits (own worktree). Risk: item 2 (the multipart import opened a cross-site write without preflight, now guarded by S9; upload size and swallow bounds). Commit: `feat(app,frontend): import problems from CSV files`
- T2 Independent verification (item 2), native review of the T1 commit, browser check on Compose. Route: `gentle-ai-verify` + parent. Commit: docs evidence.

## Log

- L1 (user): "lanza en paralelo FR-7, FR-11 y los límites".
- L2 (user answers): CSV "Varios CSV a la vez, uno por entidad (Recomendado)"; FR-11 "Restricción expandible + resaltar sesiones (Recomendado)"; branches "Rama+worktree por feature sobre FR-6 (Recomendado)"; limits "lo que me recomiendes".
- L3 Decisions (agent): file names and columns follow the `ProblemDocument` JSON names; English file names as in the chosen preview; 5 MB shared with `feat/request-limits`; workers do not commit, the parent commits; Engram mirror unavailable in this session (no memory tools).
- L4 Worker decisions (T1), accepted: the CSV set cannot carry the sample's non-default weights (S3), so the equivalence test compares with `ies-pequeno.json` without `weights`; `breakAfter` accepts only `true`/`false` (any case), not `VERDADERO`/`FALSO`; repeated day names or period labels are rejected (slots would be ambiguous); empty rows are skipped, cells are not trimmed; file-level errors read `{archivo}: {mensaje}`; 413 title «Petición demasiado grande»; the room type is not checked (the engine does not either); an unreadable multipart is `400` (it was `500`); empty rows are not kept (a 4.9 MB file of blank lines ran out of memory). RED app 37/136, Vitest 6/111; GREEN `./gradlew check`.
- L5 Parent review: the multipart import needs no CORS preflight, so any site could create problems in a local instance → S9; `server.tomcat.max-swallow-size=-1` was unbounded → 64MB (the drain bound of `feat/request-limits`); the 415 detail mentions `multipart/form-data` where it is accepted; label «Importar problema (.json o .csv)»; `samples/ies-pequeno-csv` declared as a test input. RED app 3/142 (403 cross-site, 403 same-site, 415), Vitest 7/111 (label); GREEN `./gradlew check` (Java 368, Vitest 111), lint, build. Residual: browsers send `Sec-Fetch-Site` only to secure contexts (HTTPS or localhost) and old browsers not at all; the app is published on localhost only.
