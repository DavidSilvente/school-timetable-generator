# School Timetable Generator

Academic timetabling platform: a framework-free Java engine (OR-Tools CP-SAT) plus a web app. See `README.md`.

## Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. The mathematical model is `docs/formalization.md`; code and verifier must match it.

## Build

`./gradlew check` runs formatting, Error Prone, the framework-free check and all tests.

## Commit conventions

- Do not add `Co-Authored-By` trailers (or any other AI/agent attribution) to commit messages or PR descriptions. The human author is the sole author of record.
