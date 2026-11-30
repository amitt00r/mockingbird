import { EditorState } from '@codemirror/state';
import { fireEvent, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { renderWithMantine } from '../test/render';
import type { CodingProblem, RunResult } from '../types';
import CodeConsole from './CodeConsole';
import { toEditorDiagnostics } from './CodeEditor';

const problem: CodingProblem = {
  topic: 'Hashing', title: 'Two Sum', spokenPrompt: '', statement: '', examples: [], constraints: [], language: 'JAVA',
  signature: { className: 'Solution', methods: [{ name: 'twoSum', returnType: 'INT_ARRAY',
    parameters: [{ name: 'nums', type: 'INT_ARRAY' }, { name: 'target', type: 'INT' }] }] },
  tests: [{ input: '[[2,7,11,15],9]', expected: '[0,1]', hidden: false }, { input: '[[3,3],6]', expected: '[0,1]', hidden: false }],
  compare: 'ANY_ORDER',
};

describe('CodeConsole', () => {
  it('shows the example tests and runs them', () => {
    const onRun = vi.fn();
    renderWithMantine(<CodeConsole problem={problem} result={null} running={false} canRun onRun={onRun} />);
    expect(screen.getByText('nums = [2,7,11,15], target = 9')).toBeTruthy();
    fireEvent.click(screen.getByText('Case 2'));
    expect(screen.getByText('nums = [3,3], target = 6')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: /Run/ }));
    expect(onRun).toHaveBeenCalled();
  });

  it('opens the result on the first failing case', () => {
    const result: RunResult = {
      status: 'FAILED', message: '1 of 2 tests passed', diagnostics: [], passed: 1, total: 2,
      cases: [
        { index: 0, hidden: false, input: 'nums = [2,7,11,15], target = 9', expected: '[0,1]', output: '[0,1]',
          status: 'PASSED', error: null, stdout: null, millis: 0.4 },
        { index: 1, hidden: false, input: 'nums = [3,3], target = 6', expected: '[0,1]', output: '[0,0]',
          status: 'WRONG_ANSWER', error: null, stdout: 'checking 3', millis: 0.2 },
      ],
    };
    renderWithMantine(<CodeConsole problem={problem} result={result} running={false} canRun onRun={() => {}} />);
    expect(screen.getByText('Wrong answer')).toBeTruthy();
    expect(screen.getByText('[0,0]')).toBeTruthy();
    expect(screen.getByText('checking 3')).toBeTruthy();
    expect(screen.getByText('1/2')).toBeTruthy();
  });

  it('lists compile errors with their lines', () => {
    const result: RunResult = { status: 'COMPILE_ERROR', message: '1 compile error', passed: 0, total: 0, cases: [],
      diagnostics: [{ line: 4, column: 9, from: -1, to: -1, message: "';' expected" }] };
    renderWithMantine(<CodeConsole problem={problem} result={result} running={false} canRun onRun={() => {}} />);
    expect(screen.getAllByText('Compile error').length).toBeGreaterThan(0);
    expect(screen.getByText("Line 4: ';' expected")).toBeTruthy();
  });
});

describe('toEditorDiagnostics', () => {
  const state = EditorState.create({ doc: 'class A {\n  int x = y\n}' });

  it('uses offsets when known and line/column otherwise, always underlining something', () => {
    const [byOffset, byLine, pastEnd] = toEditorDiagnostics({ state } as never, [
      { line: 2, column: 11, from: 20, to: 21, message: 'cannot find symbol' },
      { line: 2, column: 3, from: -1, to: -1, message: 'x' },
      { line: 2, column: 99, from: -1, to: -1, message: "';' expected" },
    ]);
    expect([byOffset.from, byOffset.to]).toEqual([20, 21]);
    expect([byLine.from, byLine.to]).toEqual([12, 13]);
    expect([pastEnd.from, pastEnd.to]).toEqual([20, 21]);
    expect(pastEnd.severity).toBe('error');
  });
});
