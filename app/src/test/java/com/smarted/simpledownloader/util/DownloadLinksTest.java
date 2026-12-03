package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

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

    // ------------------------------------------------------------------
    // variants(): formas do link a tentar, em ordem
    // ------------------------------------------------------------------

    @Test
    public void dropboxVariantsStartWithTheDirectHost() {
        List<String> variants = DownloadLinks.variants(DROPBOX + "0");
        assertEquals("https://dl.dropboxusercontent.com/scl/fi/58dq0ggb9ud769426edhf/SMARTEDTV.apk"
                + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&st=op91l6d1&dl=1", variants.get(0));
        assertEquals(DROPBOX + "1", variants.get(1));
    }

    @Test
    public void dropboxVariantsCoverTheKnownForms() {
        List<String> variants = DownloadLinks.variants(DROPBOX + "0");
        String base = "https://www.dropbox.com/scl/fi/58dq0ggb9ud769426edhf/SMARTEDTV.apk";
        String direct = "https://dl.dropboxusercontent.com/scl/fi/58dq0ggb9ud769426edhf/SMARTEDTV.apk";
        assertTrue(variants.contains(base + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&st=op91l6d1&dl=1"));
        assertTrue(variants.contains(base + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&dl=1"));
        assertTrue(variants.contains(direct + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&st=op91l6d1&dl=1"));
        assertTrue(variants.contains(direct + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&dl=1"));
        assertTrue(variants.contains(base + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&st=op91l6d1&raw=1"));
        assertTrue(variants.contains(direct + "?rlkey=u9k4ojts9ye2y1ohdmdhhg65e&st=op91l6d1&raw=1"));
        // Nenhuma forma repetida e nenhuma com dl=0.
        for (int i = 0; i < variants.size(); i++) {
            assertFalse(variants.get(i).contains("dl=0"));
            for (int j = i + 1; j < variants.size(); j++) {
                assertFalse(variants.get(i).equals(variants.get(j)));
            }
        }
    }

    @Test
    public void legacyDropboxLinkVariants() {
        List<String> variants = DownloadLinks.variants("https://www.dropbox.com/s/abc123/app.apk?dl=0");
        assertEquals("https://dl.dropboxusercontent.com/s/abc123/app.apk?dl=1", variants.get(0));
        assertTrue(variants.contains("https://www.dropbox.com/s/abc123/app.apk?dl=1"));
    }

    @Test
    public void otherHostsHaveASingleVariant() {
        List<String> variants = DownloadLinks.variants("https://exemplo.com/app.apk?dl=0");
        assertEquals(1, variants.size());
        assertEquals("https://exemplo.com/app.apk?dl=0", variants.get(0));
    }

    @Test
    public void emptyLinkHasNoVariants() {
        assertTrue(DownloadLinks.variants(null).isEmpty());
        assertTrue(DownloadLinks.variants("   ").isEmpty());
    }

    @Test
    public void hostExtraction() {
        assertEquals("www.dropbox.com", DownloadLinks.host("https://WWW.Dropbox.com/s/abc/app.apk?dl=1"));
        assertEquals("127.0.0.1", DownloadLinks.host("http://127.0.0.1:8080/app.apk"));
        assertEquals("exemplo.com", DownloadLinks.host("https://user:senha@exemplo.com/app.apk"));
        assertEquals("", DownloadLinks.host("app.apk"));
        assertEquals("", DownloadLinks.host(null));
    }
}
