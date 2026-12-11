import { fireEvent, screen } from '@testing-library/react';
import { beforeEach, expect, it, vi } from 'vitest';
import { getSpeechToText } from '../preferences';
import { renderWithMantine } from '../test/render';
import PreferencesPage from './PreferencesPage';

const json = (body: unknown) => new Response(JSON.stringify(body));

beforeEach(() => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url === '/api/speech/token') return json({ enabled: false, reason: 'Voice is off' });
    return url.endsWith('?provider=WHISPER')
      ? json({ provider: 'WHISPER', available: true, reason: null })
      : json({ provider: 'AZURE', available: false, reason: 'Dictation is off' });
  }));
});

it('starts on the backend\'s dictation service and switches to the one chosen', async () => {
  renderWithMantine(<PreferencesPage />);
  expect(await screen.findByText('Voice is off')).toBeTruthy();
  expect((screen.getByRole('radio', { name: 'Azure' }) as HTMLInputElement).checked).toBe(true);
  expect(getSpeechToText()).toBeNull();

  fireEvent.click(screen.getByRole('radio', { name: 'Whisper' }));

  expect(await screen.findByText('Ready to use')).toBeTruthy();
  expect((screen.getByRole('radio', { name: 'Whisper' }) as HTMLInputElement).checked).toBe(true);
  expect(getSpeechToText()).toBe('WHISPER');
});
