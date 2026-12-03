package com.smarted.simpledownloader.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Guarda o token do GitHub usado pelo painel administrativo para publicar a lista.
 *
 * O token fica apenas nas preferencias privadas do app, no aparelho do administrador.
 * Nunca vai para o APK nem para o repositorio.
 */
public final class AdminTokenStore {

    private static final String PREFS_NAME = "simple_downloader_admin";
    private static final String KEY_TOKEN = "github_token";

    private final SharedPreferences prefs;

    public AdminTokenStore(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public String get() {
        String token = prefs.getString(KEY_TOKEN, "");
        return token == null ? "" : token.trim();
    }

    public void set(String token) {
        prefs.edit().putString(KEY_TOKEN, token == null ? "" : token.trim()).apply();
    }

    public void clear() {
        prefs.edit().remove(KEY_TOKEN).apply();
    }

    public boolean has() {
        return !get().isEmpty();
    }
}
