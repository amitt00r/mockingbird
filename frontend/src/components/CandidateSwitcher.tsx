import { Avatar, Button, Menu, Text } from '@mantine/core';
import { IconCheck, IconChevronDown, IconUserPlus, IconUsers } from '@tabler/icons-react';
import { Link } from 'react-router-dom';
import { setActiveCandidate, useCandidates } from '../candidates';

/** Header button with the active candidate: switch to another, or manage candidates. Everything follows the choice. */
export function CandidateSwitcher() {
  const { candidates, active } = useCandidates();
  if (!candidates) return null;
  if (!active) {
    return (
      <Button component={Link} to="/candidates" variant="default" leftSection={<IconUserPlus size={16} />}>
        Add candidate
      </Button>
    );
  }
  return (
    <Menu position="bottom-end" width={240} shadow="md">
      <Menu.Target>
        <Button variant="default" aria-label={`Candidate: ${active.name}`}
          leftSection={<Avatar name={active.name} color="initials" size={22} />}
          rightSection={<IconChevronDown size={14} />}>
          <Text span size="sm" maw={160} truncate>{active.name}</Text>
        </Button>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Label>Practising as</Menu.Label>
        {candidates.map((c) => (
          <Menu.Item key={c.id} onClick={() => setActiveCandidate(c.id)}
            leftSection={<Avatar name={c.name} color="initials" size={22} />}
            rightSection={c.id === active.id ? <IconCheck size={16} /> : null}>
            {c.name}
          </Menu.Item>
        ))}
        <Menu.Divider />
        <Menu.Item component={Link} to="/candidates" leftSection={<IconUsers size={16} />}>
          Manage candidates
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}
