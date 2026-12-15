package com.smarted.simpledownloader.net;

import com.smarted.simpledownloader.util.DownloadLinks;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Download de um arquivo por HTTP, em Java puro (sem APIs do Android), para poder
 * ser testado em qualquer JVM.
 *
 *  - segue os redirecionamentos manualmente (inclusive entre hosts e http/https);
 *  - usa um User-Agent de navegador (alguns servidores rejeitam clientes desconhecidos);
 *  - nao ha limite de tamanho: o arquivo e baixado do inicio ao fim;
 *  - grava primeiro em ".part" e so renomeia para o nome final quando o arquivo
 *    chegou inteiro (tamanho conferido com o Content-Length).
 */
public final class HttpDownloader {

    /** User-Agent de navegador: evita bloqueios de servidores que exigem um cliente conhecido. */
    public static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    private static final int MAX_REDIRECTS = 10;
    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final long PROGRESS_STEP_BYTES = 64L * 1024L;

    public interface Progress {
        void onProgress(long downloaded, long total);
    }

    public interface Cancelled {
        boolean isCancelled();
    }

    private HttpDownloader() {
    }

    /**
     * Baixa a URL para o arquivo informado. Bloqueia ate terminar.
     *
     * @param target    arquivo final (o parcial fica em "&lt;nome&gt;.part")
     * @param progress  callback de progresso (pode ser nulo)
     * @param cancelled consulta de cancelamento (pode ser nula)
     * @throws DownloadException em qualquer falha (o arquivo parcial e apagado)
     */
    public static void download(String url, File target, Progress progress, Cancelled cancelled)
            throws DownloadException {
        if (url == null || url.trim().isEmpty()) {
            throw DownloadException.of(DownloadException.Kind.EMPTY, "", "link vazio");
        }
        String current = url.trim();
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw DownloadException.of(DownloadException.Kind.STORAGE, DownloadLinks.host(current),
                    "pasta indisponivel");
        }
        File temp = new File(parent, target.getName() + ".part");
        HttpURLConnection conn = null;
        try {
            int redirects = 0;
            int code;
            while (true) {
                checkCancelled(cancelled, current);
                conn = open(current);
                try {
                    code = conn.getResponseCode();
                } catch (IOException e) {
                    throw DownloadException.network(DownloadLinks.host(current), message(e), e);
                }
                if (!isRedirect(code)) {
                    break;
                }
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                conn = null;
                if (location == null || location.trim().isEmpty()) {
                    throw DownloadException.http(code, DownloadLinks.host(current));
                }
                if (++redirects > MAX_REDIRECTS) {
                    throw DownloadException.network(DownloadLinks.host(current), "muitos redirecionamentos", null);
                }
                try {
                    current = new URL(new URL(current), location.trim()).toString();
                } catch (IOException e) {
                    throw DownloadException.network(DownloadLinks.host(current), "redirecionamento invalido", e);
                }
            }

            String host = DownloadLinks.host(current);
            if (code != 200) {
                closeQuietly(conn);
                conn = null;
                throw DownloadException.http(code, host);
            }
            String type = conn.getContentType();
            if (type != null && type.toLowerCase(Locale.US).startsWith("text/html")) {
                closeQuietly(conn);
                conn = null;
                // Pagina de visualizacao (ex.: link do Dropbox com dl=0): nao e o arquivo.
                throw new DownloadException(DownloadException.Kind.NOT_APK, 200, host, "pagina HTML", null);
            }

            long total = contentLength(conn);
            long downloaded = 0L;
            InputStream in;
            try {
                in = conn.getInputStream();
            } catch (IOException e) {
                throw DownloadException.network(host, message(e), e);
            }
            FileOutputStream out;
            try {
                out = new FileOutputStream(temp);
            } catch (IOException e) {
                closeQuietly(in);
                throw new DownloadException(DownloadException.Kind.STORAGE, 0, host, message(e), e);
            }
            try {
                byte[] buffer = new byte[16384];
                long lastReported = 0L;
                int read;
                while (true) {
                    try {
                        read = in.read(buffer);
                    } catch (IOException e) {
                        throw DownloadException.network(host, message(e), e);
                    }
                    if (read == -1) {
                        break;
                    }
                    checkCancelled(cancelled, host);
                    try {
                        out.write(buffer, 0, read);
                    } catch (IOException e) {
                        throw new DownloadException(DownloadException.Kind.STORAGE, 0, host, message(e), e);
                    }
                    downloaded += read;
                    if (progress != null && downloaded - lastReported >= PROGRESS_STEP_BYTES) {
                        lastReported = downloaded;
                        progress.onProgress(downloaded, total);
                    }
                }
                try {
                    out.flush();
                } catch (IOException e) {
                    throw new DownloadException(DownloadException.Kind.STORAGE, 0, host, message(e), e);
                }
            } finally {
                closeQuietly(out);
                closeQuietly(in);
            }

            if (total > 0L && downloaded != total) {
                throw DownloadException.of(DownloadException.Kind.INCOMPLETE, host, "download incompleto");
            }
            if (downloaded <= 0L) {
                throw new DownloadException(DownloadException.Kind.NOT_APK, 200, host, "arquivo vazio", null);
            }
            if (target.exists() && !target.delete()) {
                throw DownloadException.of(DownloadException.Kind.STORAGE, host, "arquivo anterior protegido");
            }
            if (!temp.renameTo(target)) {
                throw DownloadException.of(DownloadException.Kind.STORAGE, host, "nao foi possivel salvar");
            }
            if (progress != null) {
                progress.onProgress(downloaded, total);
            }
        } catch (DownloadException e) {
            delete(temp);
            throw e;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static HttpURLConnection open(String url) throws DownloadException {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false); // os redirecionamentos sao tratados aqui
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "*/*");
            // Sem compressao: o Content-Length precisa ser o tamanho real do arquivo.
            conn.setRequestProperty("Accept-Encoding", "identity");
            return conn;
        } catch (IOException e) {
            throw DownloadException.network(DownloadLinks.host(url), message(e), e);
        } catch (ClassCastException e) {
            throw DownloadException.network(DownloadLinks.host(url), "protocolo nao suportado", e);
        }
    }

    private static boolean isRedirect(int code) {
        return code == 301 || code == 302 || code == 303 || code == 307 || code == 308;
    }

    private static long contentLength(HttpURLConnection conn) {
        String header = conn.getHeaderField("Content-Length");
        if (header != null) {
            try {
                return Long.parseLong(header.trim());
            } catch (NumberFormatException ignored) {
                // Cai para o metodo padrao.
            }
        }
        return conn.getContentLength();
    }

    private static void checkCancelled(Cancelled cancelled, String url) throws DownloadException {
        if (cancelled != null && cancelled.isCancelled()) {
            throw DownloadException.of(DownloadException.Kind.CANCELLED, DownloadLinks.host(url), "cancelado");
        }
    }

    private static String message(Throwable e) {
        String text = e.getMessage();
        return text == null || text.isEmpty() ? e.toString() : text;
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
                // Nada a fazer.
            }
        }
    }

    private static void closeQuietly(HttpURLConnection conn) {
        if (conn != null) {
            try {
                conn.getInputStream().close();
            } catch (Exception ignored) {
                // Nada a fazer.
            }
        }
    }

    private static void delete(File file) {
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
