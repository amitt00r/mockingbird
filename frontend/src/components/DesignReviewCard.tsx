import { Badge, Card, List, Table, Text, ThemeIcon, Title } from '@mantine/core';
import { IconAlertTriangle } from '@tabler/icons-react';
import { scoreColor } from '../api';
import type { DesignPhase, DesignReview } from '../types';

/** A system design round's scores by phase, with the red flags the interviewers saw. */
export default function DesignReviewCard({ review, phaseLabel }: {
  review: DesignReview;
  phaseLabel: (phase: DesignPhase) => string;
}) {
  return (
    <Card>
      <Title order={3} mb="sm">By phase</Title>
      {review.phases.length > 0 && (
        <Table.ScrollContainer minWidth={480}>
          <Table verticalSpacing="sm">
            <Table.Thead>
              <Table.Tr><Table.Th>Phase</Table.Th><Table.Th>Score</Table.Th><Table.Th>Feedback</Table.Th></Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {review.phases.map((p, i) => (
                <Table.Tr key={p.phase}>
                  <Table.Td><Text fw={600} size="sm" style={{ whiteSpace: 'nowrap' }}>{i + 1}. {phaseLabel(p.phase)}</Text></Table.Td>
                  {/* nowrap + max-content: the long feedback column would otherwise squeeze the badge to "7/…" */}
                  <Table.Td style={{ whiteSpace: 'nowrap' }}>
                    {p.score === null ? <Text c="dimmed" size="sm">Not reached</Text>
                      : <Badge color={scoreColor(p.score, 10)} variant="light" style={{ minWidth: 'max-content' }}>
                          {p.score}/10
                        </Badge>}
                  </Table.Td>
                  <Table.Td><Text size="sm">{p.feedback}</Text></Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {review.redFlags.length > 0 && (
        <>
          <Title order={5} mt="md" mb="xs" c="red">Red flags</Title>
          <List spacing="xs" icon={<ThemeIcon color="red" variant="light" size={20} radius="xl"><IconAlertTriangle size={13} /></ThemeIcon>}>
            {review.redFlags.map((f, i) => <List.Item key={i}>{f}</List.Item>)}
          </List>
        </>
      )}
    </Card>
  );
}
