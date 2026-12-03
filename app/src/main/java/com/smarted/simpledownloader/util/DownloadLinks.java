package com.smarted.simpledownloader.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Normaliza links de download para que funcionem com link direto.
 *
 * Dropbox: links de compartilhamento terminam com dl=0 (pagina de visualizacao).
 * O download direto exige dl=1; por isso o parametro e trocado automaticamente,
 * tanto para links com dl=0 quanto para links com dl=1 (ou sem o parametro).
 *
 * Como alguns servidores do Dropbox respondem erro a Depending da combinacao de
 * parametros, {@link #variants(String)} devolve varias formas do mesmo link para
 * o download tentar em ordem ate uma funcionar.
 *
 * Links de outros servidores sao usados como foram informados.
 */
public final class DownloadLinks {

    /** Host do Dropbox que entrega o arquivo direto, sem pagina intermediaria. */
    private static final String DROPBOX_DIRECT_HOST = "dl.dropboxusercontent.com";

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
        if (isDropbox(host(url))) {
            return withQueryParam(url, "dl", "1");
        }
        return url;
    }

    /**
     * URLs a tentar, em ordem de preferencia.
     *
     * Para o Dropbox a primeira e o host direto (dl.dropboxusercontent.com), que
     * entrega o arquivo sem redirecionamento; depois vem o link normalizado
     * (www.dropbox.com, dl=1) e as demais formas (sem o parametro st e com raw=1).
     * Para os outros servidores a lista tem apenas o link informado.
     */
    public static List<String> variants(String raw) {
        List<String> out = new ArrayList<>();
        String url = normalize(raw);
        if (url.isEmpty()) {
            return out;
        }
        if (!isDropbox(host(url))) {
            add(out, url);
            return out;
        }

        String direct = withHost(url, DROPBOX_DIRECT_HOST);
        add(out, direct);
        add(out, url);
        add(out, withoutQueryParam(direct, "st"));
        add(out, withoutQueryParam(url, "st"));
        add(out, withQueryParam(withoutQueryParam(url, "dl"), "raw", "1"));
        add(out, withQueryParam(withoutQueryParam(direct, "dl"), "raw", "1"));
        return out;
    }

    /** Host (minusculo, sem porta) de uma URL; string vazia se nao for uma URL absoluta. */
    public static String host(String url) {
        if (url == null) {
            return "";
        }
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return "";
        }
        int authorityStart = scheme + 3;
        int pathStart = url.indexOf('/', authorityStart);
        int queryStart = url.indexOf('?', authorityStart);
        int fragmentStart = url.indexOf('#', authorityStart);
        int authorityEnd = url.length();
        if (pathStart >= 0) {
            authorityEnd = pathStart;
        } else if (queryStart >= 0) {
            authorityEnd = queryStart;
        } else if (fragmentStart >= 0) {
            authorityEnd = fragmentStart;
        }
        String authority = url.substring(authorityStart, authorityEnd).toLowerCase(Locale.US);
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            authority = authority.substring(at + 1);
        }
        int port = authority.indexOf(':');
        if (port >= 0) {
            authority = authority.substring(0, port);
        }
        return authority;
    }

    private static boolean isDropbox(String host) {
        return host.equals("dropbox.com") || host.endsWith(".dropbox.com");
    }

    private static void add(List<String> list, String url) {
        if (url != null && !url.isEmpty() && !list.contains(url)) {
            list.add(url);
        }
    }

    /** Troca o host da URL (mantem caminho, query e fragmento). */
    static String withHost(String url, String newHost) {
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return url;
        }
        int authorityStart = scheme + 3;
        int pathStart = url.indexOf('/', authorityStart);
        int queryStart = url.indexOf('?', authorityStart);
        int authorityEnd = pathStart >= 0 ? pathStart : (queryStart >= 0 ? queryStart : url.length());
        return url.substring(0, authorityStart) + newHost + url.substring(authorityEnd);
    }

    /** Remove um parametro da query string (se existir). */
    static String withoutQueryParam(String url, String key) {
        int fragment = url.indexOf('#');
        String suffix = "";
        if (fragment >= 0) {
            suffix = url.substring(fragment);
            url = url.substring(0, fragment);
        }
        int question = url.indexOf('?');
        if (question < 0) {
            return url + suffix;
        }
        String base = url.substring(0, question);
        String[] parts = url.substring(question + 1).split("&", -1);
        StringBuilder query = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            int equals = part.indexOf('=');
            String name = equals < 0 ? part : part.substring(0, equals);
            if (name.equalsIgnoreCase(key)) {
                continue;
            }
            if (query.length() > 0) {
                query.append('&');
            }
            query.append(part);
        }
        if (query.length() == 0) {
            return base + suffix;
        }
        return base + "?" + query + suffix;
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
