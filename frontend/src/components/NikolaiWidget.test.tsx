import { fireEvent, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import * as board from '../nikolaiBoard';
import * as speech from '../speech';
import { renderWithMantine } from '../test/render';
import type { NikolaiDrawing, NikolaiSequenceDiagram } from '../types';
import { NikolaiWidget } from './NikolaiWidget';

const DRAWING: NikolaiDrawing = {
  type: 'architecture',
  title: 'URL shortener',
  steps: [{ say: 'Users call the service.', nodes: [{ id: 'api', label: 'URL service', component: 'Service', col: 1, row: 0 }], edges: null, groups: null }],
};

const SEQUENCE: NikolaiSequenceDiagram = {
  type: 'sequence',
  title: 'Redirect',
  participants: [{ id: 'u', label: 'User', kind: 'actor' }, { id: 'api', label: 'URL service', kind: null }],
  steps: [{ say: 'The browser asks for the short link.', events: [{ message: { from: 'u', to: 'api', label: 'GET /abc', style: 'call' } }] }],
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
      { enabled: false, reason: 'off', dictation: { enabled: false, reason: 'off', provider: null, providers: [] } });
    const chat = vi.spyOn(api.nikolai, 'chat').mockResolvedValue(
      { conversationId: 'c1', reply: 'Clear so far?', links: [], navigateTo: null, toolsUsed: ['draw_on_whiteboard', 'draw_sequence_diagram'], drawings: [DRAWING, SEQUENCE] });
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
    // both drawings' narration, then his closing line
    expect(await screen.findByText('Users call the service. The browser asks for the short link. Clear so far?')).toBeTruthy();
    await waitFor(() => expect(play).toHaveBeenCalledWith(DRAWING, expect.any(Function), expect.any(Function)));
    // the second drawing plays after the first
    await waitFor(() => expect(play).toHaveBeenLastCalledWith(SEQUENCE, expect.any(Function), expect.any(Function)));
    // Not on the whiteboard page when he was asked, so no outline went with the message.
    expect(chat.mock.calls[0][5]).toBeNull();
  });

  it('keeps the mic closed while he draws and narrates, and opens it when he has finished', async () => {
    Object.defineProperty(document, 'fonts', { configurable: true,
      value: { addEventListener: () => {}, removeEventListener: () => {}, ready: Promise.resolve() } });
    Element.prototype.scrollTo = () => {};
    vi.spyOn(api.candidates, 'list').mockResolvedValue([]);
    vi.spyOn(speech, 'checkSpeech').mockResolvedValue(
      { enabled: true, reason: null, dictation: { enabled: true, reason: null, provider: null, providers: [] } } as never);
    vi.spyOn(speech, 'speak').mockResolvedValue(undefined);
    const stop = vi.fn().mockResolvedValue(undefined);
    const listen = vi.spyOn(speech, 'listen').mockResolvedValue({ stop });
    vi.spyOn(api.nikolai, 'chat').mockResolvedValue(
      { conversationId: 'c1', reply: 'Clear so far?', links: [], navigateTo: null, toolsUsed: ['draw_on_whiteboard'], drawings: [DRAWING] });
    let finish = (_: boolean) => {};
    let narrate: ((text: string) => Promise<void>) | null = null;
    vi.spyOn(board, 'playDrawing').mockImplementation((_, say) => {
      narrate = say;
      return new Promise((resolve) => { finish = resolve; });
    });
    renderWithMantine(
      <MemoryRouter initialEntries={['/']}>
        <NikolaiWidget />
        <Routes>
          <Route path="/" element={<p>Home</p>} />
          <Route path="/whiteboard" element={<p>Whiteboard page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    await waitFor(() => expect(speech.checkSpeech).toHaveBeenCalled());
    fireEvent.click(screen.getByRole('button', { name: 'Talk to Nikolai' }));
    // He greets, then listens (hands-free).
    await waitFor(() => expect(listen).toHaveBeenCalledTimes(1));

    // Typed and sent with the Send button, so the mic is still open when his drawing arrives.
    fireEvent.change(screen.getByPlaceholderText(/Listening/), { target: { value: 'explain a url shortener' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send' }));
    await waitFor(() => expect(narrate).not.toBeNull());
    expect(stop).toHaveBeenCalledWith({ discard: true });
    await narrate!('Users call the service.');
    // Reopening the chat would normally start listening straight away; not while he draws.
    fireEvent.click(screen.getByRole('button', { name: 'Close chat' }));
    fireEvent.click(screen.getByRole('button', { name: 'Talk to Nikolai' }));
    await new Promise((r) => setTimeout(r, 20));
    expect(listen).toHaveBeenCalledTimes(1);

    // Done drawing: he says his closing line and then listens.
    finish(true);
    await waitFor(() => expect(listen).toHaveBeenCalledTimes(2));
  });

  it.each([['a reference page and keeps the chat open', '#sorting', true], ['the practice popup and closes the chat', '#practice', false]])('opens %s', async (_, hash, chatOpen) => {
    Object.defineProperty(document, 'fonts', { configurable: true,
      value: { addEventListener: () => {}, removeEventListener: () => {}, ready: Promise.resolve() } });
    Element.prototype.scrollTo = () => {};
    vi.spyOn(api.candidates, 'list').mockResolvedValue([]);
    vi.spyOn(speech, 'checkSpeech').mockResolvedValue(
      { enabled: false, reason: 'off', dictation: { enabled: false, reason: 'off', provider: null, providers: [] } });
    vi.spyOn(api.nikolai, 'chat').mockResolvedValue({ conversationId: 'c1', reply: 'Here it is.', links: [],
      navigateTo: `/problems?view=reference${hash}`, toolsUsed: ['open_reference_page'], drawings: [] });
    renderWithMantine(
      <MemoryRouter initialEntries={['/']}>
        <NikolaiWidget />
        <Routes>
          <Route path="/" element={<p>Home</p>} />
          <Route path="/problems" element={<p>Problems page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Talk to Nikolai' }));
    fireEvent.change(screen.getByPlaceholderText('Type or speak to Nikolai…'), { target: { value: 'open the cheat sheet' } });
    fireEvent.click(screen.getByRole('button', { name: 'Send' }));
    expect(await screen.findByText('Problems page')).toBeTruthy();
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Close chat' }) !== null).toBe(chatOpen));
    if (chatOpen) expect(await screen.findByText('Here it is.')).toBeTruthy();
  });
});
