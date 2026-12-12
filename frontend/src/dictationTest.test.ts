import { describe, expect, it } from 'vitest';
import {
  alignWords, DONE_QUIET_MS, GIVE_UP_QUIET_MS, normaliseWords, numberWords, scoreStep, spokenStepDone, summarise,
  TEST_STEPS,
} from './dictationTest';

const spoken = TEST_STEPS.find((s) => s.title === 'Numbers')!;
const silent = TEST_STEPS.find((s) => s.silentSeconds)!;

it('has fourteen steps: two silent, the rest coding and system design talk and a request to Nikolai', () => {
  expect(TEST_STEPS).toHaveLength(14);
  expect(TEST_STEPS.filter((s) => s.silentSeconds)).toHaveLength(2);
  TEST_STEPS.forEach((s) => expect(!!s.text !== !!s.silentSeconds).toBe(true));
  expect(TEST_STEPS.filter((s) => s.talk === 'CODING').length).toBeGreaterThanOrEqual(5);
  expect(TEST_STEPS.filter((s) => s.talk === 'SYSTEM_DESIGN').length).toBeGreaterThanOrEqual(5);
});

describe('normaliseWords', () => {
  it('spells numbers out however they are written', () => {
    expect(numberWords(50_000)).toBe('fifty thousand');
    expect(normaliseWords('50,000 requests')).toEqual(normaliseWords('fifty thousand requests'));
    expect(normaliseWords('base 62')).toEqual(normaliseWords('base sixty-two'));
    expect(normaliseWords('2.5% of it')).toEqual(['two', 'point', 'five', 'percent', 'of', 'it']);
    expect(normaliseWords('O(n²) and O(n log n)')).toEqual(normaliseWords('O of n squared and O of n log n'));
    expect(normaliseWords('O(n^2)')).toEqual(normaliseWords('O of n squared'));
  });

  it('ignores case and punctuation but keeps apostrophes inside words', () => {
    expect(normaliseWords('First, I’d shard it — done!')).toEqual(['first', "i'd", 'shard', 'it', 'done']);
  });
});

it('alignWords counts substitutions, insertions and deletions, and whether the end was reached', () => {
  const a = alignWords(['the', 'cache', 'misses'], ['a', 'cache', 'really', 'misses']);
  expect(a.errors).toBe(2);
  expect(a.heard.map((w) => w.kind)).toEqual(['wrong', 'ok', 'extra', 'ok']);
  expect(a.reachedEnd).toBe(true);
  const partway = alignWords(['set', 'left', 'to', 'zero'], ['set', 'left']);
  expect(partway.missing).toEqual(['to', 'zero']);
  expect(partway.reachedEnd).toBe(false);
});

it('scoreStep scores spoken steps by word accuracy and silent ones by words made up', () => {
  const said = 'We expect fifty thousand requests per second and keep three replicas in each of two regions.';
  expect(scoreStep(spoken, said)).toMatchObject({ accuracy: 1, passed: true });
  expect(scoreStep(spoken, 'We expect fifty').passed).toBe(false);
  expect(scoreStep(silent, '')).toMatchObject({ accuracy: null, errors: 0, passed: true });
  expect(scoreStep(silent, 'Thank you.')).toMatchObject({ errors: 2, passed: false });
});

it('a spoken step is done once its last word is heard and it goes quiet, or after a long quiet', () => {
  const said = 'We expect fifty thousand requests per second and keep three replicas in each of two regions';
  expect(spokenStepDone(spoken, said, DONE_QUIET_MS - 1)).toBe(false);
  expect(spokenStepDone(spoken, said, DONE_QUIET_MS)).toBe(true);
  expect(spokenStepDone(spoken, 'We expect fifty thousand', DONE_QUIET_MS)).toBe(false);
  expect(spokenStepDone(spoken, 'We expect fifty thousand', GIVE_UP_QUIET_MS)).toBe(true);
  expect(spokenStepDone(spoken, '', GIVE_UP_QUIET_MS)).toBe(false);
  expect(spokenStepDone(silent, 'anything', GIVE_UP_QUIET_MS)).toBe(false);
});

it('summarise adds up the steps done so far', () => {
  const transcripts = TEST_STEPS.map(() => undefined as string | undefined);
  expect(summarise(transcripts).accuracy).toBeNull();
  const [first, second] = TEST_STEPS.flatMap((s, i) => (s.text ? [i] : []));
  const silence = TEST_STEPS.findIndex((s) => s.silentSeconds);
  transcripts[first] = TEST_STEPS[first].text;
  transcripts[second] = 'nothing like it';
  transcripts[silence] = 'you';
  expect(summarise(transcripts)).toMatchObject({ done: 3, passed: 1, madeUpWords: 1 });
});
