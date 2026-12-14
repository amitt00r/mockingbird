import { describe, expect, it } from 'vitest';
import { nikolaiDrawnIds, type SceneElement } from './nikolaiDiagram';

const el = (id: string, more: Record<string, unknown> = {}) =>
  ({ id, type: 'rectangle', isDeleted: false, groupIds: [], customData: undefined, ...more }) as SceneElement;

describe('nikolaiDrawnIds', () => {
  it('finds everything he drew and leaves the user\'s shapes', () => {
    const scene = [
      el('title', { type: 'text', customData: { nikolaiDrawn: true } }),
      // an icon drawn before the tag: body with his node id, image and caption in its group
      el('body', { groupIds: ['g1'], customData: { nikolaiId: 'api' } }),
      el('image', { type: 'image', groupIds: ['g1'] }),
      el('caption', { type: 'text', groupIds: ['g1'] }),
      el('box', { customData: { nikolaiDrawn: true } }),
      el('boxLabel', { type: 'text', containerId: 'box' }),
      el('userArrow', { type: 'arrow', startBinding: { elementId: 'mine' }, endBinding: { elementId: 'body' } }),
      el('mine'),
      el('mineLabel', { type: 'text', containerId: 'mine' }),
      el('gone', { isDeleted: true, customData: { nikolaiDrawn: true } }),
    ];
    expect([...nikolaiDrawnIds(scene)].sort())
      .toEqual(['body', 'box', 'boxLabel', 'caption', 'image', 'title', 'userArrow']);
  });

  it('finds nothing on a board he never drew on', () => {
    expect(nikolaiDrawnIds([el('a'), el('b', { type: 'arrow', startBinding: { elementId: 'a' } })]).size).toBe(0);
  });
});
