import { Text } from '@mantine/core';
import { useState, type PointerEvent } from 'react';
import { formatOps, GROWTHS, tierOf, type Growth } from '../bigO';

/** The drawing's own units; the SVG scales to the width it gets. */
const WIDTH = 640;
const HEIGHT = 380;
/** The plot area, leaving room for the axis on the left and the labels on top and at the right. */
const PLOT = { left: 44, right: 556, top: 30, bottom: 340 };
/** The axes' ends, chosen so that every curve is told apart. */
const MAX_N = 20;
const MAX_OPS = 60;
/** Cubic is left to the table: its curve would sit on top of 2ⁿ here. */
const CURVES = GROWTHS.filter((g) => g.notation !== 'O(n³)');

/** From n and operations to positions in the drawing. */
const x = (n: number) => PLOT.left + ((n - 1) / (MAX_N - 1)) * (PLOT.right - PLOT.left);
const y = (ops: number) => PLOT.bottom - (ops / MAX_OPS) * (PLOT.bottom - PLOT.top);

/** The curve up to where it leaves the top of the chart, and that last point. */
function trace(growth: Growth) {
  const points: string[] = [];
  let end = { n: 1, ops: growth.ops(1) };
  for (let n = 1; n <= MAX_N + 1e-9; n += 0.05) {
    const ops = growth.ops(n);
    if (ops > MAX_OPS) {
      // Up to exactly where it crosses the top, so steep curves don't stop short.
      const share = (MAX_OPS - end.ops) / (ops - end.ops);
      end = { n: end.n + (n - end.n) * share, ops: MAX_OPS };
      points.push(`${x(end.n).toFixed(1)},${y(MAX_OPS).toFixed(1)}`);
      break;
    }
    end = { n, ops };
    points.push(`${x(n).toFixed(1)},${y(ops).toFixed(1)}`);
  }
  return { points: points.join(' '), end, leavesTop: end.n < MAX_N - 0.1 };
}

/** The curves never change, so they are worked out once. */
const TRACES = CURVES.map((growth) => ({ growth, ...trace(growth) }));

/** How the number of operations grows with n: a labelled curve per notation, coloured by tier, values on hover. */
export function ComplexityChart() {
  /** The n under the pointer; null when it is elsewhere. */
  const [n, setN] = useState<number | null>(null);
  /** Finds the whole n nearest the pointer. */
  const move = (e: PointerEvent<SVGSVGElement>) => {
    const box = e.currentTarget.getBoundingClientRect();
    // From screen pixels to the drawing's units.
    const at = ((e.clientX - box.left) / box.width) * WIDTH;
    const nearest = Math.round(1 + ((at - PLOT.left) / (PLOT.right - PLOT.left)) * (MAX_N - 1));
    setN(Math.min(MAX_N, Math.max(1, nearest)));
  };

  return (
    <div className="complexity-chart">
      <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="img" onPointerMove={move} onPointerLeave={() => setN(null)}
        aria-label="Operations against input size: constant and logarithmic stay flat, linear and n log n climb steadily, quadratic, exponential and factorial shoot up. The table below has the values.">
        {/* Axes: operations with their grid lines, then n. */}
        {[0, 20, 40, 60].map((ops) => (
          <g key={ops}>
            <line className="complexity-grid" x1={PLOT.left} x2={PLOT.right} y1={y(ops)} y2={y(ops)} />
            <text className="complexity-tick" x={PLOT.left - 8} y={y(ops) + 4} textAnchor="end">{ops}</text>
          </g>
        ))}
        {[1, 5, 10, 15, 20].map((t) => (
          <text key={t} className="complexity-tick" x={x(t)} y={PLOT.bottom + 18} textAnchor="middle">{t}</text>
        ))}
        <text className="complexity-tick" x={(PLOT.left + PLOT.right) / 2} y={HEIGHT - 4} textAnchor="middle">Input size (n)</text>
        <text className="complexity-tick" x={4} y={12}>Operations</text>
        {n !== null && <line className="complexity-cursor" x1={x(n)} x2={x(n)} y1={PLOT.top} y2={PLOT.bottom} />}
        {/* Each curve and its label: above the plot where it leaves the top, else at its right end. */}
        {TRACES.map(({ growth, points, end, leavesTop }) => (
          <g key={growth.notation} data-tier={tierOf(growth.notation)}>
            <polyline className="complexity-line" points={points} />
            <text className="complexity-label" x={leavesTop ? x(end.n) - (growth.notation === 'O(n!)' ? 10 : 0) : x(end.n) + 8}
              y={leavesTop ? PLOT.top - 8 : y(end.ops) + 4} textAnchor={leavesTop ? 'middle' : 'start'}>
              {growth.notation}
            </text>
          </g>
        ))}
      </svg>
      {/* Always there, so the page doesn't move when the pointer comes in. */}
      <div className="complexity-readout">
        {n === null ? <Text size="sm" c="dimmed">Move over the chart to compare operations at each n.</Text> : (
          <>
            <Text size="sm" fw={600}>n = {n}</Text>
            {CURVES.map((g) => (
              <Text key={g.notation} size="sm" span className="tabular">
                <Text span inherit fw={600}>{formatOps(g.ops(n))}</Text> <Text span inherit c="dimmed">{g.notation}</Text>
              </Text>
            ))}
          </>
        )}
      </div>
    </div>
  );
}
