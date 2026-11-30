import { Badge, Group, Text, type MantineSpacing } from '@mantine/core';
import type { SubmittedCode } from '../types';

/**
 * How submitted code did against the problem's tests (all of them, hidden included), as the interviewer was told:
 * a badge, and with `detail` the failing tests or compile error. Nothing when the code wasn't run.
 */
export function TestOutcome({ code, detail = false, mt }: { code: SubmittedCode; detail?: boolean; mt?: MantineSpacing }) {
  if (!code.testSummary) return null;
  const ran = code.testsPassed !== null && code.testsTotal !== null;
  const allPassed = ran && code.testsPassed === code.testsTotal;
  const label = ran ? `Tests ${code.testsPassed}/${code.testsTotal}`
    : code.testSummary.startsWith('Does not compile') ? 'Does not compile' : 'Could not run';
  const rest = detail && !allPassed ? code.testSummary : null;
  return (
    <div>
      <Group gap="xs" mt={mt}>
        <Badge size="sm" variant="light" color={allPassed ? 'teal' : 'red'}>{label}</Badge>
        {ran && detail && <Text size="xs" c="dimmed">on submit, hidden tests included</Text>}
      </Group>
      {rest && <Text size="xs" c="dimmed" mt={4} className="pre-wrap">{rest}</Text>}
    </div>
  );
}
