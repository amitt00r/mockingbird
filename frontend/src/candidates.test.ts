import { describe, expect, it } from 'vitest';
import { resolveActive } from './candidates';
import type { Candidate } from './types';

const candidate = (id: number, name: string): Candidate => ({ id, name, resumeFileName: 'cv.pdf',
  resumeContentType: 'application/pdf', resumeTextChars: 900, createdAt: '', resumeUpdatedAt: '', voiceEnrolledAt: null, interviewCount: 0 });

describe('resolveActive', () => {
  const all = [candidate(1, 'Alex'), candidate(2, 'Sam')];

  it('keeps the stored choice while that candidate exists', () => {
    expect(resolveActive(all, 2)?.name).toBe('Sam');
  });

  it('falls back to the first candidate when the stored one is gone or none is stored', () => {
    expect(resolveActive(all, 9)?.name).toBe('Alex');
    expect(resolveActive(all, null)?.name).toBe('Alex');
  });

  it('is null with no candidates', () => {
    expect(resolveActive([], 1)).toBeNull();
  });
});
