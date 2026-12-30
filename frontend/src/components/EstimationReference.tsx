import { Anchor, Badge, Group, List, SimpleGrid, Stack, Table, Text } from '@mantine/core';
import type { ReactNode } from 'react';
import { AVAILABILITY, CLASSIC_LATENCIES, CONCEPTS, ESTIMATION_PRACTICE, FEED_EXAMPLE, FORMULAS, formatLatency, LATENCIES,
  LATENCY_DECADES, latencyPosition, PER_DAY, PERIODS, POWERS, READING, SIZES, THROUGHPUT,
  TIPS, TWITTER_EXAMPLE, UNIT_TRICKS,
  type Example, type LatencyGroup } from '../estimation';
import { ReferencePage, ReferenceSection, type ReferenceProps } from './ReferencePage';

/** The sidebar's links. `assistant/ReferencePages` mirrors these ids by hand, so change both together. */
const SECTIONS = [
  { id: 'overview', label: 'Overview' },
  { id: 'powers', label: 'Power of two' },
  { id: 'latency', label: 'Latency numbers' },
  { id: 'availability', label: 'Availability' },
  { id: 'shortcuts', label: 'Shortcuts' },
  { id: 'capacity', label: 'Capacity and sizes' },
  { id: 'example', label: 'Worked examples' },
  { id: 'tips', label: 'Tips' },
  { id: 'reading', label: 'Further reading' },
];

/** The popup's questions, and the name their progress is saved under. */
const PRACTICE = { setId: 'estimation', questions: ESTIMATION_PRACTICE, placeholder: 'Write your assumptions and working here' };

/** The chart's groups, in the order shown. */
const GROUPS: LatencyGroup[] = ['CPU and memory', 'Disk', 'Network', 'Services'];
/** 1 ns, 1 µs, 1 ms and 1 s. */
const TICKS = [1, 1e3, 1e6, 1e9].map((ns) => ({ at: latencyPosition(ns), label: ns === 1e9 ? '1 s' : formatLatency(ns) }));

/** A plain table: the first column bold, the rest as given. */
function Facts({ head, rows }: { head: string[]; rows: ReactNode[][] }) {
  return (
    <Table>
      <Table.Thead><Table.Tr>{head.map((h) => <Table.Th key={h}>{h}</Table.Th>)}</Table.Tr></Table.Thead>
      <Table.Tbody>
        {rows.map((row, i) => (
          <Table.Tr key={i}>{row.map((cell, j) => <Table.Td key={j} fw={j === 0 ? 600 : undefined}>{cell}</Table.Td>)}</Table.Tr>
        ))}
      </Table.Tbody>
    </Table>
  );
}

/** Every operation as a bar on a logarithmic axis, its time printed beside its name. */
function LatencyChart() {
  return (
    <div>
      {GROUPS.map((group) => (
        <div key={group}>
          <Text size="sm" fw={600} mt="sm" mb={4}>{group}</Text>
          {LATENCIES.filter((l) => l.group === group).map((l) => (
            <div key={l.operation} className="latency-row">
              <Text size="sm">{l.operation}</Text>
              <Text size="sm" fw={600} ta="right" className="tabular">{formatLatency(l.ns)}</Text>
              <div className="latency-track" aria-hidden>
                {TICKS.map((t) => <span key={t.label} className="latency-grid" style={{ left: `${t.at}%` }} />)}
                {/* 1 ns is the axis's start; give it a sliver so it still shows. */}
                <span className="latency-bar" style={{ width: `${Math.max(1, latencyPosition(l.ns))}%` }} />
              </div>
            </div>
          ))}
        </div>
      ))}
      {/* The axis: an empty name and time, so its labels line up under the bars. */}
      <div className="latency-row" aria-hidden>
        <span /><span />
        <div className="latency-track">
          {TICKS.map((t) => <Text key={t.label} size="xs" c="dimmed" className="latency-tick" style={{ left: `${t.at}%` }}>{t.label}</Text>)}
        </div>
      </div>
    </div>
  );
}

/** One estimate: its assumptions, each sum, and what the numbers mean for the design. */
function ExampleSums({ example }: { example: Example }) {
  return (
    <div>
      <Text fw={600} mb="xs">{example.title}</Text>
      <List size="sm" spacing={2} mb="sm">{example.assumptions.map((a) => <List.Item key={a}>{a}</List.Item>)}</List>
      <Facts head={['Estimate', 'Working', 'Result']} rows={example.lines.map((l) => [l.label, l.working,
        <Text key="result" span inherit fw={600}>{l.result}</Text>])} />
      <Text size="sm" mt="md"><Text span inherit fw={600}>What it means:</Text> {example.meaning}</Text>
    </div>
  );
}

/**
 * Problems → System design → Back-of-the-envelope estimation: what it is, the three sets of numbers to know, shortcuts,
 * examples and tips, with practice in a popup.
 */
export function EstimationReference(page: ReferenceProps) {
  return (
    <ReferencePage {...page} sections={SECTIONS} practice={PRACTICE}>
      {/* Overview: what the technique is and the numbers it rests on. */}
      <ReferenceSection id="overview" title="What it is">
        <Text>
          A quick, rough calculation from a few assumptions and well-known performance numbers. It tells you which designs
          can meet the requirements before you build anything. Interviewers judge how you get there, not the exact number.
        </Text>
        <Text mt="sm" mb="xs">Know these three by heart:</Text>
        <List spacing={4}>
          {CONCEPTS.map((c) => <List.Item key={c.title}><Text span fw={600}>{c.title}:</Text> {c.detail}</List.Item>)}
        </List>
      </ReferenceSection>

      {/* Power of two: the data units, then multiplying them. */}
      <ReferenceSection id="powers" title="Power of two"
        hint="A byte is 8 bits, and an ASCII character takes one byte. Each unit is about 1,000 times the one before.">
        <Facts head={['Power', 'About', 'Full name', 'Short name']} rows={POWERS.map((p) => [p.two, p.approx, p.name, p.unit])} />
        <Text size="sm" fw={600} mt="lg" mb="xs">Multiply units, not zeros</Text>
        <Group gap="xs">{UNIT_TRICKS.map((t) => <Badge key={t} variant="light" size="lg" tt="none">{t}</Badge>)}</Group>
      </ReferenceSection>

      {/* Latency numbers: round figures to use, what to take from them, then the published list they are based on. */}
      <ReferenceSection id="latency" title="Latency numbers"
        hint={`Round figures to use today. Each of the ${LATENCY_DECADES} steps from 1 ns to 1 s is ten times longer, so a slightly longer bar is a lot slower.`}>
        <Text size="sm">1 µs = 1,000 ns. 1 ms = 1,000 µs = 1,000,000 ns.</Text>
        <LatencyChart />
        <Text fw={600} mt="lg" mb="xs">What they tell you</Text>
        <List size="sm" spacing={4}>
          <List.Item>Memory is fast and disk is slow: a disk seek takes 100,000 times as long as a memory read.</List.Item>
          <List.Item>Avoid disk seeks. Reading in order beats jumping around.</List.Item>
          <List.Item>Simple compression is fast, so compress data before sending it over the internet.</List.Item>
          <List.Item>Data centres are often in different regions, and sending data between them takes time. Hardware can’t fix
            distance: move the data closer.</List.Item>
        </List>
        <Text fw={600} mt="lg">The classic list</Text>
        <Text size="sm" c="dimmed" mb="xs">
          Jeff Dean’s figures from 2010, and an estimate for 2020 projected from hardware trends. Some 2020 figures are
          faster than you should count on, so use the round ones above.
        </Text>
        <Facts head={['Operation', '2010', '2020']} rows={CLASSIC_LATENCIES.map((l) => [l.operation,
          l.ns2010 === null ? '–' : formatLatency(l.ns2010), l.ns2020 === null ? '–' : formatLatency(l.ns2020)])} />
      </ReferenceSection>

      {/* Availability: the terms, then what each number of nines allows. */}
      <ReferenceSection id="availability" title="Availability numbers">
        <List size="sm" spacing="xs" mb="md">
          <List.Item><Text span inherit fw={600}>High availability</Text> means running for long stretches without going
            down. It is given as a percentage: 100% is no downtime, and most services are between 99% and 100%.</List.Item>
          <List.Item><Text span inherit fw={600}>An SLA</Text> (service level agreement) is the uptime a provider formally
            promises its customers. Amazon, Google and Microsoft generally promise 99.9% or more.</List.Item>
          <List.Item><Text span inherit fw={600}>Nines</Text> are how uptime is counted: 99.99% is “four nines”. Each extra
            nine allows a tenth of the downtime.</List.Item>
        </List>
        <Facts head={['Uptime', 'Per day', 'Per week', 'Per month', 'Per year']}
          rows={AVAILABILITY.map((a) => [a.target, a.day, a.week, a.month, a.year])} />
      </ReferenceSection>

      {/* Shortcuts: formulas, then rates and periods. */}
      <ReferenceSection id="shortcuts" title="Shortcuts" hint="The one to know by heart: a day is about 100,000 (10⁵) seconds.">
        <Stack gap="lg">
          <Facts head={['To get', 'Formula', 'Example']} rows={FORMULAS.map((f) => [f.name, f.formula, f.example])} />
          <SimpleGrid cols={{ base: 1, md: 2 }} spacing="xl">
            <Facts head={['Per day', 'Use', 'Exact']} rows={PER_DAY.map((p) => [p.perDay, p.quick, p.exact])} />
            <Facts head={['Period', 'Use', 'Exact']} rows={PERIODS.map((p) => [p.period, p.quick, p.exact])} />
          </SimpleGrid>
        </Stack>
      </ReferenceSection>

      {/* Capacity and sizes: what one machine handles, and how big things are. */}
      <ReferenceSection id="capacity" title="Capacity and sizes" hint="Starting points for one machine. Say they are assumptions.">
        <Stack gap="lg">
          <Facts head={['Component', 'Handles about', 'Keep in mind']} rows={THROUGHPUT.map((t) => [t.component, t.handles, t.note])} />
          <Facts head={['Item', 'Typical size']} rows={SIZES.map((s) => [s.item, s.size])} />
        </Stack>
      </ReferenceSection>

      {/* Examples: the classic Twitter one, then one that adds reads, copies and bandwidth. */}
      <ReferenceSection id="example" title="Worked examples" hint="The figures are made up for the exercise; they are not the real companies’ numbers.">
        <Stack gap="xl">
          <ExampleSums example={TWITTER_EXAMPLE} />
          <ExampleSums example={FEED_EXAMPLE} />
        </Stack>
      </ReferenceSection>

      {/* Tips: how to go about it in the interview. */}
      <ReferenceSection id="tips" title="Tips">
        <List type="ordered" spacing="xs">
          {TIPS.map((t) => <List.Item key={t.title}><Text span fw={600}>{t.title}.</Text> {t.detail}</List.Item>)}
        </List>
      </ReferenceSection>

      {/* Further reading: the sources, opened beside the app rather than in its place. */}
      <ReferenceSection id="reading" title="Further reading">
        <List spacing="xs">
          {READING.map((r) => (
            <List.Item key={r.url}><Anchor href={r.url} target="_blank" rel="noreferrer">{r.title}</Anchor></List.Item>
          ))}
        </List>
      </ReferenceSection>
    </ReferencePage>
  );
}
