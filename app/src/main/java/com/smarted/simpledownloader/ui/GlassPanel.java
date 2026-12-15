package com.smarted.simpledownloader.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import com.smarted.simpledownloader.R;

/**
 * Painel de vidro fosco (glassmorphism preto): mostra o papel de parede borrado
 * atraves de um veu escuro, com brilho superior e borda clara. Com glassFocus, ganha
 * borda branca e brilho interno quando recebe o foco (controle remoto ou toque).
 */
public final class GlassPanel extends FrameLayout {

    private final RectF bounds = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float radius;
    private final int tint;
    private final int highlight;
    private final int borderColor;
    private final int focusColor;
    private final int pressedColor;
    private final boolean pill;
    private final boolean focusStyle;
    private final float density;

    public GlassPanel(Context context) {
        this(context, null);
    }

    public GlassPanel(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        density = getResources().getDisplayMetrics().density;

        float radiusValue = getResources().getDimension(R.dimen.glass_radius);
        int tintValue = getResources().getColor(R.color.glass_tint);
        boolean pillValue = false;
        boolean focusValue = false;
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.GlassPanel);
            radiusValue = a.getDimension(R.styleable.GlassPanel_glassRadius, radiusValue);
            tintValue = a.getColor(R.styleable.GlassPanel_glassTint, tintValue);
            pillValue = a.getBoolean(R.styleable.GlassPanel_glassPill, false);
            focusValue = a.getBoolean(R.styleable.GlassPanel_glassFocus, false);
            a.recycle();
        }
        radius = radiusValue;
        tint = tintValue;
        pill = pillValue;
        focusStyle = focusValue;
        highlight = getResources().getColor(R.color.glass_highlight);
        borderColor = getResources().getColor(R.color.glass_border);
        focusColor = getResources().getColor(R.color.focus);
        pressedColor = getResources().getColor(R.color.silver);
        border.setStyle(Paint.Style.STROKE);
        glow.setStyle(Paint.Style.STROKE);

        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), currentRadius());
            }
        });
        if (focusStyle && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            int shadow = getResources().getColor(R.color.focus_shadow);
            setOutlineSpotShadowColor(shadow);
            setOutlineAmbientShadowColor(shadow);
        }
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        invalidate(); // O raio (pilula) e o gradiente dependem do tamanho.
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate(); // Foco e toque mudam a borda.
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float r = currentRadius();
        bounds.set(0f, 0f, width, height);

        GlassBackdrop backdrop = GlassBackdrop.find(this);
        if (backdrop != null) {
            backdrop.drawBlurred(canvas, this, bounds, r);
        }

        boolean focused = focusStyle && isFocused();
        boolean pressed = focusStyle && isPressed();

        // Veu escuro com um brilho claro no topo (o "reflexo" do vidro).
        fill.setShader(new LinearGradient(0f, 0f, 0f, Math.max(1f, height * 0.6f),
                new int[]{highlight, tint, tint}, new float[]{0f, 1f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bounds, r, r, fill);

        if (focused) {
            // Faixas de brilho interno, da mais externa para a mais interna.
            band(canvas, width, height, r, 9f, 4f, R.color.focus_glow_10);
            band(canvas, width, height, r, 5.5f, 3f, R.color.focus_glow_18);
            band(canvas, width, height, r, 3f, 2f, R.color.focus_glow_30);
        }

        float stroke = (focused ? 2f : 1f) * density;
        border.setStrokeWidth(stroke);
        border.setColor(focused ? focusColor : (pressed ? pressedColor : borderColor));
        float inset = stroke / 2f;
        bounds.set(inset, inset, width - inset, height - inset);
        float inner = Math.max(0f, r - inset);
        canvas.drawRoundRect(bounds, inner, inner, border);
    }

    private float currentRadius() {
        return pill ? getHeight() / 2f : radius;
    }

    /** Faixa de brilho: traco centrado a {@code centerDp} da borda, com {@code widthDp} de largura. */
    private void band(Canvas canvas, int width, int height, float radius,
                      float centerDp, float widthDp, int color) {
        float inset = centerDp * density;
        float stroke = widthDp * density;
        if (width <= 2f * inset || height <= 2f * inset) {
            return;
        }
        glow.setStrokeWidth(stroke);
        glow.setColor(getResources().getColor(color));
        bounds.set(inset, inset, width - inset, height - inset);
        float inner = Math.max(0f, radius - inset);
        canvas.drawRoundRect(bounds, inner, inner, glow);
    }
}
