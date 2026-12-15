package com.smarted.simpledownloader.net;

import com.smarted.simpledownloader.install.ApkFiles;
import com.smarted.simpledownloader.util.DownloadLinks;

import java.io.File;
import java.util.List;

/**
 * Baixa um APK tentando cada URL da lista na ordem, ate uma delas entregar um
 * arquivo valido. Java puro (sem APIs do Android): pode ser testado em qualquer JVM.
 *
 * Um arquivo so e aceito quando termina de baixar (tamanho conferido) e passa na
 * validacao de APK ({@link ApkFiles#isValidApk}). Qualquer tentativa que falhe
 * apaga o arquivo parcial e passa para a proxima URL.
 *
 * O metodo bloqueia ate terminar; chame-o fora da thread principal.
 */
public final class DownloadEngine {

    public interface Callback {
        void onProgress(long downloaded, long total);

        void onFinished(File apk);

        void onError(DownloadException error);
    }

    public interface Cancelled {
        boolean isCancelled();
    }

    private DownloadEngine() {
    }

    /**
     * Tenta cada URL em ordem. Ao terminar com sucesso chama {@code onFinished} e
     * devolve; se todas falharem chama {@code onError} com o erro da primeira
     * tentativa (o mais representativo: o link principal).
     */
    public static void run(List<String> urls, File target, Cancelled cancelled, Callback callback) {
        DownloadException first = null;
        if (urls != null) {
            for (String url : urls) {
                if (isCancelled(cancelled)) {
                    callback.onError(DownloadException.of(DownloadException.Kind.CANCELLED, "", "cancelado"));
                    return;
                }
                String host = DownloadLinks.host(url);
                try {
                    HttpDownloader.download(url, target, new HttpDownloader.Progress() {
                        @Override
                        public void onProgress(long downloaded, long total) {
                            callback.onProgress(downloaded, total);
                        }
                    }, new HttpDownloader.Cancelled() {
                        @Override
                        public boolean isCancelled() {
                            return DownloadEngine.isCancelled(cancelled);
                        }
                    });
                    if (!ApkFiles.isValidApk(target)) {
                        throw new DownloadException(DownloadException.Kind.NOT_APK, 200, host,
                                "nao e um APK", null);
                    }
                    callback.onFinished(target);
                    return;
                } catch (DownloadException e) {
                    delete(target);
                    if (first == null) {
                        first = e;
                    }
                    if (e.kind == DownloadException.Kind.CANCELLED) {
                        break;
                    }
                }
            }
        }
        callback.onError(first != null ? first
                : DownloadException.of(DownloadException.Kind.EMPTY, "", "link vazio"));
    }

    private static boolean isCancelled(Cancelled cancelled) {
        return cancelled != null && cancelled.isCancelled();
    }

    private static void delete(File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
