import { convertToExcalidrawElements, FONT_FAMILY } from '@excalidraw/excalidraw';
import type { ExcalidrawElementSkeleton } from '@excalidraw/excalidraw/data/transform';
import type { ExcalidrawElement } from '@excalidraw/excalidraw/element/types';

/**
 * The Basic shapes of the whiteboard's Core tab (ComponentPanel; the rest of the tab is our icons, coreIcons.ts): plain
 * shapes the candidate labels, a Note and a dashed Boundary. Only imported by the lazily loaded editor chunk.
 */

type Shape = 'rectangle' | 'ellipse' | 'diamond' | 'boundary';

interface Component {
  name: string;
  shape: Shape;
  /** Excalidraw palette fill; the stroke stays the default dark so it exports clearly on white. */
  fill: string;
  width?: number;
  height?: number;
  dashed?: boolean;
  /** Placed without a label or component type. */
  plain?: boolean;
}

export interface CoreItem {
  name: string;
  /** Template elements (fixed ids); ComponentPanel copies them with fresh ids when placing. */
  elements: readonly ExcalidrawElement[];
}

export interface CoreGroup {
  category: string;
  items: CoreItem[];
}

const GROUPS: { category: string; components: Component[] }[] = [
  {
    category: 'Basic shapes',
    components: [
      { name: 'Box', shape: 'rectangle', fill: 'transparent', plain: true },
      { name: 'Circle', shape: 'ellipse', fill: 'transparent', width: 100, height: 100, plain: true },
      { name: 'Decision', shape: 'diamond', fill: 'transparent', width: 140, height: 100, plain: true },
      { name: 'Note', shape: 'rectangle', fill: '#ffec99', width: 160, height: 100 },
      { name: 'Boundary', shape: 'boundary', fill: 'transparent', width: 360, height: 240, dashed: true },
    ],
  },
];

const STROKE = '#1e1e1e';
const FONT_SIZE = 16;
/** The board's text font: Excalidraw's plain sans ("Normal" in its font picker) instead of the hand-drawn default. */
export const BOARD_FONT = FONT_FAMILY.Nunito;

function skeleton(c: Component, group: string): ExcalidrawElementSkeleton[] {
  const width = c.width ?? 160;
  const height = c.height ?? 80;
  const style = {
    strokeColor: STROKE, backgroundColor: c.fill, fillStyle: 'solid' as const, strokeWidth: 2,
    strokeStyle: c.dashed ? ('dashed' as const) : ('solid' as const), roughness: 1, groupIds: [group],
  };
  const body = c.plain ? { ...style, id: `${group}-body` } : {
    ...style,
    id: `${group}-body`,
    label: { text: c.name, fontSize: FONT_SIZE, fontFamily: BOARD_FONT, strokeColor: STROKE },
    customData: { component: c.name },
  };

  switch (c.shape) {
    case 'rectangle':
      return [{ ...body, type: 'rectangle', x: 0, y: 0, width, height, roundness: { type: 3 } }];
    case 'ellipse':
    case 'diamond':
      return [{ ...body, type: c.shape, x: 0, y: 0, width, height }];
    case 'boundary':
      // A dashed zone (VPC, region, trust boundary...) named in its top-left corner, to draw components inside.
      return [{
        ...style, id: `${group}-body`, type: 'rectangle', x: 0, y: 0, width, height, roundness: null,
        label: { text: c.name, fontSize: FONT_SIZE, fontFamily: BOARD_FONT, strokeColor: STROKE, textAlign: 'left', verticalAlign: 'top' },
      }];
  }
}

function item(c: Component): CoreItem {
  const group = `core-${c.name.toLowerCase().replace(/\W+/g, '-')}`;
  return {
    name: c.name,
    // Labels join their component's group, so selecting the component selects all of it.
    elements: convertToExcalidrawElements(skeleton(c, group), { regenerateIds: false })
      .map((e) => (e.type === 'text' && e.containerId ? { ...e, groupIds: [group] } : e)),
  };
}

let core: CoreGroup[] | null = null;

export function coreComponents(): CoreGroup[] {
  core ??= GROUPS.map(({ category, components }) => ({ category, items: components.map(item) }));
  return core;
}

