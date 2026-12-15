package com.smarted.simpledownloader.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.smarted.simpledownloader.model.AppItem;
import com.smarted.simpledownloader.testing.TestHttpServer;
import com.smarted.simpledownloader.util.Base64Codec;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Sincronizacao de ponta a ponta com um servidor local: o que o painel publica e
 * exatamente o que todos os aparelhos (inclusive um recem-instalado) passam a ver,
 * na mesma ordem e com os mesmos dados.
 */
public class HubSyncTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private TestHttpServer server;
    private final AtomicReference<String> stored = new AtomicReference<>("{\"apps\":{}}");
    private final AtomicReference<String> etag = new AtomicReference<>("\"v1\"");

    @Before
    public void setUp() throws IOException {
        server = new TestHttpServer();
        server.on("GET", "/contents/hub.json", request -> {
            String ifNone = request.header("If-None-Match");
            if (ifNone != null && ifNone.equals(etag.get())) {
                TestHttpServer.Response notModified = new TestHttpServer.Response();
                notModified.code = 304;
                return notModified;
            }
            JSONObject json = new JSONObject();
            try {
                json.put("sha", "sha-1");
                json.put("encoding", "base64");
                json.put("content", Base64Codec.encode(stored.get().getBytes(UTF8)));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            TestHttpServer.Response response = TestHttpServer.Response.ok(json.toString().getBytes(UTF8));
            response.contentType = "application/json";
            response.etag = etag.get();
            return response;
        });
        server.on("PUT", "/contents/hub.json", request -> {
            try {
                JSONObject body = new JSONObject(new String(request.body, UTF8));
                stored.set(new String(Base64Codec.decode(body.getString("content")), UTF8));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            etag.set("\"v" + System.nanoTime() + "\"");
            TestHttpServer.Response response = TestHttpServer.Response.ok(
                    "{\"content\":{\"sha\":\"sha-2\"}}".getBytes(UTF8));
            response.contentType = "application/json";
            return response;
        });
        server.start();
    }

    @After
    public void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    private GitHubHubClient client(String token) {
        return new GitHubHubClient(server.baseUrl(), server.baseUrl() + "/raw", "hub.json",
                new String[]{"main"}, "SimpleDownloader", token);
    }

    private static AppItem item(String id, String name, String url, String pkg, int order) {
        AppItem item = new AppItem(id);
        item.name = name;
        item.apkUrl = url;
        item.packageName = pkg;
        item.order = order;
        item.updatedAt = 1700000000000L;
        return item;
    }

    @Test
    public void everyDeviceSeesExactlyWhatTheAdminPublished() throws Exception {
        // Aparelho recem-instalado: ainda nao tem nada em cache.
        GitHubHubClient fresh = client("");
        assertEquals(0, JsonMapper.parseApps(fresh.fetch()).size());

        // Painel administrativo publica a lista (fora de ordem de proposito).
        List<AppItem> published = new ArrayList<>();
        published.add(item("b", "Beta", "https://exemplo.com/b.apk", "com.beta", 1));
        published.add(item("a", "Alpha", "https://exemplo.com/a.apk", "com.alpha", 0));
        published.add(item("c", "Gama", "https://exemplo.com/c.apk", "", 2));
        client("token").putRoot(JsonMapper.rootToJson(published));

        // Tres aparelhos: dois ja abertos e um novo.
        List<GitHubHubClient> devices = new ArrayList<>();
        devices.add(client(""));
        devices.add(client(""));
        devices.add(client(""));
        String expected = null;
        for (GitHubHubClient device : devices) {
            JSONObject root = device.fetch();
            assertNotNull("o aparelho deve receber a lista nova", root);
            List<AppItem> items = JsonMapper.parseApps(root);
            assertEquals(3, items.size());
            assertEquals("Alpha", items.get(0).name);
            assertEquals("Beta", items.get(1).name);
            assertEquals("Gama", items.get(2).name);
            assertEquals("https://exemplo.com/a.apk", items.get(0).apkUrl);
            assertEquals("com.alpha", items.get(0).packageName);
            assertEquals("", items.get(2).packageName);
            String signature = JsonMapper.signature(items);
            if (expected == null) {
                expected = signature;
            } else {
                assertEquals("todos os aparelhos veem a mesma lista", expected, signature);
            }
        }

        // Um aparelho que ja tinha lido antes continua sem mudanca (304).
        assertNull(devices.get(0).fetch());
    }

    @Test
    public void adminChangesReachEveryDevice() throws Exception {
        GitHubHubClient admin = client("token");
        GitHubHubClient tv = client("");
        GitHubHubClient phone = client("");

        List<AppItem> items = new ArrayList<>();
        items.add(item("a", "Alpha", "https://exemplo.com/a.apk", "com.alpha", 0));
        admin.putRoot(JsonMapper.rootToJson(items));
        assertEquals(1, JsonMapper.parseApps(tv.fetch()).size());
        assertEquals(1, JsonMapper.parseApps(phone.fetch()).size());

        // O admin edita o nome e a URL, e adiciona um app.
        items.get(0).name = "Alpha 2";
        items.get(0).apkUrl = "https://exemplo.com/a2.apk";
        items.add(item("d", "Delta", "https://exemplo.com/d.apk", "com.delta", 1));
        admin.putRoot(JsonMapper.rootToJson(items));

        for (GitHubHubClient device : new GitHubHubClient[]{tv, phone}) {
            List<AppItem> seen = JsonMapper.parseApps(device.fetch());
            assertEquals(2, seen.size());
            assertEquals("Alpha 2", seen.get(0).name);
            assertEquals("https://exemplo.com/a2.apk", seen.get(0).apkUrl);
            assertEquals("Delta", seen.get(1).name);
        }

        // O admin remove um app.
        items.remove(0);
        admin.putRoot(JsonMapper.rootToJson(items));
        List<AppItem> afterRemoval = JsonMapper.parseApps(tv.fetch());
        assertEquals(1, afterRemoval.size());
        assertEquals("Delta", afterRemoval.get(0).name);
    }
}
