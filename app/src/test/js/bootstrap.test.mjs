// Node-only tests for the document-start bootstrap's GM layer.
// Run with:  node --test app/src/test/js
//
// The bootstrap is evaluated inside a vm context with a minimal fake DOM, a fake
// __mwiShellHost (mirroring GmBridge's @JavascriptInterface contract) and fake script
// bundles. No Android device, WebView or game account is involved.

import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const BOOTSTRAP_PATH = path.resolve(HERE, '../../main/assets/mwi-bootstrap.js');
const BOOTSTRAP_SRC = readFileSync(BOOTSTRAP_PATH, 'utf8');

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

class FakeMutationObserver {
  constructor(cb) {
    this.cb = cb;
    this.target = null;
  }

  observe(target) {
    this.target = target;
    if (!target._observers) target._observers = [];
    target._observers.push(this);
  }

  disconnect() {
    const list = this.target && this.target._observers;
    if (list) {
      const i = list.indexOf(this);
      if (i >= 0) list.splice(i, 1);
    }
  }
}

function fireMutation(doc) {
  const list = (doc._observers || []).slice();
  for (const mo of list) mo.cb([]);
}

function makeDocument() {
  const listeners = new Map();
  const doc = {
    readyState: 'loading',
    head: null,
    documentElement: null,
    body: null,
    _listeners: listeners,
    _observers: [],
    addEventListener(type, fn) {
      if (!listeners.has(type)) listeners.set(type, []);
      listeners.get(type).push(fn);
    },
    removeEventListener(type, fn) {
      const list = listeners.get(type);
      if (list) {
        const i = list.indexOf(fn);
        if (i >= 0) list.splice(i, 1);
      }
    },
    createElement(tag) {
      return {
        tagName: String(tag).toUpperCase(),
        textContent: '',
        children: [],
        appendChild(child) {
          this.children.push(child);
          return child;
        },
      };
    },
    dispatch(type) {
      const list = (listeners.get(type) || []).slice();
      for (const fn of list) fn({ type });
    },
  };
  return doc;
}

function makeWindow(doc, host) {
  const win = {
    __mwiShellHost: host,
    document: doc,
    location: {
      href: 'https://www.milkywayidle.com/game?characterId=681769',
      hostname: 'www.milkywayidle.com',
    },
    addEventListener(type) {
      this.__lastListenerThis = this;
      this.__lastListenerType = type;
    },
    removeEventListener() {},
    setTimeout(fn, ms) {
      return setTimeout(fn, ms || 0);
    },
    clearTimeout(id) {
      clearTimeout(id);
    },
  };
  win.top = win;
  win.parent = win;
  return win;
}

/** Mirrors the synchronous @JavascriptInterface methods of GmBridge. */
class FakeHost {
  constructor() {
    this.index = [];
    this.bundles = new Map();
    this.values = new Map();
    this.menu = new Map();
    this.errors = [];
    this.events = [];
    this.notifications = [];
    this.opened = [];
    this.clipboard = [];
    this.httpRequests = [];
    this.aborted = [];
    this.indexCalls = 0;
    this.pageBoots = 0;
  }

  getScriptIndex() {
    this.indexCalls++;
    return JSON.stringify(this.index);
  }

  getScriptBundle(id) {
    const b = this.bundles.get(id);
    return JSON.stringify(b || {});
  }

  pageBoot() {
    this.pageBoots++;
    this.menu.clear();
  }

  logScriptEvent(id, event, detail) {
    this.events.push({ id, event, detail });
  }

  reportError(id, msg) {
    this.errors.push({ id, msg });
  }

  gmGetValue(id, key) {
    const m = this.values.get(id);
    return m && m.has(key) ? m.get(key) : null;
  }

  gmGetValues(id, keysJson) {
    const m = this.values.get(id) || new Map();
    if (keysJson === null) {
      const out = {};
      for (const [k, v] of m) out[k] = JSON.parse(v);
      return JSON.stringify(out);
    }
    const out = {};
    for (const k of JSON.parse(keysJson)) {
      if (m.has(k)) out[k] = JSON.parse(m.get(k));
    }
    return JSON.stringify(out);
  }

  gmSetValue(id, key, jsonValue) {
    if (!this.values.has(id)) this.values.set(id, new Map());
    this.values.get(id).set(key, jsonValue);
  }

  gmSetValues(id, itemsJson) {
    if (!this.values.has(id)) this.values.set(id, new Map());
    const m = this.values.get(id);
    for (const [k, v] of JSON.parse(itemsJson)) m.set(k, v);
  }

  gmDeleteValue(id, key) {
    const m = this.values.get(id);
    if (m) m.delete(key);
  }

  gmDeleteValues(id, keysJson) {
    const m = this.values.get(id);
    if (m) for (const k of JSON.parse(keysJson)) m.delete(k);
  }

  gmListValues(id) {
    const m = this.values.get(id);
    return JSON.stringify(m ? Array.from(m.keys()) : []);
  }

  gmRegisterMenuCommand(scriptId, commandId, label) {
    this.menu.set(commandId, { scriptId, label });
  }

  gmUnregisterMenuCommand(scriptId, commandId) {
    this.menu.delete(commandId);
  }

  gmNotification(scriptId, title, text) {
    this.notifications.push([scriptId, title, text]);
  }

  gmOpenInTab(url) {
    this.opened.push(url);
  }

  gmSetClipboard(text) {
    this.clipboard.push(text);
  }

  gmHttpRequest(requestId, detailsJson) {
    this.httpRequests.push({ requestId, details: JSON.parse(detailsJson) });
  }

  gmHttpAbort(requestId) {
    this.aborted.push(requestId);
  }
}

function makeEntry(id, extra = {}) {
  return {
    id,
    name: extra.name || 'Script ' + id,
    version: extra.version || '1.0.0',
    description: '',
    author: '',
    namespace: '',
    runAt: extra.runAt || 'document-idle',
    grants: extra.grants || [],
    matches: [],
    updateURL: '',
    downloadURL: '',
    icon: '',
    license: '',
    homepageURL: '',
    supportURL: '',
    metaStr: '',
  };
}

function makePage(opts = {}) {
  const doc = makeDocument();
  if (opts.readyState) doc.readyState = opts.readyState;
  const host = new FakeHost();
  const win = makeWindow(doc, host);
  const sandbox = {
    window: win,
    document: doc,
    location: win.location,
    console,
    setTimeout,
    clearTimeout,
    setInterval,
    clearInterval,
    URL,
    atob,
    btoa,
    FormData,
    Blob,
    MutationObserver: FakeMutationObserver,
  };
  const context = vm.createContext(sandbox);
  const page = { doc, host, win, sandbox, context };

  page.setScripts = (scripts) => {
    host.index = scripts.map((s) => makeEntry(s.id, s));
    host.bundles = new Map(
      scripts.map((s) => [
        s.id,
        { code: s.code || '', requires: s.requires || [], resources: s.resources || [] },
      ]),
    );
  };

  page.boot = () => {
    vm.runInContext(BOOTSTRAP_SRC, context, { filename: 'mwi-bootstrap.js' });
  };

  return page;
}

// --------------------------------------------------------------------------- tests

test('document-start runs synchronously; run-at groups keep index order', async () => {
  const page = makePage();
  page.setScripts([
    { id: 'idle', runAt: 'document-idle', code: "window.__order.push('idle');" },
    {
      id: 'start1',
      runAt: 'document-start',
      code: "window.__order = window.__order || []; window.__order.push('start1');",
    },
    { id: 'end', runAt: 'document-end', code: "window.__order.push('end');" },
    { id: 'body', runAt: 'document-body', code: "window.__order.push('body');" },
    { id: 'start2', runAt: 'document-start', code: "window.__order.push('start2');" },
  ]);
  page.boot();

  // Only document-start scripts ran synchronously inside the bootstrap.
  assert.deepEqual(Array.from(page.win.__order), ['start1', 'start2']);
  assert.equal(page.win.__order.includes('idle'), false);

  page.doc.body = {};
  page.doc.readyState = 'interactive';
  page.doc.dispatch('DOMContentLoaded');
  await sleep(10);

  assert.deepEqual(Array.from(page.win.__order), [
    'start1',
    'start2',
    'end',
    'body',
    'idle',
  ]);
});

test('per-script isolation: GM values, GM_info.version, globalThis proxy, lexical eval grant', () => {
  const code = `
    window.__iso = window.__iso || {};
    var out = {};
    out.version = GM_info.script.version;
    out.versionViaGlobal = globalThis.GM_info.script.version;
    out.evalGrant = typeof eval('GM_getValue');
    out.evalSame = eval('GM_getValue') === GM_getValue;
    out.evalUnsafe = eval('unsafeWindow') === unsafeWindow;
    out.globalIsWindow = (globalThis === window) && (window === globalThis);
    out.topIsWindow = globalThis.top === window;
    out.parentIsWindow = globalThis.parent === window;
    out.unsafeIsReal = (unsafeWindow !== window) && (typeof unsafeWindow.GM_getValue === 'undefined');
    out.rawNoGm = typeof unsafeWindow.GM_getValue;
    out.inWindow = ('GM_getValue' in window);
    out.inUnsafe = ('GM_getValue' in unsafeWindow);
    out.keysHidden = Object.keys(window).indexOf('GM_getValue') === -1;
    out.globalGet = globalThis.GM_getValue === GM_getValue;
    out.windowGet = window.GM_getValue === GM_getValue;
    GM_setValue('sameKey', 'from-' + GM_info.script.version);
    out.readback = GM_getValue('sameKey');
    out.defaultVal = GM_getValue('nope', 'DEFAULT');
    out.getValuesArray = GM_getValues(['sameKey', 'nope']);
    out.getValuesDefaults = GM_getValues({ sameKey: 'fallback', nope: 'dflt2' });
    out.getValuesAll = GM_getValues(null);
    GM_setValues({ batchA: 1, batchB: { deep: [1, 2, 3] } });
    out.batchA = GM_getValue('batchA');
    out.batchB = GM_getValue('batchB');
    out.missingAfterBatch = GM_getValue('batchA2', 'gone');
    out.listBefore = GM_listValues().slice().sort();
    GM_deleteValue('batchA');
    GM_deleteValues(['batchB']);
    out.listAfter = GM_listValues().slice().sort();
    window.__iso[GM_info.script.version] = out;
  `;
  const page = makePage();
  page.setScripts([
    { id: 'a', version: '1.0.0', runAt: 'document-start', code },
    { id: 'b', version: '2.0.0', runAt: 'document-start', code },
  ]);
  page.boot();

  const iso = page.win.__iso;
  assert.ok(iso, 'scripts ran');
  assert.equal(iso['1.0.0'].version, '1.0.0');
  assert.equal(iso['2.0.0'].version, '2.0.0');
  assert.equal(iso['1.0.0'].versionViaGlobal, '1.0.0');
  assert.equal(iso['2.0.0'].versionViaGlobal, '2.0.0');

  for (const v of ['1.0.0', '2.0.0']) {
    const o = iso[v];
    assert.equal(o.evalGrant, 'function');
    assert.equal(o.evalSame, true);
    assert.equal(o.evalUnsafe, true);
    assert.equal(o.globalIsWindow, true);
    assert.equal(o.topIsWindow, true);
    assert.equal(o.parentIsWindow, true);
    assert.equal(o.unsafeIsReal, true);
    assert.equal(o.rawNoGm, 'undefined');
    assert.equal(o.inWindow, true);
    assert.equal(o.inUnsafe, false);
    assert.equal(o.keysHidden, true);
    assert.equal(o.globalGet, true);
    assert.equal(o.windowGet, true);
    assert.equal(o.readback, 'from-' + v);
    assert.equal(o.defaultVal, 'DEFAULT');
    assert.equal(o.getValuesArray.sameKey, 'from-' + v);
    assert.equal('nope' in o.getValuesArray, false);
    assert.equal(o.getValuesDefaults.sameKey, 'from-' + v);
    assert.equal(o.getValuesDefaults.nope, 'dflt2');
    assert.equal(o.getValuesAll.sameKey, 'from-' + v);
    assert.equal(o.batchA, 1);
    assert.deepEqual(JSON.parse(JSON.stringify(o.batchB)), { deep: [1, 2, 3] });
    assert.equal(o.missingAfterBatch, 'gone');
    assert.deepEqual(Array.from(o.listBefore), ['batchA', 'batchB', 'sameKey']);
    assert.deepEqual(Array.from(o.listAfter), ['sameKey']);
  }

  // The two namespaces never mixed.
  assert.equal(page.host.values.get('a').get('sameKey'), '"from-1.0.0"');
  assert.equal(page.host.values.get('b').get('sameKey'), '"from-2.0.0"');

  // The real page window was never polluted with GM grants.
  assert.equal(page.win.GM_getValue, undefined);
  assert.equal(page.win.GM_info, undefined);
  assert.equal('GM_getValue' in page.win, false);
  assert.equal('GM_getValue' in page.win.__mwiShellHost, false);
});

test('globalThis window methods are bound to the real window; assignment forwards', async () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'binding',
      runAt: 'document-start',
      code: `
        window.addEventListener('probe', function () {});
        window.__boundThisIsUnsafe = window.__lastListenerThis === unsafeWindow;
        window.__boundType = window.__lastListenerType;
        globalThis.__assignedThroughProxy = 42;
        window.setTimeout(function () { window.__timeoutRan = true; }, 0);
      `,
    },
  ]);
  page.boot();
  assert.equal(page.win.__boundThisIsUnsafe, true);
  assert.equal(page.win.__boundType, 'probe');
  assert.equal(page.win.__assignedThroughProxy, 42);
  await sleep(10);
  assert.equal(page.win.__timeoutRan, true);
});

test('value change listeners fire for real changes (set/setValues/delete) with remote=false', () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'changes',
      runAt: 'document-start',
      code: `
        window.__changes = [];
        var lid = GM_addValueChangeListener('w', function (name, oldV, newV, remote) {
          window.__changes.push([name, oldV === undefined ? '<undef>' : oldV,
            newV === undefined ? '<undef>' : newV, remote]);
        });
        GM_setValue('w', 1);
        GM_setValue('w', 1);
        GM_setValue('w', 2);
        GM_setValues({ w: 3, other: 9 });
        GM_deleteValue('w');
        GM_removeValueChangeListener(lid);
        GM_setValue('w', 4);
        window.__changesJson = JSON.stringify(window.__changes);
      `,
    },
  ]);
  page.boot();
  assert.deepEqual(JSON.parse(page.win.__changesJson), [
    ['w', '<undef>', 1, false],
    ['w', 1, 2, false],
    ['w', 2, 3, false],
    ['w', 3, '<undef>', false],
  ]);
  // After remove: the final setValue must not reach the listener.
  assert.equal(page.win.__changes.length, 4);
  assert.equal(page.win.GM_getValue, undefined);
});

test('menu commands register, invoke and unregister through the page shell API', () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'menu',
      runAt: 'document-start',
      code: `
        window.__menuRan = 0;
        window.__cmdId = GM_registerMenuCommand('Menu A', function () { window.__menuRan++; });
        window.__cmdId2 = GM_registerMenuCommand('Menu B', function () {});
        GM_unregisterMenuCommand(window.__cmdId2);
      `,
    },
  ]);
  page.boot();

  assert.equal(page.host.menu.size, 1);
  assert.equal(page.host.menu.get(page.win.__cmdId).label, 'Menu A');
  assert.equal(page.host.menu.get(page.win.__cmdId).scriptId, 'menu');
  assert.equal(page.win.__mwiShell.runMenuCommand(page.win.__cmdId), true);
  assert.equal(page.win.__menuRan, 1);
  assert.equal(page.win.__mwiShell.runMenuCommand(page.win.__cmdId2), false);
  assert.equal(typeof page.win.__mwiShell.runMenuCommand('nope'), 'boolean');
});

test('GM_addStyle is safe at document-start before head/documentElement exist', () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'style',
      runAt: 'document-start',
      code: `
        window.__styleEl = GM_addStyle('body { color: red; }');
        window.__styleNoThrow = true;
      `,
    },
  ]);
  page.boot();
  assert.equal(page.win.__styleNoThrow, true);
  assert.equal(page.host.errors.length, 0);
  assert.equal(page.doc.head, null);
  assert.equal(page.doc.documentElement, null);

  const root = { children: [], appendChild(c) { this.children.push(c); return c; } };
  page.doc.documentElement = root;
  fireMutation(page.doc);

  assert.equal(root.children.length, 1);
  assert.equal(root.children[0].tagName, 'STYLE');
  assert.equal(root.children[0].textContent, 'body { color: red; }');
  assert.equal(root.children[0], page.win.__styleEl);
});

test('GM_xmlhttpRequest: FormData, callbacks, .then, json, arraybuffer and abort', async () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'http',
      runAt: 'document-start',
      code: `
        window.__http = {};
        var req = GM.xmlHttpRequest({
          method: 'POST',
          url: '/api/form',
          headers: { 'X-Test': '1' },
          data: (function () { var f = new FormData(); f.append('field', 'value'); return f; })(),
          responseType: 'json',
          timeout: 1234,
          onload: function (r) {
            window.__http.callback = {
              status: r.status, finalUrl: r.finalUrl, response: r.response,
              text: r.responseText, headers: r.responseHeaders
            };
          }
        });
        window.__http.thenStatus = -1;
        req.then(function (r) { window.__http.thenStatus = r.status; });
        window.__http.abortable = GM.xmlHttpRequest({
          url: '/api/never', responseType: 'text',
          onabort: function () { window.__http.aborted = true; }
        });
        window.__http.abortable.catch(function (e) { window.__http.abortError = e.name; });
        window.__http.abortable.abort();
        window.__http.ab = GM.xmlHttpRequest({ url: '/api/ab', responseType: 'arraybuffer' });
        window.__http.ab.then(function (r) {
          var u = new Uint8Array(r.response);
          window.__http.abLength = r.response.byteLength;
          window.__http.abFirst = u[0];
        });
        window.__http.aliases = typeof GM.xmlHttpRequest === 'function'
          && typeof GM_xmlhttpRequest === 'function'
          && GM.xmlHttpRequest === GM_xmlhttpRequest;
      `,
    },
  ]);
  page.boot();
  await sleep(10);

  assert.equal(page.win.__http.aliases, true);
  assert.equal(page.win.__http.aborted, true);
  assert.equal(page.win.__http.abortError, 'AbortError');
  assert.equal(page.host.aborted.length, 1);
  assert.equal(page.host.httpRequests.length, 2, 'aborted request must not be sent');

  const formReq = page.host.httpRequests.find((r) => r.details.url.endsWith('/api/form'));
  const abReq = page.host.httpRequests.find((r) => r.details.url.endsWith('/api/ab'));
  assert.ok(formReq, 'form request sent');
  assert.ok(abReq, 'arraybuffer request sent');

  const d = formReq.details;
  assert.equal(d.method, 'POST');
  assert.equal(d.url, 'https://www.milkywayidle.com/api/form');
  assert.equal(d.headers['X-Test'], '1');
  assert.equal(d.responseType, 'json');
  assert.equal(d.timeout, 1234);
  assert.equal(d.body.kind, 'form');
  assert.deepEqual(d.body.parts[0].slice(0, 2), ['field', 'value']);
  assert.equal(d.body.parts[0][2], null);

  page.win.__mwiShell.httpResult(
    formReq.requestId,
    JSON.stringify({
      status: 200,
      statusText: 'OK',
      finalUrl: d.url,
      headers: 'content-type: application/json\nx-test: yes',
      bodyText: '{"ok":true}',
    }),
  );
  await sleep(10);

  const cb = page.win.__http.callback;
  assert.equal(cb.status, 200);
  assert.equal(cb.finalUrl, d.url);
  assert.equal(cb.response.ok, true);
  assert.equal(cb.text, '{"ok":true}');
  assert.match(cb.headers, /content-type: application\/json/);
  assert.equal(page.win.__http.thenStatus, 200);

  const bytes = Buffer.from([1, 2, 3, 255]);
  page.win.__mwiShell.httpResult(
    abReq.requestId,
    JSON.stringify({
      status: 200,
      statusText: 'OK',
      finalUrl: abReq.details.url,
      headers: 'content-type: application/octet-stream',
      bodyBase64: bytes.toString('base64'),
    }),
  );
  await sleep(10);
  assert.equal(page.win.__http.abLength, 4);
  assert.equal(page.win.__http.abFirst, 1);
});

test('script errors are isolated and reported (throw + syntax error + continue)', () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'throws',
      runAt: 'document-start',
      code: "window.__ranBoom = (window.__ranBoom || 0) + 1; throw new Error('kaboom');",
    },
    { id: 'syntax', runAt: 'document-start', code: 'function oops( { ' },
    { id: 'ok', runAt: 'document-start', code: 'window.__afterErrors = true;' },
  ]);
  page.boot();

  assert.equal(page.win.__ranBoom, 1);
  assert.equal(page.win.__afterErrors, true);
  const byId = Object.fromEntries(page.host.errors.map((e) => [e.id, e.msg]));
  assert.match(byId.throws, /kaboom/);
  assert.match(byId.syntax, /SyntaxError|Unexpected|missing/i);
  assert.ok(page.host.events.some((e) => e.id === 'throws' && e.event === 'error'));
  assert.ok(page.host.events.some((e) => e.id === 'syntax' && e.event === 'error'));
  assert.ok(page.host.events.some((e) => e.id === 'ok' && e.event === 'ok'));
});

test('@require code shares the wrapper scope, is newline/semicolon separated, and can use grants', () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'req',
      runAt: 'document-start',
      requires: [
        {
          url: 'https://example.test/lib.js',
          code: 'globalThis.__fromRequire = 41; var requireLexicalValue = 1; // trailing comment',
        },
      ],
      code: `
        window.__requireResult = {
          global: window.__fromRequire,
          lexical: requireLexicalValue,
          evalGrant: typeof eval('GM_getValue')
        };
      `,
    },
  ]);
  page.boot();
  const r = page.win.__requireResult;
  assert.equal(r.global, 41);
  assert.equal(r.lexical, 1);
  assert.equal(r.evalGrant, 'function');
});

test('GM_getResourceText exposes only that script bundle resources (sync + GM Promise)', async () => {
  const json = '{\n  "version": 1,\n  "name": "血刃斩",\n  "quote": "a\\"b",\n  "slash": "c\\\\d"\n}\n';
  const big = 'x'.repeat(300000);
  const page = makePage();
  page.setScripts([
    {
      id: 'res-a',
      runAt: 'document-start',
      resources: [
        { name: 'mwiCombat', url: 'https://example.test/snapshot.json', code: json },
        { name: 'big', url: 'https://example.test/big.txt', code: big },
      ],
      code: `
        window.__res = {
          type: typeof GM_getResourceText,
          text: GM_getResourceText('mwiCombat'),
          bigLength: GM_getResourceText('big').length,
          bigTail: GM_getResourceText('big').slice(-4),
          missing: GM_getResourceText('notThere'),
          noArg: GM_getResourceText(),
          protoName: GM_getResourceText('toString'),
          evalSame: eval('GM_getResourceText') === GM_getResourceText,
          evalType: typeof eval('GM_getResourceText'),
          globalSame: globalThis.GM_getResourceText === GM_getResourceText,
          windowHas: 'GM_getResourceText' in window,
          dottedType: typeof GM.getResourceText,
          globalDottedSame: globalThis.GM.getResourceText === GM.getResourceText
        };
        GM.getResourceText('mwiCombat').then(function (t) { window.__res.promiseText = t; });
        GM.getResourceText('notThere').then(function (t) { window.__res.promiseMissing = t === null ? 'null' : typeof t; });
      `,
    },
  ]);
  page.boot();
  await sleep(10);

  const r = page.win.__res;
  assert.equal(r.type, 'function');
  assert.equal(r.text, json);
  assert.equal(JSON.parse(r.text).name, '血刃斩');
  assert.equal(JSON.parse(r.text).quote, 'a"b');
  assert.equal(JSON.parse(r.text).slash, 'c\\d');
  assert.equal(r.bigLength, 300000);
  assert.equal(r.bigTail, 'xxxx');
  assert.equal(r.missing, null);
  assert.equal(r.noArg, null);
  assert.equal(r.protoName, null);
  assert.equal(r.evalSame, true);
  assert.equal(r.evalType, 'function');
  assert.equal(r.globalSame, true);
  assert.equal(r.windowHas, true);
  assert.equal(r.dottedType, 'function');
  assert.equal(r.globalDottedSame, true);
  assert.equal(r.promiseText, json);
  assert.equal(r.promiseMissing, 'null');
  // The real page window is never polluted with the resource grant.
  assert.equal(page.win.GM_getResourceText, undefined);
  assert.equal('GM_getResourceText' in page.win, false);
});

test('@resource bodies are isolated per script: same name, different text, scripts without resources', () => {
  const code = `
    window.__r = window.__r || {};
    window.__r[window.__rCurrent] = {
      same: GM_getResourceText('shared'),
      only: GM_getResourceText('onlyHere'),
      evalType: typeof eval('GM_getResourceText')
    };
  `;
  const page = makePage();
  page.setScripts([
    {
      id: 'iso-a',
      version: '1.0.0',
      runAt: 'document-start',
      resources: [
        { name: 'shared', url: 'https://example.test/a.txt', code: 'A-TEXT' },
        { name: 'onlyHere', url: 'https://example.test/only.txt', code: 'ONLY-A' },
      ],
      code: "window.__rCurrent = 'a';" + code,
    },
    {
      id: 'iso-b',
      version: '2.0.0',
      runAt: 'document-start',
      resources: [{ name: 'shared', url: 'https://example.test/b.txt', code: 'B-TEXT' }],
      code: "window.__rCurrent = 'b';" + code,
    },
    {
      id: 'iso-none',
      version: '3.0.0',
      runAt: 'document-start',
      code: "window.__rCurrent = 'none';" + code,
    },
  ]);
  page.boot();

  assert.equal(page.win.__r.a.same, 'A-TEXT');
  assert.equal(page.win.__r.a.only, 'ONLY-A');
  assert.equal(page.win.__r.b.same, 'B-TEXT');
  assert.equal(page.win.__r.b.only, null);
  assert.equal(page.win.__r.none.same, null);
  assert.equal(page.win.__r.none.only, null);
  for (const k of ['a', 'b', 'none']) {
    assert.equal(page.win.__r[k].evalType, 'function');
  }
  // Resource text never leaks into the real page window.
  assert.equal(page.win.GM_getResourceText, undefined);
  assert.equal(page.win.shared, undefined);
});

test('sub-frames do nothing; a second boot in the same document is a no-op', () => {
  const frame = makePage();
  frame.win.top = { different: true };
  frame.setScripts([{ id: 'x', runAt: 'document-start', code: 'window.__frameRan = true;' }]);
  frame.boot();
  assert.equal(frame.host.indexCalls, 0);
  assert.equal(frame.host.pageBoots, 0);
  assert.equal(frame.win.__frameRan, undefined);
  assert.equal(frame.win.__mwiShellBooted__, undefined);

  const page = makePage();
  page.setScripts([{ id: 'x', runAt: 'document-start', code: 'window.__bootRuns=(window.__bootRuns||0)+1;' }]);
  page.boot();
  page.boot();
  assert.equal(page.host.indexCalls, 1);
  assert.equal(page.host.pageBoots, 1);
  assert.equal(page.win.__bootRuns, 1);
});

test('GM_notification / GM_openInTab / GM_setClipboard reach the host', () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'side',
      runAt: 'document-start',
      code: `
        GM_notification('hello body', 'hello title');
        GM_notification({ title: 'obj title', text: 'obj text' });
        GM_openInTab('https://example.test/page');
        GM_setClipboard('copied text');
      `,
    },
  ]);
  page.boot();
  assert.deepEqual(page.host.notifications, [
    ['side', 'hello title', 'hello body'],
    ['side', 'obj title', 'obj text'],
  ]);
  assert.deepEqual(page.host.opened, ['https://example.test/page']);
  assert.deepEqual(page.host.clipboard, ['copied text']);
});

test('trace events: prepare precedes bundle lookup, start and ok per synchronous script', () => {
  const page = makePage();
  page.setScripts([
    { id: 'trace1', runAt: 'document-start', version: '1.2.3', code: 'window.__trace1 = true;' },
    { id: 'trace2', runAt: 'document-start', version: '2.0.0', code: 'window.__trace2 = true;' },
  ]);
  const eventsAtBundleRead = [];
  const realGetBundle = page.host.getScriptBundle.bind(page.host);
  page.host.getScriptBundle = (id) => {
    eventsAtBundleRead.push({
      id,
      events: page.host.events.map((e) => [e.id, e.event]),
    });
    return realGetBundle(id);
  };

  page.boot();
  assert.equal(page.win.__trace1, true);
  assert.equal(page.win.__trace2, true);

  // prepare is sent before getScriptBundle is called for every script.
  assert.deepEqual(eventsAtBundleRead.map((r) => r.id), ['trace1', 'trace2']);
  for (const read of eventsAtBundleRead) {
    const last = read.events[read.events.length - 1];
    assert.deepEqual(last, [read.id, 'prepare']);
  }

  assert.deepEqual(page.host.events.map((e) => [e.id, e.event]), [
    ['-', 'boot'],
    ['trace1', 'prepare'],
    ['trace1', 'start'],
    ['trace1', 'ok'],
    ['trace2', 'prepare'],
    ['trace2', 'start'],
    ['trace2', 'ok'],
  ]);
  for (const id of ['trace1', 'trace2']) {
    const seq = page.host.events.filter((e) => e.id === id).map((e) => e.event);
    assert.deepEqual(seq, ['prepare', 'start', 'ok']);
    assert.ok(seq.indexOf('prepare') < seq.indexOf('start'));
    assert.ok(seq.indexOf('start') < seq.indexOf('ok'));
  }
  const prepared = page.host.events.find((e) => e.id === 'trace1' && e.event === 'prepare');
  assert.equal(prepared.detail, 'runAt=document-start');
});

test('trace events: dom-ready fires once on DOMContentLoaded, not per idle script', async () => {
  const page = makePage();
  page.setScripts([
    { id: 'idle1', runAt: 'document-idle', code: 'window.__idle1 = true;' },
    { id: 'end', runAt: 'document-end', code: 'window.__endRan = true;' },
    { id: 'idle2', runAt: 'document-idle', code: 'window.__idle2 = true;' },
  ]);
  page.boot();

  // Before DOMContentLoaded only boot has been logged.
  assert.equal(page.host.events.filter((e) => e.event === 'dom-ready').length, 0);
  assert.deepEqual(page.host.events.map((e) => [e.id, e.event]), [['-', 'boot']]);

  page.doc.readyState = 'interactive';
  page.doc.dispatch('DOMContentLoaded');
  await sleep(10);

  assert.equal(page.win.__endRan, true);
  assert.equal(page.win.__idle1, true);
  assert.equal(page.win.__idle2, true);
  assert.deepEqual(page.host.events.map((e) => [e.id, e.event]), [
    ['-', 'boot'],
    ['-', 'dom-ready'],
    ['end', 'prepare'],
    ['end', 'start'],
    ['end', 'ok'],
    ['idle1', 'prepare'],
    ['idle1', 'start'],
    ['idle1', 'ok'],
    ['idle2', 'prepare'],
    ['idle2', 'start'],
    ['idle2', 'ok'],
  ]);
  const ready = page.host.events.filter((e) => e.event === 'dom-ready');
  assert.equal(ready.length, 1);
  assert.equal(ready[0].id, '-');
  assert.equal(ready[0].detail, '');

  // A second DOMContentLoaded dispatch must not emit another marker.
  page.doc.dispatch('DOMContentLoaded');
  await sleep(10);
  assert.equal(page.host.events.filter((e) => e.event === 'dom-ready').length, 1);
});

test('trace events: dom-ready fires immediately once when the document is already ready', async () => {
  const page = makePage({ readyState: 'complete' });
  page.setScripts([
    { id: 'startReady', runAt: 'document-start', code: 'window.__startReady = true;' },
    { id: 'idleReady', runAt: 'document-idle', code: 'window.__idleReady = true;' },
  ]);
  page.boot();

  assert.equal(page.win.__startReady, true);
  assert.deepEqual(
    page.host.events.filter((e) => e.event === 'dom-ready'),
    [{ id: '-', event: 'dom-ready', detail: '' }],
  );

  await sleep(10);
  assert.equal(page.win.__idleReady, true);
  page.doc.dispatch('DOMContentLoaded');
  await sleep(10);
  assert.equal(page.host.events.filter((e) => e.event === 'dom-ready').length, 1);
});

// --------------------------------------------------------------------------- optional
// These run only when the six current online sources are present at MWI_SOURCE_DIR
// (default /private/tmp/mwi-source). They read the metadata header / source text, never
// ship it. The source files are deliberately outside the repository.

const sourceDir = process.env.MWI_SOURCE_DIR || '/private/tmp/mwi-source';

test('every @grant named by the current online scripts is available to that script', (t) => {
  if (!existsSync(sourceDir)) {
    t.skip('online source directory not present: ' + sourceDir);
    return;
  }
  const files = readdirSync(sourceDir).filter((f) => f.endsWith('.user.js'));
  if (!files.length) {
    t.skip('no *.user.js files in ' + sourceDir);
    return;
  }
  const grants = new Set();
  for (const f of files) {
    const text = readFileSync(path.join(sourceDir, f), 'utf8');
    const block = /\/\/\s*==UserScript==([\s\S]*?)\/\/\s*==\/UserScript==/.exec(text);
    if (!block) continue;
    for (const line of block[1].split(/\r?\n/)) {
      const m = /@grant\s+(\S+)/.exec(line);
      if (m) grants.add(m[1]);
    }
  }
  grants.delete('none');
  assert.ok(grants.size > 0, 'grants parsed');
  const legacy = Array.from(grants).filter((g) => g.startsWith('GM_'));
  const dotted = Array.from(grants).filter((g) => g.startsWith('GM.')).map((g) => g.slice(3));

  const page = makePage();
  page.setScripts([
    {
      id: 'grants',
      runAt: 'document-start',
      code: `
        window.__grantCheck = {};
        var legacy = ${JSON.stringify(legacy)};
        for (var i = 0; i < legacy.length; i++) {
          window.__grantCheck[legacy[i]] = typeof eval(legacy[i]);
        }
        var dotted = ${JSON.stringify(dotted)};
        for (var j = 0; j < dotted.length; j++) {
          window.__grantCheck['GM.' + dotted[j]] = typeof GM[dotted[j]];
        }
        window.__grantCheck['unsafeWindow'] = typeof unsafeWindow;
      `,
    },
  ]);
  page.boot();
  for (const g of legacy) {
    assert.notEqual(page.win.__grantCheck[g], 'undefined', g + ' missing');
  }
  for (const g of dotted) {
    assert.notEqual(page.win.__grantCheck['GM.' + g], 'undefined', 'GM.' + g + ' missing');
  }
  assert.equal(page.win.__grantCheck.unsafeWindow, 'object');
});

test('current online script bodies compile inside the wrapper parameter scope', (t) => {
  if (!existsSync(sourceDir)) {
    t.skip('online source directory not present: ' + sourceDir);
    return;
  }
  const files = readdirSync(sourceDir).filter((f) => f.endsWith('.user.js'));
  if (!files.length) {
    t.skip('no *.user.js files in ' + sourceDir);
    return;
  }
  const params = [
    'GM', 'GM_info', 'GM_getValue', 'GM_setValue', 'GM_deleteValue', 'GM_listValues',
    'GM_getValues', 'GM_setValues', 'GM_deleteValues', 'GM_addValueChangeListener',
    'GM_removeValueChangeListener', 'GM_addStyle', 'GM_xmlhttpRequest', 'GM_notification',
    'GM_registerMenuCommand', 'GM_unregisterMenuCommand', 'GM_openInTab', 'GM_setClipboard',
    'GM_getResourceText', 'unsafeWindow', 'globalThis', 'window', 'self',
  ];
  for (const f of files) {
    const source = readFileSync(path.join(sourceDir, f), 'utf8');
    assert.doesNotThrow(() => Function(...params, source), f);
  }
});

test('GM_xmlhttpRequest accepts camelCase callback aliases (onLoad/onError)', async () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'camel',
      runAt: 'document-start',
      code: `
        window.__camel = 0;
        GM_xmlhttpRequest({ url: '/camel', onLoad: function (r) { window.__camel = r.status; } });
      `,
    },
  ]);
  page.boot();
  await sleep(5);
  const req = page.host.httpRequests[0];
  assert.ok(req);
  page.win.__mwiShell.httpResult(req.requestId, JSON.stringify({
    status: 204, statusText: 'No Content', finalUrl: req.details.url,
    headers: '', bodyText: '',
  }));
  await sleep(5);
  assert.equal(page.win.__camel, 204);
});

test('GM_xmlhttpRequest responseType blob and text', async () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'resp',
      runAt: 'document-start',
      code: `
        GM_xmlhttpRequest({ url: '/blob', responseType: 'blob' }).then(function (r) {
          window.__blobSize = r.response.size;
          window.__blobType = r.response.type;
          window.__blobIs = r.response instanceof Blob;
        });
        GM.xmlHttpRequest({ url: '/text', responseType: 'text' }).then(function (r) {
          window.__text = r.responseText;
          window.__textResponse = r.response;
        });
      `,
    },
  ]);
  page.boot();
  await sleep(5);
  const blobReq = page.host.httpRequests.find((r) => r.details.url.endsWith('/blob'));
  const textReq = page.host.httpRequests.find((r) => r.details.url.endsWith('/text'));
  assert.ok(blobReq && textReq);
  page.win.__mwiShell.httpResult(blobReq.requestId, JSON.stringify({
    status: 200, statusText: 'OK', finalUrl: blobReq.details.url,
    headers: 'content-type: text/plain; charset=utf-8',
    bodyBase64: Buffer.from('abcd').toString('base64'),
  }));
  page.win.__mwiShell.httpResult(textReq.requestId, JSON.stringify({
    status: 200, statusText: 'OK', finalUrl: textReq.details.url,
    headers: 'content-type: text/plain', bodyText: 'hello',
  }));
  await sleep(10);
  assert.equal(page.win.__blobSize, 4);
  assert.equal(page.win.__blobType, 'text/plain');
  assert.equal(page.win.__blobIs, true);
  assert.equal(page.win.__text, 'hello');
  assert.equal(page.win.__textResponse, 'hello');
});

test('top-level "use strict" stays a directive with and without @require code', () => {
  const page = makePage();
  page.setScripts([
    {
      id: 'strict-no-req',
      runAt: 'document-start',
      code: '"use strict";\nwindow.__strictNoReq = (function () { return this; })();',
    },
    {
      id: 'strict-req',
      runAt: 'document-start',
      requires: [{ url: 'https://x.test/r.js', code: 'window.__reqRan = true;' }],
      code: '"use strict";\nwindow.__strictReq = (function () { return this; })();',
    },
    {
      id: 'sloppy',
      runAt: 'document-start',
      code: 'window.__sloppy = (function () { return this; })();',
    },
  ]);
  page.boot();
  assert.equal(page.win.__reqRan, true);
  assert.equal(page.win.__strictNoReq, undefined);
  assert.equal(page.win.__strictReq, undefined);
  assert.notEqual(page.win.__sloppy, undefined);
});
