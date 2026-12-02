package com.smarted.simpledownloader.install;

import android.content.Context;
import android.os.Environment;

import com.smarted.simpledownloader.model.AppItem;

import java.io.File;
import java.util.regex.Pattern;

/** Pasta e nomes dos APKs baixados. */
public final class ApkFiles {

    public static final String MIME_APK = "application/vnd.android.package-archive";

    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9._-]+\\.apk");

    private ApkFiles() {
    }

    /**
     * Pasta de downloads do app. Usa o armazenamento externo privado (sem permissao)
     * e cai para o armazenamento interno se o externo nao estiver disponivel.
     */
    public static File dir(Context context) {
        File dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) {
            dir = new File(context.getFilesDir(), "downloads");
        }
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    /** Arquivo de destino do APK de um app (nome sanitizado + extensao .apk). */
    public static File fileFor(Context context, AppItem item) {
        String name = item.name == null ? "" : item.name.trim();
        StringBuilder safe = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                safe.append(c);
            } else if (c == ' ' || c == '-' || c == '_' || c == '.') {
                safe.append('_');
            }
        }
        if (safe.length() == 0) {
            safe.append("app");
        }
        if (safe.length() > 48) {
            safe.setLength(48);
        }
        return new File(dir(context), safe + ".apk");
    }

    /** true se o nome for seguro para o provedor de arquivos (sem separadores de caminho). */
    public static boolean isSafeName(String name) {
        return name != null && SAFE_NAME.matcher(name).matches();
    }
}
