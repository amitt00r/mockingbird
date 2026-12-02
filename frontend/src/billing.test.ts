import { describe, expect, it } from 'vitest';
import { axisTicks, dayTotal, formatDay, formatTokens, share } from './billing';

describe('billing helpers', () => {
  it('formats token counts compactly', () => {
    expect(formatTokens(0)).toBe('0');
    expect(formatTokens(950)).toBe('950');
    expect(formatTokens(1_234)).toBe('1.23k');
    expect(formatTokens(12_345)).toBe('12.3k');
    expect(formatTokens(4_560_000)).toBe('4.56M');
    expect(formatTokens(45_000_000)).toBe('45M');
  });

  it('picks nice axis steps that cover the maximum', () => {
    expect(axisTicks(0)).toEqual([0]);
    expect(axisTicks(100)).toEqual([0, 25, 50, 75, 100]);
    expect(axisTicks(130_000)).toEqual([0, 50_000, 100_000, 150_000, 200_000]);
    const ticks = axisTicks(7_300);
    expect(ticks.at(-1)).toBeGreaterThanOrEqual(7_300);
  });

  it('sums the chosen series of a day', () => {
    const d = { date: '2026-12-01', interviews: 10, nikolai: 5, other: 1, calls: 3 };
    expect(dayTotal(d, ['interviews', 'nikolai', 'other'])).toBe(16);
    expect(dayTotal(d, ['nikolai'])).toBe(5);
  });

  it('reads dates as calendar days and shows shares', () => {
    expect(formatDay('2026-12-01')).toContain('1');
    expect(share(1, 1000)).toBe('<1%');
    expect(share(0, 10)).toBe('0%');
    expect(share(42, 100)).toBe('42%');
  });
});
