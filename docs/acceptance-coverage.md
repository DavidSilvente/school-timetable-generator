# Acceptance criteria coverage (v1)

Checked on 2026-12-30 against `020b4ea`; FR-1 AC2 and FR-4 AC1 updated on
2026-12-30 against `f69434d` plus `fix/engine-polish-wave2`. [PRD §8](prd.md#8-success-criteria-for-v1)
asks that "All acceptance criteria above pass in CI"; this table links each
acceptance criterion (AC) of [PRD §5](prd.md#5-scope-v1) to the tests that
assert it. A test counts only if it asserts the AC's observable outcome; one that
asserts part of it is **partial**. Gaps are listed, not fixed.

Only FR-1 to FR-7 and FR-9 have ACs (11 in all). FR-8 and FR-10 to FR-13 and
NFR-1 to NFR-4 have none; the NFRs are listed below for reference.

## What runs in CI

[`.github/workflows/ci.yml`](../.github/workflows/ci.yml) has two jobs:

- **check**: `./gradlew check`, which runs the engine tests except the
  `benchmark`, `xhstt` and `xhsttRun` tags (`engine/build.gradle.kts`), the app
  tests, `verifyFrameworkFree`, and the frontend Vitest tests and lint
  (`frontendTest`, `frontendLint` in `app/build.gradle.kts`).
- **e2e**: `npm test` in `e2e/`, the Playwright tests in `e2e/tests`.

`benchmark`, `xhsttTest` and `xhsttRun` run outside CI; no AC depends on them.

## Table

Paths are shortened: `E/` = `engine/src/test/java/com/schooltimetable/engine/`,
`A/` = `app/src/test/java/com/schooltimetable/app/`, `F/` = `frontend/src/`.
Engine and app tests are `Class#method`; frontend and e2e tests are their
`describe` › `it` titles.

| AC | Criterion (PRD) | Tests | CI job | Status |
|---|---|---|---|---|
| FR-1 AC1 | "every returned solution passes the independent verifier." | `E/solver/cpsat/CpSatSolverPropertyTest#randomProblemsPassTheVerifierWithTheSameScore`; `A/TimetableApiTest#solvesThenNamesTheClashAMoveCreates` | check | covered |
| FR-1 AC2 | "the run respects a configurable time limit and returns the best solution found." | `E/solver/cpsat/CpSatSolverTest#itEndsWithinItsTimeLimitWithTheBestTimetableItReported`, `#whenCpSatFindsNothingItReturnsTheGreedyTimetable`, `#theGreedyWarmStartGetsAQuarterOfTheTimeLimitAndCpSatWhatRemains`; `E/solver/cpsat/LargeNeighbourhoodSearchTest#thePlainRunKeepsAThirdOfTheLimitAndAtLeast15Seconds`, `#theSearchImprovesOnThePlainRunAndReportsEachImprovementOnce`; `E/solver/greedy/GreedySolverTest#isUnknownWhenTheTimeLimitIsExceeded`; `E/solver/greedy/GreedyRepairTest#givesUpLongBeforeTheLimitWhenNoFeasibleTimetableExists` | check | covered |
| FR-2 AC1 | "the verifier's soft score equals the engine's objective for the same solution." | `E/solver/cpsat/CpSatSolverPropertyTest#randomProblemsPassTheVerifierWithTheSameScore` | check | covered |
| FR-2 AC2 | "property-based tests (fixed-seed `java.util.Random`, no jqwik) check invariants on random small problems." | `E/verifier/VerifierPropertyTest#reportDoesNotDependOnInputOrder`, `#gapCountBySpanAgreesWithIdleFlags`; `E/solver/cpsat/CpSatSolverPropertyTest#randomProblemsPassTheVerifierWithTheSameScore` | check | covered |
| FR-3 AC1 | "each failed check names the entities involved and the reason, in plain Spanish." | `F/conflicts.test.ts` describeFinding › `renders %s in Spanish`; `F/pages/ProblemPage.test.tsx` › `lists the failed checks`; `A/ProblemApiTest#aFailingCheckNamesItsEntitiesAndNumbers`; `E/validation/PreValidatorInfeasibleInstancesTest#pinClash`, `#roomDemandAboveRoomSlots` | check | covered (see gap 1) |
| FR-4 AC1 | "for deliberately infeasible synthetic instances, the reported set is infeasible by itself, and removing any one element makes it feasible (minimality), within a time limit." | `E/solver/cpsat/CpSatDiagnoserTest#pinClashIsTheTwoPinsAndTheTeacherClashes`, `#blockWithoutCommonStartNamesTheBlockAndBothAvailabilities`, `#teacherWithoutDoubleStartIsTheAvailabilityAndTheLessonLoad`, `#roomDemandIsEveryRequirementAndLoadAndTheRoomClashes`, `#theTimeLimitBoundsTheWholeDiagnosis`, `#theConflictIsMinimalOnOtherSeedsToo`; `A/TimetableApiTest#anInfeasibleProblemThatPassesTheChecksFinishesWithAMinimalConflict` | check | covered |
| FR-5 AC1 | "pinned sessions never move." | `E/solver/cpsat/CpSatSolverTest#pinnedSessionsNeverMove`; `A/TimetableApiTest#pinnedSessionsNeverMove` | check | covered |
| FR-5 AC2 | "with an unchanged problem, regeneration changes no session." | `E/solver/cpsat/CpSatSolverTest#withAnUnchangedProblemRegenerationChangesNoSession`; `A/TimetableApiTest#withAnUnchangedProblemRegenerationChangesNoSession` | check | covered |
| FR-6 AC1 | "cancelling returns the best solution found so far." | `E/solver/cpsat/SolveProgressAndCancellationTest#cancellingAtTheFirstProgressReturnsThatTimetable`, `#cancellingFromAnotherThreadWhileCpSatRunsReturnsTheBestSoFar`, `#cancellingARegenerationKeepsPinsAndSkipsTheSecondPhase`; `E/solver/cpsat/LargeNeighbourhoodSearchTest#cancellingInsideAStepReturnsTheBestSoFar`; `A/SolveEventsApiTest#aCancelledSolveStoresItsTimetable` (solver mocked) | check | covered |
| FR-7 AC1 | "invalid files are rejected with line-level errors and nothing is stored." | `A/ProblemApiTest#malformedJsonNamesLineAndColumnAndStoresNothing`; `A/CsvImportApiTest#anInvalidFileIsRejectedWithItsLineAndNothingIsStored`, `#millionsOfRowsAreRejectedAtTheFirstErrorWithoutKeepingThem`; `F/pages/ProblemsPage.test.tsx` › `shows in Spanish why a JSON document is rejected`, `shows the detail of a %i for CSV files and keeps the name` | check | covered |
| FR-9 AC1 | "a manual move that breaks a hard constraint is shown as a conflict and named by the verifier." | `A/TimetableApiTest#solvesThenNamesTheClashAMoveCreates`; `F/pages/TimetablePage.test.tsx` › `moves a card by drag and drop and shows the recomputed conflicts`, `drops on an invalid cell, moving the session and showing the conflict`; `e2e/tests/demo.spec.ts` › `PRD §8 demo: import, generate, score, move, conflict, pin, regenerate, export` | check, e2e | covered |

Summary: 11 ACs, 11 covered, 0 partial, 0 not covered.

### NFRs (no AC in the PRD)

| NFR | Related tests or checks | CI job |
|---|---|---|
| NFR-1 engine free of Spring, JPA, Jackson | `E/ArchitectureTest`; `verifyFrameworkFree` task (`engine/build.gradle.kts`) | check |
| NFR-2 asynchronous solve, progress over SSE | `A/SolveEventsApiTest#streamsProgressThenTheFinalEventToEverySubscriber` | check |
| NFR-3 feasible in 60 s (reference) / 10 s (small) | `E/solver/greedy/GreedySolverTest#solvesAReferenceSizedProblemWellWithinTheLimit` (greedy only); `EngineBenchmarkTest` is tagged `benchmark` | check (greedy only) |
| NFR-4 runs with Docker Compose | the e2e job starts the app with `docker compose` (`e2e/playwright.config.ts`) | e2e |

## Gaps

Not fixed here.

1. **FR-3 AC1.** The Spanish text is produced and asserted only in the frontend;
   the backend tests assert codes, entities and numbers.
2. **NFR-3.** The 60 s and 10 s targets of CP-SAT are not checked in CI: only the
   `benchmark` tag measures them, and CI excludes it.
3. **No AC in the PRD** for FR-8, FR-10 to FR-13 and NFR-1 to NFR-4, so §8 says
   nothing about them; they would need ACs before they can pass in CI.
