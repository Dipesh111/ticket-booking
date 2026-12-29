import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// In development the page and the API share one address, exactly as they do behind Nginx.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    proxy: {
      '/api': 'http://localhost:8080',
      '/v3': 'http://localhost:8080',
      '/swagger-ui': 'http://localhost:8080',
      '/ws': { target: 'ws://localhost:8080', ws: true },
    },
  },
});
