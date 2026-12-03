import { describe, expect, it } from 'vitest';
import { attemptLabel, codingEntries, designEntries, filterCatalog, NO_FILTER, solvedCounts, topicCounts } from './catalog';

const design = designEntries([
  { slug: 'url-shortener', title: 'URL Shortener', description: 'Short links.', prompt: 'Design it.', aliases: ['tinyurl'],
    topics: ['Scalability & Performance', 'Caching'], companies: ['google'], lastAttempt: null, solved: false },
  { slug: 'chat-system', title: 'Chat Messaging System', description: 'Chat.', prompt: 'Design it.', aliases: ['whatsapp'],
    topics: ['Distributed Systems'], companies: [], lastAttempt: { at: '2026-11-01T00:00:00Z', status: 'ANSWERED', score: 7 },
    solved: true },
]);
const coding = codingEntries([
  { id: 1, slug: 'two-sum', title: 'Two Sum', difficulty: 'EASY', kind: 'FUNCTION', concepts: ['Hashing', 'Arrays'],
    companies: ['amazon'], written: true, summary: 'Find two numbers.', lastAttempt: null, solved: true },
  { id: 2, slug: 'lru-cache', title: 'LRU Cache', difficulty: 'MEDIUM', kind: 'DESIGN', concepts: ['Design', 'Hashing'],
    companies: [], written: false, summary: null, lastAttempt: null, solved: false },
]);

describe('catalog', () => {
  it('searches titles, other names and topics, every word', () => {
    expect(filterCatalog(design, { ...NO_FILTER, search: 'tinyurl' }).map((e) => e.key)).toEqual(['url-shortener']);
    expect(filterCatalog(design, { ...NO_FILTER, search: 'distributed chat' }).map((e) => e.key)).toEqual(['chat-system']);
  });

  it('filters by any chosen topic, difficulty and what the candidate has done', () => {
    expect(filterCatalog(design, { ...NO_FILTER, topics: ['Caching', 'Distributed Systems'] })).toHaveLength(2);
    expect(filterCatalog(coding, { ...NO_FILTER, difficulty: 'MEDIUM' }).map((e) => e.key)).toEqual(['lru-cache']);
    expect(filterCatalog(design, { ...NO_FILTER, hideDone: true }).map((e) => e.key)).toEqual(['url-shortener']);
  });

  it('filters by attempted and counts what is solved per difficulty', () => {
    expect(filterCatalog(design, { ...NO_FILTER, status: 'ATTEMPTED' }).map((e) => e.key)).toEqual(['chat-system']);
    expect(filterCatalog(design, { ...NO_FILTER, status: 'NOT_ATTEMPTED' }).map((e) => e.key)).toEqual(['url-shortener']);
    expect(filterCatalog(coding, { ...NO_FILTER, status: 'ATTEMPTED' })).toHaveLength(0);
    expect(solvedCounts(coding)).toEqual({
      total: { solved: 1, count: 2 },
      byDifficulty: [
        { difficulty: 'EASY', solved: 1, count: 1 },
        { difficulty: 'MEDIUM', solved: 0, count: 1 },
        { difficulty: 'HARD', solved: 0, count: 0 },
      ],
    });
  });

  it('counts topics, most common first', () => {
    expect(topicCounts(coding)[0]).toEqual({ topic: 'Hashing', count: 2 });
  });

  it('describes the last attempt', () => {
    const now = Date.parse('2026-11-22T00:00:00Z');
    expect(attemptLabel({ at: '2026-11-01T00:00:00Z', status: 'ANSWERED', score: 7, testsPassed: 9, testsTotal: 10 }, now))
      .toBe('Done 3 weeks ago · 7/10 · 9/10 tests');
    expect(attemptLabel({ at: '2026-11-21T12:00:00Z', status: 'SKIPPED', score: 0 }, now)).toBe('Skipped today');
  });
});
