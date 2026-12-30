import { Alert, Anchor, Badge, Button, Chip, Group, Loader, Modal, Paper, Popover, Progress, ScrollArea, SegmentedControl, SimpleGrid, Stack, Table, Tabs, Text, TextInput, Title, UnstyledButton } from '@mantine/core';
import { IconBook, IconFilter, IconPlayerPlay, IconSearch, IconX } from '@tabler/icons-react';
import { useMemo, useState, type ReactNode } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api } from '../api';
import { attemptLabel, codingEntries, designEntries, filterCatalog, NO_FILTER, solvedCounts, topicCounts,
  type AttemptFilter, type CatalogEntry, type CatalogFilter } from '../catalog';
import { useCandidates } from '../candidates';
import { DIFFICULTY_COLOR, DIFFICULTY_LABEL, DifficultyBadge, FilterPill, OUTCOME, SolvedMark, type Outcome } from '../components/CatalogBrowser';
import { BigOReference } from '../components/BigOReference';
import { EstimationReference } from '../components/EstimationReference';
import CodingStatement from '../components/CodingStatement';
import StartInterviewModal, { type StartPreset } from '../components/StartInterviewModal';
import type { DesignProblemSummary, Difficulty, RoundType } from '../types';
import { useAsync } from '../useAsync';

/** Topic badges shown in a row before "+n". */
const SHOWN_TOPICS = 3;
type Tab = 'coding' | 'design';
/** Each tab's reference page, opened by the button at the right of the tabs. */
const REFERENCE: Record<Tab, string> = { coding: 'Big O cheat sheet', design: 'Back-of-the-envelope estimation' };

/** One tile: solved (or done well) out of all, with a bar. */
function SolvedTile({ label, solved, count, color, outcome }: {
  label: string; solved: number; count: number; color: string; outcome: Outcome;
}) {
  return (
    <Paper withBorder p="md">
      <Text size="xs" c="dimmed" tt="uppercase" fw={600}>{label}</Text>
      <Text fz="xl" fw={700} mt={4}>
        {solved} <Text span c="dimmed" fz="sm" fw={400}>/ {count} {outcome.verb}</Text>
      </Text>
      <Progress value={count ? (solved / count) * 100 : 0} color={color} size="sm" mt="xs"
        aria-label={`${label}: ${solved} of ${count} ${outcome.verb}`} />
    </Paper>
  );
}

/** "12/150" beside a tab's name, once its catalog has loaded. */
function TabCount({ entries }: { entries: CatalogEntry[] | null }) {
  if (!entries) return null;
  const { total } = solvedCounts(entries);
  return <Badge variant="light" size="sm" tt="none">{total.solved}/{total.count}</Badge>;
}

/**
 * One catalog: solved tiles (in all, and per difficulty when it has them), filters (name, difficulty, solved,
 * topic) and every problem in a table with a green tick in the last column when solved (`outcome` words it:
 * "Solved" for coding, "Done well" for system design). Clicking a row opens `renderProblem`, whose window has
 * **Practice in interview** (`onPractice`).
 */
function ProblemList({ entries, error, topicLabel, outcome, renderProblem, onPractice }: {
  entries: CatalogEntry[] | null;
  error: string | null;
  /** What the topic filter and column are called, e.g. "Concepts". */
  topicLabel: string;
  outcome: Outcome;
  renderProblem: (entry: CatalogEntry) => ReactNode;
  /** Opens the start form with this problem chosen. */
  onPractice: (entry: CatalogEntry) => void;
}) {
  const [filter, setFilter] = useState<CatalogFilter>(NO_FILTER);
  const [viewing, setViewing] = useState<CatalogEntry | null>(null);
  const all = useMemo(() => entries ?? [], [entries]);
  const shown = useMemo(() => filterCatalog(all, filter), [all, filter]);
  const counts = useMemo(() => solvedCounts(all), [all]);
  const topics = useMemo(() => topicCounts(all), [all]);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [topicSearch, setTopicSearch] = useState('');
  const hasDifficulty = all.some((e) => e.difficulty);
  // What the Filters popup has set (search and solved sit on the row).
  const activeFilters = filter.topics.length + (filter.difficulty ? 1 : 0);

  if (error) return <Alert color="red">{error}</Alert>;
  if (!entries) return <Group justify="center" p="xl"><Loader /></Group>;

  return (
    <Stack gap="md">
      {/* Only with difficulties: a lone "All problems" tile would repeat the tab's count. */}
      {hasDifficulty && (
        <SimpleGrid cols={{ base: 2, md: 4 }}>
          <SolvedTile label="All problems" solved={counts.total.solved} count={counts.total.count} color="accent"
            outcome={outcome} />
          {counts.byDifficulty.map((d) => (
            <SolvedTile key={d.difficulty} label={DIFFICULTY_LABEL[d.difficulty]} solved={d.solved} count={d.count}
              color={DIFFICULTY_COLOR[d.difficulty]} outcome={outcome} />
          ))}
        </SimpleGrid>
      )}

      <Group gap="sm">
        <TextInput style={{ flex: '1 1 260px' }} placeholder={`Search by name, description or ${topicLabel.toLowerCase().replace(/s$/, '')}`}
          aria-label="Search problems" leftSection={<IconSearch size={16} />} value={filter.search}
          onChange={(e) => setFilter({ ...filter, search: e.currentTarget.value })}
          rightSection={filter.search && (
            <UnstyledButton aria-label="Clear search" onClick={() => setFilter({ ...filter, search: '' })}>
              <IconX size={14} />
            </UnstyledButton>
          )} />
        <SegmentedControl aria-label="Attempted" value={filter.status}
          onChange={(s) => setFilter({ ...filter, status: s as AttemptFilter })}
          data={[{ value: 'ALL', label: 'All' }, { value: 'ATTEMPTED', label: 'Attempted' },
            { value: 'NOT_ATTEMPTED', label: 'Not attempted' }]} />
        <Popover position="bottom-end" width={560} shadow="md" opened={filtersOpen} onChange={setFiltersOpen}>
          <Popover.Target>
            <Button variant={activeFilters ? 'light' : 'default'} leftSection={<IconFilter size={16} />}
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
                  <SegmentedControl fullWidth aria-label="Difficulty" value={filter.difficulty ?? 'ANY'}
                    onChange={(d) => setFilter({ ...filter, difficulty: d === 'ANY' ? null : d as Difficulty })}
                    data={[{ value: 'ANY', label: 'Any' }, { value: 'EASY', label: 'Easy' },
                      { value: 'MEDIUM', label: 'Medium' }, { value: 'HARD', label: 'Hard' }]} />
                </div>
              )}
              <Stack gap={6}>
                <Text size="xs" fw={600} c="dimmed" tt="uppercase">{topicLabel}</Text>
                <TextInput size="xs" placeholder={`Find a ${topicLabel.toLowerCase().replace(/s$/, '')}`} data-autofocus
                  aria-label={`Find a ${topicLabel.toLowerCase().replace(/s$/, '')}`} leftSection={<IconSearch size={14} />}
                  value={topicSearch} onChange={(e) => setTopicSearch(e.currentTarget.value)} />
                <ScrollArea.Autosize mah={300} type="auto" offsetScrollbars>
                  <Chip.Group multiple value={filter.topics} onChange={(t) => setFilter({ ...filter, topics: t })}>
                    <Group gap={6}>
                      {topics.filter(({ topic }) => topic.toLowerCase().includes(topicSearch.trim().toLowerCase()))
                        .map(({ topic, count }) => (
                          <Chip key={topic} value={topic} size="xs" variant="light">{topic} · {count}</Chip>
                        ))}
                    </Group>
                  </Chip.Group>
                </ScrollArea.Autosize>
              </Stack>
              <Group justify="space-between">
                <Button variant="subtle" color="gray" size="xs" disabled={activeFilters === 0}
                  onClick={() => setFilter({ ...filter, difficulty: null, topics: [] })}>
                  Clear filters
                </Button>
                <Button size="xs" onClick={() => setFiltersOpen(false)}>Done</Button>
              </Group>
            </Stack>
          </Popover.Dropdown>
        </Popover>
      </Group>
      {/* The popup's filters in use, each removable. */}
      {activeFilters > 0 && (
        <Group gap={6}>
          {filter.difficulty && (
            <FilterPill label={DIFFICULTY_LABEL[filter.difficulty]} onRemove={() => setFilter({ ...filter, difficulty: null })} />
          )}
          {filter.topics.map((t) => (
            <FilterPill key={t} label={t} onRemove={() => setFilter({ ...filter, topics: filter.topics.filter((x) => x !== t) })} />
          ))}
        </Group>
      )}

      <Text size="xs" c="dimmed">{shown.length} of {all.length} problems</Text>
      <Paper withBorder>
        <ScrollArea type="auto">
          <Table highlightOnHover verticalSpacing="sm" miw={760}>
            <Table.Thead>
              <Table.Tr>
                <Table.Th>Problem</Table.Th>
                {hasDifficulty && <Table.Th w={100}>Difficulty</Table.Th>}
                <Table.Th>{topicLabel}</Table.Th>
                <Table.Th w={240}>Last attempt</Table.Th>
                <Table.Th w={96} ta="center">{outcome.column}</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {shown.map((e) => (
                <Table.Tr key={e.key} onClick={() => setViewing(e)} style={{ cursor: 'pointer' }}>
                  <Table.Td>
                    <Anchor component="button" type="button" fw={600} c="inherit"
                      onClick={(ev) => { ev.stopPropagation(); setViewing(e); }}>
                      {e.title}
                    </Anchor>
                  </Table.Td>
                  {hasDifficulty && <Table.Td><DifficultyBadge difficulty={e.difficulty} /></Table.Td>}
                  <Table.Td>
                    <Group gap={4}>
                      {e.topics.slice(0, SHOWN_TOPICS).map((t) => <Badge key={t} size="sm" variant="light" tt="none">{t}</Badge>)}
                      {e.topics.length > SHOWN_TOPICS && (
                        <Badge size="sm" variant="default" tt="none">+{e.topics.length - SHOWN_TOPICS}</Badge>
                      )}
                    </Group>
                  </Table.Td>
                  <Table.Td>
                    <Text size="sm" c="dimmed">{e.lastAttempt ? attemptLabel(e.lastAttempt) : 'Not attempted'}</Text>
                  </Table.Td>
                  <Table.Td>{e.solved && <Group justify="center"><SolvedMark outcome={outcome} /></Group>}</Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
          {shown.length === 0 && <Text size="sm" c="dimmed" ta="center" p="lg">No problem matches these filters.</Text>}
        </ScrollArea>
      </Paper>

      {/* The title and footer stay put while the problem scrolls. */}
      <Modal opened={viewing !== null} onClose={() => setViewing(null)} size="min(1200px, calc(100vw - 48px))"
        padding="xl" centered classNames={{ content: 'pinned-modal', body: 'pinned-modal-body' }}
        title={viewing && (
          <Group gap="xs">
            {viewing.solved && <SolvedMark size={20} outcome={outcome} />}
            <Title order={3}>{viewing.title}</Title>
            <DifficultyBadge difficulty={viewing.difficulty} />
          </Group>
        )}>
        {viewing && (
          <Stack gap="md" className="pinned-modal-stack">
            <ScrollArea className="pinned-modal-scroll" type="auto" offsetScrollbars>
              {renderProblem(viewing)}
            </ScrollArea>
            <Group justify="flex-end" pt="md">
              <Button variant="default" onClick={() => setViewing(null)}>Close</Button>
              <Button leftSection={<IconPlayerPlay size={16} />}
                onClick={() => { const entry = viewing; setViewing(null); onPractice(entry); }}>
                Practice in interview
              </Button>
            </Group>
          </Stack>
        )}
      </Modal>
    </Stack>
  );
}

/** A system design problem as a candidate may see it before a round: what it is, how it's posed, what it covers. */
function DesignSummary({ problem }: { problem: DesignProblemSummary | undefined }) {
  if (!problem) return null;
  return (
    <Stack gap="md">
      <Text>{problem.description}</Text>
      <div>
        <Text size="xs" c="dimmed" tt="uppercase" fw={600} mb={4}>How the interviewer poses it</Text>
        <Text fs="italic">“{problem.prompt}”</Text>
      </div>
      <div>
        <Text size="xs" c="dimmed" tt="uppercase" fw={600} mb={4}>Topics covered</Text>
        <Group gap={4}>{problem.topics.map((t) => <Badge key={t} variant="light" tt="none">{t}</Badge>)}</Group>
      </div>
    </Stack>
  );
}

/**
 * Both problem catalogs on a page of their own, as tabs (Coding, System design; `?tab=design` opens the second):
 * how many the candidate chosen in the header has solved, then every problem with a green tick when solved.
 * Coding problems open as a round shows them (written up first if they never were). A problem's **Practice in
 * interview** opens the start form here, set to its round type with the problem chosen. A button at the
 * right of the tabs opens the tab's reference page (`?view=reference`): the Big O cheat sheet or the back-of-the-envelope estimation page.
 */
export default function ProblemsPage() {
  const { candidates, active } = useCandidates();
  const ready = candidates !== null;
  const candidateId = active?.id ?? null;
  const [params, setParams] = useSearchParams();
  const tab: Tab = params.get('tab') === 'design' ? 'design' : 'coding';
  /** `?view=reference` shows the open tab's reference page instead of its problems. */
  const reference = params.get('view') === 'reference';
  /** The address of a tab; coding is the default, so it needs none. */
  const tabParams = (t: Tab): Record<string, string> => (t === 'design' ? { tab: 'design' } : {});
  const coding = useAsync(() => (ready ? api.problems.list(candidateId) : Promise.resolve(null)), [ready, candidateId]);
  const design = useAsync(() => (ready ? api.designProblems.list(candidateId) : Promise.resolve(null)),
    [ready, candidateId]);
  const codingList = useMemo(() => (coding.data ? codingEntries(coding.data) : null), [coding.data]);
  const designList = useMemo(() => (design.data ? designEntries(design.data) : null), [design.data]);
  const designBySlug = useMemo(() => new Map((design.data ?? []).map((p) => [p.slug, p])), [design.data]);
  const [practice, setPractice] = useState<StartPreset | null>(null);
  const practise = (roundType: RoundType) => (e: CatalogEntry) => setPractice({ roundType, problems: [e.key] });

  // A page of its own; it is added to the history, so the browser's Back returns to the problems too.
  if (reference) {
    const page = { title: REFERENCE[tab], onBack: () => setParams(tabParams(tab)) };
    return tab === 'design' ? <EstimationReference {...page} /> : <BigOReference {...page} />;
  }

  return (
    <Stack gap="lg">
      <Tabs value={tab} onChange={(v) => setParams(tabParams(v === 'design' ? 'design' : 'coding'), { replace: true })}
        className="page-tabs">
        <Group justify="space-between" mb="md">
          <Tabs.List>
            <Tabs.Tab value="coding" fz="lg" fw={600} rightSection={<TabCount entries={codingList} />}>Coding</Tabs.Tab>
            <Tabs.Tab value="design" fz="lg" fw={600} rightSection={<TabCount entries={designList} />}>System design</Tabs.Tab>
          </Tabs.List>
          {/* The open tab's reference page. */}
          <Button variant="default" leftSection={<IconBook size={16} />}
            onClick={() => setParams({ ...tabParams(tab), view: 'reference' })}>
            {REFERENCE[tab]}
          </Button>
        </Group>
        <Tabs.Panel value="coding">
          <ProblemList entries={codingList} error={coding.error} topicLabel="Concepts" outcome={OUTCOME.coding}
            onPractice={practise('CODING')}
            renderProblem={(e) => e.problemId !== undefined && (
              <CodingStatement problemId={e.problemId} written={!!e.written} onWritten={coding.reload} />
            )} />
        </Tabs.Panel>
        <Tabs.Panel value="design">
          <ProblemList entries={designList} error={design.error} topicLabel="Topics" outcome={OUTCOME.design}
            onPractice={practise('SYSTEM_DESIGN')}
            renderProblem={(e) => <DesignSummary problem={designBySlug.get(e.key)} />} />
        </Tabs.Panel>
      </Tabs>
      {/* Mounted only when asked for, so the page doesn't load the form's companies and round types. */}
      {practice && <StartInterviewModal opened preset={practice} onClose={() => setPractice(null)} />}
    </Stack>
  );
}
