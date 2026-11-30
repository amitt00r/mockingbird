import { describe, expect, it } from 'vitest';
import { phaseProgress } from './designPhases';
import type { PhaseInfo, Turn } from './types';

const PHASES: PhaseInfo[] = [
  { phase: 'SCOPE', label: 'Scope', budgetMinutes: 7 },
  { phase: 'HIGH_LEVEL', label: 'High-level design', budgetMinutes: 13 },
  { phase: 'DEEP_DIVE', label: 'Deep dive', budgetMinutes: 20 },
  { phase: 'WRAP_UP', label: 'Wrap-up', budgetMinutes: 5 },
];
const T0 = Date.parse('2026-11-30T10:00:00Z');

function turn(minute: number, phase: Turn['phase']): Turn {
  return { askedAt: new Date(T0 + minute * 60_000).toISOString(), phase } as Turn;
}

describe('phaseProgress', () => {
  it('times finished phases between their first turns and the current one until now', () => {
    const turns = [turn(0, 'SCOPE'), turn(4, 'SCOPE'), turn(8, 'HIGH_LEVEL'), turn(15, 'HIGH_LEVEL')];
    const progress = phaseProgress(PHASES, turns, T0 + 23 * 60_000);
    expect(progress.map((p) => p.state)).toEqual(['done', 'current', 'upcoming', 'upcoming']);
    expect(progress.map((p) => p.seconds)).toEqual([8 * 60, 15 * 60, 0, 0]);
    expect(progress.map((p) => p.over)).toEqual([true, true, false, false]);
  });

  it('treats a turn without a phase as the scope phase', () => {
    const progress = phaseProgress(PHASES, [turn(0, null)], T0 + 60_000);
    expect(progress[0]).toMatchObject({ state: 'current', seconds: 60, over: false });
  });
});
