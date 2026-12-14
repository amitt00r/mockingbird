import type { ExcalidrawElement } from '@excalidraw/excalidraw/element/types';
import { afterEach, describe, expect, it } from 'vitest';
import { boardContent, loadDraft, outline, saveDraft, sceneVersion } from './whiteboard';

const el = (e: Partial<ExcalidrawElement> & { id: string; type: string }) =>
  ({ isDeleted: false, groupIds: [], customData: undefined, ...e }) as unknown as ExcalidrawElement;

describe('whiteboard outline', () => {
  it('names the ids of the nodes Nikolai drew, so he can connect to them later', () => {
    const scene = {
      elements: [
        el({ id: 'b1', type: 'rectangle', customData: { component: 'Cache', nikolaiId: 'cache' } }),
        el({ id: 'b2', type: 'rectangle', customData: { nikolaiId: 'api' } }),
        el({ id: 't2', type: 'text', containerId: 'b2', text: 'URL service' } as Partial<ExcalidrawElement> & { id: string; type: string }),
        el({ id: 'b3', type: 'rectangle', customData: { component: 'Relational DB' } }),
      ],
      files: {},
    };
    const text = outline(scene);
    expect(text).toContain('Components: Cache [id: cache]; Relational DB');
    expect(text).toContain('Labelled shapes: "URL service" (rectangle) [id: api]');
  });
});

describe('board content', () => {
  type Partial2 = Partial<ExcalidrawElement> & { id: string; type: string };
  const api = (x = 0, version = 1) => el({ id: 'b1', type: 'rectangle', x, y: 0, version,
    customData: { component: 'API server' } } as Partial2);
  const db = el({ id: 'b2', type: 'rectangle', version: 1, customData: { component: 'Relational DB' } } as Partial2);

  afterEach(() => localStorage.clear());

  it('ignores moving shapes but not adding one or relabelling', () => {
    const before = boardContent({ elements: [api(0), db], files: {} });
    expect(boardContent({ elements: [api(300, 7), db], files: {} })).toBe(before);
    expect(boardContent({ elements: [api(0), db, el({ id: 'b3', type: 'ellipse' })], files: {} })).not.toBe(before);
    const label = el({ id: 't1', type: 'text', containerId: 'b2', text: 'Orders' } as Partial2);
    expect(boardContent({ elements: [api(0), db, label], files: {} })).not.toBe(before);
    expect(boardContent(null)).toBe('');
  });

  it('remembers what was sent, also from drafts saved before content was kept', () => {
    const scene = { elements: [api(0), db], files: {} };
    saveDraft(1, 2, scene, boardContent(scene));
    expect(loadDraft(1, 2)?.submittedContent).toBe(boardContent(scene));

    localStorage.setItem('whiteboard:1:3', JSON.stringify({ scene: JSON.stringify(scene), submittedVersion: sceneVersion(scene) }));
    expect(loadDraft(1, 3)?.submittedContent).toBe(boardContent(scene));
    localStorage.setItem('whiteboard:1:4', JSON.stringify({ scene: JSON.stringify(scene), submittedVersion: 0 }));
    expect(loadDraft(1, 4)?.submittedContent).toBe('');
  });
});

describe('practice board', () => {
  it('is kept in memory for this tab, never in storage', async () => {
    const { loadScratch, saveScratch } = await import('./whiteboard');
    expect(loadScratch()).toBeNull();
    saveScratch({ elements: [], files: {} } as never);
    expect(loadScratch()).not.toBeNull();
    expect(localStorage.getItem('whiteboard:scratch')).toBeNull();
  });
});
