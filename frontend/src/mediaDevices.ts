import { useEffect, useState, useSyncExternalStore } from 'react';

/**
 * The camera and microphone to use, chosen in the interview lobby and remembered per browser.
 * An empty id means the system default; a remembered device that is no longer plugged in also falls back to it.
 */
export type DeviceKind = 'videoinput' | 'audioinput';

const KEYS: Record<DeviceKind, string> = { videoinput: 'device:camera', audioinput: 'device:microphone' };

const listeners = new Set<() => void>();

const subscribe = (l: () => void) => {
  listeners.add(l);
  return () => {
    listeners.delete(l);
  };
};

export function getDeviceId(kind: DeviceKind): string {
  return localStorage.getItem(KEYS[kind]) ?? '';
}

export function setDeviceId(kind: DeviceKind, id: string) {
  if (id) localStorage.setItem(KEYS[kind], id);
  else localStorage.removeItem(KEYS[kind]);
  listeners.forEach((l) => l());
}

export function useDeviceId(kind: DeviceKind): string {
  return useSyncExternalStore(subscribe, () => getDeviceId(kind));
}

/** Browsers' own aliases for the default device, listed separately from the real devices (Chrome). */
const ALIASES = new Set(['default', 'communications', '']);

async function devicesOf(kind: DeviceKind): Promise<MediaDeviceInfo[]> {
  if (!navigator.mediaDevices?.enumerateDevices) return [];
  const all = await navigator.mediaDevices.enumerateDevices();
  return all.filter((d) => d.kind === kind && !ALIASES.has(d.deviceId));
}

/** The remembered device if it is still connected, else '' (the system default). */
export async function availableDeviceId(kind: DeviceKind): Promise<string> {
  const id = getDeviceId(kind);
  if (!id) return '';
  try {
    return (await devicesOf(kind)).some((d) => d.deviceId === id) ? id : '';
  } catch {
    return '';
  }
}

export interface DeviceList {
  cameras: MediaDeviceInfo[];
  microphones: MediaDeviceInfo[];
  /** Why the lists are empty or unnamed, if they are. */
  error: string | null;
}

/**
 * Lists cameras and microphones while `enabled`, following plugged/unplugged devices. Browsers hide device names
 * until the page has had camera/microphone access, so without names this asks for access once (then lets go).
 */
export function useMediaDevices(enabled: boolean): DeviceList {
  const [list, setList] = useState<DeviceList>({ cameras: [], microphones: [], error: null });

  useEffect(() => {
    if (!enabled) return;
    const media = navigator.mediaDevices;
    if (!media?.enumerateDevices) {
      setList({ cameras: [], microphones: [], error: 'This browser cannot list cameras and microphones.' });
      return;
    }
    let cancelled = false;
    let asked = false;

    const refresh = async () => {
      let [cameras, microphones] = await Promise.all([devicesOf('videoinput'), devicesOf('audioinput')]);
      let error: string | null = null;
      const unnamed = [...cameras, ...microphones].some((d) => !d.label);
      if ((unnamed || cameras.length + microphones.length === 0) && !asked && media.getUserMedia) {
        asked = true;
        try {
          const stream = await media.getUserMedia({ audio: true, video: true })
            .catch(() => media.getUserMedia({ audio: true })); // no camera, or camera refused
          stream.getTracks().forEach((t) => t.stop());
          [cameras, microphones] = await Promise.all([devicesOf('videoinput'), devicesOf('audioinput')]);
        } catch (e) {
          error = (e as Error).name === 'NotAllowedError'
            ? 'Allow camera and microphone access in the browser to choose devices.'
            : (e as Error).message;
        }
      }
      if (!cancelled) setList({ cameras, microphones, error });
    };

    void refresh();
    media.addEventListener('devicechange', refresh);
    return () => {
      cancelled = true;
      media.removeEventListener('devicechange', refresh);
    };
  }, [enabled]);

  return list;
}
