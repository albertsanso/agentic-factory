import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

/** The control plane, for "npm run dev", which serves the portal itself and passes the calls of the API on. */
const controlPlane = process.env.ASF_CONTROL_PLANE_URL ?? 'http://localhost:8080';

export default defineConfig({
  base: '/portal/',
  plugins: [react()],
  build: {
    // The Content Security Policy allows files only, so nothing may be put into the page as data.
    assetsInlineLimit: 0,
    modulePreload: { polyfill: false },
  },
  server: {
    port: 5173,
    proxy: Object.fromEntries(
      ['/session', '/work-items', '/intents', '/repositories', '/gates', '/scope-approvals', '/projects', '/overview', '/delivery-figures', '/runs'].map((path) => [path, controlPlane]),
    ),
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['src/test/setup.ts'],
    restoreMocks: true,
  },
});
