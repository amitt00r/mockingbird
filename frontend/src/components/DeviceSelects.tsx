import { Select, SimpleGrid, Stack, Text } from '@mantine/core';
import { IconMicrophone, IconVideo } from '@tabler/icons-react';
import { setDeviceId, useDeviceId, useMediaDevices, type DeviceKind } from '../mediaDevices';

/** Camera and microphone pickers; the choice is remembered in this browser (`mediaDevices.ts`). */
export default function DeviceSelects({ enabled }: { enabled: boolean }) {
  const { cameras, microphones, error } = useMediaDevices(enabled);
  return (
    <Stack gap={4}>
      <SimpleGrid cols={{ base: 1, sm: 2 }} spacing="md">
        <DeviceSelect kind="videoinput" label="Camera" devices={cameras} icon={<IconVideo size={16} />} />
        <DeviceSelect kind="audioinput" label="Microphone" devices={microphones} icon={<IconMicrophone size={16} />} />
      </SimpleGrid>
      {error && <Text size="xs" c="red">{error}</Text>}
    </Stack>
  );
}

/** The select's value for "no particular device" (stored as no entry). */
const DEFAULT = 'default';

function DeviceSelect({ kind, label, devices, icon }: {
  kind: DeviceKind;
  label: string;
  devices: MediaDeviceInfo[];
  icon: React.ReactNode;
}) {
  const stored = useDeviceId(kind);
  // A remembered device that isn't connected right now shows as the default (and is used as such).
  const value = devices.some((d) => d.deviceId === stored) ? stored : DEFAULT;
  return (
    <Select label={label} leftSection={icon} allowDeselect={false} value={value}
      onChange={(v) => setDeviceId(kind, !v || v === DEFAULT ? '' : v)}
      data={[
        { value: DEFAULT, label: 'System default' },
        ...devices.map((d, i) => ({ value: d.deviceId, label: d.label || `${label} ${i + 1}` })),
      ]} />
  );
}
