import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { renderWithMantine } from '../test/render';
import { codingEntries, designEntries } from '../catalog';
import CatalogBrowser from './CatalogBrowser';
import ProblemChooser, { type ChoiceMode } from './ProblemChooser';

const DESIGN = designEntries([
  { slug: 'url-shortener', title: 'URL Shortener', description: 'Turns long links into short ones.', prompt: 'Design it.',
    aliases: ['tinyurl'], topics: ['Scalability & Performance', 'Caching'], companies: ['google'], lastAttempt: null, solved: false },
  { slug: 'chat-system', title: 'Chat Messaging System', description: 'Real-time messaging.', prompt: 'Design it.',
    aliases: ['whatsapp'], topics: ['Distributed Systems'], companies: [],
    lastAttempt: { at: new Date(Date.now() - 2 * 86_400_000).toISOString(), status: 'ANSWERED', score: 6 }, solved: true },
]);
const CODING = codingEntries([
  { id: 1, slug: 'two-sum', title: 'Two Sum', difficulty: 'EASY', kind: 'FUNCTION', concepts: ['Hashing'],
    companies: [], written: true, summary: 'Find two numbers that add up to a target.', lastAttempt: null, solved: false },
  { id: 2, slug: 'lru-cache', title: 'LRU Cache', difficulty: 'MEDIUM', kind: 'DESIGN', concepts: ['Design'],
    companies: [], written: false, summary: null, lastAttempt: null, solved: false },
  { id: 3, slug: 'word-ladder', title: 'Word Ladder', difficulty: 'HARD', kind: 'FUNCTION', concepts: ['Graphs'],
    companies: [], written: false, summary: null, lastAttempt: null, solved: false },
]);

const view = (e: { title: string }) => <div>Problem body of {e.title}</div>;
const rows = () => screen.getAllByRole('article');

describe('CatalogBrowser', () => {
  it('lists every problem as a card with name, description and topics, filterable by topic', async () => {
    renderWithMantine(<CatalogBrowser opened onClose={() => {}} title="System design problems" topicLabel="Topics"
      entries={DESIGN} loading={false} max={1} value={[]} onChange={() => {}} />);
    const first = within(rows()[0]);
    expect(first.getByText('URL Shortener')).toBeTruthy();
    expect(first.getByText('Turns long links into short ones.')).toBeTruthy();
    expect(first.getByText('Caching')).toBeTruthy();
    expect(within(rows()[1]).getByText(/Done 2 days ago · 6\/10/)).toBeTruthy();

    await userEvent.click(screen.getByRole('button', { name: /Filters/ }));
    await userEvent.click(screen.getByText('Distributed Systems · 1'));
    expect(screen.getByText('1 of 2 problems')).toBeTruthy();
    // Done closes the panel; the filter stays.
    const panelDone = screen.getAllByRole('button', { name: 'Done' }).find((b) => b.closest('.mantine-Popover-dropdown'))!;
    await userEvent.click(panelDone);
    expect(screen.queryByText('Distributed Systems · 1')).toBeNull();
    expect(screen.getByText('1 of 2 problems')).toBeTruthy();
    expect(rows()).toHaveLength(1);
    // The active filter shows under the search, and removing it brings everything back.
    await userEvent.click(screen.getByRole('button', { name: 'Remove filter Distributed Systems' }));
    expect(screen.getByText('2 of 2 problems')).toBeTruthy();
  });

  it('offers only Select for system design problems, and selecting closes the catalog', async () => {
    const onChange = vi.fn();
    const onClose = vi.fn();
    renderWithMantine(<CatalogBrowser opened onClose={onClose} title="System design problems" topicLabel="Topics"
      entries={DESIGN} loading={false} max={1} value={[]} onChange={onChange} />);
    expect(screen.queryByRole('button', { name: /Show problem/ })).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'Select Chat Messaging System' }));
    expect(onChange).toHaveBeenCalledWith(['chat-system']);
    expect(onClose).toHaveBeenCalled();
  });

  it('shows a coding problem in its own window and chooses it from there', async () => {
    const onChange = vi.fn();
    renderWithMantine(<CatalogBrowser opened onClose={() => {}} title="Coding problems" topicLabel="Concepts"
      entries={CODING} loading={false} max={2} value={[]} onChange={onChange} renderProblem={view} />);
    await userEvent.click(screen.getByRole('button', { name: 'Show problem LRU Cache' }));
    const body = screen.getByText('Problem body of LRU Cache');
    const dialog = body.closest('section') as HTMLElement;
    await userEvent.click(within(dialog).getByRole('button', { name: 'Choose LRU Cache' }));
    expect(onChange).toHaveBeenCalledWith(['lru-cache']);
  });

  it('marks unwritten coding problems, filters by difficulty and caps the selection', async () => {
    function Harness() {
      const [value, setValue] = useState<string[]>([]);
      return <CatalogBrowser opened onClose={() => {}} title="Coding problems" topicLabel="Concepts" entries={CODING}
        loading={false} max={2} value={value} onChange={setValue} renderProblem={view} />;
    }
    renderWithMantine(<Harness />);
    expect(within(rows()[0]).getByText('Find two numbers that add up to a target.')).toBeTruthy();
    expect(within(rows()[1]).getByText(/Not written up yet/)).toBeTruthy();
    await userEvent.click(screen.getByRole('button', { name: /Filters/ }));
    await userEvent.click(screen.getByRole('radio', { name: 'Hard' }));
    expect(rows()).toHaveLength(1);
    expect(screen.getByRole('button', { name: /Filters/ }).textContent).toContain('1');
    await userEvent.click(screen.getByRole('radio', { name: 'Any' }));
    await userEvent.click(screen.getByRole('button', { name: 'Choose Two Sum' }));
    await userEvent.click(screen.getByRole('button', { name: 'Choose LRU Cache' }));
    expect(screen.getByText('Chosen 2 of 2:')).toBeTruthy();
    expect((screen.getByRole('button', { name: 'Choose Word Ladder' }) as HTMLButtonElement).disabled).toBe(true);
  });
});

describe('ProblemChooser', () => {
  it('switches between picking on a topic and choosing from the catalog', async () => {
    function Harness() {
      const [mode, setMode] = useState<ChoiceMode>('auto');
      const [value, setValue] = useState<string[]>(['chat-system']);
      return <ProblemChooser heading="Problem" hint="One system to design per interview." mode={mode}
        onModeChange={setMode} auto={<div>Topic picker</div>} entries={DESIGN} loading={false} max={1} value={value}
        onChange={setValue} browserTitle="System design problems" topicLabel="Topics" />;
    }
    renderWithMantine(<Harness />);
    expect(screen.getByText('Topic picker')).toBeTruthy();
    await userEvent.click(screen.getByText('Choose from the catalog'));
    expect(screen.queryByText('Topic picker')).toBeNull();
    const card = screen.getByText('Chat Messaging System').closest('.mantine-Paper-root') as HTMLElement;
    expect(within(card).getByText('Real-time messaging.')).toBeTruthy();
    await userEvent.click(screen.getByRole('button', { name: 'Remove Chat Messaging System' }));
    expect(screen.getByRole('button', { name: /Browse 2 problems/ })).toBeTruthy();
  });

  it('opens the catalog at exactly the size of the form it sits in', async () => {
    vi.spyOn(Element.prototype, 'getBoundingClientRect').mockReturnValue(
      { width: 1100, height: 720, top: 0, left: 0, right: 1100, bottom: 720, x: 0, y: 0, toJSON: () => ({}) });
    renderWithMantine(
      <div className="mantine-Modal-content">
        <ProblemChooser heading="Problem" hint="One system to design per interview." mode="choose" onModeChange={() => {}}
          auto={null} entries={DESIGN} loading={false} max={1} value={[]} onChange={() => {}}
          browserTitle="System design problems" topicLabel="Topics" />
      </div>);
    await userEvent.click(screen.getByRole('button', { name: /Browse 2 problems/ }));
    const content = (await screen.findByText('System design problems')).closest('.pinned-modal') as HTMLElement;
    expect(content.style.height).toBe('720px');
    vi.restoreAllMocks();
  });
});
