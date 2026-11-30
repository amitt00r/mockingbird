import type { CodingCatalogItem, DesignProblemSummary, Difficulty, LastAttempt } from './types';

/** One problem in the catalog browser, from either catalog. */
export interface CatalogEntry {
  /** The slug: what the start request sends. */
  key: string;
  title: string;
  description: string | null;
  /** Topics (design) or concepts (coding), the main one first. */
  topics: string[];
  difficulty: Difficulty | null;
  companies: string[];
  /** Lower-case text search matches: title, other names and topics. */
  search: string;
  lastAttempt: LastAttempt | null;
  /** Coding: the catalog id and whether its statement exists yet. */
  problemId?: number;
  written?: boolean;
}

export function designEntries(problems: DesignProblemSummary[]): CatalogEntry[] {
  return problems.map((p) => ({
    key: p.slug, title: p.title, description: p.description, topics: p.topics, difficulty: null,
    companies: p.companies, lastAttempt: p.lastAttempt,
    search: [p.title, ...p.aliases, ...p.topics].join(' ').toLowerCase(),
  }));
}

export function codingEntries(problems: CodingCatalogItem[]): CatalogEntry[] {
  return problems.map((p) => ({
    key: p.slug, title: p.title, description: p.summary, topics: p.concepts, difficulty: p.difficulty,
    companies: p.companies, lastAttempt: p.lastAttempt, problemId: p.id, written: p.written,
    search: [p.title, p.slug, ...p.concepts, p.summary ?? ''].join(' ').toLowerCase(),
  }));
}

export interface CatalogFilter {
  search: string;
  /** Any of these topics (empty: all). */
  topics: string[];
  difficulty: Difficulty | null;
  /** Hide problems the candidate has already reached. */
  hideDone: boolean;
}

export const NO_FILTER: CatalogFilter = { search: '', topics: [], difficulty: null, hideDone: false };

export function filterCatalog(entries: CatalogEntry[], f: CatalogFilter): CatalogEntry[] {
  const words = f.search.trim().toLowerCase().split(/\s+/).filter(Boolean);
  return entries.filter((e) => (f.topics.length === 0 || e.topics.some((t) => f.topics.includes(t)))
    && (!f.difficulty || e.difficulty === f.difficulty)
    && (!f.hideDone || !e.lastAttempt)
    && words.every((w) => e.search.includes(w)));
}

/** Every topic with how many problems have it, most common first (ties by name). */
export function topicCounts(entries: CatalogEntry[]): { topic: string; count: number }[] {
  const counts = new Map<string, number>();
  entries.forEach((e) => e.topics.forEach((t) => counts.set(t, (counts.get(t) ?? 0) + 1)));
  return [...counts.entries()].map(([topic, count]) => ({ topic, count }))
    .sort((a, b) => b.count - a.count || a.topic.localeCompare(b.topic));
}

/** "Done 3 weeks ago · 7/10", "Skipped yesterday", for a problem the candidate has reached. */
export function attemptLabel(a: LastAttempt, now = Date.now()): string {
  const days = Math.max(0, Math.floor((now - Date.parse(a.at)) / 86_400_000));
  const when = days === 0 ? 'today' : days === 1 ? 'yesterday' : days < 14 ? `${days} days ago`
    : days < 60 ? `${Math.round(days / 7)} weeks ago` : `${Math.round(days / 30)} months ago`;
  if (a.status === 'SKIPPED') return `Skipped ${when}`;
  const score = a.score !== null ? ` · ${a.score}/10` : '';
  const tests = a.testsTotal ? ` · ${a.testsPassed ?? 0}/${a.testsTotal} tests` : '';
  return `Done ${when}${score}${tests}`;
}
