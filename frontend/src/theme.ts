import { createTheme, virtualColor, type MantineColorsTuple } from '@mantine/core';

/**
 * Dark mode's accent, the logo's orange-to-amber (no blue in dark mode, on purpose). It fills with shade 5, where
 * `autoContrast` switches filled components to dark text.
 */
const ember: MantineColorsTuple = [
  '#fff4e6', '#ffe6c7', '#ffcb8f', '#ffad57', '#ff9a33', '#ff8a1a', '#f57a0a', '#e0650a', '#c4500a', '#a3410c',
];

/**
 * App-wide Mantine theme. Components read colours and radius from here, so restyle the app in this file.
 * The accent is `accent`: indigo in light mode, `ember` in dark mode. Use `color="accent"` rather than naming a hue.
 * One corner radius everywhere (`md`, as on the room's timer panel): don't override it per component, and use
 * `var(--mantine-radius-md)` in styles.css. Only true circles (avatars, round icons, photos) are round.
 */
export const theme = createTheme({
  colors: {
    ember,
    accent: virtualColor({ name: 'accent', light: 'indigo', dark: 'ember' }),
  },
  primaryColor: 'accent',
  primaryShade: { light: 6, dark: 5 },
  autoContrast: true,
  defaultRadius: 'md',
  fontFamily: 'Inter, system-ui, -apple-system, "Segoe UI", Roboto, sans-serif',
  headings: { fontWeight: '700' },
  components: {
    Card: { defaultProps: { withBorder: true, padding: 'lg' } },
    Tooltip: { defaultProps: { withArrow: true, openDelay: 300 } },
  },
});
