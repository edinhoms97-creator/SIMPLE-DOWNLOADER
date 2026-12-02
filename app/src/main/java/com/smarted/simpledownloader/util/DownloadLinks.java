package com.smarted.simpledownloader.util;

import java.util.Locale;

/**
 * Normaliza links de download para que funcionem com link direto.
 *
 * Dropbox: links de compartilhamento terminam com dl=0 (pagina de visualizacao).
 * O download direto exige dl=1; por isso o parametro e trocado automaticamente,
 * tanto para links com dl=0 quanto para links com dl=1 (ou sem o parametro).
 *
 * Links de outros servidores sao usados como foram informados.
 */
public final class DownloadLinks {

    private DownloadLinks() {
    }

    /** Devolve a URL pronta para download. */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String url = raw.trim();
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return url;
        }
        int authorityStart = scheme + 3;
        int pathStart = url.indexOf('/', authorityStart);
        int queryStart = url.indexOf('?', authorityStart);
        int authorityEnd = pathStart >= 0 ? pathStart : (queryStart >= 0 ? queryStart : url.length());
        String host = url.substring(authorityStart, authorityEnd).toLowerCase(Locale.US);
        int port = host.indexOf(':');
        if (port >= 0) {
            host = host.substring(0, port);
        }

        if (isDropbox(host)) {
            return withQueryParam(url, "dl", "1");
        }
        return url;
    }

    private static boolean isDropbox(String host) {
        return host.equals("dropbox.com") || host.endsWith(".dropbox.com");
    }

    /** Troca o valor de um parametro da query string (ou adiciona se nao existir). */
    static String withQueryParam(String url, String key, String value) {
        int fragment = url.indexOf('#');
        String suffix = "";
        if (fragment >= 0) {
            suffix = url.substring(fragment);
            url = url.substring(0, fragment);
        }

        int question = url.indexOf('?');
        if (question < 0) {
            return url + "?" + key + "=" + value + suffix;
        }

        String base = url.substring(0, question);
        String[] parts = url.substring(question + 1).split("&", -1);
        StringBuilder query = new StringBuilder();
        boolean replaced = false;
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (query.length() > 0) {
                query.append('&');
            }
            int equals = part.indexOf('=');
            String name = equals < 0 ? part : part.substring(0, equals);
            if (name.equalsIgnoreCase(key)) {
                query.append(key).append('=').append(value);
                replaced = true;
            } else {
                query.append(part);
            }
        }
        if (!replaced) {
            if (query.length() > 0) {
                query.append('&');
            }
            query.append(key).append('=').append(value);
        }
        return base + "?" + query + suffix;
    }
}
