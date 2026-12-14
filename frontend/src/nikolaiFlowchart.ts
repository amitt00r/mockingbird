import {
  captionLines, NEW_DIAGRAM_GAP, routeEdge, spreadPorts, TITLE_SPACE,
  type Bounds, type DiagramPlan, type NodeShape, type PlannedEdge, type PlannedNode, type Point, type RoutePreference,
} from './nikolaiDiagram';
import type { FlowShape, NikolaiFlowchart } from './types';

/**
 * Lays out Nikolai's flowchart (`draw_flowchart`) by itself, as a flowchart is drawn on a whiteboard: each node one
 * rank below the furthest node leading to it (arrows back to an earlier node are loops and don't count), the main
 * path straight down (or right), a node's second and third arrows to the side (right, then left), and loops routed
 * round the outside. The result is the same `DiagramPlan` an architecture drawing makes, so `nikolaiRender.renderStep`
 * draws it (flowchart shapes included) and `nikolaiBoard.ts` plays it step by step.
 */

const CHAR = 8.6;
const LINE = 20;
/** Space between neighbouring nodes, across and along the flow. */
const GAP_ACROSS = 90;
const GAP_ALONG = 70;

/** A node's size by shape, from its wrapped label. */
export function flowNodeSize(shape: FlowShape, label: string): { w: number; h: number } {
  const lines = captionLines(label);
  const widest = Math.max(...lines.map((l) => l.length)) * CHAR;
  const tall = lines.length * LINE;
  switch (shape) {
    case 'terminal':
      return { w: Math.min(240, Math.max(130, widest + 60)), h: Math.max(56, tall + 30) };
    case 'decision':
      // Text in a diamond only has its middle: half again as wide and tall.
      return { w: Math.min(300, Math.max(160, widest * 1.6 + 40)), h: Math.max(100, tall * 1.8 + 40) };
    case 'io':
      return { w: Math.min(270, Math.max(170, widest + 70)), h: Math.max(60, tall + 30) };
    case 'data':
      return { w: Math.min(240, Math.max(140, widest + 40)), h: Math.max(76, tall + 50) };
    default:
      return { w: Math.min(250, Math.max(150, widest + (shape === 'subprocess' ? 60 : 40))), h: Math.max(60, tall + 30) };
  }
}

/** Where the k-th arrow out of a node goes across the flow: straight on, then right, then left, and so on. */
const offset = (k: number) => (k === 0 ? 0 : k % 2 === 1 ? (k + 1) / 2 : -k / 2);

export function planFlowchart(chart: NikolaiFlowchart, bounds: Bounds | null): DiagramPlan {
  const origin = { x: bounds ? bounds.maxX + NEW_DIAGRAM_GAP : 0, y: bounds ? bounds.minY + TITLE_SPACE : 0 };
  const across = chart.direction === 'right' ? 'y' : 'x';

  const nodes = new Map<string, { id: string; label: string; shape: FlowShape; step: number }>();
  chart.steps.forEach((s, step) => (s.nodes ?? []).forEach((n) => {
    if (!nodes.has(n.id)) nodes.set(n.id, { id: n.id, label: n.label, shape: n.shape ?? 'process', step });
  }));
  const edges = chart.steps.flatMap((s, step) => (s.edges ?? [])
    .filter((e) => nodes.has(e.from) && nodes.has(e.to) && e.from !== e.to).map((e) => ({ ...e, step })));
  const ids = [...nodes.keys()];
  const outs = new Map(ids.map((id) => [id, edges.filter((e) => e.from === id)]));

  // Loops: arrows back to a node on the current path, found depth-first from the starts in drawing order.
  const back = new Set<(typeof edges)[number]>();
  const state = new Map<string, 'open' | 'done'>();
  const visit = (id: string) => {
    state.set(id, 'open');
    for (const e of outs.get(id)!) {
      if (state.get(e.to) === 'open') back.add(e);
      else if (!state.has(e.to)) visit(e.to);
    }
    state.set(id, 'done');
  };
  const starts = ids.filter((id) => !edges.some((e) => e.to === id));
  for (const id of [...starts, ...ids]) if (!state.has(id)) visit(id);
  const forward = edges.filter((e) => !back.has(e));

  // Rank: one below the furthest node leading to it.
  const rank = new Map(ids.map((id) => [id, 0]));
  for (let pass = 0; pass < ids.length; pass++) {
    let moved = false;
    for (const e of forward) {
      if (rank.get(e.to)! < rank.get(e.from)! + 1) {
        rank.set(e.to, rank.get(e.from)! + 1);
        moved = true;
      }
    }
    if (!moved) break;
  }

  // Column (across the flow): where the first arrow into it puts it, else the nearest free one in its rank.
  const column = new Map<string, number>();
  const taken = new Set<string>();
  const order = [...ids].sort((x, y) => rank.get(x)! - rank.get(y)! || ids.indexOf(x) - ids.indexOf(y));
  for (const id of order) {
    const into = forward.find((e) => e.to === id && column.has(e.from));
    const wanted = into
      ? column.get(into.from)! + offset(outs.get(into.from)!.filter((e) => !back.has(e)).indexOf(into))
      : 0;
    const r = rank.get(id)!;
    let col = wanted;
    for (let d = 1; taken.has(`${r},${col}`); d++) col = wanted + offset(d);
    taken.add(`${r},${col}`);
    column.set(id, col);
  }
  const minCol = Math.min(...column.values());

  const sizes = new Map(ids.map((id) => [id, flowNodeSize(nodes.get(id)!.shape, nodes.get(id)!.label)]));
  const widest = Math.max(...[...sizes.values()].map((s) => s.w));
  const tallest = Math.max(...[...sizes.values()].map((s) => s.h));
  // Along the flow, cells are as long as the longest node; across it, as wide as the widest.
  const cell = across === 'x'
    ? { across: widest + GAP_ACROSS, along: tallest + GAP_ALONG }
    : { across: tallest + GAP_ALONG, along: widest + GAP_ACROSS };

  const placed = new Map<string, PlannedNode>();
  for (const id of ids) {
    const n = nodes.get(id)!;
    const { w, h } = sizes.get(id)!;
    const a = (column.get(id)! - minCol) * cell.across + cell.across / 2;
    const l = rank.get(id)! * cell.along + cell.along / 2;
    const cx = origin.x + (across === 'x' ? a : l);
    const cy = origin.y + (across === 'x' ? l : a);
    const shape: NodeShape = n.shape === 'process' ? 'box' : n.shape;
    placed.set(id, {
      id, label: n.label, kind: { shape }, cx, cy,
      box: { minX: cx - w / 2, minY: cy - h / 2, maxX: cx + w / 2, maxY: cy + h / 2 },
      grid: { col: column.get(id)! - minCol, row: rank.get(id)!, ox: origin.x, oy: origin.y },
    });
  }

  // Routes: straight on where possible, a side branch leaving the node's side, a loop round the outside.
  const boxes = new Map([...placed].map(([id, n]) => [id, n.box]));
  const lanes = { used: 0 };
  const planned = new Map<(typeof edges)[number], PlannedEdge>();
  for (const e of edges) {
    const k = outs.get(e.from)!.filter((x) => !back.has(x)).indexOf(e);
    const prefer: RoutePreference | undefined = back.has(e) ? 'detour'
      : k > 0 ? (across === 'x' ? 'horizontal-first' : 'vertical-first') : undefined;
    const obstacles = [...boxes].filter(([id]) => id !== e.from && id !== e.to).map(([, b]) => b);
    const points: Point[] = routeEdge(boxes.get(e.from)!, boxes.get(e.to)!, obstacles, 0, lanes, prefer);
    planned.set(e, { from: e.from, to: e.to, label: e.label, dashed: null, both: null, points, text: e.label?.trim() || null });
  }
  // Arrows sharing a side of a box spread out; diamonds, ovals and slanted shapes keep theirs at the middle.
  const square = new Map([...boxes].filter(([id]) => ['process', 'subprocess'].includes(nodes.get(id)!.shape)));
  spreadPorts([...planned.values()], square);

  const all = [...placed.values()];
  const middle = (Math.min(...all.map((n) => n.box.minX)) + Math.max(...all.map((n) => n.box.maxX))) / 2;
  return {
    title: chart.title ? { text: chart.title, x: middle, y: origin.y - TITLE_SPACE + 10 } : null,
    steps: chart.steps.map((s, step) => ({
      say: s.say,
      nodes: all.filter((n) => nodes.get(n.id)!.step === step),
      edges: edges.filter((e) => e.step === step).map((e) => planned.get(e)!),
      groups: [],
    })),
  };
}
