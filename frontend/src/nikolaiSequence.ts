import { captionLines, NEW_DIAGRAM_GAP, TITLE_SPACE, type Bounds, type Point } from './nikolaiDiagram';
import type { FragmentKind, MessageStyle, NikolaiSequenceDiagram, ParticipantKind } from './types';

/**
 * Lays out Nikolai's sequence diagram (`draw_sequence_diagram`) as a UML sequence diagram, without touching the
 * editor: participants' heads in a row (repeated at the bottom), dashed lifelines, messages as horizontal arrows down
 * the page in time order (a call to itself as a loop), activation bars worked out from calls and replies (a call
 * starts one on the receiver, a reply ends the sender's latest; nested ones step right), notes, and combined fragments
 * (loop, alt/else...) framed round what they contain, with their kind in a tab. Columns widen so every message's label
 * fits. `nikolaiRender.sequenceElements` draws the shapes and `nikolaiBoard.ts` plays them: the frame first, then each
 * step's events one beat at a time while he says it.
 */

export type SeqShape =
  | { type: 'head'; kind: ParticipantKind; id: string; lines: string[]; box: Bounds }
  | { type: 'lifeline'; x: number; y1: number; y2: number }
  | { type: 'activation'; box: Bounds }
  | { type: 'message'; style: MessageStyle; points: Point[]; text: string; textAt: { x: number; y: number }; self: boolean }
  | { type: 'note'; lines: string[]; box: Bounds }
  | { type: 'fragment'; kind: FragmentKind; label: string; box: Bounds; sections: { y: number; label: string }[] };

export interface SequencePlan {
  title: { text: string; x: number; y: number } | null;
  /** Heads, lifelines and the heads repeated at the bottom: drawn before the first step. */
  frame: SeqShape[];
  /** Each step's events, one beat per event (a message with the activation it starts, a note, a fragment). */
  steps: { say: string; beats: SeqShape[][] }[];
}

/** 14 px and 16 px Nunito, a character's average width. */
const SMALL_CHAR = 7.6;
const CHAR = 8.6;
const LINE = 20;
export const HEAD_MIN_W = 120;
const HEAD_MAX_W = 220;
/** A stick figure's height, head to feet, and the gap before its name. */
export const ACTOR_H = 56;
const MIN_GAP = 170;
/** Activation bars: width, and how far a nested one steps right. */
export const ACT_W = 12;
const ACT_STEP = 7;
const MIN_ACT_H = 22;
/** Room above a message's line for its label, and below it before the next event. */
const LABEL_SPACE = 24;
const AFTER_MESSAGE = 20;
/** A call to itself: how far right the loop goes and how tall it is. */
export const SELF_W = 36;
const SELF_H = 26;
const NOTE_LINE = 18;
const NOTE_MAX_W = 300;
/** A fragment: its frame's margin round what it contains, and the room for its tab. */
const FRAME_PAD = 28;
const FRAME_HEADER = 32;
const SECTION_HEADER = 28;
/** Space between the heads and the first event, and after the last before the bottom heads. */
const TOP_GAP = 34;
const BOTTOM_GAP = 22;

const textWidth = (text: string, char = SMALL_CHAR) => text.length * char;

/** A participant's head: its size by kind and wrapped name. */
export function headSize(kind: ParticipantKind, label: string): { w: number; h: number; lines: string[] } {
  const lines = captionLines(label);
  const widest = Math.max(...lines.map((l) => l.length)) * CHAR;
  if (kind === 'actor') return { w: Math.max(70, widest + 8), h: ACTOR_H + 6 + lines.length * LINE, lines };
  const w = Math.min(HEAD_MAX_W, Math.max(HEAD_MIN_W, widest + 36));
  const h = Math.max(52, lines.length * LINE + 30) + (kind === 'database' ? 14 : 0);
  return { w, h, lines };
}

/** Words wrapped into lines of at most `chars` characters. */
export function wrapText(text: string, chars: number): string[] {
  const lines: string[] = [];
  for (const word of text.split(/\s+/).filter(Boolean)) {
    const last = lines.length - 1;
    if (last >= 0 && (lines[last] + ' ' + word).length <= chars) lines[last] += ' ' + word;
    else lines.push(word);
  }
  return lines.length ? lines : [''];
}

/** Lays out a whole sequence diagram to the right of what is on the board (`bounds`). */
export function planSequence(diagram: NikolaiSequenceDiagram, bounds: Bounds | null): SequencePlan {
  const origin = { x: bounds ? bounds.maxX + NEW_DIAGRAM_GAP : 0, y: bounds ? bounds.minY + TITLE_SPACE : 0 };
  const people = diagram.participants.map((p) => ({ ...p, kind: p.kind ?? 'service', ...headSize(p.kind ?? 'service', p.label) }));
  const index = new Map(people.map((p, i) => [p.id, i]));
  const events = diagram.steps.flatMap((s, step) => (s.events ?? []).map((e) => ({ e, step })));
  let number = 0;
  const texts = new Map<object, string>();
  for (const { e } of events) {
    if (e.message) texts.set(e.message, diagram.numbered ? `${++number}. ${e.message.label}` : e.message.label);
  }

  // Columns: room for the heads, then for every message's label between its two lifelines (a call to itself needs
  // room to its right), widening the gaps of longer spans evenly.
  const gaps = people.slice(1).map((p, i) => Math.max(MIN_GAP, people[i].w / 2 + p.w / 2 + 36));
  const spans: { from: number; to: number; need: number }[] = [];
  for (const { e } of events) {
    if (!e.message || !index.has(e.message.from) || !index.has(e.message.to)) continue;
    const a = index.get(e.message.from)!;
    const b = index.get(e.message.to)!;
    const label = textWidth(texts.get(e.message)!);
    if (a === b) {
      if (a < gaps.length) gaps[a] = Math.max(gaps[a], ACT_W + SELF_W + 14 + label + 24);
    } else {
      spans.push({ from: Math.min(a, b), to: Math.max(a, b), need: label + 48 });
    }
  }
  spans.sort((x, y) => (x.to - x.from) - (y.to - y.from));
  for (const { from, to, need } of spans) {
    const have = gaps.slice(from, to).reduce((sum, g) => sum + g, 0);
    if (have < need) for (let i = from; i < to; i++) gaps[i] += (need - have) / (to - from);
  }
  const xs: number[] = [origin.x + people[0].w / 2];
  gaps.forEach((g, i) => xs.push(xs[i] + g));

  const headH = Math.max(...people.map((p) => p.h));
  const headBottom = origin.y + headH;
  const headAt = (p: (typeof people)[number], i: number, top: number): SeqShape => ({
    type: 'head', kind: p.kind, id: p.id, lines: p.lines,
    // Heads sit on the line where the lifelines start (and hang from where they end).
    box: { minX: xs[i] - p.w / 2, maxX: xs[i] + p.w / 2, minY: top, maxY: top + p.h },
  });

  // Activation bars per participant, innermost last; each ends at the reply that closes it, else after its last use.
  type Bar = { shape: { type: 'activation'; box: Bounds }; last: number };
  const active = people.map((): Bar[] => []);
  const edge = (i: number, towards: number, stack = active[i]) => {
    const depth = stack.length;
    if (!depth) return xs[i];
    const centre = xs[i] + (depth - 1) * ACT_STEP;
    return towards >= xs[i] ? centre + ACT_W / 2 : centre - ACT_W / 2;
  };
  const startBar = (i: number, y: number): Bar => {
    const depth = active[i].length;
    const centre = xs[i] + depth * ACT_STEP;
    const bar = { shape: { type: 'activation' as const, box: { minX: centre - ACT_W / 2, maxX: centre + ACT_W / 2, minY: y, maxY: y } }, last: y };
    active[i].push(bar);
    return bar;
  };
  const touch = (i: number, y: number) => { for (const bar of active[i]) bar.last = Math.max(bar.last, y); };

  // Open fragments, innermost last, each widening to cover what is drawn inside it.
  type Open = { shape: Extract<SeqShape, { type: 'fragment' }>; minX: number; maxX: number };
  const open: Open[] = [];
  const cover = (minX: number, maxX: number) => {
    for (const f of open) {
      f.minX = Math.min(f.minX, minX);
      f.maxX = Math.max(f.maxX, maxX);
    }
  };

  const steps: SequencePlan['steps'] = diagram.steps.map((s) => ({ say: s.say, beats: [] }));
  let y = headBottom + TOP_GAP;
  for (const { e, step } of events) {
    const beat: SeqShape[] = [];
    if (e.message && index.has(e.message.from) && index.has(e.message.to)) {
      const m = e.message;
      const style = m.style ?? 'call';
      const a = index.get(m.from)!;
      const b = index.get(m.to)!;
      const text = texts.get(m)!;
      if (a === b) {
        const line = y + 8;
        const sx = edge(a, Infinity);
        const out = sx + SELF_W;
        let back = sx;
        let bottom = line + SELF_H;
        if (style === 'call') {
          // A call to itself: a short nested bar where the loop comes back.
          const centre = xs[a] + active[a].length * ACT_STEP;
          beat.push({ type: 'activation', box: { minX: centre - ACT_W / 2, maxX: centre + ACT_W / 2, minY: bottom - 4, maxY: bottom + MIN_ACT_H } });
          back = centre + ACT_W / 2;
          bottom += MIN_ACT_H;
        }
        beat.unshift({ type: 'message', style, self: true, text, points: [[sx, line], [out, line], [out, line + SELF_H], [back, line + SELF_H]],
          textAt: { x: out + 10, y: line + SELF_H / 2 } });
        touch(a, bottom);
        cover(xs[a] - ACT_W, out + 10 + textWidth(text));
        y = bottom + AFTER_MESSAGE;
      } else {
        const line = y + LABEL_SPACE;
        const sx = edge(a, xs[b]);
        let ex: number;
        if (style === 'call') {
          const bar = startBar(b, line);
          beat.push(bar.shape);
          ex = edge(b, xs[a]);
        } else {
          ex = edge(b, xs[a]);
        }
        touch(a, line);
        touch(b, line);
        if (style === 'reply') {
          // A reply ends the sender's latest bar: it has finished the call it was answering.
          const bar = active[a].pop();
          if (bar) bar.shape.box.maxY = Math.max(line, bar.shape.box.minY + MIN_ACT_H);
        }
        // Over a span of several lifelines, the label sits in the first gap from the sender it fits in, so no
        // lifeline runs through it; else in the middle.
        const dir = b > a ? 1 : -1;
        let labelX = (sx + ex) / 2;
        for (let i = a; i !== b; i += dir) {
          const from = i === a ? sx : xs[i];
          const to = i + dir === b ? ex : xs[i + dir];
          if (Math.abs(b - a) > 1 && textWidth(text) + 24 <= Math.abs(to - from)) {
            labelX = (from + to) / 2;
            break;
          }
        }
        beat.unshift({ type: 'message', style, self: false, text, points: [[sx, line], [ex, line]],
          textAt: { x: labelX, y: line - 12 } });
        cover(Math.min(sx, ex), Math.max(sx, ex));
        y = line + AFTER_MESSAGE;
      }
    } else if (e.note) {
      const over = e.note.over.map((id) => index.get(id)).filter((i): i is number => i !== undefined);
      if (over.length) {
        const left = Math.min(...over.map((i) => xs[i]));
        const right = Math.max(...over.map((i) => xs[i]));
        const fits = Math.min(NOTE_MAX_W, Math.max(110, textWidth(e.note.text) + 24));
        const width = over.length > 1 && right - left + 60 > fits ? right - left + 60 : fits;
        const lines = wrapText(e.note.text, Math.max(8, Math.floor((width - 20) / SMALL_CHAR)));
        const top = y + 4;
        const box = { minX: (left + right) / 2 - width / 2, maxX: (left + right) / 2 + width / 2, minY: top, maxY: top + lines.length * NOTE_LINE + 16 };
        beat.push({ type: 'note', lines, box });
        for (const i of over) touch(i, box.maxY);
        cover(box.minX, box.maxX);
        y = box.maxY + 16;
      }
    } else if (e.begin) {
      const top = y + 6;
      const shape: Open['shape'] = { type: 'fragment', kind: e.begin.kind, label: e.begin.label, sections: [],
        box: { minX: 0, maxX: 0, minY: top, maxY: top } };
      open.push({ shape, minX: Infinity, maxX: -Infinity });
      beat.push(shape);
      y = top + FRAME_HEADER;
    } else if (e.else != null) {
      const f = open[open.length - 1];
      if (f) {
        f.shape.sections.push({ y: y + 2, label: e.else });
        y += SECTION_HEADER;
      }
    } else if (e.end) {
      const f = open.pop();
      if (f) {
        const empty = f.minX > f.maxX;
        const minX = (empty ? xs[0] : f.minX) - FRAME_PAD;
        let maxX = (empty ? xs[xs.length - 1] : f.maxX) + FRAME_PAD;
        // Wide enough for its tab and condition.
        const header = f.shape.kind.length * CHAR + 26 + textWidth(`[${f.shape.label}]`) + 24;
        maxX = Math.max(maxX, minX + header);
        f.shape.box = { minX, maxX, minY: f.shape.box.minY, maxY: y + 4 };
        // The frame round it widens any fragment it sits in.
        cover(minX, maxX);
        y += 18;
      }
    }
    if (beat.length) steps[step].beats.push(beat);
  }

  // A fragment never ended (the backend refuses those) still gets a frame down to here.
  for (const f of open.reverse()) {
    f.shape.box = { minX: Math.min(f.minX, xs[0]) - FRAME_PAD, maxX: Math.max(f.maxX, xs[xs.length - 1]) + FRAME_PAD, minY: f.shape.box.minY, maxY: y };
  }
  // Bars nobody replied from end just after their participant's last message or note.
  for (const stack of active) {
    for (const bar of stack) bar.shape.box.maxY = Math.max(bar.last + 14, bar.shape.box.minY + MIN_ACT_H);
  }

  const footTop = y + BOTTOM_GAP;
  const frame: SeqShape[] = [
    ...people.map((_, i): SeqShape => ({ type: 'lifeline', x: xs[i], y1: headBottom, y2: footTop })),
    ...people.map((p, i) => headAt(p, i, headBottom - p.h)),
    ...people.map((p, i) => headAt(p, i, footTop)),
  ];
  const left = xs[0] - people[0].w / 2;
  const right = xs[xs.length - 1] + people[people.length - 1].w / 2;
  return {
    title: diagram.title ? { text: diagram.title, x: (left + right) / 2, y: origin.y - TITLE_SPACE + 10 } : null,
    frame,
    steps,
  };
}
