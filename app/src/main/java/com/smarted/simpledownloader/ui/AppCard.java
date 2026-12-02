package com.smarted.simpledownloader.ui;

import android.content.Context;
import android.graphics.Outline;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import com.smarted.simpledownloader.R;
import com.smarted.simpledownloader.model.AppItem;
import com.smarted.simpledownloader.net.IconLoader;

/**
 * Utilitarios do card de app (res/layout/item_app_card.xml).
 *
 * O proprio layout ja declara o fundo com borda branca no foco, o zoom de 1.05x,
 * focusable e focusableInTouchMode. Aqui ficam apenas a criacao, o preenchimento
 * dos dados e a sombra branca do card focado.
 */
public final class AppCard {

    private AppCard() {
    }

    /** Infla um card ja preenchido com os dados do app. */
    public static View create(Context context, ViewGroup parent, AppItem item, boolean installed,
                              View.OnClickListener listener) {
        View card = LayoutInflater.from(context).inflate(R.layout.item_app_card, parent, false);
        applyOutline(card);
        bind(card, item);
        setInstalled(card, installed);
        card.setOnClickListener(listener);
        Touch.singleTap(card); // Um toque ja abre/baixa (sem exigir o segundo).
        return card;
    }

    public static void bind(View card, AppItem item) {
        card.setTag(R.id.tag_item, item);
        ((TextView) card.findViewById(R.id.card_name)).setText(item.name);
        IconLoader.load((ImageView) card.findViewById(R.id.card_icon), item.iconUrl);
    }

    public static AppItem getItem(View card) {
        Object tag = card.getTag(R.id.tag_item);
        return tag instanceof AppItem ? (AppItem) tag : null;
    }

    /** Atualiza o selo "INSTALADO" / "BAIXAR". */
    public static void setInstalled(View card, boolean installed) {
        TextView badge = card.findViewById(R.id.card_badge);
        badge.setText(installed ? R.string.badge_installed : R.string.badge_download);
        badge.setTextColor(card.getResources().getColor(installed ? R.color.text : R.color.silver));
    }

    /** Contorno arredondado + sombra branca (halo de foco no Android 9+). */
    private static void applyOutline(final View card) {
        final float radius = card.getResources().getDimension(R.dimen.radius);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            int shadow = card.getResources().getColor(R.color.focus_shadow);
            card.setOutlineSpotShadowColor(shadow);
            card.setOutlineAmbientShadowColor(shadow);
        }
    }
}
