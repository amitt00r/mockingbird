import { availableDeviceId } from './mediaDevices';
import type { SpeechToTextProvider } from './preferences';
import { Resampler, SAMPLE_RATE, toPcm16 } from './resample';
import type { RoundType } from './types';

/**
 * Dictation, the same for every speech-to-text service: the microphone is recorded here and streamed to the backend
 * over one WebSocket (`/api/speech/listen`, the backend's `DictationSocketHandler`), which passes it to Azure or
 * Whisper and streams back the phrase in progress (or, for Whisper, what is happening to it) and each finished phrase.
 */

export interface Listener {
  /**
   * Closes the microphone; resolves once everything said has been passed to `onFinal`. With `discard`, speech not
   * transcribed yet is dropped instead.
   */
  stop: (options?: { discard?: boolean }) => Promise<void>;
}

export interface ListenHandlers {
  /** The phrase in progress, or what is happening to it ("Hearing you", "Transcribing"); '' when there is none. */
  onPartial: (text: string) => void;
  /** A finished phrase, or the next part of a long one: add it with `joinDictation`. */
  onFinal: (text: string) => void;
  onError: (message: string) => void;
}

/**
 * What is being dictated for, so the backend can tell the service the words likely to come up (its
 * `DictationVocabulary`): the interview being answered (its question, panel, company, round type and the candidate's
 * resume names), else the candidate dictating.
 */
export interface DictationContext {
  interviewId?: number;
  candidateId?: number | null;
  /**
   * Outside an interview, the kind of talk to expect: CODING or SYSTEM_DESIGN adds that kind's words (in an interview
   * the backend reads the interview's own). Read as audio is sent, so changing it on the object passed to listen()
   * changes what is listened for from then on (the dictation test does, step by step).
   */
  roundType?: RoundType;
}

/** Adds dictated text to what is there. A part that starts with punctuation ends the sentence before it. */
export function joinDictation(before: string, text: string): string {
  return before && text && !/^[.,;:?!]/.test(text) && !/\s$/.test(before) ? `${before} ${text}` : before + text;
}

/** Runs on the audio thread: passes the microphone's samples on in blocks. */
const RECORDER = `
registerProcessor('recorder', class extends AudioWorkletProcessor {
  constructor() {
    super();
    this.block = new Float32Array(2048);
    this.length = 0;
    // Asked for what is left when recording stops; null says that was all.
    this.port.onmessage = () => {
      if (this.length) this.port.postMessage(this.block.slice(0, this.length));
      this.length = 0;
      this.port.postMessage(null);
    };
  }
  process(inputs) {
    const samples = inputs[0][0];
    if (!samples) return true;
    this.block.set(samples, this.length);
    this.length += samples.length;
    if (this.length === this.block.length) { this.port.postMessage(this.block); this.length = 0; }
    return true;
  }
});`;

/** Audio goes to the backend 100 ms at a time (3,200 bytes, under its 8 KiB message limit). */
export const CHUNK_SAMPLES = SAMPLE_RATE / 10;
/** How long stop() waits for the recorder's last samples, which are normally there at once. */
const DRAIN_TIMEOUT_MS = 300;
/** How long stop() waits for the last phrase before giving up on it. */
const STOP_TIMEOUT_MS = 30_000;

/** What the backend sends; `closed` is the socket closing. */
type DictationEvent =
  | { type: 'ready' }
  | { type: 'partial'; text: string }
  | { type: 'final'; text: string }
  | { type: 'error'; message: string }
  | { type: 'done' }
  | { type: 'closed' };

export function dictationUrl(provider: SpeechToTextProvider | null, context?: DictationContext): string {
  const query = new URLSearchParams();
  if (provider) query.set('provider', provider);
  if (context?.interviewId) query.set('interviewId', String(context.interviewId));
  if (context?.candidateId) query.set('candidateId', String(context.candidateId));
  if (context?.roundType) query.set('roundType', context.roundType);
  const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws';
  return `${scheme}://${window.location.host}/api/speech/listen${query.size ? `?${query}` : ''}`;
}

/** Opens the socket; resolves once the backend says audio can be sent, rejects with its reason if it can't. */
function connect(url: string, onEvent: (event: DictationEvent) => void): Promise<WebSocket> {
  return new Promise((resolve, reject) => {
    const socket = new WebSocket(url);
    socket.binaryType = 'arraybuffer';
    let ready = false;
    socket.onmessage = (e: MessageEvent<string>) => {
      const event = JSON.parse(e.data) as DictationEvent;
      if (ready) {
        onEvent(event);
      } else if (event.type === 'ready') {
        ready = true;
        resolve(socket);
      } else if (event.type === 'error') {
        reject(new Error(event.message));
        socket.close();
      }
    };
    socket.onclose = () => {
      if (ready) onEvent({ type: 'closed' });
      else reject(new Error('Dictation is unavailable: the server did not answer.'));
    };
  });
}

/** The microphone chosen in the lobby, processed the way dictation hears it. */
async function openMicrophone(): Promise<MediaStream> {
  if (!navigator.mediaDevices?.getUserMedia) throw new Error('Microphone is not available in this browser.');
  const id = await availableDeviceId('audioinput');
  const audio = { echoCancellation: true, noiseSuppression: true, autoGainControl: true };
  try {
    return await navigator.mediaDevices.getUserMedia({ audio: id ? { ...audio, deviceId: { exact: id } } : audio });
  } catch (e) {
    if ((e as Error).name === 'NotAllowedError') throw new Error('Microphone permission was denied.');
    if (!id) throw e;
    return navigator.mediaDevices.getUserMedia({ audio });
  }
}

/** Sends the microphone's samples to `onSamples` until closed; `drain` first passes on those still in the recorder. */
async function record(stream: MediaStream, onSamples: (samples: Float32Array, rate: number) => void) {
  const context = new AudioContext();
  const module = URL.createObjectURL(new Blob([RECORDER], { type: 'text/javascript' }));
  try {
    await context.audioWorklet.addModule(module);
    const recorder = new AudioWorkletNode(context, 'recorder', { channelCount: 1, channelCountMode: 'explicit' });
    let drained = () => {};
    recorder.port.onmessage = (e: MessageEvent<Float32Array | null>) => {
      if (e.data) onSamples(e.data, context.sampleRate);
      else drained();
    };
    context.createMediaStreamSource(stream).connect(recorder);
    recorder.connect(context.destination); // silent; browsers only run nodes that lead to an output
    await context.resume();
    return {
      drain: () => new Promise<void>((resolve) => {
        drained = resolve;
        window.setTimeout(resolve, DRAIN_TIMEOUT_MS);
        recorder.port.postMessage('drain');
      }),
      close: () => {
        recorder.port.onmessage = null;
        void context.close();
      },
    };
  } catch (e) {
    void context.close();
    throw e;
  } finally {
    URL.revokeObjectURL(module);
  }
}

export interface Recorder {
  /** Closes the microphone and returns what was recorded, as dictation would send it. */
  stop: () => ArrayBuffer;
}

/** Records the microphone here instead of streaming it, for a voice profile (`components/VoiceEnrolment`). */
export async function recordVoice(onEnded: () => void): Promise<Recorder> {
  const stream = await openMicrophone();
  const parts: Float32Array[] = [];
  let resampler: Resampler | null = null;
  const release = () => stream.getTracks().forEach((t) => t.stop());
  let recording: Awaited<ReturnType<typeof record>>;
  try {
    recording = await record(stream, (samples, rate) => {
      resampler ??= new Resampler(rate);
      parts.push(resampler.push(samples));
    });
  } catch (e) {
    release();
    throw e;
  }
  stream.getAudioTracks().forEach((t) => { t.onended = onEnded; }); // unplugged; not fired by our own stop()
  return {
    stop: () => {
      recording.close();
      release();
      const all = new Float32Array(parts.reduce((n, p) => n + p.length, 0));
      let at = 0;
      for (const part of parts) {
        all.set(part, at);
        at += part.length;
      }
      return toPcm16(all);
    },
  };
}

/**
 * Starts dictating: connects first (so a service that is down never opens the microphone), then records.
 * Rejects with the backend's reason when the service can't be used.
 */
export async function openDictation(
  provider: SpeechToTextProvider | null,
  handlers: ListenHandlers,
  context?: DictationContext,
): Promise<Listener> {
  let socket: WebSocket | null = null;
  let ended = false; // done, failed or discarded: nothing more is passed on
  let finishing: (() => void) | null = null;
  let stopping: Promise<void> | null = null;
  let closeMicrophone = () => {};
  let drainMicrophone = () => Promise.resolve();
  let pending: Float32Array[] = [];
  let pendingLength = 0;

  const end = () => {
    ended = true;
    closeMicrophone();
    socket?.close();
    handlers.onPartial('');
    finishing?.();
  };
  const fail = (message: string) => {
    if (ended) return;
    end();
    handlers.onError(message);
  };
  const onEvent = (event: DictationEvent) => {
    if (ended) return;
    switch (event.type) {
      case 'partial': handlers.onPartial(event.text); break;
      case 'final': handlers.onFinal(event.text); break;
      case 'error': fail(event.message); break;
      case 'done': end(); break;
      case 'closed': fail('Dictation was disconnected.'); break;
    }
  };

  socket = await connect(dictationUrl(provider, context), onEvent);
  const open = socket;

  let sentRoundType = context?.roundType;
  const send = () => {
    if (!pendingLength || open.readyState !== WebSocket.OPEN) return;
    if (context && context.roundType !== sentRoundType) {
      sentRoundType = context.roundType;
      open.send(JSON.stringify({ type: 'context', roundType: sentRoundType ?? null }));
    }
    const block = new Float32Array(pendingLength);
    let at = 0;
    for (const part of pending) {
      block.set(part, at);
      at += part.length;
    }
    pending = [];
    pendingLength = 0;
    open.send(toPcm16(block));
  };

  let stream: MediaStream;
  try {
    stream = await openMicrophone();
  } catch (e) {
    ended = true;
    open.close();
    throw e;
  }
  let resampler: Resampler | null = null;
  try {
    const recording = await record(stream, (samples, rate) => {
      if (ended) return;
      resampler ??= new Resampler(rate);
      const converted = resampler.push(samples);
      pending.push(converted);
      pendingLength += converted.length;
      if (pendingLength >= CHUNK_SAMPLES) send();
    });
    drainMicrophone = recording.drain;
    closeMicrophone = () => {
      recording.close();
      stream.getTracks().forEach((t) => t.stop());
    };
  } catch (e) {
    ended = true;
    stream.getTracks().forEach((t) => t.stop());
    open.close();
    throw e;
  }
  stream.getAudioTracks().forEach((t) => {
    t.onended = () => fail('The microphone was disconnected.'); // not fired by our own stop()
  });

  return {
    stop: (options) => {
      if (options?.discard) {
        if (!ended) end();
        return stopping ?? Promise.resolve();
      }
      stopping ??= new Promise<void>((resolve) => {
        if (ended) {
          resolve();
          return;
        }
        finishing = resolve;
        void drainMicrophone().then(() => {
          if (ended) return;
          closeMicrophone();
          send();
          open.send(JSON.stringify({ type: 'stop' }));
        });
        window.setTimeout(() => {
          if (!ended) end();
        }, STOP_TIMEOUT_MS);
      });
      return stopping;
    },
  };
}
