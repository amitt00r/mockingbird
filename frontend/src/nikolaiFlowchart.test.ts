import { describe, expect, it } from 'vitest';
import { planFlowchart } from './nikolaiFlowchart';
import type { Point } from './nikolaiDiagram';
import type { NikolaiFlowchart, NikolaiFlowStep } from './types';

type N = NonNullable<NikolaiFlowStep['nodes']>[number];
const n = (id: string, shape: N['shape'] = 'process'): N => ({ id, label: id, shape });
const e = (from: string, to: string, label: string | null = null) => ({ from, to, label });
const chart = (steps: NikolaiFlowStep[], direction: NikolaiFlowchart['direction'] = null): NikolaiFlowchart =>
  ({ type: 'flowchart', title: 'Check', direction, steps });
const orthogonal = (points: Point[]) => points.slice(1).every((p, i) => p[0] === points[i][0] || p[1] === points[i][1]);

/** A cache check: start, a decision with a side branch, a merge, and a retry loop back to the decision. */
const cache = chart([
  { say: 'Start and check.', nodes: [n('start', 'terminal'), n('hit', 'decision')], edges: [e('start', 'hit')] },
  { say: 'Hit or miss.', nodes: [n('ret', 'io'), n('db', 'data'), n('end', 'terminal')],
    edges: [e('hit', 'ret', 'Yes'), e('hit', 'db', 'No'), e('db', 'ret'), e('ret', 'end'), e('db', 'hit', 'retry')] },
]);

describe('flowchart layout', () => {
  const plan = planFlowchart(cache, null);
  const nodes = new Map(plan.steps.flatMap((s) => s.nodes).map((x) => [x.id, x]));
  const edges = plan.steps.flatMap((s) => s.edges);

  it('ranks nodes down the page, the main path straight and a side branch to the right', () => {
    expect(nodes.get('hit')!.cy).toBeGreaterThan(nodes.get('start')!.cy);
    expect(nodes.get('hit')!.cx).toBe(nodes.get('start')!.cx);
    expect(nodes.get('db')!.cx).toBeGreaterThan(nodes.get('hit')!.cx);
    // the merge waits for the longer path: ret comes below db
    expect(nodes.get('ret')!.cy).toBeGreaterThan(nodes.get('db')!.cy);
    expect(nodes.get('end')!.cy).toBeGreaterThan(nodes.get('ret')!.cy);
    expect(nodes.get('hit')!.kind).toEqual({ shape: 'decision' });
    expect(nodes.get('start')!.kind).toEqual({ shape: 'terminal' });
  });

  it('routes every arrow in straight runs, the side branch leaving the diamond sideways', () => {
    for (const edge of edges) expect(orthogonal(edge.points)).toBe(true);
    const no = edges.find((x) => x.label === 'No')!;
    expect(no.points[0][0]).toBeCloseTo(nodes.get('hit')!.box.maxX + 6);
    expect(no.text).toBe('No');
  });

  it('routes a loop round the outside', () => {
    const retry = edges.find((x) => x.label === 'retry')!;
    const all = [...nodes.values()];
    const xs = retry.points.map((p) => p[0]);
    expect(Math.min(...xs) < Math.min(...all.map((x) => x.box.minX)) || Math.max(...xs) > Math.max(...all.map((x) => x.box.maxX))).toBe(true);
  });

  it('keeps each node and arrow in the step that adds it', () => {
    expect(plan.steps.map((s) => s.nodes.map((x) => x.id))).toEqual([['start', 'hit'], ['ret', 'db', 'end']]);
    expect(plan.steps[1].edges).toHaveLength(5);
  });

  it('flows right when asked', () => {
    const right = planFlowchart(chart([{ say: 'Go.', nodes: [n('a'), n('b')], edges: [e('a', 'b')] }], 'right'), null);
    const [a, b] = right.steps[0].nodes;
    expect(b.cx).toBeGreaterThan(a.cx);
    expect(b.cy).toBe(a.cy);
  });
});
