import { describe, expect, it } from 'vitest';
import { BIG_O_PRACTICE, factorial, formatOps, tierOf } from './bigO';
import { AVAILABILITY, ESTIMATION_PRACTICE, formatLatency, latencyPosition } from './estimation';
import { loadPractice, practiceScore, savePractice, withoutMissed } from './practice';

/** The reference pages' data and helpers; the pages themselves are tested in ProblemsPage.test.tsx. */
describe('reference pages', () => {
  it('has ten practice questions each, with distinct ids', () => {
    for (const set of [BIG_O_PRACTICE, ESTIMATION_PRACTICE]) {
      expect(set).toHaveLength(10);
      expect(new Set(set.map((q) => q.id)).size).toBe(10);
    }
  });

  it('works out factorials between whole numbers too', () => {
    expect(factorial(5)).toBeCloseTo(120, 2);
    expect(factorial(1)).toBeCloseTo(1, 4);
    expect(factorial(4.5)).toBeCloseTo(52.34, 1);
  });

  it('formats operation counts and times', () => {
    expect(formatOps(9965.8)).toBe('9,966');
    expect(formatOps(1e6)).toBe('10⁶');
    expect(formatOps(3628800)).toBe('3.6 × 10⁶');
    expect(formatOps(2 ** 1000)).toBe('1.1 × 10³⁰¹');
    expect([formatLatency(100), formatLatency(500_000), formatLatency(150_000_000)]).toEqual(['100 ns', '500 µs', '150 ms']);
    expect(latencyPosition(1e9)).toBeCloseTo(100);
  });

  it('allows the downtime each availability target really leaves', () => {
    const seconds = { ms: 0.001, s: 1, min: 60, hours: 3600, days: 86400 };
    const year = 365.25 * 86400;
    const periods = { day: 86400, week: 7 * 86400, month: year / 12, year };
    for (const row of AVAILABILITY) {
      const down = 1 - parseFloat(row.target) / 100;
      for (const [period, length] of Object.entries(periods)) {
        const [value, unit] = row[period as keyof typeof periods].split(' ');
        const shown = Number(value) * seconds[unit as keyof typeof seconds];
        expect(shown / (down * length), `${row.target} per ${period}`).toBeCloseTo(1, 1);
      }
    }
  });

  it('rates complexities', () => {
    expect(['O(log n)', 'O(n)', 'O(n log n)', 'O(n²)'].map(tierOf)).toEqual(['fast', 'fair', 'fair', 'slow']);
  });

  it('keeps practice progress, and starts afresh when it is unreadable', () => {
    // one right, one wrong, the rest untouched
    const done = { pairs: { answer: 'n^2', revealed: true, mark: 'RIGHT' as const },
      window: { answer: '', revealed: true, mark: 'WRONG' as const } };
    savePractice('t', done);
    expect(loadPractice('t')).toEqual(done);
    expect(practiceScore(BIG_O_PRACTICE, done)).toEqual({ right: 1, marked: 2 });
    expect(Object.keys(withoutMissed(done))).toEqual(['pairs']);
    localStorage.setItem('practice:t', '{oops');
    expect(loadPractice('t')).toEqual({});
  });
});
