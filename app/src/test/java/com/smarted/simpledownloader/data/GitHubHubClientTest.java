package com.smarted.simpledownloader.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.smarted.simpledownloader.testing.TestHttpServer;
import com.smarted.simpledownloader.util.Base64Codec;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Testes do cliente da lista no GitHub (data.GitHubHubClient) com um servidor local
 * que imita a API do GitHub (contents, blobs, raw, ETag/304, PUT com SHA).
 */
public class GitHubHubClientTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String HUB =
            "{\"apps\":{\"a1\":{\"name\":\"App Um\",\"apkUrl\":\"https://exemplo.com/1.apk\","
                    + "\"packageName\":\"com.um\",\"iconUrl\":\"\",\"order\":0,\"updatedAt\":1}}}";

    private TestHttpServer server;

    private final AtomicReference<String> content = new AtomicReference<>(HUB);
    private final AtomicReference<String> fileSha = new AtomicReference<>("sha-1");
    private final AtomicReference<String> etag = new AtomicReference<>("\"etag-1\"");
    private final AtomicReference<String> encoding = new AtomicReference<>("base64");
    private final AtomicBoolean rateLimited = new AtomicBoolean(false);
    private final AtomicBoolean conflictOnce = new AtomicBoolean(false);
    private final Set<String> missingRefs = new HashSet<>();
    private final AtomicInteger gets = new AtomicInteger();
    private final AtomicInteger puts = new AtomicInteger();
    private final AtomicReference<JSONObject> lastPut = new AtomicReference<>();
    private final AtomicReference<String> repoPermissions = new AtomicReference<>("{\"permissions\":{\"push\":true}}");
    private final AtomicBoolean blobAllowed = new AtomicBoolean(true);
    private final AtomicInteger blobPosts = new AtomicInteger();
    private final AtomicInteger blobDeletes = new AtomicInteger();

    @Before
    public void setUp() throws IOException {
        server = new TestHttpServer();

        server.on("GET", "/contents/hub.json", request -> {
            gets.incrementAndGet();
            String ref = queryValue(request.query, "ref");
            if (rateLimited.get()) {
                return TestHttpServer.Response.status(403);
            }
            if (missingRefs.contains(ref)) {
                return TestHttpServer.Response.status(404);
            }
            String ifNone = request.header("If-None-Match");
            if (ifNone != null && ifNone.equals(etag.get())) {
                TestHttpServer.Response notModified = new TestHttpServer.Response();
                notModified.code = 304;
                return notModified;
            }
            TestHttpServer.Response response = json(contentsJson());
            response.etag = etag.get();
            return response;
        });
        server.on("GET", "/git/blobs/sha-big", request -> json(content.get()));
        server.on("GET", "/raw/main/hub.json", request -> json(content.get()));
        server.on("GET", "/raw/fallback/hub.json", request -> TestHttpServer.Response.status(404));
        server.on("GET", "/", request -> {
            if ("Bearer bad-token".equals(request.header("Authorization"))) {
                return TestHttpServer.Response.status(401);
            }
            return json(repoPermissions.get());
        });
        server.on("POST", "/git/blobs", request -> {
            blobPosts.incrementAndGet();
            if (!blobAllowed.get()) {
                return TestHttpServer.Response.status(403);
            }
            TestHttpServer.Response response = json("{\"sha\":\"blob-1\"}");
            response.code = 201;
            return response;
        });
        server.on("DELETE", "/git/blobs/blob-1", request -> {
            blobDeletes.incrementAndGet();
            TestHttpServer.Response response = new TestHttpServer.Response();
            response.code = 204;
            return response;
        });
        server.on("PUT", "/contents/hub.json", request -> {
            puts.incrementAndGet();
            try {
                lastPut.set(new JSONObject(new String(request.body, UTF8)));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            if ("Bearer bad-token".equals(request.header("Authorization"))) {
                return TestHttpServer.Response.status(401);
            }
            if (conflictOnce.compareAndSet(true, false)) {
                return TestHttpServer.Response.status(409);
            }
            return json("{\"content\":{\"sha\":\"sha-2\"}}");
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
                new String[]{"main", "fallback"}, "SimpleDownloader", token);
    }

    private static TestHttpServer.Response json(String text) {
        TestHttpServer.Response response = TestHttpServer.Response.ok(text.getBytes(UTF8));
        response.contentType = "application/json; charset=utf-8";
        return response;
    }

    private String contentsJson() {
        try {
            JSONObject json = new JSONObject();
            json.put("name", "hub.json");
            json.put("path", "hub.json");
            json.put("sha", fileSha.get());
            json.put("encoding", encoding.get());
            if ("base64".equals(encoding.get())) {
                json.put("content", withLineBreaks(Base64Codec.encode(content.get().getBytes(UTF8))));
            } else {
                json.put("content", "");
            }
            return json.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Como o GitHub: base64 com uma quebra de linha a cada 60 caracteres. */
    private static String withLineBreaks(String base64) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < base64.length(); i += 60) {
            out.append(base64, i, Math.min(i + 60, base64.length())).append('\n');
        }
        return out.toString();
    }

    private static String queryValue(String query, String name) {
        if (query == null) {
            return "";
        }
        for (String part : query.split("&")) {
            int equals = part.indexOf('=');
            if (equals > 0 && part.substring(0, equals).equals(name)) {
                return part.substring(equals + 1);
            }
        }
        return "";
    }

    // ------------------------------------------------------------------
    // Leitura
    // ------------------------------------------------------------------

    @Test
    public void readsTheListAndSendsTheExpectedHeaders() throws Exception {
        GitHubHubClient client = client("");
        JSONObject root = client.fetch();

        assertNotNull(root);
        assertEquals("App Um", root.getJSONObject("apps").getJSONObject("a1").getString("name"));
        assertEquals("main", client.getCurrentRef());

        TestHttpServer.Request request = server.requests().get(0);
        assertEquals("GET", request.method);
        assertEquals("/contents/hub.json", request.path);
        assertEquals("ref=main", request.query);
        assertEquals("application/vnd.github+json", request.header("Accept"));
        assertEquals("2022-11-28", request.header("X-GitHub-Api-Version"));
        assertEquals("SimpleDownloader", request.header("User-Agent"));
        assertNull("leitura nao deve enviar token", request.header("Authorization"));
    }

    @Test
    public void secondReadSendsEtagAndReturnsNullWhenNotModified() throws Exception {
        GitHubHubClient client = client("");
        assertNotNull(client.fetch());
        assertNull("304 = nao mudou", client.fetch());

        assertEquals(2, gets.get());
        assertNull(server.requests().get(0).header("If-None-Match"));
        assertEquals("\"etag-1\"", server.requests().get(1).header("If-None-Match"));
    }

    @Test
    public void changedFileIsReadAgain() throws Exception {
        GitHubHubClient client = client("");
        assertNotNull(client.fetch());
        etag.set("\"etag-2\"");
        content.set("{\"apps\":{}}");
        JSONObject root = client.fetch();
        assertNotNull(root);
        assertEquals(0, root.getJSONObject("apps").length());
    }

    @Test
    public void fallsBackToTheSecondBranchWhenTheFirstHasNoFile() throws Exception {
        missingRefs.add("main");
        GitHubHubClient client = client("");

        JSONObject root = client.fetch();

        assertNotNull(root);
        assertEquals("App Um", root.getJSONObject("apps").getJSONObject("a1").getString("name"));
        assertEquals("fallback", client.getCurrentRef());
    }

    @Test
    public void returnsEmptyListWhenTheFileDoesNotExistAnywhere() throws Exception {
        missingRefs.add("main");
        missingRefs.add("fallback");

        JSONObject root = client("").fetch();

        assertNotNull(root);
        assertEquals(0, JsonMapper.parseApps(root).size());
    }

    @Test
    public void largeFileIsReadFromTheBlob() throws Exception {
        encoding.set("none");
        fileSha.set("sha-big");

        JSONObject root = client("").fetch();

        assertEquals("App Um", root.getJSONObject("apps").getJSONObject("a1").getString("name"));
        boolean blobRequested = false;
        for (TestHttpServer.Request request : server.requests()) {
            if ("/git/blobs/sha-big".equals(request.path)) {
                blobRequested = true;
                assertEquals("application/vnd.github.raw", request.header("Accept"));
            }
        }
        assertTrue("deveria baixar o blob", blobRequested);
    }

    @Test
    public void rateLimitFallsBackToRaw() throws Exception {
        rateLimited.set(true);

        JSONObject root = client("").fetch();

        assertEquals("App Um", root.getJSONObject("apps").getJSONObject("a1").getString("name"));
        boolean rawRequested = false;
        for (TestHttpServer.Request request : server.requests()) {
            if ("/raw/main/hub.json".equals(request.path)) {
                rawRequested = true;
            }
        }
        assertTrue("deveria ler pelo CDN", rawRequested);
    }

    @Test
    public void invalidFileIsReported() throws Exception {
        content.set("isto nao e json");
        try {
            client("").fetch();
            fail("deveria falhar");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("invalido"));
        }
    }

    @Test
    public void serverErrorIsReportedWithTheMessage() throws Exception {
        server.on("GET", "/contents/hub.json", request -> {
            TestHttpServer.Response response = json("{\"message\":\"Not Found\"}");
            response.code = 500;
            return response;
        });
        try {
            client("").fetch();
            fail("deveria falhar");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("HTTP 500"));
            assertTrue(e.getMessage(), e.getMessage().contains("Not Found"));
        }
    }

    // ------------------------------------------------------------------
    // Escrita
    // ------------------------------------------------------------------

    @Test
    public void writeRequiresAToken() throws Exception {
        try {
            client("").putRoot(new JSONObject("{\"apps\":{}}"));
            fail("deveria falhar");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Token"));
        }
        assertEquals(0, puts.get());
    }

    @Test
    public void writeSendsBase64ContentBranchAndSha() throws Exception {
        GitHubHubClient client = client("good-token");
        client.fetch(); // conhece a branch e o SHA

        client.putRoot(new JSONObject("{\"apps\":{\"x\":{\"name\":\"Novo\",\"apkUrl\":\"https://e.com/a.apk\"}}}"));

        assertEquals(1, puts.get());
        JSONObject body = lastPut.get();
        assertEquals("main", body.getString("branch"));
        assertEquals("sha-1", body.getString("sha"));
        assertTrue(body.getString("message").contains("Simple Downloader"));
        String decoded = new String(Base64Codec.decode(body.getString("content")), UTF8);
        assertEquals("Novo", new JSONObject(decoded).getJSONObject("apps").getJSONObject("x").getString("name"));
        assertEquals("Bearer good-token", server.requests().get(server.requests().size() - 1).header("Authorization"));
    }

    @Test
    public void writeWithoutExistingFileOmitsTheSha() throws Exception {
        missingRefs.add("main");
        missingRefs.add("fallback");

        client("good-token").putRoot(new JSONObject("{\"apps\":{}}"));

        assertEquals(1, puts.get());
        assertFalse(lastPut.get().has("sha"));
        assertEquals("main", lastPut.get().getString("branch"));
    }

    @Test
    public void writeRetriesAfterAConflict() throws Exception {
        conflictOnce.set(true);
        GitHubHubClient client = client("good-token");
        client.fetch();

        client.putRoot(new JSONObject("{\"apps\":{}}"));

        assertEquals("deveria tentar de novo apos o 409", 2, puts.get());
    }

    @Test
    public void writeWithInvalidTokenFails() throws Exception {
        try {
            client("bad-token").putRoot(new JSONObject("{\"apps\":{}}"));
            fail("deveria falhar");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("permissao"));
        }
    }

    @Test
    public void readAfterWriteDoesNotUseTheOldEtag() throws Exception {
        GitHubHubClient client = client("good-token");
        client.fetch();
        client.putRoot(new JSONObject("{\"apps\":{}}"));

        client.fetch();

        TestHttpServer.Request last = server.requests().get(server.requests().size() - 1);
        assertNull("o ETag antigo nao vale mais", last.header("If-None-Match"));
    }

    // ------------------------------------------------------------------
    // Token
    // ------------------------------------------------------------------

    @Test
    public void tokenVerificationReportsWritePermission() throws Exception {
        GitHubHubClient.TokenInfo info = client("good-token").verifyToken();
        assertTrue(info.valid);
        assertTrue(info.canWrite);
        assertEquals("com permissao informada nao precisa gravar nada", 0, blobPosts.get());
    }

    @Test
    public void tokenVerificationProbesWriteWhenPermissionsAreNotReported() throws Exception {
        repoPermissions.set("{\"name\":\"SIMPLE-DOWNLOADER\"}");
        GitHubHubClient.TokenInfo info = client("good-token").verifyToken();
        assertTrue(info.valid);
        assertTrue(info.canWrite);
        assertEquals(1, blobPosts.get());
        assertEquals("o blob de teste deve ser apagado", 1, blobDeletes.get());
    }

    @Test
    public void tokenVerificationReportsNoWriteWhenTheProbeIsForbidden() throws Exception {
        repoPermissions.set("{\"permissions\":{\"push\":false}}");
        blobAllowed.set(false);
        GitHubHubClient.TokenInfo info = client("good-token").verifyToken();
        assertTrue(info.valid);
        assertFalse(info.canWrite);
        assertEquals(1, blobPosts.get());
        assertEquals(0, blobDeletes.get());
    }

    @Test
    public void tokenVerificationReportsInvalidToken() throws Exception {
        GitHubHubClient.TokenInfo info = client("bad-token").verifyToken();
        assertFalse(info.valid);
        assertFalse(info.canWrite);
    }

    @Test
    public void tokenVerificationWithoutToken() throws Exception {
        GitHubHubClient.TokenInfo info = client("").verifyToken();
        assertFalse(info.valid);
        assertFalse(info.canWrite);
        assertTrue(info.message.contains("nao configurado"));
    }
}
