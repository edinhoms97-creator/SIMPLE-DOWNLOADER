package com.smarted.simpledownloader.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
 * Le o hub.json real, confere o token e exercita a gravacao completa (criar, ler,
 * 304, atualizar e apagar) em uma branch temporaria, removida no final. Nao altera
 * o hub.json nem o historico da branch informada.
 */
public class GitHubHubClientLiveTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String TOKEN = System.getenv("SD_GITHUB_TOKEN");
    private static final String REF = System.getenv("SD_GITHUB_REF");

    private final StringBuilder report = new StringBuilder();

    private static GitHubHubClient client(String path, String token, String... refs) {
        return new GitHubHubClient(BackendConfig.apiBase(), BackendConfig.rawBase(), path, refs,
                BackendConfig.USER_AGENT, token);
    }

    @Test
    public void readsAndWritesTheRealRepository() throws Exception {
        Assume.assumeTrue("defina SD_GITHUB_TOKEN e SD_GITHUB_REF",
                TOKEN != null && !TOKEN.isEmpty() && REF != null && !REF.isEmpty());

        long stamp = System.currentTimeMillis();
        String path = ".ci-write-test-" + stamp + ".json";
        String branch = "ci-write-test-" + stamp;
        try {
            // 1) O hub.json real do repositorio e legivel sem token.
            GitHubHubClient hub = client(BackendConfig.PATH, "", BackendConfig.refs());
            JSONObject hubRoot = hub.fetch();
            assertNotNull(hubRoot);
            List<AppItem> items = JsonMapper.parseApps(hubRoot);
            report.append("hub.json lido do GitHub (branch ").append(hub.getCurrentRef()).append("): ")
                    .append(items.size()).append(" apps\n");
            for (AppItem item : items) {
                report.append(" - ").append(item.name).append(" | ").append(item.packageName)
                        .append(" | ").append(item.apkUrl).append('\n');
            }

            // 2) Token: valido e com permissao de escrita.
            GitHubHubClient client = client(path, TOKEN, branch);
            GitHubHubClient.TokenInfo info = client.verifyToken();
            report.append("token: valid=").append(info.valid).append(" canWrite=").append(info.canWrite)
                    .append(" (").append(info.message).append(")\n");
            assertTrue(info.message, info.valid);
            assertTrue(info.message, info.canWrite);

            // 3) Branch temporaria a partir da branch informada.
            createBranch(branch);
            report.append("branch temporaria: ").append(branch).append('\n');

            // 4) Cria o arquivo.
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

            // 5) Le de volta.
            JSONObject read = client.fetch();
            assertNotNull(read);
            assertEquals("Teste", read.getJSONObject("apps").getJSONObject("x").getString("name"));

            // 6) Segunda leitura: nada mudou (304).
            assertNull(client.fetch());

            // 7) Atualiza.
            app.put("name", "Teste 2");
            client.putRoot(root);
            assertEquals("Teste 2", client.fetch().getJSONObject("apps").getJSONObject("x").getString("name"));

            // 8) Apaga o arquivo.
            deleteFile(path, branch);
            report.append("gravacao, leitura, 304, atualizacao e exclusao: OK\n");
        } catch (Throwable t) {
            report.append("FALHOU: ").append(t).append('\n');
            throw t;
        } finally {
            deleteBranch(branch);
            writeReport(report.toString());
        }
    }

    /** Cria a branch temporaria a partir do commit atual da branch informada. */
    private static void createBranch(String branch) throws Exception {
        JSONObject head = request("GET", "/git/ref/heads/" + REF, null);
        JSONObject body = new JSONObject();
        body.put("ref", "refs/heads/" + branch);
        body.put("sha", head.getJSONObject("object").getString("sha"));
        JSONObject created = request("POST", "/git/refs", body);
        assertEquals("refs/heads/" + branch, created.getString("ref"));
    }

    /** Remove a branch temporaria (limpeza: nunca lanca). */
    private static void deleteBranch(String branch) {
        try {
            request("DELETE", "/git/refs/heads/" + branch, null);
        } catch (Exception ignored) {
            // A branch nao foi criada ou ja foi removida.
        }
    }

    private static void deleteFile(String path, String branch) throws Exception {
        JSONObject current = request("GET", "/contents/" + path + "?ref=" + branch, null);
        String sha = current.optString("sha", "");
        assertFalse("o arquivo de teste deveria existir", sha.isEmpty());
        JSONObject body = new JSONObject();
        body.put("message", "Remove arquivo temporario de teste");
        body.put("sha", sha);
        body.put("branch", branch);
        request("DELETE", "/contents/" + path, body);
    }

    /** Chamada REST crua, para o que o cliente do app nao faz (branches e exclusao). */
    private static JSONObject request(String method, String path, JSONObject body) throws Exception {
        byte[] payload = body == null ? null : body.toString().getBytes(UTF8);
        HttpURLConnection conn = (HttpURLConnection) new URL(BackendConfig.apiBase() + path).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        conn.setRequestProperty("User-Agent", BackendConfig.USER_AGENT);
        conn.setRequestProperty("Authorization", "Bearer " + TOKEN);
        try {
            if (payload != null) {
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(payload.length);
                OutputStream out = conn.getOutputStream();
                try {
                    out.write(payload);
                } finally {
                    out.close();
                }
            }
            int code = conn.getResponseCode();
            String text = Http.readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code >= 400) {
                throw new IllegalStateException(method + " " + path + " -> HTTP " + code + " " + text);
            }
            return text.isEmpty() ? new JSONObject() : new JSONObject(text);
        } finally {
            conn.disconnect();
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
}
