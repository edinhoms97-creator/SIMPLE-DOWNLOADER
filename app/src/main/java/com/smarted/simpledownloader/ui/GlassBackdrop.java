package com.smarted.simpledownloader.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;

import com.smarted.simpledownloader.R;
import com.smarted.simpledownloader.util.Blur;
import com.smarted.simpledownloader.util.CoverRect;

import java.util.ArrayList;

/**
 * Fundo das telas: o papel de parede em tela cheia sob um veu escuro, com o conteudo
 * dentro. Guarda tambem uma copia borrada do mesmo papel de parede, usada pelos paineis
 * de vidro (GlassPanel) para o efeito de vidro fosco.
 */
public final class GlassBackdrop extends FrameLayout {

    /** Largura da copia borrada, em pixels. Pequena de proposito: o borrado fica suave e barato. */
    private static final int BLUR_WIDTH = 128;
    private static final int BLUR_RADIUS = 3;
    private static final int BLUR_PASSES = 3;

    /** Fundos anexados, do mais antigo para o mais recente (o ultimo e o da tela visivel). */
    private static final ArrayList<GlassBackdrop> ATTACHED = new ArrayList<>();

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint blurPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
            | Paint.DITHER_FLAG);
    private final Paint scrimPaint = new Paint();
    private final RectF cover = new RectF();
    private final Matrix matrix = new Matrix();

    private Bitmap sharp;
    private Bitmap blurred;
    private BitmapShader blurShader;
    private int scrimTop;
    private int scrimBottom;

    public GlassBackdrop(Context context) {
        this(context, null);
    }

    public GlassBackdrop(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        scrimTop = getResources().getColor(R.color.glass_scrim_top);
        scrimBottom = getResources().getColor(R.color.glass_scrim_bottom);
    }

    /**
     * Fundo de um painel de vidro: o GlassBackdrop ancestral (alinhado com o painel) ou,
     * quando o painel esta em outra janela (dialogos), o fundo da tela visivel.
     */
    public static GlassBackdrop find(View panel) {
        ViewParent parent = panel.getParent();
        while (parent != null) {
            if (parent instanceof GlassBackdrop) {
                return (GlassBackdrop) parent;
            }
            parent = parent.getParent();
        }
        return ATTACHED.isEmpty() ? null : ATTACHED.get(ATTACHED.size() - 1);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ATTACHED.add(this);
        load();
    }

    @Override
    protected void onDetachedFromWindow() {
        ATTACHED.remove(this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        updateCover(width, height);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (sharp == null) {
            return; // Sem papel de parede: fica o fundo preto do proprio layout.
        }
        canvas.drawBitmap(sharp, null, cover, bitmapPaint);
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), scrimPaint);
    }

    /**
     * Desenha a copia borrada do papel de parede atras de um painel de vidro. Se o painel
     * esta nesta tela, o borrado fica alinhado com o papel de parede que esta atras dele;
     * se nao (dialogos), e centralizado no proprio painel.
     */
    void drawBlurred(Canvas canvas, View panel, RectF bounds, float radius) {
        if (blurred == null || blurShader == null) {
            return;
        }
        // Posicao do painel dentro do fundo: soma das posicoes e das rolagens dos pais.
        float offsetX = panel.getLeft() - panel.getScrollX();
        float offsetY = panel.getTop() - panel.getScrollY();
        boolean inside = false;
        ViewParent parent = panel.getParent();
        while (parent != null) {
            if (parent == this) {
                inside = true;
                break;
            }
            if (parent instanceof View) {
                View view = (View) parent;
                offsetX += view.getLeft() - view.getScrollX();
                offsetY += view.getTop() - view.getScrollY();
            }
            parent = parent.getParent();
        }

        float bitmapWidth = blurred.getWidth();
        float bitmapHeight = blurred.getHeight();
        if (inside) {
            // A copia borrada ocupa o mesmo retangulo do papel de parede (cover).
            matrix.setScale(cover.width() / bitmapWidth, cover.height() / bitmapHeight);
            matrix.postTranslate(cover.left - offsetX, cover.top - offsetY);
        } else {
            int width = Math.max(1, Math.round(bounds.width()));
            int height = Math.max(1, Math.round(bounds.height()));
            float[] rect = CoverRect.centerCrop(blurred.getWidth(), blurred.getHeight(), width, height);
            matrix.setScale((rect[2] - rect[0]) / bitmapWidth, (rect[3] - rect[1]) / bitmapHeight);
            matrix.postTranslate(bounds.left + rect[0], bounds.top + rect[1]);
        }
        blurShader.setLocalMatrix(matrix);
        canvas.drawRoundRect(bounds, radius, radius, blurPaint);
    }

    private void load() {
        if (sharp != null || blurred != null) {
            return;
        }
        try {
            Bitmap source = BitmapFactory.decodeResource(getResources(), R.drawable.wallpaper);
            if (source == null) {
                return;
            }
            int width = BLUR_WIDTH;
            int height = Math.max(1, Math.round(source.getHeight() * (width / (float) source.getWidth())));
            Bitmap small = Bitmap.createScaledBitmap(source, width, height, true);
            int[] pixels = new int[width * height];
            small.getPixels(pixels, 0, width, 0, 0, width, height);
            if (small != source) {
                small.recycle();
            }
            darken(pixels, width, height);
            pixels = Blur.boxBlur(pixels, width, height, BLUR_RADIUS, BLUR_PASSES);
            sharp = source;
            blurred = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
            blurShader = new BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            blurPaint.setShader(blurShader);
        } catch (OutOfMemoryError | RuntimeException e) {
            // Sem papel de parede: a tela fica preta e os paineis usam so o veu escuro.
            sharp = null;
            blurred = null;
            blurShader = null;
        }
        updateCover(getWidth(), getHeight());
        invalidate();
    }

    private void updateCover(int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        if (sharp != null) {
            // Em telas deitadas o papel de parede em pe e encostado na base, para
            // mostrar as formas brancas em vez de um recorte quase todo preto.
            float[] rect = CoverRect.cover(sharp.getWidth(), sharp.getHeight(), width, height,
                    width > height);
            cover.set(rect[0], rect[1], rect[2], rect[3]);
        }
        scrimPaint.setShader(new LinearGradient(0f, 0f, 0f, height, scrimTop, scrimBottom,
                Shader.TileMode.CLAMP));
    }

    /** Aplica o mesmo veu escuro do fundo na copia borrada, para o painel ter o mesmo tom. */
    private void darken(int[] pixels, int width, int height) {
        int top = Color.alpha(scrimTop);
        int bottom = Color.alpha(scrimBottom);
        for (int y = 0; y < height; y++) {
            float fraction = height > 1 ? y / (float) (height - 1) : 0f;
            int keep = 255 - Math.round(top + (bottom - top) * fraction);
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                int c = pixels[index];
                int a = (c >>> 24) & 0xFF;
                int r = ((c >>> 16) & 0xFF) * keep / 255;
                int g = ((c >>> 8) & 0xFF) * keep / 255;
                int b = (c & 0xFF) * keep / 255;
                pixels[index] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
    }
}
