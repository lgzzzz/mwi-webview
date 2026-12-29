/*
 * MWI Shell userscript bootstrap.
 *
 * Registered with WebViewCompat.addDocumentStartJavaScript (or evaluated in onPageStarted
 * as a fallback). It is intentionally small: the script bodies are fetched one at a time
 * through the synchronous __mwiShellHost JavaScript interface, never embedded here.
 *
 * Design notes:
 *  - Runs in the page's main world so userscripts can hook page objects (e.g. WebSocket).
 *  - Each script gets its own function wrapper: GM grants are parameters (so direct
 *    eval("GM_getValue") resolves lexically), plus a per-script globalThis proxy that
 *    answers GM_* / GM_info / unsafeWindow without touching the real window.GM_*.
 *  - Single-script exceptions are caught and reported; the remaining scripts still run.
 *  - @run-at ordering: document-start synchronously, then document-body, document-end
 *    (DOMContentLoaded) and document-idle (DOMContentLoaded + timeout), default idle.
 */
(function () {
  'use strict';

  // addDocumentStartJavaScript matches every frame; only the top frame runs scripts.
  if (window.top !== window) {
    return;
  }
  if (window.__mwiShellBooted__) {
    return;
  }
  try {
    Object.defineProperty(window, '__mwiShellBooted__', {
      value: true,
      enumerable: false,
      configurable: false,
      writable: false
    });
  } catch (e) {
    window.__mwiShellBooted__ = true;
  }

  var host = window.__mwiShellHost;
  if (!host) {
    return;
  }

  var TAG = '[MWIEngine]';
  var hasOwn = Object.prototype.hasOwnProperty;

  var valueListeners = new Map(); // listenerId -> { sid, key, cb }
  var listenerSeq = 0;
  var menuCallbacks = new Map(); // commandId -> function
  var menuSeq = 0;
  var httpPending = new Map(); // requestId -> in-flight state
  var httpSeq = 0;

  function logEvent(scriptId, event, detail) {
    try {
      host.logScriptEvent(String(scriptId || '-'), String(event || 'event'),
          detail == null ? '' : String(detail));
    } catch (e) {
    }
    try {
      console.info(TAG, 'scriptEvent', scriptId || '-', event, detail == null ? '' : detail);
    } catch (e) {
    }
  }

  function reportScriptError(sid, e) {
    var msg;
    try {
      msg = e && e.stack ? String(e.stack) : String(e);
    } catch (x) {
      msg = 'unknown error';
    }
    if (msg.length > 4000) {
      msg = msg.slice(0, 4000);
    }
    try {
      host.reportError(sid, msg);
    } catch (x) {
    }
    logEvent(sid, 'error', msg);
    try {
      console.error(TAG, 'scriptError', sid, e);
    } catch (x) {
    }
  }

  // ---------------------------------------------------------------- GM storage helpers

  function decodeRaw(raw) {
    if (raw === null || raw === undefined) {
      return undefined;
    }
    try {
      return JSON.parse(raw);
    } catch (e) {
      return undefined;
    }
  }

  function notifyChange(sid, key, oldRaw, newRaw) {
    if (!valueListeners.size) {
      return;
    }
    var oldVal = decodeRaw(oldRaw);
    var newVal = decodeRaw(newRaw);
    valueListeners.forEach(function (l) {
      if (l.sid !== sid || l.key !== key) {
        return;
      }
      try {
        l.cb(key, oldVal, newVal, false);
      } catch (e) {
        reportScriptError(sid, e);
      }
    });
  }

  // ---------------------------------------------------------------- http body helpers

  function arrayBufferToBase64(buffer) {
    var bytes = new Uint8Array(buffer);
    var bin = '';
    for (var i = 0; i < bytes.length; i += 0x8000) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
    }
    return btoa(bin);
  }

  function decodeBase64ToArrayBuffer(b64) {
    var bin;
    try {
      bin = atob(b64 || '');
    } catch (e) {
      bin = '';
    }
    var len = bin.length;
    var out = new Uint8Array(len);
    for (var i = 0; i < len; i++) {
      out[i] = bin.charCodeAt(i) & 255;
    }
    return out.buffer;
  }

  function blobToBase64(blob) {
    return new Promise(function (resolve, reject) {
      try {
        if (typeof FileReader !== 'undefined') {
          var fr = new FileReader();
          fr.onload = function () {
            var s = String(fr.result || '');
            var i = s.indexOf(',');
            resolve(i >= 0 ? s.slice(i + 1) : s);
          };
          fr.onerror = function () {
            reject(fr.error || new Error('FileReader error'));
          };
          fr.readAsDataURL(blob);
        } else if (blob && typeof blob.arrayBuffer === 'function') {
          blob.arrayBuffer().then(function (buf) {
            resolve(arrayBufferToBase64(buf));
          }, reject);
        } else {
          reject(new Error('cannot read Blob'));
        }
      } catch (e) {
        reject(e);
      }
    });
  }

  function prepareBody(data) {
    if (data === undefined || data === null) {
      return Promise.resolve(null);
    }
    if (typeof data === 'string') {
      return Promise.resolve({ kind: 'text', text: data });
    }
    if (typeof FormData !== 'undefined' && data instanceof FormData) {
      return new Promise(function (resolve, reject) {
        var parts = [];
        var pending = [];
        try {
          data.forEach(function (value, name) {
            if (typeof value === 'string') {
              parts.push([name, value, null, null, null]);
            } else if (value && typeof value === 'object' && typeof value.arrayBuffer === 'function') {
              pending.push(blobToBase64(value).then(function (b64) {
                parts.push([name, null, value.name || 'blob', value.type || '', b64]);
              }));
            } else {
              parts.push([name, String(value), null, null, null]);
            }
          });
        } catch (e) {
          reject(e);
          return;
        }
        Promise.all(pending).then(function () {
          resolve({ kind: 'form', parts: parts });
        }, reject);
      });
    }
    if (typeof URLSearchParams !== 'undefined' && data instanceof URLSearchParams) {
      return Promise.resolve({ kind: 'text', text: data.toString() });
    }
    if (typeof ArrayBuffer !== 'undefined' && data instanceof ArrayBuffer) {
      return Promise.resolve({ kind: 'base64', base64: arrayBufferToBase64(data) });
    }
    if (typeof ArrayBuffer !== 'undefined' && ArrayBuffer.isView && ArrayBuffer.isView(data)) {
      var sliced = data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength);
      return Promise.resolve({ kind: 'base64', base64: arrayBufferToBase64(sliced) });
    }
    if (typeof Blob !== 'undefined' && data instanceof Blob) {
      return blobToBase64(data).then(function (b64) {
        return { kind: 'base64', base64: b64 };
      });
    }
    try {
      return Promise.resolve({ kind: 'text', text: JSON.stringify(data) });
    } catch (e) {
      return Promise.reject(e);
    }
  }

  function pickFn(obj, lower, camel) {
    if (typeof obj[lower] === 'function') {
      return obj[lower];
    }
    if (typeof obj[camel] === 'function') {
      return obj[camel];
    }
    return null;
  }

  function absoluteUrl(u) {
    var s = String(u == null ? '' : u);
    try {
      return new URL(s, location.href).href;
    } catch (e) {
      return s;
    }
  }

  function headersToObject(h) {
    var out = {};
    if (!h || typeof h !== 'object') {
      return out;
    }
    for (var k in h) {
      if (!hasOwn.call(h, k)) {
        continue;
      }
      var v = h[k];
      if (v === undefined || v === null) {
        continue;
      }
      out[String(k)] = Array.isArray(v) ? v.map(String) : String(v);
    }
    return out;
  }

  function mimeFromHeaders(s) {
    var m = /(?:^|\n)\s*content-type\s*:\s*([^\n]*)/i.exec(s || '');
    return m ? m[1].trim().split(';')[0] : '';
  }

  function buildHttpResponse(state, p) {
    var response = {
      readyState: 4,
      status: Number(p.status) || 0,
      statusText: p.statusText || '',
      finalUrl: p.finalUrl || state.url,
      responseURL: p.finalUrl || state.url,
      responseHeaders: p.headers || ''
    };
    var rtype = state.responseType;
    var text = p.bodyText;
    if (rtype === 'json') {
      if (text !== undefined && text !== null) {
        try {
          response.response = JSON.parse(text);
        } catch (e) {
          response.response = null;
        }
        response.responseText = text;
      } else {
        response.response = null;
        response.responseText = '';
      }
    } else if (rtype === 'arraybuffer') {
      response.response = decodeBase64ToArrayBuffer(p.bodyBase64 || '');
    } else if (rtype === 'blob') {
      var ab = decodeBase64ToArrayBuffer(p.bodyBase64 || '');
      response.response = new Blob([ab], { type: mimeFromHeaders(p.headers || '') });
    } else {
      response.responseText = text == null ? '' : text;
      response.response = response.responseText;
    }
    return response;
  }

  // Called by the native side (via evaluateJavascript) when an OkHttp request finishes.
  function httpResult(requestId, payloadJson) {
    var state = httpPending.get(String(requestId));
    if (!state) {
      return;
    }
    httpPending.delete(String(requestId));
    if (state.settled) {
      return;
    }
    var p;
    try {
      p = JSON.parse(payloadJson || '{}');
    } catch (e) {
      p = { error: 'invalid response payload' };
    }
    if (p.error || p.aborted || p.timedOut) {
      state.settled = true;
      var aborted = state.aborted || !!p.aborted;
      var cb = aborted ? state.callbacks.onabort
          : (p.timedOut ? state.callbacks.ontimeout : state.callbacks.onerror);
      var msg = p.error || (aborted ? 'aborted' : (p.timedOut ? 'timeout' : 'error'));
      var bad = {
        readyState: 4,
        status: 0,
        statusText: '',
        finalUrl: p.finalUrl || state.url,
        responseHeaders: '',
        error: msg
      };
      if (cb) {
        try {
          cb(bad);
        } catch (e) {
        }
      }
      var err = new Error(msg);
      if (aborted) {
        err.name = 'AbortError';
      }
      try {
        state.reject(err);
      } catch (e) {
      }
      return;
    }
    state.settled = true;
    var response = buildHttpResponse(state, p);
    if (state.callbacks.onreadystatechange) {
      try {
        state.callbacks.onreadystatechange(response);
      } catch (e) {
      }
    }
    if (state.callbacks.onload) {
      try {
        state.callbacks.onload(response);
      } catch (e) {
        reportScriptError(state.sid, e);
      }
    }
    try {
      state.resolve(response);
    } catch (e) {
    }
  }

  // ---------------------------------------------------------------- per-script GM API

  function createGm(sid, info, resources) {
    var script = info || {};
    // @resource bodies travel in the script bundle as name -> text (already offline in
    // the store); each script only sees its own resources.
    var resourceTexts = Object.create(null);
    if (resources && resources.length) {
      for (var ri = 0; ri < resources.length; ri++) {
        var res = resources[ri];
        if (res && res.name !== undefined && res.name !== null) {
          resourceTexts[String(res.name)] = typeof res.code === 'string' ? res.code : '';
        }
      }
    }

    function getResourceText(name) {
      if (name === undefined || name === null) {
        return null;
      }
      var key = String(name);
      return key in resourceTexts ? resourceTexts[key] : null;
    }

    function getValue(key, dflt) {
      var raw = host.gmGetValue(sid, String(key));
      if (raw === null || raw === undefined) {
        return dflt;
      }
      try {
        return JSON.parse(raw);
      } catch (e) {
        return dflt;
      }
    }

    function getValues(keys) {
      if (keys === undefined || keys === null) {
        return JSON.parse(host.gmGetValues(sid, null) || '{}');
      }
      if (Array.isArray(keys)) {
        var arr = [];
        for (var i = 0; i < keys.length; i++) {
          arr.push(String(keys[i]));
        }
        return JSON.parse(host.gmGetValues(sid, JSON.stringify(arr)) || '{}');
      }
      if (typeof keys === 'object') {
        var base = {};
        var names = [];
        for (var k in keys) {
          if (hasOwn.call(keys, k)) {
            base[k] = keys[k];
            names.push(k);
          }
        }
        var got = JSON.parse(host.gmGetValues(sid, JSON.stringify(names)) || '{}');
        for (var g in got) {
          if (hasOwn.call(got, g)) {
            base[g] = got[g];
          }
        }
        return base;
      }
      return {};
    }

    function listenerForKey(key) {
      var found = false;
      valueListeners.forEach(function (l) {
        if (l.sid === sid && l.key === key) {
          found = true;
        }
      });
      return found;
    }

    function setValue(key, value) {
      var k = String(key);
      var json = JSON.stringify(value);
      if (json === undefined) {
        json = 'null';
      }
      var watched = listenerForKey(k);
      var oldRaw = null;
      if (watched) {
        oldRaw = host.gmGetValue(sid, k);
      }
      host.gmSetValue(sid, k, json);
      if (watched && oldRaw !== json) {
        notifyChange(sid, k, oldRaw, json);
      }
    }

    function setValues(values) {
      if (!values || typeof values !== 'object') {
        return;
      }
      var keys = [];
      var pairs = [];
      for (var k in values) {
        if (!hasOwn.call(values, k)) {
          continue;
        }
        var s;
        try {
          s = JSON.stringify(values[k]);
        } catch (e) {
          s = undefined;
        }
        if (s === undefined) {
          s = 'null';
        }
        keys.push(k);
        pairs.push([k, s]);
      }
      if (!keys.length) {
        return;
      }
      var watched = {};
      var watchKeys = [];
      if (valueListeners.size) {
        valueListeners.forEach(function (l) {
          if (l.sid === sid) {
            watched[l.key] = true;
          }
        });
        for (var i = 0; i < keys.length; i++) {
          if (watched[keys[i]]) {
            watchKeys.push(keys[i]);
          }
        }
      }
      var old = null;
      if (watchKeys.length) {
        old = JSON.parse(host.gmGetValues(sid, JSON.stringify(watchKeys)) || '{}');
      }
      host.gmSetValues(sid, JSON.stringify(pairs));
      if (old) {
        for (var j = 0; j < keys.length; j++) {
          if (!watched[keys[j]]) {
            continue;
          }
          var kk = keys[j];
          var ov = hasOwn.call(old, kk) ? JSON.stringify(old[kk]) : null;
          var nv = pairs[j][1];
          if (ov !== nv) {
            notifyChange(sid, kk, ov, nv);
          }
        }
      }
    }

    function deleteValue(key) {
      var k = String(key);
      var watched = listenerForKey(k);
      var oldRaw = null;
      if (watched) {
        oldRaw = host.gmGetValue(sid, k);
      }
      host.gmDeleteValue(sid, k);
      if (watched && oldRaw !== null && oldRaw !== undefined) {
        notifyChange(sid, k, oldRaw, null);
      }
    }

    function deleteValues(keys) {
      var arr;
      if (Array.isArray(keys)) {
        arr = keys.map(String);
      } else if (keys && typeof keys === 'object') {
        arr = Object.keys(keys);
      } else if (keys === undefined || keys === null) {
        return;
      } else {
        arr = [String(keys)];
      }
      if (!arr.length) {
        return;
      }
      var watched = {};
      var watchKeys = [];
      if (valueListeners.size) {
        valueListeners.forEach(function (l) {
          if (l.sid === sid) {
            watched[l.key] = true;
          }
        });
        for (var i = 0; i < arr.length; i++) {
          if (watched[arr[i]]) {
            watchKeys.push(arr[i]);
          }
        }
      }
      var old = null;
      if (watchKeys.length) {
        old = JSON.parse(host.gmGetValues(sid, JSON.stringify(watchKeys)) || '{}');
      }
      host.gmDeleteValues(sid, JSON.stringify(arr));
      if (old) {
        for (var j = 0; j < watchKeys.length; j++) {
          var k = watchKeys[j];
          if (hasOwn.call(old, k)) {
            notifyChange(sid, k, JSON.stringify(old[k]), null);
          }
        }
      }
    }

    function listValues() {
      return JSON.parse(host.gmListValues(sid) || '[]');
    }

    function addValueChangeListener(name, cb) {
      var id = ++listenerSeq;
      valueListeners.set(id, { sid: sid, key: String(name), cb: cb });
      return id;
    }

    function removeValueChangeListener(id) {
      valueListeners.delete(id);
    }

    // ---- styles ----

    function addStyle(css) {
      var style = document.createElement('style');
      style.textContent = String(css == null ? '' : css);
      function attach() {
        var root = document.head || document.documentElement;
        if (root) {
          try {
            root.appendChild(style);
          } catch (e) {
          }
          return true;
        }
        return false;
      }
      if (!attach()) {
        try {
          var mo = new MutationObserver(function () {
            if (attach()) {
              mo.disconnect();
            }
          });
          mo.observe(document, { childList: true, subtree: true });
        } catch (e) {
          try {
            document.addEventListener('DOMContentLoaded', attach);
          } catch (e2) {
          }
        }
      }
      return style;
    }

    // ---- menu commands ----

    function registerMenuCommand(label, callback, accessKey) {
      var commandId = sid + ':' + (++menuSeq);
      menuCallbacks.set(commandId, function () {
        var r;
        try {
          r = callback();
        } catch (e) {
          reportScriptError(sid, e);
          return;
        }
        if (r && typeof r.then === 'function') {
          try {
            r.then(undefined, function (e) {
              reportScriptError(sid, e);
            });
          } catch (e) {
          }
        }
      });
      try {
        host.gmRegisterMenuCommand(sid, commandId, String(label == null ? '' : label));
      } catch (e) {
      }
      return commandId;
    }

    function unregisterMenuCommand(commandId) {
      var id = String(commandId);
      menuCallbacks.delete(id);
      try {
        host.gmUnregisterMenuCommand(sid, id);
      } catch (e) {
      }
    }

    // ---- notification / tabs / clipboard ----

    function notify(a, b, c, d) {
      var title = '';
      var text = '';
      var ondone = null;
      if (a && typeof a === 'object') {
        title = a.title == null ? '' : String(a.title);
        text = a.text == null ? '' : String(a.text);
        if (typeof a.ondone === 'function') {
          ondone = a.ondone;
        }
      } else {
        text = a == null ? '' : String(a);
        title = b == null ? '' : String(b);
        if (typeof c === 'function') {
          ondone = c;
        } else if (typeof d === 'function') {
          ondone = d;
        }
      }
      try {
        host.gmNotification(sid, title, text);
      } catch (e) {
      }
      if (ondone) {
        try {
          ondone();
        } catch (e) {
        }
      }
    }

    function openInTab(url, options) {
      var u = String(url == null ? '' : url);
      try {
        host.gmOpenInTab(u);
      } catch (e) {
      }
      return { closed: false, close: function () { }, onclose: null };
    }

    function setClipboard(text) {
      try {
        host.gmSetClipboard(String(text == null ? '' : text));
      } catch (e) {
      }
    }

    // ---- GM.xmlHttpRequest ----

    function xmlHttpRequest(details) {
      details = (details && typeof details === 'object') ? details : {};
      var requestId = 'h' + (++httpSeq) + ':' + sid;
      var resolveP;
      var rejectP;
      var promise = new Promise(function (resolve, reject) {
        resolveP = resolve;
        rejectP = reject;
      });
      var state = {
        sid: sid,
        requestId: requestId,
        responseType: String(details.responseType || 'text').toLowerCase(),
        url: String(details.url || ''),
        settled: false,
        aborted: false,
        callbacks: {
          onload: pickFn(details, 'onload', 'onLoad'),
          onerror: pickFn(details, 'onerror', 'onError'),
          ontimeout: pickFn(details, 'ontimeout', 'onTimeout'),
          onabort: pickFn(details, 'onabort', 'onAbort'),
          onreadystatechange: pickFn(details, 'onreadystatechange', 'onReadyStateChange')
        },
        resolve: resolveP,
        reject: rejectP
      };

      function failNow(e) {
        if (state.settled) {
          return;
        }
        state.settled = true;
        httpPending.delete(requestId);
        var msg = e && e.message ? e.message : String(e);
        var bad = {
          readyState: 4,
          status: 0,
          statusText: '',
          finalUrl: state.url,
          responseHeaders: '',
          error: msg
        };
        if (state.callbacks.onerror) {
          try {
            state.callbacks.onerror(bad);
          } catch (x) {
          }
        }
        try {
          state.reject(e instanceof Error ? e : new Error(msg));
        } catch (x) {
        }
      }

      promise.abort = function () {
        if (state.settled) {
          return;
        }
        state.settled = true;
        state.aborted = true;
        httpPending.delete(requestId);
        try {
          host.gmHttpAbort(requestId);
        } catch (e) {
        }
        var bad = {
          readyState: 4,
          status: 0,
          statusText: '',
          finalUrl: state.url,
          responseHeaders: '',
          error: 'aborted'
        };
        if (state.callbacks.onabort) {
          try {
            state.callbacks.onabort(bad);
          } catch (e) {
          }
        }
        var err = new Error('aborted');
        err.name = 'AbortError';
        try {
          state.reject(err);
        } catch (e) {
        }
      };

      Promise.resolve().then(function () {
        return prepareBody(details.data).then(function (bodyDesc) {
          if (state.settled) {
            return;
          }
          var payload = {
            method: String(details.method || 'GET').toUpperCase(),
            url: absoluteUrl(details.url),
            headers: headersToObject(details.headers),
            body: bodyDesc,
            responseType: state.responseType,
            timeout: Number(details.timeout) > 0 ? Math.floor(Number(details.timeout)) : 0,
            anonymous: details.anonymous === true
          };
          httpPending.set(requestId, state);
          try {
            host.gmHttpRequest(requestId, JSON.stringify(payload));
          } catch (e) {
            failNow(e);
          }
        });
      }).catch(function (e) {
        failNow(e);
      });

      // Callback-style callers often ignore the returned promise: mark rejections handled.
      if (state.callbacks.onload || state.callbacks.onerror || state.callbacks.ontimeout
          || state.callbacks.onabort) {
        promise.catch(function () {
        });
      }
      return promise;
    }

    // ---- GM namespace (async/promise API) ----

    var gmInfo = {
      script: {
        name: script.name || '',
        namespace: script.namespace || '',
        version: script.version || '',
        description: script.description || '',
        author: script.author || '',
        runAt: script.runAt || 'document-idle',
        grant: (script.grants || []).slice(),
        match: (script.matches || []).slice(),
        icon: script.icon || '',
        license: script.license || '',
        homepage: script.homepageURL || '',
        supportURL: script.supportURL || '',
        updateURL: script.updateURL || '',
        downloadURL: script.downloadURL || ''
      },
      scriptHandler: 'MWI Shell',
      version: '1.0.0',
      scriptMetaStr: script.metaStr || ''
    };

    function resolved(value) {
      return Promise.resolve(value);
    }

    var GM = {
      info: gmInfo,
      getValue: function (k, d) {
        return resolved(getValue(k, d));
      },
      setValue: function (k, v) {
        setValue(k, v);
        return resolved();
      },
      deleteValue: function (k) {
        deleteValue(k);
        return resolved();
      },
      listValues: function () {
        return resolved(listValues());
      },
      getValues: function (keys) {
        return resolved(getValues(keys));
      },
      getResourceText: function (name) {
        return resolved(getResourceText(name));
      },
      setValues: function (values) {
        setValues(values);
        return resolved();
      },
      deleteValues: function (keys) {
        deleteValues(keys);
        return resolved();
      },
      addValueChangeListener: function (name, cb) {
        return resolved(addValueChangeListener(name, cb));
      },
      removeValueChangeListener: function (id) {
        removeValueChangeListener(id);
        return resolved();
      },
      addStyle: function (css) {
        return resolved(addStyle(css));
      },
      xmlHttpRequest: xmlHttpRequest,
      notification: function (a, b, c, d) {
        notify(a, b, c, d);
        return resolved();
      },
      registerMenuCommand: function (label, cb, accessKey) {
        return resolved(registerMenuCommand(label, cb, accessKey));
      },
      unregisterMenuCommand: function (id) {
        unregisterMenuCommand(id);
        return resolved();
      },
      openInTab: function (url, options) {
        return resolved(openInTab(url, options));
      },
      setClipboard: function (text) {
        setClipboard(text);
        return resolved();
      }
    };

    return {
      GM: GM,
      GM_info: gmInfo,
      GM_getValue: getValue,
      GM_setValue: setValue,
      GM_deleteValue: deleteValue,
      GM_listValues: listValues,
      GM_getValues: getValues,
      GM_getResourceText: getResourceText,
      GM_setValues: setValues,
      GM_deleteValues: deleteValues,
      GM_addValueChangeListener: addValueChangeListener,
      GM_removeValueChangeListener: removeValueChangeListener,
      GM_addStyle: addStyle,
      GM_xmlhttpRequest: xmlHttpRequest,
      GM_notification: notify,
      GM_registerMenuCommand: registerMenuCommand,
      GM_unregisterMenuCommand: unregisterMenuCommand,
      GM_openInTab: openInTab,
      GM_setClipboard: setClipboard
    };
  }

  // ---------------------------------------------------------------- globalThis proxy

  function makeGlobalProxy(gmApi) {
    var target = window;
    var overlay = Object.create(null);
    var boundCache = Object.create(null);
    var selfRef;
    var gmNames = Object.keys(gmApi);
    var gmSet = Object.create(null);
    for (var gi = 0; gi < gmNames.length; gi++) {
      gmSet[gmNames[gi]] = true;
    }

    function isConstructor(fn) {
      try {
        return !!(fn.prototype && fn.prototype.constructor === fn);
      } catch (e) {
        return false;
      }
    }

    var handler = {
      get: function (t, prop) {
        if (prop === 'globalThis' || prop === 'window' || prop === 'self' || prop === 'frames') {
          return selfRef;
        }
        if (prop === 'top') {
          return t.top === t ? selfRef : t.top;
        }
        if (prop === 'parent') {
          return t.parent === t ? selfRef : t.parent;
        }
        if (prop === 'unsafeWindow') {
          return t;
        }
        if (typeof prop === 'string') {
          if (prop in overlay) {
            return overlay[prop];
          }
          if (gmSet[prop]) {
            return gmApi[prop];
          }
          var value = Reflect.get(t, prop, t);
          if (typeof value === 'function' && !isConstructor(value)) {
            var cache = boundCache[prop];
            if (!cache || cache.raw !== value) {
              cache = boundCache[prop] = { raw: value, bound: value.bind(t) };
            }
            return cache.bound;
          }
          return value;
        }
        return Reflect.get(t, prop, t);
      },
      set: function (t, prop, value) {
        if (typeof prop === 'string' && (gmSet[prop] || prop in overlay)) {
          overlay[prop] = value;
          return true;
        }
        return Reflect.set(t, prop, value, t);
      },
      has: function (t, prop) {
        return (typeof prop === 'string' && (gmSet[prop] || prop in overlay)) || (prop in t);
      },
      deleteProperty: function (t, prop) {
        if (typeof prop === 'string' && prop in overlay) {
          delete overlay[prop];
          return true;
        }
        return Reflect.deleteProperty(t, prop);
      },
      defineProperty: function (t, prop, desc) {
        if (typeof prop === 'string' && (gmSet[prop] || prop in overlay)) {
          if ('value' in desc) {
            overlay[prop] = desc.value;
          }
          return true;
        }
        return Reflect.defineProperty(t, prop, desc);
      },
      getOwnPropertyDescriptor: function (t, prop) {
        if (typeof prop === 'string' && (gmSet[prop] || prop in overlay)) {
          return {
            value: prop in overlay ? overlay[prop] : gmApi[prop],
            writable: true,
            enumerable: false,
            configurable: true
          };
        }
        return Reflect.getOwnPropertyDescriptor(t, prop);
      },
      ownKeys: function (t) {
        var keys = Reflect.ownKeys(t);
        var i;
        for (i = 0; i < gmNames.length; i++) {
          if (keys.indexOf(gmNames[i]) < 0) {
            keys.push(gmNames[i]);
          }
        }
        for (var k in overlay) {
          if (keys.indexOf(k) < 0) {
            keys.push(k);
          }
        }
        return keys;
      }
    };

    selfRef = new Proxy(target, handler);
    return selfRef;
  }

  // ---------------------------------------------------------------- execution

  function hasUseStrictPrologue(code) {
    var i = 0;
    var n = code.length;
    while (i < n) {
      var c = code.charAt(i);
      if (c === ' ' || c === '\t' || c === '\n' || c === '\r' || c === '\f' || c === '\v') {
        i++;
        continue;
      }
      if (code.substr(i, 2) === '//') {
        var nl = code.indexOf('\n', i);
        if (nl < 0) {
          return false;
        }
        i = nl + 1;
        continue;
      }
      if (code.substr(i, 2) === '/*') {
        var end = code.indexOf('*/', i + 2);
        if (end < 0) {
          return false;
        }
        i = end + 2;
        continue;
      }
      break;
    }
    var head = code.slice(i, i + 24);
    return /^(['"])use strict\1/.test(head);
  }

  var GRANT_PARAMS = [
    'GM', 'GM_info', 'GM_getValue', 'GM_setValue', 'GM_deleteValue', 'GM_listValues',
    'GM_getValues', 'GM_setValues', 'GM_deleteValues', 'GM_addValueChangeListener',
    'GM_removeValueChangeListener', 'GM_addStyle', 'GM_xmlhttpRequest', 'GM_notification',
    'GM_registerMenuCommand', 'GM_unregisterMenuCommand', 'GM_openInTab', 'GM_setClipboard',
    'GM_getResourceText', 'unsafeWindow'
  ];
  var PARAM_NAMES = GRANT_PARAMS.concat(['globalThis', 'window', 'self']);

  function runScript(info) {
    var sid = String(info.id);
    logEvent(sid, 'prepare', 'runAt=' + (info.runAt || ''));
    var bundle;
    try {
      bundle = JSON.parse(host.getScriptBundle(sid) || '{}');
    } catch (e) {
      reportScriptError(sid, e);
      return;
    }
    if (!bundle || typeof bundle.code !== 'string' || !bundle.code) {
      logEvent(sid, 'missing-bundle', '');
      return;
    }
    var gm = createGm(sid, info, bundle.resources || []);
    var proxy = makeGlobalProxy(gm);
    var body = '';
    var reqs = bundle.requires || [];
    // A top-level "use strict" directive in the script would stop being a directive
    // once @require code is prepended. Hoist it so the script keeps its own strictness.
    if (hasUseStrictPrologue(bundle.code)) {
      body += '"use strict";\n';
    }
    for (var i = 0; i < reqs.length; i++) {
      body += '/* @require #' + i + ' */\n';
      body += String(reqs[i].code || '');
      body += '\n;\n';
    }
    body += bundle.code;
    body += '\n;\n//# sourceURL=mwi-userscript://'
        + encodeURIComponent(sid) + '.user.js\n';

    var args = [];
    for (var j = 0; j < GRANT_PARAMS.length; j++) {
      var name = GRANT_PARAMS[j];
      args.push(name === 'unsafeWindow' ? window : gm[name]);
    }
    args.push(proxy, proxy, proxy);

    var factory;
    try {
      factory = Function.apply(null, PARAM_NAMES.concat([body]));
    } catch (e) {
      reportScriptError(sid, e);
      return;
    }
    logEvent(sid, 'start', 'v' + (info.version || '?'));
    try {
      var ret = factory.apply(proxy, args);
      if (ret && typeof ret.then === 'function') {
        try {
          ret.then(undefined, function (e) {
            reportScriptError(sid, e);
          });
        } catch (e) {
        }
      }
      logEvent(sid, 'ok', 'v' + (info.version || '?'));
    } catch (e) {
      reportScriptError(sid, e);
    }
  }

  function onDomReady(cb) {
    if (document.readyState !== 'loading') {
      cb();
      return;
    }
    var called = false;
    function once() {
      if (called) {
        return;
      }
      called = true;
      try {
        document.removeEventListener('DOMContentLoaded', once);
      } catch (e) {
      }
      cb();
    }
    document.addEventListener('DOMContentLoaded', once);
  }

  function whenBody(cb) {
    if (document.body) {
      cb();
      return;
    }
    var done = false;
    var mo = null;
    function check() {
      if (done) {
        return;
      }
      if (document.body) {
        done = true;
        try {
          if (mo) {
            mo.disconnect();
          }
        } catch (e) {
        }
        cb();
      }
    }
    try {
      if (typeof MutationObserver !== 'undefined') {
        mo = new MutationObserver(check);
        mo.observe(document, { childList: true, subtree: true });
      }
    } catch (e) {
      mo = null;
    }
    try {
      document.addEventListener('DOMContentLoaded', check);
    } catch (e) {
    }
    if (document.readyState !== 'loading') {
      setTimeout(check, 0);
    }
  }

  function normalizeRunAt(v) {
    var s = String(v || '').toLowerCase();
    if (s === 'document-start' || s === 'document-body' || s === 'document-end') {
      return s;
    }
    return 'document-idle';
  }

  function schedule(info) {
    var runAt = normalizeRunAt(info.runAt);
    if (runAt === 'document-start') {
      runScript(info);
      return;
    }
    if (runAt === 'document-body') {
      whenBody(function () {
        runScript(info);
      });
      return;
    }
    if (runAt === 'document-end') {
      onDomReady(function () {
        runScript(info);
      });
      return;
    }
    onDomReady(function () {
      setTimeout(function () {
        runScript(info);
      }, 0);
    });
  }

  // ---------------------------------------------------------------- boot

  try {
    host.pageBoot();
  } catch (e) {
    logEvent('-', 'pageBoot-error', e && e.message);
  }

  // One-shot page marker for DOMContentLoaded, independent of run-at scheduling.
  (function () {
    var logged = false;
    function emit() {
      if (logged) {
        return;
      }
      logged = true;
      logEvent('-', 'dom-ready', '');
    }
    try {
      if (document.readyState !== 'loading') {
        emit();
        return;
      }
      var onReady = function () {
        try {
          document.removeEventListener('DOMContentLoaded', onReady);
        } catch (e) {
        }
        emit();
      };
      document.addEventListener('DOMContentLoaded', onReady);
    } catch (e) {
    }
  })();

  // Host-side hook used by evaluateJavascript (menu invocation / http response).
  var shellApi = {
    runMenuCommand: function (id) {
      var cb = menuCallbacks.get(String(id));
      if (!cb) {
        return false;
      }
      try {
        cb();
      } catch (e) {
        try {
          console.error(TAG, 'menuCommand error', e);
        } catch (x) {
        }
      }
      return true;
    },
    httpResult: httpResult,
    version: 1
  };
  try {
    Object.defineProperty(window, '__mwiShell', {
      value: shellApi,
      enumerable: false,
      configurable: false,
      writable: false
    });
  } catch (e) {
    window.__mwiShell = shellApi;
  }

  var index;
  try {
    index = JSON.parse(host.getScriptIndex() || '[]');
  } catch (e) {
    logEvent('-', 'index-error', e && e.stack ? e.stack : e);
    return;
  }
  if (!index || !index.length) {
    logEvent('-', 'index-empty', '');
    return;
  }
  logEvent('-', 'boot', 'scripts=' + index.length
      + ' url=' + (typeof location !== 'undefined' && location ? location.href : ''));

  for (var si = 0; si < index.length; si++) {
    schedule(index[si]);
  }
})();
