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
 * O arquivo e salvo na pasta privada do app (nao exige permissao de armazenamento)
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
    private boolean finished;
    private int emptyQueries;

    public ApkDownloader(Context context, AppItem item, File target, Callback callback) {
        this.context = context.getApplicationContext();
        this.item = item;
        this.target = target;
        this.callback = callback;
    }

    /** Inicia o download. */
    public void start() {
        try {
            manager = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) {
                throw new IllegalStateException("DownloadManager indisponivel");
            }
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(item.apkUrl));
            request.setTitle(item.name);
            request.setDescription(context.getString(R.string.download_description, item.name));
            request.setMimeType(ApkFiles.MIME_APK);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, target.getName());
            request.setAllowedOverRoaming(true);
            downloadId = manager.enqueue(request);
            poll();
        } catch (Exception e) {
            startFallback();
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
                    if (target.isFile() && target.length() > 0L) {
                        finish(target);
                    } else {
                        fail(context.getString(R.string.install_missing));
                    }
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

    private void startFallback() {
        fallbackThread = new Thread(new Runnable() {
            @Override
            public void run() {
                downloadDirect();
            }
        }, "apk-download");
        fallbackThread.start();
    }

    private void downloadDirect() {
        HttpURLConnection conn = null;
        File temp = new File(target.getParentFile(), target.getName() + ".part");
        try {
            conn = (HttpURLConnection) new URL(item.apkUrl).openConnection();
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
            } finally {
                out.close();
                in.close();
            }
            if (!temp.renameTo(target)) {
                throw new IOException(context.getString(R.string.dm_error_storage));
            }
            postProgress(downloaded, total);
            finish(target);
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
    // Callbacks (sempre na thread principal)
    // ------------------------------------------------------------------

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
