import { fireEvent, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import * as board from '../nikolaiBoard';
import * as speech from '../speech';
import { renderWithMantine } from '../test/render';
import type { NikolaiDrawing } from '../types';
import { NikolaiWidget } from './NikolaiWidget';

const DRAWING: NikolaiDrawing = {
  title: 'URL shortener',
  steps: [{ say: 'Users call the service.', nodes: [{ id: 'api', label: 'URL service', component: 'Service', col: 1, row: 0 }], edges: null, groups: null }],
};

describe('NikolaiWidget', () => {
  afterEach(() => vi.restoreAllMocks());

  it('opens the whiteboard and draws while explaining', async () => {
    // jsdom has neither, and the chat's autosizing input and scrolling use them.
    Object.defineProperty(document, 'fonts', { configurable: true,
      value: { addEventListener: () => {}, removeEventListener: () => {}, ready: Promise.resolve() } });
    Element.prototype.scrollTo = () => {};
    vi.spyOn(api.candidates, 'list').mockResolvedValue([]);
    vi.spyOn(speech, 'checkSpeech').mockResolvedValue(
      { enabled: false, reason: 'off', dictation: { enabled: false, reason: 'off', provider: null } });
    const chat = vi.spyOn(api.nikolai, 'chat').mockResolvedValue(
      { conversationId: 'c1', reply: 'Clear so far?', links: [], navigateTo: null, toolsUsed: ['draw_on_whiteboard'], drawing: DRAWING });
    const play = vi.spyOn(board, 'playDrawing').mockResolvedValue(true);
    renderWithMantine(
      <MemoryRouter initialEntries={['/']}>
        <NikolaiWidget />
        <Routes>
          <Route path="/" element={<p>Home</p>} />
          <Route path="/whiteboard" element={<p>Whiteboard page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Talk to Nikolai' }));
    fireEvent.change(screen.getByPlaceholderText('Type or speak to Nikolai…'), { target: { value: 'explain a url shortener' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send' }));

    expect(await screen.findByText('Whiteboard page')).toBeTruthy();
    expect(await screen.findByText('Users call the service. Clear so far?')).toBeTruthy();
    await waitFor(() => expect(play).toHaveBeenCalledWith(DRAWING, expect.any(Function), expect.any(Function)));
    // Not on the whiteboard page when he was asked, so no outline went with the message.
    expect(chat.mock.calls[0][5]).toBeNull();
  });
});
