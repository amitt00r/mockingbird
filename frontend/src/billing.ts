import type { AiAction, DayUsage, UsageSource } from './types';

/** 950 → "950", 12_345 → "12.3k", 4_560_000 → "4.56M". */
export function formatTokens(n: number): string {
  if (n < 1000) return String(n);
  if (n < 1_000_000) return `${trim(n / 1000, n < 10_000 ? 2 : 1)}k`;
  if (n < 1_000_000_000) return `${trim(n / 1_000_000, n < 10_000_000 ? 2 : 1)}M`;
  return `${trim(n / 1_000_000_000, 2)}B`;
}

const trim = (v: number, digits: number) => String(Number(v.toFixed(digits)));

/** The series of the per-day chart, in their fixed colour order. */
export const DAY_SERIES = [
  { key: 'interviews', label: 'Interviews' },
  { key: 'nikolai', label: 'Nikolai' },
  { key: 'other', label: 'Write-ups & resumes' },
] as const satisfies readonly { key: keyof DayUsage; label: string }[];

export type DaySeriesKey = (typeof DAY_SERIES)[number]['key'];

export const SOURCE_LABELS: Record<UsageSource, string> = {
  INTERVIEW: 'Interviews',
  NIKOLAI: 'Nikolai',
  PROBLEM_CATALOG: 'Problem write-ups',
  RESUME: 'Reading resumes',
  OTHER: 'Other',
};

export const ACTION_LABELS: Record<AiAction, string> = {
  CHOOSE_PANEL: 'Choosing the panel',
  ASSISTANT_CHAT: 'Nikolai chat',
  EVALUATE_ANSWER: 'Scoring answers',
  PLAN_QUESTIONS: 'Planning questions',
  EVALUATE_INTERVIEW: 'Final evaluation',
  WRITE_STUDY_GUIDE: 'Ask Nikolai study guides',
  WRITE_CODING_PROBLEMS: 'Writing problems',
  READ_RESUME: 'Reading resumes',
  LIST_SPEECH_TERMS: 'Resume terms for dictation',
};

/** A "nice" axis maximum at or above `max` (1, 2, 2.5 or 5 × a power of ten) and its 4 even steps. */
export function axisTicks(max: number): number[] {
  if (max <= 0) return [0];
  const raw = max / 4;
  const power = 10 ** Math.floor(Math.log10(raw));
  const step = [1, 2, 2.5, 5, 10].map((m) => m * power).find((s) => s >= raw) ?? 10 * power;
  return [0, 1, 2, 3, 4].map((i) => i * step);
}

/** The total of the chosen series for a day. */
export const dayTotal = (d: DayUsage, keys: readonly DaySeriesKey[]) => keys.reduce((sum, k) => sum + d[k], 0);

/** "2026-12-01" → "Dec 1", read as a calendar date (no time-zone shift). */
export function formatDay(date: string, withWeekday = false): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString(undefined,
    withWeekday ? { weekday: 'short', month: 'short', day: 'numeric' } : { month: 'short', day: 'numeric' });
}

/** Share of `part` in `whole` as "42%" ("<1%" for tiny shares, "0%" for none). */
export function share(part: number, whole: number): string {
  if (whole <= 0 || part <= 0) return '0%';
  const pct = (part / whole) * 100;
  return pct < 1 ? '<1%' : `${Math.round(pct)}%`;
}
