import { Button, type ButtonProps } from '@mantine/core';
import { IconUserPlus } from '@tabler/icons-react';
import { useState } from 'react';
import { setActiveCandidate } from '../candidates';
import CandidateFormModal from './CandidateFormModal';

/**
 * Enrols a candidate in place: opens the add-candidate dialog rather than going to the Candidates page, and makes the
 * new candidate the active one. Shown where nobody is enrolled yet (the landing page and the header).
 */
export default function AddCandidateButton({ iconSize = 16, ...props }: ButtonProps & { iconSize?: number }) {
  const [adding, setAdding] = useState(false);
  return (
    <>
      <Button leftSection={<IconUserPlus size={iconSize} />} {...props} onClick={() => setAdding(true)}>
        Add candidate
      </Button>
      <CandidateFormModal opened={adding} candidate={null} onClose={() => setAdding(false)}
        onSaved={(saved) => setActiveCandidate(saved.id)} />
    </>
  );
}
