package com.smarted.simpledownloader.net;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.LruCache;
import android.widget.ImageView;

import com.smarted.simpledownloader.R;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Carregador de icones dos apps.
 *
 *  - Cache em memoria (LruCache) e em disco (pasta de cache do app);
 *  - Aceita URL http(s) ou data URI (imagem enviada pelo painel administrativo);
 *  - Nao usa bibliotecas de imagem: apenas BitmapFactory.
 */
public final class IconLoader {

    private static final int MAX_MEMORY_BYTES = 6 * 1024 * 1024;
    private static final int TARGET_PX = 256;
    private static final int MAX_DOWNLOAD_BYTES = 4 * 1024 * 1024;

    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(MAX_MEMORY_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private IconLoader() {
    }

    /** Exibe o icone da URL no ImageView (ou o icone padrao enquanto carrega). */
    public static void load(final ImageView view, final String source) {
        final String key = source == null ? "" : source.trim();
        view.setTag(R.id.tag_icon, key);

        Bitmap cached = key.isEmpty() ? null : MEMORY.get(key);
        if (cached != null) {
            show(view, cached);
            return;
        }

        showPlaceholder(view);
        if (key.isEmpty()) {
            return;
        }

        final Context context = view.getContext().getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = loadSync(context, key);
                if (bitmap == null) {
                    return;
                }
                MEMORY.put(key, bitmap);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(view.getTag(R.id.tag_icon))) {
                            show(view, bitmap);
                        }
                    }
                });
            }
        });
    }

    private static void show(ImageView view, Bitmap bitmap) {
        view.setPadding(0, 0, 0, 0);
        view.setImageBitmap(bitmap);
    }

    private static void showPlaceholder(ImageView view) {
        int padding = view.getResources().getDimensionPixelSize(R.dimen.card_icon) / 4;
        view.setPadding(padding, padding, padding, padding);
        view.setImageResource(R.drawable.ic_download);
    }

    private static Bitmap loadSync(Context context, String source) {
        try {
            byte[] bytes;
            if (source.startsWith("data:")) {
                int comma = source.indexOf(',');
                if (comma < 0) {
                    return null;
                }
                bytes = Base64.decode(source.substring(comma + 1), Base64.DEFAULT);
            } else {
                bytes = readFromDisk(context, source);
                if (bytes == null) {
                    bytes = download(source);
                    if (bytes == null) {
                        return null;
                    }
                    writeToDisk(context, source, bytes);
                }
            }
            return decode(bytes);
        } catch (Exception e) {
            return null;
        }
    }

    /** Decodifica limitando o tamanho (evita desperdicio de memoria com imagens grandes). */
    private static Bitmap decode(byte[] bytes) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);

        int sample = 1;
        int smallest = Math.min(bounds.outWidth, bounds.outHeight);
        while (smallest / sample > TARGET_PX) {
            sample *= 2;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private static byte[] download(String source) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(source).openConnection();
        try {
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            if (conn.getResponseCode() != 200) {
                return null;
            }
            InputStream in = conn.getInputStream();
            try {
                return readAll(in, MAX_DOWNLOAD_BYTES);
            } finally {
                in.close();
            }
        } finally {
            conn.disconnect();
        }
    }

    /** Le o stream ate o fim; devolve null se passar de maxBytes (imagem grande demais). */
    public static byte[] readAll(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            if (out.size() > maxBytes) {
                return null;
            }
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------
    // Cache em disco
    // ------------------------------------------------------------------

    private static File cacheFile(Context context, String source) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(source.getBytes("UTF-8"));
            StringBuilder name = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                name.append(Character.forDigit((b >> 4) & 0xF, 16));
                name.append(Character.forDigit(b & 0xF, 16));
            }
            File dir = new File(context.getCacheDir(), "icons");
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }
            return new File(dir, name.toString());
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readFromDisk(Context context, String source) {
        File file = cacheFile(context, source);
        if (file == null || !file.isFile()) {
            return null;
        }
        try {
            FileInputStream in = new FileInputStream(file);
            try {
                return readAll(in, MAX_DOWNLOAD_BYTES);
            } finally {
                in.close();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static void writeToDisk(Context context, String source, byte[] bytes) {
        File file = cacheFile(context, source);
        if (file == null) {
            return;
        }
        try {
            FileOutputStream out = new FileOutputStream(file);
            try {
                out.write(bytes);
            } finally {
                out.close();
            }
        } catch (IOException ignored) {
            // Falha de cache nao impede a exibicao do icone.
        }
    }
}
