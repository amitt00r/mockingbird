import type { ExcalidrawElementSkeleton } from '@excalidraw/excalidraw/data/transform';
import type { Diagram } from '../types';

/**
 * Lays out a coding problem's diagram (data from the AI, see `AiOutputs.Diagram`) as Excalidraw element skeletons.
 * Kept free of the editor so it can be tested; `ProblemDiagram` converts and exports them to SVG. Returns null when
 * the data can't be read, so the example simply shows no picture.
 */

type Skeleton = ExcalidrawElementSkeleton;
type Value = string | number | boolean | null;

const NODE = 44; // tree and graph node diameter
const CELL = 44; // array, grid and list cell size
const HIGHLIGHT = '#ffec99';
const NODE_FILL = '#d0ebff';

const label = (v: Value) => (v === null ? '' : String(v));

function node(id: string, x: number, y: number, text: string, fill = NODE_FILL): Skeleton {
  return {
    type: 'ellipse', id, x, y, width: NODE, height: NODE, backgroundColor: fill, fillStyle: 'solid',
    label: { text, fontSize: text.length > 3 ? 14 : 18 },
  };
}

function cell(x: number, y: number, text: string, fill = 'transparent', w = CELL, h = CELL): Skeleton {
  return {
    type: 'rectangle', x, y, width: w, height: h, backgroundColor: fill, fillStyle: 'solid',
    label: { text, fontSize: text.length > 3 ? 14 : 18 },
  };
}

function text(x: number, y: number, value: string, fontSize = 14): Skeleton {
  return { type: 'text', x, y, text: value, fontSize, strokeColor: '#868e96' };
}

/** A straight arrow from one point to another; `head` false draws a plain line (undirected edges). */
function arrow(x1: number, y1: number, x2: number, y2: number, head = true, tag?: string): Skeleton {
  return {
    type: 'arrow', x: x1, y: y1, width: Math.abs(x2 - x1), height: Math.abs(y2 - y1),
    points: [[0, 0], [x2 - x1, y2 - y1]], endArrowhead: head ? 'arrow' : null, startArrowhead: null,
    ...(tag ? { label: { text: tag, fontSize: 14 } } : {}),
  };
}

/** Arrow between two circle centres, trimmed to the circles' edges. */
function edge(ax: number, ay: number, bx: number, by: number, head: boolean, tag?: string): Skeleton {
  const dx = bx - ax;
  const dy = by - ay;
  const len = Math.hypot(dx, dy) || 1;
  const r = NODE / 2 + 2;
  return arrow(ax + (dx / len) * r, ay + (dy / len) * r, bx - (dx / len) * r, by - (dy / len) * r, head, tag);
}

/** Level-order array with nulls for missing children, as LeetCode writes trees. */
export function binaryTree(values: Value[]): Skeleton[] {
  if (!values.length || values[0] === null) return [];
  interface TreeNode { value: Value; left?: TreeNode; right?: TreeNode; depth: number; x?: number }
  const root: TreeNode = { value: values[0], depth: 0 };
  const queue: TreeNode[] = [root];
  let i = 1;
  while (queue.length && i < values.length) {
    const parent = queue.shift()!;
    for (const side of ['left', 'right'] as const) {
      if (i >= values.length) break;
      const v = values[i++];
      if (v !== null) {
        const child: TreeNode = { value: v, depth: parent.depth + 1 };
        parent[side] = child;
        queue.push(child);
      }
    }
  }
  // In-order position gives each node its own column, so subtrees never overlap.
  let column = 0;
  const all: TreeNode[] = [];
  const walk = (n?: TreeNode) => {
    if (!n) return;
    walk(n.left);
    n.x = column++ * (NODE + 12);
    all.push(n);
    walk(n.right);
  };
  walk(root);
  const y = (n: TreeNode) => n.depth * (NODE + 36);
  const out: Skeleton[] = [];
  for (const n of all) {
    for (const child of [n.left, n.right]) {
      if (child) out.push(edge(n.x! + NODE / 2, y(n) + NODE / 2, child.x! + NODE / 2, y(child) + NODE / 2, false));
    }
  }
  all.forEach((n, k) => out.push(node(`t${k}`, n.x!, y(n), label(n.value))));
  return out;
}

export function linkedList(values: Value[], cycleTo = -1): Skeleton[] {
  const gap = 40;
  const step = CELL + gap;
  const out: Skeleton[] = values.map((v, k) => cell(k * step, 0, label(v), NODE_FILL));
  for (let k = 0; k + 1 < values.length; k++) out.push(arrow(k * step + CELL + 2, CELL / 2, (k + 1) * step - 2, CELL / 2));
  if (cycleTo >= 0 && cycleTo < values.length && values.length > 0) {
    // From under the tail, back along the bottom, up into the node it links to.
    const from = (values.length - 1) * step + CELL / 2;
    const to = cycleTo * step + CELL / 2;
    const drop = CELL + 28;
    out.push({
      type: 'arrow', x: from, y: CELL + 2, width: Math.abs(from - to), height: drop - CELL,
      points: [[0, 0], [0, drop - CELL], [to - from, drop - CELL], [to - from, 2]],
      endArrowhead: 'arrow', startArrowhead: null, roundness: null,
    });
  } else if (values.length) {
    out.push(arrow((values.length - 1) * step + CELL + 2, CELL / 2, (values.length - 1) * step + CELL + gap, CELL / 2));
    out.push(text((values.length - 1) * step + CELL + gap + 6, CELL / 2 - 9, 'null', 16));
  }
  return out;
}

export function array(values: Value[], highlight: number[] = []): Skeleton[] {
  const marked = new Set(highlight);
  const wide = values.some((v) => label(v).length > 3);
  const w = wide ? 64 : CELL;
  const out: Skeleton[] = [];
  values.forEach((v, k) => {
    out.push(cell(k * w, 0, label(v), marked.has(k) ? HIGHLIGHT : 'transparent', w));
    out.push(text(k * w + w / 2 - (String(k).length * 4), CELL + 6, String(k), 12));
  });
  return out;
}

export function grid(cells: Value[][], highlight: number[][] = []): Skeleton[] {
  const marked = new Set(highlight.map(([r, c]) => `${r},${c}`));
  const out: Skeleton[] = [];
  cells.forEach((row, r) => row.forEach((v, c) => {
    out.push(cell(c * CELL, r * CELL, label(v), marked.has(`${r},${c}`) ? HIGHLIGHT : 'transparent'));
  }));
  return out;
}

export function graph(nodes: Value[], edges: Value[][], directed = false): Skeleton[] {
  const names = nodes.map(label);
  // Nodes only named by an edge still get drawn.
  for (const e of edges) for (const end of e.slice(0, 2)) if (!names.includes(label(end))) names.push(label(end));
  const n = names.length;
  const radius = Math.max(70, (n * (NODE + 24)) / (2 * Math.PI));
  const centre = (k: number) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * k) / Math.max(n, 1);
    return { x: radius + radius * Math.cos(angle), y: radius + radius * Math.sin(angle) };
  };
  const out: Skeleton[] = [];
  for (const e of edges) {
    const a = names.indexOf(label(e[0]));
    const b = names.indexOf(label(e[1]));
    if (a < 0 || b < 0 || a === b) continue;
    const pa = centre(a);
    const pb = centre(b);
    out.push(edge(pa.x + NODE / 2, pa.y + NODE / 2, pb.x + NODE / 2, pb.y + NODE / 2, directed,
      e.length > 2 && e[2] !== null ? label(e[2]) : undefined));
  }
  names.forEach((name, k) => {
    const p = centre(k);
    out.push(node(`g${k}`, p.x, p.y, name));
  });
  return out;
}

export type BarFill = 'NONE' | 'WATER' | 'CONTAINER' | 'RECTANGLE';

const BAR = 36; // bar width
const BAR_FILL = '#ced4da';
const WATER = '#a5d8ff';

/**
 * Heights as bars standing on a baseline (elevation maps, histograms), with each height written under its bar.
 * `fill` adds what the problem is about, computed here rather than by the AI so it is always right: WATER is the rain
 * trapped between the bars, CONTAINER the water between the first and last highlighted bars up to the lower one,
 * RECTANGLE a dashed outline across the highlighted range as high as its lowest bar.
 */
export function bars(values: number[], highlight: number[] = [], fill: BarFill = 'NONE'): Skeleton[] {
  if (!values.length) return [];
  const heights = values.map((v) => Math.max(0, v));
  const max = Math.max(...heights, 1);
  const unit = Math.min(36, Math.max(8, 160 / max)); // tallest bar about 160px, small heights still visible
  const base = max * unit;
  const marked = new Set(highlight);
  const out: Skeleton[] = [];
  const block = (k: number, from: number, to: number, color: string): Skeleton => ({
    type: 'rectangle', x: k * BAR, y: base - to * unit, width: BAR, height: (to - from) * unit,
    backgroundColor: color, fillStyle: 'solid', strokeColor: color === WATER ? '#74c0fc' : '#495057',
  });

  // Water first, so the bars draw over its edges.
  const water: number[] = heights.map(() => 0); // the water's top per column; 0 = none
  const span = highlight.filter((k) => k >= 0 && k < heights.length);
  const first = span.length ? Math.min(...span) : -1;
  const last = span.length ? Math.max(...span) : -1;
  if (fill === 'WATER') {
    let left = 0;
    const fromLeft = heights.map((h) => (left = Math.max(left, h)));
    let right = 0;
    const fromRight = [...heights].reverse().map((h) => (right = Math.max(right, h))).reverse();
    heights.forEach((_, k) => { water[k] = Math.min(fromLeft[k], fromRight[k]); });
  } else if (fill === 'CONTAINER' && last > first) {
    const level = Math.min(heights[first], heights[last]);
    for (let k = first + 1; k < last; k++) water[k] = level;
  }
  heights.forEach((h, k) => { if (water[k] > h) out.push(block(k, h, water[k], WATER)); });

  heights.forEach((h, k) => {
    if (h > 0) out.push(block(k, 0, h, marked.has(k) ? HIGHLIGHT : BAR_FILL));
    const value = label(values[k]);
    out.push(text(k * BAR + BAR / 2 - value.length * 4, base + 6, value, 14));
  });
  out.push({ type: 'line', x: -6, y: base, width: heights.length * BAR + 12, height: 0,
    points: [[0, 0], [heights.length * BAR + 12, 0]], strokeColor: '#495057' });

  if (fill === 'RECTANGLE' && last >= first && first >= 0) {
    const level = Math.min(...heights.slice(first, last + 1));
    if (level > 0) {
      out.push({ type: 'rectangle', x: first * BAR, y: base - level * unit, width: (last - first + 1) * BAR,
        height: level * unit, backgroundColor: 'transparent', strokeColor: '#e03131', strokeStyle: 'dashed',
        strokeWidth: 2 });
    }
  }
  return out;
}

const isList = (v: unknown): v is unknown[] => Array.isArray(v);

/** The skeletons for a diagram, or null when there is nothing (readable) to draw. */
export function diagramSkeletons(diagram: Diagram | null | undefined): Skeleton[] | null {
  if (!diagram || diagram.kind === 'NONE' || !diagram.data?.trim()) return null;
  let data: unknown;
  try {
    data = JSON.parse(diagram.data);
  } catch {
    return null;
  }
  const obj = (data && typeof data === 'object' && !Array.isArray(data) ? data : {}) as Record<string, unknown>;
  const values = (isList(data) ? data : isList(obj.values) ? obj.values : null) as Value[] | null;
  let out: Skeleton[] | null = null;
  switch (diagram.kind) {
    case 'BINARY_TREE':
      out = values ? binaryTree(values) : null;
      break;
    case 'LINKED_LIST':
      out = values ? linkedList(values, typeof obj.cycleTo === 'number' ? obj.cycleTo : -1) : null;
      break;
    case 'ARRAY':
      out = values ? array(values, isList(obj.highlight) ? obj.highlight.filter((h): h is number => typeof h === 'number') : []) : null;
      break;
    case 'GRID': {
      const cells = isList(data) ? data : obj.cells;
      out = isList(cells) && cells.every(isList)
        ? grid(cells as Value[][], isList(obj.highlight) ? (obj.highlight as number[][]).filter(isList) : []) : null;
      break;
    }
    case 'GRAPH':
      out = isList(obj.nodes) || isList(obj.edges)
        ? graph(isList(obj.nodes) ? obj.nodes as Value[] : [], isList(obj.edges) ? (obj.edges as Value[][]).filter(isList) : [],
          obj.directed === true)
        : null;
      break;
    case 'BARS': {
      const heights = values?.map(Number);
      const fill = (['WATER', 'CONTAINER', 'RECTANGLE'] as const).find((f) => f === obj.fill) ?? 'NONE';
      out = heights && heights.every(Number.isFinite)
        ? bars(heights, isList(obj.highlight) ? obj.highlight.filter((h): h is number => typeof h === 'number') : [], fill)
        : null;
      break;
    }
  }
  return out && out.length ? out : null;
}
