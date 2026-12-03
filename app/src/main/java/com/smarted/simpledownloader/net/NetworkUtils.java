package com.smarted.simpledownloader.net;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

/** Verificacao simples de conectividade. */
public final class NetworkUtils {

    private NetworkUtils() {
    }

    public static boolean isOnline(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) {
            return true;
        }
        NetworkInfo info = manager.getActiveNetworkInfo();
        return info != null && info.isConnected();
    }
}
