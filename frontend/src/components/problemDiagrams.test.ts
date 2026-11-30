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

  it('returns null for NONE and data it cannot read', () => {
    expect(diagramSkeletons({ kind: 'NONE', data: '' })).toBeNull();
    expect(diagramSkeletons({ kind: 'BINARY_TREE', data: 'not json' })).toBeNull();
    expect(diagramSkeletons({ kind: 'BINARY_TREE', data: '[]' })).toBeNull();
    expect(diagramSkeletons({ kind: 'GRID', data: '[1,2]' })).toBeNull();
    expect(diagramSkeletons(null)).toBeNull();
  });
});
