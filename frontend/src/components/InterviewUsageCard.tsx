import { Badge, Card, Group, Text, Title, Tooltip } from '@mantine/core';
import { ACTION_LABELS, formatTokens } from '../billing';
import type { InterviewUsageDetail } from '../types';
import { ModelTable } from './UsageTables';

/** The report's AI usage for this attempt: total tokens and calls, by activity and by model. */
export function InterviewUsageCard({ usage }: { usage: InterviewUsageDetail }) {
  if (usage.totals.calls === 0) return null;
  return (
    <Card>
      <Group justify="space-between" mb="xs">
        <Title order={4}>Token usage</Title>
        <Text size="sm" c="dimmed">
          <Text span fw={700} c="var(--mantine-color-text)" className="tabular">
            {formatTokens(usage.totals.totalTokens)}
          </Text> tokens · {usage.totals.calls} AI call{usage.totals.calls === 1 ? '' : 's'}
        </Text>
      </Group>
      <Group gap={6} mb="sm">
        {usage.actions.map((a) => (
          <Tooltip key={a.action} label={`${a.totals.calls} call${a.totals.calls === 1 ? '' : 's'}`}>
            <Badge variant="light" color="gray" tt="none">
              {ACTION_LABELS[a.action] ?? a.action}: {formatTokens(a.totals.totalTokens)}
            </Badge>
          </Tooltip>
        ))}
      </Group>
      <ModelTable models={usage.models} />
    </Card>
  );
}
