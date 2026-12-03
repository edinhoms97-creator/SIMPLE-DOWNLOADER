package com.smarted.simpledownloader.data;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;

/** Utilitarios HTTP compartilhados pelos clientes REST (Java puro, sem APIs do Android). */
final class Http {

    static final Charset UTF8 = Charset.forName("UTF-8");

    private Http() {
    }

    /** Le todo o conteudo de um stream (ou string vazia se for nulo). */
    static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, UTF8), 8192);
        StringBuilder sb = new StringBuilder();
        char[] buffer = new char[4096];
        int read;
        while ((read = reader.read(buffer)) != -1) {
            sb.append(buffer, 0, read);
        }
        return sb.toString();
    }

    /** Extrai a mensagem de erro do servidor ("message" ou "error") ou devolve "HTTP <codigo>". */
    static String errorMessage(String body, int code) {
        if (body != null && body.length() > 0) {
            try {
                JSONObject json = new JSONObject(body);
                String message = json.optString("message", "");
                if (message.isEmpty()) {
                    message = json.optString("error", "");
                }
                if (message.length() > 0) {
                    return "HTTP " + code + ": " + message;
                }
            } catch (Exception ignored) {
                // Corpo nao JSON: usa a mensagem padrao.
            }
        }
        return "HTTP " + code;
    }
}
