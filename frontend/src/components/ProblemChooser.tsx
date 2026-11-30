import { ActionIcon, Badge, Box, Button, Group, Paper, SegmentedControl, Stack, Text } from '@mantine/core';
import { IconBooks, IconListSearch, IconSparkles, IconX } from '@tabler/icons-react';
import { useRef, useState, type ReactNode } from 'react';
import { attemptLabel, type CatalogEntry } from '../catalog';
import CatalogBrowser, { DifficultyBadge } from './CatalogBrowser';

export type ChoiceMode = 'auto' | 'choose';

/**
 * The start form's problem section for a round planned from a catalog (coding, system design): either let the app
 * pick the problems (on the topics chosen in `auto`) or choose them in the catalog browser. The chosen problems
 * show as cards with their description and topics.
 */
export default function ProblemChooser({ heading, hint, mode, onModeChange, auto, entries, loading, max, value,
  onChange, browserTitle, topicLabel, renderProblem, error }: {
  heading: string;
  hint: string;
  mode: ChoiceMode;
  onModeChange: (mode: ChoiceMode) => void;
  /** What "Pick for me" offers: the topic picker. */
  auto: ReactNode;
  entries: CatalogEntry[];
  loading: boolean;
  max: number;
  value: string[];
  onChange: (keys: string[]) => void;
  browserTitle: string;
  topicLabel: string;
  /** The body of the catalog's Show problem window; leave out for select-only cards. */
  renderProblem?: (entry: CatalogEntry) => ReactNode;
  error?: string;
}) {
  const [browsing, setBrowsing] = useState(false);
  // The catalog opens over the start form at exactly its size: measured from the modal this chooser sits in.
  const root = useRef<HTMLDivElement>(null);
  const [frame, setFrame] = useState<{ width: number; height: number } | null>(null);
  const browse = () => {
    const form = root.current?.closest('.mantine-Modal-content')?.getBoundingClientRect();
    setFrame(form && form.height > 0 ? { width: form.width, height: form.height } : null);
    setBrowsing(true);
  };
  const byKey = new Map(entries.map((e) => [e.key, e]));
  const chosen = value.map((k) => byKey.get(k)).filter((e): e is CatalogEntry => !!e);

  return (
    <Paper withBorder p="md" ref={root}>
      <Stack gap="sm">
        <div>
          <Text size="sm" fw={500}>{heading}</Text>
          <Text size="xs" c="dimmed">{hint}</Text>
        </div>
        <SegmentedControl fullWidth value={mode} onChange={(m) => onModeChange(m as ChoiceMode)}
          data={[
            { value: 'auto', label: <Group gap={6} justify="center" wrap="nowrap"><IconSparkles size={16} />Pick for me</Group> },
            { value: 'choose', label: <Group gap={6} justify="center" wrap="nowrap"><IconListSearch size={16} />Choose from the catalog</Group> },
          ]} />
        {mode === 'auto' ? auto : (
          <Stack gap="xs">
            {chosen.map((e) => (
              <Paper key={e.key} withBorder p="sm" bg="var(--mantine-color-default-hover)">
                <Group justify="space-between" align="flex-start" wrap="nowrap">
                  <Box style={{ minWidth: 0 }}>
                    <Group gap={6}><Text fw={600}>{e.title}</Text><DifficultyBadge difficulty={e.difficulty} /></Group>
                    {e.description && <Text size="sm" c="dimmed" lineClamp={2}>{e.description}</Text>}
                    <Group gap={4} mt={4}>
                      {e.topics.slice(0, 4).map((t) => <Badge key={t} size="xs" variant="light" tt="none">{t}</Badge>)}
                    </Group>
                    {e.lastAttempt && <Text size="xs" c="dimmed" mt={4}>{attemptLabel(e.lastAttempt)}</Text>}
                  </Box>
                  <ActionIcon variant="subtle" color="gray" aria-label={`Remove ${e.title}`}
                    onClick={() => onChange(value.filter((k) => k !== e.key))}>
                    <IconX size={16} />
                  </ActionIcon>
                </Group>
              </Paper>
            ))}
            <Button variant={chosen.length ? 'default' : 'light'} leftSection={<IconBooks size={16} />}
              onClick={browse} loading={loading && !entries.length}>
              {chosen.length === 0 ? `Browse ${entries.length || ''} problems`.replace('  ', ' ')
                : chosen.length < max ? 'Add or change problems' : max === 1 ? 'Choose another problem' : 'Change problems'}
            </Button>
            {error && <Text size="xs" c="red">{error}</Text>}
          </Stack>
        )}
        {mode === 'auto' && error && <Text size="xs" c="red">{error}</Text>}
      </Stack>
      <CatalogBrowser opened={browsing} onClose={() => setBrowsing(false)} title={browserTitle} topicLabel={topicLabel}
        entries={entries} loading={loading} max={max} value={value} onChange={onChange} renderProblem={renderProblem}
        frame={frame} />
    </Paper>
  );
}
