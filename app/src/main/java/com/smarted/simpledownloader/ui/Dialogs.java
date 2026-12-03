package com.smarted.simpledownloader.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.smarted.simpledownloader.R;

/**
 * Dialogos padronizados: painel de vidro fosco, titulo em caixa alta, corpo e botoes
 * de cantos retos (CTA + fantasma).
 */
public final class Dialogs {

    /** Acao de um botao do dialogo. */
    public interface Action {
        void run();
    }

    private Dialogs() {
    }

    /** Cria o dialogo com o titulo e o corpo informados (ainda nao exibido). */
    public static Dialog create(Activity activity, View content, int titleRes) {
        Dialog dialog = new Dialog(activity, R.style.AppDialog);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        View shell = LayoutInflater.from(activity).inflate(R.layout.dialog_shell, null);
        ((TextView) shell.findViewById(R.id.dialog_title)).setText(titleRes);
        LinearLayout body = shell.findViewById(R.id.dialog_body);
        if (content != null) {
            body.addView(content, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        Fonts.apply(shell);
        Fonts.extraBold((TextView) shell.findViewById(R.id.dialog_title));
        dialog.setContentView(shell);
        return dialog;
    }

    /** Exibe o dialogo com largura limitada (legivel em celulares e TVs). */
    public static void show(Dialog dialog) {
        dialog.show();
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        int maxWidth = dialog.getContext().getResources().getDimensionPixelSize(R.dimen.dialog_max_width);
        int margin = dialog.getContext().getResources().getDimensionPixelSize(R.dimen.screen_padding_h);
        int screenWidth = dialog.getContext().getResources().getDisplayMetrics().widthPixels;
        window.setLayout(Math.min(screenWidth - 2 * margin, maxWidth), ViewGroup.LayoutParams.WRAP_CONTENT);
        // Fundo transparente (o painel de vidro desenha o fundo) e tela de tras mais escura.
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.dimAmount = 0.72f;
        window.setAttributes(attributes);
    }

    /**
     * Configura os dois botoes principais. Use textRes = 0 para ocultar um botao.
     * Se a acao for nula, o botao apenas fecha o dialogo.
     */
    public static void bind(final Dialog dialog, int primaryText, final Action primary,
                            int secondaryText, final Action secondary) {
        Button primaryButton = dialog.findViewById(R.id.btn_primary);
        Fonts.extraBold(primaryButton);
        setup(dialog, primaryButton, primaryText, primary);
        setup(dialog, (Button) dialog.findViewById(R.id.btn_secondary), secondaryText, secondary);
    }

    /** Configura um terceiro botao (opcional), a esquerda dos demais. */
    public static void tertiary(final Dialog dialog, int textRes, final Action action) {
        setup(dialog, (Button) dialog.findViewById(R.id.btn_tertiary), textRes, action);
    }

    /**
     * Liga o foco por D-pad dos botoes do dialogo:
     *  - para cima: elemento informado (ultimo campo do corpo);
     *  - esquerda/direita: botoes vizinhos (na borda, o proprio botao);
     *  - para baixo: o proprio botao.
     */
    public static void wireFocus(Dialog dialog, int upTargetId) {
        Button tertiary = dialog.findViewById(R.id.btn_tertiary);
        Button secondary = dialog.findViewById(R.id.btn_secondary);
        Button primary = dialog.findViewById(R.id.btn_primary);

        boolean hasTertiary = tertiary.getVisibility() == View.VISIBLE;
        boolean hasSecondary = secondary.getVisibility() == View.VISIBLE;

        tertiary.setNextFocusUpId(upTargetId);
        secondary.setNextFocusUpId(upTargetId);
        primary.setNextFocusUpId(upTargetId);

        tertiary.setNextFocusDownId(tertiary.getId());
        secondary.setNextFocusDownId(secondary.getId());
        primary.setNextFocusDownId(primary.getId());

        tertiary.setNextFocusLeftId(tertiary.getId());
        tertiary.setNextFocusRightId(hasSecondary ? secondary.getId() : primary.getId());
        secondary.setNextFocusLeftId(hasTertiary ? tertiary.getId() : secondary.getId());
        secondary.setNextFocusRightId(primary.getId());
        primary.setNextFocusLeftId(hasSecondary ? secondary.getId() : primary.getId());
        primary.setNextFocusRightId(primary.getId());
    }

    private static void setup(final Dialog dialog, Button button, int textRes, final Action action) {
        if (textRes == 0) {
            button.setVisibility(View.GONE);
            return;
        }
        button.setText(textRes);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (action != null) {
                    action.run();
                } else {
                    dialog.dismiss();
                }
            }
        });
        Touch.singleTap(button); // Um toque ja aciona o botao.
    }

    /** Dialogo de confirmacao simples (ex.: excluir app). */
    public static void confirm(Activity activity, int titleRes, String message, int yesRes, final Action yes) {
        TextView text = new TextView(activity);
        text.setText(message);
        text.setTextColor(activity.getResources().getColor(R.color.text_muted));
        text.setTextSize(15f);

        final Dialog dialog = create(activity, text, titleRes);
        bind(dialog, yesRes, new Action() {
            @Override
            public void run() {
                dialog.dismiss();
                yes.run();
            }
        }, R.string.cancel, null);
        wireFocus(dialog, R.id.btn_secondary);
        show(dialog);
    }
}
