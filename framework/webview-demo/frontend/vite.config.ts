import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

const port = Number(process.env.ERID_VITE_PORT ?? 5173);
// Debe ser el mismo host que recibe devServer en Java: localhost o 127.0.0.1.
const host = process.env.ERID_VITE_HOST ?? "localhost";
// Erid no puede poner cabeceras a las respuestas de Vite: la política de desarrollo va aquí. Es la
// de producción más el WebSocket de HMR y un nonce para lo que Vite inyecta en línea. Si la
// aplicación relaja su política en Java, hay que relajar aquí lo mismo.
const nonce = crypto.randomUUID();
const policy = [
  "default-src 'none'",
  `script-src 'self' 'nonce-${nonce}'`,
  `style-src 'self' 'nonce-${nonce}'`,
  "img-src 'self' data:",
  "font-src 'self' data:",
  "media-src 'self'",
  `connect-src 'self' ws://${host}:${port}`,
  "worker-src 'self'",
  "frame-src 'none'",
  "object-src 'none'",
  "base-uri 'none'",
  "form-action 'none'",
  "frame-ancestors 'none'",
].join("; ");

export default defineConfig(({ command }) => ({
  plugins: [react()],
  base: "./",
  html: command === "serve" ? { cspNonce: nonce } : {},
  server: {
    host,
    port,
    // Sin esto Vite cambiaría de puerto en silencio y Erid cargaría lo que hubiera en el anterior.
    strictPort: true,
    headers: { "Content-Security-Policy": policy, "X-Content-Type-Options": "nosniff" },
  },
}));
