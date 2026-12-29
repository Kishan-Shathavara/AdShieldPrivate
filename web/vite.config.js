import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

export default defineConfig({
  // Relative base ensures assets load cleanly on GitHub Pages project URLs
  // (https://<user>.github.io/<repo>/) and custom domains alike.
  base: './',
  plugins: [react(), tailwindcss()],
});
