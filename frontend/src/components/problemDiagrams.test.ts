import { describe, expect, it } from 'vitest';
import type { Diagram } from '../types';
import { binaryTree, diagramSkeletons, PALETTE } from './problemDiagrams';

type Shape = { type: string; label?: { text: string; fontSize?: number }; x?: number; y?: number; width?: number; backgroundColor?: string };
const labels = (els: unknown[] | null, type: string) =>
  (els as Shape[] ?? []).filter((e) => e.type === type).map((e) => e.label?.text);

describe('diagramSkeletons', () => {
  it('builds a binary tree from LeetCode level order, skipping nulls', () => {
    const els = binaryTree([3, 9, 20, null, null, 15, 7]) as Shape[];
    expect(labels(els, 'ellipse')).toEqual(['9', '3', '15', '20', '7']); // in-order columns
    expect(els.filter((e) => e.type === 'arrow')).toHaveLength(4);
    const root = els.find((e) => e.label?.text === '3')!;
    const leaf = els.find((e) => e.label?.text === '15')!;
    expect(leaf.y!).toBeGreaterThan(root.y!);
  });

  it('draws lists (with a cycle), arrays, grids and graphs', () => {
    const list = diagramSkeletons({ kind: 'LINKED_LIST', data: '{"values":[3,2,0,-4],"cycleTo":1}' }) as Shape[];
    expect(labels(list, 'rectangle')).toEqual(['3', '2', '0', '-4']);
    expect(list.filter((e) => e.type === 'arrow')).toHaveLength(4); // three links and the cycle
    expect(labels(diagramSkeletons({ kind: 'LINKED_LIST', data: '[1,2]' }), 'text')).toEqual([undefined]);

    const arr = diagramSkeletons({ kind: 'ARRAY', data: '{"values":[2,7,11],"highlight":[1]}' }) as Shape[];
    expect(arr.filter((e) => e.type === 'rectangle').map((e) => e.backgroundColor))
      .toEqual(['transparent', '#ffec99', 'transparent']);

    const grid = diagramSkeletons({ kind: 'GRID', data: '{"cells":[["1","0"],["0","1"]],"highlight":[[1,1]]}' });
    expect(labels(grid, 'rectangle')).toEqual(['1', '0', '0', '1']);

    const graph = diagramSkeletons({ kind: 'GRAPH', data: '{"nodes":["A","B"],"edges":[["A","B","5"],["B","C"]],"directed":true}' }) as Shape[];
    expect(labels(graph, 'ellipse')).toEqual(['A', 'B', 'C']);
    expect(labels(graph, 'arrow')).toEqual(['5', undefined]);
  });

  it('draws heights as bars with the trapped water computed, not taken from the AI', () => {
    type Box = Shape & { height: number; strokeStyle?: string };
    const els = diagramSkeletons({ kind: 'BARS', data: '{"values":[3,0,2,0,4],"highlight":[],"fill":"WATER"}' }) as Box[];
    const water = els.filter((e) => e.backgroundColor === '#a5d8ff');
    const solid = els.filter((e) => e.type === 'rectangle' && e.backgroundColor === '#ced4da');
    expect(solid).toHaveLength(3); // zero-height bars draw nothing
    const unit = solid.find((e) => e.x === 0)!.height / 3;
    expect(water.reduce((sum, e) => sum + e.height, 0) / unit).toBeCloseTo(7); // 3 + 1 + 3
    expect(els.filter((e) => e.type === 'text').map((e) => (e as { text?: string }).text)).toEqual(['3', '0', '2', '0', '4']);

    const container = diagramSkeletons({ kind: 'BARS', data: '{"values":[1,8,6,2,5,4,8,3,7],"highlight":[1,8],"fill":"CONTAINER"}' }) as Box[];
    expect(container.filter((e) => e.backgroundColor === '#a5d8ff')).toHaveLength(5); // the columns between lower than 7 (the 8 stands above the water)
    expect(container.filter((e) => e.backgroundColor === '#ffec99')).toHaveLength(2);

    const rect = diagramSkeletons({ kind: 'BARS', data: '{"values":[2,1,5,6,2,3],"highlight":[2,3],"fill":"RECTANGLE"}' }) as Box[];
    expect(rect.filter((e) => e.strokeStyle === 'dashed')).toHaveLength(1);

    expect(diagramSkeletons({ kind: 'BARS', data: '{"values":["a"]}' })).toBeNull();
  });

  it('marks arrays, trees, grids and graphs', () => {
    type El = Shape & { strokeColor?: string; text?: string; points?: number[][]; strokeWidth?: number };
    const arr = diagramSkeletons({ kind: 'ARRAY', data: '{"values":[1,2,3,4],"pointers":[[0,"i"],[0,"j"],[3,"k"]],"ranges":[[1,2,"window"]]}' }) as El[];
    const texts = arr.filter((e) => e.type === 'text').map((e) => e.text);
    expect(texts).toEqual(expect.arrayContaining(['i, j', 'k', 'window'])); // names on one index share an arrow
    expect(arr.filter((e) => e.type === 'arrow')).toHaveLength(2);
    expect(arr.filter((e) => e.type === 'line')).toHaveLength(1); // the bracket
    const parts = diagramSkeletons({ kind: 'ARRAY', data: '{"values":[1,2,3,4],"ranges":[[0,1,"a"],[2,3,"b"],[1,2]]}' }) as El[];
    const brackets = parts.filter((e) => e.type === 'line').map((e) => (e as { y: number }).y);
    expect(brackets[0]).toBe(brackets[1]); // ranges that don't overlap share a line
    expect(brackets[2]).toBeGreaterThan(brackets[0]);

    const tree = diagramSkeletons({ kind: 'BINARY_TREE', data: '{"values":[1,2,3,null,4],"highlight":[0,1,4],"labels":[[4,"p"]],"path":true}' }) as El[];
    expect(tree.filter((e) => e.type === 'ellipse' && e.backgroundColor === '#ffec99').map((e) => e.label?.text)).toEqual(['2', '4', '1']);
    expect(tree.filter((e) => e.type === 'arrow' && e.strokeColor === '#e03131')).toHaveLength(2); // 1-2 and 2-4, not 1-3
    expect(tree.find((e) => e.type === 'text')?.text).toBe('p');
    const noPath = diagramSkeletons({ kind: 'BINARY_TREE', data: '{"values":[1,2,3,null,4],"highlight":[0,1,4]}' }) as El[];
    expect(noPath.filter((e) => e.strokeColor === '#e03131')).toHaveLength(0); // highlights alone draw no path
    const wide = diagramSkeletons({ kind: 'BINARY_TREE', data: '[-10,9,20]' }) as El[];
    expect(wide.filter((e) => e.type === 'ellipse').every((e) => (e.width ?? 0) * 0.7 - 10 >= (e.label?.text.length ?? 0) * 0.6 * (e.label?.fontSize ?? 18))).toBe(true);

    const grid = diagramSkeletons({ kind: 'GRID', data: '{"cells":[["1","0"],["0","1"]],"fills":{"1":"GREEN"},"path":[[0,0],[0,1],[1,1]],"boxes":1}' }) as El[];
    expect(grid.filter((e) => e.type === 'rectangle').map((e) => e.backgroundColor)).toEqual([PALETTE.GREEN, 'transparent', 'transparent', PALETTE.GREEN]);
    expect(grid.find((e) => e.type === 'arrow')?.points).toEqual([[0, 0], [44, 0], [44, 44]]);

    const graph = diagramSkeletons({ kind: 'GRAPH', data: '{"nodes":["a","b","c"],"edges":[["a","b"],["b","c"]],"directed":true,'
      + '"colors":{"a":"GREEN"},"highlight":["c"],"highlightEdges":[["b","c"]],"layout":"LAYERS"}' }) as El[];
    const nodes = graph.filter((e) => e.type === 'ellipse');
    expect(nodes.map((e) => e.backgroundColor)).toEqual([PALETTE.GREEN, '#d0ebff', '#ffec99']);
    expect(nodes.map((e) => e.x)).toEqual([0, 114, 228]); // one layer per step along the chain
    expect(graph.filter((e) => e.strokeColor === '#e03131')).toHaveLength(1);
    const loop = diagramSkeletons({ kind: 'GRAPH', data: '{"nodes":["0","1"],"edges":[["1","1"],["0","1"]],"directed":true}' }) as El[];
    expect(loop.filter((e) => e.type === 'arrow')).toHaveLength(2); // a self-loop is drawn too
  });

  it('keeps reciprocal graph edges apart and bends edges round nodes in their way', () => {
    type Arrow = Shape & { points?: number[][] };
    const middle = (a: Arrow) => { const p = a.points![1]; return [a.x! + p[0], a.y! + p[1]]; };
    const pair = (diagramSkeletons({ kind: 'GRAPH', data: '{"nodes":["0","1"],"edges":[["0","1"],["1","0"]],"directed":true}' }) as Arrow[])
      .filter((e) => e.type === 'arrow');
    expect(pair.map((a) => a.points!.length)).toEqual([3, 3]); // both curved
    const [m1, m2] = pair.map(middle);
    expect(Math.hypot(m1[0] - m2[0], m1[1] - m2[1])).toBeGreaterThan(20); // to opposite sides, so both show
    const oneWay = (diagramSkeletons({ kind: 'GRAPH', data: '{"nodes":["0","1"],"edges":[["0","1"]],"directed":true}' }) as Arrow[])
      .filter((e) => e.type === 'arrow');
    expect(oneWay[0].points).toHaveLength(2); // straight when nothing is in the way

    // Five nodes on a line: the LAYERS layout of a chain with a long edge 0 → 4 that would cross 1, 2 and 3.
    const chain = (diagramSkeletons({ kind: 'GRAPH', data: '{"nodes":["0","1","2","3","4"],'
      + '"edges":[["0","1"],["1","2"],["2","3"],["3","4"],["0","4"]],"directed":true,"layout":"LAYERS"}' }) as Arrow[]);
    const long = chain.filter((e) => e.type === 'arrow')[4];
    expect(long.points).toHaveLength(3);
    expect(Math.abs(middle(long)[1] - 22)).toBeGreaterThan(22 + 20); // swings clear of the nodes' centre line
  });

  it('draws intervals, points, triangles and n-ary trees', () => {
    type El = Shape & { text?: string; width?: number; y?: number };
    const iv = diagramSkeletons({ kind: 'INTERVALS', data: '{"intervals":[[1,3],[2,6],[4,8]],"highlight":[1]}' }) as El[];
    expect(labels(iv, 'rectangle')).toEqual(['[1,3]', '[2,6]', '[4,8]']);
    expect(iv.filter((e) => e.type === 'rectangle').map((e) => e.backgroundColor)).toEqual([PALETTE.BLUE, '#ffec99', PALETTE.BLUE]);
    expect(iv.filter((e) => e.type === 'rectangle').map((e) => e.y)).toEqual([0, 34, 0]); // overlaps get their own lane
    const huge = diagramSkeletons({ kind: 'INTERVALS', data: '{"intervals":[[0,1000000000],[5,10]]}' }) as El[];
    expect(Math.max(...huge.filter((e) => e.type === 'rectangle').map((e) => e.width ?? 0))).toBeLessThan(500);
    const rows = diagramSkeletons({ kind: 'INTERVALS', data: '{"rows":[{"label":"A","intervals":[[0,2],[5,10]]},{"label":"B","intervals":[[1,5]]}]}' }) as El[];
    expect(rows.filter((e) => e.type === 'rectangle')).toHaveLength(3);
    expect(rows.filter((e) => e.type === 'text').map((e) => e.text)).toEqual(expect.arrayContaining(['A', 'B']));

    const plane = diagramSkeletons({ kind: 'POINTS', data: '{"points":[[1,3],[-2,2]],"highlight":[1],"edges":[[0,1]]}' }) as El[];
    expect(plane.filter((e) => e.type === 'ellipse')).toHaveLength(2);
    expect(plane.filter((e) => e.type === 'text').map((e) => e.text)).toEqual(expect.arrayContaining(['(1,3)', '(-2,2)']));
    const lineOf = diagramSkeletons({ kind: 'POINTS', data: '{"points":[[0],[5],[9]],"labels":["a","","c"]}' }) as El[];
    expect(lineOf.filter((e) => e.type === 'ellipse')).toHaveLength(3);

    expect(labels(diagramSkeletons({ kind: 'TRIANGLE', data: '{"rows":[[1],[1,1],[1,2,1]]}' }), 'rectangle')).toHaveLength(6);
    const trie = diagramSkeletons({ kind: 'NARY_TREE', data: '{"root":{"label":"","children":[{"label":"a","mark":true,"children":[{"label":"t"}]},{"label":"b"}]}}' }) as El[];
    expect(labels(trie, 'ellipse')).toEqual(['', 'a', 't', 'b']);
    expect(trie.filter((e) => e.type === 'arrow')).toHaveLength(3);
  });

  it('lays out panels with captions, an arrow between them and their own kinds', () => {
    type El = Shape & { id?: string; text?: string };
    const els = diagramSkeletons({ kind: 'LINKED_LIST', data: '{"panels":[{"caption":"Before","values":[1,2]},{"caption":"After","values":[2,1]}],"arrow":true}' }) as El[];
    expect(els.filter((e) => e.type === 'text').map((e) => e.text)).toEqual(expect.arrayContaining(['Before', 'After']));
    expect(labels(els, 'rectangle')).toEqual(['1', '2', '2', '1']);
    const trees = diagramSkeletons({ kind: 'BINARY_TREE', data: '{"panels":[{"values":[1,2]},{"kind":"ARRAY","values":[1,2]}]}' }) as El[];
    const ids = trees.filter((e) => e.id).map((e) => e.id);
    expect(new Set(ids).size).toBe(ids.length); // node ids stay unique across panels
    expect(trees.filter((e) => e.type === 'rectangle')).toHaveLength(2);
    expect(diagramSkeletons({ kind: 'ARRAY', data: '{"panels":[{"kind":"NONE"}]}' })).toBeNull();
  });

  it('draws every diagram in the bundled problem definitions', () => {
    const files = import.meta.glob('../../../backend/src/main/resources/problems/definitions/*.json', { eager: true, import: 'default' });
    const failures: string[] = [];
    let drawn = 0;
    for (const [path, def] of Object.entries(files)) {
      (def as { examples: { diagram: Diagram | null }[] }).examples.forEach((e, i) => {
        if (!e.diagram || e.diagram.kind === 'NONE') return;
        drawn++;
        if (!diagramSkeletons(e.diagram)) failures.push(`${path.split('/').pop()} example ${i + 1}`);
      });
    }
    expect(failures).toEqual([]);
    expect(drawn).toBeGreaterThan(500);
  });

  it('returns null for NONE and data it cannot read', () => {
    expect(diagramSkeletons({ kind: 'NONE', data: '' })).toBeNull();
    expect(diagramSkeletons({ kind: 'BINARY_TREE', data: 'not json' })).toBeNull();
    expect(diagramSkeletons({ kind: 'BINARY_TREE', data: '[]' })).toBeNull();
    expect(diagramSkeletons({ kind: 'GRID', data: '[1,2]' })).toBeNull();
    expect(diagramSkeletons(null)).toBeNull();
  });
});
