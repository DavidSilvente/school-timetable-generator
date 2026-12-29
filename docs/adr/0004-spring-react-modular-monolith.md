# ADR-0004: Spring Boot modular monolith with a React SPA

- Status: Accepted
- Date: 2026-12-29

## Context

Roadmap step 5 is the walking skeleton: import → generate → view grid → move
→ verify, end to end. The engine is framework-free (ADR-0002). The app needs
persistence for problems and timetables (FR-12), asynchronous solving with
progress over SSE (NFR-2), a grid with drag and drop (FR-9), and a local run
with Docker Compose on glibc images (NFR-4). The owner's sibling project
`athlete-engine` is the precedent for module layout and build conventions.

## Decision

- **Modules** (Gradle, one deployable jar): `engine` (unchanged, no Spring),
  `persistence` (Spring Data JPA, Flyway, PostgreSQL), `web` (REST JSON API
  under `/api`, SSE), `app` (Spring Boot application and wiring). Dependency
  direction: `app → web, persistence → engine`; `web` and `persistence` do
  not depend on each other. Spring modules apply a `spring-conventions`
  plugin that imports the Spring Boot BOM.
- **Backend:** Spring Boot 4.2, Spring MVC, Jackson for the API, Problem
  Details (RFC 9457) for errors, `SseEmitter` for solve events.
- **Persistence:** JPA (the owner's choice; `athlete-engine` uses JDBC).
  A Problem is stored as one JSON document (`jsonb`) in the import format,
  and a Timetable as its Assignments (`jsonb`); the engine model is rebuilt
  from them. Normalized tables wait for a feature that queries inside them.
  Schema by Flyway; tests use Testcontainers PostgreSQL.
- **Frontend:** React + TypeScript + Vite SPA in `frontend/`, built by Gradle
  and served by Spring Boot from the same origin. UI copy in Spanish (PRD A9).
- **Run:** Docker Compose with PostgreSQL and the app image
  (`eclipse-temurin` JDK/JRE, glibc, ADR-0001).

## Consequences

- One process and one origin: no CORS, one image.
- Solve state (running solves and their SSE emitters) lives in memory: a
  single app instance. Extracting a worker later keeps the engine contracts
  (ADR-0002).
- The JSON document is the import format and the stored format at once; a
  format change needs a Flyway data migration.
- The build needs Node for the SPA; the Gradle build downloads a pinned Node,
  so the Docker build stage needs nothing else.
- No authentication (PRD §6 non-goal).
