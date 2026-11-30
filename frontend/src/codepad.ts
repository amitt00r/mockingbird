import type { CodeLanguage, CodeMethod, CodingProblem, ValueType } from './types';

/**
 * The interview room's code editor data, kept apart from the CodeMirror component (like `whiteboard.ts`) so the room
 * can track drafts without loading the editor. One buffer per main question, carried through its follow-ups.
 */
export interface CodeBuffer {
  language: CodeLanguage;
  source: string;
  /** The source as last sent with an answer ('' if never sent): unchanged code isn't sent again. */
  submittedSource: string;
}

export const CODE_LANGUAGES: { value: CodeLanguage; label: string }[] = [
  { value: 'JAVA', label: 'Java' },
  { value: 'PYTHON', label: 'Python' },
  { value: 'SQL', label: 'SQL' },
];

export const languageLabel = (language: CodeLanguage) =>
  CODE_LANGUAGES.find((l) => l.value === language)?.label ?? language;

/** Matches the backend's `TurnCode.MAX_SOURCE_CHARS`. */
export const MAX_SOURCE_CHARS = 50_000;

export const isCodeEmpty = (buffer: CodeBuffer | null) => !buffer || buffer.source.trim() === '';

/** Has code that hasn't been sent yet. */
export const isCodeDirty = (buffer: CodeBuffer | null) =>
  !!buffer && !isCodeEmpty(buffer) && buffer.source !== buffer.submittedSource;

const LAST_LANGUAGE_KEY = 'code:language';

/** The language the candidate picked last, for questions that don't name one. */
export function lastLanguage(): CodeLanguage {
  const raw = localStorage.getItem(LAST_LANGUAGE_KEY);
  return CODE_LANGUAGES.some((l) => l.value === raw) ? (raw as CodeLanguage) : 'JAVA';
}

export function rememberLanguage(language: CodeLanguage) {
  localStorage.setItem(LAST_LANGUAGE_KEY, language);
}

const draftKey = (interviewId: number, questionTurnId: number) => `code:${interviewId}:${questionTurnId}`;

export function loadCodeDraft(interviewId: number, questionTurnId: number): CodeBuffer | null {
  try {
    const raw = localStorage.getItem(draftKey(interviewId, questionTurnId));
    if (!raw) return null;
    const draft = JSON.parse(raw) as Partial<CodeBuffer>;
    if (!CODE_LANGUAGES.some((l) => l.value === draft.language) || typeof draft.source !== 'string') return null;
    return { language: draft.language!, source: draft.source, submittedSource: draft.submittedSource ?? '' };
  } catch {
    return null;
  }
}

export function saveCodeDraft(interviewId: number, questionTurnId: number, buffer: CodeBuffer) {
  try {
    localStorage.setItem(draftKey(interviewId, questionTurnId), JSON.stringify(buffer));
  } catch {
    // Storage full or unavailable: the draft just isn't kept across reloads.
  }
}

export function clearCodeDrafts(interviewId: number) {
  const prefix = `code:${interviewId}:`;
  Object.keys(localStorage).filter((k) => k.startsWith(prefix)).forEach((k) => localStorage.removeItem(k));
}

/** Line-comment marker per language. */
const COMMENT: Record<CodeLanguage, string> = { JAVA: '//', PYTHON: '#', SQL: '--' };

/** Wraps prose into lines of at most `width` characters (long words stay whole). */
function wrap(text: string, width: number): string[] {
  const lines: string[] = [];
  for (const paragraph of text.split(/\n+/)) {
    let line = '';
    for (const word of paragraph.split(/\s+/).filter(Boolean)) {
      if (line && line.length + 1 + word.length > width) {
        lines.push(line);
        line = word;
      } else {
        line = line ? `${line} ${word}` : word;
      }
    }
    if (line) lines.push(line);
  }
  return lines;
}

/**
 * A comment block with a title line and the question wrapped to about 80 columns, in the language's comment syntax,
 * so the candidate can read the question right where they code.
 */
export function questionComment(language: CodeLanguage, title: string, question: string): string {
  const c = COMMENT[language];
  return [`${c} ${title}`, `${c}`, ...wrap(question, 80).map((l) => `${c} ${l}`)].join('\n') + '\n';
}

/** What a new buffer starts with: the question comment, then a blank line to write in. */
export const starterSource = (language: CodeLanguage, title: string, question: string) =>
  `${questionComment(language, title, question)}\n`;

/**
 * Rewrites whole-line comments from one language's syntax to another's (the question comments and the candidate's
 * own), so switching language keeps them valid comments.
 */
export function convertComments(source: string, from: CodeLanguage, to: CodeLanguage): string {
  if (from === to) return source;
  const marker = COMMENT[from].replace(/[/]/g, '\\/');
  return source.replace(new RegExp(`^(\\s*)${marker}`, 'gm'), `$1${COMMENT[to]}`);
}

/* ---- Coding round problems: the class and methods to implement, written out per language ---- */

const JAVA_TYPES: Record<ValueType, string> = {
  VOID: 'void', INT: 'int', LONG: 'long', DOUBLE: 'double', BOOLEAN: 'boolean', CHAR: 'char', STRING: 'String',
  INT_ARRAY: 'int[]', LONG_ARRAY: 'long[]', DOUBLE_ARRAY: 'double[]', BOOLEAN_ARRAY: 'boolean[]', CHAR_ARRAY: 'char[]',
  STRING_ARRAY: 'String[]', INT_MATRIX: 'int[][]', CHAR_MATRIX: 'char[][]', STRING_MATRIX: 'String[][]',
  INT_LIST: 'List<Integer>', STRING_LIST: 'List<String>', INT_LIST_LIST: 'List<List<Integer>>',
  STRING_LIST_LIST: 'List<List<String>>', TREE_NODE: 'TreeNode', LIST_NODE: 'ListNode', GRAPH_NODE: 'Node',
  TREE_NODE_LIST: 'List<TreeNode>', LIST_NODE_ARRAY: 'ListNode[]',
};

const PYTHON_TYPES: Record<ValueType, string> = {
  VOID: 'None', INT: 'int', LONG: 'int', DOUBLE: 'float', BOOLEAN: 'bool', CHAR: 'str', STRING: 'str',
  INT_ARRAY: 'List[int]', LONG_ARRAY: 'List[int]', DOUBLE_ARRAY: 'List[float]', BOOLEAN_ARRAY: 'List[bool]',
  CHAR_ARRAY: 'List[str]', STRING_ARRAY: 'List[str]', INT_MATRIX: 'List[List[int]]', CHAR_MATRIX: 'List[List[str]]',
  STRING_MATRIX: 'List[List[str]]', INT_LIST: 'List[int]', STRING_LIST: 'List[str]', INT_LIST_LIST: 'List[List[int]]',
  STRING_LIST_LIST: 'List[List[str]]', TREE_NODE: 'Optional[TreeNode]', LIST_NODE: 'Optional[ListNode]',
  GRAPH_NODE: "Optional['Node']", TREE_NODE_LIST: 'List[Optional[TreeNode]]',
  LIST_NODE_ARRAY: 'List[Optional[ListNode]]',
};

type NodeClass = 'TreeNode' | 'ListNode' | 'Node';

const NODE_OF: Partial<Record<ValueType, NodeClass>> = {
  TREE_NODE: 'TreeNode', TREE_NODE_LIST: 'TreeNode', LIST_NODE: 'ListNode', LIST_NODE_ARRAY: 'ListNode',
  GRAPH_NODE: 'Node',
};

/** The node classes, as comments: the platform defines them, the candidate only needs their fields. */
const NODE_DEFINITIONS: Record<'JAVA' | 'PYTHON', Record<NodeClass, string[]>> = {
  JAVA: {
    TreeNode: ['Definition for a binary tree node.', 'class TreeNode {', '    int val;', '    TreeNode left;',
      '    TreeNode right;', '    TreeNode(int val) { this.val = val; }', '}'],
    ListNode: ['Definition for a singly linked list node.', 'class ListNode {', '    int val;', '    ListNode next;',
      '    ListNode(int val) { this.val = val; }', '}'],
    Node: ['Definition for a graph node.', 'class Node {', '    int val;', '    List<Node> neighbors;',
      '    Node(int val) { this.val = val; this.neighbors = new ArrayList<>(); }', '}'],
  },
  PYTHON: {
    TreeNode: ['Definition for a binary tree node.', 'class TreeNode:',
      '    def __init__(self, val=0, left=None, right=None):', '        self.val = val', '        self.left = left',
      '        self.right = right'],
    ListNode: ['Definition for a singly linked list node.', 'class ListNode:',
      '    def __init__(self, val=0, next=None):', '        self.val = val', '        self.next = next'],
    Node: ['Definition for a graph node.', 'class Node:', '    def __init__(self, val=0, neighbors=None):',
      '        self.val = val', '        self.neighbors = neighbors if neighbors is not None else []'],
  },
};

/** The node classes a signature uses, in a fixed order. */
function nodeClasses(problem: CodingProblem): NodeClass[] {
  const used = new Set<NodeClass>();
  for (const m of problem.signature?.methods ?? []) {
    for (const t of [m.returnType, ...(m.parameters ?? []).map((p) => p.type)]) {
      const node = NODE_OF[t];
      if (node) used.add(node);
    }
  }
  return (['TreeNode', 'ListNode', 'Node'] as NodeClass[]).filter((n) => used.has(n));
}

const javaMethod = (className: string, m: CodeMethod) => {
  const params = (m.parameters ?? []).map((p) => `${JAVA_TYPES[p.type] ?? 'Object'} ${p.name}`).join(', ');
  const head = m.name === className ? `public ${className}(${params})`
    : `public ${JAVA_TYPES[m.returnType] ?? 'void'} ${m.name}(${params})`;
  return [`    ${head} {`, '        ', '    }'];
};

const pythonMethod = (className: string, m: CodeMethod) => {
  const params = ['self', ...(m.parameters ?? []).map((p) => `${p.name}: ${PYTHON_TYPES[p.type] ?? 'object'}`)].join(', ');
  const head = m.name === className ? `def __init__(${params}):`
    : `def ${m.name}(${params}) -> ${PYTHON_TYPES[m.returnType] ?? 'None'}:`;
  return [`    ${head}`, '        pass'];
};

/**
 * What a coding problem's buffer starts with: a title comment, the node classes it uses as comments, and the class
 * with its methods written out and empty, ready to fill in. SQL (never asked for a problem) gets the statement as a
 * comment instead.
 */
export function problemStarter(language: CodeLanguage, title: string, problem: CodingProblem): string {
  const className = problem.signature?.className || 'Solution';
  const methods = problem.signature?.methods ?? [];
  if (language === 'SQL' || methods.length === 0) return starterSource(language, title, problem.statement);
  const c = COMMENT[language];
  const lines = [`${c} ${title}`, ''];
  if (language === 'JAVA') lines.push('import java.util.*;', '');
  else lines.push('from typing import List, Optional', '');
  for (const node of nodeClasses(problem)) {
    lines.push(...NODE_DEFINITIONS[language][node].map((l) => `${c} ${l}`), '');
  }
  if (language === 'JAVA') {
    lines.push(`class ${className} {`);
    methods.forEach((m, i) => lines.push(...(i ? [''] : []), ...javaMethod(className, m)));
    lines.push('}');
  } else {
    lines.push(`class ${className}:`);
    methods.forEach((m, i) => lines.push(...(i ? [''] : []), ...pythonMethod(className, m)));
  }
  return `${lines.join('\n')}\n`;
}

/**
 * Where the cursor starts in an untouched problem buffer: inside the first method's body (Java), or selecting its
 * `pass` so typing replaces it (Python). Null: the end of the buffer.
 */
export function starterSelection(source: string, language: CodeLanguage): { anchor: number; head: number } | null {
  if (language === 'PYTHON') {
    const at = source.indexOf('        pass\n');
    return at < 0 ? null : { anchor: at + 8, head: at + 12 };
  }
  if (language === 'JAVA') {
    const at = source.indexOf('{\n        \n');
    return at < 0 ? null : { anchor: at + 10, head: at + 10 };
  }
  return null;
}

/**
 * A test's JSON input as the candidate reads it: `nums = [2,7,11,15], target = 9`, or for a design problem the calls,
 * `LRUCache(2), put(1, 1), get(1)` (as the backend's `CodeRunner.describeInput`).
 */
export function describeTestInput(problem: CodingProblem, input: string): string {
  let values: unknown;
  try {
    values = JSON.parse(input);
  } catch {
    return input;
  }
  if (!Array.isArray(values)) return input;
  const className = problem.signature?.className || 'Solution';
  const methods = problem.signature?.methods ?? [];
  const show = (v: unknown) => JSON.stringify(v);
  if (methods.some((m) => m.name === className)) {
    return values.map((call) => Array.isArray(call)
      ? `${String(call[0])}(${(Array.isArray(call[1]) ? call[1] : []).map(show).join(', ')})` : show(call)).join(', ');
  }
  const params = methods[0]?.parameters ?? [];
  return values.map((v, i) => `${params[i]?.name ?? `arg${i + 1}`} = ${show(v)}`).join(', ');
}
