import { vi } from 'vitest';

/**
 * A fake `navigator.mediaDevices` with real-looking cameras and microphones. `getUserMedia` behaves like Chrome's:
 * `deviceId: { exact }` opens that device or rejects with OverconstrainedError, no deviceId opens the first one.
 * Every stream it hands out is kept so tests can check which device is live and which were stopped.
 */
export interface FakeTrack {
  kind: 'video' | 'audio';
  label: string;
  deviceId: string;
  readyState: 'live' | 'ended';
  stop: () => void;
}

export interface FakeStream {
  device: MediaDeviceInfo;
  tracks: FakeTrack[];
  getTracks: () => FakeTrack[];
  getVideoTracks: () => FakeTrack[];
  getAudioTracks: () => FakeTrack[];
}

export const BUILT_IN_CAMERA = device('videoinput', 'cam-built-in', 'Built-in Camera');
export const USB_CAMERA = device('videoinput', 'cam-usb', 'USB Webcam');
export const BUILT_IN_MIC = device('audioinput', 'mic-built-in', 'Built-in Microphone');
export const USB_MIC = device('audioinput', 'mic-usb', 'USB Webcam Microphone');

function device(kind: MediaDeviceKind, deviceId: string, label: string): MediaDeviceInfo {
  return { kind, deviceId, label, groupId: label, toJSON: () => ({}) } as MediaDeviceInfo;
}

function error(name: string): Error {
  const e = new Error(name);
  e.name = name;
  return e;
}

export function installFakeMedia(options: {
  devices?: MediaDeviceInfo[];
  /** Device ids that exist but fail to open (e.g. in use by another app). */
  broken?: string[];
  denied?: boolean;
} = {}) {
  const devices = [...(options.devices ?? [BUILT_IN_CAMERA, USB_CAMERA, BUILT_IN_MIC, USB_MIC])];
  const streams: FakeStream[] = [];
  const changeListeners = new Set<() => void>();

  const getUserMedia = vi.fn(async (c: MediaStreamConstraints): Promise<MediaStream> => {
    if (options.denied) throw error('NotAllowedError');
    const kind: MediaDeviceKind = c.video ? 'videoinput' : 'audioinput';
    const spec = (kind === 'videoinput' ? c.video : c.audio) as boolean | MediaTrackConstraints;
    const exact = typeof spec === 'object' && spec.deviceId && typeof spec.deviceId === 'object'
      ? (spec.deviceId as ConstrainDOMStringParameters).exact as string | undefined : undefined;
    const candidates = devices.filter((d) => d.kind === kind);
    const chosen = exact === undefined ? candidates[0] : candidates.find((d) => d.deviceId === exact);
    if (!chosen) throw error(exact === undefined ? 'NotFoundError' : 'OverconstrainedError');
    if (options.broken?.includes(chosen.deviceId)) throw error('NotReadableError');
    const track: FakeTrack = {
      kind: kind === 'videoinput' ? 'video' : 'audio', label: chosen.label, deviceId: chosen.deviceId,
      readyState: 'live', stop: () => { track.readyState = 'ended'; },
    };
    const stream: FakeStream = {
      device: chosen, tracks: [track], getTracks: () => [track],
      getVideoTracks: () => (track.kind === 'video' ? [track] : []),
      getAudioTracks: () => (track.kind === 'audio' ? [track] : []),
    };
    streams.push(stream);
    return stream as unknown as MediaStream;
  });

  vi.stubGlobal('navigator', {
    ...navigator,
    mediaDevices: {
      getUserMedia,
      enumerateDevices: vi.fn(async () => [...devices]),
      addEventListener: (_: string, l: () => void) => changeListeners.add(l),
      removeEventListener: (_: string, l: () => void) => changeListeners.delete(l),
    },
  });

  return {
    getUserMedia,
    streams,
    /** Streams of this kind still running. */
    live: (kind: 'video' | 'audio') => streams.filter((s) => s.tracks.some((t) => t.kind === kind && t.readyState === 'live')),
    unplug(deviceId: string) {
      const i = devices.findIndex((d) => d.deviceId === deviceId);
      if (i >= 0) devices.splice(i, 1);
      changeListeners.forEach((l) => l());
    },
  };
}

/** A minimal Web Audio stand-in for the mic level meter; `setLevel` sets the waveform amplitude it reports. */
export function installFakeAudioContext() {
  let amplitude = 0;
  const contexts: { closed: boolean }[] = [];
  class FakeAudioContext {
    closed = false;
    constructor() { contexts.push(this); }
    createAnalyser() {
      return {
        fftSize: 1024,
        getFloatTimeDomainData: (a: Float32Array) => a.forEach((_, i) => { a[i] = i % 2 ? amplitude : -amplitude; }),
      };
    }
    createMediaStreamSource() { return { connect: () => {} }; }
    close() { this.closed = true; return Promise.resolve(); }
  }
  vi.stubGlobal('AudioContext', FakeAudioContext);
  return { contexts, setLevel: (a: number) => { amplitude = a; } };
}
