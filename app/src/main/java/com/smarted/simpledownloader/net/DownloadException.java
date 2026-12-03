package com.smarted.simpledownloader.net;

import java.io.IOException;

/**
 * Falha de download, com o tipo do erro, o codigo HTTP (quando houver) e o host
 * que respondeu, para que a interface mostre uma mensagem util.
 */
public final class DownloadException extends IOException {

    public enum Kind {
        /** O servidor respondeu com codigo diferente de 200 (ex.: 400, 403, 404). */
        HTTP,
        /** Erro de conexao, timeout ou redirecionamento invalido. */
        NETWORK,
        /** A conexao caiu antes de o arquivo chegar inteiro. */
        INCOMPLETE,
        /** O conteudo baixado nao e um APK (pagina HTML, arquivo vazio etc.). */
        NOT_APK,
        /** Nao foi possivel gravar o arquivo no aparelho. */
        STORAGE,
        /** O usuario cancelou. */
        CANCELLED,
        /** Nenhuma URL valida para tentar. */
        EMPTY
    }

    public final Kind kind;
    public final int httpCode;
    public final String host;

    public DownloadException(Kind kind, int httpCode, String host, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.httpCode = httpCode;
        this.host = host == null ? "" : host;
    }

    public static DownloadException http(int code, String host) {
        return new DownloadException(Kind.HTTP, code, host, "HTTP " + code, null);
    }

    public static DownloadException network(String host, String message, Throwable cause) {
        return new DownloadException(Kind.NETWORK, 0, host, message, cause);
    }

    public static DownloadException of(Kind kind, String host, String message) {
        return new DownloadException(kind, 0, host, message, null);
    }
}
