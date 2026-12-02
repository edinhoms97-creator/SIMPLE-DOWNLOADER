package com.smarted.simpledownloader;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.GridLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.smarted.simpledownloader.data.HubRepository;
import com.smarted.simpledownloader.install.ApkInstaller;
import com.smarted.simpledownloader.model.AppItem;
import com.smarted.simpledownloader.ui.AdminLoginDialog;
import com.smarted.simpledownloader.ui.AppCard;
import com.smarted.simpledownloader.ui.DownloadDialog;
import com.smarted.simpledownloader.ui.Fonts;
import com.smarted.simpledownloader.util.Device;

import java.util.List;

/**
 * Tela principal (Hub): logo SMARTED no topo central e grade de apps.
 *
 *  - Toque ou botao OK do controle remoto em um card: abre o app instalado ou baixa o APK;
 *  - 15 toques/OK seguidos na logo (com pausa curta entre eles) abre o login do painel admin;
 *  - Navegacao por D-pad: cada card tem nextFocus* explicito, entao o foco nunca se perde.
 */
public final class MainActivity extends Activity implements HubRepository.Listener {

    /** Numero de toques seguidos na logo para abrir o painel administrativo. */
    private static final int SECRET_TAPS = 15;
    /** Pausa maxima entre dois toques; acima disso o contador zera. */
    private static final long TAP_RESET_MS = 2500L;

    private HubRepository repository;
    private GridLayout grid;
    private ScrollView scroll;
    private View emptyState;
    private TextView logo;
    private TextView statusText;
    private View statusDot;
    private View statusRow;

    private int logoTaps;
    private long lastTapAt;
    private boolean tvMode;
    private boolean userInteracted;
    private String statusDetail = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        View root = findViewById(R.id.root);
        Fonts.apply(root);
        Fonts.extraBold((TextView) findViewById(R.id.logo));

        repository = HubRepository.get(this);
        grid = findViewById(R.id.grid);
        scroll = findViewById(R.id.scroll);
        emptyState = findViewById(R.id.empty_state);
        logo = findViewById(R.id.logo);
        statusText = findViewById(R.id.status);
        statusDot = findViewById(R.id.status_dot);
        statusRow = findViewById(R.id.status_row);
        tvMode = Device.isTelevision(this);

        applySystemBarInsets(root);

        logo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onLogoClicked();
            }
        });
        statusRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (statusDetail.isEmpty()) {
                    repository.refreshNow();
                } else {
                    Toast.makeText(MainActivity.this, statusDetail, Toast.LENGTH_LONG).show();
                }
            }
        });

        repository.addListener(this);
        render(repository.getItems());
        showStatus(repository.getStatus(), repository.getStatusDetail());

        if (tvMode) {
            logo.requestFocus();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        logoTaps = 0;
        refreshBadges();
        ApkInstaller.onResume(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        logoTaps = 0; // Ao sair da tela o contador zera.
    }

    @Override
    protected void onDestroy() {
        repository.removeListener(this);
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        userInteracted = true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        render(repository.getItems());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ApkInstaller.REQUEST_INSTALL_PERMISSION) {
            ApkInstaller.onResume(this);
        }
    }

    // ------------------------------------------------------------------
    // HubRepository.Listener
    // ------------------------------------------------------------------

    @Override
    public void onItemsChanged(List<AppItem> items) {
        render(items);
    }

    @Override
    public void onStatusChanged(int status, String detail) {
        showStatus(status, detail);
    }

    // ------------------------------------------------------------------
    // Grade de apps
    // ------------------------------------------------------------------

    private void render(List<AppItem> items) {
        // Lembra o card focado para restaurar o foco depois de reconstruir a grade.
        String focusedId = null;
        int focusedIndex = -1;
        View focused = getCurrentFocus();
        if (focused != null && focused.getParent() == grid) {
            focusedIndex = grid.indexOfChild(focused);
            AppItem focusedItem = AppCard.getItem(focused);
            if (focusedItem != null) {
                focusedId = focusedItem.id;
            }
        }

        grid.removeAllViews();
        boolean empty = items.isEmpty();
        scroll.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);

        int columns = 2;
        if (!empty) {
            int gap = getResources().getDimensionPixelSize(R.dimen.grid_gap);
            int minWidth = getResources().getDimensionPixelSize(R.dimen.card_min_width);
            int padding = getResources().getDimensionPixelSize(R.dimen.screen_padding_h);
            int available = getResources().getDisplayMetrics().widthPixels - 2 * padding;
            columns = Math.max(2, Math.min(6, Math.round(available / (float) (minWidth + 2 * gap))));
            int cardWidth = Math.max(1, (available - columns * 2 * gap) / columns);

            grid.setColumnCount(columns);
            for (final AppItem item : items) {
                View card = AppCard.create(this, grid, item, isInstalled(item.packageName),
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                onCardClicked(item);
                            }
                        });
                card.setId(View.generateViewId());
                GridLayout.LayoutParams params = new GridLayout.LayoutParams();
                params.width = cardWidth;
                params.height = GridLayout.LayoutParams.WRAP_CONTENT;
                params.setMargins(gap, gap, gap, gap);
                card.setLayoutParams(params);
                grid.addView(card);
            }
        }
        wireFocus(columns);

        if (focusedIndex >= 0 && grid.getChildCount() > 0) {
            View target = null;
            for (int i = 0; i < grid.getChildCount(); i++) {
                AppItem cardItem = AppCard.getItem(grid.getChildAt(i));
                if (cardItem != null && cardItem.id.equals(focusedId)) {
                    target = grid.getChildAt(i);
                    break;
                }
            }
            if (target == null) {
                target = grid.getChildAt(Math.min(focusedIndex, grid.getChildCount() - 1));
            }
            target.requestFocus();
        } else if (tvMode && !userInteracted && grid.getChildCount() > 0) {
            // Primeira abertura na TV: foco no primeiro app.
            grid.getChildAt(0).requestFocus();
        }
    }

    /**
     * nextFocus* explicito em todos os cards:
     *  - esquerda/direita: card vizinho na mesma linha (na borda, o proprio card);
     *  - cima: card da linha anterior ou a logo;
     *  - baixo: card da linha seguinte (na ultima linha, o proprio card).
     * Assim o foco nunca se perde, nem com listas de uma unica linha.
     */
    private void wireFocus(int columns) {
        int count = grid.getChildCount();
        for (int i = 0; i < count; i++) {
            View card = grid.getChildAt(i);
            int left = (i % columns == 0) ? card.getId() : grid.getChildAt(i - 1).getId();
            int right = (i % columns == columns - 1 || i == count - 1)
                    ? card.getId() : grid.getChildAt(i + 1).getId();
            int up = (i - columns >= 0) ? grid.getChildAt(i - columns).getId() : R.id.logo;
            int down = (i + columns < count) ? grid.getChildAt(i + columns).getId() : card.getId();
            card.setNextFocusLeftId(left);
            card.setNextFocusRightId(right);
            card.setNextFocusUpId(up);
            card.setNextFocusDownId(down);
        }
        logo.setNextFocusLeftId(R.id.logo);
        logo.setNextFocusRightId(R.id.logo);
        logo.setNextFocusUpId(count > 0 ? grid.getChildAt(count - 1).getId() : R.id.logo);
        logo.setNextFocusDownId(count > 0 ? grid.getChildAt(0).getId() : R.id.logo);
    }

    private void refreshBadges() {
        for (int i = 0; i < grid.getChildCount(); i++) {
            View card = grid.getChildAt(i);
            AppItem item = AppCard.getItem(card);
            if (item != null) {
                AppCard.setInstalled(card, isInstalled(item.packageName));
            }
        }
    }

    private void showStatus(int status, String detail) {
        int textRes;
        int dotRes;
        switch (status) {
            case HubRepository.STATUS_LIVE:
                textRes = R.string.status_live;
                dotRes = R.drawable.dot_neon;
                break;
            case HubRepository.STATUS_DEMO:
                textRes = R.string.status_demo;
                dotRes = R.drawable.dot_silver;
                break;
            case HubRepository.STATUS_OFFLINE:
                textRes = R.string.status_offline;
                dotRes = R.drawable.dot_silver;
                break;
            default:
                textRes = R.string.status_connecting;
                dotRes = R.drawable.dot_silver;
                break;
        }
        statusText.setText(textRes);
        statusDot.setBackgroundResource(dotRes);
        statusDetail = detail == null ? "" : detail;
    }

    // ------------------------------------------------------------------
    // Acoes
    // ------------------------------------------------------------------

    /** Clique/OK em um card: abre o app instalado ou inicia o download do APK. */
    private void onCardClicked(AppItem item) {
        if (item == null) {
            return;
        }
        if (item.packageName != null && !item.packageName.isEmpty()) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(item.packageName);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(launch);
                    return;
                } catch (Exception ignored) {
                    // Nao conseguiu abrir: segue para o download.
                }
            }
        }
        DownloadDialog.show(this, item);
    }

    /**
     * Gatilho secreto: 15 toques seguidos na logo SMARTED.
     * Funciona com toque na tela e com o botao OK/Enter do controle remoto
     * (o proprio View chama performClick() ao soltar essas teclas).
     */
    private void onLogoClicked() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastTapAt > TAP_RESET_MS) {
            logoTaps = 0;
        }
        lastTapAt = now;
        logoTaps++;
        if (logoTaps >= SECRET_TAPS) {
            logoTaps = 0;
            AdminLoginDialog.show(this);
        }
    }

    private boolean isInstalled(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        try {
            getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Evita que o conteudo fique sob a barra de status/navegacao. */
    private void applySystemBarInsets(final View root) {
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                } else {
                    v.setPadding(
                            insets.getSystemWindowInsetLeft(),
                            insets.getSystemWindowInsetTop(),
                            insets.getSystemWindowInsetRight(),
                            insets.getSystemWindowInsetBottom());
                }
                return insets;
            }
        });
        root.requestApplyInsets();
    }
}
