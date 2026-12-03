package com.smarted.simpledownloader.util;

import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

/** Deteccao do tipo de aparelho (celular/tablet x Android TV, Fire TV Stick, TV Box). */
public final class Device {

    private Device() {
    }

    /** true em Android TV, Fire TV e TV Box (aparelhos navegados por controle remoto). */
    public static boolean isTelevision(Context context) {
        UiModeManager uiMode = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        if (uiMode != null && uiMode.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true;
        }
        PackageManager pm = context.getPackageManager();
        if (pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            return true;
        }
        if (!pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) {
            return true;
        }
        Configuration config = context.getResources().getConfiguration();
        return config.navigation == Configuration.NAVIGATION_DPAD
                && config.keyboard == Configuration.KEYBOARD_NOKEYS;
    }
}
