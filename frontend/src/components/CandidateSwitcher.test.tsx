import { fireEvent, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api';
import { renderWithMantine } from '../test/render';
import { CandidateSwitcher } from './CandidateSwitcher';

describe('CandidateSwitcher', () => {
  afterEach(() => vi.restoreAllMocks());

  it('opens the add-candidate dialog in place while nobody is enrolled', async () => {
    vi.spyOn(api.candidates, 'list').mockResolvedValue([]);
    renderWithMantine(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route path="/" element={<CandidateSwitcher />} />
          <Route path="/candidates" element={<p>Candidates page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Add candidate' }));
    expect(await screen.findByRole('dialog')).toBeTruthy();
    expect(screen.queryByText('Candidates page')).toBeNull();
  });
});
