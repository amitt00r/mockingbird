import { ActionIcon, Alert, Avatar, Badge, Button, Card, Center, Divider, Group, Loader, Progress, RingProgress, SegmentedControl, Select, SimpleGrid, Stack, Tabs, Text, TextInput, ThemeIcon, Title, Tooltip } from '@mantine/core';
import { IconCircleCheck, IconClock, IconPlayerPlay, IconPlus, IconRefresh, IconSearch, IconSparkles, IconTrash, IconTrophy, IconUserPlus } from '@tabler/icons-react';
import { useMemo, useState, type MouseEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, formatDate, formatDuration, roundTypeLabel, scoreColor } from '../api';
import { avatarFor } from '../avatar';
import { useCandidates } from '../candidates';
import { CompanyLogo } from '../components/CompanyLogo';
import AddCandidateButton from '../components/AddCandidateButton';
import StartInterviewModal from '../components/StartInterviewModal';
import { confirmAction, notifyError } from '../feedback';
import type { InterviewSummary } from '../types';
import { useAsync } from '../useAsync';

/** An original interview and its reattempts, oldest attempt first. */
interface Group {
  id: number;
  attempts: InterviewSummary[];
  latest: InterviewSummary;
}

type StatusFilter = 'ALL' | 'COMPLETED' | 'ABANDONED';
type Sort = 'newest' | 'oldest' | 'score';
type Tab = 'past' | 'active';

/**
 * The landing page: the active candidate's interviews in progress and past ones. `starting` (the /interviews/new route)
 * opens the start-interview modal over it.
 */
export default function PastInterviewsPage({ starting = false }: { starting?: boolean }) {
  const navigate = useNavigate();
  const startModal = <StartInterviewModal opened={starting} onClose={() => navigate('/')} />;
  // Loaded once the candidates are, for the one chosen in the header.
  const { candidates, active: candidate } = useCandidates();
  const ready = candidates !== null;
  const candidateId = candidate?.id ?? null;
  const past = useAsync(() => (ready ? api.interviews.list(['COMPLETED', 'ABANDONED'], candidateId)
    : Promise.resolve(null)), [ready, candidateId]);
  const active = useAsync(() => (ready ? api.interviews.list(['IN_PROGRESS'], candidateId) : Promise.resolve(null)),
    [ready, candidateId]);
  const [query, setQuery] = useState('');
  const [companyId, setCompanyId] = useState<string>('ALL');
  const [status, setStatus] = useState<StatusFilter>('ALL');
  const [sort, setSort] = useState<Sort>('newest');
  const [picked, setPicked] = useState<Tab | null>(null);

  const reload = () => {
    past.reload();
    active.reload();
  };

  const groups = useMemo(() => groupAttempts(past.data ?? []), [past.data]);
  const companies = useMemo(() => {
    const byId = new Map<number, string>();
    (past.data ?? []).forEach((i) => byId.set(i.companyId, i.companyName));
    return [...byId].sort((a, b) => a[1].localeCompare(b[1]));
  }, [past.data]);

  const shown = useMemo(() => {
    const q = query.trim().toLowerCase();
    return groups
      .filter((g) => companyId === 'ALL' || String(g.latest.companyId) === companyId)
      .filter((g) => status === 'ALL' || g.latest.status === status)
      .filter((g) => !q || [g.latest.candidateName, g.latest.targetRole ?? '', g.latest.companyName, g.latest.roundName ?? '',
        ...g.latest.focusTopics]
        .some((s) => s.toLowerCase().includes(q)))
      .sort((a, b) => {
        if (sort === 'score') return (bestScore(b) ?? -1) - (bestScore(a) ?? -1);
        const diff = Date.parse(b.latest.startedAt) - Date.parse(a.latest.startedAt);
        return sort === 'newest' ? diff : -diff;
      });
  }, [groups, query, companyId, status, sort]);

  const remove = async (i: InterviewSummary) => {
    if (!await confirmAction({ title: `Delete this ${i.companyName} interview?`,
      message: 'It will be removed with its answers and scores.', confirmLabel: 'Delete', danger: true })) return;
    try {
      await api.interviews.remove(i.id);
      reload();
    } catch (err) {
      notifyError(err, 'Could not delete the interview');
    }
  };

  // Until a tab is picked: Past interviews, or In progress when nothing has finished yet but something is running.
  const tab: Tab = picked ?? (past.data?.length === 0 && (active.data?.length ?? 0) > 0 ? 'active' : 'past');
  const filtering = query !== '' || companyId !== 'ALL' || status !== 'ALL';

  if (candidates?.length === 0) {
    return (
      <>
      {startModal}
      <Center mih="calc(100vh - 160px)">
        <Stack align="center" gap="md" maw={560} ta="center">
          <ThemeIcon size={72} radius="xl" variant="light"><IconUserPlus size={40} /></ThemeIcon>
          <Title order={1}>Who is practising?</Title>
          <Text c="dimmed" size="lg">
            Add yourself with your resume. It is read once, and every interview is planned from it.
          </Text>
          <AddCandidateButton size="lg" iconSize={20} />
        </Stack>
      </Center>
      </>
    );
  }

  if (past.data?.length === 0 && active.data?.length === 0) {
    return (
      <>
      {startModal}
      <Center mih="calc(100vh - 160px)">
        <Stack align="center" gap="md" maw={560} ta="center">
          <ThemeIcon size={72} radius="xl" variant="light"><IconSparkles size={40} /></ThemeIcon>
          <Title order={1}>{candidate ? `${candidate.name} has` : 'You have'} not given any interviews yet</Title>
          <Text c="dimmed" size="lg">Practise with AI interviewers that plan questions from your resume and the role.</Text>
          <Button component={Link} to="/interviews/new" size="lg" leftSection={<IconPlayerPlay size={20} />}>
            Start now
          </Button>
        </Stack>
      </Center>
      </>
    );
  }

  return (
    <Stack gap="xl">
      {startModal}

      <Tabs value={tab} onChange={(v) => setPicked((v ?? 'past') as Tab)} className="page-tabs">
        <Group justify="space-between" align="flex-end" mb="md" wrap="nowrap">
          <Tabs.List>
            <Tabs.Tab value="past" fz="lg" fw={600} rightSection={<CountBadge n={groups.length} />}>Past interviews</Tabs.Tab>
            <Tabs.Tab value="active" fz="lg" fw={600} rightSection={<CountBadge n={active.data?.length ?? 0} />}>In progress</Tabs.Tab>
          </Tabs.List>
          <Button component={Link} to="/interviews/new" leftSection={<IconPlus size={16} />}>Start new</Button>
        </Group>

        <Tabs.Panel value="past">
          <Stack gap="md">
            {past.data && past.data.length > 0 && (
              <Group gap="sm">
                <TextInput style={{ flex: '1 1 240px' }} value={query} onChange={(e) => setQuery(e.currentTarget.value)}
                  placeholder="Search name, role, company or topic" aria-label="Search interviews"
                  leftSection={<IconSearch size={16} />} />
                <Select w={190} value={companyId} onChange={(v) => setCompanyId(v ?? 'ALL')} aria-label="Company"
                  allowDeselect={false}
                  data={[{ value: 'ALL', label: 'All companies' }, ...companies.map(([id, name]) => ({ value: String(id), label: name }))]} />
                <SegmentedControl value={status} onChange={(v) => setStatus(v as StatusFilter)}
                  data={[{ value: 'ALL', label: 'All' }, { value: 'COMPLETED', label: 'Completed' },
                    { value: 'ABANDONED', label: 'Abandoned' }]} />
                <Select w={170} value={sort} onChange={(v) => setSort((v ?? 'newest') as Sort)} aria-label="Sort"
                  allowDeselect={false}
                  data={[{ value: 'newest', label: 'Newest first' }, { value: 'oldest', label: 'Oldest first' },
                    { value: 'score', label: 'Highest score' }]} />
              </Group>
            )}

            {past.loading && <Loader />}
            {past.error && <Alert color="red">{past.error}</Alert>}
            {past.data?.length === 0 && (
              <Text c="dimmed">No finished interviews yet. Finish the one in progress to see it here.</Text>
            )}
            {filtering && shown.length === 0 && groups.length > 0 && (
              <Text c="dimmed">No interviews match these filters.</Text>
            )}

            <SimpleGrid cols={{ base: 1, sm: 2, lg: 3 }} spacing="lg">
              {shown.map((g) => <InterviewCard key={g.id} group={g} />)}
            </SimpleGrid>
          </Stack>
        </Tabs.Panel>

        <Tabs.Panel value="active">
          <Stack gap="sm">
            {active.loading && <Loader />}
            {active.error && <Alert color="red">{active.error}</Alert>}
            {active.data?.length === 0 && <Text c="dimmed">No interview in progress.</Text>}
            <SimpleGrid cols={{ base: 1, md: 2 }} spacing="lg">
              {active.data?.map((i) => <ActiveInterviewCard key={i.id} interview={i} onDelete={() => remove(i)} />)}
            </SimpleGrid>
          </Stack>
        </Tabs.Panel>
      </Tabs>
    </Stack>
  );
}

/**
 * An interview still in progress: a ring of time spent against the planned length (like a past card's score ring)
 * at the top right, the main question being discussed (never a follow-up) on the left: which one, its title in
 * bold, then what it asks, the panel and start date at the bottom left (as on past interview cards), Delete and Resume at the bottom
 * right, and questions answered as a bar along the bottom edge.
 */
function ActiveInterviewCard({ interview: i, onDelete }: { interview: InterviewSummary; onDelete: () => void }) {
  const current = i.currentQuestion;
  const plannedSeconds = i.plannedMinutes * 60;
  const over = plannedSeconds > 0 && i.answeringSeconds > plannedSeconds;
  const unit = i.roundType === 'STANDARD' ? 'Question' : 'Problem';
  return (
    // A column, so the footer sits at the bottom when cards in a row differ in height.
    <Card padding="md" h="100%" style={{ display: 'flex', flexDirection: 'column' }}>
      {/* Two columns: the company and the question on the left, the time dial on the right, so the question starts
          right under the company instead of below the taller dial. */}
      <Group wrap="nowrap" align="flex-start">
        <Stack gap="sm" style={{ flex: 1, minWidth: 0 }}>
          <Group wrap="nowrap">
            <CompanyLogo company={{ name: i.companyName, logoUrl: i.companyLogoUrl }} size={44} />
            <Stack gap={2} style={{ minWidth: 0 }}>
              <Group gap="xs">
                <Text fw={600}>{i.companyName}</Text>
                {i.attempt > 1 && <Badge variant="light" size="sm">Attempt {i.attempt}</Badge>}
              </Group>
              <Text size="sm" c="dimmed" truncate>
                {roundTypeLabel(i.roundType)}{i.targetRole ? ` · ${i.targetRole}` : ''}
              </Text>
            </Stack>
          </Group>

          {/* The main question being discussed (never a follow-up): which one, then a problem's title and prompt, or a
              standard question's text. */}
          <Stack gap={2}>
            <Text size="xs" c="dimmed" tt="uppercase" fw={600}>
              {!current ? 'Not started' : current.number === 0 ? 'Introduction' : `${unit} ${current.number} of ${i.mainQuestions}`}
            </Text>
            {/* A problem has a title, then its prompt; a standard question has only its text, which leads instead. */}
            {current?.title ? (
              <>
                <Text fz="lg" fw={700} truncate>{current.title}</Text>
                <Text c="dimmed" lineClamp={2}>{current.question}</Text>
              </>
            ) : (
              <Text fw={600} lineClamp={3}>{current ? current.question : 'No question asked yet. Resume to begin.'}</Text>
            )}
          </Stack>
        </Stack>

        {/* Time spent against the planned length, shown like a past card's score ring. */}
        <Tooltip label={`${formatDuration(i.answeringSeconds)} spent answering of about ${i.plannedMinutes} min planned. `
          + 'Time away from the room is not counted.'} multiline w={260}>
          <Stack gap={2} align="center">
            <RingProgress size={58} thickness={5} roundCaps
              sections={[{ value: plannedSeconds ? Math.min(100, (i.answeringSeconds / plannedSeconds) * 100) : 0,
                color: over ? 'orange' : 'accent' }]}
              label={<Center c={over ? 'orange' : 'dimmed'}><IconClock size={20} /></Center>}
              aria-label={`${formatDuration(i.answeringSeconds)} of about ${i.plannedMinutes} minutes`} />
            <Text size="xs" fw={600} className="tabular" c={over ? 'orange' : undefined}>
              {formatDuration(i.answeringSeconds)} / {i.plannedMinutes}m
            </Text>
          </Stack>
        </Tooltip>
      </Group>

      <Group justify="space-between" wrap="nowrap" mt="auto" pt="sm" mb="sm">
        {/* The panel and when it started, as on the past interview cards. */}
        <Group gap="xs" wrap="nowrap" style={{ minWidth: 0 }}>
          <Tooltip label={i.interviewers.map((p) => p.name).join(', ')}>
            <Avatar.Group spacing="sm">
              {i.interviewers.map((p) => <Avatar key={p.id} src={avatarFor(p)} size={28} radius="xl" />)}
            </Avatar.Group>
          </Tooltip>
          <Text size="xs" c="dimmed" truncate>{formatDate(i.startedAt)}</Text>
        </Group>
        <Group gap="xs" wrap="nowrap">
          {/* Only originals: deleting is per interview, and a reattempt's history belongs to its original. */}
          {i.retakeOfId === null && (
            <Tooltip label="Delete">
              <ActionIcon variant="subtle" color="red" size="lg" onClick={onDelete} aria-label="Delete">
                <IconTrash size={18} />
              </ActionIcon>
            </Tooltip>
          )}
          <Button component={Link} to={`/interviews/${i.id}`} leftSection={<IconPlayerPlay size={16} />}>
            Resume
          </Button>
        </Group>
      </Group>

      {/* Main questions answered out of those planned, as a bar along the card's bottom edge (time is the ring). */}
      <Card.Section>
        <Progress size={6} radius={0}
          value={i.mainQuestions ? (i.answeredMainQuestions / i.mainQuestions) * 100 : 0}
          aria-label={`${i.answeredMainQuestions} of ${i.mainQuestions} answered`} />
      </Card.Section>
    </Card>
  );
}

function CountBadge({ n }: { n: number }) {
  return <Badge size="sm" variant="light" color={n ? undefined : 'gray'}>{n}</Badge>;
}

function InterviewCard({ group }: { group: Group }) {
  const navigate = useNavigate();
  const [starting, setStarting] = useState(false);
  const i = group.latest;
  const openReport = () => navigate(`/interviews/${i.id}`);

  const reattempt = async (e: MouseEvent) => {
    e.stopPropagation(); // don't also open the report
    setStarting(true);
    try {
      const next = await api.interviews.reattempt(i.id);
      navigate(`/interviews/${next.id}`);
    } catch (err) {
      notifyError(err, 'Could not start the re-attempt');
      setStarting(false);
    }
  };

  return (
    <Card className="hover-card clickable" role="link" tabIndex={0}
      aria-label={`Open the ${i.companyName} interview report`} onClick={openReport}
      onKeyDown={(e) => { if (e.key === 'Enter' && e.target === e.currentTarget) openReport(); }}>
      <Group wrap="nowrap" align="center">
        <CompanyLogo company={{ name: i.companyName, logoUrl: i.companyLogoUrl }} size={48} />
        <Stack gap={2} style={{ flex: 1, minWidth: 0 }}>
          <Group gap={6} wrap="nowrap">
            <Text fw={700} truncate>{i.companyName}</Text>
            {group.attempts.length > 1 && <Badge size="xs" variant="light">{group.attempts.length} attempts</Badge>}
          </Group>
          <Text size="sm" c="dimmed" truncate>
            {roundTypeLabel(i.roundType)} · {i.candidateName}
          </Text>
        </Stack>
        {i.status === 'COMPLETED' ? (
          <Tooltip label={group.attempts.length > 1 ? `Attempt ${i.attempt}: ${i.overallScore} out of 100` : `${i.overallScore} out of 100`}>
            <RingProgress size={58} thickness={5} roundCaps
              sections={[{ value: i.overallScore ?? 0, color: scoreColor(i.overallScore, 100) }]}
              label={<Text ta="center" fw={700} size="sm">{i.overallScore}</Text>} />
          </Tooltip>
        ) : <Badge color="gray" variant="outline">Abandoned</Badge>}
      </Group>

      <SimpleGrid cols={i.scoreAcrossAttempts !== null ? 3 : 2} mt="md">
        <Tooltip label="Main questions answered, out of the questions planned. Follow-ups are not counted.">
          <div>
            <Group gap={4} c="dimmed"><IconCircleCheck size={15} /><Text size="xs">Questions</Text></Group>
            <Text fw={600} className="tabular">
              {i.attemptedQuestions}/{i.plannedQuestions}
              {i.skippedQuestions > 0 && <Text span size="xs" c="dimmed" fw={400}> ({i.skippedQuestions} skipped)</Text>}
            </Text>
          </div>
        </Tooltip>
        <Tooltip label="Interview duration, start to finish">
          <div>
            <Group gap={4} c="dimmed"><IconClock size={15} /><Text size="xs">Duration</Text></Group>
            <Text fw={600} className="tabular">{formatDuration(i.durationSeconds)}</Text>
          </div>
        </Tooltip>
        {i.scoreAcrossAttempts !== null && (
          <Tooltip multiline w={260}
            label={`Over all ${group.attempts.length} attempts: each question counts at its best score, out of 100`}>
            <div>
              <Group gap={4} c="dimmed"><IconTrophy size={15} /><Text size="xs">Overall</Text></Group>
              <Text fw={600} className="tabular" c={scoreColor(i.scoreAcrossAttempts, 100)}>{i.scoreAcrossAttempts}</Text>
            </div>
          </Tooltip>
        )}
      </SimpleGrid>

      <Divider my="sm" />
      <Group justify="space-between" wrap="nowrap">
        <Group gap="xs" wrap="nowrap" style={{ minWidth: 0 }}>
          <Tooltip label={i.interviewers.map((p) => p.name).join(', ')}>
            <Avatar.Group spacing="sm">
              {i.interviewers.map((p) => <Avatar key={p.id} src={avatarFor(p)} size={28} radius="xl" />)}
            </Avatar.Group>
          </Tooltip>
          <Text size="xs" c="dimmed" truncate>
            {formatDate(i.completedAt ?? i.startedAt)}
          </Text>
        </Group>
        {group.attempts.some((a) => a.reattemptable) && (
          <Tooltip label="Re-attempt: answer the same questions again">
            <ActionIcon variant="light" size="lg" onClick={reattempt} loading={starting} aria-label="Re-attempt">
              <IconRefresh size={18} />
            </ActionIcon>
          </Tooltip>
        )}
      </Group>
    </Card>
  );
}

/** Groups reattempts under their original; the latest attempt is the one a card shows. */
function groupAttempts(rows: InterviewSummary[]): Group[] {
  const byOriginal = new Map<number, InterviewSummary[]>();
  rows.forEach((r) => {
    const key = r.retakeOfId ?? r.id;
    byOriginal.set(key, [...(byOriginal.get(key) ?? []), r]);
  });
  return [...byOriginal].map(([id, attempts]) => {
    attempts.sort((a, b) => a.attempt - b.attempt);
    return { id, attempts, latest: attempts.at(-1)! };
  });
}

/** For sorting: the overall score across attempts, else the best attempt's. */
const bestScore = (g: Group) => g.latest.scoreAcrossAttempts ??
  g.attempts.reduce<number | null>((best, a) =>
    a.overallScore !== null && (best === null || a.overallScore > best) ? a.overallScore : best, null);
