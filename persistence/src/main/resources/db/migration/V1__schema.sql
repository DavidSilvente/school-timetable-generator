create table problem (
    id         uuid        primary key,
    name       text        not null,
    document   jsonb       not null,
    created_at timestamptz not null
);

create table timetable (
    id            uuid        primary key,
    problem_id    uuid        not null references problem (id),
    solver_status text        not null,
    assignments   jsonb       not null,
    created_at    timestamptz not null
);

create index timetable_problem on timetable (problem_id);
