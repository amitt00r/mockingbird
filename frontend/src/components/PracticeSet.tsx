import { Alert, Button, Group, Kbd, List, Paper, SimpleGrid, Stack, Text, Textarea, UnstyledButton } from '@mantine/core';
import { IconArrowLeft, IconArrowRight, IconBulb, IconCheck, IconEye, IconRefresh, IconX } from '@tabler/icons-react';
import { lazy, Suspense, useState } from 'react';
import { loadPractice, NO_ENTRY, practiceScore, savePractice, withoutMissed, type Mark, type PracticeEntry,
  type PracticeProgress, type PracticeQuestion } from '../practice';

// Brings in highlight.js, so it is only loaded for a question with code.
const CodeBlock = lazy(() => import('./CodeBlock').then((m) => ({ default: m.CodeBlock })));

/** How a question stands, in words, for its numbered button's label. */
const stateOf = (entry: PracticeEntry | undefined) =>
  (entry?.mark === 'RIGHT' ? 'got it' : entry?.mark === 'WRONG' ? 'missed' : entry?.revealed ? 'solution shown' : 'not done');

/**
 * Practice questions one at a time: write an answer, show the solution beside it, then mark it **Got it** or
 * **Missed it**. Numbered buttons jump between them and show how each went. Answers and marks are kept in this
 * browser under `setId`.
 */
export function PracticeSet({ setId, questions, placeholder }: {
  setId: string;
  questions: PracticeQuestion[];
  /** The empty answer box's hint. */
  placeholder: string;
}) {
  const [progress, setProgress] = useState<PracticeProgress>(() => loadPractice(setId));
  // Opens on the first question not marked yet.
  const [index, setIndex] = useState(() => Math.max(0, questions.findIndex((q) => !progress[q.id]?.mark)));
  const question = questions[index];
  const entry = progress[question.id] ?? NO_ENTRY;
  const score = practiceScore(questions, progress);
  const finished = score.marked === questions.length;

  /** Every change goes to the screen and to localStorage together. */
  const store = (next: PracticeProgress) => {
    setProgress(next);
    savePractice(setId, next);
  };
  /** Changes the open question's entry only. */
  const update = (change: Partial<PracticeEntry>) => store({ ...progress, [question.id]: { ...entry, ...change } });
  const mark = (value: Mark) => update({ mark: value });
  /** Asks again from the first question that is no longer marked. */
  const restart = (next: PracticeProgress) => {
    store(next);
    setIndex(Math.max(0, questions.findIndex((q) => !next[q.id]?.mark)));
  };

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Group gap={6} role="group" aria-label="Questions">
          {/* One button per question: its number, then a tick or a cross once marked. */}
          {questions.map((q, i) => {
            const m = progress[q.id]?.mark;
            return (
              <UnstyledButton key={q.id} className="practice-step" data-mark={m ?? undefined}
                aria-current={i === index ? 'step' : undefined}
                aria-label={`Question ${i + 1}, ${stateOf(progress[q.id])}`} onClick={() => setIndex(i)}>
                {m === 'RIGHT' ? <IconCheck size={16} /> : m === 'WRONG' ? <IconX size={16} /> : i + 1}
              </UnstyledButton>
            );
          })}
        </Group>
        <Text size="sm" c="dimmed">{score.marked} of {questions.length} done · {score.right} right</Text>
      </Group>

      {/* All ten marked: the score, and the ways to go again. */}
      {finished && (
        <Alert color="accent" title={`${score.right} of ${questions.length} right`}>
          <Group gap="sm">
            {score.right < questions.length && (
              <Button size="xs" onClick={() => restart(withoutMissed(progress))}>Retry the ones I missed</Button>
            )}
            <Button size="xs" variant="default" leftSection={<IconRefresh size={14} />} onClick={() => restart({})}>
              Start over
            </Button>
          </Group>
        </Alert>
      )}

      <Stack gap="xs">
        <Text fw={600}>{index + 1}. {question.title}</Text>
        <Text>{question.question}</Text>
        {question.code && (
          <Suspense fallback={<Text component="pre" size="sm" ff="monospace">{question.code}</Text>}>
            <CodeBlock code={question.code} language="python" />
          </Suspense>
        )}
      </Stack>

      {/* Answering first; once the solution is shown, both sit side by side and the answer can't be edited. */}
      {!entry.revealed ? (
        <>
          <Textarea key={question.id} label="Your answer" placeholder={placeholder} rows={5}
            value={entry.answer} onChange={(e) => update({ answer: e.currentTarget.value })}
            onKeyDown={(e) => {
              // Plain Enter stays a new line, for working things out.
              if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) {
                e.preventDefault();
                update({ revealed: true });
              }
            }} />
          <Group gap="sm">
            <Button leftSection={<IconEye size={16} />} onClick={() => update({ revealed: true })}>Show solution</Button>
            <Text size="xs" c="dimmed" visibleFrom="xs"><Kbd size="xs">Ctrl/⌘</Kbd> + <Kbd size="xs">Enter</Kbd></Text>
          </Group>
        </>
      ) : (
        <>
          <SimpleGrid cols={{ base: 1, xs: 2 }}>
            <Paper withBorder p="md">
              <Text size="sm" fw={600} c="dimmed" mb={6}>Your answer</Text>
              <Text style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }} c={entry.answer.trim() ? undefined : 'dimmed'}>
                {entry.answer.trim() || 'Nothing written'}
              </Text>
            </Paper>
            <Paper withBorder p="md" aria-live="polite">
              <Text size="sm" fw={600} c="dimmed" mb={6}>Solution</Text>
              <Text fw={600} mb="xs">{question.solution.answer}</Text>
              <List type="ordered" size="sm" spacing={4}>
                {question.solution.steps.map((s) => <List.Item key={s}>{s}</List.Item>)}
              </List>
            </Paper>
          </SimpleGrid>
          {/* The one thing to remember. */}
          <Group gap="xs" wrap="nowrap" align="flex-start">
            <IconBulb size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <Text size="sm">{question.solution.takeaway}</Text>
          </Group>
          <Group gap="sm">
            {/* The user judges their own answer: free text can't be checked reliably here. */}
            <Button color="teal" variant={entry.mark === 'RIGHT' ? 'filled' : 'default'} aria-pressed={entry.mark === 'RIGHT'}
              leftSection={<IconCheck size={16} />} onClick={() => mark('RIGHT')}>Got it</Button>
            <Button color="red" variant={entry.mark === 'WRONG' ? 'filled' : 'default'} aria-pressed={entry.mark === 'WRONG'}
              leftSection={<IconX size={16} />} onClick={() => mark('WRONG')}>Missed it</Button>
            <Button variant="subtle" color="gray" onClick={() => update(NO_ENTRY)}>Try again</Button>
          </Group>
        </>
      )}

      <Group justify="space-between">
        <Button variant="default" leftSection={<IconArrowLeft size={16} />} disabled={index === 0}
          onClick={() => setIndex(index - 1)}>Previous</Button>
        <Button variant={entry.mark ? 'filled' : 'default'} rightSection={<IconArrowRight size={16} />}
          disabled={index === questions.length - 1} onClick={() => setIndex(index + 1)}>Next</Button>
      </Group>
    </Stack>
  );
}
