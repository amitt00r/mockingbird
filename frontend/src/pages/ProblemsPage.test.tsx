import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { renderWithMantine } from '../test/render';
import { api } from '../api';
import type { CodingCatalogItem, DesignProblemSummary, RoundTypeInfo } from '../types';
import ProblemsPage from './ProblemsPage';

const coding = (id: number, title: string, difficulty: CodingCatalogItem['difficulty'], solved: boolean): CodingCatalogItem => ({
  id, slug: title.toLowerCase().replace(/ /g, '-'), title, difficulty, kind: 'FUNCTION',
  concepts: difficulty === 'EASY' ? ['Hashing'] : ['Design', 'Hashing'],
  companies: [], written: true, summary: `${title} summary.`, solved,
  lastAttempt: solved ? { at: new Date().toISOString(), status: 'ANSWERED', score: 8 } : null,
});
const DESIGN: DesignProblemSummary[] = [
  { slug: 'url-shortener', title: 'URL Shortener', description: 'Short links.', prompt: 'Design a URL shortener.',
    aliases: [], topics: ['Caching'], companies: [], lastAttempt: null, solved: false },
  { slug: 'chat-system', title: 'Chat Messaging System', description: 'Real-time messaging.', prompt: 'Design a chat app.',
    aliases: [], topics: ['Distributed Systems'], companies: [], solved: true,
    lastAttempt: { at: new Date().toISOString(), status: 'ANSWERED', score: 7 } },
];

const base = { summary: 'How it runs.', openEndedFollowUps: false, topicCategories: [], topics: [], phases: [] };
const TYPES: RoundTypeInfo[] = [
  { ...base, type: 'STANDARD', label: 'Standard', unit: 'question', units: 'questions', minQuestions: 1, maxQuestions: 10,
    defaultQuestions: 5, minutesPerQuestion: 12, planning: 'AI' },
  { ...base, type: 'CODING', label: 'Coding (DSA)', unit: 'problem', units: 'problems', minQuestions: 1, maxQuestions: 2,
    defaultQuestions: 2, minutesPerQuestion: 30, planning: 'CATALOG' },
  { ...base, type: 'SYSTEM_DESIGN', label: 'System Design', unit: 'problem', units: 'problems', minQuestions: 1,
    maxQuestions: 1, defaultQuestions: 1, minutesPerQuestion: 60, planning: 'CATALOG', topics: ['Caching'] },
];

const rows = () => screen.getAllByRole('row').slice(1);
const solvedTitles = (mark = 'Solved') => rows().filter((r) => within(r).queryByRole('img', { name: mark }))
  .map((r) => within(r).getByRole('button').textContent);

describe('ProblemsPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
    vi.spyOn(api.candidates, 'list').mockResolvedValue([]);
    vi.spyOn(api.problems, 'list').mockResolvedValue([coding(1, 'Two Sum', 'EASY', true), coding(2, 'LRU Cache', 'MEDIUM', false)]);
    vi.spyOn(api.designProblems, 'list').mockResolvedValue(DESIGN);
    vi.spyOn(api.companies, 'list').mockResolvedValue([]);
    vi.spyOn(api.topics, 'catalog').mockResolvedValue({ maxTopics: 8, maxTopicChars: 60, categories: [], aliases: {} });
    vi.spyOn(api.roundTypes, 'list').mockResolvedValue(TYPES);
    vi.spyOn(api.problems, 'statement').mockResolvedValue(null as never);
    // jsdom has no font loading API; Mantine's autosizing Textarea listens to it.
    Object.defineProperty(document, 'fonts', { configurable: true,
      value: { addEventListener: () => {}, removeEventListener: () => {}, ready: Promise.resolve() } });
  });

  /** The start form's round type and the problem card chosen in it. */
  const startForm = async () => {
    const form = (await screen.findByText(/Let's set up your next mock interview/)).closest('.mantine-Modal-content') as HTMLElement;
    return within(form);
  };

  const open = (url = '/problems') => renderWithMantine(<MemoryRouter initialEntries={[url]}><ProblemsPage /></MemoryRouter>);

  it('lists coding problems with a tick on the solved ones, and filters to the ones not attempted', async () => {
    open();
    expect(await screen.findByText('Two Sum')).toBeTruthy();
    expect(solvedTitles()).toEqual(['Two Sum']);
    expect(within(screen.getByRole('tabpanel')).getByLabelText('All problems: 1 of 2 solved')).toBeTruthy();
    await userEvent.click(screen.getByRole('radio', { name: 'Not attempted' }));
    expect(rows().map((r) => within(r).getByRole('button').textContent)).toEqual(['LRU Cache']);
  });

  it('filters by difficulty and concept from the Filters popup, showing them as removable pills', async () => {
    open();
    await screen.findByText('Two Sum');
    // Difficulty lives in the popup, not on the row.
    expect(screen.queryByRole('radio', { name: 'Easy' })).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'Filters' }));
    await userEvent.click(await screen.findByRole('checkbox', { name: 'Design · 1' }));
    expect(rows().map((r) => within(r).getByRole('button').textContent)).toEqual(['LRU Cache']);
    await userEvent.click(screen.getByRole('radio', { name: 'Easy' }));
    expect(rows()).toHaveLength(0);
    await userEvent.click(screen.getByRole('button', { name: 'Clear filters' }));
    expect(rows()).toHaveLength(2);
    await userEvent.click(screen.getByRole('radio', { name: 'Medium' }));
    await userEvent.click(screen.getByRole('button', { name: 'Done' }));
    expect(rows().map((r) => within(r).getByRole('button').textContent)).toEqual(['LRU Cache']);
    await userEvent.click(screen.getByRole('button', { name: 'Remove filter Medium' }));
    expect(rows()).toHaveLength(2);
  });

  it('shows system design problems on their own tab, and a problem with how it is posed', async () => {
    open('/problems?tab=design');
    expect(await screen.findByText('Chat Messaging System')).toBeTruthy();
    expect(solvedTitles('Done well')).toEqual(['Chat Messaging System']);
    // The tick is the last column, named Score for system design.
    expect(screen.getAllByRole('columnheader').map((h) => h.textContent).at(-1)).toBe('Score');
    await userEvent.click(screen.getByRole('radio', { name: 'Attempted' }));
    expect(rows().map((r) => within(r).getByRole('button').textContent)).toEqual(['Chat Messaging System']);
    await userEvent.click(screen.getByRole('radio', { name: 'All' }));
    // No difficulty for system design, so no tiles either.
    expect(within(screen.getByRole('tabpanel')).queryByLabelText(/^All problems:/)).toBeNull();
    expect(screen.queryByRole('columnheader', { name: 'Difficulty' })).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'URL Shortener' }));
    expect(await screen.findByText(/Design a URL shortener\./)).toBeTruthy();
  });

  it('opens the start form for a coding problem, set to a coding round with it chosen', async () => {
    open();
    await userEvent.click(await screen.findByRole('button', { name: 'LRU Cache' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Practice in interview' }));

    const form = await startForm();
    expect((await form.findByRole('radio', { name: 'Coding (DSA)' }) as HTMLInputElement).checked).toBe(true);
    expect((form.getByRole('radio', { name: /Choose from the catalog/ }) as HTMLInputElement).checked).toBe(true);
    expect(await form.findByRole('button', { name: 'Remove LRU Cache' })).toBeTruthy();
    expect((form.getByRole('textbox', { name: 'Problems' }) as HTMLInputElement).value).toBe('1');
  });

  it('opens the start form for a system design problem, set to a design round with it chosen', async () => {
    open('/problems?tab=design');
    await userEvent.click(await screen.findByRole('button', { name: 'URL Shortener' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Practice in interview' }));

    const form = await startForm();
    expect((await form.findByRole('radio', { name: 'System Design' }) as HTMLInputElement).checked).toBe(true);
    expect(await form.findByRole('button', { name: 'Remove URL Shortener' })).toBeTruthy();
    expect(screen.queryByText(/Design a URL shortener\./)).toBeNull();
  });
});
