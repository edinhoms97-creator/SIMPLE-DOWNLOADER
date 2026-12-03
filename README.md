# Simple Downloader

Hub de downloads de apps para **Android** (celular, Android TV, Fire TV Stick e TV Box).
A lista de apps é gerenciada por um painel administrativo oculto e sincronizada com todos os
aparelhos que têm o app instalado — sem precisar reinstalar.

- Nome do app: **Simple Downloader**
- Logo no topo: **SMARTED**
- APK enxuto: sem AndroidX nem bibliotecas de terceiros (R8 + remoção de recursos).
  O release atual tem **cerca de 236 KB** — muito abaixo do limite de 25 MB.
- Visual: **glassmorphism preto** sobre o papel de parede, apenas preto, branco e cinza.

## O que o app faz

| Recurso | Detalhe |
| --- | --- |
| Hub de apps | Cards de vidro fosco com ícone, nome e selo **BAIXAR** / **INSTALADO** |
| Toque ou botão OK do controle | Abre o app se já estiver instalado; senão baixa o APK com barra de progresso e abre o instalador |
| Download | `DownloadManager` do Android (continua em segundo plano); se ele falhar, o app baixa por conta própria. Sem limite de tamanho: o instalador só abre depois que o arquivo termina de baixar e é validado como APK |
| Links do Dropbox | Funcionam como estão (`dl=0` ou `dl=1`): o app tenta as formas de download direto e escolhe a que responde com o arquivo |
| Painel admin oculto | 15 toques/OK seguidos na logo SMARTED → login |
| Sincronização | Lista publicada no **GitHub** (`hub.json` do repositório): busca ao abrir, a cada 30 s e ao voltar para o app; usa ETag (HTTP 304) para não gastar requisições |
| Offline | Abre na hora com a última lista recebida e continua exibindo os apps se a internet oscilar |
| TV | Manifesto com `leanback`, banner, foco por D-pad, borda branca e zoom de 1,05× no item focado |

## Sincronização pelo GitHub

Não há servidor próprio nem SDK: a lista fica em um arquivo do próprio repositório e o app usa
só a API REST do GitHub (Java puro).

- **Arquivo da lista:** `hub.json`, na raiz do repositório.
- **Leitura:** pública, sem token — qualquer aparelho lê a lista.
- **Escrita:** só pelo painel administrativo, com um **token do GitHub** informado no login.
  O token fica guardado apenas no aparelho (não vai dentro do APK).
- **Branch:** o app procura o arquivo primeiro na `main` e depois na branch de trabalho
  (`arena/3865015f-simple-downloader`); grava na branch em que o encontrou.

Formato do `hub.json`:

```json
{
  "apps": {
    "<id gerado>": {
      "name": "Meu App",
      "apkUrl": "https://exemplo.com/meu-app.apk",
      "packageName": "com.exemplo.meuapp",
      "iconUrl": "https://.../icone.png",
      "order": 0,
      "updatedAt": 1730000000000
    }
  }
}
```

### Token do GitHub (para gravar pelo painel)

1. GitHub → **Settings → Developer settings → Personal access tokens**.
2. Crie um token com permissão de escrita no repositório (classic: escopo `repo`;
   fine-grained: **Contents: Read and write**).
3. No app: 15 toques na logo → login (`admin1997` / `admin577`) → cole o token no campo
   **Token do GitHub** → **ENTRAR**.
4. O painel mostra o estado do token (válido, sem permissão de escrita, inválido).
   O botão **SINCRONIZAR** busca a lista no servidor na hora.

> O token é uma credencial pessoal. Use um token só para este repositório e **revogue-o**
> quando não for mais usar o painel.

## Gerando o APK

### Opção 1 — GitHub Actions (não precisa instalar nada)

Cada build publica uma **Release** no GitHub com o arquivo `.apk` anexado (nada de zip):

1. A cada push na `main`, o workflow **Build APK** roda os testes, gera o APK release
   assinado e atualiza a Release **`latest`**.
2. Baixe direto o APK mais recente (link fixo, sempre o último build):
   <https://github.com/edinhoms97-creator/SIMPLE-DOWNLOADER/releases/download/latest/SimpleDownloader-release.apk>
3. Para gerar em qualquer branch: aba **Actions** → workflow **Build APK** → **Run workflow**.
4. Para uma Release versionada: crie uma tag `v1.0.0` (`git tag v1.0.0 && git push origin v1.0.0`).

### Assinatura (atualização por cima)

O APK precisa ser assinado sempre com a **mesma chave** para instalar por cima da versão
anterior. O workflow usa, nesta ordem:

1. Os *secrets* `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; ou
2. A chave guardada em uma Release **rascunho** (privada) chamada `signing-key`; ou
3. Uma chave nova, gerada e guardada nessa mesma Release rascunho.

> **Não apague a Release rascunho `signing-key`:** sem ela (e sem os *secrets*), o próximo
> build gera outra chave e o APK novo não instala por cima do antigo.

Para usar uma chave própria:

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

O `versionCode` cresce a cada build (`1000 + número do run`), então o Android sempre aceita
a atualização.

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

## Painel administrativo

- **Como abrir:** 15 toques seguidos na logo **SMARTED** (toque na tela ou botão OK/Enter do
  controle remoto). Uma pausa maior que 2,5 s entre dois toques, ou sair da tela, zera o contador.
- **Credenciais:** usuário `admin1997`, senha `admin577`.
- **O que dá para fazer:** adicionar app (nome, URL do APK, Package Name opcional,
  ícone por URL ou imagem do aparelho), editar, excluir e reordenar (botões ↑ ↓).
- Cada alteração é gravada no `hub.json` do GitHub e aparece em todos os aparelhos.

### Trocando usuário e senha

As credenciais não ficam em texto puro no APK: são comparadas por hash SHA-256 com sal e 4096 iterações.

```bash
python3 tools/admin_hash.py novoUsuario novaSenha
```

Copie `USER_HASH` e `PASS_HASH` para
`app/src/main/java/com/smarted/simpledownloader/util/AdminAuth.java`.

## Cadastrando apps

- **URL do APK:** precisa ser um link direto (o download começa sem página intermediária).
  Funciona com GitHub Releases, S3, Cloudflare R2 etc., sem limite de tamanho.
  - **Dropbox:** pode colar o link de compartilhamento como ele aparece, com `dl=0` ou `dl=1`.
    O app tenta as formas de download direto e usa a primeira que devolver o arquivo.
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
- O item focado recebe borda branca com brilho e zoom de 1,05×.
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
│   ├── config/BackendConfig.java Repositório e branches do GitHub
│   ├── data/                     Cliente REST do GitHub, cache, repositório, JSON
│   ├── install/                  Provedor de APK, instalador, pasta de downloads
│   ├── model/AppItem.java        Modelo do app
│   ├── net/                      Download do APK, ícones, conectividade
│   ├── ui/                       Painéis de vidro, cards, diálogos, fontes
│   └── util/                     Credenciais do painel, IDs, formatação, borrado, TV
└── res/                          Layouts, drawables, animações, cores, dimens, strings
app/src/test/                     Testes unitários (JUnit)
tools/                            Geração de ícones/banner e de hashes do painel
.github/workflows/build-apk.yml   Build do APK no GitHub Actions
```

## Visual

A interface usa **apenas preto, branco e cinza**, em estilo **glassmorphism preto**:

- o papel de parede (`res/drawable-nodpi/wallpaper.jpg`) ocupa a tela inteira sob um veu
  escuro e passa por baixo das barras de status e de navegação;
- cards, status, estado vazio, linhas do painel e diálogos são painéis de vidro fosco:
  o papel de parede aparece borrado atrás de um veu preto, com brilho superior e borda clara;
- o item em foco (controle remoto, D-pad ou toque) recebe borda branca com brilho e zoom de 1,05×;
- fonte **Poppins**, títulos em caixa alta, botões de cantos retos e CTA claro com texto escuro.

Não há nenhuma cor no app, nem no ícone nem no banner da TV.

## Segurança

- As credenciais do painel ficam no APK como hash; o token do GitHub **não** fica no APK:
  é digitado pelo administrador e guardado só no aparelho.
- Nunca versione o keystore nem o `keystore.properties` (já estão no `.gitignore`).

## Licença das fontes

Poppins — SIL Open Font License 1.1 (`app/src/main/assets/fonts/OFL.txt`).
