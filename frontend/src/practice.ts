/** Practice questions on the reference pages (Problems → Cheat sheet / Back-of-the-envelope estimation): the types and what is kept. */

/** One question and its solution. `id` keys the saved progress, so keep it when rewording a question. */
export interface PracticeQuestion {
  id: string;
  /** A short name shown above the question; it must not give the answer away. */
  title: string;
  question: string;
  /** Python shown under the question. */
  code?: string;
  solution: {
    /** The answer in one line. */
    answer: string;
    /** How to get there, one step per line. */
    steps: string[];
    /** What to remember from it. */
    takeaway: string;
  };
}

/** How the user marked their own answer. */
export type Mark = 'RIGHT' | 'WRONG';

/** What the user has done on one question: their answer as typed, whether they saw the solution, and their mark. */
export interface PracticeEntry {
  answer: string;
  revealed: boolean;
  mark: Mark | null;
}

/** Progress by question id; a question never touched has no entry. */
export type PracticeProgress = Record<string, PracticeEntry>;

/** A question not started; also what **Try again** resets one to. */
export const NO_ENTRY: PracticeEntry = { answer: '', revealed: false, mark: null };

/** The localStorage key of one page's questions, e.g. "practice:big-o". */
const storageKey = (setId: string) => `practice:${setId}`;

/** The saved progress of a set (per browser); anything unreadable starts afresh. */
export function loadPractice(setId: string): PracticeProgress {
  try {
    const saved: unknown = JSON.parse(localStorage.getItem(storageKey(setId)) ?? '{}');
    if (!saved || typeof saved !== 'object' || Array.isArray(saved)) return {};
    // Checked field by field: localStorage can hold an older shape or be edited by hand.
    return Object.fromEntries(Object.entries(saved).flatMap(([id, e]) => (e && typeof e === 'object' ? [[id, {
      answer: typeof e.answer === 'string' ? e.answer : '',
      revealed: e.revealed === true,
      mark: e.mark === 'RIGHT' || e.mark === 'WRONG' ? e.mark as Mark : null,
    }]] : [])));
  } catch {
    return {};
  }
}

/** Saves the whole set's progress; called on every change, so closing the popup loses nothing. */
export function savePractice(setId: string, progress: PracticeProgress) {
  localStorage.setItem(storageKey(setId), JSON.stringify(progress));
}

/** How many questions are marked, and how many of those right. Seen but unmarked ones don't count as done. */
export function practiceScore(questions: PracticeQuestion[], progress: PracticeProgress) {
  const marks = questions.map((q) => progress[q.id]?.mark ?? null);
  return { right: marks.filter((m) => m === 'RIGHT').length, marked: marks.filter((m) => m !== null).length };
}

/** Clears the questions marked wrong, so they are asked again; the rest stays. */
export function withoutMissed(progress: PracticeProgress): PracticeProgress {
  return Object.fromEntries(Object.entries(progress).filter(([, e]) => e.mark !== 'WRONG'));
}
