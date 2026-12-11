import { useRef, useState, type KeyboardEvent, type PointerEvent, type ReactNode } from 'react';

const KEY = 'code:split';
const MIN = 25;
const MAX = 70;
const clamp = (n: number) => Math.min(MAX, Math.max(MIN, n));

function savedSplit(): number {
  const n = Number(localStorage.getItem(KEY));
  return Number.isFinite(n) && n > 0 ? clamp(n) : 42;
}

/**
 * Two panes side by side (the coding problem and the code editor or whiteboard) with a draggable divider; the left pane's share
 * (25-70%) is remembered per browser. Arrow keys move the divider when it has focus.
 */
export default function CodeSplit({ left, right, label = 'Resize problem and code' }:
  { left: ReactNode; right: ReactNode; label?: string }) {
  const [split, setSplit] = useState(savedSplit);
  const box = useRef<HTMLDivElement>(null);
  const dragging = useRef(false);

  const update = (n: number) => {
    const next = clamp(n);
    setSplit(next);
    localStorage.setItem(KEY, String(Math.round(next)));
  };
  const onPointerDown = (e: PointerEvent<HTMLDivElement>) => {
    dragging.current = true;
    e.currentTarget.setPointerCapture(e.pointerId);
  };
  const onPointerMove = (e: PointerEvent<HTMLDivElement>) => {
    const rect = box.current?.getBoundingClientRect();
    if (!dragging.current || !rect || rect.width === 0) return;
    update(((e.clientX - rect.left) / rect.width) * 100);
  };
  const onPointerUp = (e: PointerEvent<HTMLDivElement>) => {
    dragging.current = false;
    e.currentTarget.releasePointerCapture(e.pointerId);
  };
  const onKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
    if (e.key === 'ArrowLeft') update(split - 2);
    else if (e.key === 'ArrowRight') update(split + 2);
    else return;
    e.preventDefault();
  };

  return (
    <div className="code-split" ref={box} style={{ gridTemplateColumns: `${split}% 8px minmax(0, 1fr)` }}>
      <div className="split-pane">{left}</div>
      <div className="split-handle" role="separator" aria-orientation="vertical" aria-label={label}
        aria-valuemin={MIN} aria-valuemax={MAX} aria-valuenow={Math.round(split)} tabIndex={0}
        onPointerDown={onPointerDown} onPointerMove={onPointerMove} onPointerUp={onPointerUp} onKeyDown={onKeyDown} />
      <div className="split-pane">{right}</div>
    </div>
  );
}
