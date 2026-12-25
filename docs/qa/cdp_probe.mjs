#!/usr/bin/env node
// QA-only: probe the WebView page through Chrome DevTools Protocol (debug build).
// Requires: adb device authorized, WebView debugging enabled in debug build.
// Usage:
//   node docs/qa/cdp_probe.mjs [--serial SERIAL] list
//   node docs/qa/cdp_probe.mjs [--serial SERIAL] eval '<js expression>'
//   node docs/qa/cdp_probe.mjs [--serial SERIAL] state
//   node docs/qa/cdp_probe.mjs [--serial SERIAL] start        # install persistent 1s timer + marker
//   node docs/qa/cdp_probe.mjs [--serial SERIAL] read         # read timer/visibility/marker
// No product files are touched. A temporary adb port forward is created; remove with:
//   adb forward --remove tcp:9333
import { execFileSync, spawnSync } from "node:child_process";

const argv = process.argv.slice(2);
let serial = null;
for (let i = 0; i < argv.length; i++) if (argv[i] === "--serial") { serial = argv[i + 1]; argv.splice(i, 2); i--; }
const cmd = argv[0] || "state";
const expr = argv[1] || "";
const PORT = Number(process.env.QA_CDP_PORT || 9333);
const adb = ["adb"];
if (serial) adb.push("-s", serial);

function sh(argv, opts = {}) {
  const r = spawnSync(argv[0], argv.slice(1), { encoding: "utf8", maxBuffer: 16 * 1024 * 1024, ...opts });
  return { code: r.status, out: r.stdout || "", err: r.stderr || "" };
}

function findSocket() {
  const r = sh([...adb, "shell", "cat", "/proc/net/unix"]);
  const lines = r.out.split("\n").filter((l) => l.includes("webview_devtools_remote"));
  if (!lines.length) return null;
  // last field is the name, typically "@/webview_devtools_remote_<pid>",
  // "@webview_devtools_remote_<pid>" or "@webview_devtools_remote". Strip the
  // "@" (abstract namespace marker) so "adb forward ... localabstract:NAME" works.
  let names = [...new Set(lines
    .map((l) => l.trim().split(/\s+/).pop())
    .filter(Boolean)
    .map((n) => n.replace(/^@/, "").replace(/^\/+/, "")))];
  // Other apps (e.g. Google) may also expose a webview_devtools_remote socket.
  // Prefer the socket whose pid is the running mwi-shell process.
  try {
    const r2 = sh([...adb, "shell", "pidof", "com.lgz.mwishell"]);
    const pid = (r2.out || "").trim().split(/\s+/).filter(Boolean).pop();
    if (pid) {
      const ours = names.filter((n) => n === `webview_devtools_remote_${pid}`);
      if (ours.length) names = ours;
    }
  } catch { /* fall back to all sockets */ }
  return names;
}

function getTargets() {
  const r = sh(["curl", "-s", `http://127.0.0.1:${PORT}/json`]);
  try { return JSON.parse(r.out); } catch { return null; }
}

const sockets = findSocket();
if (!sockets) {
  console.error("no webview_devtools_remote socket found (is the app running with WebView debugging enabled?)");
  process.exit(2);
}
// Forward all sockets to ports PORT, PORT+1, ... and list targets across them.
let targets = [];
for (let i = 0; i < sockets.length; i++) {
  const port = PORT + i;
  sh(["adb", ...(serial ? ["-s", serial] : []), "forward", `tcp:${port}`, `localabstract:${sockets[i]}`]);
  const r = sh(["curl", "-s", `http://127.0.0.1:${port}/json`]);
  try {
    for (const t of JSON.parse(r.out)) targets.push({ ...t, _port: port, _socket: sockets[i] });
  } catch { /* ignore */ }
}
if (cmd === "list") {
  console.log(JSON.stringify(targets.map((t) => ({ socket: t._socket, port: t._port, type: t.type, url: t.url, title: t.title, ws: t.webSocketDebuggerUrl })), null, 2));
  process.exit(0);
}
const page = targets.find((t) => t.type === "page" && /milkywayidle/.test(t.url)) || targets.find((t) => t.type === "page");
if (!page) {
  console.error("no page target found. targets=" + targets.map((t) => t.type + ":" + t.url).join(", "));
  process.exit(2);
}

const ws = new WebSocket(page.webSocketDebuggerUrl);
let nextId = 1;
const pending = new Map();
function send(method, params = {}) {
  const id = nextId++;
  return new Promise((resolve, reject) => {
    pending.set(id, { resolve, reject });
    ws.send(JSON.stringify({ id, method, params }));
  });
}
ws.addEventListener("message", (ev) => {
  const m = JSON.parse(ev.data);
  if (m.id && pending.has(m.id)) {
    const p = pending.get(m.id); pending.delete(m.id);
    if (m.error) p.reject(new Error(JSON.stringify(m.error))); else p.resolve(m.result);
  }
});
ws.addEventListener("error", (e) => { console.error("ws error", e.message || e); process.exit(2); });

function evaluate(expression) {
  return send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true, userGesture: true });
}

const STATE = `(() => {
  const p = window.__qaProbe;
  return {
    href: location.href, title: document.title, readyState: document.readyState,
    visibilityState: document.visibilityState, hidden: document.hidden,
    hasFocus: document.hasFocus(),
    now: Date.now(), perfNow: Math.round(performance.now()),
    probe: p ? { count: p.count, intervalMs: p.intervalMs, elapsedMs: Date.now() - p.start } : null,
    markers: window.__qaMarkers || null,
    host: typeof window.__mwiShellHost,
    docStartScripts: (navigator.userAgentData && navigator.userAgentData.brands) ? undefined : undefined,
    ua: navigator.userAgent,
  };
})()`;
const START = `(() => {
  if (!window.__qaProbe) {
    window.__qaProbe = { count: 0, start: Date.now(), intervalMs: 1000, startedAt: new Date().toISOString() };
    window.__qaProbe.timer = setInterval(() => { window.__qaProbe.count++; }, 1000);
    window.__qaProbe.start = Date.now();
  }
  return { count: window.__qaProbe.count, startedAt: window.__qaProbe.startedAt, visibilityState: document.visibilityState };
})()`;
const READ = STATE;

ws.addEventListener("open", async () => {
  try {
    await send("Runtime.enable");
    let r;
    if (cmd === "eval") r = await evaluate(expr);
    else if (cmd === "state" || cmd === "read") r = await evaluate(STATE);
    else if (cmd === "start") r = await evaluate(START);
    else if (cmd === "mark") r = await evaluate(`(() => { window.__qaMarkers = window.__qaMarkers || {}; window.__qaMarkers[${JSON.stringify(expr || "mark")}] = Date.now(); return window.__qaMarkers; })()`);
    else {
      console.error("unknown command " + cmd); process.exit(2);
    }
    if (r.exceptionDetails) {
      console.error("JS exception:", JSON.stringify(r.exceptionDetails.exception?.description || r.exceptionDetails.text));
      process.exit(1);
    }
    const v = r.result?.value;
    console.log(typeof v === "string" ? v : JSON.stringify(v, null, 2));
    ws.close();
    process.exit(0);
  } catch (e) {
    console.error(e.stack || String(e));
    process.exit(1);
  }
});
setTimeout(() => { console.error("timeout"); process.exit(2); }, 20000);
