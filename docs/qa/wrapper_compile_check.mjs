#!/usr/bin/env node
// QA: compile the six real userscripts inside the exact wrapper parameter list
// used by mwi-bootstrap.js (Function constructor, @require bodies prepended).
// This checks for SyntaxError / parameter-name collisions without executing the scripts.
// Sources are read from /private/tmp/mwi-source (not shipped, not copied into the repo).
// Usage: node docs/qa/wrapper_compile_check.mjs
import vm from "node:vm";
import { readFileSync, existsSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, "../..");
const bootstrap = readFileSync(join(ROOT, "app/src/main/assets/mwi-bootstrap.js"), "utf8");
const SRC = process.env.MWI_SOURCE_DIR || "/private/tmp/mwi-source";
const REQ = process.env.MWI_REQUIRE_DIR || "/private/tmp/mwi-qa-requires";
const ASSET_SCRIPTS = join(ROOT, "app/src/main/assets/scripts");
const ASSET_ROOT = join(ROOT, "app/src/main/assets");
// 1.2.0 ships the scripts + @require bodies in assets. Prefer those (they are what
// is actually injected and may contain local mwi-ui edits); fall back to the
// /private/tmp copies for the 1.1.x layout.
const requireMap = new Map();
if (existsSync(join(ASSET_SCRIPTS, "require-map.txt"))) {
  for (const line of readFileSync(join(ASSET_SCRIPTS, "require-map.txt"), "utf8").split(/\r?\n/)) {
    if (!line || line.startsWith("#")) continue;
    const [url, rel] = line.split("\t");
    if (url && rel) requireMap.set(url.trim(), rel.trim());
  }
}

const GRANT_PARAMS = [
  "GM", "GM_info", "GM_getValue", "GM_setValue", "GM_deleteValue", "GM_listValues",
  "GM_getValues", "GM_setValues", "GM_deleteValues", "GM_addValueChangeListener",
  "GM_removeValueChangeListener", "GM_addStyle", "GM_xmlhttpRequest", "GM_notification",
  "GM_registerMenuCommand", "GM_unregisterMenuCommand", "GM_openInTab", "GM_setClipboard",
  "unsafeWindow",
];
const PARAM_NAMES = GRANT_PARAMS.concat(["globalThis", "window", "self"]);
for (const n of PARAM_NAMES) {
  if (!bootstrap.includes("'" + n + "'")) {
    console.error(`bootstrap does not mention wrapper parameter ${n}`);
    process.exitCode = 1;
  }
}

const REQUIRES = {
  edible: ["lz-string.cdnjs.min.js"],
  labyrinth: [],
  "combat-bridge": [],
  mwitools: ["chart.umd.min.js", "chartjs-plugin-zoom.min.js", "hammer.min.js"],
  ranged: ["expr-eval.min.js", "lz-string.jsdelivr.min.js"],
  sunny: [],
};

function meta(text) {
  const m = text.match(/\/\/\s*@version\s+(\S+)/);
  const n = text.match(/\/\/\s*@name\s+(.+)/);
  return { version: m ? m[1] : "?", name: n ? n[1].trim() : "?" };
}

let failed = 0;
let usedAssets = 0;
for (const id of Object.keys(REQUIRES)) {
  const assetFile = join(ASSET_SCRIPTS, `${id}.user.js`);
  const useAsset = existsSync(assetFile);
  const file = useAsset ? assetFile : join(SRC, `${id}.user.js`);
  if (!existsSync(file)) {
    console.log(`SKIP ${id}: missing ${file}`);
    continue;
  }
  const text = readFileSync(file, "utf8");
  let reqTexts = [];
  if (useAsset) {
    usedAssets++;
    const urls = [...text.matchAll(/^\/\/\s*@require\s+(\S+)/gm)].map((m) => m[1]).filter(Boolean);
    if (!requireMap.size) { console.log(`SKIP ${id}: asset present but require-map.txt missing`); continue; }
    let missingReq = false;
    for (const u of urls) {
      const rel = requireMap.get(u) || requireMap.get(u.split("#")[0]);
      if (!rel) { console.log(`SKIP ${id}: require URL not in require-map: ${u}`); missingReq = true; break; }
      const rf = join(ASSET_ROOT, rel);
      if (!existsSync(rf)) { console.log(`SKIP ${id}: missing require asset ${rf}`); missingReq = true; break; }
      reqTexts.push(readFileSync(rf, "utf8"));
    }
    if (missingReq) continue;
  } else {
    for (const f of REQUIRES[id]) {
      const rf = join(REQ, f);
      if (!existsSync(rf)) { console.log(`SKIP ${id}: missing require ${rf}`); reqTexts = null; break; }
      reqTexts.push(readFileSync(rf, "utf8"));
    }
    if (reqTexts === null) continue;
  }
  let body = "";
  for (let i = 0; i < reqTexts.length; i++) body += `/* @require #${i} */\n` + reqTexts[i] + "\n;\n";
  body += ";\n" + text + "\n;\n";
  const src = "(function(" + PARAM_NAMES.join(",") + "){\n" + body + "\n})";
  try {
    new vm.Script(src, { filename: `wrapped-${id}.js` });
    const m = meta(text);
    console.log(`OK   ${id} v${m.version} (${m.name}) wrapper compile passed; requires=${reqTexts.length} (${useAsset ? "assets" : "tmp"})`);
  } catch (e) {
    failed++;
    console.log(`FAIL ${id}: ${e.name}: ${e.message}`);
  }
}
if (usedAssets) console.log(`(sources used: ${usedAssets} built-in asset scripts)`);
process.exit(failed ? 1 : 0);
