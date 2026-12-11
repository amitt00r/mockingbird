import type { ExcalidrawElementSkeleton } from '@excalidraw/excalidraw/data/transform';
import type { Diagram, DiagramKind } from '../types';

/**
 * Lays out a coding problem's diagram (data from the AI or the bundled definitions, see `AiOutputs.Diagram`) as
 * Excalidraw element skeletons. Kept free of the editor so it can be tested; `ProblemDiagram` converts and exports
 * them to SVG. Returns null when the data can't be read, so the example simply shows no picture.
 *
 * Every kind takes optional marks (highlights, pointers, paths, colours) that older data simply leaves out, and any
 * diagram can be several captioned panels side by side or stacked (`panels`, with `arrow` for before → after).
 */

type Skeleton = ExcalidrawElementSkeleton;
type Value = string | number | boolean | null;
type Data = Record<string, unknown>;

const NODE = 44; // tree and graph node diameter
const CELL = 44; // array, grid and list cell size
const HIGHLIGHT = '#ffec99';
const NODE_FILL = '#d0ebff';
const MARK = '#e03131'; // paths, highlighted edges, pointers
const MUTED = '#868e96';

/** The colour names data may use for fills, so the AI never writes hex codes. */
export const PALETTE: Record<string, string> = {
  YELLOW: HIGHLIGHT,
  GREEN: '#b2f2bb',
  BLUE: '#a5d8ff',
  GREY: '#dee2e6',
  DARK: '#868e96',
  RED: '#ffc9c9',
  ORANGE: '#ffd8a8',
  PURPLE: '#d0bfff',
};

const label = (v: Value) => (v === null ? '' : String(v));
const isList = (v: unknown): v is unknown[] => Array.isArray(v);
const isObj = (v: unknown): v is Data => !!v && typeof v === 'object' && !Array.isArray(v);
const numbers = (v: unknown): number[] => (isList(v) ? v.filter((x): x is number => typeof x === 'number') : []);
const pairs = (v: unknown): number[][] => (isList(v) ? v.filter(isList).map(numbers) : []);
const colour = (name: unknown): string | undefined => (typeof name === 'string' ? PALETTE[name.toUpperCase()] : undefined);

/** Font size for a node's text: longer text gets smaller, and the node wider (`nodeWidth`), so it never wraps. */
const nodeFont = (text: string) => (text.length <= 2 ? 18 : text.length === 3 ? 15 : 13);

/** A node's width: a circle for short text, a wider ellipse when its text would not fit inside. */
export function nodeWidth(text: string): number {
  // Excalidraw fits an ellipse's text in the inscribed square (about 0.7 of the width) less its padding.
  const ems = [...text].reduce((sum, ch) => sum + (/[A-Z@#%&MW]/.test(ch) ? 0.75 : 0.6), 0); // capitals are wider
  return Math.max(NODE, Math.ceil((ems * nodeFont(text) + 10) / 0.7));
}

/** A node centred where a NODE-sized circle at (x, y) would be. */
function node(id: string, x: number, y: number, text: string, fill = NODE_FILL): Skeleton {
  const w = nodeWidth(text);
  return {
    type: 'ellipse', id, x: x - (w - NODE) / 2, y, width: w, height: NODE, backgroundColor: fill, fillStyle: 'solid',
    label: { text, fontSize: nodeFont(text) },
  };
}

/** A box with its text sized down to fit its width (grid cells such as "14→35" or "never"). */
function cell(x: number, y: number, text: string, fill = 'transparent', w = CELL, h = CELL): Skeleton {
  const fontSize = Math.max(9, Math.min(18, Math.floor((w - 8) / (Math.max(1, text.length) * 0.62))));
  return {
    type: 'rectangle', x, y, width: w, height: h, backgroundColor: fill, fillStyle: 'solid',
    label: { text, fontSize },
  };
}

function text(x: number, y: number, value: string, fontSize = 14, strokeColor = MUTED): Skeleton {
  return { type: 'text', x, y, text: value, fontSize, strokeColor };
}

function line(x1: number, y1: number, x2: number, y2: number, strokeColor = '#495057', strokeWidth = 1): Skeleton {
  return { type: 'line', x: x1, y: y1, width: Math.abs(x2 - x1), height: Math.abs(y2 - y1),
    points: [[0, 0], [x2 - x1, y2 - y1]], strokeColor, strokeWidth };
}

/** A straight arrow from one point to another; `head` false draws a plain line (undirected edges). */
function arrow(x1: number, y1: number, x2: number, y2: number, head = true, tag?: string, strokeColor?: string): Skeleton {
  return {
    type: 'arrow', x: x1, y: y1, width: Math.abs(x2 - x1), height: Math.abs(y2 - y1),
    points: [[0, 0], [x2 - x1, y2 - y1]], endArrowhead: head ? 'arrow' : null, startArrowhead: null,
    ...(strokeColor ? { strokeColor, strokeWidth: 3 } : {}),
    ...(tag ? { label: { text: tag, fontSize: 14 } } : {}),
  };
}

/** Distance from an ellipse's centre to its edge along a direction (`aw` = horizontal half-width). */
function reach(aw: number, dx: number, dy: number): number {
  const b = NODE / 2;
  const len = Math.hypot(dx, dy) || 1;
  return (aw * b) / Math.hypot(b * (dx / len), aw * (dy / len)) + 2;
}

/** Arrow between two node centres, trimmed to the nodes' edges (`aw`/`bw`: their horizontal half-widths). */
function edge(ax: number, ay: number, bx: number, by: number, head: boolean, tag?: string, strokeColor?: string,
  aw = NODE / 2, bw = NODE / 2): Skeleton {
  const dx = bx - ax;
  const dy = by - ay;
  const len = Math.hypot(dx, dy) || 1;
  const ra = reach(aw, dx, dy);
  const rb = reach(bw, dx, dy);
  return arrow(ax + (dx / len) * ra, ay + (dy / len) * ra, bx - (dx / len) * rb, by - (dy / len) * rb, head, tag, strokeColor);
}

/** A loop over the top of a node centred at (cx, cy), for an edge from a node to itself. */
/**
 * Like `edge`, but curved through a midpoint pushed `bend` px to the left of the a → b direction (negative: right), so
 * the two edges of a reciprocal pair separate and an edge can swing round a node in its way. 0 = straight.
 */
function bentEdge(ax: number, ay: number, bx: number, by: number, bend: number, head: boolean, tag?: string,
  strokeColor?: string, aw = NODE / 2, bw = NODE / 2): Skeleton {
  if (!bend) return edge(ax, ay, bx, by, head, tag, strokeColor, aw, bw);
  const len = Math.hypot(bx - ax, by - ay) || 1;
  const mx = (ax + bx) / 2 + ((by - ay) / len) * bend;
  const my = (ay + by) / 2 - ((bx - ax) / len) * bend;
  // Trim each end along its own leg, towards the midpoint, so the curve leaves and enters the nodes at their rims.
  const trim = (px: number, py: number, w: number) => {
    const dx = mx - px;
    const dy = my - py;
    const d = Math.hypot(dx, dy) || 1;
    const r = reach(w, dx, dy);
    return [px + (dx / d) * r, py + (dy / d) * r];
  };
  const [sx, sy] = trim(ax, ay, aw);
  const [ex, ey] = trim(bx, by, bw);
  const xs = [sx, mx, ex];
  const ys = [sy, my, ey];
  return {
    type: 'arrow', x: sx, y: sy, width: Math.max(...xs) - Math.min(...xs), height: Math.max(...ys) - Math.min(...ys),
    points: [[0, 0], [mx - sx, my - sy], [ex - sx, ey - sy]], roundness: { type: 2 },
    endArrowhead: head ? 'arrow' : null, startArrowhead: null,
    ...(strokeColor ? { strokeColor, strokeWidth: 3 } : {}),
    ...(tag ? { label: { text: tag, fontSize: 14 } } : {}),
  };
}

/** Reciprocal edges bow this far apart (each to its own left), so both stay visible. */
const RECIPROCAL_BEND = 14;
/** Room an edge keeps from a node it passes, beyond the node's radius. */
const EDGE_CLEARANCE = 20;

/**
 * How far an edge between centres a and b must bend (`bentEdge`'s sign) to clear every other node by
 * EDGE_CLEARANCE: 0 when none is in the way. The curve is treated as a parabola through the pushed midpoint.
 */
function avoidNodes(a: { x: number; y: number }, b: { x: number; y: number }, others: { x: number; y: number; r: number }[]): number {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  const len = Math.hypot(dx, dy) || 1;
  let bend = 0;
  for (const c of others) {
    const t = ((c.x - a.x) * dx + (c.y - a.y) * dy) / (len * len);
    if (t <= 0.1 || t >= 0.9) continue;
    const side = ((c.x - a.x) * dy - (c.y - a.y) * dx) / len; // > 0: c lies to the left (bentEdge's positive side)
    const need = c.r + EDGE_CLEARANCE - Math.abs(side);
    if (need <= 0) continue;
    const push = (need / (4 * t * (1 - t))) * (side > 0 ? -1 : 1);
    if (Math.abs(push) > Math.abs(bend)) bend = push;
  }
  return bend;
}

function selfLoop(cx: number, cy: number, directed: boolean, tag?: string, strokeColor?: string): Skeleton {
  const top = cy - NODE / 2;
  return {
    type: 'arrow', x: cx - 10, y: top - 2, width: 28, height: 30,
    points: [[0, 0], [-6, -28], [26, -28], [20, 0]], endArrowhead: directed ? 'arrow' : null, startArrowhead: null,
    roundness: { type: 2 },
    ...(strokeColor ? { strokeColor, strokeWidth: 3 } : {}),
    ...(tag ? { label: { text: tag, fontSize: 14 } } : {}),
  };
}

/** An arrow through several points (grid paths), in absolute coordinates. */
function polyline(points: number[][], strokeColor = MARK): Skeleton | null {
  if (points.length < 2) return null;
  const [x0, y0] = points[0];
  const xs = points.map((p) => p[0]);
  const ys = points.map((p) => p[1]);
  return {
    type: 'arrow', x: x0, y: y0, width: Math.max(...xs) - Math.min(...xs), height: Math.max(...ys) - Math.min(...ys),
    points: points.map(([x, y]) => [x - x0, y - y0]), endArrowhead: 'arrow', startArrowhead: null,
    strokeColor, strokeWidth: 3, roundness: null, opacity: 60, // see-through, so the cells' text stays readable
  };
}

/** `[[key, text], …]` → a map, for per-node or per-index labels. */
function labelMap(v: unknown): Map<string, string> {
  const out = new Map<string, string>();
  if (isList(v)) for (const p of v) if (isList(p) && p.length >= 2) out.set(String(p[0]), label(p[1] as Value));
  return out;
}

/**
 * Level-order array with nulls for missing children, as LeetCode writes trees. `highlight` lists positions in that
 * array (so duplicate values stay unambiguous); with `path`, an edge between two highlighted nodes is drawn in red
 * (a root-to-leaf path, a diameter). `labels` puts a short note beside a node: `[[position, "text"], …]`.
 */
export function binaryTree(values: Value[], highlight: number[] = [], labels = new Map<string, string>(), path = false): Skeleton[] {
  if (!values.length || values[0] === null) return [];
  interface TreeNode { value: Value; pos: number; left?: TreeNode; right?: TreeNode; depth: number; x?: number }
  const root: TreeNode = { value: values[0], pos: 0, depth: 0 };
  const queue: TreeNode[] = [root];
  let i = 1;
  while (queue.length && i < values.length) {
    const parent = queue.shift()!;
    for (const side of ['left', 'right'] as const) {
      if (i >= values.length) break;
      const pos = i++;
      const v = values[pos];
      if (v !== null) {
        const child: TreeNode = { value: v, pos, depth: parent.depth + 1 };
        parent[side] = child;
        queue.push(child);
      }
    }
  }
  // In-order position gives each node its own column, so subtrees never overlap.
  let column = 0;
  const all: TreeNode[] = [];
  const spacing = Math.max(...values.map((v) => nodeWidth(label(v)))) + 12;
  const walk = (n?: TreeNode) => {
    if (!n) return;
    walk(n.left);
    n.x = column++ * spacing;
    all.push(n);
    walk(n.right);
  };
  walk(root);
  const marked = new Set(highlight);
  const y = (n: TreeNode) => n.depth * (NODE + 36);
  const out: Skeleton[] = [];
  for (const n of all) {
    for (const child of [n.left, n.right]) {
      if (child) {
        const red = path && marked.has(n.pos) && marked.has(child.pos);
        out.push(edge(n.x! + NODE / 2, y(n) + NODE / 2, child.x! + NODE / 2, y(child) + NODE / 2, false, undefined,
          red ? MARK : undefined, nodeWidth(label(n.value)) / 2, nodeWidth(label(child.value)) / 2));
      }
    }
  }
  all.forEach((n, k) => {
    out.push(node(`t${k}`, n.x!, y(n), label(n.value), marked.has(n.pos) ? HIGHLIGHT : NODE_FILL));
    const note = labels.get(String(n.pos));
    if (note) out.push(text(n.x! + (NODE + nodeWidth(label(n.value))) / 2 - 2, y(n) - 14, note, 13, MARK));
  });
  return out;
}

export function linkedList(values: Value[], cycleTo = -1, highlight: number[] = []): Skeleton[] {
  const gap = 40;
  const step = CELL + gap;
  const marked = new Set(highlight);
  const out: Skeleton[] = values.map((v, k) => cell(k * step, 0, label(v), marked.has(k) ? HIGHLIGHT : NODE_FILL));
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
  } else {
    out.push(text(0, CELL / 2 - 9, 'null (empty list)', 16));
  }
  return out;
}

export interface ArrayMarks {
  highlight?: number[];
  /** Named indexes drawn above their cells, e.g. `[[0, "i"], [3, "j"]]`. */
  pointers?: Value[][];
  /** Index ranges bracketed under the array, `[[from, to, "label"?], …]` (windows, subarrays). */
  ranges?: Value[][];
}

export function array(values: Value[], marks: ArrayMarks = {}): Skeleton[] {
  const marked = new Set(marks.highlight ?? []);
  const wide = values.some((v) => label(v).length > 3);
  const w = wide ? 64 : CELL;
  const top = marks.pointers?.length ? 34 : 0;
  const out: Skeleton[] = [];
  if (!values.length) return [text(0, 0, '[] (empty)', 16)];
  values.forEach((v, k) => {
    out.push(cell(k * w, top, label(v), marked.has(k) ? HIGHLIGHT : 'transparent', w));
    out.push(text(k * w + w / 2 - (String(k).length * 4), top + CELL + 6, String(k), 12));
  });
  // Several names on one index share a single arrow: "i, j".
  const byIndex = new Map<number, string[]>();
  for (const [index, name] of marks.pointers ?? []) {
    const k = Number(index);
    if (Number.isInteger(k) && k >= 0 && k < values.length) byIndex.set(k, [...(byIndex.get(k) ?? []), label(name)]);
  }
  byIndex.forEach((names, k) => {
    const tag = names.join(', ');
    out.push(text(k * w + w / 2 - tag.length * 4, 0, tag, 14, MARK));
    out.push(arrow(k * w + w / 2, 18, k * w + w / 2, top - 2, true, undefined, MARK));
  });
  // Ranges that don't overlap (bracket or label) share a line, so a split into parts stays on one row.
  const lineEnds: number[] = [];
  (marks.ranges ?? []).forEach((r) => {
    const [from, to] = [Number(r[0]), Number(r[1])];
    if (!Number.isInteger(from) || !Number.isInteger(to) || from > to || from < 0 || to >= values.length) return;
    const x1 = from * w + 4;
    const x2 = (to + 1) * w - 4;
    const half = r[2] !== undefined && r[2] !== null ? (label(r[2]).length * 13 * 0.6) / 2 : 0;
    const [start, end] = [Math.min(x1, (x1 + x2) / 2 - half), Math.max(x2, (x1 + x2) / 2 + half)];
    let n = lineEnds.findIndex((e) => e + 8 <= start);
    if (n < 0) n = lineEnds.push(end) - 1;
    else lineEnds[n] = end;
    const y = top + CELL + 26 + n * 26;
    out.push({ type: 'line', x: x1, y: y - 6, width: x2 - x1, height: 6,
      points: [[0, 0], [0, 6], [x2 - x1, 6], [x2 - x1, 0]], strokeColor: MARK, strokeWidth: 2 });
    if (r[2] !== undefined && r[2] !== null) out.push(text((x1 + x2) / 2 - label(r[2]).length * 4, y + 2, label(r[2]), 13, MARK));
  });
  return out;
}

export interface GridMarks {
  highlight?: number[][];
  /** Cell value → colour name, e.g. `{"1": "GREEN", "0": "BLUE"}` (land and water). */
  fills?: Data;
  /** Cells visited in order, drawn as one arrow through their centres. */
  path?: number[][];
  /** Draws a heavier line every `boxes` cells (3 for sudoku). */
  boxes?: number;
  /** Headers over the columns and before the rows. */
  columnLabels?: Value[];
  rowLabels?: Value[];
}

export function grid(cells: Value[][], marks: GridMarks = {}): Skeleton[] {
  const marked = new Set((marks.highlight ?? []).map(([r, c]) => `${r},${c}`));
  const fills = marks.fills ?? {};
  const left = marks.rowLabels?.length ? Math.max(...marks.rowLabels.map((h) => label(h).length)) * 8 + 14 : 0;
  const top = marks.columnLabels?.length ? 26 : 0;
  const out: Skeleton[] = [];
  const width = Math.max(0, ...cells.map((row) => row.length));
  cells.forEach((row, r) => row.forEach((v, c) => {
    const fill = marked.has(`${r},${c}`) ? HIGHLIGHT : colour(fills[label(v)]) ?? 'transparent';
    out.push(cell(left + c * CELL, top + r * CELL, label(v), fill));
  }));
  marks.columnLabels?.forEach((h, c) => out.push(text(left + c * CELL + CELL / 2 - label(h).length * 4, 4, label(h), 13)));
  marks.rowLabels?.forEach((h, r) => out.push(text(4, top + r * CELL + CELL / 2 - 9, label(h), 13)));
  const b = marks.boxes ?? 0;
  if (b > 1) {
    for (let k = 0; k <= width; k += b) out.push(line(left + k * CELL, top, left + k * CELL, top + cells.length * CELL, '#1e1e1e', 4));
    for (let k = 0; k <= cells.length; k += b) out.push(line(left, top + k * CELL, left + width * CELL, top + k * CELL, '#1e1e1e', 4));
  }
  const path = polyline((marks.path ?? []).filter((p) => p.length >= 2)
    .map(([r, c]) => [left + c * CELL + CELL / 2, top + r * CELL + CELL / 2]));
  if (path) out.push(path);
  return out;
}

export interface GraphMarks {
  highlight?: Value[];
  /** Node → colour name, e.g. the two sides of a bipartite graph. */
  colors?: Data;
  /** Edges drawn heavier in red (a shortest path, bridges, the redundant edge), matched either way round. */
  highlightEdges?: Value[][];
  /** CIRCLE (default), or LAYERS: directed graphs left to right by longest path from a source (circle if cyclic). */
  layout?: string;
}

/** Each node's layer by longest path from a source, or null when the graph has a cycle. */
function layers(n: number, edges: number[][]): number[] | null {
  const indegree = new Array(n).fill(0);
  const out: number[][] = Array.from({ length: n }, () => []);
  for (const [a, b] of edges) { out[a].push(b); indegree[b]++; }
  const layer = new Array(n).fill(0);
  const queue = [...indegree.keys()].filter((k) => indegree[k] === 0);
  let seen = 0;
  while (queue.length) {
    const k = queue.shift()!;
    seen++;
    for (const m of out[k]) {
      layer[m] = Math.max(layer[m], layer[k] + 1);
      if (--indegree[m] === 0) queue.push(m);
    }
  }
  return seen === n ? layer : null;
}

export function graph(nodes: Value[], edges: Value[][], directed = false, marks: GraphMarks = {}): Skeleton[] {
  const names = nodes.map(label);
  // Nodes only named by an edge still get drawn.
  for (const e of edges) for (const end of e.slice(0, 2)) if (!names.includes(label(end))) names.push(label(end));
  const n = names.length;
  const ends = edges.map((e) => [names.indexOf(label(e[0])), names.indexOf(label(e[1]))]);
  const widest = Math.max(NODE, ...names.map(nodeWidth));
  let position: (k: number) => { x: number; y: number };
  const layered = marks.layout === 'LAYERS' && directed ? layers(n, ends.filter(([a, b]) => a >= 0 && b >= 0 && a !== b)) : null;
  if (layered) {
    const rows = new Map<number, number>();
    const index = layered.map((l) => { const r = rows.get(l) ?? 0; rows.set(l, r + 1); return r; });
    const tallest = Math.max(...rows.values());
    position = (k) => ({
      x: layered[k] * (widest + 70),
      y: index[k] * (NODE + 34) + ((tallest - rows.get(layered[k])!) * (NODE + 34)) / 2,
    });
  } else {
    const radius = Math.max(70, (n * (widest + 56)) / (2 * Math.PI));
    position = (k) => {
      const angle = -Math.PI / 2 + (2 * Math.PI * k) / Math.max(n, 1);
      return { x: radius + radius * Math.cos(angle), y: radius + radius * Math.sin(angle) };
    };
  }
  const hot = new Set((marks.highlightEdges ?? []).filter(isList).map((e) => `${label(e[0])}|${label(e[1])}`));
  const isHot = (a: string, b: string) => hot.has(`${a}|${b}`) || (!directed && hot.has(`${b}|${a}`));
  const marked = new Set((marks.highlight ?? []).map(label));
  const colors = marks.colors ?? {};
  const out: Skeleton[] = [];
  const centre = (k: number) => { const p = position(k); return { x: p.x + NODE / 2, y: p.y + NODE / 2 }; };
  const pairsDrawn = new Set(ends.filter(([a, b]) => a >= 0 && b >= 0 && a !== b).map(([a, b]) => `${a}|${b}`));
  edges.forEach((e, k) => {
    const [a, b] = ends[k];
    if (a < 0 || b < 0) return;
    const pa = centre(a);
    const pb = centre(b);
    const tag = e.length > 2 && e[2] !== null ? label(e[2]) : undefined;
    const red = isHot(names[a], names[b]) ? MARK : undefined;
    if (a === b) {
      out.push(selfLoop(pa.x, pa.y, directed, tag, red));
      return;
    }
    const others = names.flatMap((name, c) => (c === a || c === b ? [] : [{ ...centre(c), r: nodeWidth(name) / 2 }]));
    const reciprocal = directed && pairsDrawn.has(`${b}|${a}`) ? RECIPROCAL_BEND : 0;
    out.push(bentEdge(pa.x, pa.y, pb.x, pb.y, reciprocal + avoidNodes(pa, pb, others), directed, tag, red,
      nodeWidth(names[a]) / 2, nodeWidth(names[b]) / 2));
  });
  names.forEach((name, k) => {
    const p = position(k);
    out.push(node(`g${k}`, p.x, p.y, name, marked.has(name) ? HIGHLIGHT : colour(colors[name]) ?? NODE_FILL));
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
 * RECTANGLE a dashed outline across the highlighted range as high as its lowest bar. `labels` writes a note over
 * a bar (`[[index, "buy"], …]`).
 */
export function bars(values: number[], highlight: number[] = [], fill: BarFill = 'NONE', labels = new Map<string, string>()): Skeleton[] {
  if (!values.length) return [];
  const heights = values.map((v) => Math.max(0, v));
  const max = Math.max(...heights, 1);
  const unit = Math.min(36, Math.max(8, 160 / max)); // tallest bar about 160px, small heights still visible
  const base = max * unit + (labels.size ? 22 : 0);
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
    const note = labels.get(String(k));
    // A note wider than its bar also clears the neighbours it spills over.
    const under = note && note.length * 7 > BAR ? Math.max(h, heights[k - 1] ?? 0, heights[k + 1] ?? 0) : h;
    if (note) out.push(text(k * BAR + BAR / 2 - note.length * 3.5, base - under * unit - 20, note, 13, MARK));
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

/** A readable step for axis ticks: about eight ticks over the span, fewer when their numbers would touch. */
function tickStep(span: number, unit = Infinity, widest = 0): number {
  const raw = Math.max(1, span / 8);
  const pow = 10 ** Math.floor(Math.log10(raw));
  let step = [1, 2, 5, 10].map((m) => m * pow).find((s) => s >= raw) ?? raw;
  while (step * unit < String(widest).length * 7 + 12) step *= 2;
  return step;
}

export interface IntervalRow { label?: string; intervals: number[][]; labels?: Value[] }

/**
 * Intervals as bars over a number line. Without rows the intervals are packed into lanes so overlapping ones never
 * share a lane (meeting rooms show as lanes); with rows (`[{"label":"A","intervals":[[0,2],[5,10]]}, …]`) each row
 * is one lane. `highlight` lists interval indexes (or `[row, index]` pairs with rows); `labels` writes text inside
 * each bar instead of its bounds (beside it when it doesn't fit, never over the next bar).
 */
export function intervals(rows: IntervalRow[], highlight: unknown[] = []): Skeleton[] {
  const all = rows.flatMap((r) => r.intervals).filter((iv) => iv.length >= 2);
  if (!all.length) return [];
  const min = Math.min(...all.map((iv) => iv[0]));
  const max = Math.max(...all.map((iv) => iv[1]));
  const span = Math.max(1, max - min);
  const unit = Math.min(48, 420 / span); // no lower bound: a span of 10^9 still fits
  const packed = rows.length === 1 && !rows[0].label;
  const left = rows.some((r) => r.label) ? Math.max(...rows.map((r) => (r.label ?? '').length)) * 8 + 14 : 0;
  const lane = 34;
  const hot = new Set(highlight.map((h) => (isList(h) ? h.join(',') : packed ? `0,${h}` : String(h))));
  const bars: { lane: number; key: string; x: number; w: number; tag: string; fits: boolean }[] = [];
  const laneEnds: number[] = [];
  rows.forEach((row, r) => row.intervals.forEach((iv, k) => {
    if (iv.length < 2) return;
    const x = left + (iv[0] - min) * unit;
    const w = Math.max(6, (iv[1] - iv[0]) * unit);
    const tag = row.labels?.[k] !== undefined ? label(row.labels[k] as Value) : `[${iv[0]},${iv[1]}]`;
    const fits = tag.length * 8 + 6 <= w;
    const end = x + w + (fits ? 0 : tag.length * 7 + 8);
    let n = r;
    if (packed) {
      n = laneEnds.findIndex((e) => e <= x + 0.5);
      if (n < 0) n = laneEnds.push(end) - 1;
      else laneEnds[n] = end;
    }
    bars.push({ lane: n, key: `${r},${k}`, x, w, tag, fits });
  }));
  const lanes = packed ? laneEnds.length : rows.length;
  const out: Skeleton[] = [];
  rows.forEach((row, r) => { if (row.label) out.push(text(0, r * lane + 7, row.label, 14)); });
  for (const bar of bars) {
    const y = bar.lane * lane;
    out.push({ type: 'rectangle', x: bar.x, y, width: bar.w, height: lane - 8, fillStyle: 'solid',
      backgroundColor: hot.has(bar.key) ? HIGHLIGHT : PALETTE.BLUE,
      ...(bar.fits ? { label: { text: bar.tag, fontSize: 14 } } : {}) });
    if (!bar.fits) out.push(text(bar.x + bar.w + 4, y + 6, bar.tag, 13));
  }
  const axis = lanes * lane + 6;
  out.push(line(left - 6, axis, left + span * unit + 6, axis));
  const step = tickStep(span, unit, Math.max(Math.abs(min), Math.abs(max)));
  for (let t = Math.ceil(min / step) * step; t <= max; t += step) {
    const x = left + (t - min) * unit;
    out.push(line(x, axis - 4, x, axis + 4));
    out.push(text(x - String(t).length * 4, axis + 8, String(t), 12));
  }
  return out;
}

/**
 * Points on a plane (`[[x, y], …]`, y up) or, when every point has one coordinate, on a number line. `edges`
 * joins points by index (a spanning tree, a square, a line); `highlight` lists indexes; `labels` replaces the
 * coordinates written beside each point.
 */
export function points(pts: number[][], highlight: number[] = [], edges: number[][] = [], labels: Value[] = []): Skeleton[] {
  if (!pts.length) return [];
  const flat = pts.every((p) => p.length === 1);
  const xs = pts.map((p) => p[0]);
  const ys = pts.map((p) => (flat ? 0 : p[1]));
  const [minX, maxX] = [Math.min(...xs, flat ? Infinity : 0), Math.max(...xs, flat ? -Infinity : 0)];
  const [minY, maxY] = [Math.min(...ys, 0), Math.max(...ys, 0)];
  const span = Math.max(1, maxX - minX, maxY - minY);
  const unit = Math.min(48, (flat ? 460 : 260) / span);
  const at = (x: number, y: number) => ({ x: (x - minX) * unit, y: (maxY - y) * unit });
  const hot = new Set(highlight);
  const out: Skeleton[] = [];
  const R = 7;
  // Axes (through the origin, which is always in view on a plane).
  const o = at(0, 0);
  if (flat) {
    out.push(line(-10, 0, (maxX - minX) * unit + 10, 0));
    const step = tickStep(maxX - minX, unit, Math.max(Math.abs(minX), Math.abs(maxX)));
    for (let t = Math.ceil(minX / step) * step; t <= maxX; t += step) {
      const p = at(t, 0);
      out.push(line(p.x, -4, p.x, 4));
      out.push(text(p.x - String(t).length * 4, 24, String(t), 12));
    }
  } else {
    out.push(arrow(-10, o.y, (maxX - minX) * unit + 16, o.y, true));
    out.push(arrow(o.x, (maxY - minY) * unit + 10, o.x, -16, true));
    out.push(text((maxX - minX) * unit + 18, o.y - 8, 'x', 13));
    out.push(text(o.x + 6, -22, 'y', 13));
  }
  for (const [a, b] of edges) {
    if (pts[a] && pts[b]) {
      const p = at(xs[a], ys[a]);
      const q = at(xs[b], ys[b]);
      out.push(line(p.x, p.y, q.x, q.y, MARK, 2));
    }
  }
  // On a number line, labels of close points go up a level instead of running into each other.
  const levelEnds: number[] = [];
  const order = [...pts.keys()].sort((a, b) => xs[a] - xs[b]);
  for (const k of order) {
    const p = at(xs[k], ys[k]);
    out.push({ type: 'ellipse', x: p.x - R, y: p.y - R, width: 2 * R, height: 2 * R, fillStyle: 'solid',
      backgroundColor: hot.has(k) ? MARK : '#1971c2', strokeColor: hot.has(k) ? MARK : '#1971c2' });
    const tag = labels[k] !== undefined && labels[k] !== null ? label(labels[k]) : flat ? '' : `(${xs[k]},${ys[k]})`;
    if (!tag) continue;
    if (flat) {
      const x = p.x - (tag.length * 7) / 2;
      let level = levelEnds.findIndex((e) => e + 4 <= x);
      if (level < 0) level = levelEnds.push(0) - 1;
      levelEnds[level] = x + tag.length * 7;
      out.push(text(x, p.y - 28 - level * 16, tag, 12, hot.has(k) ? MARK : MUTED));
    } else {
      out.push(text(p.x + R + 2, p.y - R - 12, tag, 12, hot.has(k) ? MARK : MUTED));
    }
  }
  return out;
}

/** Rows of a triangle (Pascal's triangle, a triangle of numbers), centred; `highlight` lists `[row, col]` cells. */
export function triangle(rows: Value[][], highlight: number[][] = []): Skeleton[] {
  const hot = new Set(highlight.map(([r, c]) => `${r},${c}`));
  const widest = Math.max(0, ...rows.map((r) => r.length));
  const out: Skeleton[] = [];
  rows.forEach((row, r) => row.forEach((v, c) => {
    const x = ((widest - row.length) * CELL) / 2 + c * CELL;
    out.push(cell(x, r * CELL, label(v), hot.has(`${r},${c}`) ? HIGHLIGHT : 'transparent'));
  }));
  return out;
}

interface NaryNode { label?: Value; mark?: boolean; note?: Value; children?: NaryNode[] }

/**
 * A tree with any number of children (a trie, a hierarchy), as nested `{"label", "mark", "note", "children"}`.
 * `mark` fills the node (the end of a word, an informed employee); `note` is a short text beside it.
 */
export function naryTree(root: NaryNode): Skeleton[] {
  interface Placed { n: NaryNode; depth: number; x: number; kids: Placed[] }
  let column = 0;
  const widths: number[] = [];
  const measure = (n: NaryNode): void => {
    widths.push(nodeWidth(label(n.label ?? '')));
    (isList(n.children) ? n.children : []).filter(isObj).forEach((c) => measure(c as NaryNode));
  };
  measure(root);
  const spacing = Math.max(...widths) + 12;
  const place = (n: NaryNode, depth: number): Placed => {
    const kids = (isList(n.children) ? n.children : []).filter(isObj).map((c) => place(c as NaryNode, depth + 1));
    const x = kids.length ? (kids[0].x + kids[kids.length - 1].x) / 2 : column++ * spacing;
    return { n, depth, x, kids };
  };
  const top = place(root, 0);
  const out: Skeleton[] = [];
  const nodes: Placed[] = [];
  const walk = (p: Placed) => {
    nodes.push(p);
    for (const k of p.kids) {
      out.push(edge(p.x + NODE / 2, p.depth * (NODE + 36) + NODE / 2, k.x + NODE / 2, k.depth * (NODE + 36) + NODE / 2, false,
        undefined, undefined, nodeWidth(label(p.n.label ?? '')) / 2, nodeWidth(label(k.n.label ?? '')) / 2));
      walk(k);
    }
  };
  walk(top);
  nodes.forEach((p, k) => {
    const y = p.depth * (NODE + 36);
    out.push(node(`n${k}`, p.x, y, label(p.n.label ?? ''), p.n.mark ? HIGHLIGHT : NODE_FILL));
    if (p.n.note !== undefined && p.n.note !== null) out.push(text(p.x + (NODE + nodeWidth(label(p.n.label ?? ''))) / 2 - 2, y - 14, label(p.n.note), 13, MARK));
  });
  return out;
}

/** The area skeletons cover, for placing panels. Texts are measured roughly from their length. */
function bounds(els: Skeleton[]): { x: number; y: number; w: number; h: number } {
  let [x1, y1, x2, y2] = [Infinity, Infinity, -Infinity, -Infinity];
  for (const e of els as Array<Data & { x: number; y: number }>) {
    let [ex1, ey1, ex2, ey2] = [e.x, e.y, e.x, e.y];
    if (e.type === 'text') {
      const size = Number(e.fontSize ?? 14);
      ex2 = e.x + String(e.text ?? '').length * size * 0.6;
      ey2 = e.y + size * 1.3;
    } else if (isList(e.points)) {
      for (const p of e.points as number[][]) {
        ex1 = Math.min(ex1, e.x + p[0]); ex2 = Math.max(ex2, e.x + p[0]);
        ey1 = Math.min(ey1, e.y + p[1]); ey2 = Math.max(ey2, e.y + p[1]);
      }
    } else {
      ex2 = e.x + Number(e.width ?? 0);
      ey2 = e.y + Number(e.height ?? 0);
    }
    x1 = Math.min(x1, ex1); y1 = Math.min(y1, ey1); x2 = Math.max(x2, ex2); y2 = Math.max(y2, ey2);
  }
  return Number.isFinite(x1) ? { x: x1, y: y1, w: x2 - x1, h: y2 - y1 } : { x: 0, y: 0, w: 0, h: 0 };
}

function shift(els: Skeleton[], dx: number, dy: number, prefix: string): Skeleton[] {
  return els.map((e) => {
    const s = e as Skeleton & { x: number; y: number; id?: string };
    return { ...s, x: s.x + dx, y: s.y + dy, ...(s.id ? { id: prefix + s.id } : {}) } as Skeleton;
  });
}

/**
 * Several drawings in one example: `{"panels":[{"caption":"Before", …kind's data…}, …], "arrow":true}`. A panel may
 * name its own `kind` (a tree flattened into a list). Placed side by side, or stacked when the panels are wide and
 * short (lists, arrays), with an arrow between them when `arrow` is true (before → after).
 */
function panelSkeletons(kind: DiagramKind, data: Data): Skeleton[] | null {
  const drawn = (data.panels as unknown[]).filter(isObj).map((p) => {
    const { caption, kind: own, ...rest } = p;
    const k = (typeof own === 'string' ? own : kind) as DiagramKind;
    let els = k === 'NONE' ? null : diagramSkeletons({ kind: k, data: JSON.stringify(rest) });
    // An empty tree among other panels (everything trimmed away) still says so.
    if (!els && k === 'BINARY_TREE' && (!isList(rest.values) || !rest.values.length || rest.values[0] === null)) els = [text(0, 0, 'null (empty tree)', 16)];
    return { caption: typeof caption === 'string' ? caption : '', els };
  }).filter((p): p is { caption: string; els: Skeleton[] } => !!p.els);
  if (!drawn.length) return null;
  const boxes = drawn.map((p) => bounds(p.els));
  const gap = data.arrow === true ? 90 : 50;
  const across = boxes.reduce((s, b) => s + b.w, 0) + gap * (boxes.length - 1);
  const tall = Math.max(...boxes.map((b) => b.h));
  const down = boxes.reduce((s, b) => s + b.h + 30, 0) + (gap - 30) * (boxes.length - 1);
  const wide = Math.max(...boxes.map((b) => b.w));
  // Pick the arrangement whose shape is nearer a landscape picture.
  const stacked = Math.abs(Math.log(wide / down / 1.6)) < Math.abs(Math.log(across / (tall + 30) / 1.6));
  const out: Skeleton[] = [];
  let cursor = 0;
  drawn.forEach((p, k) => {
    const b = boxes[k];
    const [dx, dy] = stacked ? [-b.x, cursor - b.y + 26] : [cursor - b.x, 26 - b.y];
    if (p.caption) out.push(text(dx + b.x, dy + b.y - 26, p.caption, 15, '#495057'));
    out.push(...shift(p.els, dx, dy, `p${k}`));
    if (k + 1 < drawn.length && data.arrow === true) {
      out.push(stacked
        ? arrow(30, cursor + 26 + b.h + 10, 30, cursor + 26 + b.h + gap - 10, true)
        : arrow(cursor + b.w + 20, 26 + tall / 2, cursor + b.w + gap - 20, 26 + tall / 2, true));
    }
    cursor += stacked ? b.h + 26 + gap : b.w + gap;
  });
  return out;
}

/** The skeletons for a diagram, or null when there is nothing (readable) to draw. */
export function diagramSkeletons(diagram: Diagram | null | undefined): Skeleton[] | null {
  if (!diagram || diagram.kind === 'NONE' || !diagram.data?.trim()) return null;
  let data: unknown;
  try {
    data = JSON.parse(diagram.data);
  } catch {
    return null;
  }
  const obj = (isObj(data) ? data : {}) as Data;
  if (isList(obj.panels)) {
    const out = panelSkeletons(diagram.kind, obj);
    return out && out.length ? out : null;
  }
  const values = (isList(data) ? data : isList(obj.values) ? obj.values : null) as Value[] | null;
  const highlight = numbers(obj.highlight);
  let out: Skeleton[] | null = null;
  switch (diagram.kind) {
    case 'BINARY_TREE':
      out = values ? binaryTree(values, highlight, labelMap(obj.labels), obj.path === true) : null;
      break;
    case 'LINKED_LIST':
      out = values ? linkedList(values, typeof obj.cycleTo === 'number' ? obj.cycleTo : -1, highlight) : null;
      break;
    case 'ARRAY':
      out = values ? array(values, { highlight, pointers: isList(obj.pointers) ? obj.pointers.filter(isList) as Value[][] : [], ranges: isList(obj.ranges) ? obj.ranges.filter(isList) as Value[][] : [] }) : null;
      break;
    case 'GRID': {
      const cells = isList(data) ? data : obj.cells;
      out = isList(cells) && cells.every(isList)
        ? grid(cells as Value[][], {
          highlight: pairs(obj.highlight), fills: isObj(obj.fills) ? obj.fills : {}, path: pairs(obj.path),
          boxes: typeof obj.boxes === 'number' ? obj.boxes : 0,
          columnLabels: isList(obj.columnLabels) ? obj.columnLabels as Value[] : undefined,
          rowLabels: isList(obj.rowLabels) ? obj.rowLabels as Value[] : undefined,
        }) : null;
      break;
    }
    case 'GRAPH':
      out = isList(obj.nodes) || isList(obj.edges)
        ? graph(isList(obj.nodes) ? obj.nodes as Value[] : [], isList(obj.edges) ? (obj.edges as Value[][]).filter(isList) : [],
          obj.directed === true, {
            highlight: isList(obj.highlight) ? obj.highlight as Value[] : [], colors: isObj(obj.colors) ? obj.colors : {},
            highlightEdges: isList(obj.highlightEdges) ? (obj.highlightEdges as Value[][]).filter(isList) : [],
            layout: typeof obj.layout === 'string' ? obj.layout : undefined,
          })
        : null;
      break;
    case 'BARS': {
      const heights = values?.map(Number);
      const fill = (['WATER', 'CONTAINER', 'RECTANGLE'] as const).find((f) => f === obj.fill) ?? 'NONE';
      out = heights && heights.every(Number.isFinite) ? bars(heights, highlight, fill, labelMap(obj.labels)) : null;
      break;
    }
    case 'INTERVALS': {
      const rows: IntervalRow[] | null = isList(obj.rows)
        ? obj.rows.filter(isObj).map((r) => ({ label: typeof r.label === 'string' ? r.label : undefined, intervals: pairs(r.intervals),
          labels: isList(r.labels) ? r.labels as Value[] : undefined }))
        : isList(obj.intervals) ? [{ intervals: pairs(obj.intervals), labels: isList(obj.labels) ? obj.labels as Value[] : undefined }] : null;
      out = rows ? intervals(rows, isList(obj.highlight) ? obj.highlight : []) : null;
      break;
    }
    case 'POINTS':
      out = isList(obj.points) ? points(pairs(obj.points), highlight, pairs(obj.edges), isList(obj.labels) ? obj.labels as Value[] : []) : null;
      break;
    case 'TRIANGLE': {
      const rows = isList(data) ? data : obj.rows;
      out = isList(rows) && rows.every(isList) ? triangle(rows as Value[][], pairs(obj.highlight)) : null;
      break;
    }
    case 'NARY_TREE':
      out = isObj(obj.root) ? naryTree(obj.root as NaryNode) : null;
      break;
  }
  return out && out.length ? out : null;
}
