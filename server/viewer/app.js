(function () {
  "use strict";

  var TOKEN_KEY = "mwiStartupLogViewToken";
  var POLL_MS = 2000;
  var STALE_AFTER_MS = 90000;
  var REASON_LABELS = {
    cold_start: "冷启动",
    activity_recreated: "界面重建",
    reload: "重新载入",
    renderer_rebuild: "渲染进程重建",
    restart: "重新启动"
  };
  var STATUS_LABELS = {
    PENDING: "等待",
    RUNNING: "进行中",
    DONE: "完成",
    FAILED: "失败",
    SKIPPED: "跳过"
  };
  var STATUS_SYMBOLS = {
    PENDING: "○",
    RUNNING: "▶",
    DONE: "✓",
    FAILED: "✗",
    SKIPPED: "–"
  };

  var dom = {
    status: document.getElementById("status"),
    changeToken: document.getElementById("change-token"),
    tokenPanel: document.getElementById("token-panel"),
    tokenForm: document.getElementById("token-form"),
    tokenInput: document.getElementById("token-input"),
    tokenError: document.getElementById("token-error"),
    workspace: document.getElementById("workspace"),
    sessionCount: document.getElementById("session-count"),
    sessionList: document.getElementById("session-list"),
    emptyList: document.getElementById("empty-list"),
    detailEmpty: document.getElementById("detail-empty"),
    detailBody: document.getElementById("detail-body"),
    detailTitle: document.getElementById("detail-title"),
    detailMeta: document.getElementById("detail-meta"),
    detailState: document.getElementById("detail-state"),
    detailTotal: document.getElementById("detail-total"),
    detailCurrent: document.getElementById("detail-current"),
    detailUpdated: document.getElementById("detail-updated"),
    detailEvents: document.getElementById("detail-events"),
    stepList: document.getElementById("step-list")
  };

  var token = "";
  var selectedId = null;
  var pollTimer = null;
  var polling = false;
  var lastSessions = [];
  var lastServerNow = Date.now();

  function clearNode(node) {
    while (node.firstChild) {
      node.removeChild(node.firstChild);
    }
  }

  function make(tag, className, text) {
    var node = document.createElement(tag);
    if (className) {
      node.className = className;
    }
    if (text !== undefined && text !== null) {
      node.textContent = String(text);
    }
    return node;
  }

  function pad2(value) {
    return value < 10 ? "0" + value : String(value);
  }

  function formatTime(epochMs) {
    var value = Number(epochMs);
    if (!Number.isFinite(value) || value <= 0) {
      return "—";
    }
    var date = new Date(value);
    return date.getFullYear() + "-" + pad2(date.getMonth() + 1) + "-" +
      pad2(date.getDate()) + " " + pad2(date.getHours()) + ":" +
      pad2(date.getMinutes()) + ":" + pad2(date.getSeconds());
  }

  function formatDuration(ms) {
    var value = Number(ms);
    if (!Number.isFinite(value) || value < 0) {
      value = 0;
    }
    if (value < 1000) {
      return Math.round(value) + " ms";
    }
    if (value < 60000) {
      return (value / 1000).toFixed(2) + " s";
    }
    var totalSeconds = Math.round(value / 1000);
    var minutes = Math.floor(totalSeconds / 60);
    var seconds = totalSeconds % 60;
    return minutes + " 分 " + seconds + " 秒";
  }

  function reasonLabel(reason) {
    return REASON_LABELS[reason] || reason || "启动";
  }

  function stateInfo(summary, serverNow) {
    if (summary.completed) {
      return { key: "done", label: "已完成" };
    }
    var now = Number.isFinite(serverNow) ? serverNow : Date.now();
    var age = now - Number(summary.lastReceivedAtEpochMs || 0);
    if (age <= STALE_AFTER_MS) {
      return { key: "running", label: "进行中" };
    }
    return { key: "stale", label: "未完成" };
  }

  function setStatus(text, isError) {
    dom.status.textContent = text;
    dom.status.className = isError ? "status error" : "status";
  }

  function showTokenPanel(message) {
    stopPolling();
    dom.workspace.hidden = true;
    dom.tokenPanel.hidden = false;
    dom.changeToken.hidden = true;
    dom.tokenInput.value = "";
    dom.tokenError.textContent = message || "";
    dom.tokenInput.focus();
  }

  function showWorkspace() {
    dom.tokenPanel.hidden = true;
    dom.workspace.hidden = false;
    dom.changeToken.hidden = false;
    dom.tokenError.textContent = "";
  }

  function stopPolling() {
    if (pollTimer !== null) {
      window.clearInterval(pollTimer);
      pollTimer = null;
    }
  }

  function startPolling() {
    stopPolling();
    pollTimer = window.setInterval(function () {
      if (!document.hidden) {
        refresh();
      }
    }, POLL_MS);
  }

  function api(path) {
    return fetch(path, {
      method: "GET",
      cache: "no-store",
      credentials: "omit",
      headers: {
        "Accept": "application/json",
        "Authorization": "Bearer " + token
      }
    }).then(function (response) {
      if (response.status === 401) {
        var unauthorized = new Error("unauthorized");
        unauthorized.code = 401;
        throw unauthorized;
      }
      if (!response.ok) {
        var failure = new Error("http " + response.status);
        failure.code = response.status;
        throw failure;
      }
      return response.json();
    });
  }

  function sessionButton(summary, serverNow) {
    var state = stateInfo(summary, serverNow);
    var button = make("button", "session-item");
    button.type = "button";
    button.setAttribute("aria-pressed", summary.sessionId === selectedId ? "true" : "false");
    if (summary.sessionId === selectedId) {
      button.className += " selected";
    }

    var top = make("div", "session-item-top");
    top.appendChild(make("span", "session-reason", reasonLabel(summary.reason)));
    top.appendChild(make("span", "session-badge state-" + state.key, state.label));
    button.appendChild(top);

    var app = summary.app || {};
    var device = summary.device || {};
    var deviceText = [device.manufacturer, device.model].filter(Boolean).join(" ");
    var deviceLine = "App " + (app.versionName || "?") +
      (deviceText ? " · " + deviceText : "");
    button.appendChild(make("div", "session-device", deviceLine));
    button.appendChild(make("div", "session-time", formatTime(summary.startedAtEpochMs)));

    button.addEventListener("click", function () {
      if (selectedId === summary.sessionId) {
        return;
      }
      selectedId = summary.sessionId;
      renderSessions(lastSessions, lastServerNow);
      refresh();
    });
    return button;
  }

  function renderSessions(sessions, serverNow) {
    clearNode(dom.sessionList);
    dom.emptyList.hidden = sessions.length !== 0;
    dom.sessionCount.textContent = sessions.length ? sessions.length + " 个会话" : "";
    sessions.forEach(function (summary) {
      dom.sessionList.appendChild(sessionButton(summary, serverNow));
    });
  }

  function renderDetailEmpty() {
    dom.detailEmpty.hidden = false;
    dom.detailBody.hidden = true;
  }

  function stepDuration(step, trace) {
    var started = Number(step.startedAtMs || 0);
    var ended = Number(step.endedAtMs || 0);
    if (step.status === "PENDING" || (step.status === "SKIPPED" && started === 0 && ended === 0)) {
      return null;
    }
    if (step.status === "RUNNING") {
      var elapsed = Number(trace.totalMs || 0) - (started - Number(trace.startedAtMs || 0));
      return Math.max(0, elapsed);
    }
    return Math.max(0, ended - started);
  }

  function renderStep(step, trace) {
    var status = STATUS_LABELS[step.status] ? step.status : "PENDING";
    var item = make("li", "step step-" + status.toLowerCase() +
      (step.background ? " step-background" : ""));

    var symbol = make("span", "step-symbol", STATUS_SYMBOLS[status]);
    symbol.setAttribute("aria-hidden", "true");
    item.appendChild(symbol);

    var main = make("div", "step-main");
    main.appendChild(make("div", "step-label", step.label || step.id || "步骤"));
    if (step.detail) {
      main.appendChild(make("div", "step-detail", step.detail));
    }
    var metaParts = [STATUS_LABELS[status]];
    if (step.background) {
      metaParts.push("后台 · 不阻塞启动");
    }
    main.appendChild(make("div", "step-meta", metaParts.join(" · ")));
    item.appendChild(main);

    var duration = stepDuration(step, trace);
    item.appendChild(make("div", "step-duration",
      duration === null ? "—" : formatDuration(duration)));
    return item;
  }

  function renderDetail(data) {
    var session = data.session || {};
    var latest = data.latest || {};
    var event = latest.event || {};
    var trace = event.trace || {};
    var steps = Array.isArray(trace.steps) ? trace.steps : [];
    var state = stateInfo(session, data.serverNowEpochMs);

    dom.detailEmpty.hidden = true;
    dom.detailBody.hidden = false;
    dom.detailTitle.textContent = "启动会话 · " + formatTime(trace.startedAtEpochMs);

    var app = event.app || {};
    var device = event.device || {};
    var deviceText = [device.manufacturer, device.model].filter(Boolean).join(" ");
    var metaParts = [
      reasonLabel(event.reason),
      deviceText,
      device.androidRelease ? "Android " + device.androidRelease : "",
      device.sdkInt ? "API " + device.sdkInt : "",
      "App " + (app.versionName || "?") + (app.versionCode ? " (" + app.versionCode + ")" : "")
    ].filter(Boolean);
    dom.detailMeta.textContent = metaParts.join(" · ");

    dom.detailState.textContent = state.label;
    dom.detailState.className = "badge state-" + state.key;
    dom.detailTotal.textContent = formatDuration(trace.totalMs);

    var currentLabel = "—";
    var running = null;
    for (var i = 0; i < steps.length; i += 1) {
      if (steps[i].status === "RUNNING" && !steps[i].background) {
        running = steps[i];
      }
    }
    if (trace.completed) {
      currentLabel = "启动完成";
    } else if (running) {
      currentLabel = running.label || running.id || "进行中";
    }
    dom.detailCurrent.textContent = currentLabel;
    dom.detailUpdated.textContent = formatTime(latest.receivedAtEpochMs);
    dom.detailEvents.textContent = String(session.eventCount === undefined ? "—" : session.eventCount);

    clearNode(dom.stepList);
    if (steps.length === 0) {
      dom.stepList.appendChild(make("li", "empty", "等待启动步骤…"));
    } else {
      steps.forEach(function (step) {
        dom.stepList.appendChild(renderStep(step, trace));
      });
    }
  }

  function handleUnauthorized() {
    token = "";
    selectedId = null;
    window.sessionStorage.removeItem(TOKEN_KEY);
    showTokenPanel("令牌无效或已更换，请重新输入。");
    setStatus("未连接", true);
  }

  function refresh() {
    if (!token || polling) {
      return;
    }
    polling = true;
    var sessions = [];
    var serverNow = Date.now();
    api("/logs/api/sessions").then(function (data) {
      sessions = Array.isArray(data.sessions) ? data.sessions : [];
      serverNow = Number.isFinite(data.serverNowEpochMs) ? data.serverNowEpochMs : Date.now();
      lastSessions = sessions;
      lastServerNow = serverNow;
      if (selectedId && !sessions.some(function (item) { return item.sessionId === selectedId; })) {
        selectedId = null;
      }
      if (!selectedId && sessions.length > 0) {
        selectedId = sessions[0].sessionId;
      }
      renderSessions(sessions, serverNow);
      if (!selectedId) {
        renderDetailEmpty();
        setStatus("已连接 · " + formatTime(serverNow));
        return null;
      }
      return api("/logs/api/sessions/" + encodeURIComponent(selectedId));
    }).then(function (detail) {
      if (detail) {
        renderDetail(detail);
      }
      setStatus("已连接 · 更新于 " + formatTime(Date.now()));
    }).catch(function (error) {
      if (error && error.code === 401) {
        handleUnauthorized();
        return;
      }
      if (error && error.code === 503) {
        setStatus("日志服务暂时不可用", true);
      } else {
        setStatus("连接失败，稍后重试", true);
      }
    }).then(function () {
      polling = false;
    });
  }

  function beginWithToken(value) {
    token = value;
    selectedId = null;
    lastSessions = [];
    showWorkspace();
    setStatus("正在连接…", false);
    dom.tokenError.textContent = "";
    refresh();
    startPolling();
  }

  dom.tokenForm.addEventListener("submit", function (event) {
    event.preventDefault();
    var value = dom.tokenInput.value.trim();
    if (!value) {
      dom.tokenError.textContent = "请输入查看令牌。";
      return;
    }
    window.sessionStorage.setItem(TOKEN_KEY, value);
    beginWithToken(value);
  });

  dom.changeToken.addEventListener("click", function () {
    stopPolling();
    token = "";
    selectedId = null;
    window.sessionStorage.removeItem(TOKEN_KEY);
    setStatus("未连接", false);
    showTokenPanel("");
  });

  document.addEventListener("visibilitychange", function () {
    if (!document.hidden && token) {
      refresh();
    }
  });

  var saved = window.sessionStorage.getItem(TOKEN_KEY);
  if (saved) {
    beginWithToken(saved);
  } else {
    showTokenPanel("");
  }
})();
