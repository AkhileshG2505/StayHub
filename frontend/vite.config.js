import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// The backend only allows the origin in its FRONTEND_URL (default http://localhost:3000),
// so the dev server is pinned to port 3000.
export default defineConfig({
  plugins: [react()],
  server: { port: 3000, strictPort: true },
  preview: { port: 3000, strictPort: true },
});
