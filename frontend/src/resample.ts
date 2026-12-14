/**
 * Turns the microphone's samples into what dictation streams to the backend (`dictation.ts`): 16 kHz mono, signed
 * 16-bit little-endian. Pure, so it needs no audio devices.
 */

/** What the backend's speech-to-text takes. */
export const SAMPLE_RATE = 16_000;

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

/** Turns streamed signed 16-bit little-endian bytes into samples (-1 to 1), keeping an odd byte for the next chunk. */
export class Pcm16Decoder {
  private carry: number | null = null;

  push(bytes: Uint8Array): Float32Array<ArrayBuffer> {
    const all = this.carry === null ? bytes : Uint8Array.of(this.carry, ...bytes);
    const count = Math.floor(all.length / 2);
    const view = new DataView(all.buffer, all.byteOffset, count * 2);
    const out = new Float32Array(count);
    for (let i = 0; i < count; i++) out[i] = view.getInt16(i * 2, true) / 32768;
    this.carry = all.length % 2 ? all[all.length - 1] : null;
    return out;
  }
}
