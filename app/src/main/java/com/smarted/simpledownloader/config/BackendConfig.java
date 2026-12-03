package com.smarted.simpledownloader.config;

/**
 * Servidor da lista de apps: um arquivo JSON (hub.json) no repositorio do projeto
 * no GitHub.
 *
 *  - Leitura: todos os aparelhos leem o arquivo publico, sem nenhuma credencial.
 *    O app busca a lista ao abrir e continua conferindo de tempos em tempos;
 *  - Escrita: o painel administrativo grava com um token do GitHub informado pelo
 *    administrador no proprio aparelho. O token fica guardado so no aparelho e
 *    nunca vai para o APK.
 */
public final class BackendConfig {

    /** Dono e repositorio onde fica o arquivo da lista. */
    public static final String OWNER = "edinhoms97-creator";
    public static final String REPO = "SIMPLE-DOWNLOADER";

    /** Caminho do arquivo da lista dentro do repositorio. */
    public static final String PATH = "hub.json";

    /** Branch principal (onde o arquivo fica depois do merge). */
    public static final String DEFAULT_REF = "main";

    /** Branch alternativa, usada enquanto o arquivo nao existe na principal. */
    public static final String FALLBACK_REF = "arena/3865015f-simple-downloader";

    /** Identificacao do app nas chamadas ao GitHub (exigido pela API). */
    public static final String USER_AGENT = "SimpleDownloader";

    private BackendConfig() {
    }

    /** true quando o servidor esta configurado (sincronizacao remota ativa). */
    public static boolean isConfigured() {
        return !OWNER.isEmpty() && !REPO.isEmpty() && !PATH.isEmpty();
    }

    /** Base da API REST do repositorio. */
    public static String apiBase() {
        return "https://api.github.com/repos/" + OWNER + "/" + REPO;
    }

    /** Base do CDN (raw) do repositorio, usada quando a API limita as requisicoes. */
    public static String rawBase() {
        return "https://raw.githubusercontent.com/" + OWNER + "/" + REPO;
    }

    /** Branches onde o arquivo e procurado, em ordem. */
    public static String[] refs() {
        return new String[]{DEFAULT_REF, FALLBACK_REF};
    }
}
