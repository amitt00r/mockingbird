import { Badge, Box, Button, Group, Modal, RingProgress, ScrollArea, Stack, Table, Text, Title, Tooltip } from '@mantine/core';
import { IconMicrophone, IconPlayerStop, IconRotate } from '@tabler/icons-react';
import { Fragment, useCallback, useEffect, useRef, useState } from 'react';
import { useCandidates } from '../candidates';
import {
  percent, scoreStep, spokenStepDone, summarise, TEST_STEPS, type Alignment, type StepScore,
} from '../dictationTest';
import type { SpeechToTextProvider } from '../preferences';
import type { Correction } from '../dictationFixes';
import { cancelListening, listen, ListenCancelled, type DictationContext, type Listener } from '../speech';

/** How often the step's clock is checked. */
const TICK_MS = 200;
/** How long a finished step's score shows before the next step slides in. */
const SHOW_SCORE_MS = 1400;

const PROVIDER_LABELS: Record<SpeechToTextProvider, string> = { AZURE: 'Azure', WHISPER: 'Whisper' };

type MicState = 'off' | 'starting' | 'on';

/**
 * Preferences → Dictation → Test: reads sentences aloud and keeps a couple of silences with the dictation service
 * chosen, exactly as interviews use it (`listen`, with the active candidate for Whisper's vocabulary). Each step ends
 * by itself once its last word is heard (`dictationTest.ts`), shows its score, and the next slides in. The step
 * count shows above the mic and Start over below it while dictation is on; the results offer Start again.
 */
export function DictationTestModal({ opened, onClose, provider }: {
  opened: boolean;
  onClose: () => void;
  provider: SpeechToTextProvider;
}) {
  return (
    <Modal opened={opened} onClose={onClose} size={1100} centered padding="xl"
      title={<Title order={4}>Test dictation · {PROVIDER_LABELS[provider]}</Title>}>
      {opened && <DictationTest provider={provider} />}
    </Modal>
  );
}

function DictationTest({ provider }: { provider: SpeechToTextProvider }) {
  const { activeId } = useCandidates();
  const [mic, setMic] = useState<MicState>('off');
  const [error, setError] = useState<string | null>(null);
  const [index, setIndex] = useState(0);
  const [transcripts, setTranscripts] = useState<(string | undefined)[]>(() => TEST_STEPS.map(() => undefined));
  /** What dictation's corrections changed in each step (`dictationFixes.ts`). */
  const [fixes, setFixes] = useState<Correction[][]>(() => TEST_STEPS.map(() => []));
  const [partial, setPartial] = useState('');
  const [finishing, setFinishing] = useState(false);
  const [elapsed, setElapsed] = useState(0);

  const listener = useRef<Listener | null>(null);
  /** Read by dictation at each phrase, so Whisper gets the current step's kind of interview words. */
  const talk = useRef<DictationContext>({});
  talk.current.candidateId = activeId;
  talk.current.roundType = TEST_STEPS[index]?.talk;
  const indexRef = useRef(0);
  const finishingRef = useRef(false);
  const partialRef = useRef('');
  const stepStarted = useRef(0);
  const lastHeard = useRef(0);
  const transcriptsRef = useRef(transcripts);

  const finished = index >= TEST_STEPS.length;
  const step = TEST_STEPS[Math.min(index, TEST_STEPS.length - 1)];
  const transcript = transcripts[index] ?? '';

  const setStepText = (i: number, text: string | undefined) => {
    const next = [...transcriptsRef.current];
    next[i] = text;
    transcriptsRef.current = next;
    setTranscripts(next);
  };

  const startStep = (i: number) => {
    indexRef.current = i;
    finishingRef.current = false;
    stepStarted.current = Date.now();
    lastHeard.current = Date.now();
    setFinishing(false);
    setElapsed(0);
    setIndex(i);
    if (i < TEST_STEPS.length) setStepText(i, '');
  };

  const stopMic = useCallback(async () => {
    const current = listener.current;
    listener.current = null;
    setMic('off');
    setPartial('');
    partialRef.current = '';
    if (current) await current.stop({ discard: true });
    else await cancelListening();
  }, []);

  const startMic = async () => {
    setError(null);
    setMic('starting');
    try {
      listener.current = await listen({
        onPartial: (text) => {
          partialRef.current = text;
          setPartial(text);
          if (text) lastHeard.current = Date.now();
        },
        onFinal: (text, corrections) => {
          lastHeard.current = Date.now();
          const i = indexRef.current;
          if (i >= TEST_STEPS.length) return;
          const before = transcriptsRef.current[i] ?? '';
          setStepText(i, before ? `${before} ${text}` : text);
          if (corrections?.length) setFixes((all) => all.map((f, k) => (k === i ? [...f, ...corrections] : f)));
        },
        onError: (message) => {
          setError(message);
          void stopMic();
        },
      }, talk.current);
      setMic('on');
      // Starting (or resuming) restarts the current step's clock.
      stepStarted.current = Date.now();
      lastHeard.current = Date.now();
    } catch (e) {
      setMic('off');
      if (!(e instanceof ListenCancelled)) setError((e as Error).message);
    }
  };

  // Ends the step when it is done, shows its score, then moves on.
  useEffect(() => {
    if (mic !== 'on' || finished) return;
    const timer = window.setInterval(() => {
      if (finishingRef.current) return;
      const now = Date.now();
      setElapsed(now - stepStarted.current);
      const current = TEST_STEPS[indexRef.current];
      if (!current) return; // past the last step, until the microphone has closed
      const busy = partialRef.current !== '';
      const done = current.silentSeconds
        ? !busy && now - stepStarted.current >= current.silentSeconds * 1000
        : !busy && spokenStepDone(current, transcriptsRef.current[indexRef.current] ?? '', now - lastHeard.current);
      if (!done) return;
      finishingRef.current = true;
      setFinishing(true);
      window.setTimeout(() => {
        const next = indexRef.current + 1;
        startStep(next);
        if (next >= TEST_STEPS.length) void stopMic();
      }, SHOW_SCORE_MS);
    }, TICK_MS);
    return () => window.clearInterval(timer);
  }, [mic, finished, stopMic]);

  useEffect(() => () => {
    const current = listener.current;
    listener.current = null;
    void (current ? current.stop({ discard: true }) : cancelListening());
  }, []);

  const restart = () => {
    transcriptsRef.current = TEST_STEPS.map(() => undefined);
    setTranscripts(transcriptsRef.current);
    setFixes(TEST_STEPS.map(() => []));
    startStep(0);
  };

  /** From the results: a fresh run, listening straight away. */
  const startAgain = () => {
    restart();
    void startMic();
  };

  const hearing = mic === 'on' && partial !== '';
  const score = finishing ? scoreStep(step, transcript) : null;

  return (
    <Group align="center" justify="center" gap={48} wrap="nowrap" mih={560} px="md">
      <Stack align="center" justify="center" gap="md" w={240} style={{ flexShrink: 0 }}>
        {/* Kept in the layout while hidden, so the mic doesn't move when dictation starts. */}
        <Text size="sm" c="dimmed" ta="center" style={{ visibility: mic === 'on' ? 'visible' : 'hidden' }}>
          Step {Math.min(index + 1, TEST_STEPS.length)} of {TEST_STEPS.length}
        </Text>
        <Tooltip label={mic === 'on' ? 'Pause' : finished ? 'Finished' : 'Start'}>
          <button type="button" className="stt-mic" data-state={mic} data-hearing={hearing || undefined}
            disabled={mic === 'starting' || finished} aria-label={mic === 'on' ? 'Pause dictation' : 'Start dictation'}
            onClick={() => (mic === 'on' ? void stopMic() : void startMic())}>
            {mic === 'on' ? <IconPlayerStop size={64} /> : <IconMicrophone size={72} />}
          </button>
        </Tooltip>
        <Text size="sm" c="dimmed" ta="center" role="status">
          {finished ? 'All done'
            : mic === 'starting' ? 'Opening the microphone…'
              : mic === 'on' ? (hearing ? (provider === 'WHISPER' ? partial : 'Hearing you') : 'Listening')
                : index === 0 && !transcript ? 'Press the mic and read the sentence' : 'Paused: press to go on'}
        </Text>
        {error && <Text size="sm" c="red" ta="center">{error}</Text>}
        {finished ? (
          <Button variant="light" leftSection={<IconRotate size={16} />} onClick={startAgain}>Start again</Button>
        ) : (
          <Button variant="transparent" color="gray" size="compact-xs" leftSection={<IconRotate size={12} />}
            onClick={restart} disabled={finishing} style={{ visibility: mic === 'on' ? 'visible' : 'hidden' }}>
            Start over
          </Button>
        )}
      </Stack>

      <Stack gap="md" style={{ flex: 1, minWidth: 0, maxWidth: 720 }}>

        {finished ? <Results transcripts={transcripts} /> : (
          <Box key={index} py="md" mih={340} className="stt-step">
            <Group justify="space-between" mb="xs">
              <Text fw={600}>{step.title}</Text>
              {score && <ScoreBadge score={score} />}
            </Group>
            <Text size="sm" c="dimmed" mb="md">{step.instruction}</Text>
            {step.text ? <Text fz={26} fw={600} lh={1.45}>{step.text}</Text> : (
              <Group gap="md" align="center">
                <RingProgress size={72} thickness={6}
                  sections={[{ value: Math.min(100, (elapsed / (step.silentSeconds! * 1000)) * 100), color: 'orange' }]}
                  label={<Text ta="center" size="sm" fw={600}>
                    {Math.max(0, Math.ceil(step.silentSeconds! - elapsed / 1000))}s
                  </Text>} />
                <Text size="xl" fw={600}>Stay silent</Text>
              </Group>
            )}

            <Text size="xs" c="dimmed" tt="uppercase" fw={600} mt="lg" mb={4}>What dictation wrote</Text>
            <Text size="lg" mih={56}>
              <Written alignment={scoreStep(step, transcript).alignment} />
              {provider === 'AZURE' && partial && <Text span inherit c="dimmed" fs="italic"> {partial}</Text>}
              {!transcript && !(provider === 'AZURE' && partial) && (
                <Text span inherit c="dimmed">{step.text ? 'Your words appear here.' : 'Nothing, if all goes well.'}</Text>
              )}
            </Text>
            {fixes[index]?.length > 0 && (
              <Group gap={6} mt="sm" data-testid="corrections">
                <Text size="xs" c="dimmed" tt="uppercase" fw={600}>Corrected</Text>
                {fixes[index].map((fix, k) => (
                  <Tooltip key={k} label={`Dictation heard "${fix.heard}"`}>
                    <Badge variant="light" color="teal" tt="none" fw={500}>
                      <Text span inherit td="line-through" c="dimmed">{fix.heard}</Text> → {fix.written}
                    </Badge>
                  </Tooltip>
                ))}
              </Group>
            )}
          </Box>
        )}
      </Stack>
    </Group>
  );
}

/** The words written, coloured against the sentence: red misheard (hover for what was said), orange not said. */
function Written({ alignment }: { alignment: Alignment }) {
  return (
    <>
      {alignment.heard.map((w, i) => (
        <Fragment key={i}>
          {i > 0 && ' '}
          {w.kind === 'ok' ? w.word : (
            <Tooltip label={w.kind === 'wrong' ? `You said: ${w.expected}` : 'Not said'}>
              <Text span inherit fw={600} c={w.kind === 'wrong' ? 'red' : 'orange'}>{w.word}</Text>
            </Tooltip>
          )}
        </Fragment>
      ))}
    </>
  );
}

function ScoreBadge({ score }: { score: StepScore }) {
  const label = score.accuracy === null
    ? (score.errors ? `${score.errors} word${score.errors === 1 ? '' : 's'} made up` : 'Stayed silent')
    : `${percent(score.accuracy)} right`;
  return <Badge size="lg" variant="light" color={score.passed ? 'teal' : 'red'}>{label}</Badge>;
}

function Results({ transcripts }: { transcripts: (string | undefined)[] }) {
  const summary = summarise(transcripts);
  return (
    <Stack gap="md" className="stt-step">
      <Group gap="xl">
        <div>
          <Text size="xl" fw={700}>{summary.accuracy === null ? '–' : percent(summary.accuracy)}</Text>
          <Text size="xs" c="dimmed">words right</Text>
        </div>
        <div>
          <Text size="xl" fw={700}>{summary.passed}/{summary.done}</Text>
          <Text size="xs" c="dimmed">steps passed</Text>
        </div>
        <div>
          <Text size="xl" fw={700} c={summary.madeUpWords ? 'orange' : undefined}>{summary.madeUpWords}</Text>
          <Text size="xs" c="dimmed">words made up in silence</Text>
        </div>
      </Group>
      {/* Only the answers scroll; the totals above stay in view. */}
      <ScrollArea.Autosize mah={380} type="auto" offsetScrollbars>
        <Table verticalSpacing="xs">
          <Table.Tbody>
            {TEST_STEPS.map((step, i) => {
              const text = transcripts[i];
              const score = text === undefined ? null : scoreStep(step, text);
              return (
                <Table.Tr key={step.title}>
                  <Table.Td w={150}><Text size="sm" fw={600}>{step.title}</Text></Table.Td>
                  <Table.Td>
                    {score ? <Text size="sm"><Written alignment={score.alignment} /></Text>
                      : <Text size="sm" c="dimmed">Not done</Text>}
                  </Table.Td>
                  <Table.Td w={150} ta="right">{score && <ScoreBadge score={score} />}</Table.Td>
                </Table.Tr>
              );
            })}
          </Table.Tbody>
        </Table>
      </ScrollArea.Autosize>
    </Stack>
  );
}
