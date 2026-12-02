package com.smarted.simpledownloader.install;

import android.content.Context;
import android.os.Environment;

import com.smarted.simpledownloader.model.AppItem;

import java.io.File;
import java.io.IOException;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Pasta, nomes e validacao dos APKs baixados. */
public final class ApkFiles {

    public static final String MIME_APK = "application/vnd.android.package-archive";

    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9._-]+\\.apk");
    private static final long MIN_APK_BYTES = 1024L;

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

    /**
     * true se o arquivo for um APK de verdade: um ZIP legivel ate o fim (o indice
     * interno fica no final do arquivo) que contem o AndroidManifest.xml.
     *
     * Um download incompleto ou uma pagina HTML salva com extensao .apk sao
     * reprovados aqui, antes de abrir o instalador.
     */
    public static boolean isValidApk(File file) {
        if (file == null || !file.isFile() || file.length() < MIN_APK_BYTES) {
            return false;
        }
        ZipFile zip = null;
        try {
            zip = new ZipFile(file);
            return zip.getEntry("AndroidManifest.xml") != null;
        } catch (IOException e) {
            return false;
        } finally {
            if (zip != null) {
                try {
                    zip.close();
                } catch (IOException ignored) {
                    // Nada a fazer.
                }
            }
        }
    }
}
