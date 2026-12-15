package com.smarted.simpledownloader.util;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Credenciais do painel administrativo.
 *
 * O usuario e a senha NAO ficam em texto puro no APK: sao comparados por hash
 * (SHA-256 com sal fixo e 4096 iteracoes).
 *
 * Credenciais atuais:
 *   usuario: admin1997
 *   senha:   admin577
 *
 * Para trocar, gere os novos hashes com `python3 tools/admin_hash.py <usuario> <senha>`
 * e substitua USER_HASH e PASS_HASH.
 */
public final class AdminAuth {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String SALT = "smarted-simple-downloader-v1";
    private static final int ITERATIONS = 4096;

    private static final String USER_HASH = "2fe07668a487de5c52a8fb7e13d50b2a10c6579e3ede6b05391fc26577dfa08d";
    private static final String PASS_HASH = "83418a7d7eb7b860206fc63f6d00d855a1a1c61740865069099a2b388f0bb5f3";

    private AdminAuth() {
    }

    /** true se usuario e senha conferem. */
    public static boolean check(String user, String password) {
        if (user == null || password == null) {
            return false;
        }
        return constantTimeEquals(hash(user), USER_HASH) && constantTimeEquals(hash(password), PASS_HASH);
    }

    /** Hash SHA-256 (sal + valor) repetido ITERATIONS vezes, em hexadecimal. */
    public static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] data = (SALT + value).getBytes(UTF8);
            for (int i = 0; i < ITERATIONS; i++) {
                data = digest.digest(data);
            }
            StringBuilder sb = new StringBuilder(data.length * 2);
            for (byte b : data) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponivel", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }
}
