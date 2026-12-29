package com.lgz.mwishell;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.lgz.mwishell.engine.MenuCommand;
import com.lgz.mwishell.engine.ScriptRecord;
import com.lgz.mwishell.engine.UserscriptEngine;

import java.util.List;

/**
 * Script management: the script manager dialog (rows, toggles, reload hint) and
 * the script menu dialog. The app does not check or download script updates;
 * the scripts' own in-page update checks are unaffected.
 */
final class ScriptManager {

    private static final String TAG = MainActivity.TAG;

    private final MainActivity activity;
    /** Package-private so Back handling can dismiss the script dialog directly. */
    Dialog scriptDialog;
    private LinearLayout scriptRowsContainer;
    private TextView scriptSummaryView;
    private TextView scriptStatusView;
    private boolean scriptsChangedPendingReload;

    ScriptManager(MainActivity activity) {
        this.activity = activity;
    }

    // ---------------------------------------------------------------------
    // Script manager dialog
    // ---------------------------------------------------------------------

    void showScriptsDialog() {
        if (activity.engine == null) {
            activity.showMessage(activity.getString(R.string.engine_init_failed),
                    Snackbar.LENGTH_LONG);
            return;
        }
        if (scriptDialog != null && scriptDialog.isShowing()) {
            renderScriptDialog();
            return;
        }
        View content = activity.getLayoutInflater().inflate(R.layout.dialog_scripts, null);
        scriptRowsContainer = content.findViewById(R.id.scripts_container);
        scriptSummaryView = content.findViewById(R.id.scripts_summary);
        scriptStatusView = content.findViewById(R.id.scripts_status);
        scriptsChangedPendingReload = false;

        // A custom dialog (not MaterialAlertDialog): AlertDialogLayout caps the
        // whole custom panel when space runs out (small screens / large font
        // scales / navigation bars), which used to clip the fixed-height list
        // viewport so the last rows could never be scrolled into view. Here the
        // window height is bounded explicitly and the NestedScrollView uses
        // 0dp + weight=1, so the list gets exactly the space left between the
        // header/status above and the pinned action row below.
        final Dialog dialog = new Dialog(activity, R.style.Theme_MwiShell_Dialog);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content);
        dialog.setCanceledOnTouchOutside(true);
        scriptDialog = dialog;

        // Two equal-width, equal-gap action buttons (no ButtonBarLayout).
        content.findViewById(R.id.scripts_btn_reload).setOnClickListener(v -> {
            // Reload applies all pending enable/disable changes.
            scriptsChangedPendingReload = false;
            dialog.dismiss();
            activity.pageFlow.reloadGame();
        });
        content.findViewById(R.id.scripts_btn_close).setOnClickListener(v -> dialog.dismiss());

        dialog.setOnShowListener(d -> {
            Window window = dialog.getWindow();
            if (window != null) {
                DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
                int screenW = metrics.widthPixels;
                int screenH = metrics.heightPixels;
                // Keep the dialog and its pinned buttons above the always
                // visible system navigation bar.
                int usableH = Math.max(activity.dp(320),
                        screenH - Math.max(activity.safeArea.navBarHeightPx, 0));
                int dialogW = Math.min(screenW - activity.dp(24), activity.dp(600));
                int dialogH = Math.min(usableH - activity.dp(16), (int) (usableH * 0.86f));
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.width = Math.max(activity.dp(240), dialogW);
                lp.height = Math.max(activity.dp(320), dialogH);
                lp.gravity = Gravity.CENTER;
                window.setAttributes(lp);
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
            renderScriptDialog();
        });

        dialog.setOnDismissListener(d -> {
            boolean showReloadHint = scriptsChangedPendingReload;
            scriptsChangedPendingReload = false;
            scriptDialog = null;
            scriptRowsContainer = null;
            scriptSummaryView = null;
            scriptStatusView = null;
            if (showReloadHint && activity.isAlive()) {
                activity.showMessageWithAction(
                        activity.getString(R.string.scripts_reload_after_toggle),
                        Snackbar.LENGTH_LONG,
                        activity.getString(R.string.action_reload),
                        v -> activity.pageFlow.reloadGame());
            }
        });

        dialog.show();
    }

    private void renderScriptDialog() {
        if (activity.engine == null || scriptDialog == null || scriptRowsContainer == null) {
            return;
        }
        List<ScriptRecord> records;
        try {
            records = activity.engine.getRecords();
        } catch (Throwable t) {
            Log.w(TAG, "getRecords failed", t);
            records = null;
        }
        scriptRowsContainer.removeAllViews();
        int total = 0;
        int enabled = 0;
        int installed = 0;
        if (records != null) {
            LayoutInflater inflater = activity.getLayoutInflater();
            for (ScriptRecord record : records) {
                if (record == null) {
                    continue;
                }
                total++;
                if (record.enabled) {
                    enabled++;
                }
                if (record.installed) {
                    installed++;
                }
                View row = inflater.inflate(R.layout.item_script, scriptRowsContainer, false);
                bindScriptRow(row, record);
                scriptRowsContainer.addView(row);
            }
        }
        if (total == 0) {
            TextView empty = new TextView(activity);
            empty.setText(R.string.scripts_empty);
            empty.setPadding(0, activity.dp(16), 0, activity.dp(16));
            scriptRowsContainer.addView(empty);
        }
        if (scriptSummaryView != null) {
            scriptSummaryView.setText(activity.getString(
                    R.string.scripts_summary, enabled, total, installed));
        }
    }

    private void bindScriptRow(View row, final ScriptRecord record) {
        TextView nameView = row.findViewById(R.id.script_name);
        TextView metaView = row.findViewById(R.id.script_meta);
        TextView sourceView = row.findViewById(R.id.script_source);
        TextView errorView = row.findViewById(R.id.script_error);
        TextView noticeView = row.findViewById(R.id.script_notice);
        MaterialSwitch enabledSwitch = row.findViewById(R.id.script_switch);

        String displayName = TextUtils.isEmpty(record.name) ? record.id : record.name;
        nameView.setText(displayName == null ? "" : displayName);

        String version = TextUtils.isEmpty(record.version) ? "—" : record.version;
        String meta = activity.getString(R.string.script_version_format, version);
        if (!TextUtils.isEmpty(record.author)) {
            meta = meta + " · " + record.author;
        }
        metaView.setText(meta);

        String source = record.updateUrl;
        if (TextUtils.isEmpty(source)) {
            source = record.downloadUrl;
        }
        sourceView.setText(TextUtils.isEmpty(source)
                ? activity.getString(R.string.script_source_unknown)
                : activity.getString(R.string.script_source_format, source));

        if (!TextUtils.isEmpty(record.error)) {
            errorView.setVisibility(View.VISIBLE);
            errorView.setText(activity.getString(R.string.script_error_format, record.error));
        } else {
            errorView.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(record.notice)) {
            noticeView.setVisibility(View.VISIBLE);
            noticeView.setText(record.notice);
        } else {
            noticeView.setVisibility(View.GONE);
        }

        enabledSwitch.setChecked(record.enabled);
        enabledSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            try {
                if (activity.engine != null) {
                    activity.engine.setEnabled(record.id, isChecked);
                }
            } catch (Throwable t) {
                Log.w(TAG, "setEnabled failed", t);
            }
            scriptsChangedPendingReload = true;
            updateScriptSummaryOnly();
            if (scriptStatusView != null) {
                scriptStatusView.setText(R.string.scripts_toggle_hint);
            }
        });
        // Defensive: tapping anywhere on the row (name/description) toggles the
        // same switch, so the control is not limited to the small switch thumb.
        // The MaterialSwitch still handles its own taps directly.
        row.setOnClickListener(v -> enabledSwitch.toggle());
        row.setClickable(true);
        row.setFocusable(true);
    }

    private void updateScriptSummaryOnly() {
        if (activity.engine == null || scriptSummaryView == null) {
            return;
        }
        List<ScriptRecord> records;
        try {
            records = activity.engine.getRecords();
        } catch (Throwable t) {
            return;
        }
        int total = 0;
        int enabled = 0;
        int installed = 0;
        if (records != null) {
            for (ScriptRecord record : records) {
                if (record == null) {
                    continue;
                }
                total++;
                if (record.enabled) {
                    enabled++;
                }
                if (record.installed) {
                    installed++;
                }
            }
        }
        scriptSummaryView.setText(activity.getString(
                R.string.scripts_summary, enabled, total, installed));
    }

    void dismissScriptDialogQuietly() {
        scriptsChangedPendingReload = false;
        if (scriptDialog != null) {
            try {
                scriptDialog.dismiss();
            } catch (Throwable ignored) {
            }
            scriptDialog = null;
        }
    }

    /** Activity teardown variant (does not touch the pending-reload flag). */
    void dismissScriptDialogForDestroy() {
        if (scriptDialog != null) {
            try {
                scriptDialog.dismiss();
            } catch (Throwable ignored) {
            }
            scriptDialog = null;
        }
    }

    void showScriptMenuDialog() {
        final UserscriptEngine currentEngine = activity.engine;
        if (currentEngine == null) {
            activity.showMessage(activity.getString(R.string.script_menu_empty),
                    Snackbar.LENGTH_LONG);
            return;
        }
        List<MenuCommand> commands;
        try {
            commands = currentEngine.getMenuCommands();
        } catch (Throwable t) {
            Log.w(TAG, "getMenuCommands failed", t);
            commands = null;
        }
        if (commands == null || commands.isEmpty()) {
            activity.showMessage(activity.getString(R.string.script_menu_empty),
                    Snackbar.LENGTH_LONG);
            return;
        }
        List<ScriptRecord> records = null;
        try {
            records = currentEngine.getRecords();
        } catch (Throwable ignored) {
        }
        final List<MenuCommand> finalCommands = commands;
        String[] labels = new String[commands.size()];
        for (int i = 0; i < commands.size(); i++) {
            MenuCommand command = commands.get(i);
            String scriptName = null;
            if (command.scriptId != null && records != null) {
                for (ScriptRecord record : records) {
                    if (record != null && command.scriptId.equals(record.id)) {
                        scriptName = record.name;
                        break;
                    }
                }
            }
            String label = command.label == null ? "" : command.label;
            labels[i] = TextUtils.isEmpty(scriptName) ? label : "[" + scriptName + "] " + label;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.script_menu_title)
                .setItems(labels, (dialog, which) -> {
                    MenuCommand command = finalCommands.get(which);
                    try {
                        currentEngine.invokeMenuCommand(command.id);
                    } catch (Throwable t) {
                        Log.e(TAG, "invokeMenuCommand failed", t);
                        activity.showMessage(activity.getString(R.string.script_menu_invoke_failed),
                                Snackbar.LENGTH_LONG);
                    }
                })
                .setNegativeButton(R.string.close, null)
                .show();
    }
}
