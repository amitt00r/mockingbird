import { Alert, Anchor, Button, Group, Modal, NumberInput, Paper, Select, SegmentedControl, SimpleGrid, Stack, Switch, Text, TextInput, Textarea, ThemeIcon, Title } from '@mantine/core';
import { IconAdjustments, IconBriefcase, IconPlayerPlay, IconRocket, IconUserPlus } from '@tabler/icons-react';
import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { setActiveCandidate, useCandidates } from '../candidates';
import { firstName } from '../nikolai';
import CandidateFormModal from './CandidateFormModal';
import TopicPicker from './TopicPicker';
import ProblemChooser, { type ChoiceMode } from './ProblemChooser';
import CodingStatement from './CodingStatement';
import { codingEntries, designEntries, topicCounts } from '../catalog';
import type { InterviewMode, RoundType, RoundTypeInfo, TopicCatalog } from '../types';
import { INTERVIEW_PAUSE, usePref } from '../preferences';
import { useAsync } from '../useAsync';

type Field = 'targetRole' | 'jobDescription' | 'companyId' | 'mode' | 'answerPauseSeconds' | 'roundName'
  | 'roundDescription' | 'topics' | 'questionCount' | 'problems';
type Errors = Partial<Record<Field, string>>;

const MIN_JOB_DESCRIPTION = 50;
const MAX_ROUND_NAME = 100;
const MAX_ROUND_DESCRIPTION = 2000;

/** Used until GET /api/round-types answers (the backend's STANDARD format). */
const FALLBACK_TYPE: RoundTypeInfo = {
  type: 'STANDARD', label: 'Standard', summary: '', unit: 'question', units: 'questions', minQuestions: 1,
  maxQuestions: 10, defaultQuestions: 5, minutesPerQuestion: 12, openEndedFollowUps: false, planning: 'AI', topicCategories: [], topics: [],
  phases: [],
};

/** Seconds of silence before a hands-free answer is submitted (the backend accepts 3-60). */
const PAUSE_OPTIONS = INTERVIEW_PAUSE.options;

/**
 * The catalog limited to what a round type suggests: its own topic list when it has one (kept in their categories),
 * else its categories (all of it when it names none).
 */
function catalogFor(catalog: TopicCatalog | null, type: RoundTypeInfo): TopicCatalog | null {
  if (!catalog) return catalog;
  if (type.topics.length > 0) {
    return {
      ...catalog,
      categories: catalog.categories
        .map((c) => ({ ...c, topics: c.topics.filter((t) => type.topics.includes(t)) }))
        .filter((c) => c.topics.length > 0),
    };
  }
  if (type.topicCategories.length === 0) return catalog;
  return { ...catalog, categories: catalog.categories.filter((c) => type.topicCategories.includes(c.name)) };
}

/** Catalog topics a round type doesn't suggest: dropped from the choice when switching to it. */
function topicsOutside(catalog: TopicCatalog | null, type: RoundTypeInfo): Set<string> {
  const shown = new Set(catalogFor(catalog, type)?.categories.flatMap((c) => c.topics) ?? []);
  return new Set(catalog?.categories.flatMap((c) => c.topics).filter((t) => !shown.has(t)) ?? []);
}

function capitalise(s: string): string {
  return s.charAt(0).toUpperCase() + s.slice(1);
}

/** Shown in turn while the server checks the details and Claude plans the interview. */
const STAGES = ['Checking your details…', 'Planning your interview…', 'Writing your questions…',
  'Briefing your interviewers…'];

/** Values the form opens with, e.g. a catalog round with one problem already chosen ("Practice in interview"). */
export interface StartPreset {
  roundType: RoundType;
  /** Catalog slugs, chosen in "Choose from the catalog". */
  problems: string[];
}

/**
 * The start-interview form in a large modal: details about the candidate on the left, interview settings (company,
 * format, round, focus topics) on the right. Opened by the /interviews/new route over the dashboard, and by the
 * Problems page with a `preset` (applied each time it opens).
 */
export default function StartInterviewModal({ opened, onClose, preset }: {
  opened: boolean;
  onClose: () => void;
  preset?: StartPreset | null;
}) {
  const navigate = useNavigate();
  const { data: companies } = useAsync(api.companies.list);
  const { data: topicCatalog } = useAsync(api.topics.catalog);
  const { data: roundTypes } = useAsync(api.roundTypes.list);
  // Catalog rounds (coding, system design): the problems are either picked by the app (on topics) or chosen.
  const [choice, setChoice] = useState<ChoiceMode>('auto');
  const [chosen, setChosen] = useState<string[]>([]);
  const [designTopic, setDesignTopic] = useState<string | null>(null);
  // Who takes it: the candidate chosen in the header; choosing another here switches the header too.
  const { candidates, active } = useCandidates();
  const userName = firstName(active?.name);
  const [addingCandidate, setAddingCandidate] = useState(false);
  const [targetRole, setTargetRole] = useState('');
  const [jobDescription, setJobDescription] = useState('');
  const [companyId, setCompanyId] = useState<number | ''>('');
  const [mode, setMode] = useState<InterviewMode>('ONE_ON_ONE');
  const [roundName, setRoundName] = useState('');
  const [roundDescription, setRoundDescription] = useState('');
  const [topics, setTopics] = useState<string[]>([]);
  const [roundType, setRoundType] = useState<RoundType>('STANDARD');
  const [questionCount, setQuestionCount] = useState<number | ''>(FALLBACK_TYPE.defaultQuestions);
  // Off by default: interviews go straight into the questions.
  const [introduction, setIntroduction] = useState(false);
  const type = roundTypes?.find((t) => t.type === roundType) ?? FALLBACK_TYPE;
  // Once the types load, start from the default type's own question count (the server's configured default).
  useEffect(() => {
    const standard = roundTypes?.find((t) => t.type === 'STANDARD');
    if (standard) setQuestionCount(standard.defaultQuestions);
  }, [roundTypes]);
  // Opening with a preset: its round type, with its problems chosen from the catalog (after the default count above).
  useEffect(() => {
    if (!opened || !preset || !roundTypes) return;
    const next = roundTypes.find((t) => t.type === preset.roundType);
    if (!next) return;
    setRoundType(next.type);
    setChoice(preset.problems.length > 0 ? 'choose' : 'auto');
    setChosen(preset.problems.slice(0, next.maxQuestions));
    setQuestionCount(preset.problems.length > 0
      ? Math.min(Math.max(preset.problems.length, next.minQuestions), next.maxQuestions) : next.defaultQuestions);
    setDesignTopic(null);
    setTopics([]);
    setErrors({});
  }, [opened, preset, roundTypes]);
  const maxQuestions = type.maxQuestions;
  // Some types have a fixed number of main questions (system design: one problem), so there's nothing to choose.
  const fixedCount = type.minQuestions === type.maxQuestions;
  const isDesign = type.type === 'SYSTEM_DESIGN';
  const isCatalog = type.planning === 'CATALOG';
  const choosing = isCatalog && choice === 'choose';
  // How long the round is meant to take; the room notes when it runs over.
  const shownCount = choosing ? (chosen.length || Number(questionCount)) : Number(questionCount);
  const plannedMinutes = (shownCount || 0) * type.minutesPerQuestion;
  // The catalog for the chosen type, with this candidate's last attempts.
  const candidateId = active?.id ?? null;
  const { data: designList, loading: designLoading } = useAsync(
    () => (isDesign ? api.designProblems.list(candidateId) : Promise.resolve(null)), [isDesign, candidateId]);
  const isCoding = isCatalog && !isDesign;
  const { data: codingList, loading: codingLoading, reload: reloadCoding } = useAsync(
    () => (isCoding ? api.problems.list(candidateId) : Promise.resolve(null)), [isCoding, candidateId]);
  const entries = useMemo(() => (isDesign ? designEntries(designList ?? [])
    : isCoding ? codingEntries(codingList ?? []) : []), [isDesign, isCoding, designList, codingList]);
  // System design picks on one topic: those the catalog covers well, with how many problems each has.
  const designTopics = useMemo(() => {
    const counts = new Map(topicCounts(entries).map((t) => [t.topic, t.count]));
    return type.topics.map((t) => ({ value: t, label: counts.has(t) ? `${t} (${counts.get(t)} problems)` : t }));
  }, [entries, type.topics]);
  const maxTopics = Math.min(topicCatalog?.maxTopics ?? 8, questionCount || maxQuestions);
  // A round type may suggest only some categories, e.g. DSA topics for coding (typing your own still works).
  const shownCatalog = useMemo(() => catalogFor(topicCatalog, type), [topicCatalog, type]);
  const defaultPause = usePref(INTERVIEW_PAUSE);
  const [answerPause, setAnswerPause] = useState(String(defaultPause));
  // Each time the dialog opens, start from the current default (Settings → Preferences).
  useEffect(() => {
    if (opened) setAnswerPause(String(defaultPause));
  }, [opened, defaultPause]);
  const [starting, setStarting] = useState(false);
  const [stage, setStage] = useState(0);
  const [errors, setErrors] = useState<Errors>({});
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!starting) return;
    setStage(0);
    const timer = setInterval(() => setStage((s) => Math.min(s + 1, STAGES.length - 1)), 2500);
    return () => clearInterval(timer);
  }, [starting]);

  const selected = companies?.find((c) => c.id === companyId);
  const missingSetup = companies !== null && !companies.some((c) => c.interviewerCount > 0);

  /** The same checks the server makes, so most problems show up without a round trip. */
  const check = (): Errors => {
    const found: Errors = {};
    if (targetRole.trim().length > 150) found.targetRole = 'Target role must be 150 characters or fewer.';
    const jd = jobDescription.trim();
    if (jd && jd.length < MIN_JOB_DESCRIPTION) {
      found.jobDescription = `That's too short to be a job description (at least ${MIN_JOB_DESCRIPTION} characters). `
        + 'Paste the full posting or leave it empty.';
    }
    if (roundName.trim().length > MAX_ROUND_NAME) {
      found.roundName = `Round name must be ${MAX_ROUND_NAME} characters or fewer.`;
    }
    if (roundDescription.trim().length > MAX_ROUND_DESCRIPTION) {
      found.roundDescription = `Round description must be ${MAX_ROUND_DESCRIPTION} characters or fewer.`;
    }
    if (questionCount === '' || !Number.isInteger(questionCount) || questionCount < type.minQuestions
      || questionCount > maxQuestions) {
      found.questionCount = `A ${type.label} round has ${type.minQuestions} to ${maxQuestions} ${type.units}.`;
    } else if (!isCatalog && topics.length > maxTopics) {
      found.topics = `Choose at most ${maxTopics} topics: each one needs at least one of the ${questionCount} `
        + `${type.units}.`;
    }
    if (choosing && chosen.length === 0) {
      found.problems = 'Choose a problem from the catalog, or switch to "Pick for me".';
    } else if (isCoding && !choosing && topics.length > maxTopics) {
      found.topics = `Choose at most ${maxTopics} topics: one per problem.`;
    }
    if (!selected) found.companyId = 'Choose a company.';
    else if (selected.interviewerCount === 0) found.companyId = `${selected.name} has no interviewers yet.`;
    else if (mode === 'PANEL' && selected.interviewerCount < 2) {
      found.companyId = `${selected.name} has only one interviewer, but a panel needs at least 2.`;
    }
    return found;
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const found = check();
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0 || !active || companyId === '' || questionCount === '') return;
    setStarting(true);
    try {
      const interview = await api.interviews.start({
        candidateId: active.id, targetRole, jobDescription, companyId, mode,
        // A catalog round's name and description don't shape its problems, so they aren't asked for.
        roundName: isCatalog ? '' : roundName,
        roundDescription: isCatalog ? '' : roundDescription,
        topics: choosing ? [] : isDesign ? (designTopic ? [designTopic] : []) : topics,
        answerPauseSeconds: Number(answerPause), roundType, includeIntroduction: introduction,
        questionCount: choosing ? chosen.length : questionCount,
        problems: choosing ? chosen : [],
      });
      navigate(`/interviews/${interview.id}`);
    } catch (err) {
      // The candidate has no field here, so a problem with them shows as a message.
      if (err instanceof ApiError && err.errors.candidateId) setError(err.errors.candidateId);
      else if (err instanceof ApiError && Object.keys(err.errors).length > 0) setErrors(err.errors as Errors);
      else setError((err as Error).message);
      setStarting(false);
    }
  };

  // Editing a field clears its error.
  const clear = (field: Field) => setErrors(({ [field]: _, ...rest }) => rest);

  // Focus topics: every main question of a standard round, or the concepts problems are picked on in a coding round.
  const topicPicker = (
    <TopicPicker catalog={shownCatalog} value={topics} error={errors.topics} max={maxTopics}
      placeholder={shownCatalog && (type.topics.length > 0 || type.topicCategories.length > 0)
        ? `e.g. ${shownCatalog.categories.flatMap((c) => c.topics).slice(0, 2).join(', ')}` : undefined}
      onChange={(t) => { setTopics(t); clear('topics'); }}
      description={isCatalog
        ? (topics.length > 0 ? `Each ${type.unit} is picked on one of these, in this order.`
          : `Leave empty for any. You won't get a ${type.unit} you did well on in the last 3 months or saw in the last week.`)
        : topics.length > 0
          ? 'Every main question is about these topics, shared out in this order. Follow-ups stay on topic.'
          : 'Leave empty to let the round, your resume and the company guide the questions.'} />
  );

  return (
    <Modal opened={opened} onClose={onClose} size="min(1200px, calc(100vw - 48px))" padding="xl"
      classNames={{ content: 'start-form', body: 'start-form-body' }}
      centered closeOnClickOutside={!starting} closeOnEscape={!starting} withCloseButton={!starting}
      title={
        <Group gap="sm" wrap="nowrap">
          <ThemeIcon variant="light" size="lg"><IconRocket size={20} /></ThemeIcon>
          {/* Greets the candidate chosen in the header by first name. */}
          <Title order={3}>
            {userName ? `Hi, ${userName}! ` : ''}Let's set up your next mock interview.
          </Title>
        </Group>
      }>
      {missingSetup && (
        <Alert color="yellow" mb="md">
          Add a <Anchor component={Link} to="/companies">company</Anchor> with at least one interviewer before starting.
        </Alert>
      )}
      {/* The title, intro and footer stay put; only the fields scroll (.start-form in styles.css). */}
      <form onSubmit={submit} noValidate className="start-form-form">
        <div className="start-form-scroll">
          <SimpleGrid cols={{ base: 1, md: 2 }} spacing="xl" p={4}>
            <Stack gap="xl">
              {/* Who takes it is the candidate chosen in the header; this only shows before anyone is enrolled. */}
              {candidates?.length === 0 && (
                <Alert color="yellow" title="Who is practising?">
                  <Stack gap="xs" align="flex-start">
                    <Text size="sm">Add yourself with your resume. It is read once; every interview is planned from it.</Text>
                    <Button size="xs" leftSection={<IconUserPlus size={14} />} onClick={() => setAddingCandidate(true)}>
                      Add candidate
                    </Button>
                  </Stack>
                </Alert>
              )}
              <Stack gap="md">
                <SectionTitle icon={<IconBriefcase size={16} />} title="Company And Role" />
                <Select label="Company" required placeholder="Select a company…" searchable
                  value={companyId === '' ? null : String(companyId)} error={errors.companyId}
                  onChange={(v) => { setCompanyId(v ? Number(v) : ''); clear('companyId'); }}
                  data={(companies ?? []).map((c) => ({
                    value: String(c.id),
                    label: `${c.name}${c.interviewerCount === 0 ? ' (no interviewers yet)' : ''}`,
                    disabled: c.interviewerCount === 0,
                  }))} />
                {errors.companyId && selected && (
                  <Anchor component={Link} to={`/companies/${selected.id}`} size="sm" mt={-8}>
                    Add interviewers to {selected.name}
                  </Anchor>
                )}
                <TextInput label="Target role" value={targetRole} placeholder="Senior Backend Engineer"
                  error={errors.targetRole}
                  onChange={(e) => { setTargetRole(e.currentTarget.value); clear('targetRole'); }} />
                <Textarea label="Job description" description="Tailors questions to the posting's requirements"
                  autosize minRows={8} maxRows={16} maxLength={20000} value={jobDescription} error={errors.jobDescription}
                  onChange={(e) => { setJobDescription(e.currentTarget.value); clear('jobDescription'); }}
                  placeholder="Paste the job posting" />
              </Stack>
            </Stack>

            <Paper withBorder p="lg" className="settings-panel">
              <Stack gap="md">
                <SectionTitle icon={<IconAdjustments size={16} />} title="Interview Settings" />
                <Switch mt="xs" label="Start with an introduction" checked={introduction}
                  description="You introduce yourself first; turn off to go straight into the questions"
                  onChange={(e) => setIntroduction(e.currentTarget.checked)} />
                <Stack gap={4}>
                  <Group align="flex-end" gap="md" wrap="nowrap">
                    <Stack gap={4} style={{ flex: 1 }}>
                      <Text size="sm" fw={500}>Round type</Text>
                      <SegmentedControl value={roundType} fullWidth
                        onChange={(v) => {
                          const next = roundTypes?.find((t) => t.type === v);
                          if (!next) return;
                          setRoundType(next.type);
                          setQuestionCount(next.defaultQuestions);
                          setChoice('auto');
                          setChosen([]);
                          setDesignTopic(null);
                          clear('problems');
                          const other = topicsOutside(topicCatalog, next);
                          setTopics((t) => t.filter((topic) => !other.has(topic)));
                          clear('questionCount');
                          clear('topics');
                        }}
                        data={(roundTypes ?? [FALLBACK_TYPE]).map((t) => ({ value: t.type, label: t.label }))} />
                    </Stack>
                    {/* Always shown; fixed for system design (one problem), and following the chosen problems in a catalog. */}
                    <NumberInput w={130} label={capitalise(type.units)} min={type.minQuestions}
                      max={maxQuestions} allowDecimal={false} allowNegative={false} clampBehavior="strict"
                      disabled={fixedCount || choosing} value={choosing ? (chosen.length || questionCount) : questionCount}
                      onChange={(v) => { setQuestionCount(typeof v === 'number' ? v : ''); clear('questionCount'); clear('topics'); }} />
                  </Group>
                  {errors.questionCount && <Text size="xs" c="red">{errors.questionCount}</Text>}
                  <Text size="xs" c="dimmed">
                    {type.summary}
                    {fixedCount ? ` Always ${maxQuestions} ${maxQuestions === 1 ? type.unit : type.units}.`
                      : choosing ? ` One ${type.unit} for each you choose, up to ${maxQuestions}.`
                        : ` ${capitalise(type.units)}: ${type.minQuestions}–${maxQuestions}, not counting the introduction.`}
                    {plannedMinutes > 0 && ` About ${plannedMinutes} minutes.`}
                  </Text>
                </Stack>
                {isCatalog && (
                  <ProblemChooser
                    heading={isDesign ? 'Problem' : 'Problems'}
                    hint={isDesign ? 'One system to design per interview.'
                      : `Up to ${maxQuestions} problems. Choose them yourself, or get ones you haven't done recently.`}
                    mode={choice} onModeChange={(m) => { setChoice(m); clear('problems'); clear('topics'); }}
                    entries={entries} loading={isDesign ? designLoading : codingLoading} max={maxQuestions}
                    value={chosen} onChange={(keys) => { setChosen(keys); clear('problems'); }}
                    browserTitle={isDesign ? 'System design problems' : 'Coding problems'}
                    topicLabel={isDesign ? 'Topics' : 'Concepts'}
                    renderProblem={isCoding ? (e) => e.problemId !== undefined && (
                      <CodingStatement problemId={e.problemId} written={!!e.written} onWritten={reloadCoding} />) : undefined}
                    error={errors.problems ?? (isDesign ? errors.topics : undefined)}
                    auto={isDesign ? (
                      <Select label="Topic" placeholder="Any topic" clearable searchable data={designTopics}
                        value={designTopic} onChange={(t) => { setDesignTopic(t); clear('topics'); }}
                        description="You get a problem on it that you haven't done in the last week, or done well in the last 3 months." />
                    ) : topicPicker} />
                )}
                {!isCatalog && topicPicker}
                {/* A standard round is written for its name and description; catalog rounds aren't shaped by them. */}
                {!isCatalog && (
                  <>
                    <TextInput label="Round name" value={roundName} maxLength={MAX_ROUND_NAME}
                      placeholder="Round 2 – Backend deep dive" error={errors.roundName}
                      onChange={(e) => { setRoundName(e.currentTarget.value); clear('roundName'); }} />
                    <Textarea label="Round description" autosize minRows={2} maxRows={6}
                      maxLength={MAX_ROUND_DESCRIPTION} value={roundDescription} error={errors.roundDescription}
                      placeholder="What this round covers and how it's run, e.g. focus on trade-offs and production experience, no puzzles"
                      onChange={(e) => { setRoundDescription(e.currentTarget.value); clear('roundDescription'); }} />
                  </>
                )}
                <Stack gap={4}>
                  <Text size="sm" fw={500}>Format</Text>
                  <SegmentedControl value={mode} fullWidth
                    onChange={(m) => { setMode(m as InterviewMode); clear('mode'); clear('companyId'); }}
                    data={[{ value: 'ONE_ON_ONE', label: 'One-on-one' }, { value: 'PANEL', label: 'Panel' }]} />
                  {errors.mode && <Text size="xs" c="red">{errors.mode}</Text>}
                  <Text size="xs" c="dimmed">
                    The AI picks the company's interviewers who best fit your resume, role and round, and who asks each question.
                  </Text>
                </Stack>
                <Stack gap={4}>
                  <Text size="sm" fw={500}>Pause before your answer is sent</Text>
                  <SegmentedControl value={answerPause} fullWidth onChange={(v) => { setAnswerPause(v); clear('answerPauseSeconds'); }}
                    data={PAUSE_OPTIONS.map((s) => ({ value: String(s), label: `${s}s` }))} />
                  {errors.answerPauseSeconds && <Text size="xs" c="red">{errors.answerPauseSeconds}</Text>}
                  <Text size="xs" c="dimmed">
                    In hands-free mode, your answer is submitted once you have been silent this long; speaking again
                    resets the timer. A shorter pause trains you to keep talking: in a real interview, long silences
                    between thoughts come across as hesitation, so practise thinking out loud. Start at 10s and work
                    down to 5s. Set your default in Settings → Preferences.
                  </Text>
                </Stack>
              </Stack>
            </Paper>
          </SimpleGrid>
        </div>

        <Stack gap="xs" pt="md">
          {Object.keys(errors).length > 0 && <Alert color="red">Please fix the highlighted fields.</Alert>}
          {error && <Alert color="red">{error}</Alert>}
          <Group justify="flex-end" gap="sm">
            {starting && (
              <Text size="sm" c="dimmed">{STAGES[stage]} This can take up to a minute.</Text>
            )}
            <Button variant="default" onClick={onClose} disabled={starting}>Cancel</Button>
            {/* Nothing to start without a candidate, or, choosing from the catalog, until a problem is chosen. */}
            <Button type="submit" size="md" loading={starting} disabled={missingSetup || !active || (choosing && chosen.length === 0)}
              leftSection={<IconPlayerPlay size={18} />} loaderProps={{ type: 'dots' }}>
              Start interview{plannedMinutes > 0 && ` · ~${plannedMinutes} min`}
            </Button>
          </Group>
        </Stack>
      </form>
      <CandidateFormModal opened={addingCandidate} candidate={null} onClose={() => setAddingCandidate(false)}
        onSaved={(saved) => setActiveCandidate(saved.id)} />
    </Modal>
  );
}

function SectionTitle({ icon, title }: { icon: React.ReactNode; title: string }) {
  return (
    <Group gap="xs">
      <ThemeIcon variant="light" size="md" radius="md">{icon}</ThemeIcon>
      <Title order={5}>{title}</Title>
    </Group>
  );
}
