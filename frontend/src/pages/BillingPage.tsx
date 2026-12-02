import { Alert, Anchor, Badge, Card, Group, Loader, SegmentedControl, SimpleGrid, Stack, Table, Text, Title } from '@mantine/core';
import { IconChartBar, IconTable } from '@tabler/icons-react';
import { useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { api, formatDate } from '../api';
import { ACTION_LABELS, DAY_SERIES, dayTotal, formatDay, formatTokens, share, type DaySeriesKey } from '../billing';
import { UsageBarChart } from '../components/UsageBarChart';
import { ModelTable, TokensCell } from '../components/UsageTables';
import type { DayUsage } from '../types';
import { useAsync } from '../useAsync';

const RANGES = [
  { value: '7', label: '7 days' },
  { value: '30', label: '30 days' },
  { value: '90', label: '90 days' },
];

/**
 * AI token usage (Settings → Billing): totals, tokens per day by what they were for, per interview attempt (deleted
 * interviews included), Nikolai, and by model and activity. Everything comes from the backend's usage ledger.
 */
export default function BillingPage() {
  const [days, setDays] = useState('30');
  const { data, error, loading } = useAsync(() => api.billing.usage(Number(days)), [days]);
  const interviews = data?.sources.find((s) => s.source === 'INTERVIEW')?.totals;

  return (
    <Stack gap="lg">
      <Group justify="space-between" align="flex-end">
        <div>
          <Title order={2}>Billing</Title>
          <Text c="dimmed">
            AI tokens used by interviews, Nikolai and problem write-ups. Usage is kept when an interview is deleted.
          </Text>
        </div>
        <SegmentedControl value={days} onChange={setDays} data={RANGES} />
      </Group>

      {error && <Alert color="red">{error}</Alert>}
      {!data && loading && <Loader />}
      {data && (
        <>
          <SimpleGrid cols={{ base: 2, md: 4 }}>
            <Stat label="Total tokens" value={formatTokens(data.totals.totalTokens)}
              detail={`${data.totals.calls.toLocaleString()} AI calls`} />
            <Stat label="Interviews" value={formatTokens(interviews?.totalTokens ?? 0)}
              detail={`${share(interviews?.totalTokens ?? 0, data.totals.totalTokens)} of all tokens`} />
            <Stat label="Nikolai" value={formatTokens(data.nikolai.totals.totalTokens)}
              detail={`${data.nikolai.conversations} conversation${data.nikolai.conversations === 1 ? '' : 's'}`} />
            <Stat label="Served from cache" value={share(data.totals.cacheReadTokens,
              data.totals.inputTokens + data.totals.cacheReadTokens + data.totals.cacheWriteTokens)}
              detail={`${formatTokens(data.totals.cacheReadTokens)} prompt tokens`} />
          </SimpleGrid>

          <ChartCard title="Tokens per day" subtitle={`${formatDay(data.from)} – ${formatDay(data.to)}`}
            days={data.days} series={DAY_SERIES.map((s) => s.key)} />

          <Card>
            <Title order={4} mb="xs">Interviews</Title>
            {data.interviews.length === 0 ? <Text c="dimmed" size="sm">No interview used AI in this period.</Text> : (
              <Table.ScrollContainer minWidth={560}>
                <Table highlightOnHover>
                  <Table.Thead>
                    <Table.Tr>
                      <Table.Th>Interview</Table.Th>
                      <Table.Th>Attempt</Table.Th>
                      <Table.Th>Last used</Table.Th>
                      <Table.Th ta="right">Calls</Table.Th>
                      <Table.Th ta="right">Tokens</Table.Th>
                    </Table.Tr>
                  </Table.Thead>
                  <Table.Tbody>
                    {data.interviews.map((i) => (
                      <Table.Tr key={i.interviewId ?? 'none'}>
                        <Table.Td>
                          <Group gap="xs" wrap="nowrap">
                            {i.interviewId !== null && !i.deleted
                              ? <Anchor component={Link} to={`/interviews/${i.interviewId}`} size="sm">{i.label}</Anchor>
                              : <Text size="sm" c={i.interviewId === null ? 'dimmed' : undefined}>{i.label}</Text>}
                            {i.deleted && <Badge color="gray" variant="light" size="sm">Deleted</Badge>}
                          </Group>
                        </Table.Td>
                        <Table.Td>{i.attempt ? `#${i.attempt}` : '—'}</Table.Td>
                        <Table.Td><Text size="sm" c="dimmed">{formatDate(i.lastUsedAt)}</Text></Table.Td>
                        <Table.Td ta="right" className="tabular">{i.totals.calls}</Table.Td>
                        <Table.Td ta="right" className="tabular">
                          <TokensCell totals={i.totals} />
                        </Table.Td>
                      </Table.Tr>
                    ))}
                  </Table.Tbody>
                </Table>
              </Table.ScrollContainer>
            )}
          </Card>

          <ChartCard title="Nikolai" days={data.days} series={['nikolai']}
            subtitle={`${formatTokens(data.nikolai.totals.totalTokens)} tokens · ${data.nikolai.totals.calls} calls · `
              + `${data.nikolai.conversations} conversation${data.nikolai.conversations === 1 ? '' : 's'}`}
            footer={data.nikolai.models.length > 0 && (
              <Text size="xs" c="dimmed">
                {data.nikolai.models.map((m) => `${m.model}: ${formatTokens(m.totals.totalTokens)}`).join(' · ')}
              </Text>
            )} />

          <SimpleGrid cols={{ base: 1, md: 2 }}>
            <Card>
              <Title order={4} mb="xs">By model</Title>
              <ModelTable models={data.models} />
            </Card>
            <Card>
              <Title order={4} mb="xs">By activity</Title>
              {data.actions.length === 0 ? <Text c="dimmed" size="sm">Nothing yet.</Text> : (
                <Table>
                  <Table.Thead>
                    <Table.Tr>
                      <Table.Th>Activity</Table.Th>
                      <Table.Th ta="right">Calls</Table.Th>
                      <Table.Th ta="right">Tokens</Table.Th>
                      <Table.Th ta="right">Share</Table.Th>
                    </Table.Tr>
                  </Table.Thead>
                  <Table.Tbody>
                    {data.actions.map((a) => (
                      <Table.Tr key={a.action}>
                        <Table.Td>{ACTION_LABELS[a.action] ?? a.action}</Table.Td>
                        <Table.Td ta="right" className="tabular">{a.totals.calls}</Table.Td>
                        <Table.Td ta="right" className="tabular"><TokensCell totals={a.totals} /></Table.Td>
                        <Table.Td ta="right" className="tabular">
                          {share(a.totals.totalTokens, data.totals.totalTokens)}
                        </Table.Td>
                      </Table.Tr>
                    ))}
                  </Table.Tbody>
                </Table>
              )}
            </Card>
          </SimpleGrid>
        </>
      )}
    </Stack>
  );
}

function Stat({ label, value, detail }: { label: string; value: string; detail: string }) {
  return (
    <Card>
      <Text size="sm" c="dimmed">{label}</Text>
      <Text fz={28} fw={700} className="tabular">{value}</Text>
      <Text size="xs" c="dimmed">{detail}</Text>
    </Card>
  );
}

/** A per-day chart with a Chart/Table switch (the table is the accessible, exact view). */
function ChartCard({ title, subtitle, days, series, footer }: {
  title: string;
  subtitle: string;
  days: DayUsage[];
  series: DaySeriesKey[];
  footer?: ReactNode;
}) {
  const [view, setView] = useState('chart');
  const shown = DAY_SERIES.filter((s) => series.includes(s.key));
  return (
    <Card>
      <Group justify="space-between" mb="sm">
        <div>
          <Title order={4}>{title}</Title>
          <Text size="sm" c="dimmed">{subtitle}</Text>
        </div>
        <SegmentedControl size="xs" value={view} onChange={setView} data={[
          { value: 'chart', label: <Group gap={4} wrap="nowrap"><IconChartBar size={14} />Chart</Group> },
          { value: 'table', label: <Group gap={4} wrap="nowrap"><IconTable size={14} />Table</Group> },
        ]} />
      </Group>
      {view === 'chart' ? <UsageBarChart days={days} series={series} /> : (
        <Table.ScrollContainer minWidth={360} mah={320}>
          <Table stickyHeader>
            <Table.Thead>
              <Table.Tr>
                <Table.Th>Day</Table.Th>
                {shown.map((s) => <Table.Th key={s.key} ta="right">{s.label}</Table.Th>)}
                {shown.length > 1 && <Table.Th ta="right">Total</Table.Th>}
                <Table.Th ta="right">Calls</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {[...days].reverse().map((d) => (
                <Table.Tr key={d.date}>
                  <Table.Td>{formatDay(d.date, true)}</Table.Td>
                  {shown.map((s) => <Table.Td key={s.key} ta="right" className="tabular">{d[s.key].toLocaleString()}</Table.Td>)}
                  {shown.length > 1 && (
                    <Table.Td ta="right" className="tabular" fw={600}>{dayTotal(d, series).toLocaleString()}</Table.Td>
                  )}
                  <Table.Td ta="right" className="tabular">{d.calls}</Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {footer && <div style={{ marginTop: 'var(--mantine-spacing-sm)' }}>{footer}</div>}
    </Card>
  );
}
