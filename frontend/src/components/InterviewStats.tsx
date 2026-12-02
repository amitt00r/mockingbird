import { Paper, SimpleGrid, Text } from '@mantine/core';
import { formatDuration, scoreColor } from '../api';
import type { InterviewSummary } from '../types';

/** The overall tiles over finished interviews (completed and abandoned): at the top of the Dashboard. */
export function InterviewStats({ interviews }: { interviews: InterviewSummary[] }) {
  const completed = interviews.filter((i) => i.status === 'COMPLETED');
  const scores = completed.map((i) => i.overallScore ?? 0);
  const average = scores.length ? Math.round(scores.reduce((a, b) => a + b, 0) / scores.length) : null;
  const best = scores.length ? Math.max(...scores) : null;
  const practice = interviews.reduce((sum, i) => sum + i.answeringSeconds, 0);
  const attempted = interviews.reduce((sum, i) => sum + i.attemptedQuestions, 0);
  return (
    <SimpleGrid cols={{ base: 2, sm: 3, lg: 5 }} spacing="md">
      <Stat label="Completed" value={String(completed.length)} hint={`${interviews.length} total`} />
      <Stat label="Average score" value={average === null ? '—' : String(average)} color={scoreColor(average, 100)} />
      <Stat label="Best score" value={best === null ? '—' : String(best)} color={scoreColor(best, 100)} />
      <Stat label="Questions attempted" value={String(attempted)} />
      <Stat label="Time answering" value={practice ? formatDuration(practice) : '—'} />
    </SimpleGrid>
  );
}

export function Stat({ label, value, hint, color }: { label: string; value: string; hint?: string; color?: string }) {
  return (
    <Paper withBorder p="md">
      <Text size="xs" c="dimmed" tt="uppercase" fw={700}>{label}</Text>
      <Text fz={28} fw={700} c={color && color !== 'gray' ? color : undefined} className="tabular">{value}</Text>
      {hint && <Text size="xs" c="dimmed">{hint}</Text>}
    </Paper>
  );
}
