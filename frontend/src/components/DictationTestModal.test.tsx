import { act, fireEvent, screen } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { TEST_STEPS } from '../dictationTest';
import type { ListenHandlers } from '../speech';
import { renderWithMantine } from '../test/render';
import { DictationTestModal } from './DictationTestModal';

let handlers: ListenHandlers | null = null;
const WHISPER = { provider: 'WHISPER', label: 'Whisper', livePartials: false };
const AZURE = { provider: 'AZURE', label: 'Azure', livePartials: true };
const stop = vi.fn(async () => {});

vi.mock('../speech', () => ({
  listen: vi.fn(async (h: ListenHandlers) => {
    handlers = h;
    return { stop };
  }),
  cancelListening: vi.fn(async () => {}),
  ListenCancelled: class extends Error {},
}));
vi.mock('../candidates', () => ({ useCandidates: () => ({ activeId: 7 }) }));

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: false });
  handlers = null;
});
afterEach(() => vi.useRealTimers());

const wait = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });

it('scores each sentence once it is read, then moves to the next by itself', async () => {
  renderWithMantine(<DictationTestModal opened onClose={() => {}} provider={WHISPER} />);
  expect(screen.getByText(TEST_STEPS[0].text!)).toBeTruthy();

  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Start dictation' })); });
  const { listen } = await import('../speech');
  // Whisper is told the step's kind of interview words, read at each phrase, so it follows the steps.
  const context = vi.mocked(listen).mock.calls[0][1]!;
  expect(context).toEqual({ candidateId: 7, roundType: 'CODING' });

  act(() => handlers!.onFinal('I would use a hash map to count how often each character appears.'));
  await wait(1600);
  expect(screen.getByText('100% right')).toBeTruthy();

  await wait(1500);
  expect(screen.getByText('Step 2 of 14')).toBeTruthy();
  expect(screen.getByText(TEST_STEPS[1].instruction)).toBeTruthy();
  expect(context.roundType).toBeUndefined();
});

it('shows what dictation corrected', async () => {
  renderWithMantine(<DictationTestModal opened onClose={() => {}} provider={WHISPER} />);
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Start dictation' })); });
  act(() => handlers!.onFinal('I would use a hash map', [{ heard: 'hashmap', written: 'hash map' }]));
  const corrections = screen.getByTestId('corrections');
  expect(corrections.textContent).toContain('hashmap → hash map');

  fireEvent.click(screen.getByRole('button', { name: 'Start over' }));
  expect(screen.queryByTestId('corrections')).toBeNull();
});

it('has no Skip, and Start over (only while dictating) goes back to the first step', async () => {
  renderWithMantine(<DictationTestModal opened onClose={() => {}} provider={AZURE} />);
  expect(screen.queryByRole('button', { name: /skip/i })).toBeNull();
  expect(screen.queryByRole('button', { name: 'Start over' })).toBeNull();
  expect(screen.getByText('Step 1 of 14').style.visibility).toBe('hidden');

  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Start dictation' })); });
  act(() => handlers!.onFinal('I would use a hash map to count how often each character appears.'));
  await wait(1600 + 1500);
  expect(screen.getByText('Step 2 of 14')).toBeTruthy();

  fireEvent.click(screen.getByRole('button', { name: 'Start over' }));
  expect(screen.getByText('Step 1 of 14')).toBeTruthy();
  expect(screen.getByText(TEST_STEPS[0].text!)).toBeTruthy();
});

it('offers Start again when all steps are done, which starts listening from the first step', async () => {
  renderWithMantine(<DictationTestModal opened onClose={() => {}} provider={WHISPER} />);
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Start dictation' })); });
  const { listen } = await import('../speech');
  const context = vi.mocked(listen).mock.calls.at(-1)![1]!;
  for (const step of TEST_STEPS) {
    expect(context.roundType).toBe(step.talk);
    if (step.text) act(() => handlers!.onFinal(step.text!));
    await wait((step.silentSeconds ?? 0) * 1000 + 1600 + 1500);
  }
  expect(screen.getByText('All done')).toBeTruthy();

  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Start again' })); });
  expect(screen.getByText(TEST_STEPS[0].text!)).toBeTruthy();
  expect(screen.getByRole('button', { name: 'Pause dictation' })).toBeTruthy();
  expect(screen.getByText('Step 1 of 14').style.visibility).toBe('visible');
});
