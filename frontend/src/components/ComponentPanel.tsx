import { CaptureUpdateAction, exportToSvg, serializeLibraryAsJSON } from '@excalidraw/excalidraw';
import type { ExcalidrawElement } from '@excalidraw/excalidraw/element/types';
import type { ExcalidrawImperativeAPI } from '@excalidraw/excalidraw/types';
import {
  Accordion, Badge, CloseButton, Image, SegmentedControl, SimpleGrid, Stack, Text, TextInput, UnstyledButton,
} from '@mantine/core';
import { IconSearch } from '@tabler/icons-react';
import { useEffect, useMemo, useState } from 'react';
import { CORE_ICONS } from './coreIcons';
import {
  componentName, iconFile, iconTemplate, iconUrl, instantiate, loadCloudIcons, type Cloud, type CloudIcon,
} from './boardIcons';
import { diagramComponents } from './diagramShapes';
import { coreComponents, type CoreGroup } from './whiteboardLibrary';

/**
 * The whiteboard's component panel (a tab of Excalidraw's sidebar): Core (basic shapes, whiteboardLibrary.ts; flowchart
 * and sequence diagram shapes, diagramShapes.ts, drawn as Nikolai draws them; then our
 * own system design and tool icons, coreIcons.ts, in public/whiteboard-core) and the official AWS, Azure and Google
 * Cloud architecture icons, cut down to the most-used services by scripts/import-cloud-icons.py (public/whiteboard-icons,
 * listed in its index.json), each grouped by category, with search. Click places a component in the middle of the
 * visible board; dragging drops it where it is released (as Excalidraw library data, which the editor accepts on drop).
 *
 * Icons are placed as an image, an invisible box over it (arrows bind to it; it carries `customData.component`, e.g.
 * "Amazon DynamoDB") and a label below (`customData.iconLabel`), grouped, so `outline()` in src/whiteboard.ts names
 * them and their connections.
 */

type Provider = 'Core' | 'AWS' | 'Azure' | 'GCP';

interface Item {
  key: string;
  name: string;
  /** Template elements, copied with fresh ids each time the item is placed. */
  elements: () => readonly ExcalidrawElement[];
  icon?: CloudIcon;
}

interface Group {
  category: string;
  items: Item[];
}

function libraryGroups(groups: CoreGroup[], prefix: string): Group[] {
  return groups.map(({ category, items }) => ({
    category,
    items: items.map((c) => ({ key: `${prefix}:${c.name}`, name: c.name, elements: () => c.elements })),
  }));
}

/** Core: the basic shapes, flowchart and sequence diagram shapes, then our icons (generic categories first, tools after). */
function coreGroups(): Group[] {
  return [
    ...libraryGroups(coreComponents(), 'core'),
    ...libraryGroups(diagramComponents(), 'core'),
    ...CORE_ICONS.map(({ category, icons }) => ({
      category,
      items: icons.map(([name, file]): Item => {
        const icon: CloudIcon = { provider: 'Core', category, name, file };
        let template: readonly ExcalidrawElement[] | null = null;
        return { key: `core:${file}`, name, icon, elements: () => (template ??= iconTemplate(icon)) };
      }),
    })),
  ];
}

function cloudGroups(icons: CloudIcon[], provider: Cloud): Group[] {
  const groups = new Map<string, Item[]>();
  for (const icon of icons) {
    if (icon.provider !== provider) continue;
    const items = groups.get(icon.category) ?? [];
    let template: readonly ExcalidrawElement[] | null = null;
    items.push({ key: icon.file, name: icon.name, icon, elements: () => (template ??= iconTemplate(icon)) });
    groups.set(icon.category, items);
  }
  return [...groups].map(([category, items]) => ({ category, items }));
}

/** Places an item in the middle of the part of the board not covered by the sidebar, nudging repeats apart. */
let lastPlace: { x: number; y: number; n: number } | null = null;

async function place(api: ExcalidrawImperativeAPI, item: Item) {
  if (item.icon) api.addFiles([await iconFile(item.icon)]);
  const { scrollX, scrollY, zoom, width, height } = api.getAppState();
  const sidebar = document.querySelector('.excalidraw .sidebar')?.getBoundingClientRect().width ?? 0;
  let x = (sidebar + width) / 2 / zoom.value - scrollX;
  let y = height / 2 / zoom.value - scrollY;
  const n = lastPlace && Math.abs(lastPlace.x - x) < 1 && Math.abs(lastPlace.y - y) < 1 ? lastPlace.n + 1 : 0;
  lastPlace = { x, y, n };
  x += n * 24;
  y += n * 24;

  const elements = instantiate(item.elements(), x, y);
  api.updateScene({
    elements: [...api.getSceneElementsIncludingDeleted(), ...elements],
    appState: {
      selectedElementIds: Object.fromEntries(elements.map((e) => [e.id, true as const])),
      selectedGroupIds: Object.fromEntries(elements.flatMap((e) => e.groupIds.slice(0, 1)).map((g) => [g, true])),
    },
    captureUpdate: CaptureUpdateAction.IMMEDIATELY,
  });
}

function onDragStart(event: React.DragEvent, api: ExcalidrawImperativeAPI, item: Item) {
  // The drop only carries elements; the image file has to be in the editor by the time it renders them.
  if (item.icon) iconFile(item.icon).then((file) => api.addFiles([file])).catch(() => {});
  event.dataTransfer.effectAllowed = 'copy';
  event.dataTransfer.setData('application/vnd.excalidrawlib+json', serializeLibraryAsJSON([
    { id: item.key, status: 'unpublished', created: Date.now(), elements: item.elements() },
  ]));
}

/** A Core shape's preview, drawn by Excalidraw itself (without a separate label, which the tile shows). */
const previews = new Map<string, Promise<string>>();

function preview(item: Item) {
  let url: Promise<string> | undefined = previews.get(item.key);
  if (!url) {
    const svg: Promise<SVGSVGElement> = exportToSvg({
      elements: item.elements().filter((e) => !e.customData?.iconLabel && !e.customData?.previewHidden), files: null, exportPadding: 4, skipInliningFonts: true,
      appState: { exportBackground: false, viewBackgroundColor: 'transparent' },
    });
    url = svg.then((el) => `data:image/svg+xml;charset=utf-8,${encodeURIComponent(el.outerHTML)}`);
    previews.set(item.key, url);
  }
  return url;
}

function Tile({ item, api }: { item: Item; api: ExcalidrawImperativeAPI | null }) {
  const [src, setSrc] = useState(item.icon ? iconUrl(item.icon) : null);
  useEffect(() => {
    if (item.icon) return;
    let live = true;
    preview(item).then((url) => live && setSrc(url));
    return () => { live = false; };
  }, [item]);

  return (
    <UnstyledButton
      className="component-tile"
      title={item.icon ? componentName(item.icon) : item.name}
      draggable={!!api}
      disabled={!api}
      onClick={() => api && place(api, item)}
      onDragStart={(e) => api && onDragStart(e, api, item)}
    >
      <Stack gap={4} align="center">
        <div className={item.icon ? 'component-thumb' : 'component-thumb core'}>
          {src && <Image src={src} alt="" loading="lazy" fit="contain" h="100%" draggable={false} />}
        </div>
        <Text size="xs" ta="center" lineClamp={2} lh={1.2}>{item.name}</Text>
      </Stack>
    </UnstyledButton>
  );
}

const PROVIDERS: Provider[] = ['Core', 'AWS', 'Azure', 'GCP'];
const isCloud = (p: Provider): p is Cloud => p !== 'Core';

export default function ComponentPanel({ api }: { api: ExcalidrawImperativeAPI | null }) {
  const [provider, setProvider] = useState<Provider>('Core');
  const [query, setQuery] = useState('');
  const [icons, setIcons] = useState<CloudIcon[] | null>(null);
  useEffect(() => {
    let live = true;
    loadCloudIcons().then((list) => live && setIcons(list));
    return () => { live = false; };
  }, []);
  const groups = useMemo(
    () => (isCloud(provider) ? cloudGroups(icons ?? [], provider) : coreGroups()),
    [provider, icons]);
  const missingIcons = isCloud(provider) && icons !== null && groups.length === 0;
  // Which categories the user has closed, per provider: every category starts open (the cloud ones too, which load
  // later), so the remembered state is what was collapsed, not what is open.
  const [closed, setClosed] = useState<Record<Provider, string[]>>({ Core: [], AWS: [], Azure: [], GCP: [] });

  const q = query.trim().toLowerCase();
  const shown = q
    ? groups
      .map((g) => ({ ...g, items: g.items.filter((i) => `${i.name} ${g.category}`.toLowerCase().includes(q)) }))
      .filter((g) => g.items.length)
    : groups;

  return (
    <Stack gap="xs" p="xs" className="component-panel">
      <SegmentedControl fullWidth size="xs" data={PROVIDERS} value={provider}
        onChange={(v) => setProvider(v as Provider)} />
      <TextInput
        size="xs"
        placeholder={`Search ${isCloud(provider) ? `${provider} icons` : 'components'}`}
        leftSection={<IconSearch size={14} />}
        rightSection={query && <CloseButton size="xs" aria-label="Clear search" onClick={() => setQuery('')} />}
        value={query}
        onChange={(e) => setQuery(e.currentTarget.value)}
      />
      <div className="component-list">
        {isCloud(provider) && icons === null && <Text size="sm" c="dimmed" ta="center" mt="md">Loading icons…</Text>}
        {missingIcons && (
          <Text size="sm" c="dimmed" ta="center" mt="md">
            {provider} icons aren't installed. Download the official icon packages and run
            {' '}<code>scripts/import-cloud-icons.py</code> (see <code>public/whiteboard-icons/README.md</code>).
          </Text>
        )}
        {!missingIcons && q && shown.length === 0 && (
          <Text size="sm" c="dimmed" ta="center" mt="md">Nothing matches "{query}".</Text>
        )}
        <Accordion
          multiple
          // Closed groups unmount, so only open ones render (and load) their icons.
          keepMounted={false}
          variant="default"
          chevronPosition="left"
          // While searching, every group with a match is open.
          value={q ? shown.map((g) => g.category) : groups.map((g) => g.category).filter((c) => !closed[provider].includes(c))}
          onChange={(value) => !q && setClosed((o) => ({
            ...o, [provider]: groups.map((g) => g.category).filter((c) => !value.includes(c)),
          }))}
        >
          {shown.map((g) => (
            <Accordion.Item key={g.category} value={g.category}>
              <Accordion.Control py={4}>
                <Text size="sm" fw={500} span>{g.category}</Text>{' '}
                <Badge size="xs" variant="light" color="gray">{g.items.length}</Badge>
              </Accordion.Control>
              <Accordion.Panel>
                <SimpleGrid cols={3} spacing={4} verticalSpacing={4}>
                  {g.items.map((item) => <Tile key={item.key} item={item} api={api} />)}
                </SimpleGrid>
              </Accordion.Panel>
            </Accordion.Item>
          ))}
        </Accordion>
      </div>
      <Text size="xs" c="dimmed" ta="center">Click to add, or drag onto the board</Text>
    </Stack>
  );
}
