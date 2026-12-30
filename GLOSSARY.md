# School Timetable Generator

A platform that builds, edits and explains the weekly timetable of a school.
This glossary is the single source of the domain language. Code identifiers
use these English terms; the UI uses the Spanish term in parentheses.

## Language

### Time

**Time grid** (rejilla horaria):
The fixed weekly structure every timetable is built on: an ordered list of
Days and an ordered list of Periods, the same for every Day (PRD A1).
_Avoid_: Calendar, schedule

**Day** (día):
One column of the Time grid, such as Monday. Identified by its position.

**Period** (franja, tramo, hora):
One row of the Time grid, such as "1.ª hora". A Period may be followed by a
Break. Identified by its position.
_Avoid_: Hour, time slot

**Break** (recreo):
A pause after a Period. It is not a Period: nothing is scheduled in it, and no
Session may span it.

**Slot** (casilla):
One Day and one Period. The atomic unit of time.

### People and places

**Teacher** (profesor):
A person who teaches Sessions. Has Unavailable slots, Undesired slots and
Teacher limits.

**Unavailable slot** (no disponible):
A Slot in which a Teacher cannot teach (hard, H5).

**Undesired slot** (franja no deseada):
A Slot in which a Teacher prefers not to teach, or a Class group prefers not
to attend (soft, S3). A preference for some Slots is expressed as Undesired
slots everywhere else.

**Undesired set** (conjunto de franjas no deseadas):
Undesired slots with their own weight. A Teacher or a Class group has any
number of them; a Teacher's plain Undesired slots weigh the S3 Soft weight.

**Teacher limit** (límite del profesor):
A maximum of busy Days (a Day is busy when the Teacher teaches in any of its
Periods) or of busy Periods per Day. A Teacher has any number of them, each
hard (H11, H12) or soft with its own weight (S5, S6).

**Class group** (grupo):
A stable set of students who follow most Lessons together, such as "1.º ESO A".
Has a size (number of students) and may have Undesired slots.
_Avoid_: Class, course, unit

**Subgroup** (subgrupo):
A part of exactly one Class group, defined inside one Division, such as the
students of 1.º ESO A who take French. Has a size. Subgroups have no
Subgroups of their own.

**Division** (división, criterio de desdoble):
One way of splitting a Class group into Subgroups, such as "language" (French
| German) or "lab" (half A | half B). A Class group may have several
Divisions. The Subgroups of one Division are disjoint; Subgroups of
different Divisions of the same Class group share students (ADR-0003).

**Student set** (alumnado):
A Class group or a Subgroup. What a Lesson is taught to.

**Overlap** (solapamiento de alumnado):
Two Student sets overlap when they may share students: they are the same, one
is the Class group of the other, or both are Subgroups of the same Class
group in different Divisions. Subgroups of different Class groups never
overlap.

**Room** (aula, espacio):
A place with a capacity and a Room type. Only Lessons that require Room
types are given Rooms; every other Lesson takes place in the Class group's
own classroom, which is not modeled (PRD A7, Spanish reference instance: 4
Rooms for 21 Class groups).

**Room type** (tipo de aula):
A label such as "lab", "gym" or "computer room". A Room has exactly one.

**Room role** (rol de aula):
One entry of the Room types a Lesson requires. Each of its Sessions takes one
Room of that type per role, a different Room for each role. A Lesson may
repeat a type, such as two gyms. The web app and the CSV import give a Lesson
at most one.

### Teaching

**Subject** (materia, asignatura, módulo):
What is taught, such as Mathematics. A label: requirements live in Lessons.

**Lesson** (carga lectiva, docencia):
A Subject taught by one or more Teachers to one or more pairwise
non-overlapping Student sets, with a list of Session lengths whose sum is the
weekly load, and the Room types it requires, if any. Example: Mathematics, Ana,
1.º ESO A, lengths [1, 1, 1, 1].
_Avoid_: Course, class, assignment

**Session** (sesión, clase):
One weekly meeting of a Lesson, lasting its Session length. A Lesson with
lengths [2, 1] has two Sessions. Identified by its Lesson and position.

**Session length** (duración):
The number of consecutive Periods a Session occupies: 1, or 2 for a Double
period.

**Double period** (sesión doble):
A Session of length 2. Both Periods are on the same Day, consecutive, and not
separated by a Break (H10).

**Simultaneous block** (bloque simultáneo):
A set of Lessons whose Sessions are taught at the same time, used for Split
groups and Electives (PRD A4–A6). All its Lessons have the same multiset of
Session lengths, and for every length the Lessons use the same multiset of
starting Slots (H9). A Lesson belongs to at most one Simultaneous block.

**Split group** (desdoble):
A Class group taught as two or more Subgroups of one Division at the same
time, each in its own Lesson. Modeled as a Simultaneous block.

**Elective** (optativa):
Subgroups of several Class groups taught different Subjects at the same time.
Modeled as a Simultaneous block.

### Solving

**Problem** (problema, datos del centro):
Everything the engine needs: Time grid, Teachers, Student sets, Rooms,
Subjects, Lessons, Simultaneous blocks, Pins, Soft weights and an optional
Reference timetable.

**Timetable** (horario):
A set of Assignments, one per Session when complete.

**Version** (versión):
A named, read-only copy of a Timetable, saved by the user. Its Sessions
cannot be moved; a regeneration from it creates a new Timetable.
_Avoid_: Snapshot, revision

**Assignment** (asignación):
A Session placed at a starting Slot, with one Room per Room role of its
Lesson.

**Pin** (bloqueo):
A fixed Assignment the engine must keep: a starting Slot, and optionally the
Room of any Room role (H8).
_Avoid_: Lock, freeze

**Reference timetable** (horario de referencia):
The previous Timetable a regeneration should change as little as possible
(S4).

**Hard constraint** (restricción obligatoria):
A rule every valid Timetable satisfies (H1–H12, and H13 for a hard Spread rule).

**Soft constraint** (restricción deseable):
A rule whose violations cost Penalty points (S1–S6).

**Spread rule** (regla de reparto):
Bounds on the Sessions of a group of Lessons that start on each of some sets of
Days. It is either a Hard constraint (H13) or a Soft one with its own weight,
whose violations are part of S2.

**Soft weight** (peso):
A non-negative integer multiplying the violations of one Soft constraint. 0
disables it.

**Penalty** (penalización):
The cost of the violations of one Soft constraint for one entity, such as the
gaps of a Teacher on one Day.

**Soft score** (puntuación):
The sum of all Penalties. Lower is better.

**Target** (casilla posible):
A possible start of one Session, the rest of the Timetable unchanged. It is
valid when moving the Session there leaves it in no Hard constraint violation,
and then carries the Rooms to use, one per Room role: the current ones that
serve, else the first compatible free ones.

**Feasible** (válido):
A Timetable with no Hard constraint violation.

**Progress** (progreso):
The report of a running solve each time its best complete Timetable so far
changes: the weighted S1–S6 sum of that Timetable, how many times the best has
changed and the time since the solve started.

**Cancellation** (cancelación; "Detener" in the UI):
A request to stop a solve early. It keeps the best Timetable found so far, if
there is one.
_Avoid_: Abort, kill

**Verifier** (verificador):
The component, independent of any solver, that computes every Hard
constraint violation and the Soft score breakdown of a Timetable for a
Problem (PRD FR-2, ADR-0002).

**Gap** (hueco):
A Period of a Day in which a Teacher or a Class group has no Session while
having Sessions both earlier and later that Day (S1).
