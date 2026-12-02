import { afterEach, describe, expect, it } from 'vitest';
import { avatarFor } from './avatar';
import { type Face, faceFor, faceMatch, setFaces } from './faces';
import { VOICES } from './voices';

const face = (file: string, origin: Face['origin'], ethnicity: Face['ethnicity'], gender: Face['gender']): Face =>
  ({ file, origin, ethnicity, gender });

const CATALOG: Face[] = [
  face('american-female-01.jpg', 'american', 'white', 'female'),
  face('american-female-02.jpg', 'american', 'black', 'female'),
  face('american-male-01.jpg', 'american', 'latino', 'male'),
  face('british-male-01.jpg', 'british', 'white', 'male'),
  face('british-male-02.jpg', 'british', 'white', 'male'),
  face('indian-female-01.jpg', 'indian', 'indian', 'female'),
  face('indian-male-01.jpg', 'indian', 'indian', 'male'),
  face('japanese-female-01.jpg', 'japanese', 'asian', 'female'),
];

describe('faces', () => {
  afterEach(() => setFaces([]));

  it('maps every voice accent to a group of faces', () => {
    const accents = [...new Set(VOICES.map((v) => v.accent))];
    expect(accents.filter((a) => !faceMatch(a))).toEqual([]);
    expect(faceMatch('Spanish-accented English (Spain)')).toEqual({ ethnicity: 'white' });
    expect(faceMatch('Latin American Spanish-accented English')).toEqual({ ethnicity: 'latino' });
  });

  it('picks a face of the voice gender and origin', () => {
    setFaces(CATALOG);
    expect(faceFor({ id: 1, name: 'Arjun Mehta', voice: 'en-IN-Arjun:DragonHDLatestNeural' })).toBe('/faces/indian-male-01.jpg');
    expect(faceFor({ id: 1, name: 'Mei Tanaka', voice: 'ja-JP-Nanami:DragonHDLatestNeural' })).toBe('/faces/japanese-female-01.jpg');
    expect(faceFor({ id: 4, name: 'Kevin O\'Brien', voice: 'en-IE-ConnorNeural' })).toMatch(/british-male/);
  });

  it('matches other accents by ethnicity', () => {
    setFaces(CATALOG);
    expect(faceFor({ id: 3, name: 'Carlos Rivera', voice: 'es-MX-Alejo:MAI-Voice-2.1' })).toBe('/faces/american-male-01.jpg');
    expect(faceFor({ id: 3, name: 'Aisha Bello', voice: 'en-NG-EzinneNeural' })).toBe('/faces/american-female-02.jpg');
    expect(faceFor({ id: 3, name: 'Emily Chen', voice: 'zh-CN-Mei:MAI-Voice-2.1' })).toBe('/faces/japanese-female-01.jpg');
  });

  it('gives consecutive ids different faces and keeps a person on one', () => {
    setFaces(CATALOG);
    const ryan = (id: number) => faceFor({ id, name: 'Oliver Grant', voice: 'en-GB-RyanNeural' });
    expect(ryan(10)).not.toBe(ryan(11));
    expect(ryan(10)).toBe(ryan(10));
  });

  it('uses the default voice for people without one, and their name when they have no id', () => {
    setFaces(CATALOG);
    expect(faceFor({ id: 2, name: 'Rachel Simmons', voice: null })).toMatch(/american-female/);
    expect(faceFor({ name: 'Rachel Simmons' })).toBe(faceFor({ name: 'Rachel Simmons' }));
  });

  it('picks among the faces nearest the age the experience suggests', () => {
    const aged = (file: string, age: number) => ({ ...face(file, 'british', 'white', 'male'), age });
    setFaces([aged('a.jpg', 28), aged('b.jpg', 32), aged('c.jpg', 36), aged('d.jpg', 45), aged('e.jpg', 50), aged('f.jpg', 55)]);
    const senior = [10, 11, 12, 13].map((id) => faceFor({ id, name: 'Oliver Grant', voice: 'en-GB-RyanNeural', yearsOfExperience: 28 }));
    expect(new Set(senior)).toEqual(new Set(['/faces/d.jpg', '/faces/e.jpg', '/faces/f.jpg']));
    const junior = [10, 11, 12].map((id) => faceFor({ id, name: 'Oliver Grant', voice: 'en-GB-RyanNeural', yearsOfExperience: 5 }));
    expect(new Set(junior)).toEqual(new Set(['/faces/a.jpg', '/faces/b.jpg', '/faces/c.jpg']));
    expect(faceFor({ id: 4, name: 'Oliver Grant', voice: 'en-GB-RyanNeural' })).toBe('/faces/e.jpg');
  });

  it('falls back to the uploaded photo first and the illustrated avatar without a catalog', () => {
    expect(faceFor({ id: 1, name: 'Arjun Mehta' })).toBeNull();
    expect(avatarFor({ id: 1, name: 'Arjun Mehta' })).toMatch(/^data:image\/svg/);
    setFaces(CATALOG);
    expect(avatarFor({ id: 1, name: 'Arjun Mehta', photoUrl: '/api/interviewers/1/photo' })).toBe('/api/interviewers/1/photo');
    expect(avatarFor({ id: 1, name: 'Arjun Mehta', voice: 'en-IN-KunalNeural' })).toBe('/faces/indian-male-01.jpg');
  });
});
