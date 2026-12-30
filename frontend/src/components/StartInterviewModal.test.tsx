import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { renderWithMantine } from '../test/render';
import { api } from '../api';
import type { Candidate, RoundTypeInfo } from '../types';
import StartInterviewModal from './StartInterviewModal';

const base = { summary: 'How it runs.', openEndedFollowUps: false, topicCategories: [], topics: [], phases: [] };
const TYPES: RoundTypeInfo[] = [
  { ...base, type: 'STANDARD', label: 'Standard', unit: 'question', units: 'questions', minQuestions: 1, maxQuestions: 10,
    defaultQuestions: 5, minutesPerQuestion: 12, planning: 'AI' },
  { ...base, type: 'CODING', label: 'Coding (DSA)', unit: 'problem', units: 'problems', minQuestions: 1, maxQuestions: 2,
    defaultQuestions: 2, minutesPerQuestion: 30, planning: 'CATALOG' },
  { ...base, type: 'SYSTEM_DESIGN', label: 'System Design', unit: 'problem', units: 'problems', minQuestions: 1,
    maxQuestions: 1, defaultQuestions: 1, minutesPerQuestion: 60, planning: 'CATALOG', topics: ['Caching'] },
];

const candidate = (id: number, name: string): Candidate => ({ id, name, resumeFileName: `${name.toLowerCase()}.pdf`,
  resumeContentType: 'application/pdf', resumeTextChars: 900, createdAt: '2026-11-01T10:00:00Z',
  resumeUpdatedAt: '2026-11-01T10:00:00Z', voiceEnrolledAt: null, interviewCount: 0 });
const CANDIDATES = [candidate(1, 'Alex'), candidate(2, 'Sam')];

/** The labels of the settings column's fields, top to bottom. */
const order = (labels: string[]) => labels.map((l) => screen.queryAllByText(l)[0])
  .filter(Boolean).sort((a, b) => (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING ? -1 : 1))
  .map((e) => e.textContent);

describe('StartInterviewModal', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    // jsdom has no font loading API; Mantine's autosizing Textarea listens to it.
    Object.defineProperty(document, 'fonts', { configurable: true,
      value: { addEventListener: () => {}, removeEventListener: () => {}, ready: Promise.resolve() } });
    vi.spyOn(api.companies, 'list').mockResolvedValue([]);
    vi.spyOn(api.topics, 'catalog').mockResolvedValue({ maxTopics: 8, maxTopicChars: 60, categories: [], aliases: {} });
    vi.spyOn(api.roundTypes, 'list').mockResolvedValue(TYPES);
    vi.spyOn(api.designProblems, 'list').mockResolvedValue([]);
    vi.spyOn(api.problems, 'list').mockResolvedValue([]);
    vi.spyOn(api.candidates, 'list').mockResolvedValue(CANDIDATES);
    localStorage.clear();
  });

  const open = () => renderWithMantine(<MemoryRouter><StartInterviewModal opened onClose={() => {}} /></MemoryRouter>);

  it('orders the settings: introduction, round type, topics, then the round name and description', async () => {
    open();
    expect(await screen.findByRole('radio', { name: 'System Design' })).toBeTruthy();
    expect(order(['Start with an introduction', 'Round type', 'Focus topics', 'Round name', 'Round description', 'Format']))
      .toEqual(['Start with an introduction', 'Round type', 'Focus topics', 'Round name', 'Round description', 'Format']);
    expect((screen.getByRole('textbox', { name: 'Questions' }) as HTMLInputElement).disabled).toBe(false);
    // Five standard questions at 12 minutes each.
    expect(screen.getByRole('button', { name: /Start interview · ~60 min/ })).toBeTruthy();
  });

  it('keeps the count but fixes it for system design, and drops the round name and description', async () => {
    open();
    await userEvent.click(await screen.findByRole('radio', { name: 'System Design' }));
    const count = screen.getByRole('textbox', { name: 'Problems' }) as HTMLInputElement;
    expect(count.disabled).toBe(true);
    expect(count.value).toBe('1');
    expect(screen.queryByText('Round name')).toBeNull();
    expect(screen.queryByText('Round description')).toBeNull();
    expect(order(['Round type', 'Problem', 'Format'])).toEqual(['Round type', 'Problem', 'Format']);

    // Choosing from the catalog: Start waits for a problem.
    await userEvent.click(screen.getByText('Choose from the catalog'));
    expect((screen.getByRole('button', { name: /Start interview/ }) as HTMLButtonElement).disabled).toBe(true);
  });

  it('lets a coding round set its count until problems are chosen', async () => {
    open();
    await userEvent.click(await screen.findByRole('radio', { name: 'Coding (DSA)' }));
    expect((screen.getByRole('textbox', { name: 'Problems' }) as HTMLInputElement).disabled).toBe(false);
    expect(screen.getByRole('button', { name: /Start interview · ~60 min/ })).toBeTruthy();
    await userEvent.click(screen.getByText('Choose from the catalog'));
    expect((screen.getByRole('textbox', { name: 'Problems' }) as HTMLInputElement).disabled).toBe(true);
  });
  it('uses the candidate chosen in the header without asking, and fetches the catalog for them', async () => {
    localStorage.setItem('candidate:active', '2');
    const problems = vi.spyOn(api.problems, 'list');
    open();
    await screen.findByRole('radio', { name: 'Coding (DSA)' });
    expect(await screen.findByText("Hi, Sam! Let's set up your next mock interview.")).toBeTruthy();
    // No candidate picker: the form uses whoever is chosen in the header.
    expect(screen.queryByRole('radiogroup', { name: 'Candidate' })).toBeNull();
    expect(screen.queryByText('Sam')).toBeNull();
    await userEvent.click(screen.getByRole('radio', { name: 'Coding (DSA)' }));
    expect(problems).toHaveBeenLastCalledWith(2);
  });
});
