import { describe, expect, it } from 'vitest';
import { correctDictation, fixDictation } from './dictationFixes';

describe('complexity notation', () => {
  it.each([
    // What Whisper wrote for spoken Big O, in three accents
    ['The time complexity is Big O of N', 'The time complexity is O(n)'],
    ['Sorting makes it Big O of n log n.', 'Sorting makes it O(n log n).'],
    ['The nested loops give Big O of N²', 'The nested loops give O(n²)'],
    ['Lookups are big O of 1', 'Lookups are O(1)'],
    ['Lookups are big O of one.', 'Lookups are O(1).'],
    ['binary search is O of log n', 'binary search is O(log n)'],
    ['Space is O of N plus M', 'Space is O(n + m)'],
    ["which makes it o of n^2.", 'which makes it O(n²).'],
    ['keeps it o of 2 to the n.', 'keeps it O(2ⁿ).'],
    ['keeps it 0 of 2 to the end.', 'keeps it O(2ⁿ).'],
    ['it is O of n squared, and sorting first gives O of n log n.', 'it is O(n²), and sorting first gives O(n log n).'],
    ['O of V plus E for the graph', 'O(v + e) for the graph'],
    ['O of n times m overall', 'O(n·m) overall'],
    ['O of 2 to the power of n', 'O(2ⁿ)'],
    ['O of n factorial', 'O(n!)'],
    ['O of log of n', 'O(log n)'],
  ])('%s', (heard, typed) => expect(fixDictation(heard)).toBe(typed));

  it('leaves the rest of the sentence alone', () => {
    expect(fixDictation("it's O of n plus the sorting")).toBe("it's O(n) plus the sorting");
    expect(fixDictation('O of n, then we return')).toBe('O(n), then we return');
    expect(fixDictation('O of nothing')).toBe('O of nothing');
  });

  it('never touches ordinary speech', () => {
    for (const plain of ['Two of them failed', 'We keep 0 of 2 replicas idle', 'a lot of noise', 'One of n users',
      'the tree is balanced', 'I would deck it out', 'It often happens']) {
      expect(fixDictation(plain)).toBe(plain);
    }
  });
});

it('lists what it changed', () => {
  expect(correctDictation('run dykstra, so it is Big O of n log n').corrections).toEqual([
    { heard: 'Big O of n log n', written: 'O(n log n)' },
  ]);
  expect(correctDictation('run dykstra').text).toBe('run dykstra');
  expect(correctDictation('nothing to fix here').corrections).toEqual([]);
});
