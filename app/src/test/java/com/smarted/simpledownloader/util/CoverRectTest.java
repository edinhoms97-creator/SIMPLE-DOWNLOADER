package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/** Testes do calculo de centerCrop (util.CoverRect). */
public class CoverRectTest {

    private static final float DELTA = 0.01f;

    @Test
    public void sameAspectFillsExactly() {
        float[] rect = CoverRect.centerCrop(675, 1200, 1080, 1920);
        assertEquals(0f, rect[0], DELTA);
        assertEquals(0f, rect[1], DELTA);
        assertEquals(1080f, rect[2], DELTA);
        assertEquals(1920f, rect[3], DELTA);
    }

    @Test
    public void portraitImageInLandscapeViewportIsCenteredVertically() {
        // Papel de parede 675x1200 em uma TV 1920x1080: a altura sobra nas duas pontas.
        float[] rect = CoverRect.centerCrop(675, 1200, 1920, 1080);
        assertEquals(0f, rect[0], DELTA);
        assertEquals(1920f, rect[2], DELTA);
        assertEquals(-1166.67f, rect[1], DELTA);
        assertEquals(2246.67f, rect[3], DELTA);
        assertEquals("centralizado", 1080f / 2f, (rect[1] + rect[3]) / 2f, DELTA);
    }

    @Test
    public void landscapeImageInPortraitViewportIsCenteredHorizontally() {
        float[] rect = CoverRect.centerCrop(1600, 900, 1080, 1920);
        assertEquals(0f, rect[1], DELTA);
        assertEquals(1920f, rect[3], DELTA);
        assertEquals(-1166.67f, rect[0], DELTA);
        assertEquals(2246.67f, rect[2], DELTA);
        assertEquals("centralizado", 1080f / 2f, (rect[0] + rect[2]) / 2f, DELTA);
    }

    @Test
    public void aspectRatioIsKeptAndTheViewportIsCovered() {
        int[][] cases = {
                {675, 1200, 1080, 1920}, {675, 1200, 1920, 1080}, {675, 1200, 3840, 2160},
                {128, 227, 720, 1280}, {128, 227, 1280, 720}, {100, 100, 300, 50},
        };
        for (int[] c : cases) {
            float[] rect = CoverRect.centerCrop(c[0], c[1], c[2], c[3]);
            float width = rect[2] - rect[0];
            float height = rect[3] - rect[1];
            assertEquals("proporcao", c[0] / (float) c[1], width / height, 0.001f);
            assertTrue("cobre a esquerda", rect[0] <= 0f);
            assertTrue("cobre o topo", rect[1] <= 0f);
            assertTrue("cobre a direita", rect[2] >= c[2]);
            assertTrue("cobre a base", rect[3] >= c[3]);
            float overflowX = Math.max(-rect[0], rect[2] - c[2]);
            float overflowY = Math.max(-rect[1], rect[3] - c[3]);
            assertEquals("um dos lados encaixa exatamente", 0f, Math.min(overflowX, overflowY), DELTA);
        }
    }

    @Test
    public void alignBottomKeepsTheBaseOfTheImageOnTheBaseOfTheViewport() {
        // Papel de parede 675x1200 em uma TV 1920x1080: a parte de cima e cortada.
        float[] rect = CoverRect.cover(675, 1200, 1920, 1080, true);
        assertEquals(0f, rect[0], DELTA);
        assertEquals(1920f, rect[2], DELTA);
        assertEquals(1080f, rect[3], DELTA);
        assertEquals(-2333.33f, rect[1], DELTA);
        assertEquals("a base fica encostada", 0f, rect[3] - 1080f, DELTA);
    }

    @Test
    public void alignBottomOnlyChangesTheVerticalPosition() {
        float[] centered = CoverRect.cover(675, 1200, 1920, 1080, false);
        float[] bottom = CoverRect.cover(675, 1200, 1920, 1080, true);
        assertEquals(centered[0], bottom[0], DELTA);
        assertEquals(centered[2], bottom[2], DELTA);
        assertEquals("mesma altura", centered[3] - centered[1], bottom[3] - bottom[1], DELTA);
        assertTrue("o topo sobe (a base fica encostada)", bottom[1] < centered[1]);
        assertEquals("centerCrop e o padrao", centered[1],
                CoverRect.centerCrop(675, 1200, 1920, 1080)[1], DELTA);
    }

    @Test
    public void invalidSizesAreRejected() {
        assertRejected(0, 10, 10, 10);
        assertRejected(10, 0, 10, 10);
        assertRejected(10, 10, 0, 10);
        assertRejected(10, 10, 10, -1);
        try {
            CoverRect.cover(0, 10, 10, 10, true);
            fail("deveria rejeitar");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    private static void assertRejected(int srcWidth, int srcHeight, int dstWidth, int dstHeight) {
        try {
            CoverRect.centerCrop(srcWidth, srcHeight, dstWidth, dstHeight);
            fail("deveria rejeitar");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}
