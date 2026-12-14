import { convertToExcalidrawElements } from '@excalidraw/excalidraw';
import type { ExcalidrawElementSkeleton } from '@excalidraw/excalidraw/data/transform';
import type { ExcalidrawElement } from '@excalidraw/excalidraw/element/types';
import type { BinaryFileData } from '@excalidraw/excalidraw/types';
import { iconFile, iconTemplate, instantiate, newId, STROKE, type CloudIcon } from './components/boardIcons';
import { CORE_ICONS } from './components/coreIcons';
import { BOARD_FONT } from './components/whiteboardLibrary';
import { captionLines, type Bounds, type NodeShape, type PlannedNode, type PlannedStep, type Point } from './nikolaiDiagram';
import { ACT_W, type SeqShape } from './nikolaiSequence';
import type { ParticipantKind } from './types';

/**
 * Turns a laid-out step of Nikolai's drawing (nikolaiDiagram.ts) into Excalidraw elements, in a clean diagram style
 * (straight lines, no sketchiness): Core icons placed the way the component palette places them (boardIcons.ts), other
 * nodes as labelled shapes, arrows along their planned horizontal/vertical routes with their flow numbers, bound to
 * both ends (so they follow when a node is moved), and tinted boundaries behind their nodes. Every node's body covers
 * the node with its caption and carries `customData.nikolaiId`,
 * which the outline reports. Part of the lazily loaded editor chunk.
 */

const GROUP_PADDING = 26;
/** Room above a boundary's nodes for its name. */
const GROUP_LABEL_SPACE = 26;
/** Arrows and lines: dark grey, a little lighter than text, so the components stand out. */
const LINE = '#495057';
/** Boundary tints (fill, border, name), picked by the boundary's name so a redraw keeps its colours. */
const TINTS = [
  ['#e7f5ff', '#74c0fc', '#1971c2'], ['#ebfbee', '#8ce99a', '#2f9e44'], ['#fff9db', '#ffd43b', '#e67700'],
  ['#f3f0ff', '#b197fc', '#6741d9'], ['#e3fafc', '#66d9e8', '#0c8599'], ['#fff5f5', '#ffa8a8', '#e03131'],
] as const;
const tint = (name: string) => TINTS[[...name].reduce((h, c) => (h * 31 + c.charCodeAt(0)) >>> 0, 7) % TINTS.length];

const coreIcons = new Map(CORE_ICONS.flatMap(({ category, icons }) =>
  icons.map(([name, file]): [string, CloudIcon] => [name, { provider: 'Core', category, name, file }])));

/** The Core icon names Nikolai can draw. */
export const iconNames = () => [...coreIcons.keys()];

type Element = ExcalidrawElement;
const nikolaiId = (e: Element) => (typeof e.customData?.nikolaiId === 'string' ? e.customData.nikolaiId as string : null);
const isIconBody = (e: Element) => !!e.customData?.component && e.groupIds.length > 0 && e.opacity === 0;

/** The box around everything on the board, or null when it is empty. */
export function contentBounds(elements: readonly Element[]): Bounds | null {
  const live = elements.filter((e) => !e.isDeleted);
  if (!live.length) return null;
  return {
    minX: Math.min(...live.map((e) => e.x)), minY: Math.min(...live.map((e) => e.y)),
    maxX: Math.max(...live.map((e) => e.x + e.width)), maxY: Math.max(...live.map((e) => e.y + e.height)),
  };
}

const boxOf = (e: Element): Bounds => ({ minX: e.x, minY: e.y, maxX: e.x + e.width, maxY: e.y + e.height });

/** A node's elements: an icon (image, invisible body, caption) or a labelled shape; the body carries the ids. */
async function nodeElements(node: PlannedNode): Promise<{ elements: Element[]; file?: BinaryFileData }> {
  const data = { nikolaiId: node.id };
  if ('icon' in node.kind) {
    const icon = coreIcons.get(node.kind.icon);
    if (icon) {
      const [file, placed] = await Promise.all([
        iconFile(icon).catch(() => undefined),
        Promise.resolve(instantiate(iconTemplate(icon, node.label), node.cx, node.cy)),
      ]);
      // The body (what arrows bind to) covers the caption too, so arrows stop short of it instead of crossing it.
      const { box } = node;
      const elements = placed.map((e) => (e.customData?.component
        ? { ...e, x: box.minX, y: box.minY, width: box.maxX - box.minX, height: box.maxY - box.minY, customData: { ...e.customData, ...data } }
        : e));
      return { elements, file };
    }
  }
  const shape = 'shape' in node.kind ? node.kind.shape : 'box';
  return { elements: shapeElements(shape, node.box, node.label, data) };
}

/** Fill and border of each plain shape. */
const SHAPE_COLOURS: Record<NodeShape, readonly [string, string]> = {
  box: ['#e7f5ff', '#1971c2'], subprocess: ['#e7f5ff', '#1971c2'], note: ['#fff9db', '#f08c00'],
  decision: ['#f8f0fc', '#9c36b5'], terminal: ['#ebfbee', '#2f9e44'], io: ['#fff4e6', '#e8590c'], data: ['#e6fcf5', '#0c8599'],
};

const BASE = { strokeWidth: 1.5, roughness: 0, fillStyle: 'solid' as const };
const convert = (skeletons: ExcalidrawElementSkeleton[]) => convertToExcalidrawElements(skeletons, { regenerateIds: true }) as Element[];

/** Text centred on (cx, cy). */
function centredText(text: string, cx: number, cy: number, fontSize = 16, color: string = STROKE): Element {
  const [t] = convert([{ type: 'text', x: cx, y: cy, text, fontSize, fontFamily: BOARD_FONT, strokeColor: color, textAlign: 'center' }]);
  return { ...t, x: cx - t.width / 2, y: cy - t.height / 2 } as Element;
}

/** A closed outline through `points` (board coordinates), filled. */
function polygon(points: Point[], stroke: string, fill: string, extra: Partial<Element> = {}): Element {
  const [x0, y0] = points[0];
  const local = [...points, points[0]].map(([x, y]) => [x - x0, y - y0] as [number, number]);
  const xs = local.map((p) => p[0]);
  const ys = local.map((p) => p[1]);
  const [line] = convert([{
    type: 'line', x: x0, y: y0, points: local, width: Math.max(...xs) - Math.min(...xs), height: Math.max(...ys) - Math.min(...ys),
    strokeColor: stroke, backgroundColor: fill, ...BASE, roundness: null,
  }]);
  return { ...line, ...extra } as Element;
}

/** An open line through `points` (board coordinates). */
function polyline(points: Point[], stroke: string, dashed = false, width = 1.5): Element {
  const [x0, y0] = points[0];
  const local = points.map(([x, y]) => [x - x0, y - y0] as [number, number]);
  const xs = local.map((p) => p[0]);
  const ys = local.map((p) => p[1]);
  const [line] = convert([{
    type: 'line', x: x0, y: y0, points: local, width: Math.max(...xs) - Math.min(...xs), height: Math.max(...ys) - Math.min(...ys),
    strokeColor: stroke, backgroundColor: 'transparent', strokeWidth: width, roughness: 0, roundness: null,
    strokeStyle: dashed ? 'dashed' : 'solid',
  }]);
  return line;
}

/** Points along an ellipse's arc, from angle `a0` to `a1` (radians, clockwise from the right). */
function arc(cx: number, cy: number, rx: number, ry: number, a0: number, a1: number, n = 14): Point[] {
  return Array.from({ length: n + 1 }, (_, i) => {
    const a = a0 + ((a1 - a0) * i) / n;
    return [cx + rx * Math.cos(a), cy + ry * Math.sin(a)] as Point;
  });
}

/** A cylinder (a database) filling `box`: the body with its rounded bottom, and the top as an ellipse over it. */
function cylinder(box: Bounds, stroke: string, fill: string): Element[] {
  const rx = (box.maxX - box.minX) / 2;
  const cx = box.minX + rx;
  const ry = 9;
  const top = box.minY + ry;
  const bottom = box.maxY - ry;
  // Down the left side, round the front of the bottom, up the right side, back along the front of the top.
  const body = polygon([...arc(cx, bottom, rx, ry, Math.PI, 0), ...arc(cx, top, rx, ry, 0, Math.PI)], stroke, fill);
  const [lid] = convert([{
    type: 'ellipse', x: box.minX, y: box.minY, width: rx * 2, height: ry * 2, strokeColor: stroke, backgroundColor: fill, ...BASE,
  }]);
  return [body, lid];
}

/**
 * A plain shape filling `box` with its label; `data` goes on the element arrows bind to. Shapes Excalidraw has
 * (rectangle, ellipse, diamond) carry their label; the others (a parallelogram, a cylinder) are lines, which arrows
 * can't bind to, so an invisible filled rectangle over them is the body, grouped with them, as icons are placed.
 */
export function shapeElements(shape: NodeShape, box: Bounds, label: string, data: Record<string, unknown> = {}): Element[] {
  const [fill, border] = SHAPE_COLOURS[shape];
  const x = box.minX;
  const y = box.minY;
  const width = box.maxX - box.minX;
  const height = box.maxY - box.minY;
  const text = { text: label, fontSize: 16, fontFamily: BOARD_FONT, strokeColor: STROKE };
  if (shape === 'box' || shape === 'note' || shape === 'decision' || shape === 'terminal' || shape === 'subprocess') {
    const body = convert([{
      type: shape === 'decision' ? 'diamond' : shape === 'terminal' ? 'ellipse' : 'rectangle', x, y, width, height,
      strokeColor: border, backgroundColor: fill, ...BASE, roundness: shape === 'decision' || shape === 'terminal' ? null : { type: 3 },
      label: text, customData: data,
    }]);
    if (shape !== 'subprocess') return body;
    // A predefined process: a bar inside each end.
    const group = newId();
    const bars = [x + 12, x + width - 12].map((bx) => polyline([[bx, y], [bx, y + height]], border));
    return [...body, ...bars].map((e) => ({ ...e, groupIds: [group] }) as Element);
  }
  const group = newId();
  const drawn = shape === 'io'
    ? [polygon([[x + 18, y], [x + width, y], [x + width - 18, y + height], [x, y + height]], border, fill)]
    : cylinder(box, border, fill);
  const [hit] = convert([{
    type: 'rectangle', x, y, width, height, strokeColor: 'transparent', backgroundColor: '#ffffff', ...BASE, roundness: null,
    customData: data,
  }]);
  // Not a container, so the label is wrapped here, as the layout measured it.
  const caption = centredText(captionLines(label).join('\n'), x + width / 2, y + height / 2 + (shape === 'data' ? 6 : 0));
  return [...drawn, { ...hit, opacity: 0 } as Element, caption].map((e) => ({ ...e, groupIds: [group] }) as Element);
}

export interface RenderedStep {
  /** New elements to put on top. */
  nodes: Element[];
  /** Arrows (and their labels) to add after the nodes. */
  arrows: Element[];
  /** Boundaries to put underneath everything. */
  groups: Element[];
  /** Existing elements changed by binding arrows to them (same ids). */
  updated: Element[];
  files: BinaryFileData[];
}

/** One step's elements, given the board as it is before the step. */
export async function renderStep(step: PlannedStep, board: readonly Element[]): Promise<RenderedStep> {
  const made = await Promise.all(step.nodes.map(nodeElements));
  const nodes = made.flatMap((m) => m.elements);
  const files = made.flatMap((m) => (m.file ? [m.file] : []));

  // Node bodies by Nikolai id: new ones, else this drawing's earlier steps' (`board` is only those).
  const all = [...board.filter((e) => !e.isDeleted), ...nodes];
  const body = new Map<string, Element>();
  for (const e of all) if (nikolaiId(e)) body.set(nikolaiId(e)!, e);
  // A boundary goes round each node with its caption (older icon bodies cover only the icon).
  const extent = (e: Element): Bounds => {
    const box = boxOf(e);
    return isIconBody(e) && e.height <= e.width + 1 ? { ...box, maxY: box.maxY + 48 } : box;
  };

  const updated = new Map<string, Element>();
  const current = (e: Element) => updated.get(e.id) ?? nodes.find((n) => n.id === e.id) ?? e;
  const arrows: Element[] = [];
  for (const edge of step.edges) {
    const from = body.get(edge.from);
    const to = body.get(edge.to);
    if (!from || !to) continue;
    const [x0, y0] = edge.points[0];
    const points = edge.points.map(([x, y]) => [x - x0, y - y0] as [number, number]);
    const xs = points.map((p) => p[0]);
    const ys = points.map((p) => p[1]);
    const [arrow, ...label] = convertToExcalidrawElements([{
      type: 'arrow', x: x0, y: y0, width: Math.max(...xs) - Math.min(...xs), height: Math.max(...ys) - Math.min(...ys),
      points, strokeColor: LINE, strokeWidth: 2, roughness: 0, roundness: null,
      strokeStyle: edge.dashed ? 'dashed' : 'solid', startArrowhead: edge.both ? 'triangle' : null, endArrowhead: 'triangle',
      ...(edge.text ? { label: { text: edge.text, fontSize: 14, fontFamily: BOARD_FONT, strokeColor: STROKE } } : {}),
    }], { regenerateIds: true }) as Element[];
    arrows.push({
      ...arrow,
      startBinding: { elementId: from.id, focus: 0, gap: 6 },
      endBinding: { elementId: to.id, focus: 0, gap: 6 },
    } as Element, ...label);
    for (const end of [from, to]) {
      const target = current(end);
      const bound = { ...target, boundElements: [...(target.boundElements ?? []), { id: arrow.id, type: 'arrow' as const }] };
      if (nodes.some((n) => n.id === target.id)) nodes.splice(nodes.findIndex((n) => n.id === target.id), 1, bound);
      else updated.set(target.id, bound);
    }
  }

  const groups = step.groups.flatMap((g) => {
    const members = g.nodes.map((id) => body.get(id)).filter((e): e is Element => !!e).map(extent);
    if (!members.length) return [];
    const minX = Math.min(...members.map((b) => b.minX)) - GROUP_PADDING;
    const minY = Math.min(...members.map((b) => b.minY)) - GROUP_PADDING - GROUP_LABEL_SPACE;
    const maxX = Math.max(...members.map((b) => b.maxX)) + GROUP_PADDING;
    const maxY = Math.max(...members.map((b) => b.maxY)) + GROUP_PADDING;
    const [fill, border, ink] = tint(g.label);
    const [rect, ...label] = convertToExcalidrawElements([{
      type: 'rectangle', x: minX, y: minY, width: maxX - minX, height: maxY - minY, strokeColor: border,
      backgroundColor: fill, fillStyle: 'solid', strokeStyle: 'solid', strokeWidth: 1.5, roughness: 0, roundness: { type: 3 },
      label: { text: g.label, fontSize: 16, fontFamily: BOARD_FONT, strokeColor: ink, textAlign: 'left', verticalAlign: 'top' },
    }], { regenerateIds: true }) as Element[];
    // Translucent, so nested or overlapping boundaries all show, whichever was drawn first; the name stays solid.
    return [{ ...rect, opacity: 60 } as Element, ...label];
  });

  return { nodes, arrows, groups, updated: [...updated.values()], files };
}

/** The diagram's title, centred above it (`x` is the middle). */
export function titleElements(title: { text: string; x: number; y: number }): Element[] {
  const [text] = convertToExcalidrawElements([{
    type: 'text', x: title.x, y: title.y, text: title.text, fontSize: 28, fontFamily: BOARD_FONT, strokeColor: STROKE,
    textAlign: 'center',
  }], { regenerateIds: true }) as Element[];
  return [{ ...text, x: title.x - text.width / 2 } as Element];
}

/** Text starting at `x`, centred on the line `cy`. */
function leftText(text: string, x: number, cy: number, fontSize = 14, color: string = STROKE): Element {
  const [t] = convert([{ type: 'text', x, y: cy, text, fontSize, fontFamily: BOARD_FONT, strokeColor: color, textAlign: 'left' }]);
  return { ...t, y: cy - t.height / 2 } as Element;
}

const LIFELINE = '#adb5bd';
const FRAME = '#868e96';
/** A participant's head by kind: fill and border (an actor is a stick figure in ink). */
const HEAD_COLOURS: Record<Exclude<ParticipantKind, 'actor'>, readonly [string, string]> = {
  service: ['#e7f5ff', '#1971c2'], database: ['#e6fcf5', '#0c8599'], queue: ['#fff4e6', '#e8590c'], external: ['#f8f9fa', '#868e96'],
};

/** A participant's head (or its copy at the bottom), grouped so it moves as one. */
function headElements(shape: Extract<SeqShape, { type: 'head' }>): Element[] {
  const { box, kind, lines } = shape;
  const cx = (box.minX + box.maxX) / 2;
  const label = lines.join('\n');
  let parts: Element[];
  if (kind === 'actor') {
    const top = box.minY;
    const [head] = convert([{ type: 'ellipse', x: cx - 9, y: top, width: 18, height: 18, strokeColor: STROKE, backgroundColor: '#ffffff', ...BASE, strokeWidth: 2 }]);
    parts = [
      head,
      polyline([[cx, top + 18], [cx, top + 38]], STROKE, false, 2),
      polyline([[cx - 15, top + 26], [cx + 15, top + 26]], STROKE, false, 2),
      polyline([[cx - 13, top + 56], [cx, top + 38], [cx + 13, top + 56]], STROKE, false, 2),
      centredText(label, cx, top + 62 + (lines.length * 20) / 2),
    ];
  } else {
    const [fill, border] = HEAD_COLOURS[kind];
    const width = box.maxX - box.minX;
    const height = box.maxY - box.minY;
    if (kind === 'database') {
      parts = [...cylinder(box, border, fill), centredText(label, cx, box.minY + height / 2 + 7)];
    } else {
      const [rect] = convert([{
        type: 'rectangle', x: box.minX, y: box.minY, width, height, strokeColor: border, backgroundColor: fill, ...BASE,
        roundness: { type: 3 }, strokeStyle: kind === 'external' ? 'dashed' : 'solid',
      }]);
      parts = [rect, centredText(label, cx - (kind === 'queue' ? 8 : 0), box.minY + height / 2)];
      if (kind === 'queue') {
        // Message slots at its right end.
        for (const dx of [10, 17, 24]) parts.push(polyline([[box.maxX - dx, box.minY + 12], [box.maxX - dx, box.maxY - 12]], border));
      }
    }
  }
  const group = newId();
  return parts.map((e) => ({ ...e, groupIds: [group] }) as Element);
}

/** A message: its arrow (solid with a filled head for a call, open head for async, dashed for a reply) and label. */
function messageElements(shape: Extract<SeqShape, { type: 'message' }>): Element[] {
  const [x0, y0] = shape.points[0];
  const points = shape.points.map(([x, y]) => [x - x0, y - y0] as [number, number]);
  const xs = points.map((p) => p[0]);
  const ys = points.map((p) => p[1]);
  const [arrow] = convert([{
    type: 'arrow', x: x0, y: y0, points, width: Math.max(...xs) - Math.min(...xs), height: Math.max(...ys) - Math.min(...ys),
    strokeColor: LINE, strokeWidth: 1.5, roughness: 0, roundness: null, strokeStyle: shape.style === 'reply' ? 'dashed' : 'solid',
    startArrowhead: null, endArrowhead: shape.style === 'call' ? 'triangle' : 'arrow',
  }]);
  const label = shape.self ? leftText(shape.text, shape.textAt.x, shape.textAt.y) : centredText(shape.text, shape.textAt.x, shape.textAt.y, 14);
  return [arrow, label];
}

/** A combined fragment: its frame, the tab with its kind, its condition, and a dashed line before each further section. */
function fragmentElements(shape: Extract<SeqShape, { type: 'fragment' }>): Element[] {
  const { box } = shape;
  const tabW = shape.kind.length * 8.6 + 26;
  const tabH = 24;
  const [frame] = convert([{
    type: 'rectangle', x: box.minX, y: box.minY, width: box.maxX - box.minX, height: box.maxY - box.minY,
    strokeColor: FRAME, backgroundColor: 'transparent', ...BASE, roundness: null,
  }]);
  const elements: Element[] = [
    frame,
    polygon([[box.minX, box.minY], [box.minX + tabW, box.minY], [box.minX + tabW, box.minY + tabH - 8], [box.minX + tabW - 8, box.minY + tabH], [box.minX, box.minY + tabH]], FRAME, '#f1f3f5'),
    centredText(shape.kind, box.minX + tabW / 2 - 3, box.minY + tabH / 2, 14),
    leftText(`[${shape.label}]`, box.minX + tabW + 10, box.minY + tabH / 2, 14, LINE),
  ];
  for (const section of shape.sections) {
    elements.push(polyline([[box.minX, section.y], [box.maxX, section.y]], FRAME, true));
    elements.push(leftText(`[${section.label}]`, box.minX + 10, section.y + 13, 14, LINE));
  }
  const group = newId();
  return elements.map((e) => ({ ...e, groupIds: [group] }) as Element);
}

/** Excalidraw elements for laid-out sequence diagram shapes (nikolaiSequence.ts), in drawing order. */
export function sequenceElements(shapes: readonly SeqShape[]): Element[] {
  return shapes.flatMap((shape): Element[] => {
    switch (shape.type) {
      case 'head':
        return headElements(shape);
      case 'lifeline':
        return [polyline([[shape.x, shape.y1], [shape.x, shape.y2]], LIFELINE, true)];
      case 'activation': {
        const { box } = shape;
        return convert([{
          type: 'rectangle', x: box.minX, y: box.minY, width: ACT_W, height: box.maxY - box.minY,
          strokeColor: LINE, backgroundColor: '#f1f3f5', ...BASE, roundness: null,
        }]);
      }
      case 'message':
        return messageElements(shape);
      case 'note': {
        const { box } = shape;
        return convert([{
          type: 'rectangle', x: box.minX, y: box.minY, width: box.maxX - box.minX, height: box.maxY - box.minY,
          strokeColor: '#f08c00', backgroundColor: '#fff9db', ...BASE, roundness: null,
          label: { text: shape.lines.join('\n'), fontSize: 14, fontFamily: BOARD_FONT, strokeColor: STROKE },
        }]);
      }
      case 'fragment':
        return fragmentElements(shape);
    }
  });
}
