# ADR-0002: Scheduling engine independent of the application

- Status: Accepted
- Date: 2026-12-29

## Context

The product principles require the engine to be independent of the UI, the
database and the framework that exposes it. The engine also needs to be tested
and benchmarked in isolation.

## Decision

The engine lives in its own build module with no dependency on Spring, JPA or
Jackson. It defines its own contracts: problem input, solution output, progress
events, conflict explanation, and an independent verifier.

OR-Tools stays behind an internal solver interface inside the engine, so the
domain model and the verifier never reference solver types.

## Consequences

- The backend maps persistence entities and API DTOs to engine contracts.
- The verifier (pure Java) is the executable specification of the hard and soft
  constraints and certifies every solution, whatever produced it.
- The engine can run in-process first and be extracted to a worker later
  without changing its contracts.
