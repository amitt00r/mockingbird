import type { DesignPhase, PhaseInfo, Turn } from './types';

/** How far a system design problem is through one phase. */
export interface PhaseProgress extends PhaseInfo {
  /** Seconds spent in the phase so far (wall clock, as the backend's DesignFlow counts it). */
  seconds: number;
  state: 'done' | 'current' | 'upcoming';
  /** Over its budget; past 1.5× the backend moves the problem on itself. */
  over: boolean;
}

/**
 * Each phase's time for one problem's turns (its main question then its follow-ups, in order): a phase runs from
 * its first turn until the next phase's first turn, the current one until `now`. Turns without a phase count as
 * the scope phase, as on the backend.
 */
export function phaseProgress(phases: PhaseInfo[], turns: Turn[], now: number): PhaseProgress[] {
  const starts = new Map<DesignPhase, number>();
  for (const t of turns) {
    const phase = t.phase ?? 'SCOPE';
    if (!starts.has(phase)) starts.set(phase, Date.parse(t.askedAt));
  }
  const current = turns.length === 0 ? phases[0]?.phase : (turns[turns.length - 1].phase ?? 'SCOPE');
  const currentIndex = phases.findIndex((p) => p.phase === current);
  return phases.map((p, i) => {
    const start = starts.get(p.phase);
    const next = phases.slice(i + 1).map((n) => starts.get(n.phase)).find((s) => s !== undefined);
    const end = i === currentIndex ? now : next ?? now;
    const seconds = start === undefined || i > currentIndex ? 0 : Math.max(0, Math.round((end - start) / 1000));
    return {
      ...p,
      seconds,
      state: i < currentIndex ? 'done' : i === currentIndex ? 'current' : 'upcoming',
      over: seconds > p.budgetMinutes * 60,
    };
  });
}
