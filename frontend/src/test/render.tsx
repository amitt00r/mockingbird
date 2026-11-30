import { MantineProvider } from '@mantine/core';
import { render } from '@testing-library/react';
import type { ReactNode } from 'react';
import { theme } from '../theme';

export function renderWithMantine(ui: ReactNode) {
  return render(<MantineProvider theme={theme} env="test">{ui}</MantineProvider>);
}
