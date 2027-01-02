# Formalization

The mathematical model of the timetabling problem of PRD §4, written in the
terms of [GLOSSARY.md](../GLOSSARY.md). It has two readers:

- the **solver model** (CP-SAT, ADR-0001), which turns every hard constraint
  into a constraint and every soft constraint into an objective term;
- the **Verifier** (PRD FR-2), which evaluates a given Timetable against the
  same definitions by counting instead of forbidding.

Both must agree: for any complete Timetable that satisfies H10, the Verifier
reports no hard violation exactly when the Timetable is a solution of the
model, and its Soft score equals the objective value.

## 1. Sets and parameters

| Symbol | Meaning |
|---|---|
| $D$ | Days, in order |
| $P = \{1,\dots,n\}$ | Periods, in order; the same for every Day |
| $B \subseteq P$ | Periods followed by a Break |
| $Q = D \times P$ | Slots |
| $T$ | Teachers; $U_t \subseteq Q$ unavailable Slots of $t$ |
| $G$ | Class groups; $\mathit{size}_a$ size of Student set $a$ |
| $\mathcal{N}_e$, $e \in T \cup G$ | Undesired sets $(N, v)$ of $e$: Slots $N \subseteq Q$ and weight $v \in \mathbb{N}$ (S3) |
| $\mathcal{M}_t$, $t \in T$ | Teacher limits $(k, m, v)$ of $t$: kind $k$ (busy Days, or busy Periods per Day), maximum $m \in \mathbb{N}$ and either a weight $v > 0$ (soft) or none (hard) |
| $\Delta_g$ | Divisions of Class group $g$; each $\delta \in \Delta_g$ is a set of Subgroups |
| $R$ | Rooms; $\mathit{cap}_r$ capacity, $\mathit{type}_r$ Room type |
| $L$ | Lessons |
| $S$ | Sessions; $l(s)$ its Lesson, $\ell_s \in \{1,2\}$ its Session length |
| $T_s \subseteq T$ | Teachers of Session $s$ (those of $l(s)$) |
| $A_s$ | Student sets of Session $s$ (those of $l(s)$), pairwise non-overlapping |
| $n_s = \sum_{a \in A_s} \mathit{size}_a$ | Students in Session $s$ |
| $\sigma_{s,1..k_s}$ | Room types required by the Lesson of $s$, in order, $k_s \ge 0$; each entry is a role of $s$ and a type may repeat |
| $I = \{(s,i) : s \in S,\ 1 \le i \le k_s\}$ | Roles |
| $\mathcal{B}$ | Simultaneous blocks; each a set of Lessons |
| $\mathcal{P} = \mathcal{P}^H \cup \mathcal{P}^S$ | Spread rules, hard and soft; rule $\rho$ names a group of Lessons $L_\rho$ and limits $(E, \mathit{min}, \mathit{max}) \in M_\rho$ over Day sets $E \subseteq D$ (H13, S2) |
| $v_\rho \in \mathbb{N}^+$ | Weight of a soft spread rule $\rho \in \mathcal{P}^S$ |
| $\pi_s = (\tau^\pi_s, \rho^\pi_{s,i})$ | Pin of $s$: starting Slot, and a Room for any of its roles |
| $\alpha_s = (\tau^\alpha_s, r^\alpha_{s,i})$ | Assignment of $s$ in the Reference timetable, if any: starting Slot and a Room per role |
| $w_1,\dots,w_4 \in \mathbb{N}$ | Soft weights of S1–S4; $w_3$ weighs the plain undesired Slots of the Teachers |

### Cohorts (ADR-0003)

The cohorts of a Class group $g$ are $K_g = \prod_{\delta \in \Delta_g} \delta$
(a single cohort when $g$ has no Division). A Student set covers:

- $\mathit{cov}(g) = K_g$ for a Class group;
- $\mathit{cov}(a) = \{k \in K_g : k_\delta = a\}$ for a Subgroup $a$ of
  Division $\delta$ of $g$.

Session $s$ covers $K_s = \bigcup_{a \in A_s} \mathit{cov}(a)$. Two Student
sets overlap exactly when their cohort sets intersect, which is the pairwise
rule of the glossary (property test, S7 of the feature).

### Starts and occupancy

The feasible starts of $s$ are the Slots where it fits inside one Day without
crossing a Break:

$$F_s = \{(d,p) \in Q : p + \ell_s - 1 \le n \ \wedge\ (\ell_s = 2 \Rightarrow p \notin B)\}$$

A Session starting at $(d,p)$ occupies
$\mathit{occ}_s(d,p) = \{(d,p), \dots, (d, p + \ell_s - 1)\}$.

## 2. Decision variables

- $x_{s,d,p} \in \{0,1\}$ for $(d,p) \in F_s$: Session $s$ starts at $(d,p)$.
- $z_{s,i,r} \in \{0,1\}$ for $(s,i) \in I$, $r \in R$: role $i$ of Session $s$
  takes Room $r$.

Derived occupancy (a linear expression, not a variable):

$$y_{s,d,q} = \sum_{(d,p) \in F_s,\ p \le q \le p + \ell_s - 1} x_{s,d,p}$$

## 3. Hard constraints

| ID | Constraint |
|---|---|
| H1 | $\sum_{s : t \in T_s} y_{s,d,q} \le 1 \quad \forall t \in T, (d,q) \in Q$ |
| H2 | $\sum_{s : k \in K_s} y_{s,d,q} \le 1 \quad \forall g \in G, k \in K_g, (d,q) \in Q$ |
| H3 | $\sum_{(s,i) \in I} v_{s,i,r,d,q} \le 1$ with $v_{s,i,r,d,q} \ge y_{s,d,q} + z_{s,i,r} - 1$, $\ \forall r, (d,q)$ |
| H4 | $\sum_{(d,p) \in F_s} x_{s,d,p} = 1 \ \forall s \in S$; $\ \sum_{r} z_{s,i,r} = 1 \ \forall (s,i) \in I$ |
| H5 | $x_{s,d,p} = 0$ if $\mathit{occ}_s(d,p) \cap U_t \ne \emptyset$ for some $t \in T_s$ |
| H6 | $z_{s,i,r} = 0$ if $\mathit{cap}_r < n_s$ |
| H7 | $z_{s,i,r} = 0$ if $\mathit{type}_r \ne \sigma_{s,i}$ |
| H8 | $x_{s,\tau^\pi_s} = 1$; $\ z_{s,i,\rho^\pi_{s,i}} = 1$ for every role the Pin gives a Room |
| H9 | $\sum_{s \in l,\ \ell_s = \lambda} x_{s,d,p} = \sum_{s \in l',\ \ell_s = \lambda} x_{s,d,p} \quad \forall b \in \mathcal{B}, \ l, l' \in b, \ \lambda, (d,p)$ |
| H10 | by construction of $F_s$ |
| H11 | $\sum_{d} \mathit{on}_{t,d} \le m \quad \forall t \in T$, hard $(\text{Days}, m) \in \mathcal{M}_t$ |
| H12 | $\mathit{load}_{t,d} \le m \quad \forall t \in T, d \in D$, hard $(\text{Periods per Day}, m) \in \mathcal{M}_t$ |
| H13 | $\mathit{min} \le n_{\rho,E} \le \mathit{max} \quad \forall \rho \in \mathcal{P}^H, (E, \mathit{min}, \mathit{max}) \in M_\rho$ |

where $n_{\rho,E} = \sum_{l \in L_\rho} \sum_{s \in l} \sum_{(d,p) \in F_s,\ d \in E} x_{s,d,p}$
counts the Sessions of the group starting on a Day of $E$; a Double period
counts once.

For H11, H12, S5 and S6, with $b_{t,d,q}$ whether Teacher $t$ is busy in the
Slot (the Boolean OR of $y_{s,d,q}$ over the Sessions of $t$, their sum under
H1):

$$\mathit{load}_{t,d} = \sum_q b_{t,d,q}, \qquad \mathit{on}_{t,d} = \bigvee_q b_{t,d,q}$$

A Period counts once however many Sessions clash in it.

Notes:

- H3 counts roles, so one Room never covers two roles of the same Session.
  H6 is per role: each Room of a Session holds its whole audience. The Verifier
  reports a role without a Room of its type, and a Room beyond the roles, as H7.
  Pre-validation reports a Lesson with more roles of a type than Rooms of that
  type holding its audience, and a Pin giving one Room to two roles.
- H2 posts one constraint per cohort, which is exact for Split groups and
  Electives: French and German Subgroups never share a cohort, French and
  lab-A always do.
  The Verifier checks the same condition pairwise and reports each clash
  once: per Class group taught whole (with every Session whose audience
  Overlaps it), else per Subgroup taught twice or per Overlapping pair of
  Subgroups. A property test checks that the pairwise rule and the cohorts
  agree.
- H9 states that, for every Session length, the Lessons of a block use the
  same multiset of starting Slots. The solver may strengthen it by pairing the
  $k$-th Session of each Lesson (symmetry breaking); the Verifier checks the
  multiset form, so any pairing is accepted.
- H5–H8 and H10 are domain restrictions: in optimization mode the solver
  never creates the excluded variables (domain pruning, ADR-0001).

## 4. Soft constraints and objective

**S1 Gaps.** For a Teacher $t$, busy is
$b_{t,d,q} = \sum_{s : t \in T_s} y_{s,d,q}$ (boolean by H1). For a Class
group $g$, busy is $b_{g,d,q} = \max_{s : K_s \cap K_g \ne \emptyset} y_{s,d,q}$
(a Boolean OR: Subgroups of $g$ may be taught at the same time). With
prefix/suffix flags

$$\mathit{before}_{e,d,q} = \bigvee_{q' < q} b_{e,d,q'}, \qquad \mathit{after}_{e,d,q} = \bigvee_{q' > q} b_{e,d,q'}$$

a gap is $\mathit{idle}_{e,d,q} = \neg b_{e,d,q} \wedge \mathit{before}_{e,d,q} \wedge \mathit{after}_{e,d,q}$
and $\mathit{gaps}(e,d) = \sum_q \mathit{idle}_{e,d,q}$. Equivalently, with
$\mathit{busy}(e,d)$ the busy Periods of $e$ on $d$:

$$\mathit{gaps}(e,d) = \max \mathit{busy} - \min \mathit{busy} + 1 - |\mathit{busy}| \quad (0 \text{ if empty})$$

The model uses the flag form (linear with chained prefixes); the Verifier uses
the span form; a property test keeps them equal (S7 of the feature).
Subgroup-level gaps are not counted in v1.

**S2 Spread.** Sessions of a Lesson on Day $d$:
$c_{l,d} = \sum_{s \in l} \sum_{p} x_{s,d,p}$; excess
$e_{l,d} \ge c_{l,d} - 1$, $e_{l,d} \ge 0$. A Double period counts once.
This term weighs the Soft weight $w_2$.

Each soft spread rule adds, with its own weight, how far the counts of its
group are outside their limits:

$$\mathit{dev}_\rho = \sum_{(E, \mathit{min}, \mathit{max}) \in M_\rho} \max(0, \mathit{min} - n_{\rho,E}) + \max(0, n_{\rho,E} - \mathit{max})$$

Its Penalty belongs to S2 and costs $v_\rho \, \mathit{dev}_\rho$, which is the
XHSTT Linear cost of a SpreadEvents point of application.

**S3 Undesired slots.** Each Teacher and Class group carries 0 or more
Undesired sets $(N, v)$, each with its own positive weight. The plain undesired
Slots of a Teacher are one more set, weighing the Soft weight $w_3$.

$$u = \sum_{t \in T} \sum_{(N,v) \in \mathcal{N}_t} v \sum_{s : t \in T_s} \sum_{(d,q) \in N} y_{s,d,q} \; + \sum_{g \in G} \sum_{(N,v) \in \mathcal{N}_g} v \sum_{(d,q) \in N} b_{g,d,q}$$

A Teacher Period counts per Session occupying it (at most one by H1). A Class
group Period counts once when any Session covering a cohort of the group
occupies it ($b_{g,d,q}$ of S1), however many Subgroups are taught in it.
Subgroups carry no Undesired sets.

**S4 Changes.** For each Session with a Reference assignment:
$m_s \ge 1 - x_{s,\tau^\alpha_s}$ and, for
every role $i \le k_s$ the reference has a Room for,
$m_s \ge 1 - z_{s,i,r^\alpha_{s,i}}$: a Session counts at most once. If $\tau^\alpha_s \notin F_s$ then
$m_s = 1$. Sessions without a Reference assignment cost nothing.

**S5 Days above a maximum and S6 Periods above a daily maximum.** For each
soft Teacher limit $(k, m, v)$ the deviation is the excess over $m$: of the
busy Days of the week, or of the busy Periods of every Day.

$$f = \sum_{t \in T} \Big( \sum_{(\text{Days}, m, v) \in \mathcal{M}_t} v \max\big(0, \textstyle\sum_d \mathit{on}_{t,d} - m\big) + \sum_{(\text{Periods}, m, v) \in \mathcal{M}_t} v \sum_d \max(0, \mathit{load}_{t,d} - m) \Big)$$

This is the Linear cost XHSTT gives to ClusterBusyTimes over the Days and to
LimitBusyTimes per Day, when they have no minimum ([xhstt.md](xhstt.md)). The
Verifier reports one S5 Penalty per limit and one S6 Penalty per limit and Day.

**Objective.**

$$\min\ w_1 \sum_{e \in T \cup G} \sum_d \mathit{gaps}(e,d) + w_2 \sum_{l,d} e_{l,d} + \sum_{\rho \in \mathcal{P}^S} v_\rho \, \mathit{dev}_\rho + u + w_4 \sum_s m_s + f$$

All terms are integers. Hard constraints are constraints, not penalties, so
there is no hard score level (ADR-0001).

## 5. CP-SAT mapping

- **Optimization mode.** Variables only for pruned domains (H5–H8, H10);
  `ExactlyOne` for H4 (the start, and each role's Room); `AtMostOne` for H1–H3;
  linear bounds for H13. Interval variables with
  `NoOverlap` on a linear time axis $d \cdot n + p$ were measured in the
  engine spike and dropped: slower to a first solution and worse scores
  ([spike report](spike-report.md#encodings-of-h1h3-formalization-5)).
- **Warm start.** The Reference timetable seeds `addHint` on $x$ and $z$;
  without one, the greedy baseline's timetable does. Greedy gets at most 25 % of
  the time limit and CP-SAT what greedy did not use. Greedy first builds without
  going back; if it gets stuck or misses a hard constraint, it repairs (iterative
  forward search: remove the Sessions in the way and place them again) until the
  timetable is feasible, its share ends, or it gives up after 100 moves per group
  of Sessions without progress.
- **Large neighbourhood search.** The first CP-SAT run gets max(15 s, a third of
  the time limit), and the whole limit when that is 15 s or less. If at the end
  of that part there is no timetable, it goes on until the first one or the end
  of the limit, so neither the search for a first timetable nor a proof of
  infeasibility starts over. When it proves neither optimality nor
  infeasibility, the rest of the limit goes to short runs (5 s at most) of the
  same model. Each keeps the start of every Session outside a neighbourhood
  equal to that of the best timetable, leaves Rooms free, and is accepted if its
  objective is not worse. Neighbourhoods are a random share of the Sessions,
  whose size adapts, or the Sessions of two random Days; Sessions that a
  Simultaneous block holds at one time are freed together. The bound of such a
  run says nothing about the Problem: the result is OPTIMAL only if a run that
  freed every Session proved it. Changes-first solves against a Reference
  timetable keep their two phases without this search.
- **Minimal changes first** (regeneration, PRD FR-5). With a Reference, the
  solver can minimize lexicographically: phase 1 minimizes the number of
  changed Sessions $\sum_s m_s$ (defined as S4, also when $w_4 = 0$); phase 2
  adds $\sum_s m_s \le$ the phase-1 value and minimizes the objective of §4.
  Both phases share the time limit. The reported objective is the §4 value, so
  it still equals the Verifier's Soft score.
- **Diagnosis mode** (PRD FR-4). Hard constraints are grouped by cause, and
  each group is enforced only if its assumption literal holds:

  | Group | Constraints |
  |---|---|
  | Availability of Teacher $t$ | H5 for $t$ |
  | Load of Lesson $l$ | H4 starts for the Sessions of $l$ ($\le 1$ always, $= 1$ under the literal) |
  | Room requirement of Lesson $l$ | H6–H7 for every role of the Sessions of $l$; H4 Rooms ($\sum_r z_{s,i,r} = 1$) under this literal and the Load literal together |
  | Pin of Session $s$ | H8 for $s$ |
  | Block $b$ | H9 for $b$ |
  | Maximum Days of Teacher $t$ | H11 for $t$ |
  | Maximum Periods per Day of Teacher $t$ | H12 for $t$ |
  | Hard spread rule $\rho$ | H13 for $\rho$ |
  | Clashes of Teacher $t$ / Class group $g$ / Room $r$ | H1 / H2 / H3 for that resource |

  Domains are not pruned in this mode (pruning would hide the cause). On
  infeasibility, `sufficientAssumptionsForInfeasibility()` returns a core,
  shrunk to a minimal one by deletion or QuickXplain, then rendered as
  Spanish text from the groups. H10 stays structural.
  H1–H3 use linear occupancy only (`AtMostOne` and `NoOverlap` take no
  enforcement literal here). Redundant counts implied by the groups let the
  solver prove plain overloads within the time limit: under each Clashes
  literal, the placed periods of a Teacher's Sessions, of a cohort's Sessions
  and of a Room's Sessions are at most the number of Slots; under a Teacher's
  Clashes and Availability literals together, at most its available Slots;
  under its Clashes literal and a maximum's literal, at most $m \cdot |P|$
  (H11) or $m \cdot |D|$ (H12).
  Known gap: an overload of Double periods (more Doubles than pairs of
  consecutive Periods without a Break) is not counted and may end `UNKNOWN`.

## 6. Size

For the reference instance (PRD §8: 35 Slots, 225 Lessons, measured 394
Sessions) the start variables number $394 \times 35 = 13{,}790$ booleans
before pruning, about 10,100 after H10 and H5, plus 56 Room variables for the
Sessions that require a Room type ([spike report](spike-report.md#model-size)).
Room variables grow with the roles $|I|$; the reference instance has at most one
role per Session.
