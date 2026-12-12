/**
 * Splits microphone audio into phrases for Whisper, which transcribes whole recordings rather than a stream: a phrase
 * starts when the sound rises above the background and ends at a pause. Pure, so it needs no audio devices.
 */

/** What Whisper expects. */
export const SAMPLE_RATE = 16_000;

const FRAME_MS = 20;
const FRAME_SAMPLES = (SAMPLE_RATE * FRAME_MS) / 1000;
const frames = (ms: number) => Math.round(ms / FRAME_MS);

/** Sound this long starts a phrase; shorter is a click. */
const START_FRAMES = frames(60);
/** Kept from before the phrase was noticed, so its first sound isn't cut off. */
const PRE_ROLL_FRAMES = frames(300);
/** A pause this long ends the phrase. */
const END_FRAMES = frames(900);
/** Whisper works in 30 s windows: past LONG a short pause is enough to end the phrase, and MAX always does. */
const LONG_FRAMES = frames(20_000);
const LONG_END_FRAMES = frames(240);
const MAX_FRAMES = frames(28_000);
/** A phrase with less sound than this is dropped: Whisper invents words for coughs and clicks. */
const MIN_VOICED_FRAMES = frames(160);

/** Loudness (RMS, 0-1) that counts as speech: well above the background, and never below MIN_LEVEL. */
const MIN_LEVEL = 0.006;
const ABOVE_BACKGROUND = 3;
const MAX_BACKGROUND = 0.03;
/** The background estimate drops to a quieter frame at once and rises slowly (doubling in about 5 s). */
const BACKGROUND_RISE = 2 ** (FRAME_MS / 5000);

/*
 * Learning from the backend's voice detector: when it finds no speech in a phrase (music or a TV in another room),
 * sound up to IGNORE_MARGIN times as loud as that phrase is ignored, so it stops showing as speech and holding up
 * hands-free sending. The level fades (halving every IGNORE_HALF_LIFE_MS) in case the noise stops, is only learnt
 * from phrases long enough not to be a cough, and never rises past a share of the candidate's own speech.
 */
const IGNORE_MARGIN = 1.5;
const IGNORE_HALF_LIFE_MS = 20_000;
const IGNORE_DECAY = 2 ** (-FRAME_MS / IGNORE_HALF_LIFE_MS);
const MIN_IGNORED_FRAMES = frames(1000);
const IGNORE_SHARE_OF_SPEECH = 0.4;
/** A phrase's loudness: this percentile of its frames, so its loud parts count, not its pauses. */
const PHRASE_LEVEL_PERCENTILE = 0.75;

const rms = (frame: Float32Array) => Math.sqrt(frame.reduce((sum, v) => sum + v * v, 0) / frame.length);

/** How loud a phrase is where it is loud (RMS, 0-1). */
export function phraseLevel(phrase: Float32Array): number {
  const levels: number[] = [];
  for (let at = 0; at + FRAME_SAMPLES <= phrase.length; at += FRAME_SAMPLES) {
    levels.push(rms(phrase.subarray(at, at + FRAME_SAMPLES)));
  }
  if (!levels.length) return 0;
  levels.sort((a, b) => a - b);
  return levels[Math.min(levels.length - 1, Math.floor(levels.length * PHRASE_LEVEL_PERCENTILE))];
}

function concat(parts: Float32Array[]): Float32Array {
  const all = new Float32Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) {
    all.set(p, at);
    at += p.length;
  }
  return all;
}

export class UtteranceDetector {
  private rest = new Float32Array(0);
  /** The phrase so far, or the last moments before one. */
  private buffer: Float32Array[] = [];
  private background = MIN_LEVEL / ABOVE_BACKGROUND;
  private loudRun = 0;
  private quietRun = 0;
  private voiced = 0;
  private inPhrase = false;
  /** Sound up to IGNORE_MARGIN times this loud isn't speech (learnt from `notSpeech`); fades over time. */
  private ignored = 0;
  /** How loud the candidate's speech was (`speech`); 0 until known. */
  private speechLevel = 0;

  /** Whether a phrase is being spoken (including the pause that may end it). */
  get speaking() {
    return this.inPhrase;
  }

  /** Adds 16 kHz samples; returns the phrases they completed. */
  push(samples: Float32Array): Float32Array[] {
    const all = concat([this.rest, samples]);
    const done: Float32Array[] = [];
    let at = 0;
    for (; at + FRAME_SAMPLES <= all.length; at += FRAME_SAMPLES) {
      const phrase = this.frame(all.slice(at, at + FRAME_SAMPLES));
      if (phrase) done.push(phrase);
    }
    this.rest = all.slice(at);
    return done;
  }

  /** The backend found speech in `phrase`: remember how loud the candidate speaks. */
  speech(phrase: Float32Array) {
    this.speechLevel = phraseLevel(phrase);
    if (this.ignored > this.speechLevel * IGNORE_SHARE_OF_SPEECH) this.ignored = this.speechLevel * IGNORE_SHARE_OF_SPEECH;
  }

  /** The backend found no speech in `phrase` (music, a TV): ignore sound about that loud for a while. */
  notSpeech(phrase: Float32Array) {
    if (phrase.length < MIN_IGNORED_FRAMES * FRAME_SAMPLES) return;
    let level = phraseLevel(phrase);
    if (this.speechLevel) level = Math.min(level, this.speechLevel * IGNORE_SHARE_OF_SPEECH);
    this.ignored = Math.max(this.ignored, level);
  }

  /** Ends the phrase being spoken, if any, and returns it. */
  flush(): Float32Array | null {
    return this.inPhrase ? this.finish() : null;
  }

  private frame(frame: Float32Array): Float32Array | null {
    const level = rms(frame);
    const loud = level > Math.max(MIN_LEVEL, this.background * ABOVE_BACKGROUND, this.ignored * IGNORE_MARGIN);
    this.ignored *= IGNORE_DECAY;
    this.background = Math.min(MAX_BACKGROUND, level, this.background * BACKGROUND_RISE);
    // Digital silence would leave nothing to rise from.
    this.background = Math.max(this.background, MIN_LEVEL / 10);

    this.buffer.push(frame);
    this.loudRun = loud ? this.loudRun + 1 : 0;
    this.quietRun = loud ? 0 : this.quietRun + 1;

    if (!this.inPhrase) {
      if (this.loudRun >= START_FRAMES) {
        this.inPhrase = true;
        this.voiced = this.loudRun;
      } else if (this.buffer.length > PRE_ROLL_FRAMES) {
        this.buffer.shift();
      }
      return null;
    }
    if (loud) this.voiced++;
    const pause = this.buffer.length >= LONG_FRAMES ? LONG_END_FRAMES : END_FRAMES;
    return this.quietRun >= pause || this.buffer.length >= MAX_FRAMES ? this.finish() : null;
  }

  private finish(): Float32Array | null {
    const phrase = this.voiced >= MIN_VOICED_FRAMES ? concat(this.buffer) : null;
    this.buffer = [];
    this.inPhrase = false;
    this.loudRun = 0;
    this.quietRun = 0;
    this.voiced = 0;
    return phrase;
  }
}

/** Converts a stream of samples to 16 kHz, averaging the input samples each output sample covers. */
export class Resampler {
  private readonly ratio: number;
  private sum = 0;
  private count = 0;
  private position = 0;

  constructor(inputRate: number) {
    this.ratio = inputRate / SAMPLE_RATE;
  }

  push(input: Float32Array): Float32Array {
    const out: number[] = [];
    for (const v of input) {
      this.sum += v;
      this.count++;
      this.position++;
      if (this.position < this.ratio) continue;
      const average = this.sum / this.count;
      while (this.position >= this.ratio) { // more than once when the input rate is below 16 kHz
        out.push(average);
        this.position -= this.ratio;
      }
      this.sum = 0;
      this.count = 0;
    }
    return Float32Array.from(out);
  }
}

/** Signed 16-bit little-endian samples, as the backend takes them. */
export function toPcm16(samples: Float32Array): ArrayBuffer {
  const view = new DataView(new ArrayBuffer(samples.length * 2));
  samples.forEach((v, i) => view.setInt16(i * 2, Math.round(Math.max(-1, Math.min(1, v)) * 32767), true));
  return view.buffer as ArrayBuffer;
}
