import { Stack, Table, Text, Tooltip } from '@mantine/core';
import { formatTokens } from '../billing';
import type { ModelUsage, UsageTotals } from '../types';

/** Total tokens with the input/output/cache split on hover. */
export function TokensCell({ totals }: { totals: UsageTotals }) {
  return (
    <Tooltip multiline label={
      <Stack gap={0}>
        <Text size="xs">Input {totals.inputTokens.toLocaleString()}</Text>
        <Text size="xs">Cache read {totals.cacheReadTokens.toLocaleString()}</Text>
        <Text size="xs">Cache write {totals.cacheWriteTokens.toLocaleString()}</Text>
        <Text size="xs">Output {totals.outputTokens.toLocaleString()}</Text>
      </Stack>
    }>
      <span>{formatTokens(totals.totalTokens)}</span>
    </Tooltip>
  );
}

export function ModelTable({ models }: { models: ModelUsage[] }) {
  if (models.length === 0) return <Text c="dimmed" size="sm">Nothing yet.</Text>;
  return (
    <Table.ScrollContainer minWidth={420}>
      <Table>
        <Table.Thead>
          <Table.Tr>
            <Table.Th>Model</Table.Th>
            <Table.Th ta="right">Calls</Table.Th>
            <Table.Th ta="right">Input</Table.Th>
            <Table.Th ta="right">Cached</Table.Th>
            <Table.Th ta="right">Output</Table.Th>
            <Table.Th ta="right">Total</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {models.map((m) => (
            <Table.Tr key={`${m.provider}/${m.model}`}>
              <Table.Td>
                <Text size="sm">{m.model}</Text>
                <Text size="xs" c="dimmed">{m.provider}</Text>
              </Table.Td>
              <Table.Td ta="right" className="tabular">{m.totals.calls}</Table.Td>
              <Table.Td ta="right" className="tabular">{formatTokens(m.totals.inputTokens)}</Table.Td>
              <Table.Td ta="right" className="tabular">
                {formatTokens(m.totals.cacheReadTokens + m.totals.cacheWriteTokens)}
              </Table.Td>
              <Table.Td ta="right" className="tabular">{formatTokens(m.totals.outputTokens)}</Table.Td>
              <Table.Td ta="right" className="tabular" fw={600}>{formatTokens(m.totals.totalTokens)}</Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  );
}
