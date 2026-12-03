import { Alert } from '@mantine/core';
import { IconClockExclamation } from '@tabler/icons-react';
import { useEffect, useState } from 'react';

/**
 * An info notice once the interview clock (`base` seconds plus time since `since`) passes the interview's planned
 * length. Ticks on its own, like `Clock`, so the room doesn't re-render every second; dismissible, and stays
 * dismissed for this room visit.
 */
export function OvertimeAlert({ plannedMinutes, base, since, frozen = null }: {
  plannedMinutes: number;
  base: number;
  since: number | null;
  frozen?: number | null;
}) {
  const [now, setNow] = useState(() => Date.now());
  const [dismissed, setDismissed] = useState(false);
  const limit = plannedMinutes * 60;
  const over = base >= limit;
  useEffect(() => {
    if (dismissed || over || plannedMinutes <= 0 || since === null || frozen !== null) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [dismissed, over, plannedMinutes, since, frozen]);

  const live = since === null ? 0 : Math.max(0, Math.floor((now - since) / 1000));
  const total = base + (frozen ?? live);
  if (dismissed || plannedMinutes <= 0 || total < limit) return null;
  return (
    <Alert color="accent" variant="light" p="xs" icon={<IconClockExclamation size={18} />} className="room-control"
      title="Over time" withCloseButton onClose={() => setDismissed(true)}>
      This interview was planned for {plannedMinutes} minutes and you have gone past that. Take your time to finish,
      or wrap up and end the interview.
    </Alert>
  );
}
