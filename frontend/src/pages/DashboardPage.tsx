import { Alert, Anchor, Badge, Card, Group, Loader, SegmentedControl, Select, SimpleGrid, Stack, Table, Tabs, Text, Title } from '@mantine/core';
import { IconChartBar, IconTable } from '@tabler/icons-react';
import { useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { api, formatDate, scoreColor } from '../api';
import { InterviewStats, Stat } from '../components/InterviewStats';
import { ScoreBarChart } from '../components/ScoreBarChart';
import { formatAverage, sortTopics, TOPIC_SORTS, type TopicSort } from '../progress';
import type { RoundProgress, RoundType, RoundTypeInfo, TopicProgress } from '../types';
import { useAsync } from '../useAsync';

/**
 * The candidate's dashboard (header → Dashboard): the overall tiles, then a tab per round type with the average score
 * on each topic as bars, over every completed interview (reattempts included), from GET /api/progress.
 */
export default function DashboardPage() {
  const progress = useAsync(() => api.progress.dashboard());
  const finished = useAsync(() => api.interviews.list(['COMPLETED', 'ABANDONED']));
  const roundTypes = useAsync(() => api.roundTypes.list());
  const [tab, setTab] = useState<string | null>(null);
  const error = progress.error ?? finished.error;
  const rounds = progress.data?.rounds ?? [];
  // Until a tab is picked, open the first round type that has been practised.
  const current = tab ?? (rounds.find((r) => r.interviews > 0) ?? rounds[0])?.roundType ?? null;
  const labelOf = (type: RoundType) => roundTypes.data?.find((t) => t.type === type)?.label ?? type;

  return (
    <Stack gap="lg">
      <div>
        <Title order={2}>Dashboard</Title>
        <Text c="dimmed">
          How you score on each topic, by round type, over every completed interview. Skipped questions count as 0.
        </Text>
      </div>

      {error && <Alert color="red">{error}</Alert>}
      {finished.data && <InterviewStats interviews={finished.data} />}
      {!progress.data && progress.loading && <Loader />}
      {rounds.length > 0 && (
        <Tabs value={current} onChange={setTab} keepMounted={false} className="page-tabs">
          <Tabs.List mb="md">
            {rounds.map((r) => (
              <Tabs.Tab key={r.roundType} value={r.roundType} fz="lg" fw={600} rightSection={
                <Badge size="sm" variant="light" color={r.interviews ? undefined : 'gray'}>{r.interviews}</Badge>
              }>
                {labelOf(r.roundType)}
              </Tabs.Tab>
            ))}
          </Tabs.List>
          {rounds.map((r) => (
            <Tabs.Panel key={r.roundType} value={r.roundType}>
              <RoundPanel round={r} label={labelOf(r.roundType)}
                info={roundTypes.data?.find((t) => t.type === r.roundType)} />
            </Tabs.Panel>
          ))}
        </Tabs>
      )}
    </Stack>
  );
}

function RoundPanel({ round, label, info }: { round: RoundProgress; label: string; info?: RoundTypeInfo }) {
  const [sort, setSort] = useState<TopicSort>('weakest');
  const [open, setOpen] = useState<string | null>(null);
  const toggle = (key: string) => setOpen(open === key ? null : key);
  const topics = sortTopics(round.topics, sort);

  if (round.interviews === 0) {
    return (
      <Card>
        <Text c="dimmed">Complete a {label.toLowerCase()} round to see your scores by topic here.</Text>
      </Card>
    );
  }

  return (
    <Stack gap="md">
      <SimpleGrid cols={{ base: 2, md: 4 }}>
        <Stat label="Average score" value={round.averageScore === null ? '—' : String(round.averageScore)}
          color={scoreColor(round.averageScore, 100)} hint="Interview total, out of 100" />
        <Stat label="Best score" value={round.bestScore === null ? '—' : String(round.bestScore)}
          color={scoreColor(round.bestScore, 100)} />
        <Stat label="Interviews" value={String(round.interviews)} />
        <Stat label="Questions scored" value={String(round.questions)} hint={plural(round.topics.length, 'topic')} />
      </SimpleGrid>

      <ChartCard title="Average score by topic" subtitle="Out of 10 · click a topic to see its questions"
        controls={round.topics.length > 1 && (
          <Select w={170} size="xs" value={sort} onChange={(v) => setSort((v ?? 'weakest') as TopicSort)}
            data={TOPIC_SORTS} allowDeselect={false} aria-label={`Sort ${label} topics`} />
        )}
        chart={<ScoreBarChart open={open} onToggle={toggle} bars={topics.map((t) => ({
          key: t.topic,
          label: t.topic,
          detail: plural(t.questions, 'question') + (t.skipped ? ` · ${t.skipped} skipped` : ''),
          value: t.averageScore,
          tooltip: <TopicTooltip topic={t} />,
          expanded: <History topic={t} />,
        }))} />}
        table={<TopicTable topics={topics} />} />

      {round.phases.some((p) => p.reached > 0) && (
        <ChartCard title="Average score by phase" subtitle="Out of 10, over the interviews that reached each phase"
          chart={<ScoreBarChart bars={round.phases.map((p) => ({
            key: p.phase,
            label: info?.phases.find((i) => i.phase === p.phase)?.label ?? p.phase,
            detail: `Reached in ${p.reached} of ${round.interviews}`,
            value: p.averageScore,
          }))} />}
          table={
            <Table>
              <Table.Thead>
                <Table.Tr><Table.Th>Phase</Table.Th><Table.Th ta="right">Average</Table.Th><Table.Th ta="right">Reached</Table.Th></Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {round.phases.map((p) => (
                  <Table.Tr key={p.phase}>
                    <Table.Td>{info?.phases.find((i) => i.phase === p.phase)?.label ?? p.phase}</Table.Td>
                    <Table.Td ta="right" className="tabular">{formatAverage(p.averageScore)}</Table.Td>
                    <Table.Td ta="right" className="tabular">{p.reached} of {round.interviews}</Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          } />
      )}
    </Stack>
  );
}

/** A chart with a Chart/Table switch, as on the Billing page (the table is the exact, accessible view). */
function ChartCard({ title, subtitle, controls, chart, table }: {
  title: string;
  subtitle: string;
  controls?: ReactNode;
  chart: ReactNode;
  table: ReactNode;
}) {
  const [view, setView] = useState('chart');
  return (
    <Card>
      <Group justify="space-between" mb="sm">
        <div>
          <Title order={4}>{title}</Title>
          <Text size="sm" c="dimmed">{subtitle}</Text>
        </div>
        <Group gap="xs">
          {view === 'chart' && controls}
          <SegmentedControl size="xs" value={view} onChange={setView} data={[
            { value: 'chart', label: <Group gap={4} wrap="nowrap"><IconChartBar size={14} />Chart</Group> },
            { value: 'table', label: <Group gap={4} wrap="nowrap"><IconTable size={14} />Table</Group> },
          ]} />
        </Group>
      </Group>
      {view === 'chart' ? chart : <Table.ScrollContainer minWidth={560}>{table}</Table.ScrollContainer>}
    </Card>
  );
}

function TopicTooltip({ topic: t }: { topic: TopicProgress }) {
  const line = (label: string, value: string) => (
    <Group gap="md" justify="space-between" wrap="nowrap">
      <Text size="xs">{label}</Text>
      <Text size="xs" className="tabular">{value}</Text>
    </Group>
  );
  return (
    <>
      {line('Average', `${formatAverage(t.averageScore)} / 10`)}
      {line('Best', t.bestScore === null ? '—' : `${t.bestScore} / 10`)}
      {line('Latest', t.latestScore === null ? '—' : `${t.latestScore} / 10`)}
      {line('Questions', `${t.questions}${t.skipped ? ` (${t.skipped} skipped)` : ''}`)}
      {t.lastPractised && line('Last practised', formatDate(t.lastPractised))}
    </>
  );
}

function TopicTable({ topics }: { topics: TopicProgress[] }) {
  return (
    <Table>
      <Table.Thead>
        <Table.Tr>
          <Table.Th>Topic</Table.Th>
          <Table.Th ta="right">Questions</Table.Th>
          <Table.Th ta="right">Average</Table.Th>
          <Table.Th ta="right">Best</Table.Th>
          <Table.Th ta="right">Latest</Table.Th>
          <Table.Th>Last practised</Table.Th>
        </Table.Tr>
      </Table.Thead>
      <Table.Tbody>
        {topics.map((t) => (
          <Table.Tr key={t.topic}>
            <Table.Td>{t.topic}</Table.Td>
            <Table.Td ta="right" className="tabular">{t.questions}{t.skipped > 0 && ` (${t.skipped} skipped)`}</Table.Td>
            <Table.Td ta="right" className="tabular">{formatAverage(t.averageScore)}</Table.Td>
            <Table.Td ta="right" className="tabular">{t.bestScore ?? '—'}</Table.Td>
            <Table.Td ta="right" className="tabular">{t.latestScore ?? '—'}</Table.Td>
            <Table.Td>{t.lastPractised ? formatDate(t.lastPractised) : '—'}</Table.Td>
          </Table.Tr>
        ))}
      </Table.Tbody>
    </Table>
  );
}

/** Every scored question on a topic, newest first, each linking to its report. */
function History({ topic }: { topic: TopicProgress }) {
  return (
    <Stack gap={6}>
      {topic.history.map((q, n) => (
        <Group key={`${q.interviewId}-${n}`} justify="space-between" wrap="nowrap" gap="md">
          <div style={{ minWidth: 0 }}>
            <Anchor component={Link} to={`/interviews/${q.interviewId}`} size="sm" lineClamp={1}
              onClick={(e) => e.stopPropagation()}>{q.title}</Anchor>
            <Text size="xs" c="dimmed">
              {q.companyName}{q.attempt > 1 && ` · attempt ${q.attempt}`}
              {q.completedAt && ` · ${formatDate(q.completedAt)}`}
            </Text>
          </div>
          {q.skipped ? <Badge color="orange" variant="outline">Skipped</Badge> : (
            <Badge color={scoreColor(q.score, 10)} variant="light" className="tabular">{q.score}/10</Badge>
          )}
        </Group>
      ))}
    </Stack>
  );
}

const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? '' : 's'}`;
