import { convertToExcalidrawElements, exportToSvg } from '@excalidraw/excalidraw';
import { Image, Skeleton, useComputedColorScheme } from '@mantine/core';
import { useEffect, useState } from 'react';
import type { Diagram } from '../types';
import { diagramSkeletons } from './problemDiagrams';

/** Rendered SVGs as data URLs, per diagram and colour scheme: the same example is drawn once. */
const cache = new Map<string, Promise<string | null>>();

function render(diagram: Diagram, dark: boolean): Promise<string | null> {
  const key = `${dark}:${diagram.kind}:${diagram.data}`;
  let url: Promise<string | null> | undefined = cache.get(key);
  if (!url) {
    const skeletons = diagramSkeletons(diagram);
    const svg: Promise<SVGSVGElement> | null = skeletons === null ? null : exportToSvg({
      elements: convertToExcalidrawElements(skeletons, { regenerateIds: true }), files: null, exportPadding: 8,
      appState: { exportBackground: false, viewBackgroundColor: 'transparent', exportWithDarkMode: dark },
    });
    url = svg === null ? Promise.resolve(null)
      : svg.then((el) => `data:image/svg+xml;charset=utf-8,${encodeURIComponent(el.outerHTML)}`).catch(() => null);
    cache.set(key, url);
  }
  return url;
}

/**
 * A coding problem's example diagram, drawn in Excalidraw's hand-drawn style from the AI's data (no image is
 * generated). Exported to SVG rather than mounting an editor, so several examples stay cheap. Lazy-loaded with
 * Excalidraw; renders nothing when the data can't be drawn.
 */
export default function ProblemDiagram({ diagram, alt }: { diagram: Diagram; alt: string }) {
  const dark = useComputedColorScheme('light') === 'dark';
  const [src, setSrc] = useState<string | null | undefined>(undefined);
  useEffect(() => {
    let live = true;
    setSrc(undefined);
    render(diagram, dark).then((url) => live && setSrc(url));
    return () => { live = false; };
  }, [diagram.kind, diagram.data, dark]);

  if (src === undefined) return <Skeleton h={120} w={200} />;
  if (src === null) return null;
  return <Image src={src} alt={alt} className="problem-diagram" fit="contain" />;
}
