import { screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { renderWithMantine } from '../test/render';
import CodingStatement from './CodingStatement';
import { api } from '../api';
import type { CodingProblem } from '../types';

const PROBLEM: CodingProblem = {
  topic: 'Hashing', title: 'Two Sum', spokenPrompt: 'Have a look.', statement: 'Return the indices of two numbers.',
  examples: [], constraints: [], language: 'JAVA', tests: null, compare: null, signature: { className: 'Solution', methods: [] },
};

describe('CodingStatement', () => {
  beforeEach(() => vi.restoreAllMocks());

  it('shows a written problem', async () => {
    vi.spyOn(api.problems, 'statement').mockResolvedValue(PROBLEM);
    const write = vi.spyOn(api.problems, 'writeStatement');
    renderWithMantine(<CodingStatement problemId={1} written />);
    expect(await screen.findByText('Return the indices of two numbers.')).toBeTruthy();
    expect(write).not.toHaveBeenCalled();
  });

  it('writes an unwritten problem first, then shows it', async () => {
    vi.spyOn(api.problems, 'writeStatement').mockResolvedValue(PROBLEM);
    const onWritten = vi.fn();
    renderWithMantine(<CodingStatement problemId={2} written={false} onWritten={onWritten} />);
    expect(screen.getByText(/Writing this problem up for the first time/)).toBeTruthy();
    expect(await screen.findByText('Return the indices of two numbers.')).toBeTruthy();
    expect(onWritten).toHaveBeenCalled();
  });
});
