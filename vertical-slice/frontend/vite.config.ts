import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

export default defineConfig({
  plugins: [react()],
  base: "./",
  // Un solo JS y un solo CSS, para incrustarlos con scripts/inline.mjs.
  build: { cssCodeSplit: false, modulePreload: false, assetsInlineLimit: Infinity },
});
