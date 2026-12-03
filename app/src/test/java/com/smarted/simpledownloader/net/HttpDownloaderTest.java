package com.smarted.simpledownloader.net;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.smarted.simpledownloader.testing.TestHttpServer;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Testes do download por HTTP (net.HttpDownloader) com um servidor local. */
public class HttpDownloaderTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private TestHttpServer server;

    @Before
    public void setUp() throws IOException {
        server = new TestHttpServer();
        server.start();
    }

    @After
    public void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    private static byte[] randomBytes(int size) {
        byte[] data = new byte[size];
        new Random(size).nextBytes(data);
        return data;
    }

    /** Cria um APK de teste: um ZIP com AndroidManifest.xml e mais de 1 KB. */
    static byte[] fakeApk() {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ZipOutputStream zip = new ZipOutputStream(out);
            zip.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            zip.write("<manifest package=\"com.teste\" />".getBytes("UTF-8"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("classes.dex"));
            zip.write(randomBytes(4096));
            zip.closeEntry();
            zip.close();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private File target(String name) throws IOException {
        return new File(folder.getRoot(), name);
    }

    @Test
    public void downloadsWholeFileAndReportsProgress() throws Exception {
        final byte[] body = randomBytes(300 * 1024);
        server.on("GET", "/app.apk", request -> TestHttpServer.Response.ok(body));

        File file = target("app.apk");
        final AtomicLong lastDownloaded = new AtomicLong();
        final AtomicInteger calls = new AtomicInteger();
        HttpDownloader.download(server.url("/app.apk"), file, (downloaded, total) -> {
            lastDownloaded.set(downloaded);
            calls.incrementAndGet();
        }, null);

        assertTrue(file.isFile());
        assertArrayEquals(body, readAll(file));
        assertEquals(body.length, lastDownloaded.get());
        assertTrue(calls.get() >= 2);
        assertFalse(new File(file.getParentFile(), "app.apk.part").exists());
        // Enviou um User-Agent de navegador.
        assertNotNull(server.requests().get(0).header("User-Agent"));
        assertTrue(server.requests().get(0).header("User-Agent").contains("Mozilla"));
    }

    @Test
    public void followsRedirectsOnSameHost() throws Exception {
        final byte[] body = randomBytes(8192);
        server.on("GET", "/a", request -> TestHttpServer.Response.redirect("/b"));
        server.on("GET", "/b", request -> TestHttpServer.Response.ok(body));

        File file = target("app.apk");
        HttpDownloader.download(server.url("/a"), file, null, null);
        assertArrayEquals(body, readAll(file));
        assertEquals(2, server.requests().size());
    }

    @Test
    public void followsRedirectToAnotherHostKeepingQuery() throws Exception {
        final byte[] body = randomBytes(8192);
        TestHttpServer other = new TestHttpServer();
        other.on("GET", "/final", request -> TestHttpServer.Response.ok(body));
        other.start();
        try {
            server.on("GET", "/a", request -> TestHttpServer.Response.redirect(
                    other.url("/final") + "?rlkey=abc&dl=1"));
            File file = target("app.apk");
            HttpDownloader.download(server.url("/a"), file, null, null);
            assertArrayEquals(body, readAll(file));
            assertEquals("rlkey=abc&dl=1", other.requests().get(0).query);
        } finally {
            other.close();
        }
    }

    @Test
    public void httpErrorCarriesCodeAndHost() throws Exception {
        server.on("GET", "/app.apk", request -> TestHttpServer.Response.status(400));
        File file = target("app.apk");
        try {
            HttpDownloader.download(server.url("/app.apk"), file, null, null);
            fail("deveria falhar");
        } catch (DownloadException e) {
            assertEquals(DownloadException.Kind.HTTP, e.kind);
            assertEquals(400, e.httpCode);
            assertEquals("127.0.0.1", e.host);
        }
        assertFalse(file.exists());
    }

    @Test
    public void htmlPageIsRejectedWithoutSaving() throws Exception {
        server.on("GET", "/app.apk", request -> TestHttpServer.Response.html("<html>visualizacao</html>"));
        File file = target("app.apk");
        try {
            HttpDownloader.download(server.url("/app.apk"), file, null, null);
            fail("deveria falhar");
        } catch (DownloadException e) {
            assertEquals(DownloadException.Kind.NOT_APK, e.kind);
        }
        assertFalse(file.exists());
    }

    @Test
    public void connectionDroppedInTheMiddleIsRejected() throws Exception {
        final byte[] body = randomBytes(64 * 1024);
        server.on("GET", "/app.apk", request -> {
            TestHttpServer.Response response = TestHttpServer.Response.ok(body);
            response.dropHalf = true;
            return response;
        });
        File file = target("app.apk");
        try {
            HttpDownloader.download(server.url("/app.apk"), file, null, null);
            fail("deveria falhar");
        } catch (DownloadException e) {
            assertTrue("tipo inesperado: " + e.kind,
                    e.kind == DownloadException.Kind.INCOMPLETE || e.kind == DownloadException.Kind.NETWORK);
        }
        assertFalse(file.exists());
        assertFalse(new File(file.getParentFile(), "app.apk.part").exists());
    }

    @Test
    public void emptyResponseIsRejected() throws Exception {
        server.on("GET", "/app.apk", request -> TestHttpServer.Response.ok(new byte[0]));
        File file = target("app.apk");
        try {
            HttpDownloader.download(server.url("/app.apk"), file, null, null);
            fail("deveria falhar");
        } catch (DownloadException e) {
            assertEquals(DownloadException.Kind.NOT_APK, e.kind);
        }
        assertFalse(file.exists());
    }

    @Test
    public void cancelStopsAndRemovesPartialFile() throws Exception {
        final byte[] body = randomBytes(2 * 1024 * 1024);
        server.on("GET", "/app.apk", request -> TestHttpServer.Response.ok(body));
        File file = target("app.apk");
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        try {
            HttpDownloader.download(server.url("/app.apk"), file, (downloaded, total) -> cancelled.set(true),
                    cancelled::get);
            fail("deveria ser cancelado");
        } catch (DownloadException e) {
            assertEquals(DownloadException.Kind.CANCELLED, e.kind);
        }
        assertFalse(file.exists());
        assertFalse(new File(file.getParentFile(), "app.apk.part").exists());
    }

    @Test
    public void replacesPreviousFile() throws Exception {
        final byte[] body = randomBytes(4096);
        server.on("GET", "/app.apk", request -> TestHttpServer.Response.ok(body));
        File file = target("app.apk");
        FileOutputStream out = new FileOutputStream(file);
        out.write(randomBytes(128));
        out.close();

        HttpDownloader.download(server.url("/app.apk"), file, null, null);
        assertArrayEquals(body, readAll(file));
    }

    @Test
    public void invalidUrlFails() throws Exception {
        File file = target("app.apk");
        try {
            HttpDownloader.download("nao-e-uma-url", file, null, null);
            fail("deveria falhar");
        } catch (DownloadException e) {
            assertEquals(DownloadException.Kind.NETWORK, e.kind);
        }
        try {
            HttpDownloader.download("", file, null, null);
            fail("deveria falhar");
        } catch (DownloadException e) {
            assertEquals(DownloadException.Kind.EMPTY, e.kind);
        }
        assertTrue(server.requests().isEmpty());
    }

    static byte[] readAll(File file) throws IOException {
        java.io.InputStream in = new java.io.FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
