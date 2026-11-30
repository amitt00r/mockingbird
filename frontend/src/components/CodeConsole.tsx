import { ActionIcon, Badge, Button, Code, Group, Kbd, Loader, ScrollArea, Stack, Tabs, Text, Tooltip } from '@mantine/core';
import { IconChevronDown, IconChevronUp, IconPlayerPlay } from '@tabler/icons-react';
import { useEffect, useState } from 'react';
import { describeTestInput } from '../codepad';
import type { CaseResult, CaseStatus, CodingProblem, RunResult } from '../types';

export const CASE_COLOR: Record<CaseStatus, string> = {
  PASSED: 'teal', WRONG_ANSWER: 'red', ERROR: 'red', TIMEOUT: 'orange', NOT_RUN: 'gray', RAN: 'gray',
};

export const CASE_LABEL: Record<CaseStatus, string> = {
  PASSED: 'Passed', WRONG_ANSWER: 'Wrong answer', ERROR: 'Runtime error', TIMEOUT: 'Time limit exceeded',
  NOT_RUN: 'Not run', RAN: 'Ran',
};

function headline(result: RunResult): { text: string; color: string } {
  switch (result.status) {
    case 'PASSED': return { text: 'Accepted', color: 'teal' };
    case 'FAILED': {
      const failed = result.cases.find((c) => c.status !== 'PASSED');
      return { text: failed ? CASE_LABEL[failed.status] : 'Failed', color: 'red' };
    }
    case 'COMPILE_ERROR': return { text: 'Compile error', color: 'red' };
    case 'ERROR': return { text: 'Could not run', color: 'red' };
    case 'UNAVAILABLE': return { text: 'Can’t run here', color: 'gray' };
  }
}

function Field({ label, value, color }: { label: string; value: string; color?: string }) {
  return (
    <div>
      <Text size="xs" c="dimmed" mb={2}>{label}</Text>
      <Code block c={color} className="console-value">{value}</Code>
    </div>
  );
}

/** Pills to pick a test case, coloured by its outcome when there is one. */
function CasePicker({ count, active, onChange, statusOf }: {
  count: number; active: number; onChange: (i: number) => void; statusOf?: (i: number) => CaseStatus | undefined;
}) {
  return (
    <Group gap={6}>
      {Array.from({ length: count }, (_, i) => {
        const status = statusOf?.(i);
        return (
          <Button key={i} size="compact-xs" variant={i === active ? 'light' : 'subtle'}
            color={status ? CASE_COLOR[status] : 'gray'} onClick={() => onChange(i)}
            leftSection={status ? <span className={`console-dot console-dot-${CASE_COLOR[status]}`} /> : undefined}>
            Case {i + 1}
          </Button>
        );
      })}
    </Group>
  );
}

function CaseDetail({ c }: { c: CaseResult }) {
  return (
    <Stack gap="xs">
      <Field label="Input" value={c.input} />
      {c.output !== null && <Field label="Output" value={c.output} color={c.status === 'PASSED' ? undefined : 'red'} />}
      <Field label="Expected" value={c.expected} />
      {c.error && <Field label={CASE_LABEL[c.status]} value={c.error} color="red" />}
      {c.stdout && <Field label="Printed" value={c.stdout} />}
      {c.millis !== null && <Text size="xs" c="dimmed">{c.millis} ms</Text>}
    </Stack>
  );
}

/**
 * Under the code editor in a coding round: the problem's example tests, and what the Run button returned. Submitting
 * the answer runs every test, hidden ones included, for the interviewer; this only runs the examples.
 */
export default function CodeConsole({ problem, result, running, onRun, canRun }: {
  problem: CodingProblem;
  result: RunResult | null;
  running: boolean;
  onRun: () => void;
  /** False for code that can't be run (SQL). */
  canRun: boolean;
}) {
  const tests = (problem.tests ?? []).filter((t) => !t.hidden);
  const [tab, setTab] = useState<string | null>('tests');
  const [open, setOpen] = useState(true);
  const [testCase, setTestCase] = useState(0);
  const [resultCase, setResultCase] = useState(0);

  // A new result: show it, on its first failing case.
  useEffect(() => {
    if (!result) return;
    setTab('result');
    setOpen(true);
    const failing = result.cases.findIndex((c) => c.status !== 'PASSED');
    setResultCase(Math.max(failing, 0));
  }, [result]);

  const head = result ? headline(result) : null;
  return (
    <div className={`code-console${open ? '' : ' code-console-closed'}`}>
      <Tabs value={tab} onChange={(v) => { setTab(v); setOpen(true); }} className="console-tabs">
        <Group justify="space-between" wrap="nowrap" px="xs" className="console-bar">
          <Tabs.List>
            <Tabs.Tab value="tests">Test cases</Tabs.Tab>
            <Tabs.Tab value="result" rightSection={running ? <Loader size={12} />
              : head ? <Badge size="xs" variant="light" color={head.color}>{result!.status === 'PASSED' || result!.status === 'FAILED'
                ? `${result!.passed}/${result!.total}` : head.text}</Badge> : undefined}>
              Result
            </Tabs.Tab>
          </Tabs.List>
          <Group gap={6} wrap="nowrap">
            <Tooltip label={canRun ? <>Run against the examples <Kbd size="xs">Ctrl/⌘</Kbd> + <Kbd size="xs">'</Kbd></>
              : 'Only Java and Python can be run'}>
              <Button size="compact-sm" variant="light" leftSection={<IconPlayerPlay size={14} />} loading={running}
                disabled={!canRun || tests.length === 0} onClick={onRun}>
                Run
              </Button>
            </Tooltip>
            <ActionIcon variant="subtle" color="gray" onClick={() => setOpen(!open)}
              aria-label={open ? 'Hide the test console' : 'Show the test console'}>
              {open ? <IconChevronDown size={16} /> : <IconChevronUp size={16} />}
            </ActionIcon>
          </Group>
        </Group>
        {open && (
          <ScrollArea className="console-body" p="sm">
            <Tabs.Panel value="tests">
              {tests.length === 0 ? (
                <Text size="sm" c="dimmed">This problem has no example tests to run.</Text>
              ) : (
                <Stack gap="sm">
                  <CasePicker count={tests.length} active={Math.min(testCase, tests.length - 1)} onChange={setTestCase} />
                  <Field label="Input" value={describeTestInput(problem, tests[Math.min(testCase, tests.length - 1)].input)} />
                  <Field label="Expected" value={tests[Math.min(testCase, tests.length - 1)].expected} />
                  <Text size="xs" c="dimmed">Submitting your answer also runs hidden tests; the interviewer sees how it did.</Text>
                </Stack>
              )}
            </Tabs.Panel>
            <Tabs.Panel value="result">
              {running && !result && <Group gap="xs"><Loader size="xs" /><Text size="sm">Running…</Text></Group>}
              {!running && !result && <Text size="sm" c="dimmed">Run your code to see the result here.</Text>}
              {result && head && (
                <Stack gap="sm">
                  <Group gap="sm">
                    <Text fw={600} c={head.color}>{head.text}</Text>
                    <Text size="sm" c="dimmed">{result.message}</Text>
                  </Group>
                  {result.status === 'COMPILE_ERROR' && (
                    <Code block c="red" className="console-value">
                      {result.diagnostics.map((d) => `Line ${d.line}: ${d.message}`).join('\n')}
                    </Code>
                  )}
                  {result.cases.length > 0 && (
                    <>
                      <CasePicker count={result.cases.length} active={Math.min(resultCase, result.cases.length - 1)}
                        onChange={setResultCase} statusOf={(i) => result.cases[i]?.status} />
                      <CaseDetail c={result.cases[Math.min(resultCase, result.cases.length - 1)]} />
                    </>
                  )}
                </Stack>
              )}
            </Tabs.Panel>
          </ScrollArea>
        )}
      </Tabs>
    </div>
  );
}
