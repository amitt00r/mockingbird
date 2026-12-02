import { createAvatar } from '@dicebear/core';
import { personas } from '@dicebear/collection';
import { faceFor } from './faces';

const cache = new Map<string, string>();

/**
 * The interviewer's uploaded photo if set, else a face from the local catalog matching their voice and experience
 * (`faces.ts`), else (no catalog) an illustrated placeholder seeded by name.
 */
export function avatarFor(person: {
  id?: number; name: string; voice?: string | null; yearsOfExperience?: number | null; photoUrl?: string | null;
}): string {
  if (person.photoUrl) return person.photoUrl;
  const face = faceFor(person);
  if (face) return face;
  let uri = cache.get(person.name);
  if (!uri) {
    uri = createAvatar(personas, {
      seed: person.name,
      size: 256,
      backgroundColor: ['b6e3f4', 'c0aede', 'd1d4f9', 'ffd5dc', 'ffdfbf'],
    }).toDataUri();
    cache.set(person.name, uri);
  }
  return uri;
}

/**
 * Nikolai's own face, drawn to fit his persona (a warm, theatrical Russian career coach with dry humour):
 * smiling eyes, a big walrus moustache with sideburns, a broad grin and a warm red top, rather than the
 * name-seeded random look interviewers get.
 */
export const nikolaiAvatar = createAvatar(personas, {
  seed: 'Nikolai',
  size: 256,
  hair: ['shortComboverChops'],
  hairColor: ['6c4545'],
  facialHair: ['walrus'],
  facialHairProbability: 100,
  eyes: ['happy'],
  mouth: ['bigSmile'],
  nose: ['mediumRound'],
  body: ['squared'],
  skinColor: ['eeb4a4'],
  clothingColor: ['e24553'],
  backgroundColor: ['ffdfbf'],
}).toDataUri();
