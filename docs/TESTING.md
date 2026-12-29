# Tests

The default test runs cover the userscript engine, the startup trace, the app updater, the
startup-log uploader and the hosted log server's Python implementation. No device, game
account or external network is required.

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
- `@resource` / `GM_getResourceText`: sync string return for a declared resource, `null` for
  missing/undeclared/empty names, `GM.getResourceText` Promise result, JSON / Chinese /
  escaping / 300k-character round-trips, direct `eval` and `globalThis` visibility,
  real-window non-pollution, same-name resources isolated per script, and a resource-less
  script getting `null` while the function still exists;
- one script's exception (including a syntax error) does not stop the others and is
  reported;
- `@require` codes share the wrapper scope and are separated with newline + `;`;
- top-frame-only guard and one-boot-per-document guard;
- notification / openInTab / setClipboard bridge calls.

Two extra tests run only when the current online sources exist at
`/private/tmp/mwi-source` (override with `MWI_SOURCE_DIR`): every `@grant` named by the
six scripts is available (including `GM_getResourceText`), and every script body compiles
inside the wrapper's parameter scope. They skip otherwise. (Since 1.2.0 the shipped
script bodies live in `app/src/main/assets/scripts/`; `/private/tmp/mwi-source` is only
an optional reference for these two checks.)

## 2. JUnit (pure JVM, through Gradle)

```sh
source tools/android-env.sh
./gradlew --console=plain --no-daemon --no-build-cache :app:testDebugUnitTest
# or: tools/build.sh test
```

`app/src/test/java/com/lgz/mwishell/`:

- `StartupTraceTest` (21 tests) – step definition/order, start/finish/skip, background-step handling,
  current-step selection, completion freezing, immutable snapshots and concurrent updates.
  The `resetStep` cases cover a terminal step returning to `PENDING` and restarting with
  fresh timing/detail, while completed traces, null/unknown ids and other steps/total
  remain untouched.

`app/src/test/java/com/lgz/mwishell/engine/`:

- `VersionComparatorTest` – numeric segments, trailing zeroes, leading `v`, pre-release
  suffixes, build metadata;
- `MetaParserTest` – header fields, `@match`/`@grant`/`@require` (with and without
  `#sha256-...`), `@resource` (with and without `#sha256-...`, space-separated hash,
  case-insensitive `#SHA256-`, missing name/URL errors, same-name dedup), default run-at,
  BOM/CRLF, localized `@name` fallback, invalid headers;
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

Startup trace and startup-log upload suites (added in 1.5.0, pure JVM):

- `StartupTraceListenerTest` (10 tests) – real changes notify in order with increasing revisions;
  duplicate/no-op mutations do not notify; skip notifies only when it changes state or
  detail; listeners run outside the trace lock (a listener may call back into the trace)
  and one throwing listener does not affect the others; snapshots are immutable and
  detached; post-complete background updates still notify with a frozen total; removed
  listeners stop receiving events. The merged `resetStep` cases verify that a real reset
  (including one during a second navigation) notifies outside the lock and can restart the
  step without changing the trace total, while a pending empty step, an unknown/null id or
  a completed trace is a silent no-op.
- `startuplog/StartupLogJsonTest` – exact self-contained envelope, epoch and monotonic
  fields, completed trace with frozen total and background flag, JSON escaping and
  unpaired-surrogate replacement, code-point length limits, step field bounds, fallback
  truncation under the server's 64 KiB limit, null/blank metadata fallbacks, control
  character and step-id sanitization, and a null step list.
- `startuplog/StartupLogUploaderTest` – config/URL/token validation and constructor guards;
  live `session` → running snapshots → `complete` → late background update; a blocked
  request keeps only the newest pending snapshot and does not block trace updates;
  transient failures retry with the configured backoff and the same payload; permanent
  4xx and redirects are not retried; five attempts then give up; a newer snapshot arriving
  during backoff replaces the pending payload; `close()` stops the worker and detaches
  listeners. The token appears only in the `Authorization` header, never in the body or
  warning text.
- `StartupLogTestServer` – the suite's loopback HTTP/1.1 helper (same `java.net.ServerSocket`
  approach as `TestHttpServer`; no external network or real host).

The JVM tests do **not** exercise `MainActivity` dialogs, `PackageManager` reads of a real
APK, `FileProvider`, the unknown-sources settings intent, the system installer, the
DOM-ready/interactive startup state machine or its 15 s timeout, `PagePerf`, or
`GmBridge`'s bundle cache/prefetch or the `resources` field of the script bundle JSON.
The 1.4.0 / 1.4.1 update paths were covered by
Android 15 / API 35 emulator QA on 2026-12-28: the 1.4.0 baseline
([1.4.0 release doc](releases/1.4.0.md)) and the 1.4.0 → 1.4.1 in-app update end-to-end
([1.4.1 release doc](releases/1.4.1.md)). QA exercised the success path (remote manifest,
download with SHA-256 / size verification, unknown-sources settings round trip, system
installer and in-place upgrade), the check-timeout failure / retry / close path and the
“already up to date” check. It did **not** exercise cancel-download, offline mid-download,
hash / signature verification failure, denied install permission, re-download retry or
process-reclamation recovery end-to-end, and did not test real devices, API 26–28 devices
or other vendor ROMs.

The 1.5.0 upload path is not covered by JVM tests at the Android runtime boundary either:
`App`/`MainActivity` wiring, network reachability, the remote viewer and the systemd unit
were verified by Android 15 / API 35 emulator QA on 2026-12-29
([1.5.0 release doc](releases/1.5.0.md)). That run covered live upload during a cold
start, server downtime without blocking startup, a browser viewer session, `kill -9`
auto-restart and the unchanged update channel. It did **not** cover a real reboot (boot
persistence rests on `enabled` + `Linger=yes`), a release APK (no signing material in the
worktree), real devices or mobile browsers, or a dynamic `reload` / `renderer_rebuild`
reason (those paths have unit coverage). Plain HTTP remains a known architectural limit.

Gradle writes XML results under `app/build/test-results/testDebugUnitTest/`.
The current totals after merging main and adding `@resource` support are JUnit 165 tests
(1.4.1's 119 + 9 startup-boundary / parallel-check additions + 26 startup-log upload tests +
3 merged `resetStep` listener tests + 8 `@resource` additions: `BuiltinSeederTest` 8→11,
`MetaParserTest` 8→11, `ScriptStoreMigrationGuardTest` 2→3, `CursorWindowChunkingGuardTest`
4→5; `StartupTraceTest` 21, `StartupTraceListenerTest` 10, `MetaUpdateCheckerTest` 16,
`StartupLogJsonTest` 9, `StartupLogUploaderTest` 10), Node 21 tests (2 optional online-source
tests) and 39 Python server tests (run by `tools/build.sh test` when `python3` is available).
With `/private/tmp/mwi-source` present all 165 JUnit / 21 Node tests pass (0 skipped); when
it is absent, 1 JUnit + 2 Node optional online-source tests are skipped.

### 1.2.0: bundled scripts + notify-only version check

- `BuiltinSeederTest` – uses an in-memory store and the real bundled assets
  (`app/src/main/assets/scripts/`, resolved relative to the test working directory `app/`):
  - offline seed installs all 6 scripts, 6 `@require` rows (edible 1, ranged 2, mwitools 3;
    lz-string is shared by two URLs) and 1 `@resource` row (mwitools `mwiCombat`, 387,249 B
    `resources/mwiCombat.json`, Base64 SHA-256 `14kjHtP8...`);
  - upgrade with an old online code / `enabled=false`: the bundled code replaces the old
    code (same bundled `@version` too, via fingerprint), `enabled=false`, order and
    `lastCheckedAt` are preserved;
  - the bundle SHA-256 fingerprint (script + requires + resources; scripts without
    `@resource` keep the v1 fingerprint) forces a re-seed when code changes and is a no-op
    when unchanged; changing a resource name/url/code changes it;
  - a corrupted `@require` body fails its script's SHA-256 check and leaves the old row
    untouched; the other five still seed;
  - a corrupted or unmapped `@resource` fails only that script's SHA-256 / mapping check
    and leaves its old row and resources untouched; the other five still seed;
  - `require-map.txt` maps all 6 URLs to existing assets and `resource-map.txt` maps the
    `mwiCombat` URL to `scripts/resources/mwiCombat.json`; grants/matches become JSON
    string arrays;
  - the seeder's Store interface (`saveInstalled(row, requires, resources)`) has no
    GM-value methods (GM values cannot be touched).
- `MetaUpdateCheckerTest` (16 tests) – thread-safe fake metadata fetcher + fake store:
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
- `ScriptStoreMigrationGuardTest` – source-level guard for DB v3: v2 only adds
  `bundle_hash` via `ALTER TABLE`; v3 only adds the `resources` table via
  `CREATE TABLE IF NOT EXISTS` (no `DROP`/`DELETE`/`onCreate` in `onUpgrade`), and
  `saveInstalled` replaces a script's `requires` + `resources` in one transaction without
  touching `script_values`.

To verify the real on-device upgrade path (1.1.6 → 1.2.0): install 1.1.6, toggle a script
off and let GM values accumulate, install 1.2.0 over it, then confirm the same enabled
flags remain, `getRecords()` shows the bundled versions, and GM state is still there.

### 1.2.1: CursorWindow fix regression guards

- `CursorWindowChunkingGuardTest` – the bundled (mwi-ui modified) MWITools is 2,079,868 B,
  larger than Android's ~2MB CursorWindow, so a whole-row `SELECT code` crashes with
  `SQLiteBlobTooBigException`. Asserts `ScriptStore.loadCode()`/`loadRequires()`/
  `loadResources()` use `length(...)` + `substr(code, ?, ?)` chunks (256K characters,
  1-based offset, position ASC) and never select the whole code column; also simulates the
  character-based chunk loop on a multi-byte string and checks the chunk byte bound. The
  real on-device path is verified by QA on the emulator.

## 3. Server (Python stdlib unittest)

The `lgz` update + startup-log server is plain Python 3 (3.9+ compatible) with no third-party
dependencies, so it has its own stdlib `unittest` suite. `tools/build.sh test` runs it after
the Gradle and Node tests when `python3` exists; run it directly with:

```sh
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s server/tests -p 'test_*.py'
```

`server/tests/test_log_store.py` covers:

- strict event validation (unknown/missing fields, bool/float for int, enums, UUID v4,
  lengths, step id pattern, control characters/surrogates, strict JSON including duplicate
  keys and `NaN`/`Infinity`);
- token loading/comparison, symlink config rejection, invalid config not echoing secrets, and
  idempotent quiet `mint_config.py`;
- the per-IP token-bucket limiter (burst, refill, bounded table);
- session store append/dedupe with seq gaps, file/directory modes, session-id mismatch
  rejection, reload and corrupt-tail truncation, empty/corrupt file removal, event limits,
  retention and session/total-byte eviction, and detail/summary for a complete trace.

`server/tests/test_http.py` drives the real handler on an ephemeral loopback port with
temporary directories and a temporary token config (never the live host or real tokens). It
covers the unchanged update channel (`GET`/`HEAD`, APK type, `POST` 405, directory traversal,
no log access under `/mwi/`), public viewer assets and redirect, viewer/API method and token
checks, `HEAD`, ingest + query + detail, auth/path mismatch/invalid events, framing and
`Content-Type` rules, method handling, token-free access logs, per-session and rate limits,
and the update channel staying alive when the log config is missing.
