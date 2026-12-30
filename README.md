# School Timetable Generator

Academic planning platform that generates, optimizes, edits and explains school
timetables with a constraint solver (Google OR-Tools CP-SAT).

Status: **walking skeleton**. Engine plus a web app: import a problem, generate a timetable, view and move sessions, see conflicts, see where a session can be moved (FR-9), save named versions and export a timetable to CSV. Solving reports the best penalty found so far over SSE and can be cancelled, keeping that timetable (FR-6, API). A problem can be imported from JSON or from CSV files (FR-7). The score panel breaks the penalty down by constraint, entity and day, and highlights the sessions that cause each one (FR-11).

Limits: a request body to `/api` over 5 MB is rejected with `413`; at most 10 solves wait behind the running one, one more gets `429`; an ended solve is forgotten after 1 hour (its events and cancellation then answer `404`; stored timetables are kept).

## Run

With Docker Compose (PostgreSQL and the app, on <http://localhost:8080>, reachable from this machine only):

```sh
docker compose up --build -d
docker compose down      # add -v to delete the data too
```

## Demo

1. Open <http://localhost:8080> and import [`samples/ies-pequeno.json`](samples/ies-pequeno.json), a synthetic school with 6 class groups and 10 teachers. The same school can be imported from the CSV files in [`samples/ies-pequeno-csv/`](samples/ies-pequeno-csv/) ([format](docs/csv-import.md)).
2. Open the problem and press "Generar horario" (time limit 10 s by default).
3. Browse the grid by Grupo, Profesor or Aula.
4. Drag a Session to another cell: while dragging, the cells where it breaks no hard constraint are green and the rest red (a red cell still accepts the drop and shows the conflict), and the conflicts and score panels are recomputed. With the keyboard, Tab to a Session, pick it up with Enter or Space, move it with the arrows, drop it with Enter or cancel with Escape.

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

## Roadmap

1. Research — done
2. PRD — in progress
3. Domain model + CP-SAT formalization, with the independent verifier as executable specification — done
4. Engine spike against the acceptance criteria in ADR-0001 — done ([report](docs/spike-report.md))
5. Walking skeleton: import → generate → view grid → move → verify — done
6. MVP iterations

ADRs are written when each decision is made, not as a separate phase.
