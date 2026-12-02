package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Testes da normalizacao de links de download (Dropbox com dl=0 ou dl=1). */
public class DownloadLinksTest {

    private static final String DROPBOX =
            "https://www.dropbox.com/scl/fi/58dq0ggb9ud769426edhf/SMARTEDTV.apk"
                    + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&st=op91l6d1&dl=";

    @Test
    public void dropboxPreviewLinkBecomesDirectDownload() {
        assertEquals(DROPBOX + "1", DownloadLinks.normalize(DROPBOX + "0"));
    }

    @Test
    public void dropboxDirectLinkIsKept() {
        assertEquals(DROPBOX + "1", DownloadLinks.normalize(DROPBOX + "1"));
    }

    @Test
    public void dropboxLinkWithoutDlParameterGetsDlOne() {
        assertEquals("https://www.dropbox.com/s/abc123/app.apk?dl=1",
                DownloadLinks.normalize("https://www.dropbox.com/s/abc123/app.apk"));
        assertEquals("https://www.dropbox.com/s/abc123/app.apk?dl=1",
                DownloadLinks.normalize("https://www.dropbox.com/s/abc123/app.apk?dl=0"));
    }

    @Test
    public void otherParametersArePreserved() {
        assertEquals("https://www.dropbox.com/scl/fi/xyz/app.apk?rlkey=abc&dl=1&st=token",
                DownloadLinks.normalize("https://www.dropbox.com/scl/fi/xyz/app.apk?rlkey=abc&dl=0&st=token"));
        assertEquals("https://www.dropbox.com/scl/fi/xyz/app.apk?dl=1&rlkey=abc",
                DownloadLinks.normalize("https://www.dropbox.com/scl/fi/xyz/app.apk?dl=0&rlkey=abc"));
    }

    @Test
    public void hostIsRecognizedRegardlessOfCaseAndSubdomain() {
        assertEquals("https://dropbox.com/s/abc/app.apk?dl=1",
                DownloadLinks.normalize("https://dropbox.com/s/abc/app.apk?dl=0"));
        assertEquals("https://WWW.DROPBOX.COM/s/abc/app.apk?dl=1",
                DownloadLinks.normalize("https://WWW.DROPBOX.COM/s/abc/app.apk?dl=0"));
        assertEquals("https://dl.dropbox.com/s/abc/app.apk?dl=1",
                DownloadLinks.normalize("https://dl.dropbox.com/s/abc/app.apk?dl=0"));
    }

    @Test
    public void lookalikeHostsAreNotTouched() {
        String url = "https://www.dropbox.com.evil.example/s/abc/app.apk?dl=0";
        assertEquals(url, DownloadLinks.normalize(url));
        String other = "https://meusite.com/app.apk?dl=0";
        assertEquals(other, DownloadLinks.normalize(other));
    }

    @Test
    public void otherLinksAreKeptAsTyped() {
        String url = "https://exemplo.com/app.apk?dl=0&token=1";
        assertEquals(url, DownloadLinks.normalize(url));
        assertEquals("http://exemplo.com/app.apk", DownloadLinks.normalize("  http://exemplo.com/app.apk  "));
        assertEquals("", DownloadLinks.normalize(null));
        assertEquals("", DownloadLinks.normalize("   "));
        assertEquals("ftp://exemplo.com/app.apk", DownloadLinks.normalize("ftp://exemplo.com/app.apk"));
    }

    @Test
    public void fragmentIsPreserved() {
        assertEquals("https://www.dropbox.com/s/abc/app.apk?dl=1#top",
                DownloadLinks.normalize("https://www.dropbox.com/s/abc/app.apk?dl=0#top"));
    }
}
