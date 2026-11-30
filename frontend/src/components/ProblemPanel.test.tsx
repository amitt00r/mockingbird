import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { renderWithMantine } from '../test/render';
import ProblemPanel from './ProblemPanel';

describe('ProblemPanel', () => {
  it('shows the statement with inline code, examples and constraints, but not what was said', () => {
    renderWithMantine(<ProblemPanel heading="Question 1 · Priya" problem={{
      topic: 'Hashing', title: 'Two Sum', spokenPrompt: 'Have a look at the problem on screen.',
      statement: 'Given an array `nums` and an integer `target`, return the indices.\n\nEach input has one answer.',
      examples: [{ input: 'nums = [2,7], target = 9', output: '[0,1]', explanation: 'Because `2 + 7 = 9`.', diagram: { kind: 'NONE', data: '' } }],
      constraints: ['2 <= nums.length <= 10^4'], language: 'JAVA', tests: null, compare: null,
      signature: { className: 'Solution', methods: [] },
    }} />);

    expect(screen.getByText('Two Sum')).toBeTruthy();
    expect(screen.getByText('Question 1 · Priya')).toBeTruthy();
    expect(screen.getByText('nums').tagName).toBe('CODE');
    expect(screen.getByText('Each input has one answer.')).toBeTruthy();
    expect(screen.getByText('Example 1')).toBeTruthy();
    expect(screen.getByText('nums = [2,7], target = 9', { exact: false })).toBeTruthy();
    expect(screen.getByText('2 <= nums.length <= 10^4')).toBeTruthy();
    expect(screen.queryByText(/Have a look/)).toBeNull();
  });
});
