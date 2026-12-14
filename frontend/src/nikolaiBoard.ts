import type { ExcalidrawElement } from '@excalidraw/excalidraw/element/types';
import type { ExcalidrawImperativeAPI, NormalizedZoomValue } from '@excalidraw/excalidraw/types';
import type { SceneElement } from './nikolaiDiagram';
import type { NikolaiBoardDrawing } from './types';

/**
 * Connects Nikolai's chat (NikolaiWidget, on every page) to the whiteboard page's editor, so he can draw while he
 * explains: the page registers its editor when it mounts (`registerBoard`), and `playDrawing` waits for it, then adds
 * each step and calls `narrate` with what he says for it, so the picture builds up as he talks. The editor code is
 * loaded only when a drawing is played (nikolaiRender.ts is part of the editor chunk).
 */

let board: ExcalidrawImperativeAPI | null = null;
let waiting: ((api: ExcalidrawImperativeAPI) => void)[] = [];

/** Called by the whiteboard page with its editor, and with null when it closes. */
export function registerBoard(api: ExcalidrawImperativeAPI | null) {
  board = api;
  if (!api) return;
  const ready = waiting;
  waiting = [];
  ready.forEach((resolve) => resolve(api));
}

function boardReady(timeoutMs: number): Promise<ExcalidrawImperativeAPI | null> {
  if (board) return Promise.resolve(board);
  return new Promise((resolve) => {
    const done = (api: ExcalidrawImperativeAPI | null) => {
      clearTimeout(timer);
      waiting = waiting.filter((w) => w !== done);
      resolve(api);
    };
    const timer = setTimeout(() => done(null), timeoutMs);
    waiting.push(done);
  });
}

const pause = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

/** Room kept clear around the drawing: Excalidraw's toolbar at the top, and a margin elsewhere. */
const MARGIN = 32;
const TOOLBAR_SPACE = 80;

/**
 * Zooms and scrolls so `elements` fill the part of the board that is not under Nikolai's chat window (or the docked
 * component palette), so he never draws out of sight.
 */
function showLeftOfChat(api: ExcalidrawImperativeAPI, elements: readonly ExcalidrawElement[],
  fitView: typeof import('./nikolaiDiagram').fitView) {
  const { width, height, offsetLeft } = api.getAppState();
  const chat = document.querySelector('.nikolai-panel')?.getBoundingClientRect();
  const palette = document.querySelector('.excalidraw .sidebar')?.getBoundingClientRect();
  const chatLeft = chat && chat.width > 0 ? chat.left - offsetLeft : width;
  const area = {
    left: (palette && palette.width > 0 ? palette.right - offsetLeft : 0) + MARGIN,
    top: TOOLBAR_SPACE,
    right: Math.min(width, chatLeft) - MARGIN,
    bottom: height - MARGIN,
  };
  const content = {
    minX: Math.min(...elements.map((e) => e.x)), minY: Math.min(...elements.map((e) => e.y)),
    maxX: Math.max(...elements.map((e) => e.x + e.width)), maxY: Math.max(...elements.map((e) => e.y + e.height)),
  };
  const { zoom, scrollX, scrollY } = fitView(content, area);
  api.updateScene({ appState: { zoom: { value: zoom as NormalizedZoomValue }, scrollX, scrollY } });
}

/** After a step's boxes appear, its arrows follow this much later, so the drawing reads in order. */
const ARROW_DELAY_MS = 450;
/** A sequence diagram's events appear one after another this far apart while he speaks. */
const BEAT_MS = 600;

/**
 * Draws `drawing` on the whiteboard page step by step while `narrate(step.say)` runs (it resolves when he has
 * finished saying it): an architecture diagram or flowchart a step's boxes then its arrows, a sequence diagram its
 * participants and lifelines first and then each step's events one at a time. Stops between steps once `cancelled()`
 * is true. Resolves false if the board never opened.
 */
export async function playDrawing(drawing: NikolaiBoardDrawing, narrate: (text: string) => Promise<void>,
  cancelled: () => boolean): Promise<boolean> {
  const api = await boardReady(15_000);
  if (!api || cancelled()) return false;
  // Leaving the page (or a newer drawing) ends this one.
  const stopped = () => cancelled() || board !== api;
  const [{ CaptureUpdateAction, newElementWith }, render, { planDrawing, fitView, nikolaiDrawnIds }, { planFlowchart }, { planSequence }] = await Promise.all([
    import('@excalidraw/excalidraw'), import('./nikolaiRender'), import('./nikolaiDiagram'), import('./nikolaiFlowchart'),
    import('./nikolaiSequence'),
  ]);
  if (drawing.clear) {
    // He redraws a changed diagram whole: erase his earlier drawings (one undoable step), never the user's shapes.
    const erase = nikolaiDrawnIds(api.getSceneElements() as readonly SceneElement[]);
    if (erase.size) {
      api.updateScene({
        elements: api.getSceneElementsIncludingDeleted()
          .map((e) => (erase.has(e.id) ? newElementWith(e, { isDeleted: true }) : e)),
        captureUpdate: CaptureUpdateAction.IMMEDIATELY,
      });
    }
  }
  const bounds = render.contentBounds(api.getSceneElements());
  const drawn: string[] = [];

  // Everything he adds is tagged, so a later redraw (`clear`) erases exactly his drawings.
  const tag = (elements: readonly ExcalidrawElement[]) =>
    elements.map((e) => ({ ...e, customData: { ...e.customData, nikolaiDrawn: true } }) as ExcalidrawElement);
  const show = (newElements: readonly ExcalidrawElement[], newBelow: readonly ExcalidrawElement[] = [],
    changed: readonly ExcalidrawElement[] = []) => {
    const add = tag(newElements);
    const below = tag(newBelow);
    const replace = new Map(changed.map((e) => [e.id, e]));
    const elements = api.getSceneElementsIncludingDeleted().map((e) => replace.get(e.id) ?? e);
    api.updateScene({ elements: [...below, ...elements, ...add], captureUpdate: CaptureUpdateAction.IMMEDIATELY });
    drawn.push(...add.map((e) => e.id), ...below.map((e) => e.id));
    const mine = api.getSceneElements().filter((e) => drawn.includes(e.id));
    if (mine.length) showLeftOfChat(api, mine, fitView);
  };

  if (drawing.type === 'sequence') {
    const plan = planSequence(drawing, bounds);
    if (plan.title) show(render.titleElements(plan.title));
    show(render.sequenceElements(plan.frame));
    for (const step of plan.steps) {
      if (stopped()) return true;
      const speaking = narrate(step.say);
      for (const [i, beat] of step.beats.entries()) {
        if (i > 0) await pause(BEAT_MS);
        if (stopped()) return true;
        show(render.sequenceElements(beat));
      }
      await speaking;
    }
    return true;
  }

  const plan = drawing.type === 'flowchart' ? planFlowchart(drawing, bounds)
    : planDrawing(drawing, bounds, render.iconNames());
  if (plan.title) show(render.titleElements(plan.title));
  for (const step of plan.steps) {
    if (stopped()) return true;
    // Only this drawing's elements: another diagram on the board may use the same node ids.
    const rendered = await render.renderStep(step, api.getSceneElements().filter((e) => drawn.includes(e.id)));
    if (rendered.files.length) api.addFiles(rendered.files);
    const speaking = narrate(step.say);
    if (rendered.nodes.length) show(rendered.nodes);
    if (rendered.arrows.length || rendered.groups.length || rendered.updated.length) {
      await pause(rendered.nodes.length ? ARROW_DELAY_MS : 0);
      if (stopped()) return true;
      show(rendered.arrows, rendered.groups, rendered.updated);
    }
    await speaking;
  }
  return true;
}
