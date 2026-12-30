export interface Grid {
  days: string[];
  periods: { label: string; breakAfter: boolean }[];
}

export interface SlotRef {
  day: number;
  period: number;
}

export interface ProblemDocument {
  name: string;
  grid: Grid;
  teachers: { id: string; name: string; unavailable?: SlotRef[]; undesired?: SlotRef[] }[];
  studentSets: { id: string; name: string; size: number; parentId?: string | null; division?: string | null }[];
  rooms: { id: string; name: string; capacity: number; type: string }[];
  subjects: { id: string; name: string }[];
  lessons: {
    id: string;
    subjectId: string;
    teacherIds: string[];
    studentSetIds: string[];
    sessionLengths: number[];
    roomType?: string | null;
  }[];
  blocks?: { id: string; lessonIds: string[] }[];
  pins?: (SlotRef & { lessonId: string; index: number; roomId?: string | null })[];
  weights?: { gaps: number; spread: number; undesiredSlots: number; changes: number };
}

export interface ProblemSummary {
  id: string;
  name: string;
  createdAt: string;
}

export interface ProblemDetail {
  id: string;
  name: string;
  document: ProblemDocument;
}

export type SolveStatus = 'OPTIMAL' | 'FEASIBLE' | 'INFEASIBLE' | 'UNKNOWN';

export interface TimetableSummary {
  id: string;
  solverStatus: SolveStatus;
  createdAt: string;
  basedOn: string | null;
  name: string | null;
}

export interface SessionRef {
  lessonId: string;
  index: number;
}

export interface Assignment extends SessionRef, SlotRef {
  roomId: string | null;
}

/** A possible start of a Session: `roomId` is the Room to move it with when valid. */
export interface Target extends SlotRef {
  valid: boolean;
  roomId: string | null;
}

export type HardConstraint =
  | 'TEACHER_CLASH'
  | 'STUDENT_CLASH'
  | 'ROOM_CLASH'
  | 'SESSION_ASSIGNMENT'
  | 'TEACHER_UNAVAILABLE'
  | 'ROOM_CAPACITY'
  | 'ROOM_TYPE'
  | 'PIN'
  | 'BLOCK_SIMULTANEITY'
  | 'SESSION_FIT';

export type SoftConstraint = 'GAPS' | 'SPREAD' | 'UNDESIRED_SLOTS' | 'CHANGES';

export interface Violation {
  constraint: HardConstraint;
  sessions: SessionRef[];
  resourceIds: string[];
  slot: SlotRef | null;
}

export interface Penalty {
  constraint: SoftConstraint;
  entityKind: 'TEACHER' | 'CLASS_GROUP' | 'LESSON' | 'SESSION';
  entityId: string;
  day: number | null;
  count: number;
  cost: number;
  /** The Sessions that cause it. */
  sessions: SessionRef[];
}

export interface Report {
  feasible: boolean;
  violations: Violation[];
  softScore: { total: number; byConstraint: Record<SoftConstraint, number>; penalties: Penalty[] };
}

export interface Timetable {
  id: string;
  problemId: string;
  solverStatus: SolveStatus;
  basedOn: string | null;
  /** Set on a saved Version, which is read-only. */
  name: string | null;
  assignments: Assignment[];
  report: Report;
}

export type Check =
  | 'TEACHER_OVERLOAD'
  | 'CLASS_GROUP_OVERLOAD'
  | 'TEACHER_DOUBLES'
  | 'CLASS_GROUP_DOUBLES'
  | 'ROOM_TYPE_MISSING'
  | 'ROOM_CAPACITY_MISSING'
  | 'ROOM_TYPE_OVERLOAD'
  | 'SESSION_WITHOUT_START'
  | 'BLOCK_WITHOUT_COMMON_START'
  | 'PIN_UNAVAILABLE'
  | 'PIN_DOES_NOT_FIT'
  | 'PIN_ROOM_INVALID'
  | 'PIN_CLASH';

/** A failed pre-validation check; which fields are filled depends on `check`. */
export interface Finding {
  check: Check;
  teacherIds: string[];
  studentSetIds: string[];
  roomIds: string[];
  lessonIds: string[];
  blockIds: string[];
  sessions: SessionRef[];
  roomType: string | null;
  required: number | null;
  available: number | null;
  slot: SlotRef | null;
}

export interface ConflictGroup {
  kind:
    | 'TEACHER_AVAILABILITY'
    | 'LESSON_LOAD'
    | 'ROOM_REQUIREMENT'
    | 'PIN'
    | 'BLOCK'
    | 'TEACHER_CLASHES'
    | 'CLASS_GROUP_CLASHES'
    | 'ROOM_CLASHES';
  entityId: string;
  sessionIndex: number | null;
}

export interface Conflict {
  minimal: boolean;
  groups: ConflictGroup[];
}

/** The best solution of a running solve. */
export interface Progress {
  objective: number;
  solutions: number;
  elapsedMillis: number;
}

export type SolveEvent =
  | ({ type: 'progress' } & Progress)
  | {
      type: 'finished';
      status: SolveStatus;
      timetableId: string | null;
      conflict: Conflict | null;
      cancelled: boolean;
    }
  | { type: 'failed'; detail: string };

export class ApiError extends Error {
  constructor(
    message: string,
    /** The failed checks of a rejected solve or regeneration. */
    readonly findings?: Finding[],
  ) {
    super(message);
  }
}

async function send(path: string, init?: RequestInit): Promise<Response> {
  const response = await fetch(path, init);
  if (!response.ok) {
    throw await apiError(response);
  }
  return response;
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  return (await (await send(path, init)).json()) as T;
}

async function apiError(response: Response): Promise<ApiError> {
  try {
    const problem = (await response.json()) as { title?: string; detail?: string; findings?: Finding[] };
    const message = problem.detail ?? problem.title;
    if (message) return new ApiError(message, problem.findings);
  } catch {
    // Not a Problem Details body, such as a proxy error page.
  }
  return new ApiError(`Error inesperado del servidor (HTTP ${response.status}).`);
}

const json = (method: string, body: unknown): RequestInit => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
});

const id = encodeURIComponent;

export const listProblems = () => request<ProblemSummary[]>('/api/problems');

export const getProblem = (problemId: string) => request<ProblemDetail>(`/api/problems/${id(problemId)}`);

// The file is sent untouched so the server can report line and column.
export const importProblem = (file: File) =>
  request<{ id: string; name: string }>('/api/problems', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: file,
  });

export const importCsvProblem = (name: string, files: File[]) => {
  const body = new FormData();
  body.append('name', name);
  for (const file of files) body.append('files', file);
  return request<{ id: string; name: string }>('/api/problems', { method: 'POST', body });
};

export const startSolve = (problemId: string, timeLimitSeconds: number) =>
  request<{ solveId: string }>(`/api/problems/${id(problemId)}/solves`, json('POST', { timeLimitSeconds }));

export const getChecks = (problemId: string) =>
  request<{ findings: Finding[] }>(`/api/problems/${id(problemId)}/checks`);

export const listTimetables = (problemId: string) =>
  request<TimetableSummary[]>(`/api/problems/${id(problemId)}/timetables`);

export const getTimetable = (timetableId: string) => request<Timetable>(`/api/timetables/${id(timetableId)}`);

export const getTargets = (timetableId: string, session: SessionRef) =>
  request<Target[]>(
    `/api/timetables/${id(timetableId)}/assignments/${id(session.lessonId)}/${session.index}/targets`,
  );

export const moveSession = (timetableId: string, session: SessionRef, target: Omit<Assignment, keyof SessionRef>) =>
  request<Timetable>(
    `/api/timetables/${id(timetableId)}/assignments/${id(session.lessonId)}/${session.index}`,
    json('PUT', target),
  );

const pinPath = (problemId: string, session: SessionRef) =>
  `/api/problems/${id(problemId)}/pins/${id(session.lessonId)}/${session.index}`;

export const pinSession = (problemId: string, lessonId: string, index: number, target: Omit<Assignment, keyof SessionRef>) =>
  request<{ pins: NonNullable<ProblemDocument['pins']> }>(pinPath(problemId, { lessonId, index }), json('PUT', target));

export const unpinSession = async (problemId: string, lessonId: string, index: number) => {
  await send(pinPath(problemId, { lessonId, index }), { method: 'DELETE' });
};

export const startRegeneration = (timetableId: string, timeLimitSeconds: number) =>
  request<{ solveId: string }>(`/api/timetables/${id(timetableId)}/regenerations`, json('POST', { timeLimitSeconds }));

export const saveVersion = (timetableId: string, name: string) =>
  request<Timetable>(`/api/timetables/${id(timetableId)}/versions`, json('POST', { name }));

export const exportCsvPath = (timetableId: string) => `/api/timetables/${id(timetableId)}/export.csv`;

export const cancelSolve = async (solveId: string) => {
  await send(`/api/solves/${id(solveId)}/cancellation`, { method: 'POST' });
};

/** Calls `onEvent` with each progress event of a solve and then its final one; returns the function that unsubscribes. */
export function watchSolve(
  solveId: string,
  onEvent: (event: SolveEvent) => void,
): () => void {
  const source = new EventSource(`/api/solves/${id(solveId)}/events`);
  const end = (event: SolveEvent) => {
    source.close();
    onEvent(event);
  };
  source.addEventListener('progress', (message: MessageEvent<string>) => {
    onEvent({ type: 'progress', ...(JSON.parse(message.data) as Progress) });
  });
  source.addEventListener('finished', (message: MessageEvent<string>) => {
    const data = JSON.parse(message.data) as Omit<Extract<SolveEvent, { type: 'finished' }>, 'type'>;
    end({ type: 'finished', ...data });
  });
  source.addEventListener('failed', (message: MessageEvent<string>) => {
    const data = JSON.parse(message.data) as { detail: string };
    end({ type: 'failed', ...data });
  });
  // While CONNECTING the browser retries by itself, and a late subscriber still gets the event.
  source.addEventListener('error', () => {
    if (source.readyState === EventSource.CLOSED) {
      end({ type: 'failed', detail: 'Se ha perdido la conexión con el servidor.' });
    }
  });
  return () => {
    source.close();
  };
}
