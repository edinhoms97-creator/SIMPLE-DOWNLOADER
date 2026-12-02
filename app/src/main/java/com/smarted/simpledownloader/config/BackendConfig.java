package com.smarted.simpledownloader.config;

/**
 * Configuracao do backend em tempo real (Firebase Realtime Database).
 *
 * Preencha os campos abaixo com os dados do seu projeto Firebase. O passo a passo
 * completo esta no README.md ("Configurando o Firebase").
 *
 * Enquanto o campo DATABASE_URL estiver com o valor de exemplo, o app roda em
 * "modo demonstracao": a lista e salva apenas no aparelho e nada e sincronizado.
 */
public final class BackendConfig {

    private BackendConfig() {
    }

    /**
     * URL do Realtime Database, sem barra no final.
     * Exemplo: https://meu-projeto-default-rtdb.firebaseio.com
     */
    public static final String DATABASE_URL = "https://SEU-PROJETO-default-rtdb.firebaseio.com";

    /** Caminho raiz dos dados dentro do banco. Nao precisa alterar. */
    public static final String ROOT_PATH = "hub";

    // ---------------------------------------------------------------------
    // Escrita do painel administrativo (escolha UMA das duas opcoes)
    // ---------------------------------------------------------------------

    /**
     * OPCAO 1 (recomendada): conta do Firebase Authentication com permissao de escrita.
     * A Web API Key nao e secreta; o e-mail e a senha do admin sao usados apenas
     * para obter um token de escrita quando o painel salva alteracoes.
     */
    public static final String WEB_API_KEY = "";
    public static final String ADMIN_EMAIL = "";
    public static final String ADMIN_PASSWORD = "";

    /**
     * OPCAO 2 (mais simples, porem legada): Database Secret do Realtime Database.
     * Deixe em branco se usar a OPCAO 1.
     */
    public static final String DATABASE_SECRET = "";

    /** true quando a URL do banco foi realmente configurada. */
    public static boolean isConfigured() {
        String url = DATABASE_URL == null ? "" : DATABASE_URL.trim();
        return url.startsWith("https://") && !url.contains("SEU-PROJETO") && !url.contains("<");
    }

    /** URL base normalizada (sem barra no final). */
    public static String baseUrl() {
        String url = DATABASE_URL == null ? "" : DATABASE_URL.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }
}
