// Deja en dist/ un único index.html con el JS y el CSS dentro.
import { readFileSync, rmSync, writeFileSync } from "node:fs";

const dist = new URL("../dist/", import.meta.url);
const read = (path) => readFileSync(new URL(path, dist), "utf8");

const html = read("index.html")
  .replace(/<script\b[^>]*\bsrc="\.\/([^"]+)"[^>]*><\/script>/g, (_, path) =>
    `<script type="module">${read(path).replaceAll("</script", "<\\/script")}</script>`)
  .replace(/<link\b[^>]*rel="stylesheet"[^>]*href="\.\/([^"]+)"[^>]*>/g, (_, path) =>
    `<style>${read(path).replaceAll("</style", "<\\/style")}</style>`);

if (/<(script|link)\b[^>]*(src|href)="\.\//.test(html.replace(/<script type="module">[\s\S]*?<\/script>/g, ""))) {
  throw new Error("quedan referencias a archivos sin incrustar");
}
rmSync(new URL("assets/", dist), { recursive: true, force: true });
writeFileSync(new URL("index.html", dist), html);
