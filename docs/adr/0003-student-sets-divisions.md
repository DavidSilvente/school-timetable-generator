# ADR-0003: Student sets as Class groups with Divisions into Subgroups

- Status: Accepted
- Date: 2026-12-29

## Context

Split groups (desdobles) and Electives (optativas) mean that a Class group is
not always taught as a whole. The model must decide, for any two Sessions,
whether they may share students, because that is what the student clash rule
(H2) forbids. A Class group can be split in more than one way at once, for
example by language (French | German) and by lab half (A | B). A student of
French is also in lab half A or B, so a French Session and a lab-A Session
cannot run at the same time, while a French Session and a German Session can.

Options considered:

1. A tree of groups where siblings are disjoint. Wrong for crossed splits:
   French and lab-A would be siblings and treated as disjoint.
2. Explicit atomic cohorts (every combination of splits) given by the user.
   Exact but unnatural to enter: four cohorts for two splits of two parts.
3. Class groups with named Divisions, each Division a partition into
   Subgroups.

## Decision

Option 3. A Student set is a Class group or a Subgroup. Each Subgroup belongs
to exactly one Class group and one Division. Two Student sets overlap if they
are equal, one is the Class group of the other, or they are Subgroups of the
same Class group in different Divisions. Subgroups of different Class groups
never overlap. One level only: Subgroups have no Subgroups.

The verifier applies this pairwise rule. The solver model uses the equivalent
cohort formulation: the cohorts of a Class group are the cartesian product of
its Divisions' parts, a Student set covers a set of cohorts, and two Student
sets overlap exactly when their cohort sets intersect. A property test keeps
both formulations equal.

## Consequences

- Data entry stays natural: "1.º ESO A, Division language: French, German".
- The solver can post one no-overlap constraint per cohort, which is exact.
- The number of cohorts of a Class group is the product of its Divisions'
  sizes; small in practice (2 × 2, 3 × 2).
- Nested splits (a Subgroup split again) are not representable in v1; a
  second Division on the Class group covers the known cases.
