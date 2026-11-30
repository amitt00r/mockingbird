import { Badge, Code, Group, Paper, Stack, Text, type MantineSpacing } from '@mantine/core';
import type { CaseResult } from '../types';
import { CASE_COLOR, CASE_LABEL } from './CodeConsole';

/**
 * The inputs the interviewer ran the candidate's code on before replying to an answer (to check a doubt such as
 * "this fails for negative numbers"), with what the code returned and what the reference solution returns.
 * Nothing when the interviewer didn't check.
 */
export function CodeChecks({ checks, mt }: { checks: CaseResult[] | null | undefined; mt?: MantineSpacing }) {
  if (!checks || checks.length === 0) return null;
  const wrong = checks.filter((c) => c.status === 'WRONG_ANSWER' || c.status === 'ERROR' || c.status === 'TIMEOUT').length;
  return (
    <Paper withBorder p="xs" mt={mt}>
      <Group gap="xs" mb={6}>
        <Text size="xs" fw={600}>
          The interviewer ran your code on {checks.length === 1 ? 'an input' : `${checks.length} inputs`}
        </Text>
        <Badge size="xs" variant="light" color={wrong ? 'red' : 'teal'}>
          {wrong ? `${wrong} wrong` : 'all correct'}
        </Badge>
      </Group>
      <Stack gap={6}>
        {checks.map((c) => (
          <div key={c.index}>
            <Group gap={6} wrap="nowrap" align="baseline">
              <span className={`console-dot console-dot-${CASE_COLOR[c.status]}`} />
              <Code className="console-value">{c.input}</Code>
            </Group>
            <Text size="xs" c="dimmed" ml={14}>
              {c.output !== null ? <>returned <Code>{c.output}</Code></> : CASE_LABEL[c.status]}
              {c.expected !== null && c.status !== 'PASSED' && <>, expected <Code>{c.expected}</Code></>}
              {c.status === 'PASSED' && ', correct'}
            </Text>
            {c.error && <Text size="xs" c={c.status === 'RAN' ? 'dimmed' : 'red'} ml={14} className="pre-wrap">{c.error}</Text>}
          </div>
        ))}
      </Stack>
    </Paper>
  );
}
