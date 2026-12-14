import { describe, expect, it } from 'vitest';
import { CORE_ICONS } from './components/coreIcons';
import { CELL_H, CELL_W, NEW_DIAGRAM_GAP, fitView, matchComponent, planDrawing, routeEdge, type Bounds, type Point } from './nikolaiDiagram';
import type { NikolaiDrawing, NikolaiNode } from './types';

const ICONS = CORE_ICONS.flatMap((c) => c.icons.map(([name]) => name));
const node = (id: string, col: number, row: number, component: string | null = null): NikolaiNode =>
  ({ id, label: id.toUpperCase(), component, col, row });
const drawing = (...steps: NikolaiDrawing['steps']): NikolaiDrawing => ({ type: 'architecture', title: 'Design', steps });
const step = (nodes: NikolaiNode[], edges: [string, string, string?, number?][] = []) =>
  ({ say: 'Look.', nodes, edges: edges.map(([from, to, label, seq]) => ({ from, to, label: label ?? null, dashed: null, both: null, seq })), groups: null });
const box = (x: number, y: number, w = 100, h = 100): Bounds => ({ minX: x, minY: y, maxX: x + w, maxY: y + h });
/** Whether a route is made only of horizontal and vertical runs. */
const orthogonal = (points: Point[]) => points.slice(1).every((p, i) => p[0] === points[i][0] || p[1] === points[i][1]);
const throughBox = (points: Point[], b: Bounds) => points.slice(1).some((q, i) => {
  const p = points[i];
  return Math.max(p[0], q[0]) > b.minX && Math.min(p[0], q[0]) < b.maxX && Math.max(p[1], q[1]) > b.minY && Math.min(p[1], q[1]) < b.maxY;
});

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

  it('places a new diagram to the right of what is on the board, on its grid without empty columns', () => {
    const plan = planDrawing(drawing(step([node('web', 0, 0, 'Web Browser'), node('api', 2, 1)])),
      { minX: 0, minY: 0, maxX: 500, maxY: 300 }, ICONS);
    const ox = 500 + NEW_DIAGRAM_GAP;
    const [web, api] = plan.steps[0].nodes;
    expect(web.cx).toBe(ox + CELL_W / 2);
    // column 1 is empty, so column 2 moves next to column 0
    expect(api.cx).toBe(ox + CELL_W + CELL_W / 2);
    expect(api.cy - web.cy).toBe(CELL_H);
    expect(web.kind).toEqual({ icon: 'Web Browser' });
    expect(api.kind).toEqual({ shape: 'box' });
    expect(plan.title?.text).toBe('Design');
  });

  it('moves a node down when its cell is taken and drops arrows to unknown nodes', () => {
    const plan = planDrawing(drawing(step([node('a', 0, 0), node('b', 0, 0)], [['a', 'b'], ['a', 'ghost']])), null, ICONS);
    const [a, b] = plan.steps[0].nodes;
    expect(b.grid.row).toBe(a.grid.row + 1);
    expect(plan.steps[0].edges.map((e) => [e.from, e.to])).toEqual([['a', 'b']]);
  });

  it('never connects to another diagram on the board, even with the same ids', () => {
    // Ids are the model's and repeat across drawings; a drawing's arrows join only its own nodes.
    const plan = planDrawing(drawing(step([node('cache', 0, 0, 'Cache')], [['cache', 'db']])), { minX: 0, minY: 0, maxX: 2000, maxY: 900 }, ICONS);
    expect(plan.steps[0].edges).toHaveLength(0);
    expect(plan.title?.text).toBe('Design');
  });

  it('draws an arrow straight when its nodes line up, from edge to edge', () => {
    expect(routeEdge(box(0, 0), box(0, 300), [])).toEqual([[50, 106], [50, 294]]);
    expect(routeEdge(box(0, 0), box(300, 0), [])).toEqual([[106, 50], [294, 50]]);
  });

  it('bends an arrow through the gap between rows when its nodes do not line up', () => {
    const route = routeEdge(box(0, 0), box(300, 300), []);
    expect(orthogonal(route)).toBe(true);
    expect(route[0]).toEqual([50, 106]);
    expect(route[route.length - 1]).toEqual([350, 294]);
  });

  it('routes round a node in the way instead of through it', () => {
    const between = box(0, 300);
    const route = routeEdge(box(0, 0), box(0, 600), [between]);
    expect(orthogonal(route)).toBe(true);
    expect(throughBox(route, between)).toBe(false);
  });

  it('keeps two arrows each way between two nodes apart', () => {
    const plan = planDrawing(drawing(step([node('a', 0, 0), node('b', 0, 1)], [['a', 'b'], ['b', 'a']])), null, ICONS);
    const [there, back] = plan.steps[0].edges;
    expect(there.points[0][0]).not.toBe(back.points[0][0]);
  });

  it('numbers the flow in drawing order, or as the model numbers it', () => {
    const auto = planDrawing(drawing(step([node('a', 0, 0), node('b', 0, 1), node('c', 0, 2)], [['a', 'b', 'GET'], ['b', 'c']])), null, ICONS);
    expect(auto.steps[0].edges.map((e) => e.text)).toEqual(['1. GET', '2']);
    const given = planDrawing(drawing(step([node('a', 0, 0), node('b', 0, 1), node('c', 0, 2)],
      [['a', 'b', 'write', 2], ['b', 'c', 'replicate']])), null, ICONS);
    expect(given.steps[0].edges.map((e) => e.text)).toEqual(['2. write', 'replicate']);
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
