package com.lgz.mwishell;

import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.view.RoundedCorner;
import android.view.Window;
import android.view.WindowInsets;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Owns the adjustable top / bottom safe areas, the top-edge pull-down trigger
 * zone settings and the system-bar visibility rules. Extracted unchanged from
 * MainActivity: the host callbacks apply and persist live sheet edits.
 */
final class SafeAreaController implements TopSafeAreaSheet.Host,
        BottomSafeAreaSheet.Host, PulldownTriggerSheet.Host {

    private static final String TAG = MainActivity.TAG;

    private final MainActivity activity;
    private TopSafeAreaSettings topSafeAreaSettings;
    /** Auto value recommended by the current display cutout / rounded corners. */
    private int recommendedTopSafeDp;
    /** Currently applied top safe area padding in dp (0-120). */
    private int currentTopSafeDp;
    private BottomSafeAreaSettings bottomSafeAreaSettings;
    /** Auto bottom safe area (navigation bar / bottom rounded corners / cutout). */
    private int recommendedBottomSafeDp;
    /** Currently effective bottom safe area in dp, never below the nav bar. */
    private int currentBottomSafeDp;
    /** Live system navigation bar height in dp (rounded up). */
    int navBarMinDp;
    /** Raw insets kept so live safe-area edits recompute bottom padding. */
    private int imeBottomPx;
    private int cutoutBottomPx;
    int navBarHeightPx;
    private int insetLeftPx;
    private int insetRightPx;
    /** Bottom root padding in px; Snackbars are pushed up by the same amount. */
    int bottomInsetPx;
    private TopSafeAreaSheet topSafeSheet;
    private BottomSafeAreaSheet bottomSafeSheet;
    private PulldownTriggerSettings pulldownTriggerSettings;
    private PulldownTriggerSheet pulldownTriggerSheet;

    SafeAreaController(MainActivity activity) {
        this.activity = activity;
    }

    /** Creates the persisted settings objects during onCreate. */
    void initSettings() {
        topSafeAreaSettings = new TopSafeAreaSettings(activity);
        bottomSafeAreaSettings = new BottomSafeAreaSettings(activity);
        pulldownTriggerSettings = new PulldownTriggerSettings(activity);
    }

    /**
     * Installs the root window-insets listener (called right after rootView is
     * bound) and requests the first insets dispatch.
     */
    void installInsetsListener() {
        ViewCompat.setOnApplyWindowInsetsListener(activity.rootView, (v, insets) -> {
            // Status bar hidden; system navigation bar always shown (1.1.4).
            // Top padding is ONLY the adjustable top safe area S (default auto
            // = max(displayCutout.top, top rounded corner) in dp, capped 120).
            // Left/right keep the cutout's safe area (landscape hole).
            // Bottom padding = max(ime.bottom, bottom safe area px, cutout.bottom);
            // the bottom safe area itself is at least the live nav bar height
            // (auto = max(nav bar, bottom rounded corners, bottom cutout)).
            Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            int navPx = nav.bottom;
            if (navPx <= 0) {
                // IME animation / moment of lost focus can report a 0 visible
                // inset even though this app never hides the navigation bar.
                navPx = insets.getInsetsIgnoringVisibility(
                        WindowInsetsCompat.Type.navigationBars()).bottom;
            }
            int roundedBottomPx = readBottomRoundedCornerPx(insets);
            float density = activity.getResources().getDisplayMetrics().density;
            insetLeftPx = cutout.left;
            insetRightPx = cutout.right;
            imeBottomPx = ime.bottom;
            cutoutBottomPx = cutout.bottom;
            navBarHeightPx = navPx;
            navBarMinDp = Math.min(BottomSafeAreaSettings.MAX_DP,
                    (int) Math.ceil(navPx / density));
            int bottomNeedPx = Math.max(navPx,
                    Math.max(roundedBottomPx, cutout.bottom));
            recommendedBottomSafeDp = BottomSafeAreaSettings.clamp(
                    (int) Math.ceil(bottomNeedPx / density));
            currentBottomSafeDp = bottomSafeAreaSettings.getEffectiveDp(
                    recommendedBottomSafeDp, navBarMinDp);
            recommendedTopSafeDp = computeRecommendedTopSafeAreaDp(insets, cutout.top);
            applyTopSafeArea(topSafeAreaSettings.getEffectiveDp(recommendedTopSafeDp));
            return insets;
        });
        ViewCompat.requestApplyInsets(activity.rootView);
    }

    /** Applies persisted settings before the first WindowInsets callback. */
    void applyInitialSettings() {
        // Apply the persisted settings immediately (manual values and a default
        // auto already work before the first WindowInsets callback arrives).
        applyTopSafeArea(topSafeAreaSettings.getEffectiveDp(recommendedTopSafeDp));
        applyBottomSafeArea(bottomSafeAreaSettings.getEffectiveDp(
                recommendedBottomSafeDp, navBarMinDp));
        if (activity.pulldownContainer != null) {
            activity.pulldownContainer.setTriggerZoneHeightDp(pulldownTriggerSettings.getHeightDp());
        }
    }

    /**
     * Hides only the status bar; the system navigation bar (gesture pill or
     * three-button keys) is deliberately kept visible at all times since
     * 1.1.4. Both bars use light icons because the window sits on the app's
     * dark #0B1730 background. Edge swipes can transiently reveal the status
     * bar; the navigation bar keeps handling Back / Home / Recents. The IME is
     * never hidden here.
     */
    void hideSystemBars() {
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller == null) {
            return;
        }
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.statusBars());
        controller.show(WindowInsetsCompat.Type.navigationBars());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
    }

    /** Dismisses any showing safe-area / trigger sheet during activity teardown. */
    void dismissSheets() {
        if (topSafeSheet != null) {
            topSafeSheet.dismiss();
            topSafeSheet = null;
        }
        if (bottomSafeSheet != null) {
            bottomSafeSheet.dismiss();
            bottomSafeSheet = null;
        }
        if (pulldownTriggerSheet != null) {
            pulldownTriggerSheet.dismiss();
            pulldownTriggerSheet = null;
        }
    }

    // ---------------------------------------------------------------------
    // Adjustable top safe area (1.1.0)
    // ---------------------------------------------------------------------

    /**
     * Auto recommendation in dp: the larger of displayCutout.top and the top
     * rounded-corner radius (API 31+), floored to dp and capped at 120dp. With
     * no info it is 0. The emulator reports cutout top 128px at density 2.625
     * -> 48dp and a 36dp corner, so the recommendation is 48dp.
     */
    private int computeRecommendedTopSafeAreaDp(WindowInsetsCompat insets, int cutoutTopPx) {
        int roundedPx = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                WindowInsets windowInsets = insets.toWindowInsets();
                if (windowInsets != null) {
                    RoundedCorner tl = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_TOP_LEFT);
                    RoundedCorner tr = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_TOP_RIGHT);
                    if (tl != null) {
                        roundedPx = Math.max(roundedPx, tl.getRadius());
                    }
                    if (tr != null) {
                        roundedPx = Math.max(roundedPx, tr.getRadius());
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "Unable to read top rounded corner insets", t);
            }
        }
        float density = activity.getResources().getDisplayMetrics().density;
        int dp = (int) Math.floor(Math.max(cutoutTopPx, roundedPx) / density);
        return TopSafeAreaSettings.clamp(dp);
    }

    /**
     * Applies the effective top safe area S: a solid #0B1730 pad above the
     * page. S is applied as root top padding (with the cutout left/right and
     * the IME bottom padding), so the WebView starts exactly at y=S and the page
     * height shrinks accordingly. S=0 restores top y=0.
     */
    private void applyTopSafeArea(int dp) {
        currentTopSafeDp = TopSafeAreaSettings.clamp(dp);
        applyRootInsetPadding();
        updatePulldownOpenGap();
    }

    private void applyRootInsetPadding() {
        if (activity.rootView == null) {
            return;
        }
        int topPx = Math.round(currentTopSafeDp
                * activity.getResources().getDisplayMetrics().density);
        bottomInsetPx = computeBottomInsetPx();
        activity.rootView.setPadding(insetLeftPx, topPx, insetRightPx, bottomInsetPx);
    }

    /**
     * Total bottom padding: IME wins when visible, otherwise the effective
     * bottom safe area (which already includes the system navigation bar), at
     * least any bottom cutout. The same px value pushes Snackbars up.
     */
    private int computeBottomInsetPx() {
        float density = activity.getResources().getDisplayMetrics().density;
        int safePx = Math.round(currentBottomSafeDp * density);
        return Math.max(imeBottomPx, Math.max(safePx, cutoutBottomPx));
    }

    /** Open gap = max(164dp, S + 116dp); page translation = gap - S. */
    private void updatePulldownOpenGap() {
        if (activity.pulldownContainer == null) {
            return;
        }
        int gapDp = Math.max(164, currentTopSafeDp + 116);
        int translateDp = Math.max(0, gapDp - currentTopSafeDp);
        activity.pulldownContainer.setOpenTranslatePx(
                translateDp * activity.getResources().getDisplayMetrics().density);
    }

    void showTopSafeAreaSheet() {
        if (!activity.isAlive()) {
            return;
        }
        if (topSafeSheet != null && topSafeSheet.isShowing()) {
            return;
        }
        topSafeSheet = new TopSafeAreaSheet(activity, topSafeAreaSettings, this);
        topSafeSheet.show();
    }

    @Override
    public int getRecommendedTopSafeAreaDp() {
        return recommendedTopSafeDp;
    }

    /** Called live by the sheet: apply immediately and persist. */
    @Override
    public void onTopSafeAreaChanged(int dp, boolean auto) {
        if (auto) {
            topSafeAreaSettings.setAuto(true);
        } else {
            topSafeAreaSettings.setAuto(false);
            topSafeAreaSettings.setManualDp(TopSafeAreaSettings.clamp(dp));
        }
        applyTopSafeArea(topSafeAreaSettings.getEffectiveDp(recommendedTopSafeDp));
    }

    @Override
    public void onTopSafeAreaSheetDismissed() {
        topSafeSheet = null;
    }

    // ---------------------------------------------------------------------
    // Adjustable bottom safe area + always-visible navigation bar (1.1.4)
    // ---------------------------------------------------------------------

    /** Bottom rounded corner radius in px (API 31+), or 0 when unavailable. */
    private int readBottomRoundedCornerPx(WindowInsetsCompat insets) {
        int roundedPx = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                WindowInsets windowInsets = insets.toWindowInsets();
                if (windowInsets != null) {
                    RoundedCorner bl = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_BOTTOM_LEFT);
                    RoundedCorner br = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_BOTTOM_RIGHT);
                    if (bl != null) {
                        roundedPx = Math.max(roundedPx, bl.getRadius());
                    }
                    if (br != null) {
                        roundedPx = Math.max(roundedPx, br.getRadius());
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "Unable to read bottom rounded corner insets", t);
            }
        }
        return roundedPx;
    }

    /**
     * Applies the effective bottom safe area S_b (dp). It is always at least
     * the live system navigation bar height, so the WebView page can never
     * extend underneath the visible gesture bar / three-button navigation.
     * Root bottom padding becomes max(ime.bottom, S_b px, cutout.bottom).
     * The pulldown open gap and top safe area are unchanged.
     */
    private void applyBottomSafeArea(int dp) {
        currentBottomSafeDp = Math.max(navBarMinDp,
                BottomSafeAreaSettings.clamp(dp));
        applyRootInsetPadding();
        if (activity.currentSnackbar != null && activity.currentSnackbar.isShown()) {
            activity.applySnackbarInsets(activity.currentSnackbar);
        }
    }

    void showBottomSafeAreaSheet() {
        if (!activity.isAlive()) {
            return;
        }
        if (bottomSafeSheet != null && bottomSafeSheet.isShowing()) {
            return;
        }
        bottomSafeSheet = new BottomSafeAreaSheet(activity, bottomSafeAreaSettings, this);
        bottomSafeSheet.show();
    }

    @Override
    public int getRecommendedBottomSafeAreaDp() {
        return recommendedBottomSafeDp;
    }

    @Override
    public int getNavigationBarMinDp() {
        return navBarMinDp;
    }

    @Override
    public boolean isThreeButtonNavigation() {
        try {
            int mode = Settings.Secure.getInt(activity.getContentResolver(), "navigation_mode", -1);
            if (mode >= 0) {
                // 0 = three-button, 1 = two-button (button-like), 2 = gesture.
                return mode != 2;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Unable to read navigation_mode", t);
        }
        return navBarMinDp >= 40;
    }

    /** Called live by the bottom sheet: apply immediately and persist. */
    @Override
    public void onBottomSafeAreaChanged(int dp, boolean auto) {
        if (auto) {
            bottomSafeAreaSettings.setAuto(true);
        } else {
            bottomSafeAreaSettings.setAuto(false);
            bottomSafeAreaSettings.setManualDp(BottomSafeAreaSettings.clamp(dp));
        }
        applyBottomSafeArea(bottomSafeAreaSettings.getEffectiveDp(
                recommendedBottomSafeDp, navBarMinDp));
    }

    @Override
    public void onBottomSafeAreaSheetDismissed() {
        bottomSafeSheet = null;
    }

    // ---------------------------------------------------------------------
    // Configurable top-edge pull-down trigger zone (1.1.4)
    // ---------------------------------------------------------------------

    void showPulldownTriggerSheet() {
        if (!activity.isAlive()) {
            return;
        }
        if (pulldownTriggerSheet != null && pulldownTriggerSheet.isShowing()) {
            return;
        }
        pulldownTriggerSheet = new PulldownTriggerSheet(
                activity, pulldownTriggerSettings, this);
        pulldownTriggerSheet.show();
    }

    /** Called live by the trigger sheet: apply immediately and persist. */
    @Override
    public void onPulldownTriggerChanged(int dp) {
        int value = PulldownTriggerSettings.clamp(dp);
        pulldownTriggerSettings.setHeightDp(value);
        if (activity.pulldownContainer != null) {
            activity.pulldownContainer.setTriggerZoneHeightDp(value);
        }
    }

    @Override
    public void onPulldownTriggerSheetDismissed() {
        pulldownTriggerSheet = null;
    }
}
