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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Fonte unica da lista de apps.
 *
 *  - Ao abrir: mostra o cache local (instantaneo) e busca a lista no servidor;
 *  - Sincronizacao: a cada 30 s o app confere se o arquivo da lista mudou no
 *    servidor; qualquer alteracao feita no painel administrativo aparece em
 *    todos os aparelhos, inclusive nos recem-instalados;
 *  - Sem internet: continua exibindo a ultima lista recebida;
 *  - Sem servidor configurado: modo local (salva so no aparelho).
 *
 * Todas as leituras e gravacoes passam pela mesma thread de trabalho, entao a
 * lista aplicada e sempre a mais recente. Os callbacks sao entregues na thread principal.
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

    /** Resultado de uma busca manual (botao SINCRONIZAR). */
    public interface SyncCallback {
        void onResult(int count, String error);
    }

    /** Resultado da verificacao do token do painel. */
    public interface TokenCallback {
        void onResult(GitHubHubClient.TokenInfo info, String error);
    }

    /** Intervalo entre as buscas automaticas no servidor. */
    static final long POLL_INTERVAL_MS = 30L * 1000L;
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
    private final AdminTokenStore tokenStore;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService io = Executors.newSingleThreadScheduledExecutor();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<AppItem> items = new ArrayList<>();
    private final boolean remote;

    private GitHubHubClient client;
    private int status = STATUS_CONNECTING;
    private String statusDetail = "";
    private String signature = "";
    private boolean started;
    private long lastForegroundRefresh;
    private long lastSyncAt;

    private HubRepository(Context context) {
        this.cache = new LocalCache(context);
        this.tokenStore = new AdminTokenStore(context);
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

        client = new GitHubHubClient(
                BackendConfig.apiBase(),
                BackendConfig.rawBase(),
                BackendConfig.PATH,
                BackendConfig.refs(),
                BackendConfig.USER_AGENT,
                tokenStore.get());
        setStatus(STATUS_CONNECTING, null);
        // Busca a lista ao abrir e repete a cada 30 s.
        io.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                fetchInto();
            }
        }, 0L, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
        // A busca inicial ja vale como a atualizacao da abertura do app.
        lastForegroundRefresh = System.currentTimeMillis();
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

    /** Instante da ultima busca bem-sucedida no servidor (0 se nenhuma). */
    public long getLastSyncAt() {
        return lastSyncAt;
    }

    /** Branch de onde a lista foi lida (vazio se ainda nao leu). */
    public String getSyncRef() {
        GitHubHubClient current = client;
        String ref = current == null ? null : current.getCurrentRef();
        return ref == null ? "" : ref;
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** Busca a lista no servidor agora (uma requisicao) e avisa o resultado. */
    public void refreshNow(final SyncCallback callback) {
        if (!remote) {
            postSync(callback, getItems().size(), null);
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                String error = fetchInto();
                postSync(callback, getItems().size(), error);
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
        refreshNow(null);
    }

    /**
     * Salva a lista completa (adicionar, editar, excluir, reordenar).
     * Com o servidor configurado, grava no repositorio e todos os aparelhos recebem.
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
                    client.putRoot(JsonMapper.rootToJson(sorted));
                    replaceItems(sorted, true);
                    notifyItems();
                    lastSyncAt = System.currentTimeMillis();
                    setStatus(STATUS_LIVE, null);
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
                        final String message = message(e);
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
    // Token do painel administrativo
    // ------------------------------------------------------------------

    public boolean hasAdminToken() {
        return tokenStore.has();
    }

    /** Guarda o token do GitHub (no aparelho) e passa a usalo nas gravacoes. */
    public void setAdminToken(String token) {
        tokenStore.set(token);
        GitHubHubClient current = client;
        if (current != null) {
            current.setToken(tokenStore.get());
        }
    }

    /** Confere se o token e valido e tem permissao de escrita. */
    public void verifyToken(final TokenCallback callback) {
        if (callback == null) {
            return;
        }
        final GitHubHubClient current = client;
        if (!remote || current == null) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    callback.onResult(null, "servidor nao configurado");
                }
            });
            return;
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                GitHubHubClient.TokenInfo info = null;
                String error = null;
                try {
                    info = current.verifyToken();
                } catch (Exception e) {
                    error = message(e);
                }
                final GitHubHubClient.TokenInfo result = info;
                final String failure = error;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onResult(result, failure);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // Internos
    // ------------------------------------------------------------------

    /** Busca a lista no servidor. Devolve null em caso de sucesso ou a mensagem de erro. */
    private String fetchInto() {
        try {
            JSONObject root = client.fetch();
            if (root != null) {
                applyRemote(root);
            }
            lastSyncAt = System.currentTimeMillis();
            setStatus(STATUS_LIVE, null);
            return null;
        } catch (Exception e) {
            String message = message(e);
            setStatus(STATUS_OFFLINE, message);
            return message;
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

    private void postSync(final SyncCallback callback, final int count, final String error) {
        if (callback == null) {
            return;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                callback.onResult(count, error);
            }
        });
    }

    private static String message(Exception e) {
        String text = e.getMessage();
        return text == null || text.isEmpty() ? e.toString() : text;
    }
}
