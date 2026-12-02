import { fireEvent, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import { renderWithMantine } from '../test/render';
import type { ProgressDashboard, RoundTypeInfo } from '../types';
import DashboardPage from './DashboardPage';

const info = (type: RoundTypeInfo['type'], label: string): RoundTypeInfo => ({
  type, label, summary: '', unit: 'question', units: 'questions', minQuestions: 1, maxQuestions: 1,
  defaultQuestions: 1, minutesPerQuestion: 10, openEndedFollowUps: false, planning: 'AI', topicCategories: [],
  topics: [], phases: type === 'SYSTEM_DESIGN' ? [{ phase: 'SCOPE', label: 'Scope', budgetMinutes: 7 }] : [],
});

const dashboard: ProgressDashboard = {
  rounds: [
    { roundType: 'STANDARD', interviews: 0, averageScore: null, bestScore: null, questions: 0, topics: [], phases: [] },
    {
      roundType: 'CODING', interviews: 2, averageScore: 73, bestScore: 85, questions: 3, phases: [],
      topics: [
        { topic: 'Graphs', questions: 1, answered: 0, skipped: 1, averageScore: 0, bestScore: 0, latestScore: 0,
          lastPractised: '2026-11-01T10:00:00Z', history: [{ interviewId: 1, attempt: 1, companyName: 'Acme',
            title: 'Number of Islands', skipped: true, score: 0, completedAt: '2026-11-01T10:00:00Z' }] },
        { topic: 'Dynamic Programming', questions: 2, answered: 2, skipped: 0, averageScore: 7.5, bestScore: 9,
          latestScore: 9, lastPractised: '2026-11-02T10:00:00Z', history: [
            { interviewId: 2, attempt: 2, companyName: 'Acme', title: 'Edit Distance', skipped: false, score: 9,
              completedAt: '2026-11-02T10:00:00Z' },
            { interviewId: 1, attempt: 1, companyName: 'Acme', title: 'Coin Change', skipped: false, score: 6,
              completedAt: '2026-11-01T10:00:00Z' }] },
      ],
    },
    { roundType: 'SYSTEM_DESIGN', interviews: 1, averageScore: 70, bestScore: 70, questions: 1,
      phases: [{ phase: 'SCOPE', averageScore: 6.5, reached: 1 }],
      topics: [{ topic: 'High-Level System Design', questions: 1, answered: 1, skipped: 0, averageScore: 7,
        bestScore: 7, latestScore: 7, lastPractised: '2026-11-01T10:00:00Z', history: [] }] },
  ],
};

describe('DashboardPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('opens the first practised round type, draws topic bars weakest first and shows each topic\'s questions', async () => {
    vi.spyOn(api.progress, 'dashboard').mockResolvedValue(dashboard);
    vi.spyOn(api.interviews, 'list').mockResolvedValue([]);
    vi.spyOn(api.roundTypes, 'list').mockResolvedValue([info('STANDARD', 'Standard'), info('CODING', 'Coding (DSA)'),
      info('SYSTEM_DESIGN', 'System design')]);
    renderWithMantine(<MemoryRouter><DashboardPage /></MemoryRouter>);

    // Standard has no interviews, so the Coding tab opens.
    expect(await screen.findByRole('tab', { name: /Coding \(DSA\)/, selected: true })).toBeTruthy();
    const bars = screen.getAllByRole('button', { name: /out of 10$/ }).map((b) => b.getAttribute('aria-label'));
    expect(bars).toEqual(['Graphs: 0.0 out of 10', 'Dynamic Programming: 7.5 out of 10']);

    fireEvent.click(screen.getByRole('button', { name: /^Dynamic Programming/ }));
    expect(screen.getByRole('link', { name: 'Edit Distance' }).getAttribute('href')).toBe('/interviews/2');
    expect(screen.getByText('9/10')).toBeTruthy();

    fireEvent.click(screen.getByText('Table'));
    expect(screen.getByRole('columnheader', { name: 'Average' })).toBeTruthy();

    fireEvent.click(screen.getByRole('tab', { name: /System design/ }));
    expect(screen.getByRole('img', { name: 'Scope: 6.5 out of 10' })).toBeTruthy();

    fireEvent.click(screen.getByRole('tab', { name: /Standard/ }));
    expect(screen.getByText(/Complete a standard round/)).toBeTruthy();
  });
});
