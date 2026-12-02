import { describe, expect, it } from 'vitest';
import { formatAverage, sortTopics } from './progress';
import type { TopicProgress } from './types';

const topic = (name: string, averageScore: number | null, questions = 1): TopicProgress => ({
  topic: name, questions, answered: questions, skipped: 0, averageScore, bestScore: null, latestScore: null,
  lastPractised: null, history: [],
});

describe('sortTopics', () => {
  const topics = [topic('Graphs', 7, 1), topic('Arrays', 4, 3), topic('Tries', null, 2), topic('Heaps', 4, 1)];
  const names = (sorted: TopicProgress[]) => sorted.map((t) => t.topic);

  it('orders by average, ties by name, unscored last', () => {
    expect(names(sortTopics(topics, 'weakest'))).toEqual(['Arrays', 'Heaps', 'Graphs', 'Tries']);
    expect(names(sortTopics(topics, 'strongest'))).toEqual(['Graphs', 'Arrays', 'Heaps', 'Tries']);
  });

  it('orders by questions or name', () => {
    expect(names(sortTopics(topics, 'practised'))).toEqual(['Arrays', 'Tries', 'Graphs', 'Heaps']);
    expect(names(sortTopics(topics, 'name'))).toEqual(['Arrays', 'Graphs', 'Heaps', 'Tries']);
  });

  it('leaves the input alone', () => {
    sortTopics(topics, 'name');
    expect(names(topics)).toEqual(['Graphs', 'Arrays', 'Tries', 'Heaps']);
  });
});

describe('formatAverage', () => {
  it('shows one decimal or a dash', () => {
    expect(formatAverage(7)).toBe('7.0');
    expect(formatAverage(null)).toBe('—');
  });
});
