import { describe, expect, it } from 'vitest';
import { Pcm16Decoder, Resampler, SAMPLE_RATE, toPcm16 } from './resample';

/** `ms` of a 200 Hz tone at `amplitude` (0 = digital silence). */
const tone = (ms: number, amplitude: number, rate = SAMPLE_RATE) =>
  Float32Array.from({ length: (rate * ms) / 1000 }, (_, i) => amplitude * Math.sin((2 * Math.PI * 200 * i) / rate));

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

it('Pcm16Decoder reads samples split anywhere across chunks', () => {
  const bytes = new Uint8Array(toPcm16(Float32Array.from([0, 0.5, -0.5, 1])));
  const d = new Pcm16Decoder();
  const out = [...d.push(bytes.slice(0, 3)), ...d.push(bytes.slice(3, 4)), ...d.push(bytes.slice(4))];
  expect(out.map((v) => Math.round(v * 1000) / 1000)).toEqual([0, 0.5, -0.5, 1]);
});
