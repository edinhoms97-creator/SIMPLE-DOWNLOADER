package com.smarted.simpledownloader.data;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Autenticacao do painel administrativo no Firebase Authentication (REST).
 *
 * Faz login com e-mail/senha na Identity Toolkit e guarda o ID Token por ate 50 minutos.
 * O token e usado apenas nas operacoes de escrita (PUT) do painel.
 */
public final class FirebaseAuthClient {

    private static final String SIGN_IN_URL =
            "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=";
    private static final long TOKEN_LIFETIME_MS = 50L * 60L * 1000L;

    private final String apiKey;
    private final String email;
    private final String password;

    private String idToken;
    private long expiresAt;

    public FirebaseAuthClient(String apiKey, String email, String password) {
        this.apiKey = apiKey;
        this.email = email;
        this.password = password;
    }

    /** Devolve um ID Token valido (faz login novamente se o atual expirou). */
    public synchronized String getIdToken() throws IOException {
        long now = System.currentTimeMillis();
        if (idToken != null && now < expiresAt) {
            return idToken;
        }
        idToken = signIn();
        expiresAt = now + TOKEN_LIFETIME_MS;
        return idToken;
    }

    /** Descarta o token atual (usado quando o servidor responde 401). */
    public synchronized void invalidate() {
        idToken = null;
        expiresAt = 0L;
    }

    private String signIn() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(SIGN_IN_URL + URLEncoder.encode(apiKey, "UTF-8")).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(20000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");

            JSONObject body = new JSONObject();
            body.put("email", email);
            body.put("password", password);
            body.put("returnSecureToken", true);
            byte[] payload = body.toString().getBytes(Http.UTF8);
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
                throw new IOException("Firebase Auth: " + Http.errorMessage(text, code));
            }
            return new JSONObject(text).getString("idToken");
        } catch (JSONException e) {
            throw new IOException("Firebase Auth: resposta invalida", e);
        } finally {
            conn.disconnect();
        }
    }
}
