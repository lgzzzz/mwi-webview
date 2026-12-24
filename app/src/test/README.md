# Engine tests

Two independent suites cover the userscript engine. No device, game account or network is
required for the default runs.

## 1. Node: bootstrap / GM shim semantics

```sh
cd mwi-shell
node --test app/src/test/js/bootstrap.test.mjs
```

`app/src/test/js/bootstrap.test.mjs` loads
`app/src/main/assets/mwi-bootstrap.js` into a `node:vm` context with a minimal fake DOM
and a fake `__mwiShellHost` that mirrors `GmBridge`'s `@JavascriptInterface` method
contract. It covers:

- document-start runs synchronously; `@run-at` groups and enabled order are kept;
- per-script isolation: GM values, `GM_info.script.version`, `globalThis.GM_*`,
  `unsafeWindow`, and direct `eval("GM_getValue")` lexical grants;
- the per-script `globalThis` proxy: window methods are bound to the real window,
  `window.GM_*` never lands on the real window;
- GM value API: get/set/delete/list, `getValues` array + defaults object, batch
  setValues/deleteValues, value-change listeners;
- `GM_addStyle` safe before `document.head` exists;
- `GM_registerMenuCommand`/unregister + `window.__mwiShell.runMenuCommand`;
- `GM_xmlhttpRequest` / `GM.xmlHttpRequest`: callbacks (incl. camelCase aliases),
  `.then`, `.abort()`, json/arraybuffer/blob/text response types, FormData text fields;
- one script's exception (including a syntax error) does not stop the others and is
  reported;
- `@require` codes share the wrapper scope and are separated with newline + `;`;
- top-frame-only guard and one-boot-per-document guard;
- notification / openInTab / setClipboard bridge calls.

Two extra tests run only when the current online sources exist at
`/private/tmp/mwi-source` (override with `MWI_SOURCE_DIR`): every `@grant` named by the
six scripts is available, and every script body compiles inside the wrapper's parameter
scope. They skip otherwise. No script body is copied into this repository or the APK.

## 2. JUnit (pure JVM, through Gradle)

```sh
source tools/android-env.sh
./gradlew --console=plain --no-daemon --no-build-cache :app:testDebugUnitTest
# or: tools/build.sh test
```

`app/src/test/java/com/lgz/mwishell/engine/`:

- `VersionComparatorTest` – numeric segments, trailing zeroes, leading `v`, pre-release
  suffixes, build metadata;
- `MetaParserTest` – header fields, `@match`/`@grant`/`@require` (with and without
  `#sha256-...`), default run-at, BOM/CRLF, localized `@name` fallback, invalid headers;
- `RequireHashTest` – SHA-256 Base64 known vector, verification, padding tolerance;
- `ScriptCatalogTest` – six sources, order, URLs, Ranged compatibility notice;
- `RealSourceSmokeTest` – optional: parses the six online headers from
  `/private/tmp/mwi-source` (override with `-Dmwi.source.dir=...`) when present; skipped
  otherwise.

Gradle writes XML results under `app/build/test-results/testDebugUnitTest/`.
