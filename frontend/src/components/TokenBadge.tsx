import { Badge, Tooltip } from '@mantine/core';
import { IconCoins } from '@tabler/icons-react';
import { formatTokens } from '../billing';

/** AI tokens as a coloured badge with a coin icon; the exact count and what it covers on hover. Nothing for 0. */
export function TokenBadge({ tokens, label, size = 'md' }: { tokens: number; label: string; size?: 'sm' | 'md' | 'lg' }) {
  if (tokens <= 0) return null;
  return (
    <Tooltip label={`${label}: ${tokens.toLocaleString()} tokens`}>
      <Badge color="yellow" variant="light" size={size} tt="none" className="tabular"
        leftSection={<IconCoins size={size === 'sm' ? 12 : 14} />}>
        {formatTokens(tokens)} tokens
      </Badge>
    </Tooltip>
  );
}
