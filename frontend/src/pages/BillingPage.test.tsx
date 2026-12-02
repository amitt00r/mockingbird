import { fireEvent, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import { renderWithMantine } from '../test/render';
import type { UsageDashboard, UsageTotals } from '../types';
import BillingPage from './BillingPage';

const totals = (total: number, calls = 1): UsageTotals => ({
  calls, inputTokens: total, outputTokens: 0, cacheReadTokens: 0, cacheWriteTokens: 0, totalTokens: total,
});

const dashboard: UsageDashboard = {
  from: '2026-11-25',
  to: '2026-12-01',
  totals: totals(15_000, 4),
  days: ['2026-11-25', '2026-11-26', '2026-11-27', '2026-11-28', '2026-11-29', '2026-11-30', '2026-12-01']
    .map((date, i) => ({ date, interviews: i === 6 ? 12_000 : 0, nikolai: i === 6 ? 3_000 : 0, other: 0, calls: i === 6 ? 4 : 0 })),
  sources: [{ source: 'INTERVIEW', totals: totals(12_000, 3) }, { source: 'NIKOLAI', totals: totals(3_000) }],
  models: [{ provider: 'Claude', model: 'claude-sonnet-5-5', totals: totals(15_000, 4) }],
  actions: [{ action: 'EVALUATE_ANSWER', totals: totals(12_000, 3) }, { action: 'ASSISTANT_CHAT', totals: totals(3_000) }],
  interviews: [
    { interviewId: 7, originalInterviewId: 7, attempt: 1, label: 'Acme · Backend Engineer', roundType: 'STANDARD',
      deleted: false, lastUsedAt: '2026-12-01T10:00:00Z', totals: totals(8_000, 2) },
    { interviewId: 5, originalInterviewId: 5, attempt: 2, label: 'Globex · SRE', roundType: 'STANDARD',
      deleted: true, lastUsedAt: '2026-11-30T10:00:00Z', totals: totals(4_000) },
  ],
  nikolai: { totals: totals(3_000), conversations: 2, models: [] },
};

describe('BillingPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows totals, a bar per day, interviews (deleted ones without a link) and a table view', async () => {
    const usage = vi.spyOn(api.billing, 'usage').mockResolvedValue(dashboard);
    renderWithMantine(<MemoryRouter><BillingPage /></MemoryRouter>);

    expect((await screen.findAllByText('15k')).length).toBeGreaterThan(0);
    expect(usage).toHaveBeenCalledWith(30);
    expect(screen.getByText('2 conversations')).toBeTruthy();
    // Two charts (all sources and Nikolai), one column per day each.
    expect(screen.getAllByRole('img', { name: /tokens$/ })).toHaveLength(14);
    expect(screen.getByRole('img', { name: /: 15,000 tokens$/ })).toBeTruthy();
    expect(screen.getByRole('link', { name: 'Acme · Backend Engineer' })).toBeTruthy();
    expect(screen.queryByRole('link', { name: 'Globex · SRE' })).toBeNull();
    expect(screen.getByText('Deleted')).toBeTruthy();

    fireEvent.click(screen.getAllByText('Table')[0]);
    expect(screen.getByText('15,000')).toBeTruthy();

    fireEvent.click(screen.getByText('7 days'));
    expect(usage).toHaveBeenLastCalledWith(7);
  });
});
