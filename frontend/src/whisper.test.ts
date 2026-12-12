import { beforeEach, describe, expect, it, vi } from 'vitest';
import { checkSpeech, listen, type ListenHandlers } from './speech';
import { installFakeMedia } from './test/fakeMedia';

const RATE = 16_000;
const sound = (ms: number, level: number) =>
  Float32Array.from({ length: (RATE * ms) / 1000 }, (_, i) => (i % 2 ? level : -level));

let media: ReturnType<typeof installFakeMedia>;
let port: { onmessage: ((e: { data: Float32Array }) => void) | null };
let transcripts: (() => Promise<Response>)[];
let available: boolean;

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });
const say = (ms = 600) => port.onmessage?.({ data: sound(ms, 0.1) });
const pause = () => port.onmessage?.({ data: sound(1000, 0) });

function handlers() {
  return { onPartial: vi.fn(), onFinal: vi.fn(), onError: vi.fn() } satisfies ListenHandlers;
}

beforeEach(() => {
  media = installFakeMedia();
  available = true;
  transcripts = [];
  vi.stubGlobal('AudioContext', class {
    sampleRate = RATE;
    destination = {};
    audioWorklet = { addModule: async () => {} };
    createMediaStreamSource() { return { connect: () => {} }; }
    async resume() {}
    async close() {}
  });
  vi.stubGlobal('AudioWorkletNode', class {
    port = (port = { onmessage: null });
    connect() {}
  });
  URL.createObjectURL = () => 'blob:recorder';
  URL.revokeObjectURL = () => {};
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url === '/api/speech/token') return json({ enabled: false, reason: 'Voice is off' });
    if (url === '/api/speech/speech-to-text') {
      return json({ provider: 'WHISPER', available, reason: available ? null : 'No Whisper server' });
    }
    return transcripts.shift()!();
  }));
});

describe('dictation with Whisper', () => {
  it('is available without Azure voices', async () => {
    expect(await checkSpeech()).toEqual({
      enabled: false, reason: 'Voice is off', dictation: { enabled: true, reason: null, provider: 'WHISPER' },
    });
  });

  it('does not open the microphone when the server is down', async () => {
    available = false;
    await expect(listen(handlers())).rejects.toThrow('No Whisper server');
    expect(media.getUserMedia).not.toHaveBeenCalled();
  });

  it('delivers phrases in order, and stop() waits for the one being spoken', async () => {
    transcripts = [async () => json({ text: 'First.' }), async () => json({ text: 'Second.' })];
    const h = handlers();
    const listener = await listen(h);
    say();
    pause();
    say();
    await listener.stop();
    expect(h.onFinal.mock.calls.map(([text]) => text)).toEqual(['First.', 'Second.']);
    expect(h.onPartial).toHaveBeenLastCalledWith('');
    expect(media.live('audio')).toHaveLength(0);
  });

  it('tells the backend what is being dictated for, so Whisper can be told the words likely to come up', async () => {
    transcripts = [async () => json({ text: 'Sharded by user ID.' })];
    const listener = await listen(handlers(), { interviewId: 42 });
    say();
    await listener.stop();
    expect(vi.mocked(fetch).mock.calls.map(([url]) => url)).toContain('/api/speech/transcribe?interviewId=42');
  });

  it('drops what is not transcribed yet when discarding', async () => {
    let finish = (_: Response) => {};
    transcripts = [() => new Promise((resolve) => { finish = resolve; })];
    const h = handlers();
    const listener = await listen(h);
    say();
    pause();
    await vi.waitFor(() => expect(transcripts).toHaveLength(0));
    const stopped = listener.stop({ discard: true });
    finish(json({ text: 'Too late.' }));
    await stopped;
    expect(h.onFinal).not.toHaveBeenCalled();
    expect(h.onError).not.toHaveBeenCalled();
  });

  it('reports a failed transcription once and closes the microphone', async () => {
    transcripts = [async () => json({ detail: 'Whisper broke' }, 502)];
    const h = handlers();
    const listener = await listen(h);
    say();
    await listener.stop();
    expect(h.onError.mock.calls).toEqual([['Whisper broke']]);
    expect(media.live('audio')).toHaveLength(0);
  });
});
