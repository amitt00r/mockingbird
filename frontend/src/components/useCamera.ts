import { useEffect, useState } from 'react';
import { useDeviceId } from '../mediaDevices';

/**
 * Local camera preview only; video is never recorded or sent anywhere. Uses the camera chosen in the lobby
 * (`mediaDevices.ts`), or any camera if that one is not connected.
 */
export function useCamera(enabled: boolean) {
  const deviceId = useDeviceId('videoinput');
  const [stream, setStream] = useState<MediaStream | null>(null);
  const [error, setError] = useState<string | null>(null);
  // Set when the chosen camera couldn't be opened and the preview fell back to another one.
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    if (!enabled) return;
    let active: MediaStream | null = null;
    let cancelled = false;
    if (!navigator.mediaDevices?.getUserMedia) {
      setError('Camera is not available in this browser.');
      return;
    }
    const open = (device: string) => navigator.mediaDevices.getUserMedia({
      video: { width: 640, height: 480, ...(device ? { deviceId: { exact: device } } : {}) },
      audio: false,
    });
    // The chosen camera exactly (a mere preference may be ignored), else any camera if it can't be opened.
    let fallback: string | null = null;
    open(deviceId)
      .catch((e: Error) => {
        if (!deviceId || e.name === 'NotAllowedError') throw e;
        fallback = `Couldn't open the chosen camera (${e.name}), so the default one is shown.`;
        return open('');
      })
      .then((s) => {
        if (cancelled) {
          s.getTracks().forEach((t) => t.stop());
          return;
        }
        active = s;
        setStream(s);
        setError(null);
        setNotice(fallback);
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.name === 'NotAllowedError' ? 'Camera permission was denied.' : e.message);
      });
    return () => {
      cancelled = true;
      active?.getTracks().forEach((t) => t.stop());
      setStream(null);
      setNotice(null);
    };
  }, [enabled, deviceId]);

  return { stream, error, notice };
}
