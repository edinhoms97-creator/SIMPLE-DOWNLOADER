package com.smarted.simpledownloader.util;

/**
 * Retangulo de destino de uma imagem em centerCrop (preenche o espaco sem distorcer).
 * O mesmo calculo e usado para o papel de parede e para a sua copia borrada, para que
 * os dois fiquem exatamente alinhados.
 */
public final class CoverRect {

    private CoverRect() {
    }

    /** centerCrop centralizado: devolve {esquerda, topo, direita, baixo}. */
    public static float[] centerCrop(int srcWidth, int srcHeight, int dstWidth, int dstHeight) {
        return cover(srcWidth, srcHeight, dstWidth, dstHeight, false);
    }

    /**
     * centerCrop com a opcao de encostar a base da imagem na base do destino. Util em
     * telas deitadas, onde um papel de parede em pe ficaria quase todo cortado.
     */
    public static float[] cover(int srcWidth, int srcHeight, int dstWidth, int dstHeight,
                                boolean alignBottom) {
        if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0 || dstHeight <= 0) {
            throw new IllegalArgumentException("tamanhos invalidos");
        }
        float scale = Math.max(dstWidth / (float) srcWidth, dstHeight / (float) srcHeight);
        float width = srcWidth * scale;
        float height = srcHeight * scale;
        float left = (dstWidth - width) / 2f;
        float top = alignBottom ? dstHeight - height : (dstHeight - height) / 2f;
        return new float[]{left, top, left + width, top + height};
    }
}
