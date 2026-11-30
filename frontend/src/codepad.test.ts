import { describe, expect, it } from 'vitest';
import { describeTestInput, problemStarter, starterSelection } from './codepad';
import type { CodingProblem } from './types';

const problem = (over: Partial<CodingProblem> = {}): CodingProblem => ({
  topic: 'Trees', title: 'Max Depth', spokenPrompt: 'Find the depth.', statement: 'Given `root`, return its depth.',
  examples: [], constraints: [], language: 'JAVA', tests: null, compare: null,
  signature: { className: 'Solution', methods: [{ name: 'maxDepth', parameters: [{ name: 'root', type: 'TREE_NODE' }], returnType: 'INT' }] },
  ...over,
});

describe('problemStarter', () => {
  it('writes the Java class and method with the node class as comments', () => {
    const src = problemStarter('JAVA', 'Question 1 · Max Depth', problem());
    expect(src).toBe([
      '// Question 1 · Max Depth', '', 'import java.util.*;', '',
      '// Definition for a binary tree node.', '// class TreeNode {', '//     int val;', '//     TreeNode left;',
      '//     TreeNode right;', '//     TreeNode(int val) { this.val = val; }', '// }', '',
      'class Solution {', '    public int maxDepth(TreeNode root) {', '        ', '    }', '}', '',
    ].join('\n'));
  });

  it('writes Python with type hints, and a design class with its constructor', () => {
    const src = problemStarter('PYTHON', 'Q2', problem({
      signature: {
        className: 'LRUCache', methods: [
          { name: 'LRUCache', parameters: [{ name: 'capacity', type: 'INT' }], returnType: 'VOID' },
          { name: 'get', parameters: [{ name: 'key', type: 'INT' }], returnType: 'INT' },
          { name: 'put', parameters: [{ name: 'key', type: 'INT' }, { name: 'value', type: 'INT' }], returnType: 'VOID' },
        ],
      },
    }));
    expect(src).toContain('from typing import List, Optional');
    expect(src).not.toContain('TreeNode');
    expect(src).toContain('class LRUCache:\n    def __init__(self, capacity: int):\n        pass\n');
    expect(src).toContain('    def get(self, key: int) -> int:\n        pass\n');
    expect(src).toContain('    def put(self, key: int, value: int) -> None:\n        pass\n');
    expect(problemStarter('JAVA', 'Q2', problem({ signature: { className: 'LRUCache', methods: [
      { name: 'LRUCache', parameters: [{ name: 'capacity', type: 'INT' }], returnType: 'VOID' }] } })))
      .toContain('    public LRUCache(int capacity) {');
  });

  it('defines each node class the signature uses once', () => {
    const src = problemStarter('PYTHON', 'Q', problem({ signature: { className: 'Solution', methods: [
      { name: 'merge', parameters: [{ name: 'lists', type: 'LIST_NODE_ARRAY' }, { name: 'head', type: 'LIST_NODE' }], returnType: 'LIST_NODE' }] } }));
    expect(src.match(/# class ListNode:/g)).toHaveLength(1);
    expect(src).toContain('def merge(self, lists: List[Optional[ListNode]], head: Optional[ListNode]) -> Optional[ListNode]:');
  });

  it('falls back to the statement as a comment for SQL', () => {
    expect(problemStarter('SQL', 'Q', problem())).toBe('-- Q\n--\n-- Given `root`, return its depth.\n\n');
  });
});

describe('starterSelection', () => {
  it('puts the cursor inside the Java method body and selects Python\'s pass', () => {
    const java = problemStarter('JAVA', 'Q', problem());
    const j = starterSelection(java, 'JAVA')!;
    expect(java.slice(0, j.anchor).endsWith('maxDepth(TreeNode root) {\n        ')).toBe(true);
    const py = problemStarter('PYTHON', 'Q', problem());
    const p = starterSelection(py, 'PYTHON')!;
    expect(py.slice(p.anchor, p.head)).toBe('pass');
    expect(starterSelection('// just a comment\n', 'JAVA')).toBeNull();
  });
});

describe('describeTestInput', () => {
  it('names each argument, and lists the calls of a design problem', () => {
    expect(describeTestInput(problem(), '[[3,9,20,null,null,15,7]]')).toBe('root = [3,9,20,null,null,15,7]');
    const design = problem({ signature: { className: 'MinStack', methods: [
      { name: 'MinStack', parameters: [], returnType: 'VOID' },
      { name: 'push', parameters: [{ name: 'val', type: 'INT' }], returnType: 'VOID' },
    ] } });
    expect(describeTestInput(design, '[["MinStack",[]],["push",[-2]]]')).toBe('MinStack(), push(-2)');
    expect(describeTestInput(problem(), 'not json')).toBe('not json');
  });
});
