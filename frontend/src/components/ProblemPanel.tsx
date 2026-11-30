import { Code, Divider, List, Paper, ScrollArea, Skeleton, Stack, Text, Title } from '@mantine/core';
import { lazy, Suspense, type ReactNode } from 'react';
import type { CodingProblem } from '../types';

const ProblemDiagram = lazy(() => import('./ProblemDiagram'));

/** Text with `backticks` shown as inline code. */
export function withInlineCode(text: string): ReactNode[] {
  return text.split(/(`[^`\n]+`)/g).filter(Boolean).map((part, i) =>
    part.length > 2 && part.startsWith('`') && part.endsWith('`') ? <Code key={i}>{part.slice(1, -1)}</Code> : part);
}

/**
 * A coding round's problem as on a coding interview platform: title, statement, worked examples (with diagrams
 * drawn in Excalidraw style) and constraints. Shown beside the code editor in the room, and in the report.
 */
export default function ProblemPanel({ problem, heading, scroll = true }: {
  problem: CodingProblem;
  /** Above the title, e.g. "Question 2 · Priya Shah". */
  heading?: string;
  /** Scrolls inside its own box (the room); false lets the page scroll (the report). */
  scroll?: boolean;
}) {
  const body = (
    <Stack gap="md" p={scroll ? 'md' : 0} className="problem-panel">
      <div>
        {heading && <Text size="xs" c="dimmed" tt="uppercase" fw={600}>{heading}</Text>}
        <Title order={4}>{problem.title || 'Problem'}</Title>
      </div>
      {problem.statement.split(/\n\s*\n/).map((p, i) => (
        <Text key={i} size="sm" className="problem-text">{withInlineCode(p.trim())}</Text>
      ))}
      {(problem.examples ?? []).map((e, i) => (
        <div key={i}>
          <Text fw={600} size="sm" mb={6}>Example {i + 1}</Text>
          {e.diagram && e.diagram.kind !== 'NONE' && (
            <Suspense fallback={<Skeleton h={120} w={200} mb={6} />}>
              <ProblemDiagram diagram={e.diagram} alt={`Example ${i + 1}: ${e.input}`} />
            </Suspense>
          )}
          <Paper withBorder p="sm" className="problem-example">
            <Text size="sm" ff="monospace"><b>Input:</b> {e.input}</Text>
            <Text size="sm" ff="monospace"><b>Output:</b> {e.output}</Text>
            {e.explanation?.trim() && (
              <Text size="sm" mt={4}><b>Explanation:</b> {withInlineCode(e.explanation.trim())}</Text>
            )}
          </Paper>
        </div>
      ))}
      {(problem.constraints ?? []).length > 0 && (
        <div>
          <Divider mb="sm" />
          <Text fw={600} size="sm" mb={6}>Constraints</Text>
          <List size="sm" spacing={4}>
            {problem.constraints.map((c, i) => <List.Item key={i}><Code>{c}</Code></List.Item>)}
          </List>
        </div>
      )}
    </Stack>
  );
  return scroll ? <ScrollArea h="100%" type="auto">{body}</ScrollArea> : body;
}
