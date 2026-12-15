package com.smarted.simpledownloader.model;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Um app cadastrado no hub.
 *
 * Campos:
 *  - id: chave unica no banco (gerada por util.Ids);
 *  - name: nome exibido no card;
 *  - apkUrl: link direto para download do APK (qualquer tamanho);
 *  - packageName: opcional; se preenchido e o app ja estiver instalado, o card abre o app;
 *  - iconUrl: URL http(s) da imagem ou data URI (imagem enviada pelo painel);
 *  - order: posicao de exibicao (menor primeiro);
 *  - updatedAt: instante da ultima alteracao (epoch em milissegundos).
 */
public final class AppItem {

    public final String id;
    public String name;
    public String apkUrl;
    public String packageName;
    public String iconUrl;
    public int order;
    public long updatedAt;

    public AppItem(String id) {
        this.id = id;
        this.name = "";
        this.apkUrl = "";
        this.packageName = "";
        this.iconUrl = "";
    }

    public AppItem copy() {
        AppItem copy = new AppItem(id);
        copy.name = name;
        copy.apkUrl = apkUrl;
        copy.packageName = packageName;
        copy.iconUrl = iconUrl;
        copy.order = order;
        copy.updatedAt = updatedAt;
        return copy;
    }

    /** Um item so entra na lista se tiver nome e URL de download. */
    public boolean isValid() {
        return name != null && !name.trim().isEmpty() && apkUrl != null && !apkUrl.trim().isEmpty();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("name", name);
        json.put("apkUrl", apkUrl);
        json.put("packageName", packageName);
        json.put("iconUrl", iconUrl);
        json.put("order", order);
        json.put("updatedAt", updatedAt);
        return json;
    }

    public static AppItem fromJson(String id, JSONObject json) {
        AppItem item = new AppItem(id);
        item.name = json.optString("name", "");
        item.apkUrl = json.optString("apkUrl", "");
        item.packageName = json.optString("packageName", "");
        item.iconUrl = json.optString("iconUrl", "");
        item.order = json.optInt("order", 0);
        item.updatedAt = json.optLong("updatedAt", 0L);
        return item;
    }
}
