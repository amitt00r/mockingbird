import { Badge, Group, List, SimpleGrid, Stack, Table, Text } from '@mantine/core';
import type { ReactNode } from 'react';
import { AVAILABILITY, ESTIMATION_PRACTICE, FORMULAS, formatLatency, LATENCIES, LATENCY_DECADES, latencyPosition, PER_DAY,
  PERIODS, POWERS, SIZES, STEPS, THROUGHPUT, UNIT_TRICKS, WORKED_EXAMPLE, type LatencyGroup } from '../estimation';
import { ReferencePage, ReferenceSection, type ReferenceProps } from './ReferencePage';

/** The sidebar's links. `assistant/ReferencePages` mirrors these ids by hand, so change both together. */
const SECTIONS = [
  { id: 'method', label: 'Method' },
  { id: 'shortcuts', label: 'Shortcuts' },
  { id: 'latency', label: 'Operation times' },
  { id: 'capacity', label: 'Capacity and sizes' },
  { id: 'availability', label: 'Availability' },
  { id: 'example', label: 'Worked example' },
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

/** Problems → System design → Back-of-the-envelope estimation: shortcuts, operation times, and practice. */
export function EstimationReference(page: ReferenceProps) {
  return (
    <ReferencePage {...page} sections={SECTIONS} practice={PRACTICE}>
      {/* The method: the steps to follow out loud. */}
      <ReferenceSection id="method" title="The method" hint="Interviewers judge how you get there, not the exact number.">
        <List type="ordered" spacing="xs">
          {STEPS.map((s) => <List.Item key={s.title}><Text span fw={600}>{s.title}.</Text> {s.detail}</List.Item>)}
        </List>
      </ReferenceSection>

      {/* Shortcuts: formulas, then rates, periods, powers and unit tricks. */}
      <ReferenceSection id="shortcuts" title="Shortcuts" hint="The one to know by heart: a day is about 100,000 (10⁵) seconds.">
        <Stack gap="lg">
          <Facts head={['To get', 'Formula', 'Example']} rows={FORMULAS.map((f) => [f.name, f.formula, f.example])} />
          <SimpleGrid cols={{ base: 1, md: 2 }} spacing="xl">
            <Facts head={['Per day', 'Use', 'Exact']} rows={PER_DAY.map((p) => [p.perDay, p.quick, p.exact])} />
            <Facts head={['Period', 'Use', 'Exact']} rows={PERIODS.map((p) => [p.period, p.quick, p.exact])} />
          </SimpleGrid>
          <Facts head={['Power', 'Name', 'Bytes', 'Close to']} rows={POWERS.map((p) => [p.ten, p.name, `1 ${p.unit}`, p.two])} />
          <div>
            <Text size="sm" fw={600} mb="xs">Multiply units, not zeros</Text>
            <Group gap="xs">{UNIT_TRICKS.map((t) => <Badge key={t} variant="light" size="lg" tt="none">{t}</Badge>)}</Group>
          </div>
        </Stack>
      </ReferenceSection>

      {/* Operation times: the chart, then what to take from it. */}
      <ReferenceSection id="latency" title="How long operations take"
        hint={`Rounded for current hardware; older lists show slower disks. Each of the ${LATENCY_DECADES} steps from 1 ns to 1 s is ten times longer, so a slightly longer bar is a lot slower.`}>
        <LatencyChart />
        <List size="sm" spacing={4} mt="md">
          <List.Item>Memory is about 1,000 times faster than a random SSD read, and 100,000 times faster than a disk seek.</List.Item>
          <List.Item>Reading in order beats jumping around, most of all on hard disks.</List.Item>
          <List.Item>Distance is the slowest thing here, and hardware can’t fix it: move the data closer.</List.Item>
        </List>
      </ReferenceSection>

      {/* Capacity and sizes: what one machine handles, and how big things are. */}
      <ReferenceSection id="capacity" title="Capacity and sizes" hint="Starting points for one machine. Say they are assumptions.">
        <Stack gap="lg">
          <Facts head={['Component', 'Handles about', 'Keep in mind']} rows={THROUGHPUT.map((t) => [t.component, t.handles, t.note])} />
          <Facts head={['Item', 'Typical size']} rows={SIZES.map((s) => [s.item, s.size])} />
        </Stack>
      </ReferenceSection>

      {/* Availability: what each number of nines allows. */}
      <ReferenceSection id="availability" title="Availability" hint="How much downtime each target allows.">
        <Facts head={['Target', 'Name', 'Per year', 'Per day']} rows={AVAILABILITY.map((a) => [a.target, a.nines, a.year, a.day])} />
      </ReferenceSection>

      {/* Worked example: assumptions, the sums, and what they mean for the design. */}
      <ReferenceSection id="example" title="Worked example" hint={WORKED_EXAMPLE.title}>
        <Text size="sm" mb="sm">{WORKED_EXAMPLE.assumptions}</Text>
        <Facts head={['Estimate', 'Working', 'Result']} rows={WORKED_EXAMPLE.lines.map((l) => [l.label, l.working,
          <Text key="result" span inherit fw={600}>{l.result}</Text>])} />
        <Text size="sm" mt="md"><Text span inherit fw={600}>What it means:</Text> {WORKED_EXAMPLE.meaning}</Text>
      </ReferenceSection>
    </ReferencePage>
  );
}
