package com.smarted.simpledownloader.net;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import com.smarted.simpledownloader.R;
import com.smarted.simpledownloader.install.ApkFiles;
import com.smarted.simpledownloader.model.AppItem;
import com.smarted.simpledownloader.util.DownloadLinks;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Download do APK com barra de progresso.
 *
 *  - Caminho principal: DownloadManager do Android (continua em segundo plano e
 *    aparece na barra de notificacoes);
 *  - Alternativa: download proprio com HttpURLConnection, usado quando o aparelho
 *    nao tem DownloadManager disponivel (algumas TV Boxes).
 *
 * Nao ha limite de tamanho: o arquivo e baixado ate o fim, do inicio ao fim.
 * A instalacao so e disparada depois que o download termina e o arquivo e validado
 * (tamanho esperado + APK de verdade). O arquivo e salvo na pasta privada do app
 * e entregue ao instalador por install.ApkContentProvider.
 */
public final class ApkDownloader {

    public interface Callback {
        void onProgress(long downloaded, long total);

        void onFinished(File apk);

        void onError(String message);
    }

    private static final long POLL_INTERVAL_MS = 400L;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AppItem item;
    private final File target;
    private final Callback callback;

    private DownloadManager manager;
    private long downloadId = -1L;
    private Thread fallbackThread;
    private volatile boolean cancelled;
    private volatile boolean finished;
    private int emptyQueries;

    public ApkDownloader(Context context, AppItem item, File target, Callback callback) {
        this.context = context.getApplicationContext();
        this.item = item;
        this.target = target;
        this.callback = callback;
    }

    /** Inicia o download. */
    public void start() {
        String url = DownloadLinks.normalize(item.apkUrl);
        try {
            manager = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) {
                throw new IllegalStateException("DownloadManager indisponivel");
            }
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle(item.name);
            request.setDescription(context.getString(R.string.download_description, item.name));
            request.setMimeType(ApkFiles.MIME_APK);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, target.getName());
            request.setAllowedOverRoaming(true);
            downloadId = manager.enqueue(request);
            poll();
        } catch (Exception e) {
            startFallback(url);
        }
    }

    /** Cancela o download e remove o arquivo parcial. */
    public void cancel() {
        if (finished || cancelled) {
            return;
        }
        cancelled = true;
        if (manager != null && downloadId >= 0L) {
            try {
                manager.remove(downloadId);
            } catch (Exception ignored) {
                // Ja foi removido ou falhou: nada a fazer.
            }
        }
        if (fallbackThread != null) {
            fallbackThread.interrupt();
        }
    }

    // ------------------------------------------------------------------
    // DownloadManager
    // ------------------------------------------------------------------

    private void poll() {
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                pollOnce();
            }
        }, POLL_INTERVAL_MS);
    }

    private void pollOnce() {
        if (finished || cancelled) {
            return;
        }
        Cursor cursor = null;
        try {
            cursor = manager.query(new DownloadManager.Query().setFilterById(downloadId));
            if (cursor == null || !cursor.moveToFirst()) {
                // O DownloadManager ainda nao registrou o download (ou ele sumiu).
                if (++emptyQueries > 25) {
                    fail(context.getString(R.string.dm_error_network));
                    return;
                }
            } else {
                emptyQueries = 0;
                int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    // Download terminado: so conclui depois de validar o arquivo.
                    complete(target, total);
                    return;
                }
                if (status == DownloadManager.STATUS_FAILED) {
                    int reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    fail(reasonToMessage(reason));
                    return;
                }
                callback.onProgress(downloaded, total);
            }
        } catch (Exception e) {
            fail(e.getMessage() == null ? e.toString() : e.getMessage());
            return;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        poll();
    }

    private String reasonToMessage(int reason) {
        switch (reason) {
            case DownloadManager.ERROR_INSUFFICIENT_SPACE:
                return context.getString(R.string.dm_error_space);
            case DownloadManager.ERROR_DEVICE_NOT_FOUND:
            case DownloadManager.ERROR_FILE_ERROR:
            case DownloadManager.ERROR_FILE_ALREADY_EXISTS:
                return context.getString(R.string.dm_error_storage);
            case DownloadManager.ERROR_HTTP_DATA_ERROR:
            case DownloadManager.ERROR_TOO_MANY_REDIRECTS:
            case DownloadManager.ERROR_UNHANDLED_HTTP_CODE:
            case DownloadManager.ERROR_CANNOT_RESUME:
                return context.getString(R.string.dm_error_network);
            default:
                return context.getString(R.string.dm_error_code, reason);
        }
    }

    // ------------------------------------------------------------------
    // Alternativa sem DownloadManager
    // ------------------------------------------------------------------

    private void startFallback(final String url) {
        fallbackThread = new Thread(new Runnable() {
            @Override
            public void run() {
                downloadDirect(url);
            }
        }, "apk-download");
        fallbackThread.start();
    }

    private void downloadDirect(String url) {
        HttpURLConnection conn = null;
        File temp = new File(target.getParentFile(), target.getName() + ".part");
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            long total = conn.getContentLength();
            InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(temp);
            long downloaded = 0L;
            long lastReported = 0L;
            try {
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (cancelled) {
                        return;
                    }
                    out.write(buffer, 0, read);
                    downloaded += read;
                    if (downloaded - lastReported >= 65536L) {
                        lastReported = downloaded;
                        postProgress(downloaded, total);
                    }
                }
                out.flush();
            } finally {
                out.close();
                in.close();
            }
            // O arquivo so e aceito se tiver chegado inteiro ao fim.
            if (total > 0L && downloaded < total) {
                throw new IOException(context.getString(R.string.download_incomplete));
            }
            if (!temp.renameTo(target)) {
                throw new IOException(context.getString(R.string.dm_error_storage));
            }
            postProgress(downloaded, total);
            complete(target, total);
        } catch (Exception e) {
            if (!cancelled) {
                fail(e.getMessage() == null ? e.toString() : e.getMessage());
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
            if (temp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
        }
    }

    // ------------------------------------------------------------------
    // Conclusao e callbacks (sempre na thread principal)
    // ------------------------------------------------------------------

    /**
     * Verifica se o arquivo baixado esta inteiro e e um APK de verdade.
     * So entao libera a instalacao; caso contrario, apaga o arquivo e informa o erro.
     *
     * @param expectedSize tamanho informado pelo servidor (0 ou negativo se desconhecido)
     */
    private void complete(File apk, long expectedSize) {
        if (!apk.isFile() || apk.length() <= 0L) {
            fail(context.getString(R.string.install_missing));
            return;
        }
        if (expectedSize > 0L && apk.length() < expectedSize) {
            delete(apk);
            fail(context.getString(R.string.download_incomplete));
            return;
        }
        if (!ApkFiles.isValidApk(apk)) {
            delete(apk);
            fail(context.getString(R.string.download_not_apk));
            return;
        }
        finish(apk);
    }

    private static void delete(File file) {
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private void postProgress(final long downloaded, final long total) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!finished && !cancelled) {
                    callback.onProgress(downloaded, total);
                }
            }
        });
    }

    private void finish(final File apk) {
        if (finished) {
            return;
        }
        finished = true;
        main.post(new Runnable() {
            @Override
            public void run() {
                callback.onFinished(apk);
            }
        });
    }

    private void fail(final String message) {
        if (finished) {
            return;
        }
        finished = true;
        main.post(new Runnable() {
            @Override
            public void run() {
                callback.onError(message);
            }
        });
    }
}
