import { describe, expect, it } from 'vitest';
import { CORE_ICONS } from './components/coreIcons';
import { CELL_H, CELL_W, NEW_DIAGRAM_GAP, arrowEnds, fitView, matchComponent, planDrawing } from './nikolaiDiagram';
import type { NikolaiDrawing, NikolaiNode } from './types';

const ICONS = CORE_ICONS.flatMap((c) => c.icons.map(([name]) => name));
const node = (id: string, col: number, row: number, component: string | null = null): NikolaiNode =>
  ({ id, label: id.toUpperCase(), component, col, row });
const drawing = (...steps: NikolaiDrawing['steps']): NikolaiDrawing => ({ title: 'Design', steps });
const step = (nodes: NikolaiNode[], edges: [string, string][] = []) =>
  ({ say: 'Look.', nodes, edges: edges.map(([from, to]) => ({ from, to, label: null, dashed: null, both: null })), groups: null });

describe('Nikolai diagram layout', () => {
  it('matches components to Core icons, aliases and shapes, else a box', () => {
    expect(matchComponent('Load Balancer', ICONS)).toEqual({ icon: 'Load Balancer' });
    expect(matchComponent('load-balancer', ICONS)).toEqual({ icon: 'Load Balancer' });
    expect(matchComponent('DB', ICONS)).toEqual({ icon: 'Relational DB' });
    expect(matchComponent('kafka', ICONS)).toEqual({ icon: 'Apache Kafka' });
    expect(matchComponent('Redis cache', ICONS)).toEqual({ icon: 'Redis' });
    expect(matchComponent('Note', ICONS)).toEqual({ shape: 'note' });
    expect(matchComponent('Flux capacitor', ICONS)).toEqual({ shape: 'box' });
    expect(matchComponent(null, ICONS)).toEqual({ shape: 'box' });
  });

  it('places a new diagram to the right of what is on the board, on its grid', () => {
    const plan = planDrawing(drawing(step([node('web', 0, 0, 'Web Browser'), node('api', 2, 1)])), [],
      { minX: 0, minY: 0, maxX: 500, maxY: 300 }, ICONS);
    const ox = 500 + NEW_DIAGRAM_GAP;
    const [web, api] = plan.steps[0].nodes;
    expect(web.cx).toBe(ox + CELL_W / 2);
    expect(api.cx).toBe(ox + 2 * CELL_W + CELL_W / 2);
    expect(api.cy - web.cy).toBe(CELL_H);
    expect(web.kind).toEqual({ icon: 'Web Browser' });
    expect(api.kind).toEqual({ shape: 'box' });
    expect(plan.title?.text).toBe('Design');
  });

  it('moves a node down when its cell is taken and drops arrows to unknown nodes', () => {
    const plan = planDrawing(drawing(step([node('a', 0, 0), node('b', 0, 0)], [['a', 'b'], ['a', 'ghost']])), [], null, ICONS);
    const [a, b] = plan.steps[0].nodes;
    expect(b.grid.row).toBe(a.grid.row + 1);
    expect(plan.steps[0].edges.map((e) => [e.from, e.to])).toEqual([['a', 'b']]);
  });

  it('extends an earlier diagram on its grid when connecting to its nodes', () => {
    const grid = { col: 2, row: 0, ox: 1000, oy: 100 };
    const board = [{ id: 'db', x: 0, y: 0, width: 96, height: 96, grid }];
    const plan = planDrawing(drawing(step([node('cache', 2, 0, 'Cache')], [['cache', 'db']])), board, { minX: 0, minY: 0, maxX: 2000, maxY: 900 }, ICONS);
    const [cache] = plan.steps[0].nodes;
    expect(cache.grid).toEqual({ col: 2, row: 1, ox: 1000, oy: 100 });
    expect(plan.title).toBeNull();
    expect(plan.steps[0].edges).toHaveLength(1);
  });

  it('starts and ends arrows at the boxes, not their centres', () => {
    const { start, end } = arrowEnds({ minX: 0, minY: 0, maxX: 100, maxY: 100 }, { minX: 300, minY: 0, maxX: 400, maxY: 100 }, 0);
    expect(start).toEqual([100, 50]);
    expect(end).toEqual([300, 50]);
  });

  it('fits a drawing into the area left of the chat window', () => {
    // A tall diagram, 500 x 1400, into a 600 x 700 area starting at x = 50.
    const view = fitView({ minX: 1000, minY: 0, maxX: 1500, maxY: 1400 }, { left: 50, top: 80, right: 650, bottom: 780 });
    expect(view.zoom).toBe(0.5);
    const screen = (x: number, y: number) => [(x + view.scrollX) * view.zoom, (y + view.scrollY) * view.zoom];
    expect(screen(1000, 0)).toEqual([225, 80]);
    expect(screen(1500, 1400)).toEqual([475, 780]);
    // never zoomed in past 100%
    expect(fitView({ minX: 0, minY: 0, maxX: 10, maxY: 10 }, { left: 0, top: 0, right: 800, bottom: 800 }).zoom).toBe(1);
  });
});
