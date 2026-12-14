import type { ExcalidrawElement } from '@excalidraw/excalidraw/element/types';
import type { Bounds, NodeShape } from '../nikolaiDiagram';
import { sequenceElements, shapeElements } from '../nikolaiRender';
import { ACT_W, headSize, type SeqShape } from '../nikolaiSequence';
import type { ParticipantKind } from '../types';
import { newId } from './boardIcons';
import type { CoreGroup, CoreItem } from './whiteboardLibrary';

/**
 * The Flowchart and Sequence diagram categories of the whiteboard's Core tab (ComponentPanel): the same shapes Nikolai
 * draws (nikolaiRender.ts), so what the user draws matches his diagrams. Each item is one group (a participant with
 * its lifeline, a message with its label, a fragment with its tab), placed and dragged like the basic shapes. Only
 * imported by the lazily loaded editor chunk.
 */

/** Joins every element into one outer group, with container labels in their container's groups. */
function grouped(elements: ExcalidrawElement[]): ExcalidrawElement[] {
  const outer = newId();
  const byId = new Map(elements.map((e) => [e.id, e]));
  return elements.map((e) => {
    const container = 'containerId' in e && e.containerId ? byId.get(e.containerId) : undefined;
    const groups = container ? container.groupIds : e.groupIds;
    return { ...e, groupIds: [...groups.filter((g) => g !== outer), outer] } as ExcalidrawElement;
  });
}

const box = (w: number, h: number): Bounds => ({ minX: 0, minY: 0, maxX: w, maxY: h });

function flowItem(name: string, shape: NodeShape, label: string, w: number, h: number): CoreItem {
  return { name, elements: grouped(shapeElements(shape, box(w, h), label)) };
}

/** Lifelines in the palette are this long; the user stretches them. */
const LIFELINE = 320;

function participant(name: string, kind: ParticipantKind, label: string): CoreItem {
  const { w, h, lines } = headSize(kind, label);
  const shapes: SeqShape[] = [
    { type: 'lifeline', x: w / 2, y1: h, y2: h + LIFELINE },
    { type: 'head', kind, id: name, lines, box: box(w, h) },
  ];
  const [lifeline, ...head] = sequenceElements(shapes);
  // The tile shows the head only (a long lifeline would shrink it to nothing); the lifeline is still placed.
  return { name, elements: grouped([{ ...lifeline, customData: { previewHidden: true } } as ExcalidrawElement, ...head]) };
}

function sequenceItem(name: string, shapes: SeqShape[]): CoreItem {
  return { name, elements: grouped(sequenceElements(shapes)) };
}

const message = (name: string, style: 'call' | 'async' | 'reply', text: string): CoreItem =>
  sequenceItem(name, [{ type: 'message', style, self: false, text, points: [[0, 30], [220, 30]], textAt: { x: 110, y: 18 } }]);

const fragment = (name: string, kind: 'loop' | 'alt' | 'opt' | 'par', label: string, sections: string[] = []): CoreItem =>
  sequenceItem(name, [{ type: 'fragment', kind, label, box: box(360, 220), sections: sections.map((s) => ({ y: 120, label: s })) }]);

let groups: CoreGroup[] | null = null;

export function diagramComponents(): CoreGroup[] {
  groups ??= [
    {
      category: 'Flowchart',
      items: [
        flowItem('Start / End', 'terminal', 'Start', 140, 60),
        flowItem('Process', 'box', 'Process', 160, 64),
        flowItem('Decision', 'decision', 'Condition?', 170, 110),
        flowItem('Input / Output', 'io', 'Input / output', 180, 64),
        flowItem('Subprocess', 'subprocess', 'Subprocess', 170, 64),
        flowItem('Data store', 'data', 'Data store', 150, 80),
      ],
    },
    {
      category: 'Sequence diagram',
      items: [
        participant('Actor', 'actor', 'User'),
        participant('Participant', 'service', 'Service'),
        participant('Database participant', 'database', 'Database'),
        participant('Queue participant', 'queue', 'Queue'),
        participant('External participant', 'external', 'External system'),
        sequenceItem('Activation bar', [{ type: 'activation', box: { minX: 0, minY: 0, maxX: ACT_W, maxY: 100 } }]),
        message('Call', 'call', 'request()'),
        message('Reply', 'reply', 'response'),
        message('Async message', 'async', 'event'),
        sequenceItem('Self call', [{ type: 'message', style: 'call', self: true, text: 'process()', points: [[0, 0], [40, 0], [40, 28], [0, 28]], textAt: { x: 50, y: 14 } }]),
        sequenceItem('Note', [{ type: 'note', lines: ['Note'], box: box(150, 50) }]),
        fragment('Loop', 'loop', 'for each item'),
        fragment('Alt / else', 'alt', 'condition', ['else']),
        fragment('Optional', 'opt', 'condition'),
        fragment('Parallel', 'par', 'branch 1', ['branch 2']),
      ],
    },
  ];
  return groups;
}
