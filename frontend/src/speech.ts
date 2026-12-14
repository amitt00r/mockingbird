import { getSpeechToText, type SpeechToTextProvider } from './preferences';
import { openDictation, type DictationContext, type ListenHandlers as DictationHandlers, type Listener } from './dictation';
import { correctDictation, type Correction } from './dictationFixes';
import { Pcm16Decoder } from './resample';
import { voiceRate } from './voices';

/**
 * Speech, through the backend's `SpeechService` whatever service does the work: voices are synthesised there and
 * streamed here as audio (`/api/speech/speak`), and dictation streams the microphone there (`dictation.ts`) to Azure
 * or Whisper, as chosen on the Preferences page, else as the backend is configured. No key or token reaches the
 * browser.
 */

export type { DictationContext, Listener } from './dictation';

export interface Availability {
  enabled: boolean;
  reason: string | null;
}

/** A speech-to-text provider the backend offers; mirrors `SpeechService.DictationProvider`. */
export interface DictationProvider {
  provider: SpeechToTextProvider;
  label: string;
  /** Whether its partial text is the phrase in progress, rather than a status such as "Hearing you". */
  livePartials: boolean;
}

/**
 * Whether voices can speak, and whether the microphone can be transcribed (`dictation`): with the provider in use and
 * every provider the backend offers, so the UI lists them without knowing them in advance.
 */
export interface SpeechStatus extends Availability {
  dictation: Availability & { provider: DictationProvider | null; providers: DictationProvider[] };
}

/** Mirrors the backend's `SpeechService.Status`. */
interface StatusResponse {
  voicesProvider: string;
  voices: Availability;
  dictationProvider: SpeechToTextProvider;
  dictation: Availability;
  dictationProviders: DictationProvider[];
}

export async function checkSpeech(): Promise<SpeechStatus> {
  const chosen = getSpeechToText();
  try {
    const res = await fetch(`/api/speech/status${chosen ? `?provider=${chosen}` : ''}`);
    if (!res.ok) throw new Error(`status ${res.status}`);
    const body = (await res.json()) as StatusResponse;
    const providers = body.dictationProviders ?? [];
    const provider = providers.find((p) => p.provider === body.dictationProvider)
      ?? { provider: body.dictationProvider, label: body.dictationProvider, livePartials: false };
    return { ...body.voices, dictation: { ...body.dictation, provider, providers } };
  } catch {
    const off = { enabled: false, reason: 'Speech is unavailable: the server did not answer.' };
    return { ...off, dictation: { ...off, provider: null, providers: [] } };
  }
}

// --- Text to speech -------------------------------------------------------------------------------------

/** Audio is scheduled this far ahead, so the first chunk isn't cut off while the next is decoded. */
const LEAD_SECONDS = 0.05;
/** Played in pieces of at least this many seconds (the last may be shorter). */
const MIN_PIECE_SECONDS = 0.2;

let player: AudioContext | null = null;

function audioContext(): AudioContext {
  player ??= new AudioContext();
  if (player.state === 'suspended') void player.resume();
  return player;
}

// Browsers only let a page play audio once the user has interacted with it (the lobby's Join, a click in the chat):
// the player is created on the first interaction, so speech that starts later after an await is still allowed.
if (typeof window !== 'undefined' && typeof AudioContext !== 'undefined') {
  const unlock = () => {
    audioContext();
    window.removeEventListener('pointerdown', unlock, true);
    window.removeEventListener('keydown', unlock, true);
  };
  window.addEventListener('pointerdown', unlock, true);
  window.addEventListener('keydown', unlock, true);
}

let generation = 0;
let stopCurrent: (() => void) | null = null;

/** Stops whatever is playing, and cancels any speak() still waiting for audio. */
export function stopSpeaking() {
  generation++;
  stopCurrent?.();
  stopCurrent = null;
}

/**
 * Speaks `text` in `voice`. Resolves when playback ends or is stopped; resolves without speaking if another
 * speak()/stopSpeaking() supersedes it first. `onStart` is called when the first sound plays.
 */
export function speak(text: string, voice: string, onStart?: () => void): Promise<void> {
  stopSpeaking();
  const mine = generation;
  const abort = new AbortController();
  const sources = new Set<AudioBufferSourceNode>();

  return new Promise<void>((resolve, reject) => {
    let settled = false;
    const settle = (err?: Error) => {
      if (settled) return;
      settled = true;
      if (stopCurrent === stop) stopCurrent = null;
      if (err) reject(err);
      else resolve();
    };
    const silence = () => {
      abort.abort();
      sources.forEach((s) => {
        s.onended = null;
        try {
          s.stop();
        } catch {
          // never started
        }
      });
      sources.clear();
    };
    const stop = () => {
      silence();
      settle();
    };
    stopCurrent = stop;

    const started = () => {
      if (!abort.signal.aborted && mine === generation) onStart?.();
    };
    play(text, voice, abort.signal, sources, started, () => settle()).catch((e: Error) => {
      if (abort.signal.aborted) {
        settle();
        return;
      }
      silence();
      settle(e);
    });
  });
}

/** Fetches the voice's audio and plays it as it arrives; `onEnd` once the last of it has played. */
async function play(
  text: string,
  voice: string,
  signal: AbortSignal,
  sources: Set<AudioBufferSourceNode>,
  onStart: () => void,
  onEnd: () => void,
): Promise<void> {
  const res = await fetch('/api/speech/speak', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ text, voice, rate: voiceRate(voice) }),
    signal,
  });
  if (!res.ok) {
    const body = await res.json().catch(() => null);
    throw new Error(body?.detail ?? `Speaking failed (${res.status}).`);
  }
  if (!res.body) throw new Error('Speaking failed: no audio came back.');
  const rate = Number(res.headers.get('X-Sample-Rate')) || 24_000;
  const ctx = audioContext();
  const decoder = new Pcm16Decoder();
  const minPiece = Math.round(rate * MIN_PIECE_SECONDS);
  let next = 0;
  let playing = 0;
  let first = true;
  let streamDone = false;
  let waiting: Float32Array<ArrayBuffer>[] = [];
  let waitingLength = 0;

  const schedule = () => {
    if (!waitingLength || signal.aborted) return;
    const buffer = ctx.createBuffer(1, waitingLength, rate);
    let at = 0;
    for (const part of waiting) {
      buffer.copyToChannel(part, 0, at);
      at += part.length;
    }
    waiting = [];
    waitingLength = 0;
    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(ctx.destination);
    const startAt = Math.max(next, ctx.currentTime + LEAD_SECONDS);
    source.start(startAt);
    next = startAt + buffer.duration;
    playing++;
    sources.add(source);
    source.onended = () => {
      sources.delete(source);
      playing--;
      if (streamDone && playing === 0) onEnd();
    };
    if (first) {
      first = false;
      window.setTimeout(onStart, Math.max(0, (startAt - ctx.currentTime) * 1000));
    }
  };

  const reader = res.body.getReader();
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    const samples = decoder.push(value);
    waiting.push(samples);
    waitingLength += samples.length;
    if (waitingLength >= minPiece) schedule();
  }
  schedule();
  streamDone = true;
  if (playing === 0) onEnd(); // nothing to play
}

// --- Speech to text -------------------------------------------------------------------------------------

export interface ListenHandlers extends Omit<DictationHandlers, 'onFinal'> {
  /** A finished phrase, already corrected (`dictationFixes.ts`); `corrections` lists what was changed. */
  onFinal: (text: string, corrections?: Correction[]) => void;
}

/** Thrown by listen() when cancelListening() or a newer listen() supersedes it while it is still connecting. */
export class ListenCancelled extends Error {
  constructor() {
    super('Listening was cancelled');
  }
}

// At most one dictation is open at a time: Azure's free tier allows one concurrent recognition. Starting takes a
// connection to the backend and the service, so a stop can arrive before the caller has a Listener; the generation
// counter lets that stop cancel the start.
let micGeneration = 0;
let active: Listener | null = null;

/** Closes the open dictation, if any, and cancels a listen() still connecting. */
export function cancelListening(): Promise<void> {
  micGeneration++;
  const current = active;
  active = null;
  return current ? current.stop() : Promise.resolve();
}

/**
 * Continuous dictation from the microphone chosen in the lobby (`mediaDevices.ts`), else the default one, with the
 * service chosen on the Preferences page. Closes any dictation already open first; rejects with ListenCancelled if
 * superseded before it is listening, or with the backend's reason when the service can't be used.
 */
export async function listen(given: ListenHandlers, context?: DictationContext): Promise<Listener> {
  // Each finished phrase is corrected (`dictationFixes.ts`: complexity written as notation).
  const handlers: DictationHandlers = {
    ...given,
    onFinal: (text) => {
      const corrected = correctDictation(text);
      given.onFinal(corrected.text, corrected.corrections);
    },
  };
  await cancelListening();
  const mine = micGeneration;
  const dictation = await openDictation(getSpeechToText(), handlers, context).catch((e) => {
    throw mine === micGeneration ? e : new ListenCancelled();
  });
  if (mine !== micGeneration) {
    await dictation.stop({ discard: true });
    throw new ListenCancelled();
  }
  const listener: Listener = {
    stop: (options) => {
      if (active === listener) active = null;
      return dictation.stop(options);
    },
  };
  active = listener;
  return listener;
}
