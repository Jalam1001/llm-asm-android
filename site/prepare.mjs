import { cpSync, mkdirSync, rmSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = dirname(fileURLToPath(import.meta.url));
const dest = join(root, "app", "vendor", "wllama");
rmSync(dest, { recursive: true, force: true });
mkdirSync(dest, { recursive: true });
cpSync(join(root, "node_modules", "@wllama", "wllama", "esm"), join(dest, "esm"), {
  recursive: true,
});
console.log("Copied the wllama runtime into site/app/vendor/wllama");
