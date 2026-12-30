# Spanish import validation messages

Branch `feat/import-messages-es` from `origin/main` (e883f62), worktree `.worktrees/import-messages-es`.

## Specs

- S1 User request verbatim: "Mensajes de import en español: que el motor devuelva los errores de validación del documento como datos estructurados y la web los muestre en español, como ya hace el import CSV. Hoy salen en inglés («Lesson L1: unknown subject X»)."
- S2 Default announced to the user (not contradicted): "el motor devuelve `code` + parámetros y mantiene el `message` en inglés para los logs. La web arma el texto en español, como en el import CSV."
- S3 Engine: the structural validation in `engine/src/main/java/com/schooltimetable/engine/model/Problem.java` (every `require(...)`: student sets, lessons, blocks, pins, duplicate ids from `index(...)`, and any other document validation thrown on import) carries a stable code and its parameters (entity kind, entity id, offending reference...) in a structured exception, framework-free (ADR-0002). The English `message` stays as today. Every existing message gets a code; no message is lost.
- S4 Web/app: the import endpoint(s) of the JSON document return these errors as structured data in the Problem Details response, the same way (or reusing the same shape) the CSV import already returns its errors; find it and follow it. If the CSV import builds Spanish text server-side, build it the same way; if the frontend does, do it there. The user sees Spanish, e.g. for `Lesson L1: unknown subject X` something like «Lección L1: la materia X no existe.» using GLOSSARY Spanish terms consistently with the CSV import messages.
- S5 Tests: one engine test per code (code + parameters), API test of the structured response for at least one error of each entity kind, Vitest/UI test that the Spanish text is shown (where the rendering lives). Existing tests asserting English messages keep passing or are updated only where the requested change alters them.

Non-goals: translating PreValidator findings or solver messages unless they are already part of document import validation; i18n framework.

## Tasks

- T1 S1–S5. Route: worker, background. Commit: `feat: structured Spanish import validation errors` ✓ (RED API 18/92, engine compile; GREEN `./gradlew check` BUILD SUCCESSFUL on 2nd run, 1st failed a timing-sensitive CP-SAT property test under concurrent load)

## Log

- L1 User request verbatim: "Lanza en paralelo, cada uno en su propio worktree, rama y PR, desde main actualizado: [...] 2. Mensajes de import en español: que el motor devuelva los errores de validación del documento como datos estructurados y la web los muestre en español, como ya hace el import CSV. Hoy salen en inglés («Lesson L1: unknown subject X»). [...] Avísame de cada frente en cuanto esté listo para PR, sin esperar a los demás."
- L2 PRs: "Cada PR; abro yo los PR al terminar".
- L3 Worker evidence: 33 codes; Spanish text built server-side in `InvalidProblemText` (as the CSV import does); `detail` becomes Spanish, `code` + `params` added, all Problem Details fields kept. "Carga" (GLOSSARY term for Lesson) used instead of the example's "Lección".
