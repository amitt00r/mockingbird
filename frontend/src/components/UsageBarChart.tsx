import { Box, Group, Stack, Text, Tooltip } from '@mantine/core';
import { axisTicks, DAY_SERIES, dayTotal, formatDay, formatTokens, type DaySeriesKey } from '../billing';
import type { DayUsage } from '../types';

/**
 * Tokens per day as bars, stacked by series in their fixed colour order (`DAY_SERIES`), one bar per day of the range
 * with a hover tooltip per day. A legend shows for two or more series; with one, the card's title names it.
 * Colours are the `--usage-*` variables in styles.css (light and dark steps).
 */
export function UsageBarChart({ days, series, height = 220 }: {
  days: DayUsage[];
  series: readonly DaySeriesKey[];
  height?: number;
}) {
  const shown = DAY_SERIES.filter((s) => series.includes(s.key));
  const ticks = axisTicks(Math.max(0, ...days.map((d) => dayTotal(d, series))));
  const top = ticks.at(-1) ?? 0;
  // About ten date labels whatever the range, always including the last day.
  const labelEvery = Math.max(1, Math.ceil(days.length / 10));
  const labelled = (i: number) => (days.length - 1 - i) % labelEvery === 0;

  return (
    <Stack gap="xs" className="usage-chart">
      {shown.length > 1 && (
        <Group gap="md">
          {shown.map((s) => (
            <Group key={s.key} gap={6}>
              <span className={`usage-swatch usage-${s.key}`} />
              <Text size="xs">{s.label}</Text>
            </Group>
          ))}
        </Group>
      )}
      <div className="usage-plot" style={{ height }}>
        <div className="usage-axis">
          {[...ticks].reverse().map((t) => <Text key={t} size="xs" c="dimmed" className="tabular">{formatTokens(t)}</Text>)}
        </div>
        <div className="usage-area">
          {ticks.map((t) => (
            <div key={t} className="usage-grid" style={{ bottom: `${top ? (t / top) * 100 : 0}%` }} />
          ))}
          <div className="usage-bars">
            {days.map((d) => {
              const total = dayTotal(d, series);
              return (
                <Tooltip key={d.date} withinPortal multiline label={
                  <Stack gap={2}>
                    <Text size="xs" fw={600}>{formatDay(d.date, true)}</Text>
                    {shown.map((s) => (
                      <Group key={s.key} gap={6} justify="space-between" wrap="nowrap">
                        <Group gap={6} wrap="nowrap">
                          <span className={`usage-swatch usage-${s.key}`} />
                          <Text size="xs">{s.label}</Text>
                        </Group>
                        <Text size="xs" className="tabular">{d[s.key].toLocaleString()}</Text>
                      </Group>
                    ))}
                    {shown.length > 1 && (
                      <Text size="xs" fw={600} className="tabular">Total {total.toLocaleString()} tokens</Text>
                    )}
                  </Stack>
                }>
                  <div className="usage-column" role="img"
                    aria-label={`${formatDay(d.date)}: ${total.toLocaleString()} tokens`}>
                    {total > 0 && (
                      <div className="usage-bar" style={{ height: `${(total / top) * 100}%` }}>
                        {shown.filter((s) => d[s.key] > 0).map((s) => (
                          <div key={s.key} className={`usage-segment usage-${s.key}`}
                            style={{ flexGrow: d[s.key] }} />
                        ))}
                      </div>
                    )}
                  </div>
                </Tooltip>
              );
            })}
          </div>
        </div>
      </div>
      <Box className="usage-dates">
        {days.map((d, i) => (
          <Text key={d.date} size="xs" c="dimmed" className="usage-date">{labelled(i) ? formatDay(d.date) : ''}</Text>
        ))}
      </Box>
    </Stack>
  );
}
