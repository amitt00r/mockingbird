import { fireEvent, screen } from '@testing-library/react';
import { beforeEach, expect, it, vi } from 'vitest';
import { getSpeechToText } from '../preferences';
import { renderWithMantine } from '../test/render';
import PreferencesPage from './PreferencesPage';

const json = (body: unknown) => new Response(JSON.stringify(body));

beforeEach(() => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    const voices = { enabled: false, reason: 'Voice is off' };
    // The UI knows no provider in advance: it lists what the backend offers.
    const dictationProviders = [
      { provider: 'AZURE', label: 'Azure', livePartials: true },
      { provider: 'WHISPER', label: 'Whisper', livePartials: false },
      { provider: 'SOMETHING_NEW', label: 'Something new', livePartials: false },
    ];
    return url.endsWith('?provider=WHISPER')
      ? json({ voices, dictationProvider: 'WHISPER', dictation: { enabled: true, reason: null }, dictationProviders })
      : json({ voices, dictationProvider: 'AZURE', dictation: { enabled: false, reason: 'Dictation is off' }, dictationProviders });
  }));
});

it('starts on the backend\'s dictation service and switches to the one chosen', async () => {
  renderWithMantine(<PreferencesPage />);
  expect(await screen.findByText('Dictation is off')).toBeTruthy();
  expect((screen.getByRole('radio', { name: 'Azure' }) as HTMLInputElement).checked).toBe(true);
  expect(screen.getByRole('radio', { name: 'Something new' })).toBeTruthy();
  expect(getSpeechToText()).toBeNull();

  fireEvent.click(screen.getByRole('radio', { name: 'Whisper' }));

  expect(await screen.findByText('Ready to use')).toBeTruthy();
  expect((screen.getByRole('radio', { name: 'Whisper' }) as HTMLInputElement).checked).toBe(true);
  expect(getSpeechToText()).toBe('WHISPER');
});
