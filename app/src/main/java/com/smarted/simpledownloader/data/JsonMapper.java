package com.smarted.simpledownloader.data;

import com.smarted.simpledownloader.model.AppItem;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Conversao entre a lista de apps e o formato JSON usado no Realtime Database.
 *
 * Formato do no raiz (ROOT_PATH):
 * <pre>
 * {
 *   "apps": {
 *     "&lt;id&gt;": { "name": "...", "apkUrl": "...", "packageName": "...", "iconUrl": "...", "order": 0, "updatedAt": 0 }
 *   }
 * }
 * </pre>
 */
public final class JsonMapper {

    private JsonMapper() {
    }

    /** Le o no raiz e devolve os apps validos, ja ordenados. */
    public static List<AppItem> parseApps(JSONObject root) {
        List<AppItem> items = new ArrayList<>();
        if (root == null) {
            return items;
        }
        JSONObject apps = root.optJSONObject("apps");
        if (apps == null) {
            return items;
        }
        Iterator<String> keys = apps.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            JSONObject json = apps.optJSONObject(id);
            if (json == null) {
                continue;
            }
            AppItem item = AppItem.fromJson(id, json);
            if (item.isValid()) {
                items.add(item);
            }
        }
        sort(items);
        return items;
    }

    /** Converte a lista em {"apps": {id: {...}}}. */
    public static JSONObject rootToJson(List<AppItem> items) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("apps", appsToJson(items));
        return root;
    }

    /** Converte a lista no objeto "apps" (id -> dados). */
    public static JSONObject appsToJson(List<AppItem> items) throws JSONException {
        JSONObject apps = new JSONObject();
        for (AppItem item : items) {
            apps.put(item.id, item.toJson());
        }
        return apps;
    }

    /** Ordena por posicao e, em caso de empate, por nome. */
    public static void sort(List<AppItem> items) {
        Collections.sort(items, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                if (a.order != b.order) {
                    return a.order < b.order ? -1 : 1;
                }
                return a.name.compareToIgnoreCase(b.name);
            }
        });
    }

    /** Copia ordenada (para nao alterar a lista do chamador). */
    public static List<AppItem> sortedCopy(List<AppItem> items) {
        List<AppItem> copy = new ArrayList<>(items.size());
        for (AppItem item : items) {
            copy.add(item.copy());
        }
        sort(copy);
        return copy;
    }

    /**
     * Assinatura textual da lista, usada para detectar mudancas sem comparar
     * icones grandes byte a byte.
     */
    public static String signature(List<AppItem> items) {
        StringBuilder sb = new StringBuilder();
        for (AppItem item : items) {
            sb.append(item.id).append('\u0001')
                    .append(item.name).append('\u0001')
                    .append(item.apkUrl).append('\u0001')
                    .append(item.packageName).append('\u0001')
                    .append(item.order).append('\u0001')
                    .append(item.iconUrl.length()).append(':').append(item.iconUrl.hashCode())
                    .append('\u0002');
        }
        return sb.toString();
    }
}
