# School Timetable Generator

Academic planning platform that generates, optimizes, edits and explains school
timetables with a constraint solver (Google OR-Tools CP-SAT).

Status: **product definition**. No code yet.

## Documents

- [Research (technical, domain and market, in Spanish)](docs/research.md)
- [Product Requirements (PRD)](docs/prd.md)
- [Glossary (domain language)](GLOSSARY.md)
- [Formalization (mathematical model)](docs/formalization.md)
- [Architecture Decision Records](docs/adr/)

## Roadmap

1. Research — done
2. PRD — in progress
3. Domain model + CP-SAT formalization, with the independent verifier as executable specification
4. Engine spike against the acceptance criteria in ADR-0001
5. Walking skeleton: import → generate → view grid → move → verify
6. MVP iterations

ADRs are written when each decision is made, not as a separate phase.
