#!/usr/bin/env node
// APK static checks for mwi-shell (QA). Read-only: inspects the APK, never edits product code.
// Usage: node docs/qa/apk_static_check.mjs [--apk <path>] [--json]
// Exit code 0 = no hard failures found; 1 = hard failure(s); 2 = setup problem.
import { execFileSync, spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import { existsSync, readFileSync, readdirSync, statSync } from "node:fs";
import { basename, dirname, join, resolve } from "node:path";
import { tmpdir } from "node:os";

const HERE = dirname(new URL(import.meta.url).pathname);
const ROOT = resolve(HERE, "../..");
const args = process.argv.slice(2);
const apkArg = args.includes("--apk") ? args[args.indexOf("--apk") + 1] : null;
// Expected version comes from the current project config (kept in one place), so a
// version bump (1.0.0 -> 1.0.1 -> ...) does not leave this QA script stale. An explicit
// --apk still overrides the default dist path.
const gradleText = readFileSync(join(ROOT, "app/build.gradle.kts"), "utf8");
const EXPECTED_VERSION_NAME = /versionName\s*=\s*["']([^"']+)["']/.exec(gradleText)?.[1] || "1.0.1";
const EXPECTED_VERSION_CODE = /versionCode\s*=\s*(\d+)/.exec(gradleText)?.[1] || "2";
const APK = resolve(apkArg || join(ROOT, "dist", `mwi-shell-${EXPECTED_VERSION_NAME}.apk`));
const JSON_OUT = args.includes("--json");

const failures = [];
const warnings = [];
const info = [];
const fail = (m) => failures.push(m);
const warn = (m) => warnings.push(m);

function sh(cmd, argv) {
  const r = spawnSync(cmd, argv, { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  return { code: r.status, out: r.stdout || "", err: r.stderr || "" };
}

function findTool(name) {
  const roots = [
    process.env.ANDROID_HOME,
    process.env.ANDROID_SDK_ROOT,
    "/Users/lz/Desktop/lgz/android-sdk",
    "/Users/lz/Library/Android/sdk",
    join(process.env.HOME || "", "Android/Sdk"),
  ].filter(Boolean);
  for (const r of roots) {
    const bt = join(r, "build-tools");
    if (existsSync(bt)) {
      for (const v of readdirSync(bt).sort().reverse()) {
        const p = join(bt, v, name);
        if (existsSync(p)) return p;
      }
    }
    const p = join(r, "platform-tools", name);
    if (existsSync(p)) return p;
  }
  return null;
}

// ---------- script fingerprints (source: attachments, fallback /private/tmp/mwi-source) ----------
const ATTACH = {
  edible: "/Users/lz/.dsh/attachments/v1/files/cb/cb2f212ebac6a5de024c522e1939a2efc62e5bc7880c06c15ea2837bfeab2245/[银河奶牛]食用工具-0.513.user.js",
  labyrinth: "/Users/lz/.dsh/attachments/v1/files/d7/d729df82b630ee6dcd6aed385078279052e76fc1d07a1b43f2ed32df15b2490d/迷宫胜率计算器-1.6.0.user.js",
  "combat-bridge": "/Users/lz/.dsh/attachments/v1/files/54/54573a5956a5170671ea815e4d9ad667fdd601315890f05858a495240aa45be8/新战斗模拟数据助手-1.2.20.user.js",
  mwitools: "/Users/lz/.dsh/attachments/v1/files/44/445a59d6bd8580d76f7ddd04c3d69e81553976954891cd9bc7386bb4288bf22f/MWITools-26.4.23.user.js",
  ranged: "/Users/lz/.dsh/attachments/v1/files/fc/fc31f7483eec7daf861883d714776e96ebbcbb70281ab64c18d6e249bd193fc5/Ranged_Way_Idle-8.22.user(1).js",
  sunny: "/Users/lz/.dsh/attachments/v1/files/4e/4ea447187c7216d05287d2a91b5add6258bd3a7cf5034c06a43c598c70b6fe2f/Sunnys_MWI_增强-2.0.18.user.js",
};
const TMP_SRC = "/private/tmp/mwi-source";
const srcFiles = {};
for (const id of Object.keys(ATTACH)) {
  const tmp = join(TMP_SRC, `${id}.user.js`);
  if (existsSync(tmp)) srcFiles[id] = tmp;
  else if (existsSync(ATTACH[id])) srcFiles[id] = ATTACH[id];
}

// Pick 100-char chunks from the script body (after the ==/UserScript== header) that
// are unlikely to be boilerplate, then scan decompressed APK entries for them.
function fingerprints(text) {
  const hdrEnd = text.indexOf("==/UserScript==");
  const body = hdrEnd >= 0 ? text.slice(hdrEnd + 15) : text;
  const out = [];
  const N = 40;
  for (let i = 0; i < N; i++) {
    let pos = Math.floor(((i + 0.5) / N) * Math.max(0, body.length - 140));
    // Skip minified/base64 blobs: try shifting forward a few times.
    for (let attempt = 0; attempt < 8; attempt++) {
      let chunk = body.slice(pos, pos + 120);
      chunk = chunk.replace(/\s+/g, " ").trim();
      if (chunk.length >= 80 && !/^[A-Za-z0-9+/=]{60,}$/.test(chunk) && !/[\\]{2,}/.test(chunk)) {
        if (!out.includes(chunk)) out.push(chunk);
        break;
      }
      pos = Math.min(body.length - 130, pos + 137);
    }
  }
  return out;
}

const srcMeta = {};
if (Object.keys(srcFiles).length === 0) {
  warn("no source scripts found for fingerprinting (both attachment and mwi-source missing)");
}
for (const [id, f] of Object.entries(srcFiles)) {
  const text = readFileSync(f, "utf8");
  srcMeta[id] = {
    file: f,
    bytes: text.length,
    sha256: createHash("sha256").update(text, "utf8").digest("hex"),
    fp: fingerprints(text),
  };
}

if (!existsSync(APK)) {
  console.error(`APK not found: ${APK}`);
  process.exit(2);
}

// ---------- unzip ----------
const unzipList = sh("unzip", ["-Z1", APK]);
if (unzipList.code !== 0) {
  console.error("unzip -Z1 failed: " + unzipList.err);
  process.exit(2);
}
const entries = unzipList.out.split("\n").filter(Boolean);
info.push({ apk: APK, bytes: statSync(APK).size, entries: entries.length });
info.push({
  sha256: createHash("sha256").update(readFileSync(APK)).digest("hex"),
});

// A. userscript assets. Since 1.2.0 the 6 scripts + their 5 @require bodies are
// INTENTIONALLY built in (user request "脚本固化到 app 中"). Older 1.1.x builds
// shipped only mwi-bootstrap.js and were checked to contain no script body.
const builtinUsers = entries.filter((e) => /^assets\/scripts\/[^/]+\.user\.js$/.test(e));
const builtinMode = builtinUsers.length > 0;
const badNames = entries.filter((e) =>
  /(\.meta\.js|\.user\(1\)\.js|(^|\/)game\.html)$/i.test(e) ||
  (/\.user\.js$/i.test(e) && !/^assets\/scripts\/[^/]+\.user\.js$/.test(e)),
);
if (badNames.length) fail(`APK contains forbidden script/html entries: ${badNames.join(", ")}`);
const assetEntries = entries.filter((e) => e.startsWith("assets/"));
info.push({ assetEntries, builtinMode });
if (builtinMode) {
  const expectedIds = ["edible", "labyrinth", "combat-bridge", "mwitools", "ranged", "sunny"];
  const missing = expectedIds.filter((id) => !builtinUsers.includes(`assets/scripts/${id}.user.js`));
  if (missing.length) fail(`builtin userscript assets missing: ${missing.join(", ")}`);
  const builtinRequires = entries.filter((e) => e.startsWith("assets/scripts/requires/") && /\.js$/.test(e));
  if (!entries.includes("assets/mwi-bootstrap.js")) fail("builtin mode: assets/mwi-bootstrap.js missing");
  if (builtinRequires.length < 5) fail(`builtin mode: expected >=5 @require bodies under assets/scripts/requires/, got ${builtinRequires.length}`);
  if (!entries.includes("assets/scripts/require-map.txt")) warn("builtin mode: assets/scripts/require-map.txt missing");
  info.push({ builtinUsers, builtinRequires });
}

// B. scan every uncompressed entry for source fingerprints and exact source hashes
const shaHits = [];
const fpSamples = [];
let scannedBytes = 0;
for (const e of entries) {
  if (e.endsWith("/")) continue;
  const r = spawnSync("unzip", ["-p", APK, e], { maxBuffer: 512 * 1024 * 1024 });
  if (r.status !== 0) {
    warnings.push(`could not unzip ${e}`);
    continue;
  }
  const buf = r.stdout;
  scannedBytes += buf.length;
  const sha = createHash("sha256").update(buf).digest("hex");
  for (const [id, m] of Object.entries(srcMeta)) if (sha === m.sha256) shaHits.push({ entry: e, id });
  const s = buf.toString("latin1");
  for (const [id, m] of Object.entries(srcMeta)) {
    for (const fp of m.fp) {
      if (s.includes(fp)) {
        fpSamples.push({ entry: e, id, sample: fp.slice(0, 80) });
        break;
      }
    }
  }
}
info.push({ scannedBytes });
if (builtinMode) {
  // Embedded scripts are expected. Any source body OUTSIDE assets/scripts/ is not.
  const unexpectedSha = shaHits.filter((h) => !/^assets\/scripts\//.test(h.entry));
  const unexpectedFp = fpSamples.filter((h) => !/^assets\/scripts\//.test(h.entry));
  if (unexpectedSha.length) fail(`script body found outside assets/scripts: ${JSON.stringify(unexpectedSha)}`);
  if (unexpectedFp.length) fail(`source-script fingerprints outside assets/scripts: ${JSON.stringify(unexpectedFp)}`);
  info.push(`script-body scan: builtin mode; ${shaHits.length} exact source hash hits and ${fpSamples.length} fingerprint hits under assets/scripts (expected), 0 outside`);
} else {
  if (shaHits.length) fail(`APK contains a full source script (exact sha256): ${JSON.stringify(shaHits)}`);
  if (fpSamples.length) fail(`APK contains source-script body fingerprints: ${JSON.stringify(fpSamples)}`);
  if (!fpSamples.length && !shaHits.length) info.push("script-body scan: no fingerprints of the 6 source scripts found in any APK entry");
}

// C. tool-based manifest checks
const aapt = findTool("aapt2") || findTool("aapt");
const signer = findTool("apksigner");
if (aapt) {
  const badging = sh(aapt, ["dump", "badging", APK]);
  if (badging.code !== 0) warn("aapt dump badging failed: " + badging.err.trim());
  else {
    const b = badging.out;
    info.push({ badging: b.split("\n").filter((l) => /^(package|sdkVersion|targetSdkVersion|application-label|application-label-zh|uses-permission|launchable-activity|native-code)/.test(l)) });
    const pkg = /package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'/.exec(b);
    if (!pkg) fail("cannot parse package line from badging");
    else if (pkg[1] !== "com.lgz.mwishell" || pkg[2] !== EXPECTED_VERSION_CODE || pkg[3] !== EXPECTED_VERSION_NAME)
      fail(`package/version mismatch: ${pkg[1]} code=${pkg[2]} name=${pkg[3]} (expected code=${EXPECTED_VERSION_CODE} name=${EXPECTED_VERSION_NAME})`);
    const sdk = /minSdkVersion:'(\d+)'/.exec(b) || /sdkVersion:'(\d+)'/.exec(b);
    const tgt = /targetSdkVersion:'(\d+)'/.exec(b);
    if (!sdk || sdk[1] !== "26") fail(`minSdk expected 26, got ${sdk?.[1]}`);
    if (!tgt || tgt[1] !== "35") fail(`targetSdk expected 35, got ${tgt?.[1]}`);
    const label = /application-label:'([^']*)'/.exec(b) || /application-label-zh[^:]*:'([^']*)'/.exec(b);
    if (!label || label[1] !== "银河奶牛放置") warn(`application label: ${label?.[1]}`);
    const perms = [...b.matchAll(/uses-permission: name='([^']+)'/g)].map((m) => m[1]);
    info.push({ permissions: perms });
    const allowed = new Set([
      "android.permission.INTERNET",
      "android.permission.ACCESS_NETWORK_STATE",
      "android.permission.WAKE_LOCK",
      "android.permission.FOREGROUND_SERVICE",
      "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
      "android.permission.POST_NOTIFICATIONS",
      "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
      "android.permission.SCHEDULE_EXACT_ALARM",
      "android.permission.RECEIVE_BOOT_COMPLETED",
      "android.permission.ACCESS_WIFI_STATE",
      "android.permission.CHANGE_WIFI_STATE",
      "android.permission.USE_FULL_SCREEN_INTENT",
      "android.permission.VIBRATE",
      "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
      "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
      "com.lgz.mwishell.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    ]);
    const extra = perms.filter((p) => !allowed.has(p) && !p.startsWith("com.lgz.mwishell."));
    if (extra.length) warn("unexpected permissions (review): " + extra.join(", "));
    const launcher = /launchable-activity: name='([^']+)'/.exec(b);
    if (!launcher || launcher[1] !== "com.lgz.mwishell.MainActivity")
      fail(`launchable activity: ${launcher?.[1]}`);
    if (/application-debuggable/.test(b)) {
      if (/debug/i.test(APK)) warn("debug APK is debuggable (expected for the QA/CDP build; release must not be)");
      else fail("APK is debuggable (application-debuggable)");
    }
    if (/(uses-feature|uses-implied-feature)/.test(b)) info.push({ features: b.split("\n").filter((l) => /uses-.*feature/.test(l)) });
  }

  const xml = sh(aapt, ["dump", "xmltree", APK, "--file", "AndroidManifest.xml"]);
  if (xml.code !== 0) warn("aapt xmltree failed: " + xml.err.trim());
  else {
    const x = xml.out;
    // exported components other than the launcher activity
    const compBlocks = [];
    const lines = x.split("\n");
    let cur = null;
    for (const line of lines) {
      const em = /E: (activity|activity-alias|service|receiver|provider) /.exec(line);
      if (em) {
        cur = { type: em[1], name: "", exported: null, perms: [], lines: [] };
        compBlocks.push(cur);
      }
      if (cur) {
        const nm = /A: .*:name\(0x[0-9a-fA-F]+\)="([^"]+)"/.exec(line);
        if (nm && !cur.name) cur.name = nm[1];
        if (/:exported\(0x[0-9a-fA-F]+\)/.test(line)) cur.exported = /=true\b/.test(line) ? true : false;
        const pm = /:permission\(0x[0-9a-fA-F]+\)="([^"]+)"/.exec(line);
        if (pm && cur.perms && !cur.perms.includes(pm[1])) cur.perms.push(pm[1]);
      }
    }
    info.push({ components: compBlocks.map((c) => ({ type: c.type, name: c.name, exported: c.exported, perms: c.perms })) });
    for (const c of compBlocks) {
      if (c.exported === true && !(c.type === "activity" && c.name === "com.lgz.mwishell.MainActivity"))
        fail(`exported component (expected only launcher activity): ${c.type} ${c.name}${c.perms.length ? " [permission " + c.perms.join(",") + "]" : ""}`);
    }
    if (!compBlocks.some((c) => c.type === "service" && c.exported === false))
      warn("no non-exported service found in manifest");
    if (/usesCleartextTraffic.*0xffffffff/.test(x) === false) {
      if (/usesCleartextTraffic/.test(x)) info.push("usesCleartextTraffic attribute present");
      else warn("usesCleartextTraffic attribute not found (targetSdk 35 defaults false; network security config may still allow)");
    } else fail("usesCleartextTraffic=true");
    if (/networkSecurityConfig/.test(x)) info.push("networkSecurityConfig present (review its res file)");
    if (/FOREGROUND_SERVICE_SPECIAL_USE/.test(x)) info.push("FOREGROUND_SERVICE_SPECIAL_USE permission present");
    else warn("FOREGROUND_SERVICE_SPECIAL_USE not seen in manifest xmltree");
    if (/PROPERTY_SPECIAL_USE_FGS_SUBTYPE/.test(x)) info.push("PROPERTY_SPECIAL_USE_FGS_SUBTYPE present");
    else warn("PROPERTY_SPECIAL_USE_FGS_SUBTYPE not seen in manifest xmltree");
    if (/android:debuggable/.test(x) && /android:debuggable\(0x[0-9a-f]+\)=\(type 0x12\)0xffffffff/.test(x))
      fail("manifest android:debuggable=true");
    if (/android:allowBackup/.test(x)) {
      const abtrue = /allowBackup[\s\S]{0,120}0xffffffff/.test(x);
      info.push({ allowBackup: abtrue ? true : false });
    }
  }
} else {
  warn("aapt2/aapt not found; manifest/badging checks skipped");
}

if (signer) {
  const v = sh(signer, ["verify", "--verbose", "--print-certs", APK]);
  info.push({ apksigner: (v.out + v.err).trim().split("\n").slice(0, 25) });
  if (v.code !== 0) fail("apksigner verify failed: " + v.err.trim().slice(0, 500));
} else warn("apksigner not found; signature verification skipped");

// D. native/dex sanity & large files
const big = entries
  .map((e) => ({ e, s: spawnSync("unzip", ["-l", APK, e], { encoding: "utf8" }).stdout }))
  .filter(() => false); // placeholder, avoid extra unzip calls
const suspicious = entries.filter((e) => /\.(js|html|htm)$/i.test(e) && !e.startsWith("res/"));
if (suspicious.length) info.push({ jsOrHtmlEntries: suspicious });
info.push({
  topEntries: entries
    .filter((e) => /(classes.*\.dex|resources\.arsc|AndroidManifest\.xml|assets\/)/.test(e))
    .slice(0, 40),
});

// ---------- report ----------
if (JSON_OUT) {
  console.log(JSON.stringify({ ok: failures.length === 0, failures, warnings, info, sourceScripts: Object.fromEntries(Object.entries(srcMeta).map(([k, v]) => [k, { file: v.file, sha256: v.sha256, bytes: v.bytes }])) }, null, 2));
} else {
  console.log(`APK: ${APK}`);
  console.log(`size: ${statSync(APK).size} bytes; entries: ${entries.length}`);
  console.log(`source scripts: ${Object.keys(srcMeta).join(", ") || "(none)"}`);
  console.log("\n== INFO ==");
  console.log(JSON.stringify(info, null, 2));
  console.log("\n== WARNINGS ==");
  console.log(warnings.length ? warnings.map((w) => " - " + w).join("\n") : " (none)");
  console.log("\n== FAILURES ==");
  console.log(failures.length ? failures.map((f) => " - " + f).join("\n") : " (none)");
}
process.exit(failures.length ? 1 : 0);
