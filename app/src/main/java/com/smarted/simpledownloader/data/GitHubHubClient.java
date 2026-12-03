package com.smarted.simpledownloader.data;

import com.smarted.simpledownloader.util.Base64Codec;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;

/**
 * Cliente do arquivo da lista de apps no GitHub, usando apenas a API REST (Java puro,
 * sem APIs do Android, para poder ser testado em qualquer JVM).
 *
 *  - Leitura: GET  {api}/contents/{path}?ref={branch}
 *      200  -> conteudo em base64 (ou, para arquivos grandes, o blob e baixado);
 *      304  -> nada mudou (o app envia o ETag da ultima leitura; essas respostas
 *               nao contam no limite de requisicoes da API);
 *      404  -> o arquivo nao existe nessa branch (tenta a proxima);
 *      403/429 -> limite de requisicoes: le pelo CDN (raw.githubusercontent.com).
 *  - Escrita: PUT {api}/contents/{path} com o conteudo em base64 e o SHA atual.
 *      Exige um token do GitHub com permissao de escrita no repositorio.
 *
 * Nao usa o SDK do GitHub: o APK continua com poucas centenas de KB.
 */
public final class GitHubHubClient {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final String API_VERSION = "2022-11-28";
    private static final String COMMIT_MESSAGE = "Atualiza a lista de apps (painel do Simple Downloader)";

    /** Resultado da verificacao do token. */
    public static final class TokenInfo {
        public final boolean valid;
        public final boolean canWrite;
        public final String message;

        TokenInfo(boolean valid, boolean canWrite, String message) {
            this.valid = valid;
            this.canWrite = canWrite;
            this.message = message;
        }
    }

    private static final class NotFoundException extends IOException {
        NotFoundException() {
            super("arquivo nao encontrado");
        }
    }

    private final String apiBase;
    private final String rawBase;
    private final String path;
    private final String[] refs;
    private final String userAgent;

    private volatile String token;

    private String etag;
    private String etagRef;
    private String sha;
    private String currentRef;

    public GitHubHubClient(String apiBase, String rawBase, String path, String[] refs,
                           String userAgent, String token) {
        this.apiBase = apiBase;
        this.rawBase = rawBase;
        this.path = path;
        this.refs = refs;
        this.userAgent = userAgent;
        this.token = token == null ? "" : token.trim();
    }

    /** Define o token usado nas escritas (vazio = somente leitura). */
    public void setToken(String value) {
        this.token = value == null ? "" : value.trim();
    }

    public boolean hasToken() {
        return !token.isEmpty();
    }

    /** Branch onde o arquivo foi encontrado na ultima leitura (null se ainda nao leu). */
    public String getCurrentRef() {
        return currentRef;
    }

    /**
     * Le a lista do servidor. Devolve {@code null} quando o arquivo nao mudou desde a
     * ultima leitura (HTTP 304) e um objeto raiz vazio quando o arquivo ainda nao existe.
     */
    public synchronized JSONObject fetch() throws IOException {
        for (String ref : refs) {
            try {
                JSONObject root = fetchRef(ref);
                currentRef = ref;
                return root;
            } catch (NotFoundException ignored) {
                // Nao existe nessa branch: tenta a proxima.
            }
        }
        etag = null;
        etagRef = null;
        sha = null;
        currentRef = refs.length > 0 ? refs[0] : null;
        return new JSONObject();
    }

    /** Grava a lista completa (usado pelo painel administrativo). Exige token. */
    public synchronized void putRoot(JSONObject root) throws IOException {
        if (token.isEmpty()) {
            throw new IOException("Token do GitHub nao configurado");
        }
        String content;
        try {
            content = Base64Codec.encode(root.toString(2).getBytes(UTF8));
        } catch (JSONException e) {
            throw new IOException("Lista invalida", e);
        }
        String ref = resolveRefForWrite();
        for (int attempt = 0; attempt < 3; attempt++) {
            String currentSha = currentSha(ref);
            JSONObject body = new JSONObject();
            try {
                body.put("message", COMMIT_MESSAGE);
                body.put("content", content);
                body.put("branch", ref);
                if (currentSha != null && !currentSha.isEmpty()) {
                    body.put("sha", currentSha);
                }
            } catch (JSONException e) {
                throw new IOException("Lista invalida", e);
            }
            byte[] payload = body.toString().getBytes(UTF8);

            HttpURLConnection conn = open(apiBase + "/contents/" + encodePath(path), "PUT");
            try {
                apiHeaders(conn);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(payload.length);
                OutputStream out = conn.getOutputStream();
                try {
                    out.write(payload);
                } finally {
                    out.close();
                }
                int code = conn.getResponseCode();
                String text = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
                if (code == 200 || code == 201) {
                    rememberWrite(text, ref);
                    return;
                }
                if (code == 409 && attempt < 2) {
                    continue; // O arquivo mudou entre a leitura do SHA e a gravacao: tenta de novo.
                }
                if (code == 401 || code == 403) {
                    throw new IOException("Token do GitHub sem permissao de escrita neste repositorio");
                }
                throw new IOException(Http.errorMessage(text, code));
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Conflito ao gravar a lista; tente novamente");
    }

    /** Confere se o token e valido e se tem permissao de escrita no repositorio. */
    public TokenInfo verifyToken() throws IOException {
        if (token.isEmpty()) {
            return new TokenInfo(false, false, "Token do GitHub nao configurado");
        }
        boolean push;
        HttpURLConnection conn = open(apiBase, "GET");
        try {
            apiHeaders(conn);
            int code = conn.getResponseCode();
            String text = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code == 401) {
                return new TokenInfo(false, false, "Token do GitHub invalido ou expirado");
            }
            if (code == 404) {
                return new TokenInfo(false, false, "Repositorio nao encontrado para este token");
            }
            if (code != 200) {
                throw new IOException(Http.errorMessage(text, code));
            }
            JSONObject permissions = new JSONObject(text).optJSONObject("permissions");
            push = permissions != null && (permissions.optBoolean("push", false)
                    || permissions.optBoolean("admin", false) || permissions.optBoolean("maintain", false));
        } catch (JSONException e) {
            throw new IOException("Resposta invalida do servidor", e);
        } finally {
            conn.disconnect();
        }
        if (!push) {
            // Nem todo token informa as permissoes (o do GitHub Actions, por exemplo):
            // confere na pratica, sem gravar nada no repositorio.
            push = probeWrite();
        }
        return new TokenInfo(true, push, push ? "Token do GitHub valido"
                : "Token do GitHub sem permissao de escrita");
    }

    /**
     * Confere na pratica se o token grava no repositorio: cria um blob solto (que nao
     * entra em nenhum commit nem altera nenhuma branch) e o apaga em seguida.
     */
    private boolean probeWrite() throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("content", Base64Codec.encode("simple-downloader".getBytes(UTF8)));
            body.put("encoding", "base64");
        } catch (JSONException e) {
            throw new IOException("Resposta invalida do servidor", e);
        }
        byte[] payload = body.toString().getBytes(UTF8);
        String blobSha;
        HttpURLConnection conn = open(apiBase + "/git/blobs", "POST");
        try {
            apiHeaders(conn);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(payload.length);
            OutputStream out = conn.getOutputStream();
            try {
                out.write(payload);
            } finally {
                out.close();
            }
            int code = conn.getResponseCode();
            String text = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code == 403 && "0".equals(conn.getHeaderField("X-RateLimit-Remaining"))) {
                throw new IOException("Limite de requisicoes do GitHub atingido; tente de novo em alguns minutos");
            }
            if (code == 401 || code == 403 || code == 404) {
                return false;
            }
            if (code != 200 && code != 201) {
                throw new IOException(Http.errorMessage(text, code));
            }
            blobSha = new JSONObject(text).optString("sha", "");
        } catch (JSONException e) {
            throw new IOException("Resposta invalida do servidor", e);
        } finally {
            conn.disconnect();
        }
        if (!blobSha.isEmpty()) {
            HttpURLConnection del = open(apiBase + "/git/blobs/" + encodeQuery(blobSha), "DELETE");
            try {
                apiHeaders(del);
                del.getResponseCode();
            } finally {
                del.disconnect();
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Leitura
    // ------------------------------------------------------------------

    private JSONObject fetchRef(String ref) throws IOException {
        HttpURLConnection conn = open(apiBase + "/contents/" + encodePath(path) + "?ref=" + encodeQuery(ref), "GET");
        try {
            apiHeaders(conn);
            if (etag != null && ref.equals(etagRef)) {
                conn.setRequestProperty("If-None-Match", etag);
            }
            int code = conn.getResponseCode();
            if (code == 304) {
                return null;
            }
            if (code == 404) {
                throw new NotFoundException();
            }
            if (code == 403 || code == 429) {
                // Limite de requisicoes da API: o CDN nao tem limite.
                return fetchRaw(ref);
            }
            String body = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                throw new IOException(Http.errorMessage(body, code));
            }
            JSONObject json = new JSONObject(body);
            String fileSha = json.optString("sha", "");
            String encoding = json.optString("encoding", "");
            String content = json.optString("content", "");
            String text;
            if ("base64".equals(encoding) && !content.isEmpty()) {
                text = new String(Base64Codec.decode(content), UTF8);
            } else {
                // Arquivo grande: a API nao manda o conteudo; baixa o blob.
                text = fetchBlob(fileSha);
            }
            etag = conn.getHeaderField("ETag");
            etagRef = ref;
            sha = fileSha;
            return parseRoot(text);
        } catch (JSONException e) {
            throw new IOException("Resposta invalida do servidor", e);
        } catch (IllegalArgumentException e) {
            throw new IOException("Conteudo invalido no servidor", e);
        } finally {
            conn.disconnect();
        }
    }

    private JSONObject fetchRaw(String ref) throws IOException {
        HttpURLConnection conn = open(rawBase + "/" + encodePath(ref) + "/" + encodePath(path), "GET");
        try {
            int code = conn.getResponseCode();
            if (code == 404) {
                throw new NotFoundException();
            }
            String body = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                throw new IOException(Http.errorMessage(body, code));
            }
            return parseRoot(body);
        } finally {
            conn.disconnect();
        }
    }

    private String fetchBlob(String blobSha) throws IOException {
        if (blobSha == null || blobSha.isEmpty()) {
            throw new IOException("Arquivo sem conteudo no servidor");
        }
        HttpURLConnection conn = open(apiBase + "/git/blobs/" + encodeQuery(blobSha), "GET");
        try {
            apiHeaders(conn);
            conn.setRequestProperty("Accept", "application/vnd.github.raw");
            int code = conn.getResponseCode();
            String body = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                throw new IOException(Http.errorMessage(body, code));
            }
            return body;
        } finally {
            conn.disconnect();
        }
    }

    private static JSONObject parseRoot(String text) throws IOException {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.isEmpty()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(trimmed);
        } catch (JSONException e) {
            throw new IOException("O arquivo da lista esta invalido", e);
        }
    }

    // ------------------------------------------------------------------
    // Escrita
    // ------------------------------------------------------------------

    /** Branch onde gravar: a da ultima leitura ou, se ainda nao leu, a primeira que tiver o arquivo. */
    private String resolveRefForWrite() throws IOException {
        if (currentRef != null) {
            return currentRef;
        }
        for (String ref : refs) {
            if (currentSha(ref) != null) {
                currentRef = ref;
                return ref;
            }
        }
        currentRef = refs.length > 0 ? refs[0] : "main";
        return currentRef;
    }

    /** SHA atual do arquivo na branch (null se o arquivo ainda nao existe). */
    private String currentSha(String ref) throws IOException {
        HttpURLConnection conn = open(apiBase + "/contents/" + encodePath(path) + "?ref=" + encodeQuery(ref), "GET");
        try {
            apiHeaders(conn);
            int code = conn.getResponseCode();
            if (code == 404) {
                return null;
            }
            String body = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                if (code == 401 || code == 403) {
                    throw new IOException("Token do GitHub sem permissao de escrita neste repositorio");
                }
                throw new IOException(Http.errorMessage(body, code));
            }
            return new JSONObject(body).optString("sha", "");
        } catch (JSONException e) {
            throw new IOException("Resposta invalida do servidor", e);
        } finally {
            conn.disconnect();
        }
    }

    private void rememberWrite(String response, String ref) {
        try {
            JSONObject content = new JSONObject(response).optJSONObject("content");
            if (content != null) {
                sha = content.optString("sha", "");
            }
        } catch (JSONException ignored) {
            // A gravacao funcionou; o SHA sera lido de novo na proxima vez.
        }
        etag = null;
        etagRef = null;
        currentRef = ref;
    }

    // ------------------------------------------------------------------
    // HTTP
    // ------------------------------------------------------------------

    private HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setUseCaches(false);
        conn.setRequestProperty("User-Agent", userAgent);
        return conn;
    }

    private void apiHeaders(HttpURLConnection conn) {
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("X-GitHub-Api-Version", API_VERSION);
        String current = token;
        if (current != null && !current.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + current);
        }
    }

    private static String encodeQuery(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (IOException e) {
            return value;
        }
    }

    /** Codifica um caminho preservando as barras. */
    private static String encodePath(String value) {
        StringBuilder out = new StringBuilder();
        String[] segments = value.split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                out.append('/');
            }
            out.append(encodeQuery(segments[i]).replace("+", "%20"));
        }
        return out.toString();
    }
}
