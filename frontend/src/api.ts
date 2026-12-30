import type {
  Candidate,
  Company,
  CodeDiagnostic,
  CodeSubmission,
  CompanyInput,
  AttemptSummary,
  InterviewDetail,
  InterviewUsageDetail,
  UsageDashboard,
  ProgressDashboard,
  InterviewMode,
  RoundType,
  RoundTypeInfo,
  DesignProblemSummary,
  CodingCatalogItem,
  CodingProblem,
  InterviewStatus,
  InterviewSummary,
  Interviewer,
  InterviewerInput,
  NikolaiReply,
  RunResult,
  StudyGuide,
  TopicCatalog,
} from './types';
import type { WhiteboardSnapshot } from './whiteboard';

/** Error carrying the backend's ProblemDetail `detail` message, and per-field `errors` when it sends them. */
export class ApiError extends Error {
  constructor(message: string, readonly status: number, readonly errors: Record<string, string> = {}) {
    super(message);
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(`/api${path}`, init);
  if (!res.ok) {
    let message = `${res.status} ${res.statusText}`;
    let errors: Record<string, string> = {};
    try {
      const body = await res.json();
      message = body.detail ?? body.message ?? message;
      errors = body.errors ?? {};
    } catch {
      // non-JSON error body; keep the status text
    }
    throw new ApiError(message, res.status, errors);
  }
  return res.status === 204 ? (undefined as T) : res.json();
}

const json = (method: string, body: unknown): RequestInit => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
});

export const api = {
  billing: {
    /** AI token usage over the last `days` days, today included. */
    usage: (days: number) => request<UsageDashboard>(`/billing/usage?days=${days}`),
    /** One interview attempt's usage, per question and per answer. */
    interview: (id: number) => request<InterviewUsageDetail>(`/billing/interviews/${id}`),
  },
  candidates: {
    list: () => request<Candidate[]>('/candidates'),
    /** Enrols a candidate; the AI reads the resume first, which takes a few seconds. */
    create: (name: string, resume: File) => {
      const form = new FormData();
      form.append('name', name);
      form.append('resume', resume);
      return request<Candidate>('/candidates', { method: 'POST', body: form });
    },
    /** Renames and/or replaces the resume (read by the AI again); a null part stays as it is. */
    update: (id: number, name: string | null, resume: File | null) => {
      const form = new FormData();
      if (name !== null) form.append('name', name);
      if (resume) form.append('resume', resume);
      return request<Candidate>(`/candidates/${id}`, { method: 'PUT', body: form });
    },
    /** Deletes the candidate with every interview they took. */
    remove: (id: number) => request<void>(`/candidates/${id}`, { method: 'DELETE' }),
    /** The resume as the AI read it: what the interviewers are given. */
    resumeText: (id: number) => request<{ text: string }>(`/candidates/${id}/resume/text`).then((r) => r.text),
    resumeUrl: (id: number) => `/api/candidates/${id}/resume`,
    /** Checks one sentence read for a voice profile (16 kHz mono 16-bit); null when it is good, else what to tell them. */
    checkVoice: (recording: ArrayBuffer) => request<{ problem: string | null }>('/speech/voice-sample', {
      method: 'POST', headers: { 'Content-Type': 'application/octet-stream' }, body: recording,
    }).then((r) => r.problem),
    /** Makes their voice profile from the sentences read, replacing any they had. */
    enrolVoice: (id: number, recordings: ArrayBuffer[]) => {
      const form = new FormData();
      recordings.forEach((r) => form.append('recordings', new Blob([r], { type: 'application/octet-stream' }), 'sentence.pcm'));
      return request<void>(`/candidates/${id}/voice-profile`, { method: 'POST', body: form });
    },
    removeVoice: (id: number) => request<void>(`/candidates/${id}/voice-profile`, { method: 'DELETE' }),
  },
  code: {
    /** Compile or syntax errors, for the editor's red underlines; nothing is run. */
    check: (code: CodeSubmission, signal?: AbortSignal) =>
      request<CodeDiagnostic[]>('/code/check', { ...json('POST', code), signal }),
  },
  companies: {
    list: () => request<Company[]>('/companies'),
    get: (id: number) => request<Company>(`/companies/${id}`),
    create: (c: CompanyInput) => request<Company>('/companies', json('POST', c)),
    update: (id: number, c: CompanyInput) => request<Company>(`/companies/${id}`, json('PUT', c)),
    remove: (id: number) => request<void>(`/companies/${id}`, { method: 'DELETE' }),
  },
  interviewers: {
    list: (companyId: number) => request<Interviewer[]>(`/interviewers?companyId=${companyId}`),
    create: (i: InterviewerInput) => request<Interviewer>('/interviewers', json('POST', i)),
    update: (id: number, i: InterviewerInput) => request<Interviewer>(`/interviewers/${id}`, json('PUT', i)),
    remove: (id: number) => request<void>(`/interviewers/${id}`, { method: 'DELETE' }),
    uploadPhoto: (id: number, photo: File) => {
      const form = new FormData();
      form.append('photo', photo);
      return request<Interviewer>(`/interviewers/${id}/photo`, { method: 'POST', body: form });
    },
    removePhoto: (id: number) => request<Interviewer>(`/interviewers/${id}/photo`, { method: 'DELETE' }),
  },
  topics: {
    catalog: () => request<TopicCatalog>('/topics'),
  },
  progress: {
    /** Scores by round type and topic over a candidate's completed interviews. */
    dashboard: (candidateId: number | null) =>
      request<ProgressDashboard>(`/progress${candidateId ? `?candidateId=${candidateId}` : ''}`),
  },
  roundTypes: {
    list: () => request<RoundTypeInfo[]>('/round-types'),
  },
  designProblems: {
    /** With a candidate, each problem carries their last attempt. */
    list: (candidateId: number | null = null) => request<DesignProblemSummary[]>(
      `/design-problems${candidateId ? `?candidateId=${candidateId}` : ''}`),
  },
  problems: {
    /** The coding catalog; with a candidate, each problem carries their last attempt. */
    list: (candidateId: number | null = null) => request<CodingCatalogItem[]>(
      `/problems${candidateId ? `?candidateId=${candidateId}` : ''}`),
    /** The statement as the candidate will see it, or null when it hasn't been written yet. */
    statement: (id: number) => request<CodingProblem | null>(`/problems/${id}/statement`),
    /** Writes the statement first if needed (one AI call, up to about half a minute). */
    writeStatement: (id: number) => request<CodingProblem>(`/problems/${id}/statement`, { method: 'POST' }),
  },
  nikolai: {
    /**
     * One chat message, optionally with a resume (to enrol a candidate or replace their resume); `viewingInterviewId`
     * is the interview whose page is open, so Nikolai knows which one "this interview" is, and `candidateId` the
     * candidate chosen in the header, whom his tools use by default; `whiteboard` the whiteboard page's outline
     * while it is open, so he can see the board.
     */
    chat: (conversationId: string | null, message: string, resume: File | null, viewingInterviewId?: number | null,
      candidateId?: number | null, whiteboard?: string | null) => {
      const form = new FormData();
      if (conversationId) form.append('conversationId', conversationId);
      if (viewingInterviewId) form.append('viewingInterviewId', String(viewingInterviewId));
      if (candidateId) form.append('candidateId', String(candidateId));
      if (whiteboard != null) form.append('whiteboard', whiteboard);
      form.append('message', message);
      if (resume) form.append('resume', resume);
      return request<NikolaiReply>('/nikolai/chat', { method: 'POST', body: form });
    },
    /** Ends a conversation on the server (the chat's "New chat"). */
    forget: (conversationId: string) =>
      request<void>(`/nikolai/chat/${encodeURIComponent(conversationId)}`, { method: 'DELETE' }),
  },
  interviews: {
    /** One candidate's interviews with these statuses (everyone's without a candidate). */
    list: (statuses: InterviewStatus[], candidateId: number | null = null) =>
      request<InterviewSummary[]>(`/interviews?status=${statuses.join(',')}${candidateId ? `&candidateId=${candidateId}` : ''}`),
    get: (id: number) => request<InterviewDetail>(`/interviews/${id}`),
    start: (input: {
      /** Who takes it: their name and resume are used. */
      candidateId: number;
      targetRole: string;
      jobDescription: string;
      companyId: number;
      mode: InterviewMode;
      roundName: string;
      roundDescription: string;
      answerPauseSeconds: number;
      roundType: RoundType;
      /** Main questions, the introduction not counted. */
      questionCount: number;
      includeIntroduction: boolean;
      topics: string[];
      /** System design rounds: catalog problems to ask, by title, in order (empty: the app picks). */
      problems?: string[];
    }) => {
      const form = new FormData();
      form.append('candidateId', String(input.candidateId));
      form.append('targetRole', input.targetRole);
      form.append('jobDescription', input.jobDescription);
      form.append('companyId', String(input.companyId));
      form.append('mode', input.mode);
      form.append('roundName', input.roundName);
      form.append('roundDescription', input.roundDescription);
      form.append('answerPauseSeconds', String(input.answerPauseSeconds));
      form.append('roundType', input.roundType);
      form.append('questionCount', String(input.questionCount));
      form.append('includeIntroduction', String(input.includeIntroduction));
      // One part per topic, in priority order.
      input.topics.forEach((t) => form.append('topics', t));
      (input.problems ?? []).forEach((p) => form.append('problems', p));
      return request<InterviewDetail>('/interviews', { method: 'POST', body: form });
    },
    /**
     * `turnId` is the waiting turn being answered: a repeated request then gets the current state instead of
     * answering the next question, and an out-of-date one a 409. `whiteboard` is the board at submit time and `code`
     * the code editor's contents, each null when not used (or unchanged since last sent).
     */
    answer: (id: number, turnId: number, answer: string, responseSeconds: number | null,
      whiteboard: WhiteboardSnapshot | null = null, code: CodeSubmission | null = null) =>
      request<InterviewDetail>(`/interviews/${id}/answers`,
        json('POST', { turnId, answer, responseSeconds, whiteboard, code })),
    /** The Excalidraw scene submitted with a turn's answer, to reopen the board after a reload. */
    whiteboardScene: (id: number, turnId: number) =>
      fetch(`/api/interviews/${id}/turns/${turnId}/whiteboard/scene`).then((r) => (r.ok ? r.text() : null)),
    reattempt: (id: number) => request<InterviewDetail>(`/interviews/${id}/reattempt`, { method: 'POST' }),
    attempts: (id: number) => request<AttemptSummary[]>(`/interviews/${id}/attempts`),
    /** `turnId`: the waiting turn being skipped, as for `answer`. */
    skip: (id: number, turnId: number, responseSeconds: number | null) =>
      request<InterviewDetail>(`/interviews/${id}/skip`, json('POST', { turnId, responseSeconds })),
    studyGuide: (id: number, questionId: number) =>
      request<StudyGuide>(`/interviews/${id}/questions/${questionId}/study-guide`, { method: 'POST' }),
    followUpStudyGuide: (id: number, turnId: number) =>
      request<StudyGuide>(`/interviews/${id}/turns/${turnId}/study-guide`, { method: 'POST' }),
    /** Runs the editor's code against a coding problem's examples (the Run button); nothing is stored. */
    runTests: (id: number, questionId: number, code: CodeSubmission) =>
      request<RunResult>(`/interviews/${id}/questions/${questionId}/run`, json('POST', code)),
    end: (id: number) => request<InterviewDetail>(`/interviews/${id}/end`, { method: 'POST' }),
    remove: (id: number) => request<void>(`/interviews/${id}`, { method: 'DELETE' }),
    resumeUrl: (id: number) => `/api/interviews/${id}/resume`,
  },
};

export const modeLabel = (m: InterviewMode) => (m === 'PANEL' ? 'Panel' : 'One-on-one');

const ROUND_TYPE_LABELS: Record<RoundType, string> = { STANDARD: 'Standard', CODING: 'Coding', SYSTEM_DESIGN: 'System Design' };
export const roundTypeLabel = (t: RoundType) => ROUND_TYPE_LABELS[t];

export const formatDate = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }) : '—';

/** 75 → "1:15", 3725 → "1:02:05". */
export const formatClock = (seconds: number) => {
  const s = Math.max(0, Math.floor(seconds));
  const mm = String(Math.floor((s % 3600) / 60)).padStart(s >= 3600 ? 2 : 1, '0');
  const ss = String(s % 60).padStart(2, '0');
  return s >= 3600 ? `${Math.floor(s / 3600)}:${mm}:${ss}` : `${mm}:${ss}`;
};

/** 75 → "1m 15s", 3725 → "1h 2m", 40 → "40s". */
export const formatDuration = (seconds: number | null | undefined) => {
  if (seconds == null) return '—';
  const s = Math.round(seconds);
  if (s < 60) return `${s}s`;
  if (s < 3600) return `${Math.floor(s / 60)}m ${s % 60}s`;
  return `${Math.floor(s / 3600)}h ${Math.floor((s % 3600) / 60)}m`;
};

/** Colour band for a score out of `max`. */
export const scoreBand = (score: number | null, max: number) => {
  if (score === null) return '';
  const pct = score / max;
  return pct >= 0.7 ? 'good' : pct >= 0.5 ? 'ok' : 'low';
};

/** Mantine colour for a score out of `max`: teal ≥ 70%, orange ≥ 50%, red below, gray when there is no score. */
export const scoreColor = (score: number | null, max: number) => {
  const band = scoreBand(score, max);
  return band === 'good' ? 'teal' : band === 'ok' ? 'orange' : band === 'low' ? 'red' : 'gray';
};
