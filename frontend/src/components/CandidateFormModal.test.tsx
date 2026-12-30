import { fireEvent, screen, waitFor } from '@testing-library/react';
import { beforeEach, expect, it, vi } from 'vitest';
import { recordVoice } from '../dictation';
import { renderWithMantine } from '../test/render';
import type { Candidate } from '../types';
import CandidateFormModal from './CandidateFormModal';
import { SENTENCES } from './VoiceEnrolment';

vi.mock('../dictation', () => ({ recordVoice: vi.fn() }));

const alex = (voiceEnrolledAt: string | null): Candidate => ({
  id: 7, name: 'Alex', resumeFileName: 'cv.pdf', resumeContentType: 'application/pdf', resumeTextChars: 900,
  createdAt: '', resumeUpdatedAt: '', voiceEnrolledAt, interviewCount: 0,
});

let calls: { url: string; method: string; body: unknown }[];
let problems: (string | null)[];
let enrolment: () => Response;

beforeEach(() => {
  calls = [];
  problems = [];
  enrolment = () => new Response(null, { status: 204 });
  vi.mocked(recordVoice).mockReset().mockResolvedValue({ stop: () => new ArrayBuffer(8) });
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET';
    calls.push({ url, method, body: init?.body });
    if (url === '/api/speech/voice-sample') return new Response(JSON.stringify({ problem: problems.shift() ?? null }));
    if (url.endsWith('/voice-profile')) return method === 'POST' ? enrolment() : new Response(null, { status: 204 });
    return new Response(JSON.stringify(alex(null)));
  }));
});

const sent = (method: string) => calls.filter((c) => c.method === method && !c.url.endsWith('voice-sample')).map((c) => c.url);
const voiceSwitch = () => screen.getByRole('switch');

function open(candidate: Candidate | null = null) {
  const onClose = vi.fn();
  const onSaved = vi.fn();
  renderWithMantine(<CandidateFormModal opened candidate={candidate} onClose={onClose} onSaved={onSaved} />);
  return { onClose, onSaved };
}

function fillIn() {
  fireEvent.change(screen.getByRole('textbox', { name: /Name/ }), { target: { value: 'Alex' } });
  fireEvent.change(document.querySelector('input[type=file]')!, { target: { files: [new File(['cv'], 'cv.pdf')] } });
}

async function readSentence() {
  fireEvent.click(await screen.findByRole('button', { name: 'Record' }));
  fireEvent.click(await screen.findByRole('button', { name: 'Done' }));
}

async function readAll() {
  for (let i = 1; i <= SENTENCES.length; i++) {
    await readSentence();
    await screen.findByLabelText(`${i} of ${SENTENCES.length} sentences read`);
  }
}

it('adds a candidate without a voice profile unless they choose one', async () => {
  const { onClose } = open();
  expect((voiceSwitch() as HTMLInputElement).checked).toBe(false);
  expect(screen.queryByText(SENTENCES[0])).toBeNull();
  fillIn();
  fireEvent.click(screen.getByRole('button', { name: 'Add candidate' }));
  await waitFor(() => expect(onClose).toHaveBeenCalled());
  expect(sent('POST')).toEqual(['/api/candidates']);
  expect(recordVoice).not.toHaveBeenCalled();
});

it('sends the five sentences read once the candidate is saved', async () => {
  const { onClose, onSaved } = open();
  fillIn();
  fireEvent.click(voiceSwitch());
  await readAll();
  fireEvent.click(screen.getByRole('button', { name: 'Add candidate' }));
  await waitFor(() => expect(onClose).toHaveBeenCalled());
  expect(sent('POST')).toEqual(['/api/candidates', '/api/candidates/7/voice-profile']);
  expect((calls.at(-1)!.body as FormData).getAll('recordings')).toHaveLength(5);
  expect(onSaved).toHaveBeenCalledTimes(1);
});

it('asks for a sentence again when the recording is no good, and for all of them before saving', async () => {
  problems = ['There is too much background noise.'];
  open();
  fillIn();
  fireEvent.click(voiceSwitch());
  await readSentence();
  expect((await screen.findByRole('alert')).textContent).toContain('background noise');
  expect(screen.getByLabelText('0 of 5 sentences read')).toBeTruthy();
  await readSentence();
  await screen.findByLabelText('1 of 5 sentences read');
  fireEvent.click(screen.getByRole('button', { name: 'Add candidate' }));
  expect(await screen.findByText(/Read all 5 sentences/)).toBeTruthy();
  expect(sent('POST')).toEqual([]);
});

it('keeps the candidate and stays open when only the voice was refused', async () => {
  enrolment = () => new Response(JSON.stringify({ detail: 'Invalid', errors: { voice: "Sentence 3 doesn't sound like the same person" } }), { status: 400 });
  const { onClose, onSaved } = open();
  fillIn();
  fireEvent.click(voiceSwitch());
  await readAll();
  fireEvent.click(screen.getByRole('button', { name: 'Add candidate' }));
  expect(await screen.findByText(/Sentence 3 doesn't sound/)).toBeTruthy();
  expect(screen.getByText(/Alex was added, but without a voice profile/)).toBeTruthy();
  expect(onClose).not.toHaveBeenCalled();

  enrolment = () => new Response(null, { status: 204 });
  fireEvent.click(screen.getByRole('button', { name: 'Save' }));
  await waitFor(() => expect(onClose).toHaveBeenCalled());
  expect(sent('POST').filter((u) => u === '/api/candidates')).toHaveLength(1);
  expect(onSaved).toHaveBeenCalledTimes(1);
});

it('deletes an enrolled voice on save', async () => {
  const { onClose } = open(alex('2026-12-25T10:00:00Z'));
  expect(screen.getByText('Dictation listens only to this voice.')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Delete profile' }));
  fireEvent.click(screen.getByRole('button', { name: 'Save' }));
  await waitFor(() => expect(onClose).toHaveBeenCalled());
  expect(sent('DELETE')).toEqual(['/api/candidates/7/voice-profile']);
});

it('closes the microphone when the form goes away mid-sentence', async () => {
  const stop = vi.fn(() => new ArrayBuffer(8));
  vi.mocked(recordVoice).mockResolvedValue({ stop });
  open();
  fireEvent.click(voiceSwitch());
  fireEvent.click(await screen.findByRole('button', { name: 'Record' }));
  await screen.findByRole('button', { name: 'Done' });
  fireEvent.click(voiceSwitch());
  expect(stop).toHaveBeenCalled();
});
