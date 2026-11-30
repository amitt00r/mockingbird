import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { renderWithMantine } from '../test/render';
import { Clock } from './Clock';

describe('Clock', () => {
  it('shows the planned total beside the time', () => {
    renderWithMantine(<Clock label="Interview" icon={null} since={null} base={754} limitMinutes={60} />);
    expect(screen.getByText('12:34')).toBeTruthy();
    expect(screen.getByText('/ 60 min')).toBeTruthy();
  });

  it('shows no total without a limit', () => {
    renderWithMantine(<Clock label="This question" icon={null} since={null} base={5} />);
    expect(screen.queryByText(/min$/)).toBeNull();
  });
});
