import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { renderWithMantine } from '../test/render';
import { CodeChecks } from './CodeChecks';

describe('CodeChecks', () => {
  it('shows what the code returned on each input the interviewer chose, against the reference', () => {
    renderWithMantine(<CodeChecks checks={[
      { index: 0, hidden: false, input: 'nums = [-3,-1]', expected: '-1', output: '-1', status: 'PASSED', error: null, stdout: null, millis: 1 },
      { index: 1, hidden: false, input: 'nums = [-5]', expected: '-5', output: '0', status: 'WRONG_ANSWER', error: null, stdout: null, millis: 1 },
    ]} />);
    expect(screen.getByText('The interviewer ran your code on 2 inputs')).toBeTruthy();
    expect(screen.getByText('1 wrong')).toBeTruthy();
    expect(screen.getByText('nums = [-3,-1]')).toBeTruthy();
    expect(screen.getByText('-5')).toBeTruthy();
  });

  it('shows nothing when the interviewer did not check', () => {
    renderWithMantine(<CodeChecks checks={[]} />);
    expect(screen.queryByText(/The interviewer ran your code/)).toBeNull();
  });
});
