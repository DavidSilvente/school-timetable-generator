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
- S8 Tests:
  - App/web: the `samples/` CSV set imports and stores the same document as `ies-pequeno.json` (compared through `GET /api/problems/{id}`); one test per S5 error kind asserting `400`, the exact `detail` and an unchanged problem list; `name` missing or blank → `400`; over 5 MB → `413` and nothing stored; JSON import unchanged (existing tests pass).
  - Vitest: CSV selection shows the name field and sends a multipart with every file and the name; the mixing alert; a `400` detail shown; one JSON file still imports as before.
  - Docs: README status/usage line for CSV import; GLOSSARY only if it defines import terms.

Non-goals: line numbers for semantic errors of JSON imports (JSON syntax errors already carry line and column), a ZIP upload, CSV for weights or pins, exporting a Problem to CSV, reporting more than the first error.

## Tasks

- T1 S1–S8 backend, frontend, sample set and docs. Route: worker, background, parallel with FR-11 and limits (own worktree). Risk: none expected (new input path, validated before storing; the JSON import unchanged). Commit: `feat(app,frontend): import problems from CSV files`
- T2 Verification: functional check through the public API and the browser on Compose. Route: parent. Commit: docs evidence.

## Log

- L1 (user): "lanza en paralelo FR-7, FR-11 y los límites".
- L2 (user answers): CSV "Varios CSV a la vez, uno por entidad (Recomendado)"; FR-11 "Restricción expandible + resaltar sesiones (Recomendado)"; branches "Rama+worktree por feature sobre FR-6 (Recomendado)"; limits "lo que me recomiendes".
- L3 Decisions (agent): file names and columns follow the `ProblemDocument` JSON names; English file names as in the chosen preview; 5 MB shared with `feat/request-limits`; workers do not commit, the parent commits; Engram mirror unavailable in this session (no memory tools).
