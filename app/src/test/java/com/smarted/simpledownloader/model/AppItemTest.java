package com.smarted.simpledownloader.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/** Testes do modelo AppItem. */
public class AppItemTest {

    @Test
    public void requiresNameAndApkUrl() {
        AppItem item = new AppItem("x");
        assertFalse(item.isValid());

        item.name = "Meu App";
        assertFalse(item.isValid());

        item.apkUrl = "https://exemplo.com/app.apk";
        assertTrue(item.isValid());

        item.name = "   ";
        assertFalse(item.isValid());
    }

    @Test
    public void copyIsIndependent() {
        AppItem item = new AppItem("x");
        item.name = "Original";
        item.apkUrl = "https://exemplo.com/app.apk";
        item.packageName = "com.exemplo.app";
        item.iconUrl = "https://exemplo.com/icone.png";
        item.order = 3;
        item.updatedAt = 42L;

        AppItem copy = item.copy();
        copy.name = "Copia";

        assertEquals("Original", item.name);
        assertEquals("Copia", copy.name);
        assertEquals("x", copy.id);
        assertEquals("com.exemplo.app", copy.packageName);
        assertEquals(3, copy.order);
        assertEquals(42L, copy.updatedAt);
    }

    @Test
    public void fromJsonUsesDefaultsForMissingFields() throws Exception {
        AppItem item = AppItem.fromJson("id", new JSONObject("{\"name\":\"App\"}"));

        assertEquals("id", item.id);
        assertEquals("App", item.name);
        assertEquals("", item.apkUrl);
        assertEquals("", item.packageName);
        assertEquals("", item.iconUrl);
        assertEquals(0, item.order);
        assertEquals(0L, item.updatedAt);
    }
}
