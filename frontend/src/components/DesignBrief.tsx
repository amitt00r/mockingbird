import { List, SimpleGrid, Stack, Text } from '@mantine/core';
import type { DesignProblem } from '../types';

/** A design problem's interviewer brief, shown in the report once the interview is over. */
export default function DesignBrief({ design }: { design: DesignProblem }) {
  const sections: [string, string[]][] = [
    ['In scope', design.functional],
    ['Out of scope', design.outOfScope],
    ['Scale', design.scale],
    ['Constraints', design.nonFunctional],
    ['A sound design usually has', design.components],
    ['Worth a deep dive', design.deepDives],
    ['Common mistakes', design.pitfalls],
  ];
  return (
    <Stack gap="sm">
      <Text size="sm" c="dimmed">What the interviewers knew: the requirements they answered from, and what a strong design covers.</Text>
      <SimpleGrid cols={{ base: 1, sm: 2 }} spacing="md">
        {sections.filter(([, items]) => items.length > 0).map(([heading, items]) => (
          <div key={heading}>
            <Text size="sm" fw={600} mb={4}>{heading}</Text>
            <List size="sm" spacing={2}>{items.map((item, i) => <List.Item key={i}>{item}</List.Item>)}</List>
          </div>
        ))}
      </SimpleGrid>
    </Stack>
  );
}
