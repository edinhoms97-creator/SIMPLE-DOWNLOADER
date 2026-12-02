package com.smarted.simpledownloader.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ScrollView;

/**
 * ScrollView com altura maxima (60% da tela).
 *
 * Usado no editor de apps: em celulares pequenos o formulario completo (quatro campos,
 * previa do icone e botoes) pode ser mais alto que a tela. Com o limite, o corpo do
 * dialogo rola e os botoes SALVAR / CANCELAR continuam visiveis.
 */
public final class MaxHeightScrollView extends ScrollView {

    private static final float MAX_HEIGHT_FRACTION = 0.6f;

    public MaxHeightScrollView(Context context) {
        super(context);
    }

    public MaxHeightScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public MaxHeightScrollView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * MAX_HEIGHT_FRACTION);
        int capped = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
        super.onMeasure(widthMeasureSpec, capped);
    }
}
