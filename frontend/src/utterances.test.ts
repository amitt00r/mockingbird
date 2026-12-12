import { describe, expect, it } from 'vitest';
import { Resampler, SAMPLE_RATE, toPcm16, UtteranceDetector } from './utterances';

/** `ms` of a 200 Hz tone at `amplitude` (0 = digital silence). */
const tone = (ms: number, amplitude: number, rate = SAMPLE_RATE) =>
  Float32Array.from({ length: (rate * ms) / 1000 }, (_, i) => amplitude * Math.sin((2 * Math.PI * 200 * i) / rate));
const ms = (samples: Float32Array) => (samples.length / SAMPLE_RATE) * 1000;

describe('UtteranceDetector', () => {
  it('returns a phrase once it is followed by a pause, with a little audio from before it', () => {
    const d = new UtteranceDetector();
    expect(d.push(tone(1000, 0.001))).toEqual([]);
    expect(d.push(tone(1500, 0.1))).toEqual([]);
    expect(d.speaking).toBe(true);
    const phrases = d.push(tone(1500, 0.001));
    expect(phrases).toHaveLength(1);
    expect(ms(phrases[0])).toBeGreaterThan(1500 + 900);
    expect(ms(phrases[0])).toBeLessThan(1500 + 900 + 400);
    expect(d.speaking).toBe(false);
  });

  it('keeps short pauses inside a phrase', () => {
    const d = new UtteranceDetector();
    const phrases = [tone(600, 0.1), tone(500, 0), tone(600, 0.1), tone(1000, 0)].flatMap((t) => d.push(t));
    expect(phrases).toHaveLength(1);
  });

  it('works the same whatever the block size', () => {
    const d = new UtteranceDetector();
    const audio = [tone(500, 0), tone(1000, 0.1), tone(1200, 0)];
    const phrases = audio.flatMap((t) => {
      const out: Float32Array[] = [];
      for (let i = 0; i < t.length; i += 683) out.push(...d.push(t.slice(i, i + 683)));
      return out;
    });
    expect(phrases).toHaveLength(1);
  });

  it('ignores clicks and quiet background', () => {
    const d = new UtteranceDetector();
    expect([tone(500, 0.001), tone(40, 0.5), tone(1000, 0.001), tone(100, 0.5), tone(1500, 0.001)]
      .flatMap((t) => d.push(t))).toEqual([]);
    expect(d.flush()).toBeNull();
  });

  it('gets used to steady noise, and still hears speech over it', () => {
    const d = new UtteranceDetector();
    d.push(tone(28_000, 0.02));
    expect(d.push(tone(5000, 0.02))).toEqual([]);
    expect(d.speaking).toBe(false);
    d.push(tone(500, 0.2));
    expect(d.speaking).toBe(true);
  });

  it('cuts speech that never pauses before Whisper\'s 30 s window', () => {
    const d = new UtteranceDetector();
    // Syllables: short dips keep the background estimate low.
    const phrases = Array.from({ length: 100 }).flatMap(() => [...d.push(tone(400, 0.1)), ...d.push(tone(100, 0.001))]);
    expect(phrases.length).toBeGreaterThanOrEqual(1);
    phrases.forEach((p) => expect(ms(p)).toBeLessThanOrEqual(28_000));
  });

  it('flushes a phrase still being spoken', () => {
    const d = new UtteranceDetector();
    d.push(tone(800, 0.1));
    expect(ms(d.flush()!)).toBe(800);
    expect(d.flush()).toBeNull();
  });
});

describe('Resampler', () => {
  it.each([48_000, 44_100, 16_000, 8_000])('turns %i Hz into 16 kHz across blocks', (rate) => {
    const r = new Resampler(rate);
    const input = tone(1000, 0.5, rate);
    let length = 0;
    let peak = 0;
    for (let i = 0; i < input.length; i += 1000) {
      const out = r.push(input.slice(i, i + 1000));
      length += out.length;
      peak = Math.max(peak, ...out);
    }
    expect(Math.abs(length - SAMPLE_RATE)).toBeLessThanOrEqual(1);
    expect(peak).toBeGreaterThan(0.48);
    expect(peak).toBeLessThanOrEqual(0.5);
  });
});

it('toPcm16 writes clamped little-endian samples', () => {
  expect([...new Uint8Array(toPcm16(Float32Array.from([0, 1, -2])))]).toEqual([0, 0, 0xff, 0x7f, 0x01, 0x80]);
});

describe('learning what is not speech from the backend', () => {
  /** Music from another room: loud beats with short dips, which keep the background estimate low. */
  const music = (d: UtteranceDetector, seconds: number) => Array.from({ length: seconds * 2 })
    .flatMap(() => [...d.push(tone(400, 0.04)), ...d.push(tone(100, 0.002))]);

  it('ignores sound as loud as a phrase the backend found no speech in, but still hears the candidate', () => {
    const d = new UtteranceDetector();
    const first = [...music(d, 3), ...d.push(tone(1200, 0.002))];
    expect(first.length).toBeGreaterThanOrEqual(1);
    first.forEach((p) => d.notSpeech(p));

    expect([...music(d, 5), ...d.push(tone(1200, 0.002))]).toEqual([]);
    expect(d.speaking).toBe(false);

    // The candidate, close to the microphone.
    expect([...d.push(tone(800, 0.3)), ...d.push(tone(1200, 0.002))]).toHaveLength(1);
  });

  it('forgets the noise level over time, and never learns one near the candidate\'s own speech', () => {
    const d = new UtteranceDetector();
    const speech = [...d.push(tone(800, 0.1)), ...d.push(tone(1200, 0.002))];
    d.speech(speech[0]);
    // A long loud rejected phrase (say, a cough fit) only raises the level to a share of the candidate's.
    d.notSpeech(tone(1500, 0.5));
    expect([...d.push(tone(800, 0.1)), ...d.push(tone(1200, 0.002))]).toHaveLength(1);

    const later = new UtteranceDetector();
    later.notSpeech(tone(1500, 0.04));
    expect([...music(later, 2), ...later.push(tone(1200, 0.002))]).toEqual([]);
    later.push(tone(90_000, 0)); // a minute and a half of quiet
    expect([...music(later, 3), ...later.push(tone(1200, 0.002))].length).toBeGreaterThanOrEqual(1);
  });

  it('learns nothing from a short phrase', () => {
    const d = new UtteranceDetector();
    d.notSpeech(tone(500, 0.3));
    expect([...d.push(tone(800, 0.1)), ...d.push(tone(1200, 0.002))]).toHaveLength(1);
  });
});
