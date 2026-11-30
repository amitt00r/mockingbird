import { Alert, Button, Loader, Stack, Text } from '@mantine/core';
import { useEffect, useState } from 'react';
import { api } from '../api';
import type { CodingProblem } from '../types';
import ProblemPanel from './ProblemPanel';

/**
 * A catalog coding problem, as the candidate will see it: the stored write-up, or, when it has none yet, written
 * now (one AI call, the same one its first interview would make) and then shown. `onWritten` lets the catalog
 * refresh, so the problem's description appears in the list.
 */
export default function CodingStatement({ problemId, written, onWritten }: {
  problemId: number;
  written: boolean;
  onWritten?: () => void;
}) {
  const [problem, setProblem] = useState<CodingProblem | null>(null);
  const [state, setState] = useState<'loading' | 'writing' | 'done' | 'failed'>(written ? 'loading' : 'writing');
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    setProblem(null);
    setError(null);
    const load = async () => {
      const stored = written ? await api.problems.statement(problemId) : null;
      if (stored) return stored;
      if (live) setState('writing');
      const fresh = await api.problems.writeStatement(problemId);
      onWritten?.();
      return fresh;
    };
    setState(written ? 'loading' : 'writing');
    load()
      .then((p) => { if (live) { setProblem(p); setState('done'); } })
      .catch((e: Error) => { if (live) { setError(e.message); setState('failed'); } });
    return () => { live = false; };
  }, [problemId, written, attempt]); // eslint-disable-line react-hooks/exhaustive-deps

  if (problem) return <ProblemPanel problem={problem} scroll={false} />;
  if (state === 'failed') {
    return (
      <Alert color="red" title="Couldn't load the problem">
        <Text size="sm" mb="sm">{error}</Text>
        <Button size="xs" variant="light" color="red" onClick={() => setAttempt((a) => a + 1)}>Try again</Button>
      </Alert>
    );
  }
  return (
    <Stack align="center" gap="xs" py="xl">
      <Loader size="sm" />
      <Text size="sm" c="dimmed" ta="center">
        {state === 'writing'
          ? 'Writing this problem up for the first time: the statement, examples and tests. This takes up to half a minute.'
          : 'Loading the problem…'}
      </Text>
    </Stack>
  );
}
