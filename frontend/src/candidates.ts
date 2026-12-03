import { useSyncExternalStore } from 'react';
import { api } from './api';
import type { Candidate } from './types';
import { DATA_CHANGED, useAsync } from './useAsync';

/** The candidate chosen in the header, per browser: lists, the dashboard, the start form and Nikolai follow it. */
const ACTIVE_KEY = 'candidate:active';
const ACTIVE_CHANGED = 'candidate:active-changed';

/** At most this many candidates can be enrolled (the backend's `CandidateService.MAX_CANDIDATES`). */
export const MAX_CANDIDATES = 3;

function storedId(): number | null {
  const raw = localStorage.getItem(ACTIVE_KEY);
  const id = raw ? Number(raw) : NaN;
  return Number.isInteger(id) && id > 0 ? id : null;
}

export function setActiveCandidate(id: number | null) {
  if (id === null) localStorage.removeItem(ACTIVE_KEY);
  else localStorage.setItem(ACTIVE_KEY, String(id));
  window.dispatchEvent(new Event(ACTIVE_CHANGED));
}

function subscribe(onChange: () => void) {
  window.addEventListener(ACTIVE_CHANGED, onChange);
  window.addEventListener('storage', onChange);
  return () => {
    window.removeEventListener(ACTIVE_CHANGED, onChange);
    window.removeEventListener('storage', onChange);
  };
}

/** The stored choice when that candidate still exists, else the first enrolled; null when there are none. */
export function resolveActive(candidates: Candidate[], stored: number | null): Candidate | null {
  return candidates.find((c) => c.id === stored) ?? candidates[0] ?? null;
}

/** Candidates changed (added, renamed, deleted): every list reloads, the header switcher included. */
export function candidatesChanged() {
  window.dispatchEvent(new Event(DATA_CHANGED));
}

/**
 * The enrolled candidates and the active one. `activeId` is known straight away (from storage), before the list
 * loads, so pages can fetch that candidate's data without waiting; `active` is null until the list has loaded.
 */
export function useCandidates() {
  const { data, loading, error, reload } = useAsync(api.candidates.list);
  const stored = useSyncExternalStore(subscribe, storedId);
  const active = data ? resolveActive(data, stored) : null;
  return {
    candidates: data,
    active,
    /** The active candidate's id: stored, or resolved once the list has loaded. */
    activeId: data ? active?.id ?? null : stored,
    loading,
    error,
    reload,
  };
}
