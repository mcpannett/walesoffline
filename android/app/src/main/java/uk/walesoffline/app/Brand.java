package uk.walesoffline.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/**
 * The app's name (WalesOffline or CymruAll-lein) and logo (W or C), as the reader chose them.
 * Android shows whichever of the four launcher entries in the manifest is switched on.
 */
class Brand {
    static final String OLD = "WalesOffline", WELSH = "CymruAll-lein";
    // The first one has the name the app's only launcher entry had up to version 2.7, so updating keeps home screen icons.
    private static final String[] ENTRY = {"MainActivity", "WalesC", "CymruW", "CymruC"};

    private static SharedPreferences saved(Context c) { return c.getSharedPreferences("brand", 0); }
    static boolean welshName(Context c) { return saved(c).getBoolean("name", false); }
    static boolean welshLogo(Context c) { return saved(c).getBoolean("logo", false); }
    static String name(Context c) { return welshName(c) ? WELSH : OLD; }

    /** Saves the choice, and says whether it is a new one. */
    static boolean set(Context c, boolean name, boolean logo) {
        if (name == welshName(c) && logo == welshLogo(c)) return false;
        saved(c).edit().putBoolean("name", name).putBoolean("logo", logo).apply();
        return true;
    }

    /** Switches the launcher entry. Android closes an app that was opened from the entry that goes off: see NewsActivity.brand. */
    static void show(Context c) {
        int on = (welshName(c) ? 2 : 0) + (welshLogo(c) ? 1 : 0);
        PackageManager p = c.getPackageManager();
        // The new entry goes on before the old one goes off, so there is always one.
        p.setComponentEnabledSetting(entry(c, on), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        for (int i = 0; i < ENTRY.length; i++)
            if (i != on) p.setComponentEnabledSetting(entry(c, i), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
    }

    private static ComponentName entry(Context c, int i) { return new ComponentName(c.getPackageName(), "uk.walesoffline.app." + ENTRY[i]); }
}
