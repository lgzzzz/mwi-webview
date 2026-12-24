package com.lgz.mwishell;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent settings for the adjustable bottom safe area (1.1.4).
 *
 * <p>The bottom safe area is the total dark padding below the game page,
 * including the always-visible system navigation bar. Auto mode (default)
 * follows {@code max(navigation bar height, bottom rounded corner radius,
 * bottom display cutout)}, rounded up to whole dp. Manual mode stores the
 * user's value in 0..120dp; the effective value is always clamped to at least
 * the live navigation bar height so the page can never slide underneath the
 * system navigation bar. Preferences are independent from the top safe area
 * ({@link TopSafeAreaSettings}).</p>
 */
public final class BottomSafeAreaSettings {

    public static final int MIN_DP = 0;
    public static final int MAX_DP = 120;

    private static final String PREFS = "mwi_bottom_safe_area";
    private static final String KEY_AUTO = "auto";
    private static final String KEY_MANUAL_DP = "manual_dp";

    private final SharedPreferences prefs;

    public BottomSafeAreaSettings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** True by default: follow the navigation bar / bottom rounded corners / cutout. */
    public boolean isAuto() {
        return prefs.getBoolean(KEY_AUTO, true);
    }

    public int getManualDp() {
        return clamp(prefs.getInt(KEY_MANUAL_DP, 0));
    }

    public void setAuto(boolean auto) {
        prefs.edit().putBoolean(KEY_AUTO, auto).apply();
    }

    public void setManualDp(int dp) {
        prefs.edit().putInt(KEY_MANUAL_DP, clamp(dp)).apply();
    }

    /**
     * Effective bottom safe area in dp. Never less than the current system
     * navigation bar height ({@code navBarMinDp}); when the navigation mode
     * changes (gesture <-> three-button) the minimum is re-applied live while
     * the stored manual value stays untouched.
     */
    public int getEffectiveDp(int recommendedDp, int navBarMinDp) {
        int min = clamp(navBarMinDp);
        int recommended = Math.max(min, clamp(recommendedDp));
        if (isAuto()) {
            return recommended;
        }
        return Math.max(min, getManualDp());
    }

    public static int clamp(int dp) {
        return Math.max(MIN_DP, Math.min(MAX_DP, dp));
    }
}
