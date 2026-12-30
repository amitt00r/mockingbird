import { Group, List, SimpleGrid, Table, Text } from '@mantine/core';
import { ALGORITHMS, BIG_O_PRACTICE, formatOps, GROWTHS, LIMITS, RECURRENCES, RULES, SORTS, STRUCTURES, TIER_LABEL, tierOf,
  type Cost, type Tier } from '../bigO';
import { ComplexityChart } from './ComplexityChart';
import { ReferencePage, ReferenceSection, type ReferenceProps } from './ReferencePage';

/** The sidebar's links. `assistant/ReferencePages` mirrors these ids by hand, so change both together. */
const SECTIONS = [
  { id: 'growth', label: 'Growth' },
  { id: 'structures', label: 'Data structures' },
  { id: 'sorting', label: 'Sorting' },
  { id: 'algorithms', label: 'Algorithms' },
  { id: 'rules', label: 'Working it out' },
];

/** The popup's questions, and the name their progress is saved under. */
const PRACTICE = { setId: 'big-o', questions: BIG_O_PRACTICE, placeholder: 'Time O(…) because …, space O(…) because …' };

/** A complexity on a tint of its tier's colour. */
function BigO({ children }: { children: string }) {
  if (children === '–') return <Text span c="dimmed">–</Text>;
  return <span className="big-o" data-tier={tierOf(children)}>{children}</span>;
}

/** A table cell with the average cost, and the worst case under it when it differs. */
function CostCell({ cost }: { cost: Cost }) {
  return (
    <Table.Td>
      <BigO>{cost.average}</BigO>
      {cost.worst && <Text size="xs" c="dimmed" mt={4}>worst {cost.worst}</Text>}
    </Table.Td>
  );
}

/** What the three colours mean. */
function TierLegend() {
  return (
    <Group gap="md">
      {(['fast', 'fair', 'slow'] as Tier[]).map((t) => (
        <Group key={t} gap={6}><span className="tier-swatch" data-tier={t} /><Text size="sm">{TIER_LABEL[t]}</Text></Group>
      ))}
    </Group>
  );
}

/** Problems → Coding → Cheat sheet: Big O growth, the costs of data structures and algorithms, and practice. */
export function BigOReference(page: ReferenceProps) {
  return (
    <ReferencePage {...page} sections={SECTIONS} practice={PRACTICE}>
      {/* Growth: the chart, then every notation in words and numbers. */}
      <ReferenceSection id="growth" title="How fast it grows">
        <TierLegend />
        <ComplexityChart />
        <Table mt="md">
          <Table.Thead>
            <Table.Tr>
              <Table.Th>Notation</Table.Th><Table.Th>Looks like</Table.Th>
              <Table.Th ta="right">n = 10</Table.Th><Table.Th ta="right">n = 1,000</Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {GROWTHS.map((g) => (
              <Table.Tr key={g.notation}>
                <Table.Td><BigO>{g.notation}</BigO><Text size="xs" c="dimmed" mt={4}>{g.name}</Text></Table.Td>
                <Table.Td>{g.looksLike}<Text size="xs" c="dimmed">{g.examples}</Text></Table.Td>
                <Table.Td ta="right" className="tabular">{formatOps(g.ops(10))}</Table.Td>
                {/* 1000! is too big for a double. */}
                <Table.Td ta="right" className="tabular">
                  {Number.isFinite(g.ops(1000)) ? formatOps(g.ops(1000)) : 'Never ends'}
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </ReferenceSection>

      {/* Data structures: a cost per operation. */}
      <ReferenceSection id="structures" title="Data structures" hint="Average time for each operation, with the worst case where it differs.">
        <Table>
          <Table.Thead>
            <Table.Tr>
              <Table.Th>Structure</Table.Th><Table.Th>Access</Table.Th><Table.Th>Search</Table.Th>
              <Table.Th>Insert</Table.Th><Table.Th>Delete</Table.Th><Table.Th>Space</Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {STRUCTURES.map((s) => (
              <Table.Tr key={s.name}>
                <Table.Td><Text size="sm" fw={600}>{s.name}</Text>{s.note && <Text size="xs" c="dimmed">{s.note}</Text>}</Table.Td>
                <CostCell cost={s.access} /><CostCell cost={s.search} /><CostCell cost={s.insert} /><CostCell cost={s.remove} />
                <Table.Td><BigO>{s.space}</BigO></Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </ReferenceSection>

      {/* Sorting: best, average, worst, extra space and stability. */}
      <ReferenceSection id="sorting" title="Sorting"
        hint="k is the range of values, d the number of digits. A stable sort keeps equal items in their original order.">
        <Table>
          <Table.Thead>
            <Table.Tr>
              <Table.Th>Algorithm</Table.Th><Table.Th>Best</Table.Th><Table.Th>Average</Table.Th>
              <Table.Th>Worst</Table.Th><Table.Th>Space</Table.Th><Table.Th>Stable</Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {SORTS.map((s) => (
              <Table.Tr key={s.name}>
                <Table.Td fw={600}>{s.name}</Table.Td>
                {[s.best, s.average, s.worst, s.space].map((c, i) => <Table.Td key={i}><BigO>{c}</BigO></Table.Td>)}
                <Table.Td>{s.stable ? 'Yes' : 'No'}</Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
        <Text size="sm" c="dimmed" mt="sm">
          Python’s sort and Java’s sort for objects are Timsort; Java sorts primitives with a quicksort.
        </Text>
      </ReferenceSection>

      {/* Common algorithms: time, space and what to remember. */}
      <ReferenceSection id="algorithms" title="Common algorithms" hint="V is the number of nodes, E the number of edges.">
        <Table>
          <Table.Thead>
            <Table.Tr><Table.Th>Algorithm</Table.Th><Table.Th>Time</Table.Th><Table.Th>Space</Table.Th><Table.Th>Remember</Table.Th></Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {ALGORITHMS.map((a) => (
              <Table.Tr key={a.name}>
                <Table.Td fw={600}>{a.name}</Table.Td>
                <Table.Td><BigO>{a.time}</BigO></Table.Td><Table.Td><BigO>{a.space}</BigO></Table.Td>
                <Table.Td><Text size="sm" c="dimmed">{a.note}</Text></Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </ReferenceSection>

      {/* Working it out: the rules and recurrences, then from the input's size back to a complexity. */}
      <ReferenceSection id="rules" title="Working it out">
        <SimpleGrid cols={{ base: 1, md: 2 }} spacing="xl">
          <div>
            <Text fw={600} mb="xs">Rules</Text>
            <List size="sm" spacing="xs">
              {RULES.map((r) => <List.Item key={r.rule}><Text span inherit fw={600}>{r.rule}.</Text> {r.detail}</List.Item>)}
            </List>
          </div>
          <div>
            <Text fw={600} mb="xs">Recursion</Text>
            <Table>
              <Table.Tbody>
                {RECURRENCES.map((r) => (
                  <Table.Tr key={r.recurrence}>
                    <Table.Td>{r.recurrence}</Table.Td><Table.Td><BigO>{r.result}</BigO></Table.Td>
                    <Table.Td><Text size="sm" c="dimmed">{r.example}</Text></Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </div>
        </SimpleGrid>
        <Text fw={600} mt="lg">From the input size to the complexity you need</Text>
        <Text size="sm" c="dimmed" mb="xs">For about one second, at 10⁸ simple steps a second.</Text>
        <Table>
          <Table.Tbody>
            {LIMITS.map((l) => (
              <Table.Tr key={l.size}>
                <Table.Td className="tabular">{l.size}</Table.Td><Table.Td><BigO>{l.complexity}</BigO></Table.Td>
                <Table.Td><Text size="sm" c="dimmed">{l.think}</Text></Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </ReferenceSection>
    </ReferencePage>
  );
}
