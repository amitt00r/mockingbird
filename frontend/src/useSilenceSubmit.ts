import { useCallback, useEffect, useRef, useState } from 'react';

/** Interview room: submit after this much silence, showing a countdown once silent for `warningMs`. */
export const ROOM_SILENCE = { submitMs: 10_000, warningMs: 5_000 } as const;

export interface SilenceTiming {
  /** Silence before what was said is submitted. */
  submitMs: number;
  /** Silence before the countdown appears. */
  warningMs: number;
}

/**
 * Hands-free submit for dictation: while `active`, submits after `timing.submitMs` without speech, as long as
 * `canSubmit()` (there is something to send); with nothing to send it just keeps listening. Call `heard()` from
 * the recogniser's callbacks whenever speech arrives. `remainingMs` is set once silent for `timing.warningMs`, so the
 * UI can show a countdown, and null otherwise. `cancel()` (Esc) calls off the pending auto-send: nothing is submitted
 * until speech is heard again, which arms it afresh; `cancelled` says it is called off, for a hint.
 */
export function useSilenceSubmit(active: boolean, canSubmit: () => boolean, submit: () => void,
  timing: SilenceTiming = ROOM_SILENCE) {
  const { submitMs, warningMs } = timing;
  const lastSpeech = useRef(Date.now());
  const canSubmitRef = useRef(canSubmit);
  const submitRef = useRef(submit);
  canSubmitRef.current = canSubmit;
  submitRef.current = submit;
  const [remainingMs, setRemainingMs] = useState<number | null>(null);
  const cancelledRef = useRef(false);
  const [cancelled, setCancelled] = useState(false);
  const setHeld = useCallback((held: boolean) => {
    cancelledRef.current = held;
    setCancelled(held);
  }, []);

  useEffect(() => {
    setRemainingMs(null);
    setHeld(false);
    if (!active) return;
    lastSpeech.current = Date.now();
    const timer = setInterval(() => {
      if (cancelledRef.current || !canSubmitRef.current()) {
        // Called off, or nothing to send yet: keep listening, and start the silence clock over.
        lastSpeech.current = Date.now();
        setRemainingMs(null);
        return;
      }
      const silent = Date.now() - lastSpeech.current;
      if (silent >= submitMs) {
        setRemainingMs(null);
        lastSpeech.current = Date.now();
        submitRef.current();
      } else {
        setRemainingMs(silent >= warningMs ? submitMs - silent : null);
      }
    }, 200);
    return () => clearInterval(timer);
  }, [active, submitMs, warningMs, setHeld]);

  const heard = useCallback(() => {
    lastSpeech.current = Date.now();
    setRemainingMs(null);
    if (cancelledRef.current) setHeld(false);
  }, [setHeld]);

  const cancel = useCallback(() => {
    lastSpeech.current = Date.now();
    setRemainingMs(null);
    setHeld(true);
  }, [setHeld]);

  return { heard, cancel, cancelled, remainingMs };
}
