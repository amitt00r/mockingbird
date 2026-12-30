import type { PracticeQuestion } from './practice';

/** The Big O cheat sheet's content (Problems → Coding → Cheat sheet): pure data and the growth functions. */

/** How a complexity does on large inputs: colours the cheat sheet. */
export type Tier = 'fast' | 'fair' | 'slow';
/** The legend's wording for each tier. */
export const TIER_LABEL: Record<Tier, string> = { fast: 'Fast: up to log n', fair: 'Fair: up to n log n', slow: 'Slow: n² and beyond' };

/** At most logarithmic. k and L are small next to the input (a heap's size, a word's length). */
const FAST = new Set(['O(1)', 'O(log n)', 'O(k)', 'O(L)']);
/** Linear in the input (a trie's n × L is every letter stored), or nearly. */
const FAIR = new Set(['O(n)', 'O(V)', 'O(V + E)', 'O(n + k)', 'O(d(n + k))', 'O(n × L)', 'O(n log n)', 'O(n log k)',
  'O((V + E) log V)', 'O(E log E)']);

/** Anything not known to be fast or fair is quadratic or worse. */
export const tierOf = (complexity: string): Tier => (FAST.has(complexity) ? 'fast' : FAIR.has(complexity) ? 'fair' : 'slow');

/** n! for any real n ≥ 0 (Stirling's series, shifted up so it is accurate for small n), so its curve is smooth. */
export function factorial(n: number): number {
  // Stirling's series is only accurate for larger x, so step x up to 10 and divide the extra factors out again.
  let shift = 1;
  let x = n + 1;
  while (x < 10) shift *= x++;
  return (Math.sqrt((2 * Math.PI) / x) * (x / Math.E) ** x * Math.exp(1 / (12 * x))) / shift;
}

/** One notation of the growth chart and table. */
export interface Growth {
  notation: string;
  name: string;
  /** Operations for an input of n. */
  ops: (n: number) => number;
  /** What it looks like in code. */
  looksLike: string;
  examples: string;
}

/** Slowest-growing first. */
export const GROWTHS: Growth[] = [
  { notation: 'O(1)', name: 'Constant', ops: () => 1, looksLike: 'No loop over the input',
    examples: 'Array index, hash map lookup, stack push' },
  { notation: 'O(log n)', name: 'Logarithmic', ops: (n) => Math.log2(n), looksLike: 'Halve the input each step',
    examples: 'Binary search, balanced tree lookup, heap push' },
  { notation: 'O(n)', name: 'Linear', ops: (n) => n, looksLike: 'One pass over the input',
    examples: 'Two pointers, sliding window, counting' },
  { notation: 'O(n log n)', name: 'Linearithmic', ops: (n) => n * Math.log2(n), looksLike: 'Sort, or n steps of log n work',
    examples: 'Merge sort, heap sort, sort then scan' },
  { notation: 'O(n²)', name: 'Quadratic', ops: (n) => n ** 2, looksLike: 'A loop inside a loop',
    examples: 'Comparing all pairs, bubble sort' },
  { notation: 'O(n³)', name: 'Cubic', ops: (n) => n ** 3, looksLike: 'Three nested loops',
    examples: 'Floyd-Warshall, simple matrix multiplication' },
  { notation: 'O(2ⁿ)', name: 'Exponential', ops: (n) => 2 ** n, looksLike: 'Two choices for every element',
    examples: 'All subsets, naive Fibonacci' },
  { notation: 'O(n!)', name: 'Factorial', ops: factorial, looksLike: 'Every ordering of the input',
    examples: 'All permutations, brute-force travelling salesman' },
];

/** Digits 0-9 as superscripts, by position, for writing powers of ten. */
const SUPERSCRIPT = '⁰¹²³⁴⁵⁶⁷⁸⁹';

/** "1", "33", "9,966", "10⁶", "1.3 × 10³⁰": short enough for a table cell or tooltip. */
export function formatOps(value: number): string {
  if (value < 10) return String(Math.round(value * 10) / 10);
  if (value < 100_000) return Math.round(value).toLocaleString('en-US');
  // Large values as mantissa × 10^exponent, the mantissa to one decimal.
  let exponent = Math.floor(Math.log10(value));
  let mantissa = Math.round((value / 10 ** exponent) * 10) / 10;
  // Rounding can carry over: 9.96 becomes 10.0, which is 1 × the next power.
  if (mantissa >= 10) { mantissa = 1; exponent++; }
  const power = `10${String(exponent).split('').map((d) => SUPERSCRIPT[Number(d)]).join('')}`;
  return mantissa === 1 ? power : `${mantissa} × ${power}`;
}

/** The slowest complexity that still finishes in about a second (~10⁸ simple steps). */
export const LIMITS: { size: string; complexity: string; think: string }[] = [
  { size: 'n ≤ 10', complexity: 'O(n!)', think: 'Permutations, brute force' },
  { size: 'n ≤ 20', complexity: 'O(2ⁿ)', think: 'Subsets, backtracking, bitmask' },
  { size: 'n ≤ 500', complexity: 'O(n³)', think: 'Three loops, interval DP' },
  { size: 'n ≤ 10,000', complexity: 'O(n²)', think: 'All pairs, 2D DP' },
  { size: 'n ≤ 1,000,000', complexity: 'O(n log n)', think: 'Sort, heap, divide and conquer' },
  { size: 'n ≤ 100,000,000', complexity: 'O(n)', think: 'Hash map, two pointers, sliding window' },
  { size: 'Larger still', complexity: 'O(log n)', think: 'Binary search, maths' },
];

/** A cost on average, and in the worst case when that differs. */
export interface Cost { average: string; worst?: string }
/** Short forms for the table below: one cost in every case, or an average with a different worst case. */
const same = (average: string): Cost => ({ average });
const cost = (average: string, worst: string): Cost => ({ average, worst });

/** A row of the data structure table; an access of "–" means it has no access by position. */
export interface StructureRow { name: string; access: Cost; search: Cost; insert: Cost; remove: Cost; space: string; note?: string }

/** Time per operation and space of the usual data structures. */
export const STRUCTURES: StructureRow[] = [
  { name: 'Array', access: same('O(1)'), search: same('O(n)'), insert: same('O(n)'), remove: same('O(n)'), space: 'O(n)',
    note: 'Append to a dynamic array: O(1) amortised' },
  { name: 'Stack / queue', access: same('O(n)'), search: same('O(n)'), insert: same('O(1)'), remove: same('O(1)'), space: 'O(n)',
    note: 'Insert and delete at the ends only' },
  { name: 'Linked list', access: same('O(n)'), search: same('O(n)'), insert: same('O(1)'), remove: same('O(1)'), space: 'O(n)',
    note: 'Once you hold the node (doubly linked to delete)' },
  { name: 'Hash map / set', access: same('–'), search: cost('O(1)', 'O(n)'), insert: cost('O(1)', 'O(n)'),
    remove: cost('O(1)', 'O(n)'), space: 'O(n)', note: 'Worst case: every key collides' },
  { name: 'Binary search tree', access: cost('O(log n)', 'O(n)'), search: cost('O(log n)', 'O(n)'),
    insert: cost('O(log n)', 'O(n)'), remove: cost('O(log n)', 'O(n)'), space: 'O(n)', note: 'Worst case: sorted input, no balancing' },
  { name: 'Balanced tree', access: same('O(log n)'), search: same('O(log n)'), insert: same('O(log n)'),
    remove: same('O(log n)'), space: 'O(n)', note: 'Red-black, AVL; Java TreeMap' },
  { name: 'Binary heap', access: same('–'), search: same('O(n)'), insert: same('O(log n)'), remove: same('O(log n)'),
    space: 'O(n)', note: 'Peek O(1), delete is of the top, build O(n)' },
  { name: 'Trie', access: same('–'), search: same('O(L)'), insert: same('O(L)'), remove: same('O(L)'), space: 'O(n × L)',
    note: 'L = word length, n = words' },
];

/** A row of the sorting table; `space` is the extra memory, not counting the input. */
export interface SortRow { name: string; best: string; average: string; worst: string; space: string; stable: boolean }

/** The efficient comparison sorts first, then the simple quadratic ones, then the ones that don't compare. */
export const SORTS: SortRow[] = [
  { name: 'Quicksort', best: 'O(n log n)', average: 'O(n log n)', worst: 'O(n²)', space: 'O(log n)', stable: false },
  { name: 'Merge sort', best: 'O(n log n)', average: 'O(n log n)', worst: 'O(n log n)', space: 'O(n)', stable: true },
  { name: 'Timsort', best: 'O(n)', average: 'O(n log n)', worst: 'O(n log n)', space: 'O(n)', stable: true },
  { name: 'Heapsort', best: 'O(n log n)', average: 'O(n log n)', worst: 'O(n log n)', space: 'O(1)', stable: false },
  { name: 'Insertion sort', best: 'O(n)', average: 'O(n²)', worst: 'O(n²)', space: 'O(1)', stable: true },
  { name: 'Selection sort', best: 'O(n²)', average: 'O(n²)', worst: 'O(n²)', space: 'O(1)', stable: false },
  { name: 'Bubble sort', best: 'O(n)', average: 'O(n²)', worst: 'O(n²)', space: 'O(1)', stable: true },
  { name: 'Counting sort', best: 'O(n + k)', average: 'O(n + k)', worst: 'O(n + k)', space: 'O(n + k)', stable: true },
  { name: 'Radix sort', best: 'O(d(n + k))', average: 'O(d(n + k))', worst: 'O(d(n + k))', space: 'O(n + k)', stable: true },
];

/** Common interview techniques with their costs and the one thing to remember about each. */
export const ALGORITHMS: { name: string; time: string; space: string; note: string }[] = [
  { name: 'Binary search', time: 'O(log n)', space: 'O(1)', note: 'Sorted input; recursive uses O(log n) stack' },
  { name: 'Two pointers', time: 'O(n)', space: 'O(1)', note: 'Each pointer only moves one way' },
  { name: 'Sliding window', time: 'O(n)', space: 'O(k)', note: 'k = distinct items in the window' },
  { name: 'Top k with a heap', time: 'O(n log k)', space: 'O(k)', note: 'Heap never holds more than k' },
  { name: 'BFS / DFS', time: 'O(V + E)', space: 'O(V)', note: 'Adjacency list; on a grid, O(rows × cols)' },
  { name: 'Topological sort', time: 'O(V + E)', space: 'O(V)', note: 'Same work as one BFS or DFS' },
  { name: 'Dijkstra', time: 'O((V + E) log V)', space: 'O(V)', note: 'Binary heap, no negative edges' },
  { name: 'Kruskal', time: 'O(E log E)', space: 'O(V)', note: 'Sorting the edges dominates' },
  { name: 'Bellman-Ford', time: 'O(V × E)', space: 'O(V)', note: 'Handles negative edges' },
  { name: 'Floyd-Warshall', time: 'O(V³)', space: 'O(V²)', note: 'All pairs of shortest paths' },
  { name: '2D dynamic programming', time: 'O(m × n)', space: 'O(m × n)', note: 'Often one row is enough: O(n) space' },
  { name: 'Subsets', time: 'O(n × 2ⁿ)', space: 'O(n)', note: 'Stack only; the output is O(n × 2ⁿ)' },
  { name: 'Permutations', time: 'O(n × n!)', space: 'O(n)', note: 'Stack only; the output is O(n × n!)' },
];

/** How to work a complexity out from code. */
export const RULES: { rule: string; detail: string }[] = [
  { rule: 'Drop constants', detail: 'O(2n) is O(n).' },
  { rule: 'Keep the biggest term', detail: 'O(n² + n) is O(n²).' },
  { rule: 'One after another: add', detail: 'Two separate loops over a and b: O(a + b).' },
  { rule: 'Nested: multiply', detail: 'A loop over b inside a loop over a: O(a × b).' },
  { rule: 'Halving: log n', detail: 'Doubling a counter counts too.' },
  { rule: 'Recursion: work per level × levels', detail: 'Or branches ^ depth when every call branches.' },
  { rule: 'Space: extra memory at the peak', detail: 'Count the recursion stack, and say whether you count the output.' },
];

/** Recurrences worth recognising: the shape of a recursion and what it adds up to. */
export const RECURRENCES: { recurrence: string; result: string; example: string }[] = [
  { recurrence: 'T(n/2) + O(1)', result: 'O(log n)', example: 'Binary search' },
  { recurrence: 'T(n/2) + O(n)', result: 'O(n)', example: 'Quickselect, on average' },
  { recurrence: 'T(n − 1) + O(1)', result: 'O(n)', example: 'Walking a list recursively' },
  { recurrence: '2T(n/2) + O(1)', result: 'O(n)', example: 'Visiting a balanced tree' },
  { recurrence: '2T(n/2) + O(n)', result: 'O(n log n)', example: 'Merge sort' },
  { recurrence: 'T(n − 1) + O(n)', result: 'O(n²)', example: 'Quicksort, worst case' },
  { recurrence: '2T(n − 1) + O(1)', result: 'O(2ⁿ)', example: 'All subsets' },
];

/** The ten practice questions, easier ones first; each teaches one idea or a common trap. */
export const BIG_O_PRACTICE: PracticeQuestion[] = [
  {
    id: 'pairs', title: 'All pairs',
    question: 'What are the time and space complexity?',
    code: `def has_pair(nums, target):
    for i in range(len(nums)):
        for j in range(i + 1, len(nums)):
            if nums[i] + nums[j] == target:
                return True
    return False`,
    solution: {
      answer: 'Time O(n²), space O(1)',
      steps: ['The inner loop runs n−1, then n−2, … then 0 times.', 'That adds up to n(n−1)/2, which is n²/2 − n/2.',
        'Drop the constant and the smaller term: O(n²).', 'Only two counters are stored: O(1).'],
      takeaway: 'Starting the inner loop at i + 1 halves the work, but it is still quadratic.',
    },
  },
  {
    id: 'hash-map', title: 'Pairs with a hash set',
    question: 'The same problem with a set. What are the time and space complexity now?',
    code: `def has_pair(nums, target):
    seen = set()
    for x in nums:
        if target - x in seen:
            return True
        seen.add(x)
    return False`,
    solution: {
      answer: 'Time O(n) on average, space O(n)',
      steps: ['One pass over n numbers.', 'Each set lookup and insert is O(1) on average, so n × O(1) = O(n).',
        'The set can end up holding all n numbers: O(n) space.'],
      takeaway: 'The classic trade: spend O(n) memory to save a factor of n in time.',
    },
  },
  {
    id: 'doubling', title: 'Doubling outer loop',
    question: 'The outer counter doubles each time. What is the time complexity?',
    code: `def work(n):
    i = 1
    count = 0
    while i < n:
        for j in range(i):
            count += 1
        i *= 2
    return count`,
    solution: {
      answer: 'Time O(n), space O(1)',
      steps: ['The inner loop runs 1, 2, 4, 8, … times, up to just under n.',
        'A doubling series adds up to less than twice its last term, so under 2n.', 'Drop the constant: O(n).'],
      takeaway: 'It looks like O(n log n), but that needs the inner loop to do n work every time. Add up the series.',
    },
  },
  {
    id: 'fibonacci', title: 'Naive Fibonacci',
    question: 'What are the time and space complexity? What do they become if you cache results?',
    code: `def fib(n):
    if n < 2:
        return n
    return fib(n - 1) + fib(n - 2)`,
    solution: {
      answer: 'Time O(2ⁿ), space O(n). With a cache: time O(n), space O(n)',
      steps: ['Each call makes two more, to a depth of n: at most 2ⁿ calls.',
        'Space is the deepest stack, not the number of calls: O(n).',
        'With a cache each value from 0 to n is worked out once: O(n) time.'],
      takeaway: 'O(2ⁿ) is the usual answer; the exact growth is about 1.6ⁿ. Recursion space is depth, not total calls.',
    },
  },
  {
    id: 'merge-sort', title: 'Merge sort',
    question: 'Assume merge() takes linear time and space. What are the time and space complexity?',
    code: `def sort(a):
    if len(a) <= 1:
        return a
    mid = len(a) // 2
    return merge(sort(a[:mid]), sort(a[mid:]))`,
    solution: {
      answer: 'Time O(n log n), space O(n)',
      steps: ['Halving n until it reaches 1 gives log n levels.', 'Every level copies and merges n items in total: O(n).',
        'n work × log n levels = O(n log n).', 'The copies alive at any moment add up to about 2n: O(n) space.'],
      takeaway: 'T(n) = 2T(n/2) + O(n) is always O(n log n).',
    },
  },
  {
    id: 'top-k', title: 'Top k with a heap',
    question: 'nums has n numbers. What are the time and space complexity, in n and k?',
    code: `import heapq

def top_k(nums, k):
    heap = []
    for x in nums:
        heapq.heappush(heap, x)
        if len(heap) > k:
            heapq.heappop(heap)
    return heap`,
    solution: {
      answer: 'Time O(n log k), space O(k)',
      steps: ['The heap never holds more than k + 1 numbers, so a push or pop is O(log k).', 'That happens n times: O(n log k).',
        'Only the heap is stored: O(k).'],
      takeaway: 'A heap operation costs the log of the heap’s size, not of the input. Better than sorting when k is small.',
    },
  },
  {
    id: 'window', title: 'Sliding window',
    question: 'There is a while loop inside a for loop. What are the time and space complexity?',
    code: `def longest_unique(s):
    seen = set()
    left = best = 0
    for right, c in enumerate(s):
        while c in seen:
            seen.remove(s[left])
            left += 1
        seen.add(c)
        best = max(best, right - left + 1)
    return best`,
    solution: {
      answer: 'Time O(n), space O(k) where k is the number of distinct characters',
      steps: ['right moves n times.', 'left only moves forward, so the while loop runs at most n times in the whole call, not per step.',
        'At most 2n moves: O(n).', 'The set holds distinct characters only, at most min(n, alphabet size).'],
      takeaway: 'A nested loop isn’t always n². Count how often the inner line runs in total.',
    },
  },
  {
    id: 'grid', title: 'Counting islands',
    question: 'The grid has m rows and n columns. What are the time and space complexity?',
    code: `def islands(grid):
    m, n = len(grid), len(grid[0])

    def sink(r, c):
        if 0 <= r < m and 0 <= c < n and grid[r][c] == 1:
            grid[r][c] = 0
            for dr, dc in ((0, 1), (1, 0), (0, -1), (-1, 0)):
                sink(r + dr, c + dc)

    count = 0
    for r in range(m):
        for c in range(n):
            if grid[r][c] == 1:
                count += 1
                sink(r, c)
    return count`,
    solution: {
      answer: 'Time O(m × n), space O(m × n)',
      steps: ['Each land cell is sunk once, and checks 4 neighbours: O(1) per cell.', 'The two outer loops visit each cell once more.',
        'In total a constant amount of work per cell: O(m × n).',
        'If everything is land, the recursion can go through every cell before returning: O(m × n) stack.'],
      takeaway: 'A grid is a graph with V = m × n and E ≈ 4V, so O(V + E) is O(m × n).',
    },
  },
  {
    id: 'subsets', title: 'All subsets',
    question: 'What is the time complexity? What is the space, with and without the output?',
    code: `def subsets(nums):
    result, path = [], []

    def visit(i):
        if i == len(nums):
            result.append(path[:])
            return
        visit(i + 1)
        path.append(nums[i])
        visit(i + 1)
        path.pop()

    visit(0)
    return result`,
    solution: {
      answer: 'Time O(n × 2ⁿ), space O(n) without the output, O(n × 2ⁿ) with it',
      steps: ['Each number is in or out: 2ⁿ subsets.', 'Copying a subset takes up to n steps: O(n × 2ⁿ).',
        'The stack and the current path are at most n deep: O(n).'],
      takeaway: 'Don’t forget the cost of copying each result.',
    },
  },
  {
    id: 'constraints', title: 'Reading the constraints',
    question: 'An array has up to 200,000 numbers and the time limit is 1 second. Which complexities are fast enough: O(n²), O(n log n), O(n)?',
    solution: {
      answer: 'O(n log n) and O(n) are fine; O(n²) is far too slow',
      steps: ['Assume about 10⁸ simple steps per second.', 'O(n²): (2 × 10⁵)² = 4 × 10¹⁰ steps, about 400 seconds.',
        'O(n log n): log₂ 200,000 ≈ 18, so 3.6 × 10⁶ steps, well under a second.', 'O(n): 2 × 10⁵ steps, instant.'],
      takeaway: 'Input around 10⁵ is a hint to sort, use a heap, or do one pass with a hash map.',
    },
  },
];
