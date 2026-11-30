import { useEffect, useState } from 'react';
import { useDeviceId } from '../mediaDevices';

/** How often the level is sampled for display. */
const SAMPLE_MS = 50;

/**
 * Live input level (0-1) of the chosen microphone (`mediaDevices.ts`) while `enabled`, for the lobby's mic check.
 * The audio goes only to a local analyser; it is never recorded or sent anywhere. Reopens when the choice changes.
 */
export function useMicLevel(enabled: boolean) {
  const deviceId = useDeviceId('audioinput');
  const [level, setLevel] = useState(0);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!enabled) return;
    if (!navigator.mediaDevices?.getUserMedia) {
      setError('Microphone is not available in this browser.');
      return;
    }
    let cancelled = false;
    let stream: MediaStream | null = null;
    let context: AudioContext | null = null;
    let timer: number | undefined;

    const open = (device: string) => navigator.mediaDevices.getUserMedia({
      audio: device ? { deviceId: { exact: device } } : true, video: false,
    });
    open(deviceId)
      .catch((e: Error) => (deviceId && e.name !== 'NotAllowedError' ? open('') : Promise.reject(e)))
      .then((s) => {
        if (cancelled) {
          s.getTracks().forEach((t) => t.stop());
          return;
        }
        stream = s;
        setError(null);
        context = new AudioContext();
        const analyser = context.createAnalyser();
        analyser.fftSize = 1024;
        context.createMediaStreamSource(s).connect(analyser);
        const samples = new Float32Array(analyser.fftSize);
        let shown = 0;
        timer = window.setInterval(() => {
          analyser.getFloatTimeDomainData(samples);
          let sum = 0;
          for (const v of samples) sum += v * v;
          const rms = Math.sqrt(sum / samples.length);
          // Speech RMS is roughly 0.01-0.3: scale so normal talking fills most of the bar, then fall back gently.
          const target = Math.min(1, Math.sqrt(rms) * 1.6);
          shown = target > shown ? target : shown * 0.85;
          setLevel(shown < 0.02 ? 0 : shown);
        }, SAMPLE_MS);
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.name === 'NotAllowedError' ? 'Microphone permission was denied.' : e.message);
      });

    return () => {
      cancelled = true;
      window.clearInterval(timer);
      stream?.getTracks().forEach((t) => t.stop());
      void context?.close();
      setLevel(0);
    };
  }, [enabled, deviceId]);

  return { level, error };
}
