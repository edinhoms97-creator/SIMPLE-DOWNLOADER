package com.smarted.simpledownloader.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.util.Base64;

import com.smarted.simpledownloader.net.IconLoader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Converte uma imagem escolhida no aparelho em um data URI compacto
 * (no maximo 192 px, PNG ou JPEG) para guardar junto do app no banco.
 * Assim o painel aceita "URL ou upload" sem precisar de um servidor de arquivos.
 */
public final class IconUtils {

    public static final int RESULT_OK = 0;
    public static final int RESULT_TOO_LARGE = 1;
    public static final int RESULT_FAILED = 2;

    private static final int MAX_SOURCE_BYTES = 12 * 1024 * 1024;
    private static final int DECODE_TARGET_PX = 384;
    private static final int MAX_DIMENSION_PX = 192;
    private static final int MAX_PNG_BYTES = 100 * 1024;
    private static final int MAX_DATA_BYTES = 150 * 1024;

    /** Resultado da conversao: status + data URI (quando RESULT_OK). */
    public static final class Result {
        public final int status;
        public final String dataUri;

        Result(int status, String dataUri) {
            this.status = status;
            this.dataUri = dataUri;
        }
    }

    private IconUtils() {
    }

    public static Result encode(Context context, Uri uri) {
        try {
            InputStream in = context.getContentResolver().openInputStream(uri);
            if (in == null) {
                return new Result(RESULT_FAILED, null);
            }
            byte[] bytes;
            try {
                bytes = IconLoader.readAll(in, MAX_SOURCE_BYTES);
            } finally {
                in.close();
            }
            if (bytes == null) {
                return new Result(RESULT_TOO_LARGE, null);
            }

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return new Result(RESULT_FAILED, null);
            }

            int sample = 1;
            int smallest = Math.min(bounds.outWidth, bounds.outHeight);
            while (smallest / sample > DECODE_TARGET_PX) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap == null) {
                return new Result(RESULT_FAILED, null);
            }

            Bitmap scaled = scale(bitmap, MAX_DIMENSION_PX);
            byte[] data = compress(scaled, Bitmap.CompressFormat.PNG, 100);
            String mime = "image/png";
            if (data.length > MAX_PNG_BYTES) {
                // Fotos ficam grandes em PNG: usa JPEG sobre fundo branco.
                data = compress(flatten(scaled), Bitmap.CompressFormat.JPEG, 85);
                mime = "image/jpeg";
            }
            if (data.length > MAX_DATA_BYTES) {
                return new Result(RESULT_TOO_LARGE, null);
            }
            return new Result(RESULT_OK, "data:" + mime + ";base64," + Base64.encodeToString(data, Base64.NO_WRAP));
        } catch (Exception e) {
            return new Result(RESULT_FAILED, null);
        } catch (OutOfMemoryError e) {
            return new Result(RESULT_FAILED, null);
        }
    }

    private static Bitmap scale(Bitmap bitmap, int max) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= max && height <= max) {
            return bitmap;
        }
        float ratio = Math.min(max / (float) width, max / (float) height);
        return Bitmap.createScaledBitmap(bitmap,
                Math.max(1, Math.round(width * ratio)),
                Math.max(1, Math.round(height * ratio)), true);
    }

    private static Bitmap flatten(Bitmap bitmap) {
        Bitmap output = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(bitmap, 0, 0, null);
        return output;
    }

    private static byte[] compress(Bitmap bitmap, Bitmap.CompressFormat format, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(format, quality, out);
        return out.toByteArray();
    }
}
