# Engine tests

Two independent suites cover the userscript engine. No device, game account or network is
required for the default runs.

## 1. Node: bootstrap / GM shim semantics

```sh
cd mwi-webview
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
scope. They skip otherwise. (Since 1.2.0 the shipped script bodies live in
`app/src/main/assets/scripts/`; `/private/tmp/mwi-source` is only an optional reference
for these two checks.)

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

### 1.2.0: bundled scripts + notify-only version check

- `BuiltinSeederTest` – uses an in-memory store and the real bundled assets
  (`app/src/main/assets/scripts/`, resolved relative to the test working directory `app/`):
  - offline seed installs all 6 scripts and 6 `@require` rows (edible 1, ranged 2,
    mwitools 3; lz-string is shared by two URLs);
  - upgrade with an old online code / `enabled=false`: the bundled code replaces the old
    code (same bundled `@version` too, via fingerprint), `enabled=false`, order and
    `lastCheckedAt` are preserved;
  - the bundle SHA-256 fingerprint (script + requires) forces a re-seed when code changes
    and is a no-op when unchanged;
  - a corrupted `@require` body fails its script's SHA-256 check and leaves the old row
    untouched; the other five still seed;
  - `require-map.txt` maps all 6 URLs to existing assets; grants/matches become JSON
    string arrays;
  - the seeder's Store interface has no GM-value methods (GM values cannot be touched).
- `MetaUpdateCheckerTest` – fake metadata fetcher + fake store:
  - remote newer → `RefreshResult.availableUpdates` entry
    (`id/name/currentVersion/latestVersion`); `updated`/`installed` stay empty;
  - same or older remote → no update;
  - only `@updateURL`s are requested – download URLs are never fetched (a fetcher that
    would fail on them receives no call);
  - fetch errors go into `errors`, old script code/version stay intact, a later success
    clears the row error; `lastCheckedAt` is recorded;
  - `checkUpdates=false` makes no request; missing installed rows are reported;
  - a remote `@updateURL` is followed for the next check.
- `ScriptStoreMigrationGuardTest` – source-level guard that DB v2 only adds
  `bundle_hash` via `ALTER TABLE` (no `DROP TABLE`), and that `saveInstalled` never
  touches `script_values`.

To verify the real on-device upgrade path (1.1.6 → 1.2.0): install 1.1.6, toggle a script
off and let GM values accumulate, install 1.2.0 over it, then confirm the same enabled
flags remain, `getRecords()` shows the bundled versions, and GM state is still there.

### 1.2.1: CursorWindow fix regression guards

- `CursorWindowChunkingGuardTest` – the bundled (mwi-ui modified) MWITools is 2,104,117 B,
  larger than Android's ~2MB CursorWindow, so a whole-row `SELECT code` crashes with
  `SQLiteBlobTooBigException`. Asserts `ScriptStore.loadCode()`/`loadRequires()` use
  `length(...)` + `substr(code, ?, ?)` chunks (256K characters, 1-based offset, position
  ASC) and never select the whole code column; also simulates the character-based chunk
  loop on a multi-byte string and checks the chunk byte bound. The real on-device path is
  verified by QA on the emulator.
