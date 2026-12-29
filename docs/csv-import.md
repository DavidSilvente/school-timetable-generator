# CSV import

A school's data can be imported as several CSV files, one per entity, instead of one JSON document. In the web app, choose all the `.csv` files together, type the problem name and press "Importar". A complete example is in [`samples/ies-pequeno-csv/`](../samples/ies-pequeno-csv/), with the same data as `samples/ies-pequeno.json` except its weights.

## Files

Each file is recognised by its name (upper or lower case).

| File | Columns | Required |
| --- | --- | --- |
| `days.csv` | `name` | yes |
| `periods.csv` | `label;breakAfter` | yes |
| `teachers.csv` | `id;name;unavailable;undesired` | yes |
| `studentSets.csv` | `id;name;size;parentId;division` | yes |
| `rooms.csv` | `id;name;capacity;type` | no |
| `subjects.csv` | `id;name` | yes |
| `lessons.csv` | `id;subjectId;teacherIds;studentSetIds;sessionLengths;roomType` | yes |
| `blocks.csv` | `id;lessonIds` | no |

The order of the rows of `days.csv` and `periods.csv` is the order of the days and periods. Soft weights and pins cannot be imported from CSV: the problem gets the default weights and no pins.

## Format

- `;` separates the columns. The files are UTF-8, with or without BOM.
- Line 1 is the header. Columns may be in any order; `unavailable`, `undesired`, `parentId`, `division` and `roomType` may be left out.
- A cell in double quotes may contain `;`; write a double quote inside it twice (`""`).
- An empty cell is an absent optional value. Blank rows are ignored.
- Several values in one cell are separated by `|`, such as `T1|T2` or `2|1`.
- A slot in `unavailable` or `undesired` is the day name, a space and the period label, such as `Lunes 1.ª|Martes 2.ª`.
- `breakAfter` is `true` or `false`.
- Day names, period labels and the ids of each file must not repeat.

```
teachers.csv
id;name;unavailable
T1;Ana;Lunes 1.ª|Martes 2.ª
```

## Errors

An invalid import stores nothing and reports the first error found, naming the file and, for a row, its line:

```
lessons.csv, línea 7: la materia «MAT2» no existe.
```

The files together with the rest of the request must not exceed 5 MB.

## API

`POST /api/problems` as `multipart/form-data`, with one `files` part per CSV file and a `name` part (1–100 characters).

A browser request from another site is rejected with `403` (its `Sec-Fetch-Site` header is neither `same-origin` nor `none`), because a form can send `multipart/form-data` without a CORS preflight. Clients that send no such header, such as `curl`, are accepted.

```sh
curl -F name="IES Pequeño" $(printf -- '-F files=@%s ' samples/ies-pequeno-csv/*.csv) http://localhost:8080/api/problems
```
