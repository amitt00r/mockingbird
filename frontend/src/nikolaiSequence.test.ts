import { describe, expect, it } from 'vitest';
import { NEW_DIAGRAM_GAP } from './nikolaiDiagram';
import { planSequence, wrapText, type SeqShape } from './nikolaiSequence';
import type { NikolaiSequenceDiagram, NikolaiSequenceEvent } from './types';

const msg = (from: string, to: string, label: string, style: 'call' | 'async' | 'reply' | null = 'call'): NikolaiSequenceEvent =>
  ({ message: { from, to, label, style } });
const diagram = (steps: NikolaiSequenceEvent[][], numbered = false): NikolaiSequenceDiagram => ({
  type: 'sequence', title: 'Login', numbered,
  participants: [{ id: 'u', label: 'User', kind: 'actor' }, { id: 'api', label: 'Auth service', kind: null },
    { id: 'db', label: 'Users DB', kind: 'database' }],
  steps: steps.map((events) => ({ say: 'Look.', events })),
});
const of = <T extends SeqShape['type']>(shapes: SeqShape[], type: T) =>
  shapes.filter((s): s is Extract<SeqShape, { type: T }> => s.type === type);
const allShapes = (plan: ReturnType<typeof planSequence>) => plan.steps.flatMap((s) => s.beats.flat());

describe('sequence diagram layout', () => {
  it('puts heads in a row with lifelines down to their copies at the bottom', () => {
    const plan = planSequence(diagram([[msg('u', 'api', 'POST /login'), msg('api', 'u', '200', 'reply')]]), null);
    const heads = of(plan.frame, 'head');
    const lifelines = of(plan.frame, 'lifeline');
    expect(heads).toHaveLength(6);
    expect(heads.map((h) => h.kind)).toEqual(['actor', 'service', 'database', 'actor', 'service', 'database']);
    expect(lifelines.map((l) => l.x)).toEqual(lifelines.map((l) => l.x).sort((a, b) => a - b));
    // the top heads sit on the lifelines' start, the bottom ones hang from their end
    for (let i = 0; i < 3; i++) {
      expect(heads[i].box.maxY).toBe(lifelines[i].y1);
      expect(heads[i + 3].box.minY).toBe(lifelines[i].y2);
    }
    expect(plan.title?.text).toBe('Login');
  });

  it('runs messages down the page, starting and ending activation bars on calls and replies', () => {
    const plan = planSequence(diagram([
      [msg('u', 'api', 'POST /login'), msg('api', 'db', 'find user'), msg('db', 'api', 'row', 'reply')],
      [msg('api', 'u', '200 + token', 'reply')],
    ]), null);
    const messages = of(allShapes(plan), 'message');
    const ys = messages.map((m) => m.points[0][1]);
    expect(ys).toEqual([...ys].sort((a, b) => a - b));
    expect(new Set(ys).size).toBe(4);
    const bars = of(allShapes(plan), 'activation');
    expect(bars).toHaveLength(2);
    // the API's bar runs from the login call to its reply; the DB's from the query to its row
    expect(bars[0].box.minY).toBe(ys[0]);
    expect(bars[0].box.maxY).toBe(ys[3]);
    expect(bars[1].box.minY).toBe(ys[1]);
    expect(bars[1].box.maxY).toBe(ys[2]);
    // arrows end on the bar's edge, not the lifeline
    const [login] = messages;
    expect(login.points[1][0]).toBe(bars[0].box.minX);
    expect(messages[3].style).toBe('reply');
    expect(plan.steps.map((s) => s.beats.length)).toEqual([3, 1]);
  });

  it('numbers messages and widens columns for long labels', () => {
    const short = planSequence(diagram([[msg('u', 'api', 'go')]]), null);
    const long = planSequence(diagram([[msg('u', 'api', 'POST /v1/sessions with a very long body')]], true), null);
    const gap = (p: typeof short) => { const [a, b] = of(p.frame, 'lifeline'); return b.x - a.x; };
    expect(gap(long)).toBeGreaterThan(gap(short));
    expect(of(allShapes(long), 'message')[0].text).toBe('1. POST /v1/sessions with a very long body');
  });

  it('draws a call to itself as a loop with a nested bar', () => {
    const plan = planSequence(diagram([[msg('u', 'api', 'login'), msg('api', 'api', 'sign JWT')]]), null);
    const self = of(allShapes(plan), 'message')[1];
    expect(self.self).toBe(true);
    expect(self.points).toHaveLength(4);
    expect(self.points[1][0]).toBeGreaterThan(self.points[0][0]);
    expect(of(allShapes(plan), 'activation')).toHaveLength(2);
  });

  it('frames fragments round what they contain, with sections, nested inside each other', () => {
    const plan = planSequence(diagram([[
      msg('u', 'api', 'login'),
      { begin: { kind: 'alt', label: 'password ok' } },
      { begin: { kind: 'loop', label: 'each role' } },
      msg('api', 'db', 'load role'),
      { end: true },
      msg('api', 'u', '200', 'reply'),
      { else: 'wrong password' },
      msg('api', 'u', '401', 'reply'),
      { end: true },
      { note: { text: 'Tokens last fifteen minutes and are refreshed silently', over: ['u', 'api'] } },
    ]]), null);
    const [alt, loop] = of(allShapes(plan), 'fragment');
    expect(alt.kind).toBe('alt');
    expect(alt.sections).toHaveLength(1);
    expect(alt.box.minX).toBeLessThan(loop.box.minX);
    expect(alt.box.maxX).toBeGreaterThan(loop.box.maxX);
    expect(alt.box.minY).toBeLessThan(loop.box.minY);
    expect(alt.box.maxY).toBeGreaterThan(loop.box.maxY);
    expect(alt.sections[0].y).toBeGreaterThan(loop.box.maxY);
    const note = of(allShapes(plan), 'note')[0];
    expect(note.box.minY).toBeGreaterThan(alt.box.maxY);
    expect(note.lines.length).toBeGreaterThan(1);
  });

  it('goes to the right of what is on the board', () => {
    const plan = planSequence(diagram([[msg('u', 'api', 'hi')]]), { minX: 0, minY: 0, maxX: 500, maxY: 300 });
    expect(Math.min(...of(plan.frame, 'head').map((h) => h.box.minX))).toBe(500 + NEW_DIAGRAM_GAP);
  });

  it('wraps text by words', () => {
    expect(wrapText('one two three four', 9)).toEqual(['one two', 'three', 'four']);
  });
});
