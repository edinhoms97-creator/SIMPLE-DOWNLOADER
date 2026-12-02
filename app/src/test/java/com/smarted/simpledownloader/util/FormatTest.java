package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Locale;

/** Testes da formatacao de tamanhos exibida na barra de progresso. */
public class FormatTest {

    private Locale previous;

    @Before
    public void useDotAsDecimalSeparator() {
        previous = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @After
    public void restoreLocale() {
        Locale.setDefault(previous);
    }

    @Test
    public void formatsBytes() {
        assertEquals("0 B", Format.bytes(0));
        assertEquals("512 B", Format.bytes(512));
        assertEquals("1.0 KB", Format.bytes(1024));
        assertEquals("1.5 KB", Format.bytes(1536));
    }

    @Test
    public void formatsMegabytesAndGigabytes() {
        assertEquals("1.0 MB", Format.bytes(1024L * 1024L));
        assertEquals("25.0 MB", Format.bytes(25L * 1024L * 1024L));
        assertEquals("1.00 GB", Format.bytes(1024L * 1024L * 1024L));
    }
}
