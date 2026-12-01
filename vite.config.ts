/// <reference types="vitest" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
  },
  test: {
    // Le Worker a sa propre config vitest (worker/vitest.config.ts).
    exclude: ['**/node_modules/**', 'worker/**'],
  },
});
