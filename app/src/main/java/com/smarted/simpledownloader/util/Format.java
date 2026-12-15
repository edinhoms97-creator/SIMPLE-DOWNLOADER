package com.smarted.simpledownloader.util;

import java.util.Locale;

/** Formatacao de tamanhos de arquivo para a barra de progresso. */
public final class Format {

    private Format() {
    }

    public static String bytes(long value) {
        if (value < 1024L) {
            return value + " B";
        }
        if (value < 1024L * 1024L) {
            return String.format(Locale.getDefault(), "%.1f KB", value / 1024f);
        }
        if (value < 1024L * 1024L * 1024L) {
            return String.format(Locale.getDefault(), "%.1f MB", value / (1024f * 1024f));
        }
        return String.format(Locale.getDefault(), "%.2f GB", value / (1024f * 1024f * 1024f));
    }
}
