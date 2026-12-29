alter table timetable add column based_on uuid null references timetable (id);
