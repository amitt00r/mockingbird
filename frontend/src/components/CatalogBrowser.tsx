import { Badge, Button, Card, Chip, Group, Loader, Modal, Popover, ScrollArea, SegmentedControl, Stack, Switch, Text, TextInput, ThemeIcon, Title, Tooltip, UnstyledButton } from '@mantine/core';
import { IconCircleCheckFilled, IconCirclePlus, IconEye, IconFilter, IconHistory, IconSearch, IconX } from '@tabler/icons-react';
import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { attemptLabel, filterCatalog, NO_FILTER, topicCounts, type CatalogEntry, type CatalogFilter } from '../catalog';
import type { Difficulty } from '../types';

export const DIFFICULTY_COLOR: Record<Difficulty, string> = { EASY: 'teal', MEDIUM: 'yellow', HARD: 'red' };
export const DIFFICULTY_LABEL: Record<Difficulty, string> = { EASY: 'Easy', MEDIUM: 'Medium', HARD: 'Hard' };

export function DifficultyBadge({ difficulty }: { difficulty: Difficulty | null }) {
  return difficulty && (
    <Badge size="sm" variant="light" color={DIFFICULTY_COLOR[difficulty]}>{DIFFICULTY_LABEL[difficulty]}</Badge>
  );
}

/** What a tick means for each kind of problem: coding problems are solved, system designs done well. */
export const OUTCOME = {
  coding: { label: 'Solved', column: 'Solved', verb: 'solved', rule: 'scored 6/10 or more, or passed every test' },
  design: { label: 'Done well', column: 'Score', verb: 'done well', rule: 'scored 6/10 or more' },
} as const;
export type Outcome = (typeof OUTCOME)[keyof typeof OUTCOME];

/** The green tick for a problem the candidate has solved (coding) or done well (system design). */
export function SolvedMark({ size = 18, outcome = OUTCOME.coding }: { size?: number; outcome?: Outcome }) {
  return (
    <Tooltip label={`${outcome.label}: ${outcome.rule}`} withArrow>
      <ThemeIcon variant="transparent" color="teal" size={size} aria-label={outcome.label} role="img" style={{ flexShrink: 0 }}>
        <IconCircleCheckFilled size={size} />
      </ThemeIcon>
    </Tooltip>
  );
}

/** An active filter under the search, with a button to remove it. */
export function FilterPill({ label, onRemove }: { label: string; onRemove: () => void }) {
  return (
    <Badge variant="light" tt="none" size="lg" style={{ flexShrink: 0 }} rightSection={
      <UnstyledButton aria-label={`Remove filter ${label}`} onClick={onRemove} style={{ display: 'flex' }}>
        <IconX size={12} />
      </UnstyledButton>
    }>{label}</Badge>
  );
}

/**
 * The whole catalog of one kind (system design or coding problems) in a large modal: search and a Filters panel
 * (topics, difficulty, done) at the top, with the active filters as removable pills,
 * then every matching problem as a full-width card with its name, description and topics covered. **Show problem**
 * opens the problem itself in a window of its own (`renderProblem`, coding only); **Choose** (**Select** when only one
 * may be chosen) adds it to the interview, up to `max` (with one, selecting closes the catalog).
 */
export default function CatalogBrowser({ opened, onClose, title, topicLabel, entries, loading, max, value,
  onChange, renderProblem, frame }: {
  opened: boolean;
  onClose: () => void;
  title: string;
  /** What the filter chips are, e.g. "Topics" or "Concepts". */
  topicLabel: string;
  entries: CatalogEntry[];
  loading: boolean;
  max: number;
  /** The chosen problems' keys, in order. */
  value: string[];
  onChange: (keys: string[]) => void;
  /** The body of the Show problem window; without it (system design) cards only have the select button. */
  renderProblem?: (entry: CatalogEntry) => ReactNode;
  /** The start form's size, so both windows open exactly over it; null falls back to the stylesheet's height. */
  frame?: { width: number; height: number } | null;
}) {
  const size = frame ? `${Math.round(frame.width)}px` : 'min(1200px, calc(100vw - 48px))';
  const frameStyles = frame ? { content: { height: `${Math.round(frame.height)}px` } } : undefined;
  const [filter, setFilter] = useState<CatalogFilter>(NO_FILTER);
  const [viewing, setViewing] = useState<string | null>(null);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const shown = useMemo(() => filterCatalog(entries, filter), [entries, filter]);
  const topics = useMemo(() => topicCounts(entries), [entries]);
  const byKey = useMemo(() => new Map(entries.map((e) => [e.key, e])), [entries]);
  const hasDifficulty = entries.some((e) => e.difficulty);
  const hasHistory = entries.some((e) => e.lastAttempt);
  // Only coding problems have a difficulty.
  const outcome = hasDifficulty ? OUTCOME.coding : OUTCOME.design;
  const viewed = viewing ? byKey.get(viewing) ?? null : null;

  useEffect(() => {
    if (opened) {
      setFilter(NO_FILTER);
      setFiltersOpen(false);
    }
  }, [opened]);

  const activeFilters = filter.topics.length + (filter.difficulty ? 1 : 0) + (filter.hideDone ? 1 : 0);
  const chosen = (key: string) => value.includes(key);
  const full = max > 1 && value.length >= max;
  const toggle = (key: string) => {
    if (chosen(key)) {
      onChange(value.filter((k) => k !== key));
    } else if (max === 1) {
      onChange([key]);
      setViewing(null);
      onClose();
    } else if (!full) {
      onChange([...value, key]);
    }
  };
  const chooseButton = (e: CatalogEntry, size: 'xs' | 'sm') => (
    <Button size={size} variant={chosen(e.key) ? 'light' : 'filled'} onClick={() => toggle(e.key)}
      disabled={!chosen(e.key) && full}
      aria-label={`${chosen(e.key) ? 'Remove' : max === 1 ? 'Select' : 'Choose'} ${e.title}`}
      leftSection={chosen(e.key) ? <IconCircleCheckFilled size={16} /> : <IconCirclePlus size={16} />}>
      {max === 1 ? (chosen(e.key) ? 'Selected' : 'Select') : chosen(e.key) ? 'Chosen' : 'Choose'}
    </Button>
  );

  return (
    <>
      {/* Exactly the size of the start form it opens from. */}
      {/* Title, filters and footer stay put; only the cards scroll. */}
      <Modal opened={opened} onClose={onClose} size={size} padding="xl" centered styles={frameStyles}
        title={<Title order={3}>{title}</Title>} classNames={{ content: 'pinned-modal', body: 'pinned-modal-body' }}>
        <Stack gap="sm" className="pinned-modal-stack">
          <Group gap="sm" wrap="nowrap">
            <TextInput style={{ flex: 1 }} placeholder="Search by name, description or topic" data-autofocus
              leftSection={<IconSearch size={16} />} value={filter.search}
              onChange={(e) => setFilter({ ...filter, search: e.currentTarget.value })}
              rightSection={filter.search && (
                <UnstyledButton aria-label="Clear search" onClick={() => setFilter({ ...filter, search: '' })}>
                  <IconX size={14} />
                </UnstyledButton>
              )} />
            <Popover position="bottom-end" width={560} shadow="md" withinPortal={false} opened={filtersOpen}
              onChange={setFiltersOpen}>
              <Popover.Target>
                <Button variant={activeFilters > 0 ? 'light' : 'default'} leftSection={<IconFilter size={16} />}
                  onClick={() => setFiltersOpen((o) => !o)}
                  rightSection={activeFilters > 0 && <Badge size="xs" circle>{activeFilters}</Badge>}>
                  Filters
                </Button>
              </Popover.Target>
              <Popover.Dropdown>
                <Stack gap="md">
                  {hasDifficulty && (
                    <div>
                      <Text size="xs" fw={600} c="dimmed" tt="uppercase" mb={6}>Difficulty</Text>
                      <SegmentedControl fullWidth value={filter.difficulty ?? 'ANY'}
                        onChange={(d) => setFilter({ ...filter, difficulty: d === 'ANY' ? null : d as Difficulty })}
                        data={[{ value: 'ANY', label: 'Any' }, { value: 'EASY', label: 'Easy' },
                          { value: 'MEDIUM', label: 'Medium' }, { value: 'HARD', label: 'Hard' }]} />
                    </div>
                  )}
                  <div>
                    <Text size="xs" fw={600} c="dimmed" tt="uppercase" mb={6}>{topicLabel}</Text>
                    <ScrollArea.Autosize mah={260} type="auto" offsetScrollbars>
                      <Chip.Group multiple value={filter.topics} onChange={(t) => setFilter({ ...filter, topics: t })}>
                        <Group gap={6}>
                          {topics.map(({ topic, count }) => (
                            <Chip key={topic} value={topic} size="xs" variant="light">{topic} · {count}</Chip>
                          ))}
                        </Group>
                      </Chip.Group>
                    </ScrollArea.Autosize>
                  </div>
                  {hasHistory && (
                    <Switch label="Hide ones I've done" checked={filter.hideDone}
                      onChange={(e) => setFilter({ ...filter, hideDone: e.currentTarget.checked })} />
                  )}
                  <Group justify="space-between">
                    <Button variant="subtle" color="gray" size="xs" disabled={activeFilters === 0}
                      onClick={() => setFilter({ ...NO_FILTER, search: filter.search })}>
                      Clear filters
                    </Button>
                    <Button size="xs" onClick={() => setFiltersOpen(false)}>Done</Button>
                  </Group>
                </Stack>
              </Popover.Dropdown>
            </Popover>
          </Group>

          {/* The filters in use, one line, each removable. */}
          {activeFilters > 0 && (
            <ScrollArea type="hover" scrollbarSize={4}>
              <Group gap={6} wrap="nowrap" pb={4}>
                {filter.difficulty && (
                  <FilterPill label={DIFFICULTY_LABEL[filter.difficulty]} onRemove={() => setFilter({ ...filter, difficulty: null })} />
                )}
                {filter.topics.map((t) => (
                  <FilterPill key={t} label={t} onRemove={() => setFilter({ ...filter, topics: filter.topics.filter((x) => x !== t) })} />
                ))}
                {filter.hideDone && (
                  <FilterPill label="Not done before" onRemove={() => setFilter({ ...filter, hideDone: false })} />
                )}
              </Group>
            </ScrollArea>
          )}

          <Text size="xs" c="dimmed">{loading ? 'Loading…' : `${shown.length} of ${entries.length} problems`}</Text>
          <ScrollArea className="pinned-modal-scroll" type="auto" offsetScrollbars>
            {loading && <Group justify="center" p="xl"><Loader size="sm" /></Group>}
            <Stack gap="sm">
              {shown.map((e) => (
                <Card key={e.key} withBorder padding="md" className="catalog-card" data-chosen={chosen(e.key) || undefined}
                  role="article" aria-label={e.title}>
                  <Stack gap={6}>
                    <Group gap="xs" wrap="nowrap">
                      <Text fw={600}>{e.title}</Text>
                      {e.solved && <SolvedMark outcome={outcome} />}
                      <DifficultyBadge difficulty={e.difficulty} />
                      {e.lastAttempt && (
                        <Text size="xs" c="dimmed" truncate><IconHistory size={11} /> {attemptLabel(e.lastAttempt)}</Text>
                      )}
                    </Group>
                    {e.description
                      ? <Text size="sm" c="dimmed" lineClamp={2}>{e.description}</Text>
                      : <Text size="sm" c="dimmed" fs="italic">Not written up yet.{renderProblem && ' Show problem writes it.'}</Text>}
                    {/* Topics on the left; the actions in the bottom right corner. */}
                    <Group justify="space-between" align="flex-end" wrap="nowrap" gap="md">
                      <Group gap={4} wrap="nowrap" className="catalog-card-topics">
                        {e.topics.map((t) => <Badge key={t} size="sm" variant="light" tt="none" style={{ flexShrink: 0 }}>{t}</Badge>)}
                      </Group>
                      <Group gap={6} wrap="nowrap" style={{ flexShrink: 0 }}>
                        {renderProblem && (
                          <Button size="xs" variant="default" leftSection={<IconEye size={16} />}
                            onClick={() => setViewing(e.key)} aria-label={`Show problem ${e.title}`}>
                            Show problem
                          </Button>
                        )}
                        {chooseButton(e, 'xs')}
                      </Group>
                    </Group>
                  </Stack>
                </Card>
              ))}
            </Stack>
            {!loading && shown.length === 0 && (
              <Text size="sm" c="dimmed" ta="center" p="lg">No problem matches these filters.</Text>
            )}
          </ScrollArea>

          <Group justify="space-between" align="center" pt="md">
            <Group gap={6}>
              <Text size="sm" c="dimmed">
                {max === 1 ? (value.length ? 'Chosen:' : 'Nothing chosen yet') : `Chosen ${value.length} of ${max}:`}
              </Text>
              {value.map((k) => (
                <Badge key={k} variant="light" tt="none" rightSection={
                  <UnstyledButton aria-label={`Remove ${byKey.get(k)?.title ?? k}`} onClick={() => toggle(k)} style={{ display: 'flex' }}>
                    <IconX size={12} />
                  </UnstyledButton>
                }>{byKey.get(k)?.title ?? k}</Badge>
              ))}
            </Group>
            <Button onClick={onClose} style={{ flexShrink: 0 }}>Done</Button>
          </Group>
        </Stack>
      </Modal>

      <Modal opened={viewed !== null && !!renderProblem} onClose={() => setViewing(null)} size={size} padding="xl" centered
        styles={frameStyles} classNames={{ content: 'pinned-modal', body: 'pinned-modal-body' }}
        title={viewed && <Group gap="xs"><Title order={3}>{viewed.title}</Title><DifficultyBadge difficulty={viewed.difficulty} /></Group>}>
        {viewed && (
          <Stack gap="md" className="pinned-modal-stack">
            <ScrollArea className="pinned-modal-scroll" type="auto" offsetScrollbars>
              {renderProblem?.(viewed)}
            </ScrollArea>
            <Group justify="flex-end" gap="sm" pt="md">
              <Button variant="default" onClick={() => setViewing(null)}>Back to the catalog</Button>
              {chooseButton(viewed, 'sm')}
            </Group>
          </Stack>
        )}
      </Modal>
    </>
  );
}
