# Simple Downloader

Hub de downloads de apps para **Android** (celular, Android TV, Fire TV Stick e TV Box).
A lista de apps é gerenciada por um painel administrativo oculto e sincronizada **em tempo real**
com todos os aparelhos que têm o app instalado — sem precisar reinstalar.

- Nome do app: **Simple Downloader**
- Logo no topo: **SMARTED**
- APK enxuto: sem AndroidX nem bibliotecas de terceiros (R8 + remoção de recursos).
  O release atual tem **cerca de 136 KB** — muito abaixo do limite de 25 MB para upload no Facebook.

## O que o app faz

| Recurso | Detalhe |
| --- | --- |
| Hub de apps | Cards com ícone, nome e selo **BAIXAR** / **INSTALADO** |
| Toque ou botão OK do controle | Abre o app se já estiver instalado; senão baixa o APK com barra de progresso e abre o instalador |
| Download | `DownloadManager` do Android (continua em segundo plano); links diretos de qualquer tamanho, sem limite de MB. O instalador só abre depois que o arquivo termina de baixar e é validado como APK |
| Painel admin oculto | 15 toques/OK seguidos na logo SMARTED → login |
| Sincronização | Firebase Realtime Database em tempo real (Server-Sent Events) + cache local |
| Offline | Abre na hora com a última lista recebida e continua exibindo os apps se a internet oscilar |
| TV | Manifesto com `leanback`, banner, foco por D-pad, borda branca e zoom de 1,05× no item focado |

## Gerando o APK

### Opção 1 — GitHub Actions (não precisa instalar nada)

Cada build publica uma **Release** no GitHub com o arquivo `.apk` anexado (nada de zip):

1. A cada push na `main` (ou na branch de trabalho), o workflow **Build APK** roda os testes,
   gera o APK release assinado e atualiza a Release **`latest`**.
2. Baixe direto o APK mais recente (link fixo, sempre o último build):
   <https://github.com/edinhoms97-creator/SIMPLE-DOWNLOADER/releases/download/latest/SimpleDownloader-release.apk>
3. Para gerar em qualquer branch: aba **Actions** → workflow **Build APK** → **Run workflow**.
4. Para uma Release versionada: crie uma tag `v1.0.0` (`git tag v1.0.0 && git push origin v1.0.0`).

Sem os *secrets* de assinatura, o workflow gera uma **chave temporária** só para aquele run:
o APK instala normalmente, mas builds seguintes terão outra chave (não dá para atualizar por cima).
Para uma chave definitiva, crie um keystore e cadastre os *secrets* do repositório:

```bash
keytool -genkeypair -v -keystore release.jks -alias release -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.jks        # cole em KEYSTORE_BASE64
```

| Secret | Valor |
| --- | --- |
| `KEYSTORE_BASE64` | conteúdo do `.jks` em base64 |
| `KEYSTORE_PASSWORD` | senha do keystore |
| `KEY_ALIAS` | alias da chave |
| `KEY_PASSWORD` | senha da chave |

### Opção 2 — Android Studio

Abra a pasta do projeto, aguarde o *sync* do Gradle e use
**Build → Generate Signed Bundle / APK → APK → release**.

### Opção 3 — Linha de comando

```bash
./gradlew :app:assembleRelease      # APK release (R8 + shrinkResources)
./gradlew :app:assembleDebug        # APK debug
./gradlew :app:testReleaseUnitTest  # testes unitários
```

Para assinar localmente, crie `keystore.properties` na raiz (fora do Git):

```properties
storeFile=/caminho/release.jks
storePassword=...
keyAlias=release
keyPassword=...
```

## Configurando o Firebase (necessário para sincronizar)

O app usa o **Realtime Database** porque ele oferece streaming por REST (Server-Sent Events),
dispensando o SDK do Firebase e mantendo o APK pequeno. O plano **Spark é gratuito**.

1. Crie um projeto em <https://console.firebase.google.com>.
2. Menu **Build → Realtime Database** → **Criar banco de dados** (escolha a região).
3. Copie a URL do banco (ex.: `https://meu-projeto-default-rtdb.firebaseio.com`).
4. Abra `app/src/main/java/com/smarted/simpledownloader/config/BackendConfig.java`
   e preencha `DATABASE_URL`.
5. Escolha **uma** das duas formas de escrita:

### Opção 1 — Firebase Authentication (recomendada)

1. **Build → Authentication** → ative o provedor **E-mail/senha** e crie um usuário
   (ex.: `painel@seudominio.com`).
2. **Configurações do projeto → Geral** → copie a **Web API Key**.
3. Preencha em `BackendConfig.java`:

```java
public static final String WEB_API_KEY = "AIza...";
public static final String ADMIN_EMAIL = "painel@seudominio.com";
public static final String ADMIN_PASSWORD = "senha-do-usuario";
```

4. Regras do Realtime Database (**Regras**):

```json
{
  "rules": {
    "hub": {
      ".read": true,
      ".write": "auth != null"
    }
  }
}
```

### Opção 2 — Database Secret (mais simples)

1. **Configurações do projeto → Contas de serviço → Database secrets** → gere uma chave.
2. Preencha `DATABASE_SECRET` em `BackendConfig.java` (deixe a Opção 1 em branco).
3. Regras: a escrita pode ficar bloqueada, pois o *secret* ignora as regras:

```json
{
  "rules": {
    "hub": {
      ".read": true,
      ".write": false
    }
  }
}
```

> O *Database Secret* é um recurso legado do Firebase. Se ele não aparecer no console, use a Opção 1.

6. Gere o APK de novo. O status no topo do app muda de **SEM CONEXÃO** para
   **SINCRONIZADO** quando a sincronização conecta.

### Formato dos dados no banco

```
hub
└── apps
    └── <id gerado>
        ├── name         "Meu App"
        ├── apkUrl       "https://exemplo.com/meu-app.apk"
        ├── packageName  "com.exemplo.meuapp"   (opcional)
        ├── iconUrl      "https://.../icone.png" ou "data:image/png;base64,..."
        ├── order        0, 1, 2, ...
        └── updatedAt    1730000000000
```

## Painel administrativo

- **Como abrir:** 15 toques seguidos na logo **SMARTED** (toque na tela ou botão OK/Enter do
  controle remoto). Uma pausa maior que 2,5 s entre dois toques, ou sair da tela, zera o contador.
- **Credenciais:** usuário `admin1997`, senha `admin577`.
- **O que dá para fazer:** adicionar app (nome, URL direta do APK, Package Name opcional,
  ícone por URL ou imagem do aparelho), editar, excluir e reordenar (botões ↑ ↓).
- Cada alteração é gravada no Firebase e aparece na hora em todos os aparelhos.

### Trocando usuário e senha

As credenciais não ficam em texto puro no APK: são comparadas por hash SHA-256 com sal e 4096 iterações.

```bash
python3 tools/admin_hash.py novoUsuario novaSenha
```

Copie `USER_HASH` e `PASS_HASH` para
`app/src/main/java/com/smarted/simpledownloader/util/AdminAuth.java`.

## Cadastrando apps

- **URL do APK:** precisa ser um link direto (o download começa sem página intermediária).
  Funciona com GitHub Releases, S3, Firebase Storage, Cloudflare R2 etc., sem limite de tamanho.
  - **Dropbox:** pode colar o link de compartilhamento como ele aparece, com `dl=0` ou `dl=1`.
    O app troca automaticamente para `dl=1` (download direto) na hora de baixar.
  - **Google Drive:** não é um link direto; prefira outro servidor.
- **Package Name (opcional):** se preenchido e o app já estiver instalado, o card mostra
  **INSTALADO** e abre o app em vez de baixar.
- **Ícone:** URL de imagem (PNG/JPG) ou uma imagem escolhida no aparelho — ela é reduzida
  para até 192 px e guardada junto do cadastro (limite de 150 KB).

## Android TV, Fire TV Stick e TV Box

- O manifesto declara `android.software.leanback` e `android.hardware.touchscreen` como
  `required="false"`, além de `LEANBACK_LAUNCHER` na tela principal.
- Todos os elementos interativos são focáveis por toque e por controle remoto.
- `nextFocusUp/Down/Left/Right` explícitos em todos os cards e botões: o foco nunca se perde.
- O item focado recebe borda branca (`StateListDrawable`) e zoom de 1,05× (`StateListAnimator`).
- Um toque já aciona o item (o foco e a ação acontecem juntos), sem precisar tocar duas vezes.
- Para instalar: copie o APK para o aparelho (pendrive ou app de arquivos) e abra-o, ou use
  `adb install SimpleDownloader-release.apk`. Na primeira instalação, autorize
  **Instalar apps desconhecidos** para o Simple Downloader.

## Estrutura do projeto

```
app/src/main/
├── AndroidManifest.xml
├── assets/fonts/                 Poppins (subconjunto latin) + licença OFL
├── java/com/smarted/simpledownloader/
│   ├── SimpleDownloaderApp.java  Inicialização (fontes + sincronização)
│   ├── MainActivity.java         Hub: logo, grade de cards, foco por D-pad
│   ├── AdminActivity.java        Painel administrativo (CRUD + reordenação)
│   ├── config/BackendConfig.java URL e credenciais do Firebase
│   ├── data/                     Cliente REST/SSE do Realtime Database, cache, repositório
│   ├── install/                  Provedor de APK, instalador, pasta de downloads
│   ├── model/AppItem.java        Modelo do app
│   ├── net/                      Download do APK, ícones, conectividade
│   ├── ui/                       Cards, diálogos, fontes, utilitários de imagem
│   └── util/                     Credenciais do painel, IDs, formatação, detecção de TV
└── res/                          Layouts, drawables, animações, cores, dimens, strings
app/src/test/                     Testes unitários (JUnit)
tools/                            Geração de ícones/banner e de hashes do painel
.github/workflows/build-apk.yml   Build do APK no GitHub Actions
```

## Visual

A interface segue o site de referência e usa **apenas preto, branco e cinza**: fundo escuro
profundo (`#040404`), superfícies grafite (`#0D0D0D`, `#1B1B1B`), bordas sutis (`#2E2E2E`),
texto off-white (`#F6F5F3`), fonte **Poppins**, títulos em caixa alta com tracking apertado,
botões de cantos retos e CTA claro com texto escuro.

O item em foco (controle remoto, D-pad ou toque) recebe borda branca e zoom de 1,05×.
Não há nenhuma cor no app, nem no ícone nem no banner da TV.

## Segurança

- As credenciais do painel e a chave de escrita do Firebase ficam dentro do APK. Quem
  descompilar o APK consegue extraí-las: use um projeto Firebase dedicado só para este app
  e não reutilize senhas de outros serviços.
- Nunca versione o keystore nem o `keystore.properties` (já estão no `.gitignore`).

## Licença das fontes

Poppins — SIL Open Font License 1.1 (`app/src/main/assets/fonts/OFL.txt`).
