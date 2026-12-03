package com.smarted.simpledownloader.ui;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Toque unico: o primeiro toque ja aciona o item.
 *
 * No Android, um item com focusableInTouchMode=true que ainda nao esta em foco usa o
 * primeiro toque apenas para ganhar foco e so executa a acao no segundo toque
 * (View.onTouchEvent: "if (!focusTaken) performClick()").
 *
 * Aqui o toque e tratado diretamente: ao soltar o dedo, o item ganha foco e a acao e
 * executada na mesma hora. O comportamento pelo controle remoto (D-pad / botao OK)
 * continua o mesmo, pois as teclas sao tratadas pelo proprio View.
 */
public final class Touch {

    private Touch() {
    }

    /** Faz o primeiro toque ja executar a acao do item (foco + clique). */
    public static void singleTap(View view) {
        view.setOnTouchListener(new SingleTap());
    }

    private static final class SingleTap implements View.OnTouchListener {

        private float downX;
        private float downY;
        private boolean cancelled;

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    cancelled = false;
                    v.setPressed(true);
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (!cancelled && movedTooFar(v, event)) {
                        cancelled = true;
                        v.setPressed(false);
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                    v.setPressed(false);
                    if (!cancelled) {
                        v.requestFocus();
                        v.performClick();
                    }
                    return true;

                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    return true;

                default:
                    return true;
            }
        }

        /** true se o dedo se moveu mais que o limite de toque (arrasto, nao clique). */
        private boolean movedTooFar(View v, MotionEvent event) {
            int slop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
            float dx = event.getX() - downX;
            float dy = event.getY() - downY;
            return dx * dx + dy * dy > slop * slop;
        }
    }
}
