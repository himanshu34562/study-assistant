import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  server: {
    // The browser only talks to Vite; Vite passes /api/... on to Spring Boot without the "/api".
    // Same origin for the browser, so the backend needs no CORS rules.
    proxy: {
      '/api': { target: process.env.BACKEND_URL ?? 'http://localhost:8080', rewrite: path => path.replace(/^\/api/, '') },
    },
  },
})
