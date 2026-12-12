import type { RoundType } from './types';
/**
 * The dictation test (`components/DictationTestModal`): sentences to read aloud (coding and system design talk, each
 * dictated with that round's vocabulary for Whisper) and silences to keep, each scored
 * word by word against what dictation wrote, and the rule for when a step is finished. Pure, so it needs no
 * microphone or speech service.
 */

export interface TestStep {
  title: string;
  instruction: string;
  /** What to read out. Absent for a silent step. */
  text?: string;
  /** A silent step lasts this long. */
  silentSeconds?: number;
  /** The kind of interview talk this is: Whisper is told that kind's words for it, as in that round. */
  talk?: RoundType;
}

export const TEST_STEPS: TestStep[] = [
  { title: 'Warm-up', instruction: 'Read at your normal pace.', talk: 'CODING',
    text: 'I would use a hash map to count how often each character appears.' },
  { title: 'Silence', instruction: 'Say nothing. Sit still and breathe normally.', silentSeconds: 8 },
  { title: 'Algorithms', instruction: 'Read as if explaining your approach.', talk: 'CODING',
    text: 'Run Dijkstra with a min-heap, or Bellman-Ford if the weights can be negative.' },
  { title: 'Graphs', instruction: 'Read as if explaining your approach.', talk: 'CODING',
    text: "Do a topological sort with Kahn's algorithm, using the in-degree of each node." },
  { title: 'Data structures', instruction: 'Read as if explaining your approach.', talk: 'CODING',
    text: 'Keep a monotonic deque for the sliding window, and a trie for the prefixes.' },
  { title: 'Complexity', instruction: 'Say it as you would in an interview.', talk: 'CODING',
    text: 'Memoization makes it O of n squared, and sorting first gives O of n log n.' },
  { title: 'Python and Java', instruction: 'Read as if talking through your code.', talk: 'CODING',
    text: "In Python I'd use a defaultdict and heapq, and in Java Integer.MAX_VALUE." },
  { title: 'Keyboard noise', instruction: 'Stay silent, but type on your keyboard or tap the desk.', silentSeconds: 8 },
  { title: 'Numbers', instruction: 'Say the numbers as you normally would.', talk: 'SYSTEM_DESIGN',
    text: 'We expect 50,000 requests per second and keep 3 replicas in each of 2 regions.' },
  { title: 'Scaling', instruction: 'Read as if presenting your design.', talk: 'SYSTEM_DESIGN',
    text: 'Use consistent hashing with virtual nodes, and send reads to a read replica.' },
  { title: 'Reliability', instruction: 'Read as if presenting your design.', talk: 'SYSTEM_DESIGN',
    text: 'Make the endpoint idempotent with an idempotency key, and retry with exponential backoff and jitter.' },
  { title: 'Feeds and maps', instruction: 'Read as if presenting your design.', talk: 'SYSTEM_DESIGN',
    text: 'Fan-out on write suits most users, and nearby drivers are found with a geohash or a quadtree.' },
  { title: 'Storage', instruction: 'Pause for a couple of seconds after the first sentence.', talk: 'SYSTEM_DESIGN',
    text: 'The engine is an LSM tree with a write-ahead log. Then we count visitors with HyperLogLog.' },
  { title: 'Asking Nikolai', instruction: 'Read as if asking Nikolai.',
    text: 'Nikolai, start a system design interview at Google for a senior backend role.' },
];

/** Word accuracy (0-1) a spoken step needs to pass. */
export const PASS_ACCURACY = 0.9;
/** After the last word of the sentence is heard, this much quiet ends the step. */
export const DONE_QUIET_MS = 1200;
/** Without reaching the end of the sentence, this much quiet after some words ends the step anyway. */
export const GIVE_UP_QUIET_MS = 5000;

// --- Normalising --------------------------------------------------------------------------------------------------

const ONES = ['zero', 'one', 'two', 'three', 'four', 'five', 'six', 'seven', 'eight', 'nine', 'ten', 'eleven',
  'twelve', 'thirteen', 'fourteen', 'fifteen', 'sixteen', 'seventeen', 'eighteen', 'nineteen'];
const TENS = ['', '', 'twenty', 'thirty', 'forty', 'fifty', 'sixty', 'seventy', 'eighty', 'ninety'];
const SCALES: [number, string][] = [[1_000_000_000, 'billion'], [1_000_000, 'million'], [1_000, 'thousand']];

/** A whole number in words: 50000 → "fifty thousand". */
export function numberWords(n: number): string {
  if (n < 20) return ONES[n];
  if (n < 100) return TENS[Math.floor(n / 10)] + (n % 10 ? ` ${ONES[n % 10]}` : '');
  if (n < 1000) return `${ONES[Math.floor(n / 100)]} hundred` + (n % 100 ? ` ${numberWords(n % 100)}` : '');
  for (const [size, name] of SCALES) {
    if (n >= size) return `${numberWords(Math.floor(n / size))} ${name}` + (n % size ? ` ${numberWords(n % size)}` : '');
  }
  return String(n);
}

/**
 * Words to compare: lower case, without punctuation, numbers spelled out (one service writes "50,000", another
 * "fifty thousand"), hyphens as spaces, curly apostrophes straightened.
 */
export function normaliseWords(text: string): string[] {
  return text
    .toLowerCase()
    .replace(/[’‘]/g, "'")
    .replace(/(\d),(?=\d{3})/g, '$1')
    // Complexity as written or said: "O(n²)", "O(n^2)" and "O of n squared" all read the same.
    .replace(/\bo\s*\(/g, 'o of ')
    .replace(/(\^\s*2|²)/g, ' squared ')
    .replace(/ⁿ/g, ' to the n ')
    .replace(/\+/g, ' plus ')
    .replace(/·/g, ' times ')
    .replace(/%/g, ' percent ')
    .replace(/(\d+)\.(\d+)/g, (_, whole: string, part: string) =>
      `${whole} point ${[...part].map((d) => ONES[Number(d)]).join(' ')}`)
    .replace(/\d+/g, (d) => (d.length > 12 ? d : ` ${numberWords(Number(d))} `))
    .replace(/[^a-z0-9' ]+/g, ' ')
    .split(/\s+/)
    .map((w) => w.replace(/^'+|'+$/g, ''))
    .filter(Boolean);
}

// --- Scoring ------------------------------------------------------------------------------------------------------

/** One word dictation wrote: as read, misheard (`wrong`, with what was said) or not said at all (`extra`). */
export interface HeardWord {
  word: string;
  kind: 'ok' | 'wrong' | 'extra';
  expected?: string;
}

export interface Alignment {
  heard: HeardWord[];
  /** Words read out that dictation left out. */
  missing: string[];
  errors: number;
  /** Whether the sentence's last word was heard (matched or misheard), i.e. the reader got to the end. */
  reachedEnd: boolean;
}

/** Lines what was written up with what was read: the fewest substitutions, insertions and deletions (WER). */
export function alignWords(expected: string[], heard: string[]): Alignment {
  const rows = expected.length + 1;
  const cols = heard.length + 1;
  const cost = Array.from({ length: rows }, (_, i) => Array.from({ length: cols }, (_, j) => (i === 0 ? j : j === 0 ? i : 0)));
  for (let i = 1; i < rows; i++) {
    for (let j = 1; j < cols; j++) {
      const same = expected[i - 1] === heard[j - 1] ? 0 : 1;
      cost[i][j] = Math.min(cost[i - 1][j - 1] + same, cost[i - 1][j] + 1, cost[i][j - 1] + 1);
    }
  }
  const words: HeardWord[] = [];
  const missing: string[] = [];
  let reachedEnd = false;
  let i = expected.length;
  let j = heard.length;
  while (i > 0 || j > 0) {
    if (i > 0 && j > 0 && cost[i][j] === cost[i - 1][j - 1] + (expected[i - 1] === heard[j - 1] ? 0 : 1)) {
      if (i === expected.length) reachedEnd = true;
      words.unshift(expected[i - 1] === heard[j - 1]
        ? { word: heard[j - 1], kind: 'ok' }
        : { word: heard[j - 1], kind: 'wrong', expected: expected[i - 1] });
      i--;
      j--;
    } else if (j > 0 && cost[i][j] === cost[i][j - 1] + 1) {
      words.unshift({ word: heard[j - 1], kind: 'extra' });
      j--;
    } else {
      missing.unshift(expected[i - 1]);
      i--;
    }
  }
  return { heard: words, missing, errors: cost[expected.length][heard.length], reachedEnd };
}

export interface StepScore {
  /** 0-1 for a spoken step; null for a silent one. */
  accuracy: number | null;
  /** Mistakes: wrong, missing and extra words; for a silent step, every word written. */
  errors: number;
  passed: boolean;
  alignment: Alignment;
}

export function scoreStep(step: TestStep, transcript: string): StepScore {
  const expected = normaliseWords(step.text ?? '');
  const alignment = alignWords(expected, normaliseWords(transcript));
  if (!step.text) return { accuracy: null, errors: alignment.errors, passed: alignment.errors === 0, alignment };
  const accuracy = Math.max(0, 1 - alignment.errors / expected.length);
  return { accuracy, errors: alignment.errors, passed: accuracy >= PASS_ACCURACY, alignment };
}

/**
 * Whether a spoken step is finished: dictation has written the sentence's last word and nothing has been heard for
 * a moment, or it wrote something and then nothing for a while (the reader skipped or stopped).
 */
export function spokenStepDone(step: TestStep, transcript: string, quietMs: number): boolean {
  if (!step.text || !transcript.trim()) return false;
  if (quietMs >= GIVE_UP_QUIET_MS) return true;
  return quietMs >= DONE_QUIET_MS && scoreStep(step, transcript).alignment.reachedEnd;
}

export interface TestSummary {
  /** Words right across the spoken steps done; null before any. */
  accuracy: number | null;
  passed: number;
  done: number;
  /** Words written during the silent steps. */
  madeUpWords: number;
}

export function summarise(transcripts: (string | undefined)[]): TestSummary {
  let words = 0;
  let errors = 0;
  const summary: TestSummary = { accuracy: null, passed: 0, done: 0, madeUpWords: 0 };
  TEST_STEPS.forEach((step, i) => {
    const transcript = transcripts[i];
    if (transcript === undefined) return;
    const score = scoreStep(step, transcript);
    summary.done++;
    if (score.passed) summary.passed++;
    if (step.text) {
      words += normaliseWords(step.text).length;
      errors += score.errors;
    } else {
      summary.madeUpWords += score.errors;
    }
  });
  summary.accuracy = words ? Math.max(0, 1 - errors / words) : null;
  return summary;
}

export const percent = (fraction: number) => `${Math.round(fraction * 100)}%`;
