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
import java.util.List;

/**
 * Download do APK com barra de progresso.
 *
 *  1) Caminho principal: DownloadManager do Android (continua em segundo plano e
 *     aparece na barra de notificacoes);
 *  2) Se o DownloadManager falhar (erro de rede, codigo HTTP como 400/403, arquivo
 *     que nao e APK etc.), o app baixa o arquivo por conta propria, tentando cada
 *     forma do link (ver util.DownloadLinks) ate uma entregar um APK valido.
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
    private static final int MAX_EMPTY_QUERIES = 25;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AppItem item;
    private final File target;
    private final Callback callback;
    private final List<String> urls;

    private DownloadManager manager;
    private long downloadId = -1L;
    private Thread directThread;
    private volatile boolean cancelled;
    private volatile boolean finished;
    private boolean directStarted;
    private int emptyQueries;

    public ApkDownloader(Context context, AppItem item, File target, Callback callback) {
        this.context = context.getApplicationContext();
        this.item = item;
        this.target = target;
        this.callback = callback;
        this.urls = DownloadLinks.variants(item.apkUrl);
    }

    /** Inicia o download. */
    public void start() {
        if (urls.isEmpty()) {
            fail(context.getString(R.string.download_invalid_link));
            return;
        }
        startWithManager(urls.get(0));
    }

    /** Cancela o download e remove o arquivo parcial. */
    public void cancel() {
        if (finished || cancelled) {
            return;
        }
        cancelled = true;
        removeManagerDownload();
        if (directThread != null) {
            directThread.interrupt();
        }
        delete(target);
    }

    // ------------------------------------------------------------------
    // DownloadManager
    // ------------------------------------------------------------------

    private void startWithManager(String url) {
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
            // User-Agent de navegador: alguns servidores (ex.: Dropbox) rejeitam clientes desconhecidos.
            request.addRequestHeader("User-Agent", HttpDownloader.USER_AGENT);
            downloadId = manager.enqueue(request);
            poll();
        } catch (Exception e) {
            startDirect();
        }
    }

    private void poll() {
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                pollOnce();
            }
        }, POLL_INTERVAL_MS);
    }

    private void pollOnce() {
        if (finished || cancelled || directStarted) {
            return;
        }
        Cursor cursor = null;
        try {
            cursor = manager.query(new DownloadManager.Query().setFilterById(downloadId));
            if (cursor == null || !cursor.moveToFirst()) {
                // O DownloadManager ainda nao registrou o download (ou ele sumiu).
                if (++emptyQueries > MAX_EMPTY_QUERIES) {
                    startDirect();
                    return;
                }
            } else {
                emptyQueries = 0;
                int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    // Download terminado: so conclui se o arquivo estiver inteiro e for um APK.
                    if (isCompleteApk(target, total)) {
                        finish(target);
                    } else {
                        delete(target);
                        startDirect();
                    }
                    return;
                }
                if (status == DownloadManager.STATUS_FAILED) {
                    startDirect();
                    return;
                }
                callback.onProgress(downloaded, total);
            }
        } catch (Exception e) {
            startDirect();
            return;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        poll();
    }

    private void removeManagerDownload() {
        if (manager != null && downloadId >= 0L) {
            try {
                manager.remove(downloadId);
            } catch (Exception ignored) {
                // Ja foi removido ou falhou: nada a fazer.
            }
            downloadId = -1L;
        }
    }

    // ------------------------------------------------------------------
    // Download proprio (fallback): tenta cada forma do link ate obter um APK
    // ------------------------------------------------------------------

    private void startDirect() {
        if (directStarted || finished || cancelled) {
            return;
        }
        directStarted = true;
        removeManagerDownload();
        directThread = new Thread(new Runnable() {
            @Override
            public void run() {
                DownloadEngine.run(urls, target, new DownloadEngine.Cancelled() {
                    @Override
                    public boolean isCancelled() {
                        return cancelled;
                    }
                }, new DownloadEngine.Callback() {
                    @Override
                    public void onProgress(long downloaded, long total) {
                        postProgress(downloaded, total);
                    }

                    @Override
                    public void onFinished(File apk) {
                        finish(apk);
                    }

                    @Override
                    public void onError(DownloadException error) {
                        if (error.kind == DownloadException.Kind.CANCELLED) {
                            return;
                        }
                        fail(messageFor(error));
                    }
                });
            }
        }, "apk-download");
        directThread.start();
    }

    private String messageFor(DownloadException error) {
        switch (error.kind) {
            case HTTP:
                return context.getString(R.string.download_http_error, error.httpCode, error.host);
            case NETWORK:
                return context.getString(R.string.download_network_error, error.host);
            case INCOMPLETE:
                return context.getString(R.string.download_incomplete);
            case NOT_APK:
                return context.getString(R.string.download_not_apk);
            case STORAGE:
                return context.getString(R.string.dm_error_storage);
            default:
                return context.getString(R.string.download_invalid_link);
        }
    }

    // ------------------------------------------------------------------
    // Conclusao e callbacks (sempre na thread principal)
    // ------------------------------------------------------------------

    /** true se o arquivo existe, tem o tamanho esperado e e um APK de verdade. */
    private static boolean isCompleteApk(File apk, long expectedSize) {
        if (!apk.isFile() || apk.length() <= 0L) {
            return false;
        }
        if (expectedSize > 0L && apk.length() < expectedSize) {
            return false;
        }
        return ApkFiles.isValidApk(apk);
    }

    private static void delete(File file) {
        if (file != null && file.exists()) {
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
