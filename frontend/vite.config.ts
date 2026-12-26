import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // The API is called on a relative path and proxied to Spring Boot, so the
    // browser only ever talks to one origin. This is why the backend needs no
    // CORS configuration for local development -- there is no cross-origin
    // request to permit. A real deployment serves both behind one host, or
    // adds an explicit CORS policy.
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
