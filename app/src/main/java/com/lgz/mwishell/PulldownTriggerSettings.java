package com.lgz.mwishell;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent height of the top-edge pull-down trigger zone (1.1.4).
 *
 * <p>The zone is full width and starts at the top of the game page (below any
 * top safe area), i.e. at y=0 of {@link PulldownContainer}. Only when the page
 * is at its top and ACTION_DOWN lands inside this zone may a downward drag
 * open the action area. Default is 96dp; range 24-240dp. These preferences
 * are independent from the top / bottom safe-area settings.</p>
 */
public final class PulldownTriggerSettings {

    public static final int MIN_DP = 24;
    public static final int MAX_DP = 240;
    public static final int DEFAULT_DP = 96;

    private static final String PREFS = "mwi_pulldown_trigger";
    private static final String KEY_HEIGHT_DP = "height_dp";

    private final SharedPreferences prefs;

    public PulldownTriggerSettings(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public int getHeightDp() {
        return clamp(prefs.getInt(KEY_HEIGHT_DP, DEFAULT_DP));
    }

    public void setHeightDp(int dp) {
        prefs.edit().putInt(KEY_HEIGHT_DP, clamp(dp)).apply();
    }

    public static int clamp(int dp) {
        return Math.max(MIN_DP, Math.min(MAX_DP, dp));
    }
}
