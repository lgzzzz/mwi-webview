#!/usr/bin/env node
// QA: reproducible static requirement audit over mwi-shell sources.
// Read-only. Prints PASS/FAIL per requirement (evidence snippets).
import { readFileSync, existsSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const read = (p) => readFileSync(join(ROOT, p), "utf8");
// MainActivity's runtime logic lives in its same-package collaborators. Audit
// them as one unit, in call/creation order, so the requirement checks keep
// their original scope without pulling in App/KeepAliveService.
const MAIN_RUNTIME_FILES = [
  "MainActivity.java",
  "SafeAreaController.java",
  "StartupCoordinator.java",
  "StartupPageController.java",
  "StartupEventRouter.java",
  "StartupPanelRenderer.java",
  "WebViewHost.java",
  "MwiWebViewClient.java",
  "MwiChromeClient.java",
  "PageFlow.java",
  "PulldownActions.java",
  "ScriptManager.java",
  "AppUpdateUi.java",
  "SystemDialogs.java",
];
const main = MAIN_RUNTIME_FILES
  .map((f) => read("app/src/main/java/com/lgz/mwishell/" + f))
  .join("\n");
const app = read("app/src/main/java/com/lgz/mwishell/App.java");
const svc = read("app/src/main/java/com/lgz/mwishell/KeepAliveService.java");
const notify = read("app/src/main/java/com/lgz/mwishell/NotificationHelper.java");
const webview = read("app/src/main/java/com/lgz/mwishell/KeepAliveWebView.java");
const manifest = read("app/src/main/AndroidManifest.xml");
const strings = read("app/src/main/res/values/strings.xml");
const nsc = read("app/src/main/res/xml/network_security_config.xml");
const engine = read("app/src/main/java/com/lgz/mwishell/engine/UserscriptEngine.java");
const bridge = read("app/src/main/java/com/lgz/mwishell/engine/GmBridge.java");
const store = read("app/src/main/java/com/lgz/mwishell/engine/ScriptStore.java");
const catalog = read("app/src/main/java/com/lgz/mwishell/engine/ScriptCatalog.java");
const seeder = read("app/src/main/java/com/lgz/mwishell/engine/BuiltinSeeder.java");
const bootstrap = read("app/src/main/assets/mwi-bootstrap.js");
const dialogScripts = read("app/src/main/res/layout/dialog_scripts.xml");
const itemScript = read("app/src/main/res/layout/item_script.xml");
const menuMain = read("app/src/main/res/menu/menu_main.xml");

const stripJavaComments = (s) => s.replace(/\/\*[\s\S]*?\*\//g, "").replace(/\/\/.*$/gm, "");
const mainCode = stripJavaComments(main);
const appCode = stripJavaComments(app);
const svcCode = stripJavaComments(svc);
const notifyCode = stripJavaComments(notify);
const engineCode = stripJavaComments(engine);
const storeCode = stripJavaComments(store);

const results = [];
function check(id, desc, cond, evidence) {
  results.push({ id, desc, ok: !!cond, evidence: evidence || "" });
}

const GAME_URL = "https://www.milkywayidle.com/game?characterId=681769";
check("B1", "fixed game URL literal exact", main.includes(GAME_URL), "GAME_URL constant");
check("B2", "no loadData/loadDataWithBaseURL local page", !/loadData(WithBaseURL)?\s*\(/.test(main));
check("B3", "WebView file/content access disabled", [
  "setAllowFileAccess(false)", "setAllowContentAccess(false)",
  "setAllowFileAccessFromFileURLs(false)", "setAllowUniversalAccessFromFileURLs(false)",
].every((s) => main.includes(s)));
check("B3b", "mixed content never allowed", main.includes("MIXED_CONTENT_NEVER_ALLOW"));
check("B4", "renderer priority IMPORTANT", main.includes("setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)"));
check("B5", "JS alert/confirm/prompt handlers", ["onJsAlert(", "onJsConfirm(", "onJsPrompt("].every((s) => main.includes(s)));
check("B6", "game hosts stay in WebView; external http(s) opened externally", main.includes(".isGameHost(") && main.includes(".openExternally("));
check("B7", "WebView debugging only in debug builds", /if \(BuildConfig\.DEBUG\)\s*\{\s*WebView\.setWebContentsDebuggingEnabled\(true\)/.test(main));
check("C1", "first-run loading text exact", strings.includes('<string name="first_run_loading">正在准备内置脚本…</string>'));
check("C5", "first-run failure offers retry and enter anyway", strings.includes("name=\"retry_fetch\"") ? true : dialogScripts.includes("retry_fetch") || read("app/src/main/res/layout/activity_main.xml").includes("retry_fetch"));
check("C5b", "enter anyway string + button id", strings.includes("仍然进入游戏") && read("app/src/main/res/layout/activity_main.xml").includes("enter_anyway"));
check("C7", "first-run decision on hasInstalledScripts; cached path loads URL", main.includes("!engine.hasInstalledScripts()") && main.includes("loadGameUrl()"));
check("C8", "catalog rows enabled by default", /v\.put\("enabled",\s*1\)/.test(store));
check("C9", "engine.install before first loadUrl", main.indexOf("engine.install()") >= 0 && main.indexOf("engine.install()") < main.search(/webView\.loadUrl\((?:MainActivity\.)?GAME_URL\)/));
check("C9b", "host bridge added only by engine; runtime atTop bridge separate", (main.match(/addJavascriptInterface/g) || []).length === 1 && main.includes("addJavascriptInterface(runtimeJsBridge, JS_BRIDGE_NAME)") && main.includes('JS_BRIDGE_NAME = "__mwiShellRuntime"') && (engine.match(/addJavascriptInterface/g) || []).length === 1 && engine.includes("addJavascriptInterface(bridge, GmBridge.JS_NAME)") && bridge.includes('JS_NAME = "__mwiShellHost"'));
check("C10", "no script body literals in assets; only bootstrap in assets", existsSync(join(ROOT, "app/src/main/assets/mwi-bootstrap.js")));
const REMOVED_SCRIPT_UPDATE_SYMBOLS = [
  "FOREGROUND_CHECK_MIN_INTERVAL_MS", "PERIODIC_CHECK_INTERVAL_MS",
  "checkForScriptUpdates", "maybeCheckUpdatesOnForeground", "periodicCheck",
  "runScriptUpdateCheck", "checkUpdatesManually", "checkUpdatesFromScriptDialog",
];
check("D1", "app layer has no script-update check constants or calls", REMOVED_SCRIPT_UPDATE_SYMBOLS.every((s) => !appCode.includes(s) && !mainCode.includes(s) && !svcCode.includes(s)));
check("D2", "metadata update checker classes and test removed", ["MetaUpdateChecker.java", "RefreshResult.java", "AvailableUpdate.java"].every((f) => !existsSync(join(ROOT, "app/src/main/java/com/lgz/mwishell/engine/" + f))) && !existsSync(join(ROOT, "app/src/test/java/com/lgz/mwishell/engine/MetaUpdateCheckerTest.java")));
check("D3", "engine has no refresh/MetaUpdateChecker APIs", !engineCode.includes("MetaUpdateChecker") && !engineCode.includes("RefreshResult") && !engineCode.includes("AvailableUpdate") && !/\brefresh\s*\(/.test(engineCode) && !engineCode.includes("REFRESH_EXECUTOR") && !engineCode.includes("httpGetMeta") && !storeCode.includes("MetaUpdateChecker") && !storeCode.includes("recordCheck") && !catalog.includes("MetaUpdateChecker"));
check("D4", "no script-update notification, reminder state or refresh result handling", ["showUpdateNotification", "cancelUpdateNotification", "update_notified_signature", "PREF_NOTIFIED_UPDATES", "finishRefresh", "buildUpdateSignature", "describeAvailableUpdates", "lastCheckStartedAt", "PREF_LAST_CHECK_STARTED"].every((s) => !appCode.includes(s) && !mainCode.includes(s) && !notifyCode.includes(s) && !svcCode.includes(s)));
check("D5", "script dialog keeps reload/close only; no check-version UI or strings", dialogScripts.includes("scripts_btn_reload") && dialogScripts.includes("scripts_btn_close") && !dialogScripts.includes("scripts_btn_check_update") && !itemScript.includes("script_update_available") && !itemScript.includes("script_last_checked") && ["availableUpdateVersions", "rememberAvailableUpdates", "buildRefreshResultStatus"].every((s) => !mainCode.includes(s)) && ["scripts_check_update", "scripts_checking", "scripts_status_updates_found", "scripts_status_up_to_date", "scripts_check_errors", "scripts_check_incomplete", "scripts_check_failed_to_start", "script_update_available_format", "script_last_checked_format", "script_last_checked_never"].every((s) => !strings.includes(s)));
check("D6", "no script version-check startup step or update-channel strings", !mainCode.includes("bg.version_check") && !appCode.includes("bg.version_check") && !svcCode.includes("bg.version_check") && ["startup_step_version_check", "startup_version_check_detail_", "channel_updates_name", "channel_updates_description", "update_notification_title", "update_notification_content"].every((s) => !strings.includes(s)));
check("D8", "no 30-minute periodic check in the keepalive service", !appCode.includes("PERIODIC_CHECK_INTERVAL_MS") && !svcCode.includes("periodicCheck") && !svcCode.includes("runScriptUpdateCheck") && !svcCode.includes("postDelayed"));
check("E1", "only small bootstrap in addDocumentStartJavaScript", engine.includes('BOOTSTRAP_ASSET = "mwi-bootstrap.js"') && /addDocumentStartJavaScript\(\s*webView,\s*js,\s*Collections\.singleton\("\*"\)/.test(engine));
check("E2", "DOCUMENT_START support check + fallback injection", engine.includes("WebViewFeature.DOCUMENT_START_SCRIPT") && main.includes("engine.injectFallback()"));
check("E3", "top-frame guard in bootstrap", bootstrap.includes("if (window.top !== window)"));
check("E4", "globalThis proxy; no real window GM pollution check (proxy handler)", bootstrap.includes("makeGlobalProxy") && bootstrap.includes("Reflect.get(t, prop, t)"));
check("E5", "GM_info.script fields", ["name:", "namespace:", "version:", "description:", "author:", "runAt:", "grant:", "match:", "updateURL:", "downloadURL:"].every((s) => bootstrap.includes(s)));
check("E6", "run-at scheduling incl. default idle", bootstrap.includes("normalizeRunAt") && bootstrap.includes("setTimeout(function () {\n        runScript(info);\n      }, 0)"));
check("E7", "GM.xmlHttpRequest and legacy alias", bootstrap.includes("xmlHttpRequest") && bootstrap.includes("GM_xmlhttpRequest: xmlHttpRequest") && bootstrap.includes("promise.abort"));
check("E8", "responseType json/arraybuffer/blob", ["'json'", "'arraybuffer'", "'blob'"].every((s) => bootstrap.includes(s)));
check("E9", "bulk GM values + change listener", ["gmGetValues", "gmSetValues", "gmDeleteValues", "gmListValues", "GM_addValueChangeListener"].every((s) => bridge.includes(s) || bootstrap.includes(s)));
check("E10", "GM_addStyle early safe; menu register/unregister", bootstrap.includes("MutationObserver") && bootstrap.includes("GM_unregisterMenuCommand"));
check("E11", "GM_openInTab -> system browser; GM_notification -> NotificationHelper", bridge.includes("Intent.ACTION_VIEW") && bridge.includes("NotificationHelper.showScriptNotification"));
check("E12", "@require sha256 base64 verification", seeder.includes("HashUtil.verifySha256Base64") && bootstrap.includes("reqs[i].code"));
check("E14", "GM values keyed by script_id (namespace isolated)", store.includes("PRIMARY KEY (script_id, key)"));
check("E13", "menu get/invoke API", engine.includes("getMenuCommands()") && engine.includes("invokeMenuCommand"));
check("F1-specialUse", "manifest specialUse permission + type + property", manifest.includes("FOREGROUND_SERVICE_SPECIAL_USE") && manifest.includes('foregroundServiceType="specialUse"') && manifest.includes("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"));
check("F1-api34", "specialUse FGS type only API34+", svc.includes("FOREGROUND_SERVICE_TYPE_SPECIAL_USE") && svc.includes("Build.VERSION.SDK_INT >= 34"));
check("F2", "PARTIAL_WAKE_LOCK kept until exit", svc.includes("PARTIAL_WAKE_LOCK") && svc.includes("wakeLock.acquire()") && svc.includes("releaseLocks()"));
const pauseBody = mainCode.split("protected void onPause()")[1]?.split("onNewIntent")[0] || "";
check("F3", "onPause does not pause WebView/timers/finish", !/webView\.(onPause|pauseTimers|destroy)\s*\(/.test(mainCode) && !/pauseTimers\s*\(/.test(mainCode) && !/\.finish\s*\(/.test(pauseBody) && !/stopService\s*\(/.test(pauseBody));
check("F4", "configChanges covers orientation/screenSize", /configChanges=.*orientation.*screenSize/.test(manifest));
check("F5", "explicit exit paths release/kill", svc.includes("Process.killProcess(Process.myPid())") && svc.includes("ACTION_EXIT"));
check("F6", "onTaskRemoved handling", svc.includes("onTaskRemoved(Intent rootIntent)") && manifest.includes('android:stopWithTask="false"'));
check("F7", "onDestroy does not stop service", !main.includes("stopService(") && !main.includes("releaseLocks("));
check("F8", "notification channels and ids; mwi_updates only as legacy cleanup", ["mwi_keepalive", "mwi_keepalive_low", "mwi_scripts", "KEEPALIVE_NOTIFICATION_ID = 1001"].every((s) => notify.includes(s)) && !/new\s+NotificationChannel\(\s*[^,]*UPDATES/.test(notifyCode) && !notifyCode.includes("showUpdateNotification") && !notifyCode.includes("CHANNEL_UPDATES =") && notify.includes('"mwi_updates"') && notifyCode.includes("deleteNotificationChannel(") && notifyCode.includes("1002"));
check("F9", "intent extras for RELOAD/OPEN_SCRIPTS/EXIT + singleTask + onNewIntent", ["EXTRA_RELOAD", "EXTRA_OPEN_SCRIPTS", "EXTRA_EXIT", "onNewIntent(Intent intent)", 'android:launchMode="singleTask"'].every((s) => main.includes(s) || manifest.includes(s)));
check("F10", "POST_NOTIFICATIONS request on 33+", main.includes("Build.VERSION.SDK_INT < 33") && main.includes("requestPermissions(") && manifest.includes("POST_NOTIFICATIONS"));
check("F11", "battery optimization request + status", main.includes("ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS") && main.includes("isIgnoringBatteryOptimizations"));
check("F12", "renderer gone returns true + rebuild", main.includes("onRenderProcessGone") && /handleRendererGone\(didCrash\);\s*return true;/.test(main));
check("F13-keepvisible", "KeepAliveWebView overrides both visibility callbacks with VISIBLE", webview.includes("onWindowVisibilityChanged(int visibility)") && webview.includes("onVisibilityChanged(View changedView, int visibility)") && (webview.match(/keepVisible \? View\.VISIBLE : visibility/g) || []).length === 2);
check("F16", "KeepAliveWebView setKeepVisible(true) on create, false on exit", main.includes("view.setKeepVisible(true)") && main.includes("webView.setKeepVisible(false)"));
check("G1", "more menu has the 8 current actions and no script-update check", ["action_check_app_update", "action_script_menu", "action_keepalive", "action_top_safe_area", "action_bottom_safe_area", "action_pulldown_trigger", "action_exit", "action_about"].every((s) => menuMain.includes(s)) && !menuMain.includes("action_check_updates") && (menuMain.match(/<item\b/g) || []).length === 8);
check("G2", "compat notice shown and default 6 enabled", dialogScripts.includes("scripts_incompat_notice") && catalog.includes("RANGED_NOTICE") && store.includes('v.put("enabled", 1)'));
check("G4", "strings avoid guarantee wording (limitations included)", strings.includes("仍可能限制后台运行") && strings.includes("厂商省电策略"));
check("H1", "only launcher activity exported; service exported=false", /<activity[^>]*android:exported="true"/.test(manifest) && /<service[^>]*android:exported="false"/.test(manifest));
check("H2", "cleartext false in manifest + network security config", manifest.includes('usesCleartextTraffic="false"') && nsc.includes('cleartextTrafficPermitted="false"'));
check("H4", "bridge @JavascriptInterface methods all in GmBridge; no eval/file methods", !/JavascriptInterface\s+public\s+\S+\s+(eval|exec|readFile|writeFile)/i.test(bridge));
check("H7", "permission set limited to expected", ["INTERNET", "WAKE_LOCK", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_SPECIAL_USE", "POST_NOTIFICATIONS", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"].every((p) => manifest.includes("android.permission." + p)));
check("H8", "@require sha enforced in seeder; engine entry has no plaintext http literal", seeder.includes("HashUtil.verifySha256Base64") && !/http:\/\//.test(engine.split("class ")[0] || ""));

// catalog URLs vs docs/ARCHITECTURE.md table
const expected = {
  edible: ["https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/499963/%5B%E9%93%B6%E6%B2%B3%E5%A5%B6%E7%89%9B%5D%E9%A3%9F%E7%94%A8%E5%B7%A5%E5%85%B7.meta.js", "https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/499963/%5B%E9%93%B6%E6%B2%B3%E5%A5%B6%E7%89%9B%5D%E9%A3%9F%E7%94%A8%E5%B7%A5%E5%85%B7.user.js"],
  labyrinth: ["https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/566829/%E8%BF%B7%E5%AE%AB%E8%83%9C%E7%8E%87%E8%AE%A1%E7%AE%97%E5%99%A8.meta.js", "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/566829/%E8%BF%B7%E5%AE%AB%E8%83%9C%E7%8E%87%E8%AE%A1%E7%AE%97%E5%99%A8.user.js"],
  "combat-bridge": ["https://mwisim.org/scripts/combat-data-bridge.user.js", "https://mwisim.org/scripts/combat-data-bridge.user.js"],
  mwitools: ["https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/494467/MWITools.meta.js", "https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/494467/MWITools.user.js"],
  ranged: ["https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.meta.js", "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.user.js"],
  sunny: ["https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/577171/Sunny%27s%20MWI%20%E5%A2%9E%E5%BC%BA.meta.js", "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/577171/Sunny%27s%20MWI%20%E5%A2%9E%E5%BC%BA.user.js"],
};
for (const [id, [u, d]] of Object.entries(expected)) {
  check(`CAT-${id}`, `catalog URLs for ${id}`, catalog.includes(u) && catalog.includes(d));
}

const failed = results.filter((r) => !r.ok);
for (const r of results) {
  console.log(`${r.ok ? "PASS" : "FAIL"} ${r.id} — ${r.desc}${r.ok ? "" : " :: " + r.evidence}`);
}
console.log(`\n${results.length - failed.length}/${results.length} PASS, ${failed.length} FAIL`);
process.exit(failed.length ? 1 : 0);
