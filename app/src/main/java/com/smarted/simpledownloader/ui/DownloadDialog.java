package com.smarted.simpledownloader.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.smarted.simpledownloader.R;
import com.smarted.simpledownloader.install.ApkFiles;
import com.smarted.simpledownloader.install.ApkInstaller;
import com.smarted.simpledownloader.model.AppItem;
import com.smarted.simpledownloader.net.ApkDownloader;
import com.smarted.simpledownloader.net.NetworkUtils;
import com.smarted.simpledownloader.util.Format;

import java.io.File;
import java.util.Locale;

/**
 * Fluxo de download de um app:
 *  1) se o APK ja foi baixado, oferece instalar ou baixar de novo;
 *  2) caso contrario, baixa com barra de progresso (DownloadManager) e abre o instalador.
 */
public final class DownloadDialog {

    private DownloadDialog() {
    }

    public static void show(final Activity activity, final AppItem item) {
        final File target = ApkFiles.fileFor(activity, item);

        if (ApkFiles.isValidApk(target)) {
            TextView message = new TextView(activity);
            message.setText(R.string.apk_already_downloaded);
            message.setTextColor(activity.getResources().getColor(R.color.text_muted));
            message.setTextSize(15f);

            final Dialog dialog = Dialogs.create(activity, message, R.string.download_title);
            Dialogs.bind(dialog, R.string.install_now, new Dialogs.Action() {
                @Override
                public void run() {
                    dialog.dismiss();
                    ApkInstaller.install(activity, target);
                }
            }, R.string.cancel, null);
            Dialogs.tertiary(dialog, R.string.download_again, new Dialogs.Action() {
                @Override
                public void run() {
                    dialog.dismiss();
                    //noinspection ResultOfMethodCallIgnored
                    target.delete();
                    begin(activity, item, target);
                }
            });
            Dialogs.wireFocus(dialog, R.id.btn_secondary);
            Dialogs.show(dialog);
            return;
        }

        // Arquivo inexistente ou invalido (download interrompido, pagina HTML etc.):
        // apaga o resto e baixa de novo.
        if (target.exists()) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
        }
        begin(activity, item, target);
    }

    private static void begin(final Activity activity, AppItem item, final File target) {
        if (!NetworkUtils.isOnline(activity)) {
            Toast.makeText(activity, R.string.error_no_internet, Toast.LENGTH_LONG).show();
            return;
        }

        View content = LayoutInflater.from(activity).inflate(R.layout.dialog_download, null);
        Fonts.apply(content);
        ((TextView) content.findViewById(R.id.download_name)).setText(item.name);
        final ProgressBar bar = content.findViewById(R.id.download_progress);
        final TextView percent = content.findViewById(R.id.download_percent);

        final Dialog dialog = Dialogs.create(activity, content, R.string.download_title);
        final ApkDownloader downloader = new ApkDownloader(activity, item, target, new ApkDownloader.Callback() {
            @Override
            public void onProgress(long downloaded, long total) {
                if (total > 0L) {
                    bar.setIndeterminate(false);
                    bar.setProgress((int) (downloaded * 100L / total));
                    percent.setText(String.format(Locale.getDefault(), "%d%% · %s / %s",
                            downloaded * 100L / total, Format.bytes(downloaded), Format.bytes(total)));
                } else {
                    bar.setIndeterminate(true);
                    percent.setText(Format.bytes(downloaded));
                }
            }

            @Override
            public void onFinished(File apk) {
                dialog.dismiss();
                ApkInstaller.install(activity, apk);
            }

            @Override
            public void onError(String message) {
                dialog.dismiss();
                Toast.makeText(activity, activity.getString(R.string.download_failed, message), Toast.LENGTH_LONG).show();
            }
        });

        Dialogs.bind(dialog, 0, null, R.string.download_cancel, new Dialogs.Action() {
            @Override
            public void run() {
                downloader.cancel();
                dialog.dismiss();
            }
        });
        Dialogs.wireFocus(dialog, R.id.btn_secondary);
        dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(DialogInterface d) {
                downloader.cancel(); // Botao Voltar do controle remoto.
            }
        });
        Dialogs.show(dialog);
        downloader.start();
    }
}
