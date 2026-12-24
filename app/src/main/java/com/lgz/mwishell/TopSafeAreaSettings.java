package com.lgz.mwishell;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent settings for the adjustable top safe area (1.1.0).
 *
 * <p>The setting is either in auto mode (default, value = recommended from the
 * current display cutout / rounded corners) or a manual value between 0 and
 * 120dp. Every change is applied immediately by the activity and stored here
 * synchronously so rotation, process recreation and the next launch keep it.</p>
 */
public final class TopSafeAreaSettings {

    public static final int MIN_DP = 0;
    public static final int MAX_DP = 120;

    private static final String PREFS = "mwi_top_safe_area";
    private static final String KEY_AUTO = "auto";
    private static final String KEY_MANUAL_DP = "manual_dp";

    private final SharedPreferences prefs;

    public TopSafeAreaSettings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** True by default: follow the display's rounded corners / cutout. */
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

    /** Effective top padding in dp for the given auto recommendation. */
    public int getEffectiveDp(int recommendedDp) {
        return isAuto() ? clamp(recommendedDp) : getManualDp();
    }

    public static int clamp(int dp) {
        return Math.max(MIN_DP, Math.min(MAX_DP, dp));
    }
}
