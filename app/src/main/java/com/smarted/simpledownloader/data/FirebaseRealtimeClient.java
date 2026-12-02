package com.smarted.simpledownloader.data;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Cliente do Firebase Realtime Database usando apenas a API REST (Java puro).
 *
 *  - Leitura: GET  {DATABASE_URL}/{ROOT_PATH}.json
 *  - Escrita:  PUT  {DATABASE_URL}/{ROOT_PATH}/apps.json?auth=<token>
 *  - Tempo real: GET {DATABASE_URL}/{ROOT_PATH}.json com "Accept: text/event-stream"
 *    (Server-Sent Events). O servidor envia um evento "put" com a lista completa e,
 *    a cada alteracao, eventos "patch"/"put" com o caminho alterado.
 *
 * Nao usa o SDK do Firebase: o APK fica com poucas centenas de KB.
 */
public final class FirebaseRealtimeClient {

    public static final int STATE_CONNECTING = 1;
    public static final int STATE_LIVE = 2;
    public static final int STATE_OFFLINE = 3;

    /** Eventos do fluxo em tempo real. */
    public interface StreamListener {
        /** Snapshot completo do no raiz (pode ser um objeto vazio). */
        void onSnapshot(JSONObject root);

        /** Alteracao parcial: quem ouvir deve recarregar a lista completa. */
        void onChanged();

        /** Mudanca de estado da conexao (detalhe = mensagem de erro, quando houver). */
        void onState(int state, String detail);
    }

    private final String baseUrl;
    private final String rootPath;
    private final String databaseSecret;
    private final FirebaseAuthClient auth;

    private volatile boolean running;
    private Thread thread;

    /**
     * @param baseUrl       URL do banco (https://projeto.firebaseio.com)
     * @param rootPath      caminho raiz (ex.: "hub")
     * @param databaseSecret Database Secret (legado) ou string vazia
     * @param webApiKey     Web API Key do Firebase Auth ou string vazia
     * @param adminEmail    e-mail da conta de escrita ou string vazia
     * @param adminPassword senha da conta de escrita ou string vazia
     */
    public FirebaseRealtimeClient(String baseUrl, String rootPath, String databaseSecret,
                                  String webApiKey, String adminEmail, String adminPassword) {
        String url = baseUrl == null ? "" : baseUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        this.baseUrl = url;
        this.rootPath = rootPath;
        this.databaseSecret = databaseSecret == null ? "" : databaseSecret.trim();
        boolean hasAuth = notEmpty(webApiKey) && notEmpty(adminEmail) && notEmpty(adminPassword);
        this.auth = hasAuth ? new FirebaseAuthClient(webApiKey, adminEmail, adminPassword) : null;
    }

    private static boolean notEmpty(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private String url(String path, boolean write) throws IOException {
        StringBuilder sb = new StringBuilder(baseUrl);
        if (!path.startsWith("/")) {
            sb.append('/');
        }
        sb.append(path).append(".json");
        if (write) {
            String token;
            if (auth != null) {
                token = auth.getIdToken();
            } else if (!databaseSecret.isEmpty()) {
                token = databaseSecret;
            } else {
                throw new IOException("Sem credencial de escrita: configure WEB_API_KEY + ADMIN_EMAIL + "
                        + "ADMIN_PASSWORD (ou DATABASE_SECRET) em BackendConfig.java");
            }
            sb.append("?auth=").append(URLEncoder.encode(token, "UTF-8"));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // Leitura e escrita (uma requisicao)
    // ------------------------------------------------------------------

    /** Busca a lista completa (no raiz). */
    public JSONObject fetch() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url(rootPath, false)).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setUseCaches(false);

            int code = conn.getResponseCode();
            String text = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                throw new IOException(Http.errorMessage(text, code));
            }
            String trimmed = text.trim();
            if (trimmed.isEmpty() || "null".equals(trimmed)) {
                return new JSONObject();
            }
            return new JSONObject(trimmed);
        } catch (JSONException e) {
            throw new IOException("Resposta invalida do servidor", e);
        } finally {
            conn.disconnect();
        }
    }

    /** Substitui a lista completa de apps (usado pelo painel administrativo). */
    public void putApps(JSONObject apps) throws IOException {
        byte[] payload = apps.toString().getBytes(Http.UTF8);
        HttpURLConnection conn = (HttpURLConnection) new URL(url(rootPath + "/apps", true)).openConnection();
        try {
            conn.setRequestMethod("PUT");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setFixedLengthStreamingMode(payload.length);

            OutputStream out = conn.getOutputStream();
            try {
                out.write(payload);
            } finally {
                out.close();
            }

            int code = conn.getResponseCode();
            String text = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code != 200) {
                if (code == 401 && auth != null) {
                    auth.invalidate();
                }
                throw new IOException(Http.errorMessage(text, code));
            }
        } finally {
            conn.disconnect();
        }
    }

    // ------------------------------------------------------------------
    // Tempo real (Server-Sent Events)
    // ------------------------------------------------------------------

    /** Inicia o fluxo em tempo real numa thread propria, com reconexao automatica. */
    public void startStream(StreamListener listener) {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                streamLoop(listener);
            }
        }, "hub-realtime");
        thread.start();
    }

    /** Encerra o fluxo em tempo real. */
    public void stopStream() {
        running = false;
        Thread current = thread;
        thread = null;
        if (current != null) {
            current.interrupt();
        }
    }

    private void streamLoop(StreamListener listener) {
        long backoff = 1000L;
        boolean firstAttempt = true;
        while (running) {
            HttpURLConnection conn = null;
            try {
                if (firstAttempt) {
                    // Nas tentativas seguintes o estado permanece OFFLINE ate reconectar.
                    listener.onState(STATE_CONNECTING, null);
                    firstAttempt = false;
                }
                conn = (HttpURLConnection) new URL(url(rootPath, false)).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(20000);
                // O servidor envia "keep-alive" a cada ~45 s; 120 s sem dados = conexao morta.
                conn.setReadTimeout(120000);
                conn.setRequestProperty("Accept", "text/event-stream");
                conn.setRequestProperty("Cache-Control", "no-cache");
                conn.setUseCaches(false);

                int code = conn.getResponseCode();
                if (code != 200) {
                    throw new IOException(Http.errorMessage(Http.readAll(conn.getErrorStream()), code));
                }
                listener.onState(STATE_LIVE, null);
                backoff = 1000L;
                readEvents(conn.getInputStream(), listener);
                if (running) {
                    throw new IOException("Conexao encerrada pelo servidor");
                }
            } catch (Exception e) {
                if (!running) {
                    break;
                }
                listener.onState(STATE_OFFLINE, e.getMessage());
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
            if (!running) {
                break;
            }
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException e) {
                break;
            }
            backoff = Math.min(backoff * 2L, 30000L);
        }
    }

    /** Le eventos SSE ate a conexao terminar ou o fluxo ser interrompido. */
    private void readEvents(InputStream in, StreamListener listener) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, Http.UTF8), 8192);
        String event = null;
        StringBuilder data = new StringBuilder();
        String line;
        while (running && (line = reader.readLine()) != null) {
            if (line.length() == 0) {
                // Linha em branco: fim do evento.
                dispatch(event, data.toString(), listener);
                event = null;
                data.setLength(0);
                continue;
            }
            if (line.charAt(0) == ':') {
                continue; // comentario
            }
            int colon = line.indexOf(':');
            String field = colon < 0 ? line : line.substring(0, colon);
            String value = colon < 0 ? "" : line.substring(colon + 1);
            if (value.startsWith(" ")) {
                value = value.substring(1);
            }
            if ("event".equals(field)) {
                event = value;
            } else if ("data".equals(field)) {
                if (data.length() > 0) {
                    data.append('\n');
                }
                data.append(value);
            }
        }
    }

    private void dispatch(String event, String data, StreamListener listener) throws IOException {
        if (event == null || data.length() == 0) {
            return;
        }
        if ("put".equals(event)) {
            JSONObject json;
            try {
                json = new JSONObject(data);
            } catch (JSONException e) {
                return;
            }
            String path = json.optString("path", "/");
            if (path.isEmpty() || "/".equals(path)) {
                JSONObject snapshot = json.optJSONObject("data");
                listener.onSnapshot(snapshot == null ? new JSONObject() : snapshot);
            } else {
                listener.onChanged();
            }
        } else if ("patch".equals(event)) {
            listener.onChanged();
        } else if ("cancel".equals(event) || "auth_revoked".equals(event)) {
            throw new IOException("Fluxo encerrado pelo servidor (" + event + ")");
        }
        // "keep-alive" e eventos desconhecidos sao ignorados.
    }
}
