package com.smarted.simpledownloader.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Tipografia do app: Poppins (a mesma fonte do site de referencia).
 *
 * Os arquivos .ttf ficam em assets/fonts (subconjunto latin, ~17 KB cada) e sao
 * carregados sem AndroidX, funcionando do Android 5.0 em diante.
 */
public final class Fonts {

    private static Typeface regular;
    private static Typeface semiBold;
    private static Typeface extraBold;

    private Fonts() {
    }

    /** Carrega as fontes. Chamar uma vez no Application. */
    public static void init(Context context) {
        regular = load(context, "fonts/poppins_regular.ttf");
        semiBold = load(context, "fonts/poppins_semibold.ttf");
        extraBold = load(context, "fonts/poppins_extrabold.ttf");
    }

    private static Typeface load(Context context, String path) {
        try {
            return Typeface.createFromAsset(context.getAssets(), path);
        } catch (Exception e) {
            return null;
        }
    }

    /** Aplica Poppins a todas as TextViews da arvore (negrito -> SemiBold, normal -> Regular). */
    public static void apply(View root) {
        if (root instanceof TextView) {
            apply((TextView) root);
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                apply(group.getChildAt(i));
            }
        }
    }

    public static void apply(TextView view) {
        Typeface current = view.getTypeface();
        boolean bold = current != null && current.isBold();
        Typeface target = bold ? semiBold : regular;
        if (target != null) {
            // Style NORMAL evita negrito sintetico sobre a fonte ja carregada.
            view.setTypeface(target, Typeface.NORMAL);
        }
    }

    /** Forca Poppins ExtraBold (logo, botoes principais, titulos de dialogo). */
    public static void extraBold(TextView view) {
        if (extraBold != null) {
            view.setTypeface(extraBold, Typeface.NORMAL);
        }
    }
}
