package com.smarted.simpledownloader.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import com.smarted.simpledownloader.AdminActivity;
import com.smarted.simpledownloader.R;
import com.smarted.simpledownloader.data.HubRepository;
import com.smarted.simpledownloader.util.AdminAuth;
import com.smarted.simpledownloader.util.Device;

/** Dialogo de login do painel administrativo. */
public final class AdminLoginDialog {

    private AdminLoginDialog() {
    }

    public static void show(final Activity activity) {
        final HubRepository repository = HubRepository.get(activity);
        View content = LayoutInflater.from(activity).inflate(R.layout.dialog_admin_login, null);
        Fonts.apply(content);
        final EditText user = content.findViewById(R.id.input_user);
        final EditText password = content.findViewById(R.id.input_password);
        final EditText token = content.findViewById(R.id.input_token);
        final TextView tokenHint = content.findViewById(R.id.token_hint);
        final TextView error = content.findViewById(R.id.login_error);
        tokenHint.setText(repository.hasAdminToken()
                ? R.string.admin_token_hint_set : R.string.admin_token_hint);

        // Foco por D-pad: usuario -> senha -> token -> botoes.
        user.setNextFocusDownId(R.id.input_password);
        user.setNextFocusUpId(R.id.input_user);
        password.setNextFocusUpId(R.id.input_user);
        password.setNextFocusDownId(R.id.input_token);
        token.setNextFocusUpId(R.id.input_password);
        token.setNextFocusDownId(R.id.btn_primary);

        final Dialog dialog = Dialogs.create(activity, content, R.string.admin_login_title);
        Dialogs.bind(dialog, R.string.admin_login, new Dialogs.Action() {
            @Override
            public void run() {
                if (AdminAuth.check(user.getText().toString().trim(), password.getText().toString())) {
                    // Token do GitHub (opcional): fica guardado so neste aparelho.
                    String typed = token.getText().toString().trim();
                    if (!typed.isEmpty()) {
                        repository.setAdminToken(typed);
                    }
                    dialog.dismiss();
                    activity.startActivity(new Intent(activity, AdminActivity.class));
                } else {
                    error.setVisibility(View.VISIBLE);
                    password.setText("");
                    password.requestFocus();
                }
            }
        }, R.string.cancel, null);
        Dialogs.wireFocus(dialog, R.id.input_token);

        TextView.OnEditorActionListener done = new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    dialog.findViewById(R.id.btn_primary).performClick();
                    return true;
                }
                return false;
            }
        };
        password.setOnEditorActionListener(done);
        token.setOnEditorActionListener(done);

        Dialogs.show(dialog);
        if (Device.isTelevision(activity)) {
            // Na TV o foco inicial vai para o campo de usuario (sem teclado na tela).
            user.requestFocus();
        }
    }
}
