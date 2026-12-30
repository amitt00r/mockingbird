import { ActionIcon, Button, Card, Group, Loader, Progress, Stack, Switch, Text, ThemeIcon, Tooltip } from '@mantine/core';
import { IconCheck, IconMicrophone, IconPlayerStop, IconRotate } from '@tabler/icons-react';
import { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { recordVoice, type Recorder } from '../dictation';

/** What everyone reads: ordinary sentences of about five seconds that between them cover the sounds of English. */
export const SENTENCES = [
  'The quick brown fox jumps over the lazy dog while five children watch from the garden wall.',
  'Please call Stella and ask her to bring six spoons of fresh snow peas from the store.',
  'She had your dark suit in greasy wash water all year, and nobody thought to mention it.',
  'I usually start by asking a few questions, then I choose the simplest thing that could work.',
  'We joined the voyage early, measured the usual pressure, and enjoyed a very good view.',
] as const;

/** The server takes 30 s; nobody needs that long for a sentence. */
const MAX_RECORDING_MS = 20_000;

/**
 * The optional voice profile on the candidate form: turned on, the candidate reads each sentence aloud and every
 * recording is checked straight away. The form sends them when it is saved (`recordings`, by sentence).
 */
export default function VoiceEnrolment({ enrolled, recordings, removing, disabled, error, onRecordings, onRemoving }: {
  enrolled: boolean;
  recordings: (ArrayBuffer | null)[] | null;
  /** The profile they have is deleted on save. */
  removing: boolean;
  disabled: boolean;
  error?: string;
  onRecordings: (recordings: (ArrayBuffer | null)[] | null) => void;
  onRemoving: (removing: boolean) => void;
}) {
  const [active, setActive] = useState<number | null>(null);
  const [state, setState] = useState<'idle' | 'starting' | 'recording' | 'checking'>('idle');
  const [problem, setProblem] = useState<string | null>(null);
  const recorder = useRef<Recorder | null>(null);
  const timer = useRef<number | undefined>(undefined);
  /** Bumped to abandon a recording: the form closed, or the profile was turned off. */
  const turn = useRef(0);

  const abandon = () => {
    turn.current++;
    window.clearTimeout(timer.current);
    recorder.current?.stop();
    recorder.current = null;
    setState('idle');
    setActive(null);
  };
  useEffect(() => () => {
    turn.current++;
    window.clearTimeout(timer.current);
    recorder.current?.stop();
    recorder.current = null;
  }, []);
  useEffect(() => { if (disabled) abandon(); }, [disabled]);

  const start = async (index: number) => {
    const mine = ++turn.current;
    setProblem(null);
    setActive(index);
    setState('starting');
    try {
      const opened = await recordVoice(() => {
        if (mine !== turn.current) return;
        abandon();
        setProblem('The microphone was disconnected.');
      });
      if (mine !== turn.current) {
        opened.stop();
        return;
      }
      recorder.current = opened;
      setState('recording');
      timer.current = window.setTimeout(() => void finish(index), MAX_RECORDING_MS);
    } catch (e) {
      if (mine !== turn.current) return;
      setState('idle');
      setProblem((e as Error).message);
    }
  };

  const latest = useRef(recordings);
  latest.current = recordings;
  const finish = async (index: number) => {
    const mine = turn.current;
    window.clearTimeout(timer.current);
    const audio = recorder.current?.stop();
    recorder.current = null;
    if (!audio) return;
    setState('checking');
    try {
      const wrong = await api.candidates.checkVoice(audio);
      if (mine !== turn.current) return;
      setProblem(wrong);
      if (!wrong) {
        onRecordings((latest.current ?? SENTENCES.map(() => null)).map((r, i) => (i === index ? audio : r)));
        setActive(null);
      }
    } catch (e) {
      if (mine === turn.current) setProblem((e as Error).message);
    } finally {
      if (mine === turn.current) setState('idle');
    }
  };

  const toggle = (on: boolean) => {
    abandon();
    setProblem(null);
    onRemoving(false);
    onRecordings(on ? SENTENCES.map(() => null) : null);
  };

  const done = recordings?.filter(Boolean).length ?? 0;
  const next = recordings?.findIndex((r) => !r) ?? -1;
  const current = active ?? next;

  return (
    <Card withBorder p="md">
      <Stack gap="sm">
        <Switch checked={recordings !== null} disabled={disabled}
          label={enrolled ? 'Record the voice profile again' : 'Add a voice profile (optional)'}
          description={'Read five sentences in a quiet room, and dictation will ignore other people talking. '
            + 'Works with Whisper and Parakeet. Your voice is matched on this server; the recordings are not kept.'}
          onChange={(e) => toggle(e.currentTarget.checked)} />
        {enrolled && recordings === null && (
          <Group gap="xs">
            <Text size="sm" c={removing ? 'red' : 'teal'}>
              {removing ? 'The voice profile will be deleted when you save.' : 'Dictation listens only to this voice.'}
            </Text>
            <Button size="compact-xs" variant="subtle" color={removing ? undefined : 'red'} disabled={disabled}
              onClick={() => onRemoving(!removing)}>
              {removing ? 'Keep it' : 'Delete profile'}
            </Button>
          </Group>
        )}
        {recordings && (
          <>
            <Progress value={(done / SENTENCES.length) * 100} color="teal" size="sm"
              aria-label={`${done} of ${SENTENCES.length} sentences read`} />
            <Stack gap="xs">
              {SENTENCES.map((sentence, i) => {
                const mine = active === i;
                const read = recordings[i] !== null;
                return (
                  <Group key={sentence} gap="sm" wrap="nowrap" align="flex-start">
                    <ThemeIcon size="sm" radius="xl" variant="light" color={read ? 'teal' : 'gray'} mt={2}>
                      {read ? <IconCheck size={12} aria-label="Read" /> : <Text size="xs">{i + 1}</Text>}
                    </ThemeIcon>
                    <Text size="sm" flex={1} fw={i === current ? 600 : 400} c={i === current ? undefined : 'dimmed'}>
                      {sentence}
                    </Text>
                    {mine && (state === 'starting' || state === 'checking') ? <Loader size="sm" /> : mine && state === 'recording' ? (
                      <Button size="compact-sm" color="red" leftSection={<IconPlayerStop size={14} />} onClick={() => finish(i)}>
                        Done
                      </Button>
                    ) : read ? (
                      <Tooltip label="Read it again">
                        <ActionIcon variant="subtle" color="gray" aria-label={`Read sentence ${i + 1} again`}
                          disabled={disabled || state !== 'idle'} onClick={() => start(i)}>
                          <IconRotate size={16} />
                        </ActionIcon>
                      </Tooltip>
                    ) : i === current && (
                      <Button size="compact-sm" variant="light" leftSection={<IconMicrophone size={14} />}
                        disabled={disabled || state !== 'idle'} onClick={() => start(i)}>
                        Record
                      </Button>
                    )}
                  </Group>
                );
              })}
            </Stack>
          </>
        )}
        {(problem ?? error) && <Text size="sm" c="red" role="alert">{problem ?? error}</Text>}
      </Stack>
    </Card>
  );
}
