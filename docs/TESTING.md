# Tests

The default test runs cover the userscript engine, the startup trace and the app updater.
No device, game account or external network is required.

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

`app/src/test/java/com/lgz/mwishell/`:

- `StartupTraceTest` – step definition/order, start/finish/skip, background-step handling,
  current-step selection, completion freezing, immutable snapshots and concurrent updates.
  The `resetStep` cases cover a terminal step returning to `PENDING` and restarting with
  fresh timing/detail, while completed traces, null/unknown ids and other steps/total
  remain untouched.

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

`app/src/test/java/com/lgz/mwishell/update/` (added in 1.4.0, pure JVM):

- `UpdateManifestTest` – valid manifest parsing, UTF-8 byte input, `null` changelog, boundary
  values, and rejection of missing / unknown / duplicate fields, wrong types, floats,
  invalid versionCode / versionName / apkUrl / sha256 / sizeBytes / changelog, non-object
  roots, trailing content, oversized bodies and invalid UTF-8; `toJson()` round trip.
- `UpdateUrlsTest` – same-origin scheme / host / port rules, case folding, default ports,
  userinfo and non-http rejection, relative / absolute redirect resolution and redirect
  status codes.
- `UpdatePolicyTest` – only a strictly higher remote versionCode is an update; equal and
  lower versions are never offered (no downgrade).
- `UpdateDigestTest` – known SHA-256 vectors, chunked streaming, hex validation /
  normalization and case-insensitive constant-time comparison.
- `UpdateApkStoreTest` – `.apk` / `.apk.part` names under `updates/`, directory creation,
  version-scoped cleanup and preservation of foreign files.
- `ApkVerificationTest` – package name, versionCode equal to manifest and greater than the
  installed app, downgrade rejection and signer-set equality rules.
- `UpdateManifestClientTest` – loopback HTTP: valid fetch, same-origin redirect, cross-origin
  redirect rejection, redirect limit, HTTP errors, oversized body, schema rejection,
  cancellation, timeout and connection-refused messages.
- `UpdateDownloaderTest` – loopback HTTP: `.part` → verified `.apk` promotion, same-origin
  redirect, cross-origin redirect rejection, redirect limit, Content-Length mismatch,
  chunked stream overrun, SHA-256 mismatch, HTTP error, cancellation and cleanup of stale
  `.part` / `.apk` files.

`TestHttpServer` is a small `java.net.ServerSocket` HTTP/1.1 server used only by the last two
suites (the Android unit-test classpath has no `com.sun.net.httpserver`). It listens on
`127.0.0.1:0`, so no external network is touched.

The JVM tests do **not** exercise `MainActivity` dialogs, `PackageManager` reads of a real
APK, `FileProvider`, the unknown-sources settings intent, the system installer, the
DOM-ready/interactive startup state machine or its 15 s timeout, `PagePerf`, or
`GmBridge`'s bundle cache/prefetch. The 1.4.0 / 1.4.1 update paths were covered by
Android 15 / API 35 emulator QA on 2026-12-28: the 1.4.0 baseline
([ADDENDUM-1.4.0](qa/ADDENDUM-1.4.0.md)) and the 1.4.0 → 1.4.1 in-app update end-to-end
([ADDENDUM-1.4.1](qa/ADDENDUM-1.4.1.md)). QA exercised the success path (remote manifest,
download with SHA-256 / size verification, unknown-sources settings round trip, system
installer and in-place upgrade), the check-timeout failure / retry / close path and the
“already up to date” check. It did **not** exercise cancel-download, offline mid-download,
hash / signature verification failure, denied install permission, re-download retry or
process-reclamation recovery end-to-end, and did not test real devices, API 26–28 devices
or other vendor ROMs.

Gradle writes XML results under `app/build/test-results/testDebugUnitTest/`.
The current totals are JUnit 128 tests (including 9 startup-boundary / parallel-check
additions; 1 optional online-source test skipped) and Node 19 tests (2 optional skipped).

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
- `MetaUpdateCheckerTest` – thread-safe fake metadata fetcher + fake store:
  - remote newer → `RefreshResult.availableUpdates` entry
    (`id/name/currentVersion/latestVersion`); `updated`/`installed` stay empty;
  - same or older remote → no update;
  - only `@updateURL`s are requested – download URLs are never fetched (a fetcher that
    would fail on them receives no call);
  - fetch errors go into `errors`, old script code/version stay intact, a later success
    clears the row error; `lastCheckedAt` is recorded;
  - `checkUpdates=false` makes no request; missing installed rows are reported;
  - a remote `@updateURL` is followed for the next check;
  - the five-argument overload runs all six fetches concurrently on the supplied
    executor (they meet at a `CyclicBarrier`; max concurrency is 6), and never fetches a
    download URL;
  - a whole-round deadline turns one blocked script into `检查超时` without losing the
    other scripts' updates; all six rows are recorded once, in `ScriptCatalog.SOURCES`
    order, on the calling thread, and the late worker cannot write after the deadline;
  - completions arriving out of order still produce catalog-ordered errors,
    `availableUpdates` and `recordCheck` calls; all store writes stay on the calling
    thread; executor rejection is reported once per script; `checkUpdates=false` and
    missing-row paths make no extra request or write.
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
