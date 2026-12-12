import { convertToExcalidrawElements } from '@excalidraw/excalidraw';
import type { ExcalidrawElement, FileId } from '@excalidraw/excalidraw/element/types';
import type { BinaryFileData, DataURL } from '@excalidraw/excalidraw/types';
import { BOARD_FONT } from './whiteboardLibrary';

/**
 * Icons on the whiteboard, shared by the component palette (ComponentPanel) and Nikolai's drawings
 * (src/nikolaiRender.ts): where icon files live, the list of cloud icons, and how an icon is placed (an image, an
 * invisible box arrows bind to carrying `customData.component`, and a label below, grouped). Only imported by the
 * lazily loaded editor chunk.
 */

export type Cloud = 'AWS' | 'Azure' | 'GCP';

export interface CloudIcon {
  /** Core icons are ours (public/whiteboard-core); AWS/Azure are the vendors' (public/whiteboard-icons). */
  provider: Cloud | 'Core';
  category: string;
  name: string;
  file: string;
}

export const ICON_BASE = `${import.meta.env.BASE_URL}whiteboard-icons/`;
export const CORE_ICON_BASE = `${import.meta.env.BASE_URL}whiteboard-core/`;
export const iconUrl = (icon: CloudIcon) => (icon.provider === 'Core' ? CORE_ICON_BASE : ICON_BASE) + icon.file;
export const iconMime = (icon: CloudIcon) => (icon.file.endsWith('.svg') ? 'image/svg+xml' : icon.file.endsWith('.webp') ? 'image/webp' : 'image/png');

/**
 * The cloud icon list, written next to the icons by scripts/import-cloud-icons.py. The icons are not in the
 * repository (their licences cover diagrams, not redistribution), so a fresh clone has none: then this is empty
 * and the AWS/Azure tabs explain how to add them. Fetched once and shared.
 */
let cloudIconsPromise: Promise<CloudIcon[]> | null = null;
export function loadCloudIcons(): Promise<CloudIcon[]> {
  cloudIconsPromise ??= fetch(`${ICON_BASE}index.json`)
    .then((r) => (r.ok ? r.json() : []))
    .then((list) => (Array.isArray(list) ? (list as CloudIcon[]) : []))
    .catch(() => []);
  return cloudIconsPromise;
}
export const ICON_SIZE = 96;
export const STROKE = '#1e1e1e';

/** What the outline calls the icon: its service name, with the provider when the name doesn't say. */
export function componentName(icon: CloudIcon) {
  if (icon.provider === 'Core') return icon.name;
  if (icon.provider === 'AWS') return /^(AWS|Amazon)\b/.test(icon.name) ? icon.name : `AWS ${icon.name}`;
  if (icon.provider === 'GCP') return /^(Google|Cloud)\b/.test(icon.name) ? icon.name : `Google Cloud ${icon.name}`;
  return /^(Azure|Microsoft)\b/i.test(icon.name) ? icon.name : `Azure ${icon.name}`;
}

/** Breaks long service names over lines of about 22 characters, so labels stay near the icon's width. */
export function wrap(name: string) {
  const lines: string[] = [];
  for (const word of name.split(' ')) {
    const last = lines.length - 1;
    if (last >= 0 && (lines[last] + ' ' + word).length <= 22) lines[last] += ' ' + word;
    else lines.push(word);
  }
  return lines.join('\n');
}

export const fileId = (icon: CloudIcon) => `icon:${icon.file}` as FileId;

/** An icon's elements at the origin; `label` replaces the service name under it (Nikolai names what it is for). */
export function iconTemplate(icon: CloudIcon, caption = icon.name): readonly ExcalidrawElement[] {
  const group = 'icon';
  const [image, body, label] = convertToExcalidrawElements([
    {
      type: 'image', x: 0, y: 0, width: ICON_SIZE, height: ICON_SIZE, fileId: fileId(icon), status: 'saved',
      groupIds: [group], customData: { decoration: true },
    },
    // Excalidraw doesn't bind arrows to images, so an invisible box over the icon is what arrows attach to and
    // what the outline reports. Filled (at zero opacity): arrows only bind from inside shapes with a fill.
    {
      type: 'rectangle', x: 0, y: 0, width: ICON_SIZE, height: ICON_SIZE, strokeColor: 'transparent',
      backgroundColor: '#ffffff', fillStyle: 'solid', opacity: 0, groupIds: [group],
      customData: { component: componentName(icon) },
    },
    {
      type: 'text', x: 0, y: ICON_SIZE + 8, text: wrap(caption), fontSize: 16, fontFamily: BOARD_FONT, textAlign: 'center',
      strokeColor: STROKE, groupIds: [group], customData: { iconLabel: true },
    },
  ], { regenerateIds: false });
  return [image, body, { ...label, x: ICON_SIZE / 2 - label.width / 2 }];
}

/** Each icon's image, fetched once and handed to the editor as an image file. */
const files = new Map<string, Promise<BinaryFileData>>();

export function iconFile(icon: CloudIcon): Promise<BinaryFileData> {
  let file = files.get(icon.file);
  if (!file) {
    file = fetch(iconUrl(icon))
      .then((res) => {
        if (!res.ok) throw new Error(`Couldn't load the ${icon.name} icon`);
        return res.arrayBuffer();
      })
      .then((bytes) => new Promise<BinaryFileData>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve({
          id: fileId(icon), mimeType: iconMime(icon), dataURL: reader.result as DataURL, created: Date.now(),
        });
        reader.onerror = () => reject(reader.error);
        reader.readAsDataURL(new Blob([bytes], { type: iconMime(icon) }));
      }));
    file.catch(() => files.delete(icon.file));
    files.set(icon.file, file);
  }
  return file;
}

export const newId = () => crypto.randomUUID().replace(/-/g, '').slice(0, 20);

/** Copies a template with fresh ids (shapes, groups and label links), centred on (cx, cy). */
export function instantiate(template: readonly ExcalidrawElement[], cx: number, cy: number): ExcalidrawElement[] {
  const ids = new Map<string, string>();
  const id = (old: string) => ids.get(old) ?? ids.set(old, newId()).get(old)!;
  const groups = new Map<string, string>();
  const group = (old: string) => groups.get(old) ?? groups.set(old, newId()).get(old)!;
  const minX = Math.min(...template.map((e) => e.x));
  const minY = Math.min(...template.map((e) => e.y));
  const maxX = Math.max(...template.map((e) => e.x + e.width));
  const maxY = Math.max(...template.map((e) => e.y + e.height));
  const dx = cx - (minX + maxX) / 2;
  const dy = cy - (minY + maxY) / 2;
  const now = Date.now();
  return template.map((e) => ({
    ...e,
    id: id(e.id),
    x: e.x + dx,
    y: e.y + dy,
    groupIds: e.groupIds.map(group),
    boundElements: e.boundElements?.map((b) => ({ ...b, id: id(b.id) })) ?? null,
    ...('containerId' in e && e.containerId ? { containerId: id(e.containerId) } : {}),
    seed: Math.floor(Math.random() * 2 ** 31),
    version: 1,
    versionNonce: Math.floor(Math.random() * 2 ** 31),
    updated: now,
  }) as ExcalidrawElement);
}
