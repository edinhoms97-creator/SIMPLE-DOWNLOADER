package com.smarted.simpledownloader.util;

import java.util.concurrent.ThreadLocalRandom;

/** Gerador de IDs unicos para novos apps (aceitos como chave no Realtime Database). */
public final class Ids {

    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";

    private Ids() {
    }

    /**
     * Formato: &lt;timestamp em base36&gt;-&lt;8 caracteres aleatorios&gt;.
     * O prefixo temporal mantem a ordem cronologica de criacao.
     */
    public static String newId() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        StringBuilder sb = new StringBuilder(24);
        sb.append(Long.toString(System.currentTimeMillis(), 36)).append('-');
        for (int i = 0; i < 8; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
