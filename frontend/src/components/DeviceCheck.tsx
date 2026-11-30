import { Group, Progress, Stack, Text } from '@mantine/core';
import { IconMicrophone, IconMicrophoneOff } from '@tabler/icons-react';
import DeviceSelects from './DeviceSelects';
import { useMicLevel } from './useMicLevel';

/**
 * The lobby's device check: camera and microphone pickers plus a live microphone level bar. The camera preview
 * itself is the room's (`useCamera`, which follows the same choice); `cameraNotice` is its fallback message.
 * While `enabled` the mic check holds the microphone; turn it off on Join so dictation can open it.
 */
export default function DeviceCheck({ enabled, cameraNotice }: { enabled: boolean; cameraNotice?: string | null }) {
  const mic = useMicLevel(enabled);
  return (
    <Stack gap="xs">
      <DeviceSelects enabled={enabled} />
      {cameraNotice && <Text size="xs" c="orange">{cameraNotice}</Text>}
      <Stack gap={4}>
        <Group gap="xs" wrap="nowrap">
          {mic.error ? <IconMicrophoneOff size={18} color="var(--mantine-color-red-6)" /> : <IconMicrophone size={18} />}
          <Progress value={mic.level * 100} color={mic.level > 0.85 ? 'orange' : 'teal'}
            transitionDuration={60} style={{ flex: 1 }} aria-label="Microphone level" />
        </Group>
        <Text size="xs" c={mic.error ? 'red' : 'dimmed'}>
          {mic.error ?? 'Say something: the bar should move while you speak. Your choices are remembered in this browser.'}
        </Text>
      </Stack>
    </Stack>
  );
}
