import { Badge } from '@mantine/core';
import { scoreColor } from '../api';
import type { QuestionStatus } from '../types';

/**
 * "7/10" in the score's colour for an answered question, otherwise its status. `label` prefixes the score
 * (e.g. "Answer 7/10").
 */
export function ScoreBadge({ status, score, label }: { status: QuestionStatus; score: number | null; label?: string }) {
  if (status === 'ANSWERED' && score !== null) {
    return (
      <Badge color={scoreColor(score, 10)} variant="light" size="lg" className="tabular">
        {label ? `${label} ` : ''}{score}/10
      </Badge>
    );
  }
  const [statusLabel, color] = {
    ANSWERED: ['Answered', 'gray'],
    SKIPPED: ['Skipped', 'orange'],
    CURRENT: ['In progress', 'indigo'],
    NOT_ATTEMPTED: ['Not attempted', 'gray'],
  }[status];
  return <Badge color={color} variant="outline" size="lg">{statusLabel}</Badge>;
}
