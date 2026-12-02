import { VOICES, genderFromName, voiceFor, type VoiceGender } from './voices';

/**
 * The local face catalog: GAN-generated photos (no real people) in `public/faces/`, listed in its `index.json`, which
 * `scripts/fetch-faces.py` writes. An interviewer without an uploaded photo gets a face matching their voice: its
 * gender, and its accent's origin (British, American, Indian, Japanese) or, for other accents, a fitting ethnicity.
 * Each face has an apparent `age`; with the person's years of experience the pick is narrowed to the faces nearest
 * the age that suggests (`expectedAge`), so a principal engineer doesn't look 28. Within that the pick is random-looking
 * but stable (by id), so a person keeps their face. The catalog is git-ignored; without it `faceFor` returns null and
 * `avatarFor` falls back to the illustrated avatar.
 */

export type FaceOrigin = 'american' | 'british' | 'indian' | 'japanese';
export type FaceEthnicity = 'white' | 'black' | 'latino' | 'indian' | 'asian';

export interface Face {
  file: string;
  origin: FaceOrigin;
  ethnicity: FaceEthnicity;
  gender: VoiceGender;
  /** Apparent age in years, judged when the catalog was made; missing means any age. */
  age?: number;
}

/** Typical age for a career this long: starting work at 22 or so. */
export const expectedAge = (yearsOfExperience: number) => 22 + yearsOfExperience;

/** How many of the nearest-aged faces the pick chooses from: enough variety, still about the right age. */
export const AGE_CANDIDATES = 3;

/** Which faces fit an accent: those of one origin, or (for accents outside the four origins) of one ethnicity. */
export type FaceMatch = { origin: FaceOrigin } | { ethnicity: FaceEthnicity };

const ACCENT_MATCHES: [RegExp, FaceMatch][] = [
  [/^(US|Canadian) English/, { origin: 'american' }],
  [/^(British|Irish|Australian|New Zealand|South African) English/, { origin: 'british' }],
  [/^Indian English/, { origin: 'indian' }],
  [/^Japanese/, { origin: 'japanese' }],
  [/^(Chinese|Korean|Vietnamese|Thai|Indonesian|Hong Kong|Singaporean|Filipino)/, { ethnicity: 'asian' }],
  [/^(Nigerian|Kenyan|Tanzanian)/, { ethnicity: 'black' }],
  [/^(Latin American|Brazilian)/, { ethnicity: 'latino' }],
  [/^(Spanish|French|German|Italian|Dutch|Polish|Russian|Turkish)/, { ethnicity: 'white' }],
];

/** What faces suit a voice's accent; unknown accents (and voice ids) fall back to any face of the gender. */
export function faceMatch(accent: string | undefined): FaceMatch | null {
  return accent ? ACCENT_MATCHES.find(([pattern]) => pattern.test(accent))?.[1] ?? null : null;
}

let catalog: Face[] = [];

/** Loads `faces/index.json` once at startup; a missing or broken catalog just leaves it empty. */
export async function loadFaces(): Promise<void> {
  try {
    const response = await fetch('/faces/index.json');
    if (response.ok) setFaces(await response.json());
  } catch {
    // No catalog: illustrated avatars.
  }
}

export function setFaces(faces: Face[]) {
  catalog = faces;
}

const voiceById = new Map<string, (typeof VOICES)[number]>(VOICES.map((v) => [v.id, v]));

const genderOf = (label: string): VoiceGender => (label.endsWith('female voice') ? 'female' : 'male');

/** A stable number for a string (FNV-1a), for people who have no id yet. */
function hash(text: string): number {
  let h = 0x811c9dc5;
  for (let i = 0; i < text.length; i++) h = Math.imul(h ^ text.charCodeAt(i), 0x01000193);
  return h >>> 0;
}

/**
 * The catalog face for a person, chosen by their voice (or the default one `voiceFor` gives them), or null when
 * the catalog is empty. Consecutive ids get different faces within a pool, so a company's panel rarely repeats one.
 */
export function faceFor(
  person: { id?: number; name: string; voice?: string | null; yearsOfExperience?: number | null },
): string | null {
  if (catalog.length === 0) return null;
  const seed = person.id ?? hash(person.name);
  const voice = voiceById.get(voiceFor({ id: seed, name: person.name, voice: person.voice ?? null }));
  const gender = voice ? genderOf(voice.label) : genderFromName(person.name);
  const match = faceMatch(voice?.accent);
  const ofGender = catalog.filter((f) => f.gender === gender);
  const matching = match ? ofGender.filter((f) => ('origin' in match ? f.origin === match.origin : f.ethnicity === match.ethnicity)) : [];
  const pool = byAge(matching.length ? matching : ofGender.length ? ofGender : catalog, person.yearsOfExperience);
  return `/faces/${pool[seed % pool.length].file}`;
}

/** The faces nearest the age a career this long suggests (all of them when the experience or the ages are unknown). */
function byAge(pool: Face[], yearsOfExperience: number | null | undefined): Face[] {
  if (yearsOfExperience == null || pool.some((f) => f.age == null)) return pool;
  const target = expectedAge(yearsOfExperience);
  return [...pool].sort((a, b) => Math.abs(a.age! - target) - Math.abs(b.age! - target) || a.file.localeCompare(b.file))
    .slice(0, AGE_CANDIDATES);
}
