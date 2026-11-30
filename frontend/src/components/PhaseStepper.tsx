import { Badge, Group, Tooltip } from '@mantine/core';
import { useEffect, useState } from 'react';
import { formatClock } from '../api';
import { phaseProgress } from '../designPhases';
import type { PhaseInfo, Turn } from '../types';

/**
 * A system design problem's four phases in the room header: done, current (with its clock against its share of
 * the time) and upcoming. The current phase turns orange once over its budget. Ticks on its own.
 */
export default function PhaseStepper({ phases, turns, frozen }: {
  phases: PhaseInfo[];
  /** The current problem's turns: its main question, then its follow-ups. */
  turns: Turn[];
  /** Stop the clock (e.g. while an answer is being scored). */
  frozen: boolean;
}) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (frozen) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [frozen]);

  const progress = phaseProgress(phases, turns, now);
  return (
    <Group gap={6} wrap="nowrap" aria-label="Design phases">
      {progress.map((p, i) => (
        <Tooltip key={p.phase} label={`About ${p.budgetMinutes} minutes`}>
          <Badge size="lg" tt="none" className="tabular"
            variant={p.state === 'current' ? 'filled' : p.state === 'done' ? 'light' : 'outline'}
            color={p.state === 'current' && p.over ? 'orange' : p.state === 'upcoming' ? 'gray' : undefined}
            aria-current={p.state === 'current' ? 'step' : undefined}>
            {i + 1}. {p.label}
            {p.state === 'current' && ` · ${formatClock(p.seconds)} / ${p.budgetMinutes}m`}
            {p.state === 'done' && ` · ${formatClock(p.seconds)}`}
          </Badge>
        </Tooltip>
      ))}
    </Group>
  );
}
