import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  define: { __VERSION__: JSON.stringify(process.env.npm_package_version || "") },
  clearScreen: false,
  server: { port: 1430, strictPort: true, fs: { allow: ["../.."] } },
  build: { target: "chrome120", chunkSizeWarningLimit: 1500 },
});
