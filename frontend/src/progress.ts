import type { TopicProgress } from './types';

export type TopicSort = 'weakest' | 'strongest' | 'practised' | 'name';

export const TOPIC_SORTS: { value: TopicSort; label: string }[] = [
  { value: 'weakest', label: 'Weakest first' },
  { value: 'strongest', label: 'Strongest first' },
  { value: 'practised', label: 'Most practised' },
  { value: 'name', label: 'A–Z' },
];

const byName = (a: TopicProgress, b: TopicProgress) => a.topic.localeCompare(b.topic);

/** Topics in the chosen order; ties (and topics without a score, which go last) fall back to the name. */
export function sortTopics(topics: TopicProgress[], sort: TopicSort): TopicProgress[] {
  const score = (t: TopicProgress) => t.averageScore;
  return [...topics].sort((a, b) => {
    if (sort === 'name') return byName(a, b);
    if (sort === 'practised') return b.questions - a.questions || byName(a, b);
    const sa = score(a);
    const sb = score(b);
    if (sa === null || sb === null) return sa === sb ? byName(a, b) : sa === null ? 1 : -1;
    return (sort === 'weakest' ? sa - sb : sb - sa) || byName(a, b);
  });
}

/** "7.5" for a 0-10 average, "—" when there is none. */
export const formatAverage = (score: number | null) => score === null ? '—' : score.toFixed(1);
