import { Anchor, Button, Card, Group, Modal, Stack, Text, Title } from '@mantine/core';
import { IconArrowLeft, IconPencil } from '@tabler/icons-react';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import type { PracticeQuestion } from '../practice';
import { PracticeSet } from './PracticeSet';

/** A sidebar link: the `ReferenceSection` it goes to and its (shorter) label. */
export interface Section { id: string; label: string }

/** What a page passes on from the Problems page. */
export interface ReferenceProps { title: string; onBack: () => void }

/** The address's `#practice` = the practice popup is open; any other `#id` is a section to open at. */
const PRACTICE = '#practice';

/** A section counts as reached once its top is this close to the window's (just below the fixed heading). */
const REACHED_PX = 190;

/** Scrolls to a section; the space the header needs is its `scroll-margin-top` in styles.css. */
const jumpTo = (id: string, behavior: ScrollBehavior) =>
  document.getElementById(id)?.scrollIntoView({ behavior });

/** The section being read: the last one whose top has reached the heading; the last of all at the page's end. */
function currentSection(sections: Section[]): string {
  // A short last section can't reach the top of the window, so the end of the page counts as being in it.
  const page = document.documentElement;
  if (window.scrollY > 0 && window.scrollY + window.innerHeight >= page.scrollHeight - 2) return sections[sections.length - 1].id;
  const reached = sections.filter((s) => (document.getElementById(s.id)?.getBoundingClientRect().top ?? Infinity) <= REACHED_PX);
  return (reached.at(-1) ?? sections[0]).id;
}

/** The page's sections as links down the left, in view while the content scrolls, with the one being read marked. */
function SectionNav({ sections }: { sections: Section[] }) {
  const { search } = useLocation();
  const [active, setActive] = useState(sections[0].id);
  // While a click's scroll is still running, the clicked section stays marked rather than each one passed.
  const settling = useRef<ReturnType<typeof setTimeout> | null>(null);
  const settle = () => {
    if (settling.current) clearTimeout(settling.current);
    settling.current = setTimeout(() => { settling.current = null; }, 150);
  };

  useEffect(() => {
    // Each scroll event during a click's scroll restarts the wait; it ends 150 ms after the last one.
    const onScroll = () => (settling.current ? settle() : setActive(currentSection(sections)));
    window.addEventListener('scroll', onScroll, { passive: true });
    // The page can already be part-way down without scrolling again, e.g. after a reload.
    const opened = setTimeout(onScroll, 100);
    return () => {
      clearTimeout(opened);
      window.removeEventListener('scroll', onScroll);
      if (settling.current) clearTimeout(settling.current);
      settling.current = null;
    };
  }, [sections]);

  return (
    <nav aria-label="On this page" className="section-nav">
      {/* `replace`: the browser's Back leaves the page instead of stepping through the sections visited. */}
      {sections.map((s) => (
        <Link key={s.id} to={{ search, hash: s.id }} replace className="section-link"
          aria-current={s.id === active ? 'location' : undefined} onClick={() => { setActive(s.id); settle(); }}>
          {s.label}
        </Link>
      ))}
    </nav>
  );
}

/** One titled card of a reference page; `id` is what the sidebar jumps to. */
export function ReferenceSection({ id, title, hint, children }: {
  id: string; title: string; hint?: ReactNode; children: ReactNode;
}) {
  return (
    <Card id={id} component="section" className="reference-section">
      <Title order={3}>{title}</Title>
      {hint && <Text size="sm" c="dimmed" mt={4}>{hint}</Text>}
      <div style={{ marginTop: 'var(--mantine-spacing-md)' }}>{children}</div>
    </Card>
  );
}

/**
 * A reference page's frame: the way back, its title, **Practice** (its questions in a popup) and the sidebar of sections.
 * `#practice` in the address opens the popup and `#id` a section, which is how Nikolai's `open_reference_page` does it.
 */
export function ReferencePage({ title, onBack, sections, practice, children }: ReferenceProps & {
  sections: Section[];
  practice: { setId: string; questions: PracticeQuestion[]; placeholder: string };
  children: ReactNode;
}) {
  const { search, hash, key } = useLocation();
  const navigate = useNavigate();
  /** Whether the page has settled, so later jumps can scroll smoothly. */
  const loaded = useRef(false);
  /** The popup's state lives in the address, so a link (or Nikolai) can open it. */
  const showPractice = (shown: boolean) => navigate({ search, hash: shown ? PRACTICE : '' }, { replace: true });

  useEffect(() => {
    if (!hash || hash === PRACTICE) {
      loaded.current = true;
      return;
    }
    // After the first paint, and at once when the page opens: a smooth scroll started while it loads gets dropped.
    const timer = setTimeout(() => {
      jumpTo(hash.slice(1), loaded.current ? 'smooth' : 'instant');
      loaded.current = true;
    }, loaded.current ? 0 : 50);
    return () => clearTimeout(timer);
  }, [hash, key]); // key: asked again for the same section

  return (
    <Stack gap="md" className="reference">
      {/* Fixed under the app header; only the content below it scrolls. */}
      <div className="reference-head">
        <Anchor component="button" type="button" size="sm" onClick={onBack}>
          <Group gap={4}><IconArrowLeft size={14} />Back to problems</Group>
        </Anchor>
        <Group justify="space-between" mt={4} wrap="nowrap">
          <Title order={2}>{title}</Title>
          <Button leftSection={<IconPencil size={16} />} style={{ flexShrink: 0 }} onClick={() => showPractice(true)}>Practice</Button>
        </Group>
      </div>
      {/* The content scrolls with the window; the sidebar stays put. */}
      <div className="reference-body">
        <SectionNav sections={sections} />
        <Stack gap="md" className="reference-content">{children}</Stack>
      </div>
      {/* Unmounted while closed: reopening reads the saved progress and starts at the first unmarked question. */}
      <Modal opened={hash === PRACTICE} onClose={() => showPractice(false)} size="xl" padding="lg"
        title={<Title order={3}>{title}: practice</Title>}>
        <PracticeSet {...practice} />
      </Modal>
    </Stack>
  );
}
