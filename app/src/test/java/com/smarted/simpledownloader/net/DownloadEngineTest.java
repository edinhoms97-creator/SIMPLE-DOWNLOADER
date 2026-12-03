package com.smarted.simpledownloader.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.smarted.simpledownloader.install.ApkFiles;
import com.smarted.simpledownloader.testing.TestHttpServer;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Testes da sequencia de tentativas de download (net.DownloadEngine): o APK so e
 * aceito quando uma das URLs entrega um arquivo inteiro e valido.
 */
public class DownloadEngineTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private TestHttpServer server;
    private final AtomicReference<File> finished = new AtomicReference<>();
    private final AtomicReference<DownloadException> error = new AtomicReference<>();

    private final DownloadEngine.Callback callback = new DownloadEngine.Callback() {
        @Override
        public void onProgress(long downloaded, long total) {
        }

        @Override
        public void onFinished(File apk) {
            finished.set(apk);
        }

        @Override
        public void onError(DownloadException e) {
            error.set(e);
        }
    };

    @Before
    public void setUp() throws IOException {
        server = new TestHttpServer();
        server.start();
        finished.set(null);
        error.set(null);
    }

    @After
    public void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    private File target() throws IOException {
        return new File(folder.getRoot(), "app.apk");
    }

    @Test
    public void firstUrlWinsWhenItDeliversAnApk() throws Exception {
        server.on("GET", "/ok.apk", request -> TestHttpServer.Response.ok(HttpDownloaderTest.fakeApk()));
        File file = target();

        DownloadEngine.run(Collections.singletonList(server.url("/ok.apk")), file, null, callback);

        assertNotNull(finished.get());
        assertNull(error.get());
        assertTrue(ApkFiles.isValidApk(file));
        assertEquals(1, server.requests().size());
    }

    @Test
    public void fallsBackToNextUrlAfterHttpError() throws Exception {
        // Como o link do Dropbox que respondia 400: a proxima forma do link funciona.
        server.on("GET", "/bad.apk", request -> TestHttpServer.Response.status(400));
        server.on("GET", "/good.apk", request -> TestHttpServer.Response.ok(HttpDownloaderTest.fakeApk()));
        File file = target();

        DownloadEngine.run(Arrays.asList(server.url("/bad.apk"), server.url("/good.apk")), file, null, callback);

        assertNotNull(finished.get());
        assertNull(error.get());
        assertTrue(ApkFiles.isValidApk(file));
        assertEquals(2, server.requests().size());
    }

    @Test
    public void fallsBackWhenServerReturnsHtmlPage() throws Exception {
        server.on("GET", "/page", request -> TestHttpServer.Response.html("<html>Dropbox</html>"));
        server.on("GET", "/file.apk", request -> TestHttpServer.Response.ok(HttpDownloaderTest.fakeApk()));
        File file = target();

        DownloadEngine.run(Arrays.asList(server.url("/page"), server.url("/file.apk")), file, null, callback);

        assertNotNull(finished.get());
        assertNull(error.get());
    }

    @Test
    public void fallsBackWhenFileIsNotAnApk() throws Exception {
        byte[] notApk = new byte[4096];
        Arrays.fill(notApk, (byte) 7);
        server.on("GET", "/fake.apk", request -> TestHttpServer.Response.ok(notApk));
        server.on("GET", "/real.apk", request -> TestHttpServer.Response.ok(HttpDownloaderTest.fakeApk()));
        File file = target();

        DownloadEngine.run(Arrays.asList(server.url("/fake.apk"), server.url("/real.apk")), file, null, callback);

        assertNotNull(finished.get());
        assertNull(error.get());
        assertTrue(ApkFiles.isValidApk(file));
    }

    @Test
    public void reportsFirstErrorWhenEveryUrlFails() throws Exception {
        server.on("GET", "/a.apk", request -> TestHttpServer.Response.status(400));
        server.on("GET", "/b.apk", request -> TestHttpServer.Response.status(403));
        File file = target();

        DownloadEngine.run(Arrays.asList(server.url("/a.apk"), server.url("/b.apk")), file, null, callback);

        assertNull(finished.get());
        assertNotNull(error.get());
        assertEquals(DownloadException.Kind.HTTP, error.get().kind);
        assertEquals(400, error.get().httpCode);
        assertFalse(file.exists());
    }

    @Test
    public void invalidApkIsDeletedAndReported() throws Exception {
        byte[] notApk = new byte[4096];
        Arrays.fill(notApk, (byte) 3);
        server.on("GET", "/fake.apk", request -> TestHttpServer.Response.ok(notApk));
        File file = target();

        DownloadEngine.run(Collections.singletonList(server.url("/fake.apk")), file, null, callback);

        assertNull(finished.get());
        assertNotNull(error.get());
        assertEquals(DownloadException.Kind.NOT_APK, error.get().kind);
        assertFalse(file.exists());
    }

    @Test
    public void doesNotRequestAnythingWhenCancelled() throws Exception {
        server.on("GET", "/ok.apk", request -> TestHttpServer.Response.ok(HttpDownloaderTest.fakeApk()));
        File file = target();
        final AtomicBoolean cancelled = new AtomicBoolean(true);

        DownloadEngine.run(Collections.singletonList(server.url("/ok.apk")), file, cancelled::get, callback);

        assertNull(finished.get());
        assertNotNull(error.get());
        assertEquals(DownloadException.Kind.CANCELLED, error.get().kind);
        assertTrue(server.requests().isEmpty());
    }

    @Test
    public void emptyUrlListIsReported() throws Exception {
        File file = target();
        DownloadEngine.run(Collections.<String>emptyList(), file, null, callback);
        assertNotNull(error.get());
        assertEquals(DownloadException.Kind.EMPTY, error.get().kind);

        DownloadEngine.run(null, file, null, callback);
        assertEquals(DownloadException.Kind.EMPTY, error.get().kind);
    }

    @Test
    public void previousFileIsNotKeptWhenDownloadFails() throws Exception {
        server.on("GET", "/bad.apk", request -> TestHttpServer.Response.status(400));
        File file = target();
        FileOutputStream out = new FileOutputStream(file);
        out.write(new byte[10]);
        out.close();

        DownloadEngine.run(Collections.singletonList(server.url("/bad.apk")), file, null, callback);

        assertNotNull(error.get());
        assertFalse(file.exists());
    }

    @Test
    public void urlsAreTriedInOrder() throws Exception {
        server.on("GET", "/1", request -> TestHttpServer.Response.status(404));
        server.on("GET", "/2", request -> TestHttpServer.Response.status(403));
        server.on("GET", "/3", request -> TestHttpServer.Response.ok(HttpDownloaderTest.fakeApk()));
        File file = target();
        List<String> urls = Arrays.asList(server.url("/1"), server.url("/2"), server.url("/3"));

        DownloadEngine.run(urls, file, null, callback);

        assertNotNull(finished.get());
        assertEquals(3, server.requests().size());
        assertEquals("/1", server.requests().get(0).path);
        assertEquals("/2", server.requests().get(1).path);
        assertEquals("/3", server.requests().get(2).path);
    }
}
