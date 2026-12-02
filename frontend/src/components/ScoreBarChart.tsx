import { Stack, Text, Tooltip } from '@mantine/core';
import { IconChevronDown, IconChevronRight } from '@tabler/icons-react';
import type { ReactNode } from 'react';
import { formatAverage } from '../progress';

export interface ScoreBar {
  key: string;
  label: string;
  /** Small text under the label, e.g. "3 questions". */
  detail?: string;
  /** 0-10; null draws no bar (e.g. a phase never reached). */
  value: number | null;
  /** The hover card's body (the label is its title). */
  tooltip?: ReactNode;
  /** Shown under the row when it is opened; rows without it can't be opened. */
  expanded?: ReactNode;
}

const TICKS = [0, 2, 4, 6, 8, 10];

/**
 * Scores out of 10 as horizontal bars, one row per item in the order given, on a shared 0-10 axis with a hover card
 * per row and the value printed at the bar's end. One series, so no legend: the card title names it. Rows with
 * `expanded` open and close on click (`open` / `onToggle`). Colours are `--score-bar` in styles.css.
 */
export function ScoreBarChart({ bars, open, onToggle }: {
  bars: ScoreBar[];
  open?: string | null;
  onToggle?: (key: string) => void;
}) {
  return (
    <div className="score-chart">
      {bars.map((b) => {
        const expandable = b.expanded !== undefined && onToggle !== undefined;
        const isOpen = expandable && open === b.key;
        const row = (
          <div className={`score-row${expandable ? ' clickable' : ''}`} role={expandable ? 'button' : 'img'}
            tabIndex={expandable ? 0 : undefined} aria-expanded={expandable ? isOpen : undefined}
            aria-label={`${b.label}: ${b.value === null ? 'no score' : `${formatAverage(b.value)} out of 10`}`}
            onClick={expandable ? () => onToggle(b.key) : undefined}
            onKeyDown={expandable ? (e) => {
              if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                onToggle(b.key);
              }
            } : undefined}>
            <div className="score-label">
              {expandable && (isOpen ? <IconChevronDown size={14} /> : <IconChevronRight size={14} />)}
              <div style={{ minWidth: 0 }}>
                <Text size="sm" fw={500} truncate>{b.label}</Text>
                {b.detail && <Text size="xs" c="dimmed" truncate>{b.detail}</Text>}
              </div>
            </div>
            <div className="score-track">
              {TICKS.map((t) => <div key={t} className="score-grid" style={{ left: `${t * 10}%` }} />)}
              {b.value !== null && b.value > 0 && <div className="score-bar" style={{ width: `${b.value * 10}%` }} />}
              <Text size="sm" fw={600} className="score-value tabular"
                style={{ left: `calc(${(b.value ?? 0) * 10}% + 6px)` }}>
                {formatAverage(b.value)}
              </Text>
            </div>
          </div>
        );
        return (
          <div key={b.key}>
            {b.tooltip ? (
              <Tooltip withinPortal multiline position="top-start" label={
                <Stack gap={2}>
                  <Text size="xs" fw={600}>{b.label}</Text>
                  {b.tooltip}
                </Stack>
              }>{row}</Tooltip>
            ) : row}
            {isOpen && <div className="score-expanded">{b.expanded}</div>}
          </div>
        );
      })}
      <div className="score-row score-axis" aria-hidden>
        <div className="score-label" />
        <div className="score-track">
          {TICKS.map((t) => (
            <Text key={t} size="xs" c="dimmed" className="score-tick tabular" style={{ left: `${t * 10}%` }}>{t}</Text>
          ))}
        </div>
      </div>
    </div>
  );
}
