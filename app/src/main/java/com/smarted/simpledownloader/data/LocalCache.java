package com.smarted.simpledownloader.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.smarted.simpledownloader.model.AppItem;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Cache local da ultima lista recebida.
 * Permite abrir o app instantaneamente e continuar exibindo os apps mesmo sem internet.
 */
public final class LocalCache {

    private static final String PREFS_NAME = "simple_downloader_hub";
    private static final String KEY_ITEMS = "items_v1";

    private final SharedPreferences prefs;

    public LocalCache(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public List<AppItem> load() {
        String raw = prefs.getString(KEY_ITEMS, null);
        if (raw == null || raw.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return JsonMapper.parseApps(new JSONObject(raw));
        } catch (JSONException e) {
            return new ArrayList<>();
        }
    }

    public void save(List<AppItem> items) {
        try {
            prefs.edit().putString(KEY_ITEMS, JsonMapper.rootToJson(items).toString()).apply();
        } catch (JSONException e) {
            // Cache e apenas uma otimizacao: falha aqui nao deve quebrar o app.
        }
    }
}
