package com.smarted.simpledownloader.install;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import com.smarted.simpledownloader.R;

import java.io.File;

/**
 * Abre o instalador de pacotes do sistema para um APK baixado.
 *
 * No Android 8.0+ e preciso autorizar "Instalar apps desconhecidos" para o app;
 * nesse caso a tela de permissao e aberta e a instalacao continua ao voltar.
 */
public final class ApkInstaller {

    public static final int REQUEST_INSTALL_PERMISSION = 4801;

    private static File pending;

    private ApkInstaller() {
    }

    /** Inicia a instalacao (ou pede a permissao necessaria antes). */
    public static void install(Activity activity, File apk) {
        if (apk == null || !apk.isFile()) {
            toast(activity, activity.getString(R.string.install_missing));
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            pending = apk;
            Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            try {
                activity.startActivityForResult(settings, REQUEST_INSTALL_PERMISSION);
                return;
            } catch (ActivityNotFoundException e) {
                pending = null;
                // Sem tela de permissao: tenta instalar mesmo assim.
            }
        }
        launch(activity, apk);
    }

    /**
     * Continua uma instalacao que ficou pendente da permissao.
     * Chamar em onResume e em onActivityResult.
     */
    public static void onResume(Activity activity) {
        File apk = pending;
        if (apk == null) {
            return;
        }
        pending = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            toast(activity, activity.getString(R.string.install_permission_denied));
            return;
        }
        launch(activity, apk);
    }

    private static void launch(Activity activity, File apk) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(ApkContentProvider.uriFor(activity, apk), ApkFiles.MIME_APK);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            toast(activity, activity.getString(R.string.install_no_installer));
        }
    }

    private static void toast(Activity activity, String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}
