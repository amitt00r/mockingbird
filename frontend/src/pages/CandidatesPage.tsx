import { Alert, Anchor, Avatar, Badge, Button, Card, Group, Loader, Modal, ScrollArea, SimpleGrid, Stack, Text, Title } from '@mantine/core';
import { IconCheck, IconFileText, IconMicrophone, IconPencil, IconPlus, IconTrash, IconUserPlus } from '@tabler/icons-react';
import { useState } from 'react';
import { api, formatDate } from '../api';
import { candidatesChanged, MAX_CANDIDATES, setActiveCandidate, useCandidates } from '../candidates';
import CandidateFormModal from '../components/CandidateFormModal';
import { confirmAction, notifyError } from '../feedback';
import type { Candidate } from '../types';

/**
 * The enrolled candidates (at most three): each with their resume, read into text once when uploaded, and their own
 * interviews. Deleting one deletes their interviews; companies, interviewers and the catalogs stay.
 */
export default function CandidatesPage() {
  const { candidates, active, loading, error } = useCandidates();
  // undefined: closed; null: adding; a candidate: editing them.
  const [editing, setEditing] = useState<Candidate | null | undefined>(undefined);
  const [reading, setReading] = useState<{ candidate: Candidate; text: string | null } | null>(null);
  const full = (candidates?.length ?? 0) >= MAX_CANDIDATES;

  const remove = async (c: Candidate) => {
    const interviews = c.interviewCount === 0 ? 'They have no interviews yet.'
      : `Their ${c.interviewCount} interview${c.interviewCount === 1 ? '' : 's'}, with every answer and score, `
        + 'will be deleted too.';
    if (!await confirmAction({ title: `Delete ${c.name}?`, message: `${interviews} This can't be undone.`,
      confirmLabel: 'Delete', danger: true })) return;
    try {
      await api.candidates.remove(c.id);
      candidatesChanged();
    } catch (err) {
      notifyError(err, `Could not delete ${c.name}`);
    }
  };

  const showText = async (c: Candidate) => {
    setReading({ candidate: c, text: null });
    try {
      const text = await api.candidates.resumeText(c.id);
      setReading((r) => (r?.candidate.id === c.id ? { candidate: c, text } : r));
    } catch (err) {
      setReading(null);
      notifyError(err, 'Could not load the resume');
    }
  };

  return (
    <Stack gap="lg">
      <Group justify="space-between">
        <div>
          <Title order={2}>Candidates</Title>
          <Text c="dimmed">
            Up to {MAX_CANDIDATES} people can practise here, each with their own resume, interviews and dashboard.
          </Text>
        </div>
        <Button leftSection={<IconPlus size={16} />} disabled={full} onClick={() => setEditing(null)}>
          Add candidate
        </Button>
      </Group>
      {loading && !candidates && <Loader />}
      {error && <Alert color="red">{error}</Alert>}
      {full && <Text size="sm" c="dimmed">All {MAX_CANDIDATES} places are taken. Delete a candidate to add another.</Text>}
      {candidates?.length === 0 && (
        <Card withBorder p="xl">
          <Stack align="center" gap="sm" ta="center">
            <Avatar size={56} color="accent"><IconUserPlus size={28} /></Avatar>
            <Title order={4}>Add yourself to start practising</Title>
            <Text c="dimmed" maw={460}>
              Your resume is read once when you add it; every interview is then planned from it.
            </Text>
            <Button onClick={() => setEditing(null)}>Add candidate</Button>
          </Stack>
        </Card>
      )}
      <SimpleGrid cols={{ base: 1, sm: 2, md: 3 }} spacing="lg">
        {candidates?.map((c) => (
          <Card key={c.id} withBorder p="lg">
            <Stack gap="sm" h="100%">
              <Group justify="space-between" wrap="nowrap">
                <Group gap="sm" wrap="nowrap" miw={0}>
                  <Avatar name={c.name} color="initials" size="lg" />
                  <div style={{ minWidth: 0 }}>
                    <Text fw={600} truncate>{c.name}</Text>
                    <Text size="sm" c="dimmed">
                      {c.interviewCount} interview{c.interviewCount === 1 ? '' : 's'}
                    </Text>
                  </div>
                </Group>
                {c.id === active?.id
                  ? <Badge variant="light" leftSection={<IconCheck size={12} />}>Active</Badge>
                  : <Button size="xs" variant="light" onClick={() => setActiveCandidate(c.id)}>Switch to</Button>}
              </Group>
              <Group gap={6} wrap="nowrap">
                <IconFileText size={16} style={{ flexShrink: 0 }} />
                <Anchor href={api.candidates.resumeUrl(c.id)} target="_blank" size="sm" truncate>
                  {c.resumeFileName ?? 'Resume'}
                </Anchor>
              </Group>
              <Text size="xs" c="dimmed">Resume updated {formatDate(c.resumeUpdatedAt)}</Text>
              {c.voiceEnrolledAt && (
                <Badge variant="light" color="teal" leftSection={<IconMicrophone size={12} />}>Voice profile</Badge>
              )}
              <Group gap="xs" mt="auto" justify="flex-end">
                <Button size="xs" variant="subtle" onClick={() => showText(c)}>View text</Button>
                <Button size="xs" variant="default" leftSection={<IconPencil size={14} />} onClick={() => setEditing(c)}>
                  Edit
                </Button>
                <Button size="xs" variant="subtle" color="red" leftSection={<IconTrash size={14} />} onClick={() => remove(c)}>
                  Delete
                </Button>
              </Group>
            </Stack>
          </Card>
        ))}
      </SimpleGrid>

      <CandidateFormModal opened={editing !== undefined} candidate={editing ?? null} onClose={() => setEditing(undefined)}
        onSaved={(saved) => { if (editing === null) setActiveCandidate(saved.id); }} />
      <Modal opened={reading !== null} onClose={() => setReading(null)} size="lg" centered
        title={reading ? `${reading.candidate.name}'s resume, as the interviewers read it` : ''}>
        {reading?.text == null ? <Loader /> : (
          <ScrollArea.Autosize mah="70vh">
            <Text size="sm" style={{ whiteSpace: 'pre-wrap' }}>{reading.text}</Text>
          </ScrollArea.Autosize>
        )}
      </Modal>
    </Stack>
  );
}
