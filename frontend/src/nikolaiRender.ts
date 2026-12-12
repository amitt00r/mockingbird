import { convertToExcalidrawElements } from '@excalidraw/excalidraw';
import type { ExcalidrawElementSkeleton } from '@excalidraw/excalidraw/data/transform';
import type { ExcalidrawElement } from '@excalidraw/excalidraw/element/types';
import type { BinaryFileData } from '@excalidraw/excalidraw/types';
import { iconFile, iconTemplate, instantiate, STROKE, type CloudIcon } from './components/boardIcons';
import { CORE_ICONS } from './components/coreIcons';
import { BOARD_FONT } from './components/whiteboardLibrary';
import { arrowEnds, type BoardNode, type Bounds, type GridPlace, type PlannedNode, type PlannedStep } from './nikolaiDiagram';

/**
 * Turns a laid-out step of Nikolai's drawing (nikolaiDiagram.ts) into Excalidraw elements: Core icons placed the way
 * the component palette places them (boardIcons.ts), other nodes as labelled shapes, arrows bound to both ends (so
 * they follow when a node is moved) and dashed boundaries behind their nodes. Every node's body carries
 * `customData.nikolaiId` and `nikolaiGrid`, which the outline reports and later drawings extend. Part of the lazily
 * loaded editor chunk.
 */

const BOX_W = 170;
const BOX_H = 80;
/** Room under an icon for its label, so boundaries and arrows clear it. */
const ICON_LABEL_SPACE = 48;
const GROUP_PADDING = 28;

const coreIcons = new Map(CORE_ICONS.flatMap(({ category, icons }) =>
  icons.map(([name, file]): [string, CloudIcon] => [name, { provider: 'Core', category, name, file }])));

/** The Core icon names Nikolai can draw. */
export const iconNames = () => [...coreIcons.keys()];

type Element = ExcalidrawElement;
const nikolaiId = (e: Element) => (typeof e.customData?.nikolaiId === 'string' ? e.customData.nikolaiId as string : null);
const isIconBody = (e: Element) => !!e.customData?.component && e.groupIds.length > 0 && e.opacity === 0;

/** Nikolai's nodes on the board (their bodies), for laying out and connecting a new drawing. */
export function boardNodes(elements: readonly Element[]): BoardNode[] {
  return elements.filter((e) => !e.isDeleted && nikolaiId(e)).map((e) => ({
    id: nikolaiId(e)!, x: e.x, y: e.y, width: e.width, height: e.height,
    grid: e.customData?.nikolaiGrid as GridPlace | undefined,
  }));
}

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
  const data = { nikolaiId: node.id, nikolaiGrid: node.grid };
  if ('icon' in node.kind) {
    const icon = coreIcons.get(node.kind.icon);
    if (icon) {
      const [file, placed] = await Promise.all([
        iconFile(icon).catch(() => undefined),
        Promise.resolve(instantiate(iconTemplate(icon, node.label), node.cx, node.cy)),
      ]);
      const elements = placed.map((e) => (e.customData?.component ? { ...e, customData: { ...e.customData, ...data } } : e));
      return { elements, file };
    }
  }
  const shape = 'shape' in node.kind ? node.kind.shape : 'box';
  const skeleton: ExcalidrawElementSkeleton = {
    type: shape === 'decision' ? 'diamond' : 'rectangle',
    x: node.cx - BOX_W / 2, y: node.cy - BOX_H / 2, width: BOX_W, height: BOX_H,
    strokeColor: STROKE, backgroundColor: shape === 'note' ? '#ffec99' : '#e7f5ff', fillStyle: 'solid', strokeWidth: 2,
    roughness: 1, roundness: shape === 'decision' ? null : { type: 3 },
    label: { text: node.label, fontSize: 16, fontFamily: BOARD_FONT, strokeColor: STROKE },
    customData: data,
  };
  return { elements: convertToExcalidrawElements([skeleton], { regenerateIds: true }) as Element[] };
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

  // Node bodies by Nikolai id: new ones, else the board's.
  const all = [...board.filter((e) => !e.isDeleted), ...nodes];
  const body = new Map<string, Element>();
  for (const e of all) if (nikolaiId(e)) body.set(nikolaiId(e)!, e);
  // An icon's box for arrows and boundaries includes its caption below.
  const extent = (e: Element): Bounds => {
    const box = boxOf(e);
    return isIconBody(e) ? { ...box, maxY: box.maxY + ICON_LABEL_SPACE } : box;
  };

  const updated = new Map<string, Element>();
  const current = (e: Element) => updated.get(e.id) ?? nodes.find((n) => n.id === e.id) ?? e;
  const arrows: Element[] = [];
  for (const edge of step.edges) {
    const from = body.get(edge.from);
    const to = body.get(edge.to);
    if (!from || !to) continue;
    const { start, end } = arrowEnds(boxOf(from), boxOf(to));
    const [arrow, ...label] = convertToExcalidrawElements([{
      type: 'arrow', x: start[0], y: start[1], width: Math.abs(end[0] - start[0]), height: Math.abs(end[1] - start[1]),
      points: [[0, 0], [end[0] - start[0], end[1] - start[1]]],
      strokeColor: STROKE, strokeWidth: 2, roughness: 1, strokeStyle: edge.dashed ? 'dashed' : 'solid',
      startArrowhead: edge.both ? 'arrow' : null, endArrowhead: 'arrow',
      ...(edge.label ? { label: { text: edge.label, fontSize: 14, fontFamily: BOARD_FONT, strokeColor: STROKE } } : {}),
    }], { regenerateIds: true }) as Element[];
    arrows.push({
      ...arrow,
      startBinding: { elementId: from.id, focus: 0, gap: 8 },
      endBinding: { elementId: to.id, focus: 0, gap: 8 },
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
    const minY = Math.min(...members.map((b) => b.minY)) - GROUP_PADDING - 24;
    const maxX = Math.max(...members.map((b) => b.maxX)) + GROUP_PADDING;
    const maxY = Math.max(...members.map((b) => b.maxY)) + GROUP_PADDING;
    return convertToExcalidrawElements([{
      type: 'rectangle', x: minX, y: minY, width: maxX - minX, height: maxY - minY, strokeColor: '#868e96',
      backgroundColor: 'transparent', strokeStyle: 'dashed', strokeWidth: 2, roughness: 1, roundness: null,
      label: { text: g.label, fontSize: 16, fontFamily: BOARD_FONT, strokeColor: '#868e96', textAlign: 'left', verticalAlign: 'top' },
    }], { regenerateIds: true }) as Element[];
  });

  return { nodes, arrows, groups, updated: [...updated.values()], files };
}

/** The diagram's title, written above it. */
export function titleElements(title: { text: string; x: number; y: number }): Element[] {
  return convertToExcalidrawElements([{
    type: 'text', x: title.x, y: title.y, text: title.text, fontSize: 28, fontFamily: BOARD_FONT, strokeColor: STROKE,
  }], { regenerateIds: true }) as Element[];
}
