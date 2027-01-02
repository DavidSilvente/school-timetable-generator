# School Timetable Generator

Academic planning platform that generates, optimizes, edits and explains school
timetables with a constraint solver (Google OR-Tools CP-SAT).

Status: **v1 features complete** (PRD FR-1 to FR-13). Engine plus a web app:

- Import a problem from JSON or CSV files; invalid documents are rejected with Spanish messages naming the entity (FR-7).
- Pre-validate it and, when it has no timetable, explain why (FR-3, FR-4).
- Generate a timetable; solving reports the best penalty found so far over SSE and can be stopped, keeping that timetable (FR-1, FR-6).
- View it by group, teacher or room (FR-8); move sessions by dragging or with the keyboard, with valid cells shown in green and invalid ones in red, and see the resulting conflicts (FR-9); undo and redo moves (FR-13).
- Inspect the score broken down by constraint, entity and day, with the sessions behind each penalty (FR-11).
- Pin sessions and regenerate with minimal changes (FR-5, FR-10).
- Save named versions and export a timetable to CSV (FR-12).

Every solution is checked by an independent verifier (FR-2). The benchmark report is [`docs/spike-report.md`](docs/spike-report.md), and the PRD demo runs end to end in CI ([End-to-end test](#end-to-end-test)).

Limits: a request body to `/api` over 5 MB is rejected with `413`; at most 10 solves wait behind the running one, one more gets `429`; an ended solve is forgotten after 1 hour (its events and cancellation then answer `404`; stored timetables are kept).

## Run

With Docker Compose (PostgreSQL and the app, on <http://localhost:8080>, reachable from this machine only):

```sh
docker compose up --build -d
docker compose down      # add -v to delete the data too
```

## Demo

1. Open <http://localhost:8080> and import [`samples/ies-pequeno.json`](samples/ies-pequeno.json), a synthetic school with 6 class groups and 10 teachers. The same school can be imported from the CSV files in [`samples/ies-pequeno-csv/`](samples/ies-pequeno-csv/) ([format](docs/csv-import.md)).
2. Open the problem and press "Generar horario" (time limit 120 s by default; "Detener" stops earlier and keeps the best timetable found).
3. Browse the grid by Grupo, Profesor or Aula.
4. Drag a Session to another cell: while dragging, the cells where it breaks no hard constraint are green and the rest red (a red cell still accepts the drop and shows the conflict), and the conflicts and score panels are recomputed. With the keyboard, Tab to a Session, pick it up with Enter or Space, move it with the arrows, drop it with Enter or cancel with Escape.
5. Check the "Puntuación" panel: the penalty per constraint, and the sessions that cause each one.
6. Pin a Session with "Fijar" and press "Regenerar": pinned Sessions stay where they are and the rest changes as little as possible.
7. Undo or redo moves with "Deshacer" and "Rehacer", save the timetable with "Guardar versión" and download it with "Exportar CSV".

## Development

Needs JDK 25, Docker (the tests use Testcontainers) and, for the Vite dev server, Node 24.15 or later. The Gradle build downloads its own Node.

```sh
./gradlew check          # formatting, Error Prone, framework-free check, Java and frontend tests and lint
```

CI (`.github/workflows/ci.yml`) runs the same `./gradlew check` on every pull request and on pushes to `main`, and the end-to-end test in a second job.

### End-to-end test

[`e2e/`](e2e/) walks the demo in Chromium with Playwright: import, generate, score, move, conflict, pin, regenerate and CSV export. It needs Docker (Compose 2.24 or later) and Node 24.15 or later:

```sh
cd e2e
npm ci
npx playwright install chromium
npm test
```

Playwright builds and starts the app from `docker-compose.yml` on <http://localhost:18080>, with its own Compose project and a database that starts empty, so the data of a normal run is left alone. The first run builds the image and takes several minutes. On failure, open the report with `npx playwright show-report`; CI attaches it to the run, with the app and database logs in `test-results/compose.log`.

A local run leaves the containers stopped. To read their logs, or to remove them, from `e2e/`:

```sh
docker compose -p timetable-e2e -f ../docker-compose.yml -f compose.e2e.yaml logs
docker compose -p timetable-e2e -f ../docker-compose.yml -f compose.e2e.yaml down -v
```

To run without rebuilding the image:

```sh
docker run --rm -d --name timetable-db -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=timetable -e POSTGRES_USER=timetable -e POSTGRES_PASSWORD=timetable postgres:18

SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/timetable \
SPRING_DATASOURCE_USERNAME=timetable SPRING_DATASOURCE_PASSWORD=timetable \
./gradlew :app:bootRun

# in another terminal; the dev server proxies /api to port 8080
cd frontend && npm ci && npm run dev
```

The sample is generated from the engine's synthetic instances (small size, seed 1):

```sh
WRITE_SAMPLE=true ./gradlew :engine:test --tests '*SampleExportTest' --rerun
```

## Modules

| Path | Content |
| --- | --- |
| `engine` | Domain model, verifier and solvers; plain Java, no framework |
| `persistence` | JPA entities, repositories and Flyway schema (PostgreSQL) |
| `web` | REST API under `/api` and solve events over SSE |
| `app` | Spring Boot application and wiring; its jar serves the SPA |
| `frontend` | React + TypeScript + Vite SPA |

## Documents

- [Research (technical, domain and market, in Spanish)](docs/research.md)
- [Product Requirements (PRD)](docs/prd.md)
- [CSV import format](docs/csv-import.md)
- [Glossary (domain language)](GLOSSARY.md)
- [Formalization (mathematical model)](docs/formalization.md)
- [Architecture Decision Records](docs/adr/)
- [Engine spike report](docs/spike-report.md)
- [XHSTT SpainSchool import and results](docs/xhstt.md)

## Roadmap

1. Research — done
2. PRD — in progress
3. Domain model + CP-SAT formalization, with the independent verifier as executable specification — done
4. Engine spike against the acceptance criteria in ADR-0001 — done ([report](docs/spike-report.md))
5. Walking skeleton: import → generate → view grid → move → verify — done
6. MVP iterations

ADRs are written when each decision is made, not as a separate phase.
