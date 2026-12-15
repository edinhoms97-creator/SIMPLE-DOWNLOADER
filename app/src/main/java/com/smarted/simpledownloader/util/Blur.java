package com.smarted.simpledownloader.util;

/**
 * Borrado de imagem em Java puro (sem RenderScript nem APIs do Android), usado no
 * fundo de vidro fosco dos paineis. Trabalha com vetores de pixels ARGB.
 */
public final class Blur {

    private Blur() {
    }

    /**
     * Borrado em caixa (media movel) aplicado {@code passes} vezes, na horizontal e na
     * vertical. Pixels fora da imagem contam como repeticao da borda. Devolve um vetor
     * novo do mesmo tamanho; a entrada nao e alterada.
     */
    public static int[] boxBlur(int[] pixels, int width, int height, int radius, int passes) {
        if (pixels == null || width <= 0 || height <= 0 || pixels.length < width * height) {
            throw new IllegalArgumentException("imagem invalida");
        }
        int[] src = new int[width * height];
        System.arraycopy(pixels, 0, src, 0, width * height);
        if (radius <= 0 || passes <= 0) {
            return src;
        }
        int[] dst = new int[width * height];
        int window = 2 * radius + 1;
        int half = window / 2;
        for (int pass = 0; pass < passes; pass++) {
            horizontal(src, dst, width, height, radius, window, half);
            vertical(dst, src, width, height, radius, window, half);
        }
        return src;
    }

    private static void horizontal(int[] src, int[] dst, int width, int height,
                                   int radius, int window, int half) {
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int a = 0;
            int r = 0;
            int g = 0;
            int b = 0;
            for (int x = -radius; x <= radius; x++) {
                int c = src[row + clamp(x, width)];
                a += (c >>> 24) & 0xFF;
                r += (c >>> 16) & 0xFF;
                g += (c >>> 8) & 0xFF;
                b += c & 0xFF;
            }
            for (int x = 0; x < width; x++) {
                dst[row + x] = pack((a + half) / window, (r + half) / window,
                        (g + half) / window, (b + half) / window);
                int out = src[row + clamp(x - radius, width)];
                int in = src[row + clamp(x + radius + 1, width)];
                a += ((in >>> 24) & 0xFF) - ((out >>> 24) & 0xFF);
                r += ((in >>> 16) & 0xFF) - ((out >>> 16) & 0xFF);
                g += ((in >>> 8) & 0xFF) - ((out >>> 8) & 0xFF);
                b += (in & 0xFF) - (out & 0xFF);
            }
        }
    }

    private static void vertical(int[] src, int[] dst, int width, int height,
                                 int radius, int window, int half) {
        for (int x = 0; x < width; x++) {
            int a = 0;
            int r = 0;
            int g = 0;
            int b = 0;
            for (int y = -radius; y <= radius; y++) {
                int c = src[clamp(y, height) * width + x];
                a += (c >>> 24) & 0xFF;
                r += (c >>> 16) & 0xFF;
                g += (c >>> 8) & 0xFF;
                b += c & 0xFF;
            }
            for (int y = 0; y < height; y++) {
                dst[y * width + x] = pack((a + half) / window, (r + half) / window,
                        (g + half) / window, (b + half) / window);
                int out = src[clamp(y - radius, height) * width + x];
                int in = src[clamp(y + radius + 1, height) * width + x];
                a += ((in >>> 24) & 0xFF) - ((out >>> 24) & 0xFF);
                r += ((in >>> 16) & 0xFF) - ((out >>> 16) & 0xFF);
                g += ((in >>> 8) & 0xFF) - ((out >>> 8) & 0xFF);
                b += (in & 0xFF) - (out & 0xFF);
            }
        }
    }

    private static int clamp(int value, int size) {
        if (value < 0) {
            return 0;
        }
        return value >= size ? size - 1 : value;
    }

    private static int pack(int a, int r, int g, int b) {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
