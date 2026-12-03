import { describe, expect, it } from 'vitest';
import { firstName, GREETING_TEMPLATES, greetingText, nikolaiGreeting } from './nikolai';

describe('Nikolai greetings', () => {
  it('address the user by first name and never announce his own', () => {
    for (const t of GREETING_TEMPLATES) {
      expect(t).toContain('{name}');
      expect(t).not.toMatch(/Nikolai/);
      expect(greetingText(t, 'Amit')).toContain('Amit');
    }
  });

  it('read naturally without a name', () => {
    for (const t of GREETING_TEMPLATES) {
      const text = greetingText(t, null);
      expect(text).not.toMatch(/\{name\}|,[!.?,]| [!.?,]|,,/);
    }
    expect(greetingText('Nu, {name}, how can I help?', null)).toBe('Nu, how can I help?');
    expect(greetingText('Ah, {name}! Davai.', null)).toBe('Ah! Davai.');
  });

  it('take the first word of a name and never repeat the last greeting', () => {
    expect(firstName('  Amit   Toor ')).toBe('Amit');
    expect(firstName('')).toBeNull();
    expect(firstName(undefined)).toBeNull();
    let last = '';
    for (let i = 0; i < 50; i++) {
      const g = nikolaiGreeting('Sam');
      expect(g).not.toBe(last);
      last = g;
    }
  });
});
