package com.smarted.simpledownloader.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.smarted.simpledownloader.model.AppItem;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Testes da conversao entre a lista de apps e o JSON do Realtime Database. */
public class JsonMapperTest {

    private static AppItem item(String id, String name, String url, int order) {
        AppItem item = new AppItem(id);
        item.name = name;
        item.apkUrl = url;
        item.order = order;
        item.updatedAt = 1700000000000L;
        return item;
    }

    @Test
    public void parseAppsReadsAllValidItems() throws Exception {
        JSONObject root = new JSONObject("{\"apps\":{"
                + "\"a\":{\"name\":\"Zeta\",\"apkUrl\":\"https://x/z.apk\",\"order\":2},"
                + "\"b\":{\"name\":\"Alfa\",\"apkUrl\":\"https://x/a.apk\",\"order\":1},"
                + "\"c\":{\"name\":\"Sem URL\",\"apkUrl\":\"\",\"order\":0},"
                + "\"d\":{\"apkUrl\":\"https://x/s.apk\",\"order\":3}}}");

        List<AppItem> items = JsonMapper.parseApps(root);

        assertEquals(2, items.size());
        assertEquals("b", items.get(0).id); // order 1
        assertEquals("a", items.get(1).id); // order 2
        assertEquals("Alfa", items.get(0).name);
    }

    @Test
    public void parseAppsAcceptsEmptyDatabase() {
        assertTrue(JsonMapper.parseApps(null).isEmpty());
        assertTrue(JsonMapper.parseApps(new JSONObject()).isEmpty());
    }

    @Test
    public void parseAppsUsesNameAsTieBreaker() throws Exception {
        JSONObject root = new JSONObject("{\"apps\":{"
                + "\"a\":{\"name\":\"Zeta\",\"apkUrl\":\"https://x/z.apk\",\"order\":5},"
                + "\"b\":{\"name\":\"Alfa\",\"apkUrl\":\"https://x/a.apk\",\"order\":5}}}");

        List<AppItem> items = JsonMapper.parseApps(root);

        assertEquals("Alfa", items.get(0).name);
        assertEquals("Zeta", items.get(1).name);
    }

    @Test
    public void roundTripKeepsEveryField() throws Exception {
        AppItem original = item("id-1", "Meu App", "https://exemplo.com/app.apk", 0);
        original.packageName = "com.exemplo.app";
        original.iconUrl = "data:image/png;base64,AAAA";
        List<AppItem> list = new ArrayList<>();
        list.add(original);

        List<AppItem> parsed = JsonMapper.parseApps(JsonMapper.rootToJson(list));

        assertEquals(1, parsed.size());
        AppItem copy = parsed.get(0);
        assertEquals("id-1", copy.id);
        assertEquals("Meu App", copy.name);
        assertEquals("https://exemplo.com/app.apk", copy.apkUrl);
        assertEquals("com.exemplo.app", copy.packageName);
        assertEquals("data:image/png;base64,AAAA", copy.iconUrl);
        assertEquals(0, copy.order);
        assertEquals(1700000000000L, copy.updatedAt);
    }

    @Test
    public void sortedCopyDoesNotChangeTheOriginalList() {
        List<AppItem> list = new ArrayList<>();
        list.add(item("a", "Zeta", "https://x/z.apk", 9));
        list.add(item("b", "Alfa", "https://x/a.apk", 1));

        List<AppItem> sorted = JsonMapper.sortedCopy(list);

        assertEquals("a", list.get(0).id);
        assertEquals("b", sorted.get(0).id);
        assertFalse(sorted.get(0) == list.get(1)); // copias independentes
        sorted.get(0).name = "Alterado";
        assertEquals("Alfa", list.get(1).name);
    }

    @Test
    public void signatureChangesWhenTheListChanges() {
        List<AppItem> list = new ArrayList<>();
        list.add(item("a", "Zeta", "https://x/z.apk", 0));
        String before = JsonMapper.signature(list);

        list.get(0).apkUrl = "https://x/novo.apk";
        assertFalse(before.equals(JsonMapper.signature(list)));
    }
}
