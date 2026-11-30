import { describe, expect, it } from 'vitest';
import { binaryTree, diagramSkeletons } from './problemDiagrams';

type Shape = { type: string; label?: { text: string }; x?: number; y?: number; backgroundColor?: string };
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

  it('returns null for NONE and data it cannot read', () => {
    expect(diagramSkeletons({ kind: 'NONE', data: '' })).toBeNull();
    expect(diagramSkeletons({ kind: 'BINARY_TREE', data: 'not json' })).toBeNull();
    expect(diagramSkeletons({ kind: 'BINARY_TREE', data: '[]' })).toBeNull();
    expect(diagramSkeletons({ kind: 'GRID', data: '[1,2]' })).toBeNull();
    expect(diagramSkeletons(null)).toBeNull();
  });
});
