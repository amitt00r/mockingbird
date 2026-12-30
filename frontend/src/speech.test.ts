import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { joinDictation } from './dictation';
import { checkSpeech, listen, speak, stopSpeaking, type ListenHandlers } from './speech';
import { setSpeechToText } from './preferences';
import { installFakeMedia } from './test/fakeMedia';

const RATE = 16_000;

let media: ReturnType<typeof installFakeMedia>;
let port: { onmessage: ((e: { data: Float32Array | null }) => void) | null; postMessage: () => void };
/** Samples still in the recorder when it is asked for the rest. */
let unsent: Float32Array | null;
let sockets: FakeSocket[];

/** The backend's dictation socket: records what the browser sent, and lets the test answer. */
class FakeSocket {
  static readonly OPEN = 1;
  readyState = 0;
  binaryType = 'blob';
  sent: (string | ArrayBuffer)[] = [];
  onmessage: ((e: { data: string }) => void) | null = null;
  onclose: (() => void) | null = null;

  constructor(readonly url: string) {
    sockets.push(this);
  }

  send(data: string | ArrayBuffer) {
    this.sent.push(data);
  }

  close() {
    if (this.readyState === 3) return;
    this.readyState = 3;
    this.onclose?.();
  }

  /** The backend sends an event. */
  emit(event: object) {
    if (event && (event as { type: string }).type === 'ready') this.readyState = 1;
    this.onmessage?.({ data: JSON.stringify(event) });
  }

  audioBytes() {
    return this.sent.filter((d): d is ArrayBuffer => typeof d !== 'string').reduce((n, d) => n + d.byteLength, 0);
  }

  commands() {
    return this.sent.filter((d): d is string => typeof d === 'string').map((d) => JSON.parse(d));
  }
}

const say = (ms = 600) =>
  port.onmessage?.({ data: Float32Array.from({ length: (RATE * ms) / 1000 }, (_, i) => (i % 2 ? 0.1 : -0.1)) });

function handlers() {
  return { onPartial: vi.fn(), onFinal: vi.fn(), onError: vi.fn() } satisfies ListenHandlers;
}

/** Starts listening and has the backend accept. */
async function started(h: ListenHandlers, context?: Parameters<typeof listen>[1]) {
  const listening = listen(h, context);
  await vi.waitFor(() => expect(sockets).toHaveLength(1));
  sockets[0].emit({ type: 'ready' });
  return listening;
}

beforeEach(() => {
  localStorage.clear();
  media = installFakeMedia();
  sockets = [];
  unsent = null;
  vi.stubGlobal('WebSocket', FakeSocket);
  vi.stubGlobal('AudioContext', class {
    sampleRate = RATE;
    destination = {};
    audioWorklet = { addModule: async () => {} };
    createMediaStreamSource() { return { connect: () => {} }; }
    async resume() {}
    async close() {}
  });
  vi.stubGlobal('AudioWorkletNode', class {
    port = (port = {
      onmessage: null,
      postMessage: () => {
        if (unsent) port.onmessage?.({ data: unsent });
        port.onmessage?.({ data: null });
      },
    });
    connect() {}
  });
  URL.createObjectURL = () => 'blob:recorder';
  URL.revokeObjectURL = () => {};
});

// The backend finishes every dictation a test leaves open, so the next listen() doesn't wait for it.
afterEach(() => sockets.forEach((s) => s.emit({ type: 'done' })));

describe('speech status', () => {
  it('reads voices and dictation from one call, with the provider chosen in Preferences', async () => {
    setSpeechToText('WHISPER');
    const providers = [
      { provider: 'AZURE', label: 'Azure', livePartials: true },
      { provider: 'WHISPER', label: 'Whisper', livePartials: false },
    ];
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({
      voices: { enabled: false, reason: 'Voice is off' },
      dictationProvider: 'WHISPER',
      dictation: { enabled: true, reason: null },
      dictationProviders: providers,
    })));
    vi.stubGlobal('fetch', fetchMock);

    expect(await checkSpeech()).toEqual({
      enabled: false, reason: 'Voice is off',
      dictation: { enabled: true, reason: null, provider: providers[1], providers },
    });
    expect(fetchMock).toHaveBeenCalledWith('/api/speech/status?provider=WHISPER');
  });

  it('turns speech off when the server does not answer', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('offline'); }));
    const status = await checkSpeech();
    expect(status.enabled).toBe(false);
    expect(status.dictation.enabled).toBe(false);
  });
});

describe('dictation', () => {
  it('streams the microphone and passes on what comes back, corrected', async () => {
    setSpeechToText('AZURE');
    const h = handlers();
    const listener = await started(h, { interviewId: 42 });
    const socket = sockets[0];
    expect(socket.url).toBe(`ws://${window.location.host}/api/speech/listen?provider=AZURE&interviewId=42`);

    say(600);
    expect(socket.audioBytes()).toBeGreaterThanOrEqual(2 * RATE * 0.5);
    socket.emit({ type: 'partial', text: 'it runs in big O of' });
    socket.emit({ type: 'final', text: 'It runs in big O of n squared.' });
    expect(h.onPartial).toHaveBeenCalledWith('it runs in big O of');
    expect(h.onFinal).toHaveBeenCalledWith('It runs in O(n²).', [expect.objectContaining({ written: 'O(n²)' })]);

    const stopped = listener.stop();
    await vi.waitFor(() => expect(socket.commands()).toContainEqual({ type: 'stop' }));
    expect(media.live('audio')).toHaveLength(0);
    socket.emit({ type: 'final', text: 'Last words.' });
    socket.emit({ type: 'done' });
    await stopped;
    expect(h.onFinal).toHaveBeenLastCalledWith('Last words.', []);
    expect(h.onPartial).toHaveBeenLastCalledWith('');
    expect(h.onError).not.toHaveBeenCalled();
  });

  it('asks for a microphone with noise suppression and echo cancellation', async () => {
    await started(handlers());
    expect(media.getUserMedia).toHaveBeenCalledWith({
      audio: expect.objectContaining({ noiseSuppression: true, echoCancellation: true }),
    });
  });

  it('sends the last samples on stop and waits for their text', async () => {
    const h = handlers();
    const listener = await started(h);
    say(60); // less than one message, so still here
    unsent = new Float32Array(400).fill(0.1); // and still in the recorder
    let stopped = false;
    const stopping = listener.stop().then(() => { stopped = true; });
    await vi.waitFor(() => expect(sockets[0].commands()).toContainEqual({ type: 'stop' }));
    expect(sockets[0].audioBytes()).toBe((960 + 400) * 2);
    expect(typeof sockets[0].sent.at(-1)).toBe('string'); // the audio went first
    expect(stopped).toBe(false);

    sockets[0].emit({ type: 'final', text: 'the last words' });
    sockets[0].emit({ type: 'done' });
    await stopping;
    expect(h.onFinal).toHaveBeenCalledWith('the last words', []);
  });

  it('joins the parts of a long phrase', () => {
    expect(joinDictation('', 'I would')).toBe('I would');
    expect(joinDictation('I would', 'shard it')).toBe('I would shard it');
    expect(joinDictation('I would shard it', '. Then cache it.')).toBe('I would shard it. Then cache it.');
    expect(joinDictation('typed ', 'said')).toBe('typed said');
  });

  it('does not open the microphone when the service is unavailable', async () => {
    const listening = listen(handlers());
    await vi.waitFor(() => expect(sockets).toHaveLength(1));
    sockets[0].emit({ type: 'error', message: 'No Whisper server answers' });
    await expect(listening).rejects.toThrow('No Whisper server answers');
    expect(media.getUserMedia).not.toHaveBeenCalled();
  });

  it('tells the backend when the kind of talk changes', async () => {
    const context = { candidateId: 7, roundType: 'CODING' as const } as Parameters<typeof listen>[1] & object;
    await started(handlers(), context);
    expect(sockets[0].url).toContain('candidateId=7&roundType=CODING');
    say();
    context.roundType = 'SYSTEM_DESIGN';
    say();
    context.roundType = undefined;
    say();
    expect(sockets[0].commands()).toEqual([
      { type: 'context', roundType: 'SYSTEM_DESIGN' },
      { type: 'context', roundType: null },
    ]);
  });

  it('drops what is not transcribed yet when discarding', async () => {
    const h = handlers();
    const listener = await started(h);
    say();
    await listener.stop({ discard: true });
    sockets[0].emit({ type: 'final', text: 'Too late.' });
    expect(h.onFinal).not.toHaveBeenCalled();
    expect(h.onError).not.toHaveBeenCalled();
    expect(sockets[0].readyState).toBe(3);
  });

  it('reports a failure once and closes the microphone', async () => {
    const h = handlers();
    const listener = await started(h);
    sockets[0].emit({ type: 'error', message: 'Whisper broke' });
    sockets[0].close();
    await listener.stop();
    expect(h.onError.mock.calls).toEqual([['Whisper broke']]);
    expect(media.live('audio')).toHaveLength(0);
  });

  it('reports a dropped connection', async () => {
    const h = handlers();
    await started(h);
    sockets[0].close();
    expect(h.onError.mock.calls).toEqual([['Dictation was disconnected.']]);
  });
});

describe('voices', () => {
  /** Plays instantly: each scheduled piece ends on the next tick. */
  let played: number[];

  beforeEach(() => {
    played = [];
    vi.stubGlobal('AudioContext', class {
      state = 'running';
      currentTime = 0;
      destination = {};
      createBuffer(_channels: number, length: number, sampleRate: number) {
        return { duration: length / sampleRate, copyToChannel: () => {} };
      }
      createBufferSource() {
        const source = {
          buffer: null as { duration: number } | null,
          onended: null as (() => void) | null,
          connect: () => {},
          start: () => {
            played.push(source.buffer!.duration);
            setTimeout(() => source.onended?.(), 0);
          },
          stop: () => {},
        };
        return source;
      }
      async resume() {}
    });
  });

  const audio = (bytes: number, chunks = 3) => new Response(new ReadableStream({
    start(controller) {
      const size = Math.ceil(bytes / chunks);
      for (let at = 0; at < bytes; at += size) controller.enqueue(new Uint8Array(Math.min(size, bytes - at)));
      controller.close();
    },
  }), { headers: { 'X-Sample-Rate': '24000' } });

  it('plays the streamed audio and resolves once it has played', async () => {
    const fetchMock = vi.fn(async () => audio(48_000 * 2 + 1)); // two seconds, and an odd byte split off
    vi.stubGlobal('fetch', fetchMock);
    const onStart = vi.fn();

    await speak('Hello there.', 'en-IN-AaravNeural', onStart);

    expect(played.reduce((a, b) => a + b, 0)).toBeCloseTo(2, 3);
    await vi.waitFor(() => expect(onStart).toHaveBeenCalledOnce());
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe('/api/speech/speak');
    expect(JSON.parse(init.body as string)).toEqual({ text: 'Hello there.', voice: 'en-IN-AaravNeural', rate: 20 });
  });

  it('reports why it could not speak', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ detail: 'Voice is off' }), { status: 502 })));
    await expect(speak('Hi', 'en-US-AvaNeural')).rejects.toThrow('Voice is off');
  });

  it('resolves without playing when stopped before the audio arrives', async () => {
    vi.stubGlobal('fetch', vi.fn((_: string, init: RequestInit) => new Promise<Response>((_resolve, reject) => {
      init.signal!.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')));
    })));
    const speaking = speak('Hi', 'en-US-AvaNeural');
    stopSpeaking();
    await speaking;
    expect(played).toEqual([]);
  });
});
