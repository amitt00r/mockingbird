// Mirrors the backend DTOs in com.mockinterviewer.*.*Dtos.

export type RoundType = 'STANDARD' | 'CODING' | 'SYSTEM_DESIGN';

/** The four steps of a system design problem, in order (backend DesignPhase). */
export type DesignPhase = 'SCOPE' | 'HIGH_LEVEL' | 'DEEP_DIVE' | 'WRAP_UP';

/** A step each main question of a round goes through, with its share of the time. */
export interface PhaseInfo {
  phase: DesignPhase;
  label: string;
  budgetMinutes: number;
}

/** A round type and its format, from GET /api/round-types (backend RoundTypeController); the start form reads these. */
export interface RoundTypeInfo {
  type: RoundType;
  label: string;
  /** One sentence for the candidate on how the round runs. */
  summary: string;
  /** What one main question is called, e.g. "problem", and its plural. */
  unit: string;
  units: string;
  minQuestions: number;
  maxQuestions: number;
  defaultQuestions: number;
  /** The time one main question is given, so a round of n questions takes n × this. */
  minutesPerQuestion: number;
  /** The AI decides how many follow-ups a question gets. */
  openEndedFollowUps: boolean;
  /** CATALOG: problems come from a catalog (the candidate may choose them) and the round description doesn't shape them. */
  planning: 'AI' | 'CATALOG';
  /** Topic catalog categories to suggest; empty means all. */
  topicCategories: string[];
  /** When not empty, the only focus topics worth suggesting (those the type's catalog covers well). */
  topics: string[];
  /** The steps each main question goes through (system design); empty otherwise. */
  phases: PhaseInfo[];
}

export type InterviewMode = 'ONE_ON_ONE' | 'PANEL';
export type InterviewStatus = 'IN_PROGRESS' | 'COMPLETED' | 'ABANDONED';

export interface Company {
  id: number;
  name: string;
  industry: string | null;
  description: string | null;
  interviewFocus: string | null;
  logoUrl: string | null;
  interviewerCount: number;
}

export type CompanyInput = Omit<Company, 'id' | 'interviewerCount'>;

export interface Interviewer {
  id: number;
  name: string;
  title: string | null;
  yearsOfExperience: number;
  expertise: string | null;
  background: string | null;
  voice: string | null;
  photoUrl: string | null;
  companyId: number;
  companyName: string;
}

export interface InterviewerInput {
  name: string;
  title: string;
  yearsOfExperience: number;
  expertise: string;
  background: string;
  voice: string;
  companyId: number;
}

export interface InterviewerRef {
  id: number;
  name: string;
  title: string | null;
  yearsOfExperience: number;
  voice: string | null;
  photoUrl: string | null;
}

/** Languages the room's code editor supports. */
export type CodeLanguage = 'JAVA' | 'PYTHON' | 'SQL';

/** Types a coding problem's signature may use (backend `AiOutputs.ValueType`). */
export type ValueType = 'VOID' | 'INT' | 'LONG' | 'DOUBLE' | 'BOOLEAN' | 'CHAR' | 'STRING' | 'INT_ARRAY' | 'LONG_ARRAY'
  | 'DOUBLE_ARRAY' | 'BOOLEAN_ARRAY' | 'CHAR_ARRAY' | 'STRING_ARRAY' | 'INT_MATRIX' | 'CHAR_MATRIX' | 'STRING_MATRIX'
  | 'INT_LIST' | 'STRING_LIST' | 'INT_LIST_LIST' | 'STRING_LIST_LIST' | 'TREE_NODE' | 'LIST_NODE' | 'GRAPH_NODE'
  | 'TREE_NODE_LIST' | 'LIST_NODE_ARRAY';

export type DiagramKind = 'NONE' | 'BINARY_TREE' | 'LINKED_LIST' | 'ARRAY' | 'GRID' | 'GRAPH' | 'BARS' | 'INTERVALS'
  | 'POINTS' | 'TRIANGLE' | 'NARY_TREE';

/** A diagram as data (JSON in `data`, shaped by `kind`); the browser draws it. */
export interface Diagram {
  kind: DiagramKind;
  data: string;
}

export interface ProblemExample {
  input: string;
  output: string;
  explanation: string;
  diagram: Diagram | null;
}

export interface CodeMethod {
  name: string;
  parameters: { name: string; type: ValueType }[];
  returnType: ValueType;
}

/** The class and methods a coding problem asks for; a method named like the class is its constructor. */
export interface CodeSignature {
  className: string;
  methods: CodeMethod[];
}

/** A coding round's problem, shown beside the code editor (backend `AiOutputs.CodingProblem`). */
export interface CodingProblem {
  topic: string;
  title: string;
  /** What the interviewer says; the rest is on screen. */
  spokenPrompt: string;
  statement: string;
  examples: ProblemExample[];
  constraints: string[];
  signature: CodeSignature;
  language: 'JAVA' | 'PYTHON';
  /** The visible tests (the examples) only; hidden tests and the reference solution stay on the server. */
  tests: ProblemTest[] | null;
  compare: CompareMode | null;
}

export type CompareMode = 'EXACT' | 'ANY_ORDER' | 'ANY_ORDER_DEEP' | 'FLOAT' | 'ROUND_TRIP' | 'NEW_NODES';

/** `input` and `expected` are JSON text (see `AiOutputs.ProblemTest`). */
export interface ProblemTest {
  input: string;
  expected: string;
  hidden: boolean;
}

/** A compile or syntax error; `from`/`to` are offsets into the source, or -1 when only line/column are known. */
export interface CodeDiagnostic {
  line: number;
  column: number;
  from: number;
  to: number;
  message: string;
}

export type RunStatus = 'PASSED' | 'FAILED' | 'COMPILE_ERROR' | 'ERROR' | 'UNAVAILABLE';
export type CaseStatus = 'PASSED' | 'WRONG_ANSWER' | 'ERROR' | 'TIMEOUT' | 'NOT_RUN';

export interface CaseResult {
  index: number;
  hidden: boolean;
  /** As parameter assignments, e.g. `nums = [2,7], target = 9`. */
  input: string;
  expected: string;
  output: string | null;
  status: CaseStatus;
  error: string | null;
  stdout: string | null;
  millis: number | null;
}

/** The Run button's result (`CodeResults.RunResult`). */
export interface RunResult {
  status: RunStatus;
  message: string;
  diagnostics: CodeDiagnostic[];
  cases: CaseResult[];
  passed: number;
  total: number;
}

/** Code submitted with an answer. */
export interface CodeSubmission {
  language: CodeLanguage;
  source: string;
}

/** Submitted code as stored: for a coding problem, also how it did against all its tests when submitted. */
export interface SubmittedCode extends CodeSubmission {
  testsPassed: number | null;
  testsTotal: number | null;
  /** The outcome as told to the interviewer (counts and failing tests, or the compile error); null if not run. */
  testSummary: string | null;
}

export interface Turn {
  id: number;
  sequence: number;
  askedBy: InterviewerRef;
  question: string;
  followUp: boolean;
  answer: string | null;
  skipped: boolean;
  score: number | null;
  feedback: string | null;
  askedAt: string;
  answeredAt: string | null;
  /** Seconds the candidate took on this question; null if not recorded. */
  responseSeconds: number | null;
  /** "Ask Nikolai" model answer and reading list for a follow-up, once requested (null until then). */
  studyGuide: StudyGuide | null;
  /** The interviewer asked for the whiteboard on this question (the room opens it). */
  whiteboardRequested: boolean;
  /** PNG of the whiteboard submitted with the answer; null if the candidate didn't draw. */
  whiteboardUrl: string | null;
  /** The interviewer asked for code in this language (the room opens the code editor); null if not. */
  codeRequested: CodeLanguage | null;
  /** Code submitted with the answer; null if the candidate wrote none. */
  code: SubmittedCode | null;
  /** System design rounds: the phase this question was asked in; null otherwise. */
  phase: DesignPhase | null;
}

/**
 * A system design problem from the catalog. While the interview runs only `slug`, `title`, `prompt` and `topics`
 * are filled; the interviewer's brief (the other lists) comes once it has ended.
 */
export interface DesignProblem {
  slug: string;
  title: string;
  prompt: string;
  topics: string[];
  companies: string[];
  functional: string[];
  outOfScope: string[];
  scale: string[];
  nonFunctional: string[];
  components: string[];
  deepDives: string[];
  pitfalls: string[];
}

/** When the candidate last reached a catalog problem and how it went (score null when not scored). */
export interface LastAttempt {
  at: string;
  status: 'ANSWERED' | 'SKIPPED';
  score: number | null;
  /** Coding problems: the last submitted code's tests. */
  testsPassed?: number | null;
  testsTotal?: number | null;
}

/** A design problem as listed for choosing before a round (GET /api/design-problems): no brief. */
export interface DesignProblemSummary {
  slug: string;
  title: string;
  /** What the system is and what it is known for exercising. */
  description: string;
  /** How the interviewer poses it. */
  prompt: string;
  /** Other names for it ("tinyurl", "whatsapp"), so search finds it by them too. */
  aliases: string[];
  /** Areas it exercises, the main one first (High-Level System Design left out: every problem has it). */
  topics: string[];
  companies: string[];
  lastAttempt: LastAttempt | null;
  /** Any of the candidate's attempts was done well (scored 6/10 or more). */
  solved: boolean;
}

export type Difficulty = 'EASY' | 'MEDIUM' | 'HARD';

/** A coding problem as listed for choosing before a round (GET /api/problems): no write-up, only whether there is one. */
export interface CodingCatalogItem {
  id: number;
  slug: string;
  title: string;
  difficulty: Difficulty;
  kind: 'FUNCTION' | 'DESIGN';
  /** The concepts it exercises, the main one first. */
  concepts: string[];
  companies: string[];
  /** Its statement has been written (GET /api/problems/{id}/statement returns it). */
  written: boolean;
  /** The statement's first paragraph, once written; null before. */
  summary: string | null;
  lastAttempt: LastAttempt | null;
  /** Any of the candidate's attempts solved it (scored 6/10 or more, or passed every test). */
  solved: boolean;
}

/** A system design round's evaluation by phase, and the red flags the interviewers saw. */
export interface DesignReview {
  phases: { phase: DesignPhase; score: number | null; feedback: string | null }[];
  redFlags: string[];
}

/** Fields shared by the list and detail views of an interview. */
interface InterviewBase {
  id: number;
  /** Null only for an interview not yet linked to a candidate (the backend links them on startup). */
  candidateId: number | null;
  candidateName: string;
  targetRole: string | null;
  companyId: number;
  companyName: string;
  mode: InterviewMode;
  status: InterviewStatus;
  overallScore: number | null;
  interviewers: InterviewerRef[];
  startedAt: string;
  completedAt: string | null;
  /** The original interview this reattempt replays; null for an original. */
  retakeOfId: number | null;
  attempt: number;
  /** Sum of the per-question times. */
  answeringSeconds: number;
  /** Wall-clock session length; null while in progress. */
  durationSeconds: number | null;
  /** Main questions answered; follow-ups and skips don't count. */
  attemptedQuestions: number;
  /** Main questions skipped. */
  skippedQuestions: number;
  /** Main questions the interview was set up to ask, introduction included (when it has one). */
  plannedQuestions: number;
  /** Ended (completed or abandoned) with questions to replay, or itself a reattempt. */
  reattemptable: boolean;
  /** Optional name of the round being practised. */
  roundName: string | null;
  /** Topics the round is restricted to, in priority order; empty when Claude chooses the areas. */
  focusTopics: string[];
  /** STANDARD mixes question types; CODING is a DSA round where every main question is solved in the code editor. */
  roundType: RoundType;
  /** Whether the interview opens with the candidate introducing themselves. */
  introduction: boolean;
}

/** Where an interview in progress stands (null once it has ended or before anything is asked). */
export interface CurrentQuestion {
  /** 1-based among the main questions; 0 = the introduction. */
  number: number;
  /** A coding or system design problem's title; null for standard questions, which have none. */
  title: string | null;
  /** The main question's text (a problem's own prompt), never a follow-up's. */
  question: string;
  followUps: number;
}

export interface InterviewSummary extends InterviewBase {
  companyLogoUrl: string | null;
  /** Main questions planned, the introduction left out. */
  mainQuestions: number;
  /** Main questions answered, the introduction left out. */
  answeredMainQuestions: number;
  /** How long the interview is meant to take. */
  plannedMinutes: number;
  currentQuestion: CurrentQuestion | null;
  /**
   * The interview with its reattempts: each main question's best overall score over the completed attempts,
   * averaged (0-100). Null unless two or more attempts are completed; `overallScore` is always this attempt's own.
   */
  scoreAcrossAttempts: number | null;
}

export interface AttemptSummary {
  id: number;
  attempt: number;
  status: InterviewStatus;
  overallScore: number | null;
  startedAt: string;
  completedAt: string | null;
}

export type QuestionStatus = 'ANSWERED' | 'SKIPPED' | 'CURRENT' | 'NOT_ATTEMPTED';

/** A planned main question and how this attempt went on it. */
export interface QuestionResult {
  id: number;
  position: number;
  topic: string | null;
  question: string;
  askedBy: InterviewerRef;
  status: QuestionStatus;
  answer: string | null;
  score: number | null;
  feedback: string | null;
  responseSeconds: number | null;
  followUps: Turn[];
  /** "Ask Nikolai" model answer and reading list for the main question, once requested (null until then). */
  studyGuide: StudyGuide | null;
  /** PNG of the whiteboard submitted with the main answer; null if the candidate didn't draw. */
  whiteboardUrl: string | null;
  /** The question is answered in the code editor, in this language; null if not. */
  codeLanguage: CodeLanguage | null;
  /** Code submitted with the main answer; null if the candidate wrote none. */
  code: SubmittedCode | null;
  /** Coding rounds: the problem shown beside the code editor; null for other questions and older rounds. */
  problem: CodingProblem | null;
  /**
   * How well the whole discussion went (main answer and follow-ups together), 0-10; 0 when skipped, null when not
   * reached, before the interview is scored, and on interviews scored before it existed. The interview's total is
   * the average of the main questions' overall scores (introduction excluded).
   */
  overallScore: number | null;
  /** Why the question got its overall score; null without one. */
  overallFeedback: string | null;
  /** System design rounds: the problem posed (its brief only once the interview has ended); null otherwise. */
  design: DesignProblem | null;
  /** The turn that asked it (null until asked); keys its main answer's tokens in the billing usage. */
  mainTurnId: number | null;
}

export interface StudyTopic {
  topic: string;
  reason: string;
}

/** "Ask Nikolai" coaching for a main question or follow-up of an ended interview. */
export interface StudyGuide {
  modelAnswer: string;
  studyTopics: StudyTopic[];
}

/**
 * How one focus topic went in this attempt. `minScore` / `maxScore` / `lastScore` (0-10) cover every resolved turn
 * on the topic, follow-ups included and skips as 0 (last = most recent); null until something on it is answered or
 * skipped.
 */
export interface TopicResult {
  topic: string;
  questions: number;
  answered: number;
  skipped: number;
  /** The topic's questions' overall scores (0-10, whole discussion, skipped = 0): mean (one decimal), lowest, highest. */
  averageScore: number | null;
  minScore: number | null;
  maxScore: number | null;
}

export interface TopicCategory {
  name: string;
  topics: string[];
}

/** GET /api/topics: suggestions for focus topics, plus the limits the backend enforces. */
export interface TopicCatalog {
  maxTopics: number;
  maxTopicChars: number;
  categories: TopicCategory[];
  /** Shorthand (as a matching key, e.g. "dsa") to its catalog topic. */
  aliases: Record<string, string>;
}

export interface InterviewDetail extends InterviewBase {
  /** Every planned question, in order, with this attempt's status. */
  questions: QuestionResult[];
  jobDescription: string | null;
  turns: Turn[];
  pendingTurnId: number | null;
  resumeFileName: string | null;
  summary: string | null;
  strengths: string[];
  improvements: string[];
  roundDescription: string | null;
  /** One entry per focus topic, in the round's order. */
  topicResults: TopicResult[];
  /** System design rounds, once scored: scores by phase and red flags; null otherwise. */
  designReview: DesignReview | null;
  /** Hands-free answering: seconds of silence before the room submits the answer. */
  answerPauseSeconds: number;
  /** How long the interview is meant to take (main questions × the round type's minutes per question). */
  plannedMinutes: number;
  /**
   * The interview with its reattempts: each main question's best overall score over the completed attempts,
   * averaged (0-100). Null unless two or more attempts are completed; `overallScore` is always this attempt's own.
   */
  scoreAcrossAttempts: number | null;
}

/** A link Nikolai offers under a reply, e.g. to a company he just added. */
export interface NikolaiLink {
  label: string;
  to: string;
}

/** Nikolai's reply to one chat message (backend NikolaiService.ChatReply). */
export interface NikolaiReply {
  conversationId: string;
  reply: string;
  links: NikolaiLink[];
  /** Set when he started an interview or opened a reference page: the app goes there. */
  navigateTo: string | null;
  toolsUsed: string[];
  /** Diagrams he draws on the whiteboard page, in order, while saying each step (backend `BoardDrawing`). */
  drawings: NikolaiBoardDrawing[];
}

/** Anything Nikolai draws: an architecture diagram, a sequence diagram or a flowchart, told apart by `type`. */
export type NikolaiBoardDrawing = NikolaiDrawing | NikolaiSequenceDiagram | NikolaiFlowchart;

/** Nikolai's architecture drawing: steps that appear one after another while he says each one. */
export interface NikolaiDrawing {
  type: 'architecture';
  title: string;
  steps: NikolaiDrawingStep[];
  /** Erase his earlier drawings first (the user's own shapes stay): he changes a diagram by redrawing it whole. */
  clear?: boolean | null;
}

export interface NikolaiDrawingStep {
  say: string;
  nodes: NikolaiNode[] | null;
  edges: NikolaiEdge[] | null;
  groups: NikolaiGroup[] | null;
}

/** A component at a grid cell (columns run left to right); `component` names a Core icon, else it is a box. */
export interface NikolaiNode {
  id: string;
  label: string;
  component: string | null;
  col: number;
  row: number;
}

export interface NikolaiEdge {
  from: string;
  to: string;
  label: string | null;
  dashed: boolean | null;
  both: boolean | null;
  /** Its number in the flow, shown before the label ("1. GET"); arrows outside the flow have none. */
  seq?: number | null;
}

export interface NikolaiGroup {
  label: string;
  nodes: string[];
}

/** A UML sequence diagram (backend `SequenceDiagramDrawing.SequenceDiagram`). */
export interface NikolaiSequenceDiagram {
  type: 'sequence';
  title: string;
  /** Left to right. */
  participants: NikolaiParticipant[];
  steps: NikolaiSequenceStep[];
  /** Number the messages 1, 2, 3. */
  numbered?: boolean | null;
  clear?: boolean | null;
}

export type ParticipantKind = 'actor' | 'service' | 'database' | 'queue' | 'external';

export interface NikolaiParticipant {
  id: string;
  label: string;
  /** Null = service. */
  kind: ParticipantKind | null;
}

export interface NikolaiSequenceStep {
  say: string;
  /** In time order. */
  events: NikolaiSequenceEvent[];
}

/** Exactly one field is set: a message, a note, the start of a fragment, the next section of one (`else`) or its end. */
export interface NikolaiSequenceEvent {
  message?: NikolaiMessage | null;
  note?: { text: string; over: string[] } | null;
  begin?: { kind: FragmentKind; label: string } | null;
  else?: string | null;
  end?: boolean | null;
}

export type MessageStyle = 'call' | 'async' | 'reply';
export type FragmentKind = 'loop' | 'alt' | 'opt' | 'par' | 'critical' | 'break';

export interface NikolaiMessage {
  from: string;
  to: string;
  label: string;
  /** Null = call. */
  style: MessageStyle | null;
}

/** A flowchart (backend `FlowchartDrawing.Flowchart`), laid out by the browser. */
export interface NikolaiFlowchart {
  type: 'flowchart';
  title: string;
  /** Which way the main flow runs; null = down. */
  direction: 'down' | 'right' | null;
  steps: NikolaiFlowStep[];
  clear?: boolean | null;
}

export type FlowShape = 'terminal' | 'process' | 'decision' | 'io' | 'subprocess' | 'data';

export interface NikolaiFlowStep {
  say: string;
  nodes: { id: string; label: string; shape: FlowShape | null }[] | null;
  edges: { from: string; to: string; label: string | null }[] | null;
}

// ---- Billing (AI token usage; mirrors billing/BillingDtos) ----

export type UsageSource = 'INTERVIEW' | 'NIKOLAI' | 'PROBLEM_CATALOG' | 'RESUME' | 'OTHER';
export type AiAction = 'CHOOSE_PANEL' | 'ASSISTANT_CHAT' | 'EVALUATE_ANSWER' | 'PLAN_QUESTIONS'
  | 'EVALUATE_INTERVIEW' | 'WRITE_STUDY_GUIDE' | 'WRITE_CODING_PROBLEMS' | 'READ_RESUME' | 'LIST_SPEECH_TERMS';

/** Summed usage; `totalTokens` is everything sent and received, cached or not. */
export interface UsageTotals {
  calls: number;
  inputTokens: number;
  outputTokens: number;
  cacheReadTokens: number;
  cacheWriteTokens: number;
  totalTokens: number;
}

/** One day's total tokens by what they were for (problem write-ups and untagged calls are `other`). */
export interface DayUsage {
  date: string;
  interviews: number;
  nikolai: number;
  other: number;
  calls: number;
}

export interface ModelUsage { provider: string; model: string; totals: UsageTotals }
export interface ActionUsage { action: AiAction; totals: UsageTotals }
export interface SourceUsage { source: UsageSource; totals: UsageTotals }

/** One interview attempt's usage; `interviewId` null = calls of interviews that never started. */
export interface InterviewUsage {
  interviewId: number | null;
  originalInterviewId: number | null;
  attempt: number | null;
  label: string;
  roundType: RoundType | null;
  deleted: boolean;
  lastUsedAt: string;
  totals: UsageTotals;
}

export interface UsageDashboard {
  from: string;
  to: string;
  totals: UsageTotals;
  days: DayUsage[];
  sources: SourceUsage[];
  models: ModelUsage[];
  actions: ActionUsage[];
  interviews: InterviewUsage[];
  nikolai: { totals: UsageTotals; conversations: number; models: ModelUsage[] };
}

/** One interview attempt's usage; tokens per planned question id and per turn id (JSON object keys). */
export interface InterviewUsageDetail {
  interviewId: number;
  totals: UsageTotals;
  models: ModelUsage[];
  actions: ActionUsage[];
  questionTokens: Record<string, number>;
  turnTokens: Record<string, number>;
}

/** GET /api/progress (backend ProgressDtos): scores by round type and topic over every completed interview. */
export interface ProgressDashboard {
  /** Every round type, practised or not. */
  rounds: RoundProgress[];
}

export interface RoundProgress {
  roundType: RoundType;
  interviews: number;
  /** Mean and best interview total, 0-100; null before the first completed interview. */
  averageScore: number | null;
  bestScore: number | null;
  /** Scored main questions (introduction and unreached ones excluded). */
  questions: number;
  topics: TopicProgress[];
  /** System design only: each phase's mean score over the interviews that reached it. */
  phases: { phase: DesignPhase; averageScore: number | null; reached: number }[];
}

/** One topic's main questions; scores are 0-10 and a skipped question counts as 0. */
export interface TopicProgress {
  topic: string;
  questions: number;
  answered: number;
  skipped: number;
  averageScore: number | null;
  bestScore: number | null;
  latestScore: number | null;
  lastPractised: string | null;
}

/** An enrolled candidate (`CandidateResponse`); every interview belongs to one. */
export interface Candidate {
  id: number;
  name: string;
  resumeFileName: string | null;
  resumeContentType: string | null;
  /** Length of the resume text the AI read from the file. */
  resumeTextChars: number;
  createdAt: string;
  resumeUpdatedAt: string;
  /** When they enrolled their voice, which is optional; null = dictation hears everyone. */
  voiceEnrolledAt: string | null;
  /** Every attempt counted. */
  interviewCount: number;
}
