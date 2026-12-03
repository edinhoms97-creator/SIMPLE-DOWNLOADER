package com.smarted.simpledownloader.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.smarted.simpledownloader.config.BackendConfig;
import com.smarted.simpledownloader.model.AppItem;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.List;

/**
 * Teste ao vivo contra o GitHub de verdade (so roda quando SD_GITHUB_TOKEN e
 * SD_GITHUB_REF estao definidos, como no workflow de verificacao).
 *
 * Grava um arquivo temporario na branch informada, le, atualiza, apaga e confere
 * que o hub.json real do repositorio pode ser lido.
 */
public class GitHubHubClientLiveTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String TOKEN = System.getenv("SD_GITHUB_TOKEN");
    private static final String REF = System.getenv("SD_GITHUB_REF");

    private static GitHubHubClient client(String path, String token) {
        return new GitHubHubClient(BackendConfig.apiBase(), BackendConfig.rawBase(), path,
                new String[]{REF}, BackendConfig.USER_AGENT, token);
    }

    @Test
    public void readsAndWritesTheRealRepository() throws Exception {
        Assume.assumeTrue("defina SD_GITHUB_TOKEN e SD_GITHUB_REF",
                TOKEN != null && !TOKEN.isEmpty() && REF != null && !REF.isEmpty());

        String path = ".ci-write-test-" + System.currentTimeMillis() + ".json";
        try {
            GitHubHubClient client = client(path, TOKEN);

            // 1) Cria o arquivo.
            JSONObject app = new JSONObject();
            app.put("name", "Teste");
            app.put("apkUrl", "https://exemplo.com/a.apk");
            app.put("packageName", "");
            app.put("iconUrl", "");
            app.put("order", 0);
            app.put("updatedAt", 1L);
            JSONObject root = new JSONObject();
            root.put("apps", new JSONObject().put("x", app));
            client.putRoot(root);

            // 2) Le de volta.
            JSONObject read = client.fetch();
            assertNotNull(read);
            assertEquals("Teste", read.getJSONObject("apps").getJSONObject("x").getString("name"));

            // 3) Segunda leitura: nada mudou (304).
            assertNull(client.fetch());

            // 4) Atualiza.
            app.put("name", "Teste 2");
            client.putRoot(root);
            assertEquals("Teste 2", client.fetch().getJSONObject("apps").getJSONObject("x").getString("name"));

            // 5) Token: valido e com permissao de escrita.
            GitHubHubClient.TokenInfo info = client.verifyToken();
            assertTrue(info.message, info.valid);
            assertTrue(info.message, info.canWrite);

            // 6) O hub.json real do repositorio e legivel sem token.
            GitHubHubClient hub = new GitHubHubClient(BackendConfig.apiBase(), BackendConfig.rawBase(),
                    BackendConfig.PATH, BackendConfig.refs(), BackendConfig.USER_AGENT, "");
            JSONObject hubRoot = hub.fetch();
            assertNotNull(hubRoot);
            List<AppItem> items = JsonMapper.parseApps(hubRoot);
            StringBuilder report = new StringBuilder();
            report.append("hub.json lido do GitHub (branch ").append(hub.getCurrentRef()).append("): ")
                    .append(items.size()).append(" apps\n");
            for (AppItem item : items) {
                report.append(" - ").append(item.name).append(" | ").append(item.packageName)
                        .append(" | ").append(item.apkUrl).append('\n');
            }
            report.append("gravacao, leitura, 304, atualizacao e token: OK\n");
            writeReport(report.toString());
        } finally {
            delete(path);
        }
    }

    /** Deixa um resumo em build/live-test.txt para o log do workflow. */
    private static void writeReport(String text) {
        try {
            java.io.File file = new java.io.File("build/live-test.txt");
            java.io.FileOutputStream out = new java.io.FileOutputStream(file);
            try {
                out.write(text.getBytes(UTF8));
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
            // Apenas informativo.
        }
    }

    private static void delete(String path) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(
                BackendConfig.apiBase() + "/contents/" + path + "?ref=" + REF).openConnection();
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", BackendConfig.USER_AGENT);
        conn.setRequestProperty("Authorization", "Bearer " + TOKEN);
        String sha;
        try {
            if (conn.getResponseCode() == 404) {
                return;
            }
            sha = new JSONObject(Http.readAll(conn.getInputStream())).optString("sha", "");
        } finally {
            conn.disconnect();
        }
        if (sha.isEmpty()) {
            return;
        }
        JSONObject body = new JSONObject();
        body.put("message", "Remove arquivo temporario de teste");
        body.put("sha", sha);
        body.put("branch", REF);
        byte[] payload = body.toString().getBytes(UTF8);
        HttpURLConnection del = (HttpURLConnection) new URL(
                BackendConfig.apiBase() + "/contents/" + path).openConnection();
        del.setRequestMethod("DELETE");
        del.setRequestProperty("Accept", "application/vnd.github+json");
        del.setRequestProperty("User-Agent", BackendConfig.USER_AGENT);
        del.setRequestProperty("Authorization", "Bearer " + TOKEN);
        del.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        del.setDoOutput(true);
        del.setFixedLengthStreamingMode(payload.length);
        OutputStream out = del.getOutputStream();
        try {
            out.write(payload);
        } finally {
            out.close();
        }
        int code = del.getResponseCode();
        del.disconnect();
        assertTrue("DELETE deveria funcionar: " + code, code == 200);
    }
}
