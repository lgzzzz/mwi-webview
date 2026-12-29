package com.lgz.mwishell;

import android.os.SystemClock;
import android.view.MenuItem;
import android.view.View;

import androidx.appcompat.widget.PopupMenu;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

/**
 * Pulldown action area, the "更多" overflow menu, Back handling and explicit
 * exit confirmation. Extracted unchanged from MainActivity.
 */
final class PulldownActions {

    private static final long DOUBLE_BACK_EXIT_INTERVAL_MS = 2000L;

    private final MainActivity activity;
    private long lastBackPressedAt;

    PulldownActions(MainActivity activity) {
        this.activity = activity;
    }

    void collapsePulldown() {
        if (activity.pulldownContainer != null) {
            activity.pulldownContainer.collapse();
        }
    }

    void onPulldownReloadClicked() {
        collapsePulldown();
        activity.pageFlow.reloadGame();
    }

    void onPulldownScriptsClicked() {
        collapsePulldown();
        activity.scriptManager.showScriptsDialog();
    }

    void onPulldownMoreClicked() {
        // The same three actions live only in the pull-down action area now;
        // "更多" opens the nine-item menu anchored to its round button.
        View anchor = activity.findViewById(R.id.pulldown_more);
        if (anchor == null) {
            return;
        }
        PopupMenu popup = new PopupMenu(activity, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_main, popup.getMenu());
        popup.setOnMenuItemClickListener(this::onMoreMenuItemClick);
        popup.show();
    }

    /**
     * Shared handler for the nine "更多" menu items: 检查脚本更新 / 检查应用更新 /
     * 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 / 下拉触发区 /
     * 退出游戏 / 关于. Selecting any action collapses the action area first
     * (点击动作执行并收起).
     */
    private boolean onMoreMenuItemClick(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_check_updates) {
            collapsePulldown();
            activity.scriptManager.checkUpdatesManually();
            return true;
        }
        if (id == R.id.action_check_app_update) {
            collapsePulldown();
            activity.appUpdateUi.onCheckAppUpdateClicked();
            return true;
        }
        if (id == R.id.action_script_menu) {
            collapsePulldown();
            activity.scriptManager.showScriptMenuDialog();
            return true;
        }
        if (id == R.id.action_keepalive) {
            collapsePulldown();
            activity.systemDialogs.showKeepAliveDialog();
            return true;
        }
        if (id == R.id.action_top_safe_area) {
            collapsePulldown();
            activity.safeArea.showTopSafeAreaSheet();
            return true;
        }
        if (id == R.id.action_bottom_safe_area) {
            collapsePulldown();
            activity.safeArea.showBottomSafeAreaSheet();
            return true;
        }
        if (id == R.id.action_pulldown_trigger) {
            collapsePulldown();
            activity.safeArea.showPulldownTriggerSheet();
            return true;
        }
        if (id == R.id.action_exit) {
            collapsePulldown();
            showExitConfirmDialog();
            return true;
        }
        if (id == R.id.action_about) {
            collapsePulldown();
            activity.systemDialogs.showAboutDialog();
            return true;
        }
        return false;
    }

    void handleBackPressed() {
        if (activity.pulldownContainer != null && activity.pulldownContainer.isExpanded()) {
            // While the pulldown action area is open, Back only collapses it;
            // it must never count towards the double-back explicit exit. The
            // next Back press starts fresh.
            activity.pulldownContainer.collapse();
            lastBackPressedAt = 0;
            return;
        }
        if (activity.scriptManager.scriptDialog != null
                && activity.scriptManager.scriptDialog.isShowing()) {
            activity.scriptManager.scriptDialog.dismiss();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (lastBackPressedAt > 0
                && now - lastBackPressedAt <= DOUBLE_BACK_EXIT_INTERVAL_MS) {
            lastBackPressedAt = 0;
            performExplicitExit();
            return;
        }
        lastBackPressedAt = now;
        activity.showMessage(activity.getString(R.string.back_press_exit_hint),
                Snackbar.LENGTH_SHORT);
    }

    /**
     * User explicitly asked to quit (double back, menu exit, stale exit intent).
     * Turn off page-visibility pinning and let the keepalive service do the
     * actual teardown (stop foreground, release locks, cancel notifications,
     * kill the process).
     */
    void performExplicitExit() {
        if (activity.webView != null) {
            activity.webView.setKeepVisible(false);
        }
        KeepAliveService.requestExit(activity);
    }

    private void showExitConfirmDialog() {
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.exit_confirm_title)
                .setMessage(R.string.exit_confirm_message)
                .setPositiveButton(R.string.exit_confirm_positive,
                        (dialog, which) -> performExplicitExit())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
