package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/** Testes do borrado em Java puro (util.Blur). */
public class BlurTest {

    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;

    private static int[] filled(int width, int height, int color) {
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = color;
        }
        return pixels;
    }

    private static int red(int color) {
        return (color >>> 16) & 0xFF;
    }

    private static int alpha(int color) {
        return (color >>> 24) & 0xFF;
    }

    @Test
    public void uniformImageStaysTheSame() {
        int[] pixels = filled(7, 5, 0xFF102030);
        int[] blurred = Blur.boxBlur(pixels, 7, 5, 2, 3);
        for (int color : blurred) {
            assertEquals(0xFF102030, color);
        }
    }

    @Test
    public void inputIsNotChanged() {
        int[] pixels = filled(5, 5, BLACK);
        pixels[12] = WHITE;
        int[] copy = pixels.clone();
        int[] blurred = Blur.boxBlur(pixels, 5, 5, 1, 2);
        assertNotSame(pixels, blurred);
        for (int i = 0; i < pixels.length; i++) {
            assertEquals(copy[i], pixels[i]);
        }
    }

    @Test
    public void zeroRadiusOrPassesReturnsACopy() {
        int[] pixels = filled(4, 4, BLACK);
        pixels[5] = WHITE;
        int[] same = Blur.boxBlur(pixels, 4, 4, 0, 3);
        int[] none = Blur.boxBlur(pixels, 4, 4, 2, 0);
        for (int i = 0; i < pixels.length; i++) {
            assertEquals(pixels[i], same[i]);
            assertEquals(pixels[i], none[i]);
        }
        assertNotSame(pixels, same);
    }

    @Test
    public void brightPixelSpreadsToItsNeighbors() {
        int width = 9;
        int height = 9;
        int[] pixels = filled(width, height, BLACK);
        int center = 4 * width + 4;
        pixels[center] = WHITE;

        int[] blurred = Blur.boxBlur(pixels, width, height, 1, 1);

        assertTrue("o centro deve escurecer", red(blurred[center]) < 255);
        assertTrue("o centro deve continuar claro", red(blurred[center]) > 0);
        assertTrue("o vizinho de cima deve clarear", red(blurred[center - width]) > 0);
        assertTrue("o vizinho da esquerda deve clarear", red(blurred[center - 1]) > 0);
        assertEquals("simetria vertical", red(blurred[center - width]), red(blurred[center + width]));
        assertEquals("simetria horizontal", red(blurred[center - 1]), red(blurred[center + 1]));
        assertEquals("o canto distante nao muda", 0, red(blurred[0]));
    }

    @Test
    public void stepEdgeBecomesSoft() {
        int width = 12;
        int height = 4;
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = x < 6 ? BLACK : WHITE;
            }
        }

        int[] blurred = Blur.boxBlur(pixels, width, height, 2, 1);

        int row = 2 * width;
        assertEquals("longe da borda: preto", 0, red(blurred[row]));
        assertEquals("longe da borda: branco", 255, red(blurred[row + 11]));
        assertTrue("o ultimo pixel preto clareia", red(blurred[row + 5]) > 0);
        assertTrue("o primeiro pixel branco escurece", red(blurred[row + 6]) < 255);
        assertTrue("transicao suave", red(blurred[row + 5]) < red(blurred[row + 6]));
    }

    @Test
    public void morePassesBlurMore() {
        int width = 15;
        int height = 15;
        int[] pixels = filled(width, height, BLACK);
        pixels[7 * width + 7] = WHITE;

        int one = red(Blur.boxBlur(pixels, width, height, 2, 1)[7 * width + 7]);
        int three = red(Blur.boxBlur(pixels, width, height, 2, 3)[7 * width + 7]);

        assertTrue("mais passadas = pico mais baixo (" + one + " -> " + three + ")", three < one);
    }

    @Test
    public void opaqueImageStaysOpaque() {
        int[] pixels = filled(8, 8, BLACK);
        pixels[27] = WHITE;
        for (int color : Blur.boxBlur(pixels, 8, 8, 3, 3)) {
            assertEquals(255, alpha(color));
        }
    }

    @Test
    public void colorsAreKeptNeutral() {
        // Uma imagem em tons de cinza continua em tons de cinza depois do borrado.
        int[] pixels = filled(6, 6, 0xFF404040);
        pixels[14] = 0xFFE0E0E0;
        for (int color : Blur.boxBlur(pixels, 6, 6, 1, 2)) {
            assertEquals(red(color), (color >>> 8) & 0xFF);
            assertEquals(red(color), color & 0xFF);
        }
    }

    @Test
    public void invalidArgumentsAreRejected() {
        int[] pixels = filled(2, 2, BLACK);
        assertRejected(null, 2, 2, 1, 1);
        assertRejected(pixels, 0, 2, 1, 1);
        assertRejected(pixels, 2, 0, 1, 1);
        assertRejected(pixels, 3, 3, 1, 1); // vetor menor que a imagem
    }

    private static void assertRejected(int[] pixels, int width, int height, int radius, int passes) {
        try {
            Blur.boxBlur(pixels, width, height, radius, passes);
            fail("deveria rejeitar");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}
