#!/usr/bin/env node
// QA: compile the six real userscripts inside the exact wrapper parameter list
// used by mwi-bootstrap.js (Function constructor, @require bodies prepended).
// This checks for SyntaxError / parameter-name collisions without executing the scripts.
// Sources are read from /private/tmp/mwi-source (not shipped, not copied into the repo).
// Usage: node qa/wrapper_compile_check.mjs
import vm from "node:vm";
import { readFileSync, existsSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, "..");
const bootstrap = readFileSync(join(ROOT, "app/src/main/assets/mwi-bootstrap.js"), "utf8");
const SRC = process.env.MWI_SOURCE_DIR || "/private/tmp/mwi-source";
const REQ = process.env.MWI_REQUIRE_DIR || "/private/tmp/mwi-qa-requires";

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
for (const id of Object.keys(REQUIRES)) {
  const file = join(SRC, `${id}.user.js`);
  if (!existsSync(file)) {
    console.log(`SKIP ${id}: missing ${file}`);
    continue;
  }
  const text = readFileSync(file, "utf8");
  let body = "";
  for (let i = 0; i < REQUIRES[id].length; i++) {
    const rf = join(REQ, REQUIRES[id][i]);
    if (!existsSync(rf)) {
      console.log(`SKIP ${id}: missing require ${rf}`);
      body = null;
      break;
    }
    body += `/* @require #${i} */\n` + readFileSync(rf, "utf8") + "\n;\n";
  }
  if (body === null) continue;
  body += ";\n" + text + "\n;\n";
  const src = "(function(" + PARAM_NAMES.join(",") + "){\n" + body + "\n})";
  try {
    new vm.Script(src, { filename: `wrapped-${id}.js` });
    const m = meta(text);
    console.log(`OK   ${id} v${m.version} (${m.name}) wrapper compile passed; requires=${REQUIRES[id].length}`);
  } catch (e) {
    failed++;
    console.log(`FAIL ${id}: ${e.name}: ${e.message}`);
  }
}
process.exit(failed ? 1 : 0);
