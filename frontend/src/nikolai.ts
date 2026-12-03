import { useSyncExternalStore } from 'react';

/**
 * Nikolai's persona constants and a tiny store for hiding his button, e.g. in the interview room, which has its
 * own microphone and voice.
 */
export const NIKOLAI = {
  name: 'Nikolai',
} as const;

/**
 * Russian Azure voices reading English, for a natural Russian accent; picked in the chat header. Lev Flash is the
 * default: the clearest, and as quick to start as the standard voices (HD voices take ~0.5 s longer).
 */
export const NIKOLAI_VOICES = [
  { id: 'ru-RU-Lev:MAI-Voice-2.1-Flash', label: 'Lev', detail: 'Clear and quick (default)' },
  { id: 'ru-RU-Lev:MAI-Voice-2.1', label: 'Lev HD', detail: 'Richer, a little slower to start' },
  { id: 'ru-RU-DmitryNeural', label: 'Dmitry', detail: 'Classic, strongest accent' },
] as const;

const VOICE_KEY = 'nikolai-voice';
const voiceListeners = new Set<() => void>();

function storedVoice(): string {
  const saved = localStorage.getItem(VOICE_KEY);
  return NIKOLAI_VOICES.some((v) => v.id === saved) ? saved! : NIKOLAI_VOICES[0].id;
}

/** Nikolai's voice, chosen under Settings → Preferences and remembered in this browser. */
export function useNikolaiVoice(): string {
  return useSyncExternalStore(
    (l) => {
      voiceListeners.add(l);
      return () => voiceListeners.delete(l);
    },
    storedVoice,
  );
}

export function setNikolaiVoice(id: string) {
  localStorage.setItem(VOICE_KEY, id);
  voiceListeners.forEach((l) => l());
}

/**
 * Openers: each gives his name and asks what to do, in a different mood, without listing what he can do (the
 * system prompt keeps it that way in his replies too). One is picked at random, never the same twice in a row.
 */
// {name} is the user's first name; without one, ", {name}" / " {name}" is left out.
const GREETINGS = [
  'Privet, {name}! What shall we work on today?',
  'Ah, there you are, {name}! Tell me, what do you need?',
  'Dobry den, {name}! So, what are we doing today?',
  'Nu, {name}, how can I help?',
  'Zdravstvuyte, {name}! Where do we begin?',
  'Hello, hello, {name}! What is on your mind?',
  'Privet, {name}. What would you like me to do?',
  'Ready when you are, {name}! What is the plan today?',
  'Ah, {name}! Davai, tell me what you need.',
  'Good to see you, {name}. How can I be useful today?',
  'Tea in hand and ready, {name}. What shall we do?',
  'Khorosho, {name}, you are back! What is first?',
];

let lastGreeting = -1;

/** The first word of a name ("Amit Toor" → "Amit"), or null. */
export function firstName(name: string | null | undefined): string | null {
  return name?.trim().split(/\s+/)[0] || null;
}

/** A random greeting addressed to `name` (a first name) when given, different from the previous one. */
export function nikolaiGreeting(name?: string | null): string {
  let i = Math.floor(Math.random() * GREETINGS.length);
  if (i === lastGreeting) i = (i + 1) % GREETINGS.length;
  lastGreeting = i;
  return greetingText(GREETINGS[i], name);
}

/** Fills a greeting template; exported for tests. */
export function greetingText(template: string, name?: string | null): string {
  return name ? template.replace('{name}', name) : template.replace(/,? \{name\}/, '');
}

export const GREETING_TEMPLATES: readonly string[] = GREETINGS;

let hiders = 0;
const listeners = new Set<() => void>();
const emit = () => listeners.forEach((l) => l());

/** Hides Nikolai while the returned function hasn't been called (use as a useEffect body). */
export function hideNikolai() {
  hiders++;
  emit();
  return () => {
    hiders--;
    emit();
  };
}

export function useNikolaiHidden() {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => hiders > 0,
  );
}
