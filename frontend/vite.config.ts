/// <reference types="vitest/config" />
import { fileURLToPath, URL } from "node:url";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig, loadEnv } from "vite";

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  // API_PROXY_TARGET comes from the shell or a git-ignored .env.local, e.g. http://localhost:9090.
  const env = { ...loadEnv(mode, process.cwd(), ""), ...process.env };
  return {
    plugins: [react(), tailwindcss()],
    resolve: {
      alias: {
        "@": fileURLToPath(new URL("./src", import.meta.url)),
      },
    },
    build: {
      // Published with the app (the source is public anyway), so error reports show the original code.
      sourcemap: true,
      // Small fonts would be inlined as data: URLs, which the Content-Security-Policy blocks.
      assetsInlineLimit: (file) => (file.endsWith(".woff2") ? false : undefined),
    },
    server: {
      // Same origin as production: /api goes to the Spring Boot backend.
      proxy: {
        // Override with API_PROXY_TARGET, e.g. http://localhost:9090 or https://launchkit.ikechi.dev
        // (the live demo API). changeOrigin sends the target's Host header, which a remote host needs.
        "/api": {
          target: env.API_PROXY_TARGET ?? "http://localhost:8080",
          changeOrigin: true,
        },
      },
    },
    test: {
      globals: true,
      environment: "jsdom",
      // e2e/ belongs to Playwright.
      include: ["src/**/*.test.{ts,tsx}"],
      setupFiles: ["./src/test/setup.ts"],
      css: false,
      testTimeout: 15000,
    },
  };
});
