import { availableDeviceId } from './mediaDevices';
import type { DictationContext, ListenHandlers, Listener } from './speech';
import { Resampler, toPcm16, UtteranceDetector } from './utterances';

/**
 * Dictation through the backend's Whisper server: records the microphone here, cuts it into phrases at pauses and
 * posts each one to /api/speech/transcribe. Whisper has no live transcript, so `onPartial` only says what is going on.
 */

/** Runs on the audio thread: passes the microphone's samples on in blocks. */
const RECORDER = `
registerProcessor('recorder', class extends AudioWorkletProcessor {
  constructor() { super(); this.block = new Float32Array(2048); this.length = 0; }
  process(inputs) {
    const samples = inputs[0][0];
    if (!samples) return true;
    this.block.set(samples, this.length);
    this.length += samples.length;
    if (this.length === this.block.length) { this.port.postMessage(this.block); this.length = 0; }
    return true;
  }
});`;

/** How often `onPartial` repeats while speaking or transcribing: each call restarts the hands-free silence clock. */
const STATUS_MS = 250;

/** What the backend heard: `heardSpeech` is false when its voice detector found none, so Whisper wasn't asked. */
interface Transcript {
  text: string;
  heardSpeech: boolean;
}

async function transcribe(phrase: Float32Array, signal: AbortSignal, context?: DictationContext): Promise<Transcript> {
  const query = new URLSearchParams();
  if (context?.interviewId) query.set('interviewId', String(context.interviewId));
  if (context?.candidateId) query.set('candidateId', String(context.candidateId));
  if (context?.roundType) query.set('roundType', context.roundType);
  const res = await fetch(`/api/speech/transcribe${query.size ? `?${query}` : ''}`, {
    method: 'POST', headers: { 'Content-Type': 'application/octet-stream' }, body: toPcm16(phrase), signal,
  });
  const body = await res.json().catch(() => null);
  if (!res.ok) throw new Error(body?.detail ?? `Transcription failed (${res.status}).`);
  return { text: body.text, heardSpeech: body.heardSpeech !== false };
}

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

/** Sends the microphone's samples to `onSamples` until the returned function is called. */
async function record(stream: MediaStream, onSamples: (samples: Float32Array, rate: number) => void) {
  const context = new AudioContext();
  const module = URL.createObjectURL(new Blob([RECORDER], { type: 'text/javascript' }));
  try {
    await context.audioWorklet.addModule(module);
    const recorder = new AudioWorkletNode(context, 'recorder', { channelCount: 1, channelCountMode: 'explicit' });
    recorder.port.onmessage = (e: MessageEvent<Float32Array>) => onSamples(e.data, context.sampleRate);
    context.createMediaStreamSource(stream).connect(recorder);
    recorder.connect(context.destination); // silent; browsers only run nodes that lead to an output
    await context.resume();
    return () => {
      recorder.port.onmessage = null;
      void context.close();
    };
  } catch (e) {
    void context.close();
    throw e;
  } finally {
    URL.revokeObjectURL(module);
  }
}

export async function listenWithWhisper(handlers: ListenHandlers, context?: DictationContext): Promise<Listener> {
  const stream = await openMicrophone();
  const detector = new UtteranceDetector();
  const abort = new AbortController();
  let resampler: Resampler | null = null;
  let waiting = 0; // phrases not transcribed yet
  let queue = Promise.resolve(); // one at a time, so the text arrives in the order it was said
  let stopping: Promise<void> | null = null;
  let closeRecorder = () => {};

  const status = () => {
    if (detector.speaking) handlers.onPartial('Hearing you');
    else if (waiting > 0) handlers.onPartial('Transcribing');
  };
  const timer = window.setInterval(status, STATUS_MS);

  const closeMicrophone = () => {
    closeRecorder();
    stream.getTracks().forEach((t) => t.stop());
  };

  /** Drops whatever isn't transcribed yet. */
  const discard = () => {
    abort.abort();
    window.clearInterval(timer);
    closeMicrophone();
    handlers.onPartial('');
  };

  const fail = (message: string) => {
    if (abort.signal.aborted) return;
    discard();
    handlers.onError(message);
  };

  const add = (phrase: Float32Array) => {
    waiting++;
    status();
    queue = queue.then(async () => {
      if (abort.signal.aborted) return;
      try {
        const { text, heardSpeech } = await transcribe(phrase, abort.signal, context);
        // Learn how loud real speech and the room's noise are, so noise stops counting as speech here.
        if (heardSpeech) detector.speech(phrase);
        else detector.notSpeech(phrase);
        if (text && !abort.signal.aborted) handlers.onFinal(text);
      } catch (e) {
        fail((e as Error).message);
      } finally {
        waiting--;
        if (waiting === 0 && !detector.speaking && !abort.signal.aborted) handlers.onPartial('');
      }
    });
  };

  try {
    closeRecorder = await record(stream, (samples, rate) => {
      resampler ??= new Resampler(rate);
      const wasSpeaking = detector.speaking;
      detector.push(resampler.push(samples)).forEach(add);
      // A sound too short to be a phrase was dropped: nothing to show for it.
      if (wasSpeaking && !detector.speaking && waiting === 0) handlers.onPartial('');
    });
  } catch (e) {
    discard();
    throw e;
  }
  stream.getAudioTracks().forEach((t) => {
    t.onended = () => fail('The microphone was disconnected.'); // not fired by our own stop()
  });

  return {
    stop: (options) => {
      if (options?.discard) {
        if (!abort.signal.aborted) discard();
        return queue;
      }
      stopping ??= (async () => {
        if (abort.signal.aborted) return;
        closeMicrophone();
        const last = detector.flush();
        if (last) add(last);
        await queue;
        window.clearInterval(timer);
        if (!abort.signal.aborted) handlers.onPartial('');
      })();
      return stopping;
    },
  };
}
