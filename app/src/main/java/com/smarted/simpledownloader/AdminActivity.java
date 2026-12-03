package com.smarted.simpledownloader;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.smarted.simpledownloader.data.GitHubHubClient;
import com.smarted.simpledownloader.data.HubRepository;
import com.smarted.simpledownloader.data.JsonMapper;
import com.smarted.simpledownloader.model.AppItem;
import com.smarted.simpledownloader.net.IconLoader;
import com.smarted.simpledownloader.ui.Dialogs;
import com.smarted.simpledownloader.ui.Fonts;
import com.smarted.simpledownloader.ui.IconUtils;
import com.smarted.simpledownloader.ui.SystemBars;
import com.smarted.simpledownloader.ui.Touch;
import com.smarted.simpledownloader.util.Device;
import com.smarted.simpledownloader.util.Ids;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Painel administrativo (aberto pelo gatilho secreto na logo).
 *
 *  - Adicionar, editar, excluir e reordenar apps;
 *  - Cada alteracao e publicada no servidor (com o token do GitHub) e todos os
 *    aparelhos com o app instalado recebem a nova lista, sem reinstalar;
 *  - SINCRONIZAR busca a lista do servidor na hora e mostra o resultado.
 */
public final class AdminActivity extends Activity implements HubRepository.Listener {

    private static final int REQUEST_PICK_ICON = 7001;

    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+");

    private HubRepository repository;
    private LinearLayout list;
    private TextView status;

    /** Copia de trabalho da lista (mesma ordem exibida). */
    private final List<AppItem> items = new ArrayList<>();
    private boolean saving;
    private boolean syncing;
    private boolean tokenChecked;
    private int tokenState;

    // Estado do dialogo de edicao aberto.
    private EditText editorIconUrl;
    private ImageView editorIconPreview;
    private String pickedIconDataUri;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin);

        View root = findViewById(R.id.admin_root);
        Fonts.apply(root);
        SystemBars.apply(this, root); // Papel de parede em tela cheia; conteudo fora das barras.
        Fonts.extraBold((TextView) findViewById(R.id.admin_title));
        Fonts.extraBold((Button) findViewById(R.id.btn_add));

        repository = HubRepository.get(this);
        list = findViewById(R.id.admin_list);
        status = findViewById(R.id.admin_status);

        findViewById(R.id.btn_add).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEditor(null);
            }
        });
        findViewById(R.id.btn_sync).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                syncNow();
            }
        });
        findViewById(R.id.btn_exit).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        // Um toque ja aciona cada botao (sem exigir o segundo).
        Touch.singleTap(findViewById(R.id.btn_add));
        Touch.singleTap(findViewById(R.id.btn_sync));
        Touch.singleTap(findViewById(R.id.btn_exit));

        repository.addListener(this);
        loadFromRepository();
        render(null, 0);
        showConnectionStatus();
        checkToken();

        if (Device.isTelevision(this)) {
            findViewById(R.id.btn_add).requestFocus();
        }
    }

    @Override
    protected void onDestroy() {
        repository.removeListener(this);
        editorIconUrl = null;
        editorIconPreview = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------------
    // HubRepository.Listener
    // ------------------------------------------------------------------

    @Override
    public void onItemsChanged(List<AppItem> newItems) {
        if (saving) {
            return; // A propria operacao de salvamento atualiza a tela.
        }
        String focusItemId = captureFocusItemId();
        int focusButton = captureFocusButton();
        loadFromRepository();
        render(focusItemId, focusButton);
    }

    @Override
    public void onStatusChanged(int repositoryStatus, String detail) {
        if (!saving) {
            showConnectionStatus();
        }
    }

    // ------------------------------------------------------------------
    // Lista
    // ------------------------------------------------------------------

    private void loadFromRepository() {
        items.clear();
        items.addAll(JsonMapper.sortedCopy(repository.getItems()));
        renumber();
    }

    /** Reatribui a ordem (0..n-1) na sequencia exibida. */
    private void renumber() {
        for (int i = 0; i < items.size(); i++) {
            items.get(i).order = i;
        }
    }

    private void render(String focusItemId, int focusButton) {
        list.removeAllViews();
        int count = items.size();
        int[] upIds = new int[count];
        int[] downIds = new int[count];
        int[] editIds = new int[count];
        int[] deleteIds = new int[count];

        for (int i = 0; i < count; i++) {
            final AppItem item = items.get(i);
            final int index = i;
            View row = LayoutInflater.from(this).inflate(R.layout.item_admin_app, list, false);
            ((TextView) row.findViewById(R.id.row_name)).setText(item.name);
            ((TextView) row.findViewById(R.id.row_meta)).setText(item.apkUrl);
            IconLoader.load((ImageView) row.findViewById(R.id.row_icon), item.iconUrl);

            View up = row.findViewById(R.id.row_up);
            View down = row.findViewById(R.id.row_down);
            View edit = row.findViewById(R.id.row_edit);
            View delete = row.findViewById(R.id.row_delete);
            // IDs unicos por linha: o nextFocus* precisa apontar para o botao certo.
            // A ordem dos IDs fica guardada na tag da linha para restaurar o foco depois.
            up.setId(View.generateViewId());
            down.setId(View.generateViewId());
            edit.setId(View.generateViewId());
            delete.setId(View.generateViewId());
            upIds[i] = up.getId();
            downIds[i] = down.getId();
            editIds[i] = edit.getId();
            deleteIds[i] = delete.getId();
            row.setTag(R.id.tag_row_buttons, new int[]{upIds[i], downIds[i], editIds[i], deleteIds[i]});

            up.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    move(index, -1);
                }
            });
            down.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    move(index, 1);
                }
            });
            edit.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showEditor(item);
                }
            });
            delete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmDelete(item);
                }
            });
            // Um toque ja aciona cada botao da linha.
            Touch.singleTap(up);
            Touch.singleTap(down);
            Touch.singleTap(edit);
            Touch.singleTap(delete);
            list.addView(row);
        }

        wireFocus(upIds, downIds, editIds, deleteIds);

        if (focusItemId != null && focusButton != 0) {
            for (int i = 0; i < count; i++) {
                if (items.get(i).id.equals(focusItemId)) {
                    View row = list.getChildAt(i);
                    int[] ids = buttonIds(row);
                    if (ids != null) {
                        View target = row.findViewById(ids[buttonSlot(focusButton)]);
                        if (target != null) {
                            target.requestFocus();
                        }
                    }
                    break;
                }
            }
        }
    }

    /** IDs gerados dos botoes da linha: [subir, descer, editar, excluir]. */
    private static int[] buttonIds(View row) {
        Object tag = row.getTag(R.id.tag_row_buttons);
        return tag instanceof int[] ? (int[]) tag : null;
    }

    /** Posicao do botao no vetor de IDs da linha. */
    private static int buttonSlot(int buttonResId) {
        if (buttonResId == R.id.row_down) {
            return 1;
        }
        if (buttonResId == R.id.row_edit) {
            return 2;
        }
        if (buttonResId == R.id.row_delete) {
            return 3;
        }
        return 0;
    }

    /**
     * nextFocus* explicito: cabecalho (ADICIONAR / SINCRONIZAR / SAIR) <-> linhas.
     * Em cada linha os botoes ficam na ordem: subir, descer, editar, excluir.
     */
    private void wireFocus(int[] upIds, int[] downIds, int[] editIds, int[] deleteIds) {
        int count = upIds.length;
        int addId = R.id.btn_add;
        int syncId = R.id.btn_sync;
        int exitId = R.id.btn_exit;

        View add = findViewById(addId);
        View sync = findViewById(syncId);
        View exit = findViewById(exitId);

        add.setNextFocusLeftId(addId);
        add.setNextFocusRightId(syncId);
        add.setNextFocusUpId(addId);
        add.setNextFocusDownId(count > 0 ? upIds[0] : addId);

        sync.setNextFocusLeftId(addId);
        sync.setNextFocusRightId(exitId);
        sync.setNextFocusUpId(syncId);
        sync.setNextFocusDownId(count > 0 ? downIds[0] : syncId);

        exit.setNextFocusLeftId(syncId);
        exit.setNextFocusRightId(exitId);
        exit.setNextFocusUpId(exitId);
        exit.setNextFocusDownId(count > 0 ? deleteIds[0] : exitId);

        for (int i = 0; i < count; i++) {
            boolean first = i == 0;
            boolean last = i == count - 1;

            // Subir: botao anterior da linha de cima (na primeira linha, o cabecalho).
            // Descer: mesmo botao da linha de baixo (na ultima linha, o proprio botao).
            setFocus(upIds[i], first ? addId : upIds[i - 1], last ? upIds[i] : upIds[i + 1],
                    upIds[i], downIds[i]);
            setFocus(downIds[i], first ? syncId : downIds[i - 1], last ? downIds[i] : downIds[i + 1],
                    upIds[i], editIds[i]);
            setFocus(editIds[i], first ? syncId : editIds[i - 1], last ? editIds[i] : editIds[i + 1],
                    downIds[i], deleteIds[i]);
            setFocus(deleteIds[i], first ? exitId : deleteIds[i - 1], last ? deleteIds[i] : deleteIds[i + 1],
                    editIds[i], deleteIds[i]);
        }
    }

    private void setFocus(int viewId, int upId, int downId, int leftId, int rightId) {
        View view = list.findViewById(viewId);
        if (view == null) {
            return;
        }
        view.setNextFocusUpId(upId);
        view.setNextFocusDownId(downId);
        view.setNextFocusLeftId(leftId);
        view.setNextFocusRightId(rightId);
    }

    /** ID do app whose botao esta em foco (ou null). */
    private String captureFocusItemId() {
        View focused = getCurrentFocus();
        if (focused == null || !(focused.getParent() instanceof View)) {
            return null;
        }
        View row = (View) focused.getParent();
        if (row.getParent() != list) {
            return null;
        }
        int index = list.indexOfChild(row);
        return index >= 0 && index < items.size() ? items.get(index).id : null;
    }

    /** Qual botao da linha esta em foco (R.id.row_up, row_down, row_edit, row_delete) ou 0. */
    private int captureFocusButton() {
        View focused = getCurrentFocus();
        if (focused == null || !(focused.getParent() instanceof View)) {
            return 0;
        }
        View row = (View) focused.getParent();
        if (row.getParent() != list) {
            return 0;
        }
        int[] ids = buttonIds(row);
        if (ids == null) {
            return 0;
        }
        int id = focused.getId();
        if (id == ids[0]) {
            return R.id.row_up;
        }
        if (id == ids[1]) {
            return R.id.row_down;
        }
        if (id == ids[2]) {
            return R.id.row_edit;
        }
        if (id == ids[3]) {
            return R.id.row_delete;
        }
        return 0;
    }

    private void showConnectionStatus() {
        String detail = repository.getStatusDetail();
        StringBuilder text = new StringBuilder();
        switch (repository.getStatus()) {
            case HubRepository.STATUS_LOCAL:
                text.append(getString(R.string.status_no_server));
                break;
            case HubRepository.STATUS_LIVE:
                text.append(getString(R.string.status_live_admin, repository.getItems().size()));
                break;
            case HubRepository.STATUS_OFFLINE:
                // No painel, o motivo da falha ajuda a corrigir a configuracao do servidor.
                text.append(detail.isEmpty()
                        ? getString(R.string.status_offline)
                        : getString(R.string.status_offline_detail, detail));
                break;
            default:
                text.append(getString(R.string.status_connecting));
                break;
        }
        if (repository.isRemote() && tokenChecked) {
            text.append('\n').append(getString(tokenState));
        }
        status.setText(text.toString());
    }

    /** Botao SINCRONIZAR: busca a lista no servidor agora e mostra o resultado. */
    private void syncNow() {
        if (syncing || saving) {
            return;
        }
        syncing = true;
        status.setText(R.string.status_syncing);
        repository.refreshNow(new HubRepository.SyncCallback() {
            @Override
            public void onResult(int count, String error) {
                syncing = false;
                if (error == null) {
                    status.setText(getString(R.string.status_synced_count, count));
                } else {
                    status.setText(getString(R.string.sync_failed, error));
                }
            }
        });
    }

    /** Confere o token do GitHub (gravacao) e mostra o resultado no status. */
    private void checkToken() {
        repository.verifyToken(new HubRepository.TokenCallback() {
            @Override
            public void onResult(GitHubHubClient.TokenInfo info, String error) {
                if (error != null) {
                    tokenState = R.string.status_token_unknown;
                } else if (info == null || !info.valid) {
                    tokenState = R.string.status_token_invalid;
                } else if (!info.canWrite) {
                    tokenState = R.string.status_token_readonly;
                } else {
                    tokenState = R.string.status_token_ok;
                }
                tokenChecked = true;
                showConnectionStatus();
            }
        });
    }

    // ------------------------------------------------------------------
    // Acoes
    // ------------------------------------------------------------------

    private void move(int index, int delta) {
        int target = index + delta;
        if (target < 0 || target >= items.size()) {
            return;
        }
        AppItem moved = items.remove(index);
        items.add(target, moved);
        renumber();
        int button = delta < 0 ? R.id.row_up : R.id.row_down;
        persist(moved.id, button);
        render(moved.id, button);
    }

    private void confirmDelete(final AppItem item) {
        Dialogs.confirm(this, R.string.delete_title, getString(R.string.delete_message, item.name),
                R.string.delete, new Dialogs.Action() {
                    @Override
                    public void run() {
                        int index = items.indexOf(item);
                        items.remove(item);
                        renumber();
                        // Devolve o foco a linha que ocupou o lugar da excluida (ou ao botao ADICIONAR).
                        String focusId = items.isEmpty()
                                ? null : items.get(Math.min(index, items.size() - 1)).id;
                        persist(focusId, R.id.row_edit);
                        render(focusId, R.id.row_edit);
                        if (focusId == null) {
                            findViewById(R.id.btn_add).requestFocus();
                        }
                    }
                });
    }

    /**
     * Salva a lista completa no backend (e no cache local).
     * Ao concluir, a lista e redesenhada devolvendo o foco ao botao informado.
     */
    private void persist(final String focusItemId, final int focusButton) {
        saving = true;
        status.setText(R.string.status_saving);
        repository.saveAll(items, new HubRepository.SaveCallback() {
            @Override
            public void onSuccess() {
                saving = false;
                status.setText(repository.isRemote() ? R.string.status_saved : R.string.status_saved_local);
                render(focusItemId, focusButton);
            }

            @Override
            public void onError(String message) {
                saving = false;
                // Sem token nao ha como publicar: mostra a orientacao em vez do erro tecnico.
                String text = repository.hasAdminToken()
                        ? getString(R.string.save_failed, message)
                        : getString(R.string.save_needs_token);
                status.setText(text);
                Toast.makeText(AdminActivity.this, text, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ------------------------------------------------------------------
    // Editor (adicionar / editar)
    // ------------------------------------------------------------------

    private void showEditor(final AppItem existing) {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_app_editor, null);
        Fonts.apply(content);

        final EditText name = content.findViewById(R.id.input_name);
        final EditText apkUrl = content.findViewById(R.id.input_apk_url);
        final EditText packageName = content.findViewById(R.id.input_package);
        final EditText iconUrl = content.findViewById(R.id.input_icon_url);
        final ImageView preview = content.findViewById(R.id.icon_preview);
        final TextView warning = content.findViewById(R.id.warning_apk_url);
        final TextView error = content.findViewById(R.id.editor_error);
        Button pick = content.findViewById(R.id.btn_pick_icon);

        // Foco por D-pad: campos em sequencia e, do ultimo, para os botoes.
        name.setNextFocusDownId(R.id.input_apk_url);
        apkUrl.setNextFocusUpId(R.id.input_name);
        apkUrl.setNextFocusDownId(R.id.input_package);
        packageName.setNextFocusUpId(R.id.input_apk_url);
        packageName.setNextFocusDownId(R.id.input_icon_url);
        iconUrl.setNextFocusUpId(R.id.input_package);
        iconUrl.setNextFocusDownId(R.id.btn_pick_icon);
        pick.setNextFocusUpId(R.id.input_icon_url);
        pick.setNextFocusDownId(R.id.btn_secondary);

        if (existing != null) {
            name.setText(existing.name);
            apkUrl.setText(existing.apkUrl);
            packageName.setText(existing.packageName);
            applyIcon(existing.iconUrl, iconUrl, preview);
        } else {
            applyIcon("", iconUrl, preview);
        }
        updateHttpWarning(apkUrl.getText().toString(), warning);

        apkUrl.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateHttpWarning(s.toString(), warning);
            }
        });
        iconUrl.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                // Se o usuario digitar uma URL, a imagem escolhida no aparelho e descartada.
                if (s.length() > 0 && pickedIconDataUri != null) {
                    pickedIconDataUri = null;
                    iconUrl.setHint(R.string.hint_icon);
                }
                String text = s.toString().trim();
                if (text.isEmpty() || isHttpUrl(text)) {
                    IconLoader.load(preview, text);
                }
            }
        });

        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickIcon();
            }
        });
        Touch.singleTap(pick);

        final Dialog dialog = Dialogs.create(this, content,
                existing == null ? R.string.editor_add_title : R.string.editor_edit_title);
        Dialogs.bind(dialog, R.string.save, new Dialogs.Action() {
            @Override
            public void run() {
                saveFromEditor(existing, name, apkUrl, packageName, iconUrl, error, dialog);
            }
        }, R.string.cancel, null);
        Dialogs.wireFocus(dialog, R.id.btn_pick_icon);

        editorIconUrl = iconUrl;
        editorIconPreview = preview;
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                editorIconUrl = null;
                editorIconPreview = null;
                pickedIconDataUri = null;
            }
        });

        Dialogs.show(dialog);
        if (Device.isTelevision(this)) {
            name.requestFocus();
        }
    }

    private void updateHttpWarning(String url, TextView warning) {
        String text = url.trim();
        warning.setVisibility(text.startsWith("http://") ? View.VISIBLE : View.GONE);
    }

    /** Preenche o campo de icone e a previa (data URI = imagem enviada pelo aparelho). */
    private void applyIcon(String icon, EditText field, ImageView preview) {
        String value = icon == null ? "" : icon;
        if (value.startsWith("data:")) {
            pickedIconDataUri = value;
            field.setText("");
            field.setHint(R.string.hint_icon_picked);
        } else {
            pickedIconDataUri = null;
            field.setHint(R.string.hint_icon);
            field.setText(value);
        }
        IconLoader.load(preview, value);
    }

    /** Valida os campos; se estiverem ok, fecha o dialogo e aplica a alteracao na lista. */
    private void saveFromEditor(AppItem existing, EditText name, EditText apkUrl, EditText packageName,
                                EditText iconUrl, TextView error, Dialog dialog) {
        String nameText = name.getText().toString().trim();
        String urlText = apkUrl.getText().toString().trim();
        String packageText = packageName.getText().toString().trim();
        String iconText = pickedIconDataUri != null ? pickedIconDataUri : iconUrl.getText().toString().trim();

        if (nameText.isEmpty()) {
            showError(error, R.string.error_name_required, name);
            return;
        }
        if (urlText.isEmpty()) {
            showError(error, R.string.error_url_required, apkUrl);
            return;
        }
        if (!isHttpUrl(urlText)) {
            showError(error, R.string.error_url_invalid, apkUrl);
            return;
        }
        if (!packageText.isEmpty() && !PACKAGE_PATTERN.matcher(packageText).matches()) {
            showError(error, R.string.error_package_invalid, packageName);
            return;
        }
        if (!iconText.isEmpty() && !isHttpUrl(iconText) && !iconText.startsWith("data:image/")) {
            showError(error, R.string.error_icon_invalid, iconUrl);
            return;
        }

        AppItem item = existing != null ? existing : new AppItem(Ids.newId());
        item.name = nameText;
        item.apkUrl = urlText;
        item.packageName = packageText;
        item.iconUrl = iconText;
        item.updatedAt = System.currentTimeMillis();
        if (existing == null) {
            items.add(item);
        }
        // Fecha o dialogo antes de redesenhar a lista para o foco voltar a linha do app.
        dialog.dismiss();
        renumber();
        persist(item.id, R.id.row_edit);
        render(item.id, R.id.row_edit);
    }

    private void showError(TextView error, int messageRes, View field) {
        error.setText(messageRes);
        error.setVisibility(View.VISIBLE);
        field.requestFocus();
    }

    private static boolean isHttpUrl(String value) {
        return value.startsWith("http://") || value.startsWith("https://");
    }

    // ------------------------------------------------------------------
    // Upload de icone (imagem do aparelho)
    // ------------------------------------------------------------------

    private void pickIcon() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(intent, REQUEST_PICK_ICON);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_file_picker, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK_ICON || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        final EditText field = editorIconUrl;
        final ImageView preview = editorIconPreview;
        if (field == null || preview == null) {
            return; // O dialogo foi fechado enquanto o seletor estava aberto.
        }
        // A conversao da imagem e feita fora da thread principal.
        new Thread(new Runnable() {
            @Override
            public void run() {
                final IconUtils.Result result = IconUtils.encode(AdminActivity.this, uri);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (result.status == IconUtils.RESULT_OK) {
                            applyIcon(result.dataUri, field, preview);
                        } else {
                            Toast.makeText(AdminActivity.this,
                                    result.status == IconUtils.RESULT_TOO_LARGE
                                            ? R.string.error_icon_too_large : R.string.icon_pick_failed,
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }, "icon-encode").start();
    }
}
