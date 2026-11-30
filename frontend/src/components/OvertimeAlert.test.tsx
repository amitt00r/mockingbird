import { act, fireEvent, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderWithMantine } from '../test/render';
import { OvertimeAlert } from './OvertimeAlert';

describe('OvertimeAlert', () => {
  afterEach(() => vi.useRealTimers());

  it('stays hidden within the planned time', () => {
    renderWithMantine(<OvertimeAlert plannedMinutes={60} base={59 * 60} since={null} />);
    expect(screen.queryByText('Over time')).toBeNull();
  });

  it('shows once the clock passes the planned time, and can be dismissed', () => {
    vi.useFakeTimers();
    renderWithMantine(<OvertimeAlert plannedMinutes={24} base={24 * 60 - 2} since={Date.now()} />);
    expect(screen.queryByText('Over time')).toBeNull();
    act(() => { vi.advanceTimersByTime(3000); });
    expect(screen.getByText('Over time')).toBeTruthy();
    expect(screen.getByText(/planned for 24 minutes/)).toBeTruthy();
    fireEvent.click(screen.getByRole('button'));
    expect(screen.queryByText('Over time')).toBeNull();
  });
});
