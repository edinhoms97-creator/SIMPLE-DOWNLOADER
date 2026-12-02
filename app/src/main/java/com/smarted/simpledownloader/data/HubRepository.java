package com.smarted.simpledownloader.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.smarted.simpledownloader.config.BackendConfig;
import com.smarted.simpledownloader.model.AppItem;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fonte unica da lista de apps.
 *
 *  - Ao abrir: carrega o cache local (instantaneo) e inicia a sincronizacao;
 *  - Em tempo real: mantem um fluxo continuo com o servidor; qualquer alteracao feita no
 *    painel administrativo chega na hora em todos os aparelhos com o app instalado;
 *  - Sem internet: continua exibindo a ultima lista recebida;
 *  - Sem servidor configurado: modo local (salva so no aparelho).
 *
 * Todos os callbacks sao entregues na thread principal.
 */
public final class HubRepository {

    public static final int STATUS_LOCAL = 0;
    public static final int STATUS_CONNECTING = 1;
    public static final int STATUS_LIVE = 2;
    public static final int STATUS_OFFLINE = 3;

    public interface Listener {
        void onItemsChanged(List<AppItem> items);

        void onStatusChanged(int status, String detail);
    }

    public interface SaveCallback {
        void onSuccess();

        void onError(String message);
    }

    /** Intervalo da sincronizacao de seguranca (caso o fluxo em tempo real caia). */
    private static final long REFRESH_INTERVAL_MS = 5L * 60L * 1000L;
    /** Intervalo minimo entre duas buscas ao abrir/voltar para o app. */
    private static final long FOREGROUND_REFRESH_MS = 15L * 1000L;

    private static HubRepository instance;

    public static synchronized HubRepository get(Context context) {
        if (instance == null) {
            instance = new HubRepository(context.getApplicationContext());
        }
        return instance;
    }

    private final LocalCache cache;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<AppItem> items = new ArrayList<>();
    private final boolean remote;

    private FirebaseRealtimeClient client;
    private int status = STATUS_CONNECTING;
    private String statusDetail = "";
    private String signature = "";
    private boolean started;
    private long lastForegroundRefresh;

    private final Runnable periodicRefresh = new Runnable() {
        @Override
        public void run() {
            refreshNow();
            main.postDelayed(this, REFRESH_INTERVAL_MS);
        }
    };

    private HubRepository(Context context) {
        this.cache = new LocalCache(context);
        this.remote = BackendConfig.isConfigured();
    }

    /** Inicia o carregamento do cache e a sincronizacao. Chamar uma unica vez. */
    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;

        List<AppItem> cached = cache.load();
        if (!cached.isEmpty()) {
            replaceItems(cached, false);
            notifyItems();
        }

        if (!remote) {
            setStatus(STATUS_LOCAL, null);
            return;
        }

        client = new FirebaseRealtimeClient(
                BackendConfig.baseUrl(),
                BackendConfig.ROOT_PATH,
                BackendConfig.DATABASE_SECRET,
                BackendConfig.WEB_API_KEY,
                BackendConfig.ADMIN_EMAIL,
                BackendConfig.ADMIN_PASSWORD);
        setStatus(STATUS_CONNECTING, null);
        client.startStream(new FirebaseRealtimeClient.StreamListener() {
            @Override
            public void onSnapshot(JSONObject root) {
                applyRemote(root);
            }

            @Override
            public void onChanged() {
                refreshNow();
            }

            @Override
            public void onState(int state, String detail) {
                if (state == FirebaseRealtimeClient.STATE_LIVE) {
                    setStatus(STATUS_LIVE, null);
                } else if (state == FirebaseRealtimeClient.STATE_CONNECTING) {
                    setStatus(STATUS_CONNECTING, null);
                } else {
                    setStatus(STATUS_OFFLINE, detail);
                }
            }
        });
        io.execute(new Runnable() {
            @Override
            public void run() {
                fetchInto();
            }
        });
        // A busca inicial ja vale como a atualizacao da abertura do app.
        lastForegroundRefresh = System.currentTimeMillis();
        main.postDelayed(periodicRefresh, REFRESH_INTERVAL_MS);
    }

    /** true quando o servidor esta configurado (sincronizacao remota ativa). */
    public boolean isRemote() {
        return remote;
    }

    public synchronized List<AppItem> getItems() {
        return new ArrayList<>(items);
    }

    public synchronized int getStatus() {
        return status;
    }

    public synchronized String getStatusDetail() {
        return statusDetail;
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** Recarrega a lista do servidor agora (uma requisicao). */
    public void refreshNow() {
        if (!remote) {
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                fetchInto();
            }
        });
    }

    /**
     * Chamado ao abrir ou voltar para o app: garante que a lista exibida e a mais recente
     * (inclusive em aparelhos recem-instalados). Faz no maximo uma busca a cada 15 s.
     */
    public void onForeground() {
        if (!remote) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastForegroundRefresh < FOREGROUND_REFRESH_MS) {
            return;
        }
        lastForegroundRefresh = now;
        refreshNow();
    }

    /**
     * Salva a lista completa (adicionar, editar, excluir, reordenar).
     * Com o servidor configurado, grava no banco e todos os aparelhos recebem na hora.
     */
    public void saveAll(final List<AppItem> newItems, final SaveCallback callback) {
        final List<AppItem> sorted = JsonMapper.sortedCopy(newItems);
        if (!remote) {
            replaceItems(sorted, true);
            notifyItems();
            if (callback != null) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onSuccess();
                    }
                });
            }
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    client.putApps(JsonMapper.appsToJson(sorted));
                    replaceItems(sorted, true);
                    notifyItems();
                    if (callback != null) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                callback.onSuccess();
                            }
                        });
                    }
                } catch (Exception e) {
                    if (callback != null) {
                        final String message = e.getMessage() == null ? e.toString() : e.getMessage();
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                callback.onError(message);
                            }
                        });
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------------
    // Internos
    // ------------------------------------------------------------------

    private void fetchInto() {
        try {
            applyRemote(client.fetch());
        } catch (Exception e) {
            setStatus(STATUS_OFFLINE, e.getMessage());
        }
    }

    /** Aplica um snapshot remoto, atualizando cache e listeners se algo mudou. */
    private synchronized void applyRemote(JSONObject root) {
        List<AppItem> parsed = JsonMapper.parseApps(root);
        if (JsonMapper.signature(parsed).equals(signature)) {
            return;
        }
        replaceItems(parsed, true);
        notifyItems();
    }

    private synchronized void replaceItems(List<AppItem> newItems, boolean persist) {
        items.clear();
        items.addAll(newItems);
        signature = JsonMapper.signature(newItems);
        if (persist) {
            cache.save(newItems);
        }
    }

    private void notifyItems() {
        main.post(new Runnable() {
            @Override
            public void run() {
                List<AppItem> snapshot = getItems();
                for (Listener listener : listeners) {
                    listener.onItemsChanged(snapshot);
                }
            }
        });
    }

    private void setStatus(final int newStatus, final String detail) {
        synchronized (this) {
            if (status == newStatus && (detail == null || detail.equals(statusDetail))) {
                return;
            }
            status = newStatus;
            statusDetail = detail == null ? "" : detail;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Listener listener : listeners) {
                    listener.onStatusChanged(newStatus, detail);
                }
            }
        });
    }
}
