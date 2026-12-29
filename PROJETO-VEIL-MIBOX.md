# Projeto Veil para Mi Box S (MIBOX4) — launcher customizado, YouTube sem anúncios e Continue Watching local

> Documento de estado do projeto — atualizado em **28/12/2026**, após a substituição de **"A Estante" por "Onde assistir"**, os ajustes de Home e da tela "Ao vivo", o colapso de provedores da mesma loja em loja canônica, as correções visuais pós-relatório do Inspetor Visual (splash de janela, menu veil em pt-BR, atribuição só no rodapé de "Onde assistir"), o adendo do Inspetor Visual (canais Amazon e títulos sem letras latinas), o padrão visual oficial do fork (`PADRAO-VISUAL-VEIL.md`, checklist do Inspetor Visual), o build final e a atualização da documentação.
> Este arquivo consolida **o que foi pedido (ideias do usuário)**, **o que já está implementado no código**, **o que falta** e o **estado real do repositório git**.

---

## 1. Onde está o projeto

| O quê | Caminho |
|---|---|
| **Pasta do projeto (workspace)** | `D:\Projeto` |
| **Pasta do projeto Veil (fork, repositório git)** | `D:\Projeto\veil` |
| **Este documento** | `D:\Projeto\veil\PROJETO-VEIL-MIBOX.md` (não fica em `D:\Projeto\`) |
| **Padrão visual oficial (checklist do Inspetor Visual)** | `D:\Projeto\veil\PADRAO-VISUAL-VEIL.md` (documento de design do fork, não rastreado; margens 48 dp — 72 dp em Pareie/Configure —, TopBar compacta × completa, tokens, tipografia, foco e classificação §10) |
| **Código-fonte Android (onde se edita/compila)** | `D:\Projeto\veil\source` |
| **APK de debug gerado (build final)** | `D:\Projeto\veil\source\app\build\outputs\apk\debug\app-debug.apk` (universal; 24.455.147 bytes; SHA-256 `4880AAE3FFA1B9902FFE98AA612F7BCD12DD65ED402EFCF2F3F3A47CB7590852`; cópia idêntica em `%USERPROFILE%\AppData\Local\Temp\opencode\veil-final\app-debug.apk`) |
| **Scripts, SDK, Gradle** | `D:\Projeto\tools` (Android SDK em `D:\Projeto\tools\android-sdk`, Gradle 8.10.2 em `D:\Projeto\tools\gradle-8.10.2`) |
| **Arquivos temporários/evidências** | `%USERPROFILE%\AppData\Local\Temp\opencode\` |
| **Artefatos do YouTube modificado (jar, patches, APKs)** | `%USERPROFILE%\AppData\Local\Temp\opencode\ytmods\` |
| **Backup do Veil oficial 3.4.1 (antes de desinstalar)** | `%USERPROFILE%\AppData\Local\Temp\opencode\veil-official-3.4.1.apk` |

Observações:

- `D:\Projeto` também contém outros projetos que **não têm relação** com este trabalho (`breeno-analysis`, `faber-build`, `voice-tests`, `translation`, `cos17-source`, `s5e8835`, `GMKERNEL*`, `miguel-r8s`, `rdr-logs`, `kernel-5.15-auditoria`, `kernel7-r8s-auditoria`, `scripts`, `models`, `tools`). O projeto deste launcher é somente **`D:\Projeto\veil`**.
- Repositório: fork de `https://github.com/trbrnt/Veil` (licença **GPL-3.0**), commit base `7ec055b` (tag `v3.4.1`, "Lyrics: found even when the player reports the wrong song length").
- **Todas as alterações estão locais e ainda não commitadas** (seção 6).
- `source/keys.properties` **existe**, é **gitignored** (`source/.gitignore`, linha 2) e traz `WEATHER_CITY=Parnamirim`. Não commitar esse arquivo nem outros segredos.
- `IDEIAS!.txt` está com **mojibake de encoding**; não commitar como está (ver seção 5.5).

---

## 2. Ideias e pedidos do usuário (o que foi passado até agora)

### 2.1. Visão geral
- [x] Criar um **launcher estilo Veil customizado** (fork do Veil) para o **Xiaomi Mi Box S (MIBOX4)** do usuário.
- [x] **Manter os visuais e recursos do Veil** (Home com hero/backdrop, Continue Watching, All apps, Loja, Veil Ambient/screensaver, menu do Veil, privacidade, tema, etc.).
- [x] Roda em **Android TV 9 (SDK 28)**, aparelho **armeabi-v7a apenas (32 bits)**, **sem root**. O APK do fork é universal (sem `abiFilters`).
- [x] **Mi Box S precisa continuar rápido/rápido**: 2 GB de RAM, tela 1920×1080, densidade 320, idioma `pt-BR`.

### 2.2. Continue Watching (a ideia central)
- [x] O **Continue Watching deve mostrar o que o usuário assiste na própria TV**, não (só) o que vem de um tracker externo:
  - **YouTube** — vídeos assistidos (título, canal, progresso, arte).
  - **Netflix** — títulos recentes via **importação do CSV oficial** do histórico (seção 5.2).
  - **UniTV** — histórico (Filme / Série / Anime) no Continue Watching. Os **canais ao vivo** que o usuário mais assiste saíram do Continue Watching e agora ficam na tela dedicada **Ao vivo** (seção 4.5), com o tempo assistido por canal guardado no `LocalStore`.
    - Frase do usuário: *"o que eu mais assisto de canais, séries, filmes, animes da UniTV"*. O pedido de canais foi atendido pela tela **Ao vivo** dedicada (decisão de design refletida no código atual; ver seções 2.5 e 4.5).
- [x] Cada item do Continue Watching deve **abrir no app de origem**:
  - YouTube → abre o vídeo no app do YouTube/BirdyTV (deep link `vnd.youtube://watch?v=<id>` quando o ID é resolvido).
  - Netflix → abre o app Netflix (o CSV não traz ID do título; se houver deep link e o Netflix o tratar, abre o título; senão, o app).
  - UniTV → abre o UniTV (título pelo histórico ou canal via acessibilidade quando possível; senão, o app).
- [x] O app deve continuar funcionando como um **launcher normal** (HOME abre o Veil, apps continuam acessíveis em "All apps" etc.).

### 2.3. YouTube sem anúncios na TV
- [x] **YouTube sem anúncios** rodando na TV.
- [x] **Não usar SmartTube.**
- [ ] **Atualização automática, se possível** — o Birdy publica apenas os patches `.mpp`, não um APK pronto. Foi implementado **somente o aviso** de nova versão de patch no menu do Veil (seção 4.2).
- [x] Rota escolhida: **Birdy Patches v2.10.0** + **Morphe Desktop 2.9.0** aplicados sobre o **YouTube for Android TV 7.32.300** oficial → app **BirdyTV**.
- [x] **BirdyTV é o único cliente modificado**; no Veil ele aparece com o **nome e o ícone do YouTube de sistema**; o botão de voz do controle segue com o assistente do Android.
- [x] Manter o **bloqueador de anúncios embutido do Veil (Private DNS)** — ciente de que **DNS não bloqueia anúncios do YouTube** (por isso o BirdyTV é necessário para o YouTube).

### 2.4. Bloqueador de anúncios do Veil
- [x] Manter o `PrivateDns` do Veil: **AdGuard DNS por padrão**, **NextDNS opcional**.
- [x] Requer `pm grant dev.veil.launcher android.permission.WRITE_SECURE_SETTINGS` (feito na instalação).
- [x] Funciona de forma independente do YouTube (bloqueia anúncios em apps/domínios que usam DNS; não no YouTube).

### 2.5. Restrições, preferências e decisões atuais
- [x] **Sem root.**
- [x] **Sem apps pesados**; TV tem 2 GB de RAM e precisa ficar fluida.
- [x] **UI do Veil em português do Brasil** (decisão mais recente; substitui a decisão anterior de manter a interface em inglês). A tradução está **em andamento**: a maior parte das telas já está em pt-BR, mas restam textos em inglês (seção 5.4). Textos de conteúdo local (Continue Watching, canais, etc.) em **pt-BR**.
- [x] Responder sempre em **português do Brasil**.
- [x] **Fileira de apps da Home somente com apps de streaming, no máximo 4**: mais usados nos últimos 7 dias > fixados > restantes instalados; **Ao vivo** (se UniTV instalado) e **Todos os apps** no fim; Launcher Manager/utilitários ficam fora da fileira (continuam na gaveta completa). Modo de apps fixados como alternativa no menu do Veil.
- [x] **Tela "Ao vivo" dedicada** (`Screen.LIVE`) com todos os canais UniTV em grade rolável de 6 colunas + atalhos fixos Globo, SBT e Canais 24h, aberta pelo atalho na fileira de apps. A ideia de uma **fileira recolhível** de canais foi **descartada pelo usuário**; manter a tela dedicada. Canais ao vivo **não entram** no Continue Watching.
- [x] **"Onde assistir" substitui "A Estante"**: tela própria aberta pelo card no fim do Continue Watching, com catálogo TMDB (pt-BR/BR), detalhes com anel % TMDB + crédito, classificação etária + gêneros e provedores no Brasil via TMDB Watch Providers/JustWatch (instalados com "Você tem" e acionáveis; não instalados como lista informativa). `Shelf.kt`, `ShelfScreen.kt` e `RackArt.kt` foram removidos (seção 4.5).
- [x] **Gaveta de apps com categorias**: Favoritos, Streaming, Música, Jogos e Ferramentas.
- [x] **Loja** como item/pill ao lado do wordmark "veil" na barra superior.
- [x] **Netflix por importação do CSV oficial** no celular (phone companion). O cartão abre o app Netflix; o CSV não traz posição exata nem ID do título, mas traz o tipo filme/série, preservado no enriquecimento do TMDB.
- [x] **Birdy Patches** com aviso para versão estável mais nova; a publicação do patch não inclui APK atualizado.
- [x] **AdGuard DNS**, cidade do clima em **Parnamirim** e **sons dos botões desligados** por padrão.
- [x] Remover do instalador local o **envio de relatórios anônimos de instalação**.
- [ ] Desativar/remover da TV apenas os dois clientes de teste instalados como apps de usuário (`com.myyt.tv` e `app.ultimatiumtube.tv`), com reativação via ADB — pendente de execução na TV.
- [ ] Ideias visuais e de layout de `IDEIAS!.txt` (itens 1–10 e opções para a "faixa inferior") seguem **não implementadas**, exceto o que já foi absorvido acima (categorias na gaveta, apps por uso etc.).

---

## 3. Aparelho e ambiente de testes

| Item | Valor |
|---|---|
| Aparelho | Xiaomi Mi Box S (MIBOX4) |
| Android | Android TV 9 (SDK 28), `armeabi-v7a` somente (32 bits) |
| Memória | 2 GB RAM |
| Tela | 1920×1080, densidade 320 |
| Idioma | `pt-BR` |
| ADB | `192.0.2.10:5555` (pareado/autorizado) |
| Root | não |
| Launcher do sistema | Google TV launcher (`com.google.android.apps.tv.launcherx`) — continua sendo o "HOME" do sistema; o **Veil intercepta o botão Home** via acessibilidade (`HomeButtonService`) |

Pacotes relevantes instalados na TV (levantamento anterior; revalidar após as correções):

- `app.birdytv.android.youtube.tv` — **BirdyTV 7.32.300** (YouTube TV sem anúncios).
- `com.global.unitviptv` — UniTV 4.22.0.
- `com.netflix.ninja` — Netflix (app de TV).
- `com.google.android.youtube.tv` — YouTube TV oficial 5.30.340 (fallback).
- `com.google.android.youtube.tvmusic` — YouTube Music.
- `dev.veil.launcher` — fork em debug (`versionName=2.1-source`, `versionCode=3`), instalado no lugar do Veil oficial 3.4.1. O **build final está pronto** (APK debug, SHA-256 `4880AAE3…0852`, 24.455.147 bytes); a instalação registrada na TV era de um build anterior às correções da etapa 1, e a **validação E2E final na Mi Box S** é a pendência oficial (Tester).
- Outros apps vistos em "All apps": Disney+, Google Play Store, Launcher Manager, PatchWall, UltimatiumTube (`app.ultimatiumtube.tv`), Projectivy; e o antigo ReVanced YT TV (`com.myyt.tv`) — **apps de teste a remover no final**.

Build atual (`source/app/build.gradle.kts`):

- `applicationId` / `namespace`: `dev.veil.launcher`
- `versionName = "2.1-source"` e `versionCode = 3` (builds feitos do código, sem tag de release)
- `minSdk = 28`, `targetSdk = 34`, `compileSdk = 34`
- **Sem `abiFilters`**: o APK é universal (não "armeabi-v7a apenas"); a TV só aceita 32 bits.

---

## 4. O que já foi feito (por área)

### 4.1. Fork do Veil, build e testes
- [x] Fork do Veil (`D:\Projeto\veil`) — `source/` com Gradle + Kotlin + Jetpack Compose for TV.
- [x] **Build de debug do estado final**: `:app:assembleDebug` OK (build final pronto); APK universal em `source/app/build/outputs/apk/debug/app-debug.apk` (24.455.147 bytes; SHA-256 `4880AAE3…0852`; substitui o build intermediário `DD589ADE…8FAA` e o `0795BEFD…3E00`).
- [x] **Testes JVM (complementares)**: a suíte em `source/app/src/test` cobre também `WatchNowDataTest` (22 casos); o snapshot anterior à substituição da Estante tinha `:app:testDebugUnitTest` **55/55** (21 existentes + 34 novos) e installer **5/5** (`TraceTest` 3 + `NamesTest` 2). A validação oficial é a **E2E na Mi Box S** (seção 7.3).
- [x] **Instalado na TV** (antes das correções da etapa 1): Veil oficial 3.4.1 desinstalado (APK oficial guardado em backup), fork debug instalado, permissões dadas, serviço de acessibilidade ativado, listener de mídia ativado, `set-home-activity` aplicado (na prática o Google TV launcher continua resolvendo como HOME; o Veil abre pelo botão Home via acessibilidade, igual ao Veil oficial).
- [x] Tela de setup inicial pulada com **"Pular por enquanto"**; a Home do fork abriu com o estado vazio local.

Comandos usados na instalação:
```powershell
adb -s 192.0.2.10:5555 uninstall dev.veil.launcher
adb -s 192.0.2.10:5555 install -r "D:\Projeto\veil\source\app\build\outputs\apk\debug\app-debug.apk"
adb -s 192.0.2.10:5555 shell "pm grant dev.veil.launcher android.permission.WRITE_SECURE_SETTINGS; pm grant dev.veil.launcher android.permission.RECORD_AUDIO; appops set dev.veil.launcher REQUEST_INSTALL_PACKAGES allow; cmd notification allow_listener dev.veil.launcher/dev.veil.launcher.MediaListener"
adb -s 192.0.2.10:5555 shell "settings put secure enabled_accessibility_services dev.veil.launcher/dev.veil.launcher.HomeButtonService; settings put secure accessibility_enabled 1"
adb -s 192.0.2.10:5555 shell "cmd package set-home-activity --user 0 dev.veil.launcher/.MainActivity; settings put secure screensaver_components dev.veil.launcher/dev.veil.launcher.VeilDream"
```

Build (ambiente local):
```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot"; $env:ANDROID_HOME="D:\Projeto\tools\android-sdk"
& "D:\Projeto\tools\gradle-8.10.2\bin\gradle.bat" :app:assembleDebug --console=plain   # rodar em D:\Projeto\veil\source
```
(Compilação incremental ~30–40 s; build frio já chegou a ~6 min. O `AGENT_INSTALL.md` da raiz é o guia upstream com JDK 17/Gradle 8.7/release; o fluxo local acima usa debug, Gradle 8.10.2 e JDK 21.)

### 4.2. YouTube sem anúncios — BirdyTV (rota Birdy Patches / Morphe)
- [x] Estudo das alternativas e decisão pela rota **Birdy Patches v2.10.0** (`BIRDY141/Birdy-Patches`) + **Morphe Desktop 2.9.0** aplicados sobre o **YouTube for Android TV 7.32.300** (xapk oficial).
- [x] **BirdyTV gerado e instalado**:
  - Pacote: `app.birdytv.android.youtube.tv`, label **BirdyTV**, `versionCode 732300320`, `versionName 7.32.300`, `armeabi-v7a`.
  - Patches aplicados: **Custom branding, Disable start on boot, Change package name, BirdyTV settings/scripts, Fix volume keys**; componentes GmsCore/Spoof/Clone desativados (não usados).
  - Activity exportada que trata links: `com.google.android.apps.youtube.tv.activity.ShellActivity`. `MainActivity` não é exportada.
  - Deep link: `vnd.youtube://watch?v=<id>` → funciona com o app **já aquecido**; em **cold start** cai no seletor de perfil ("Adicionar uma c…" / "Convidado").
  - Modo convidado funciona; o usuário ainda **não fez login** com conta Google no BirdyTV.
  - **MediaSession** confirmada: `starboard`, `state=3` (tocando), metadados com `TITLE`, `ARTIST` (canal), `DURATION` (ms), `ALBUM` vazio — sem artwork e sem ID do vídeo na sessão.
  - `uiautomator` não enxerga textos no BirdyTV (árvore vazia).
- [x] Artefatos guardados em `%USERPROFILE%\AppData\Local\Temp\opencode\ytmods\`: `morphe-desktop-2.9.0-all.jar`, `birdy-patches-2.10.0.mpp`, `BirdyTV-7.32.300.apk`, `youtube-tv-7.32.300.xapk`, além de várias capturas/XMLs de análise (`birdy_analysis.md`, `birdy_readme.md`, `apps.md`).
- [x] **Aviso de atualização do BirdyTV implementado (somente aviso)**: `data/UpdateCheck.kt` consulta `releases/latest` de `BIRDY141/Birdy-Patches` (uma vez por dia, junto com a verificação do Veil) e, se o BirdyTV instalado for o build `732300320` e houver patch estável `> 2.10.0`, o menu do Veil (`ui/VeilMenu.kt`) mostra "Patches Birdy X disponíveis" e abre a página de releases. **Não baixa nem instala APK** — aplicar o patch exige gerar e assinar um novo BirdyTV.
- [ ] **Login no BirdyTV** (conta Google) — depende do usuário (ou ser feito na TV com o controle). Com login, reavaliar se o deep link frio ainda mostra o seletor de perfil.
- [ ] **Auto-atualização real do BirdyTV** — não implementada; o repositório do Birdy publica só os patches `.mpp` (não um APK pronto). O aviso no menu é o que existe hoje.

### 4.3. Continue Watching "Esta TV", "Onde assistir" e "Ao vivo" — arquitetura e código

Foi criada uma fonte padrão de Continue Watching, **`Service.LOCAL` ("Esta TV")**, que não depende de conta e lê o que foi assistido na própria TV, mantido num armazenamento local (`LocalStore`). Ao instalar, a tela de setup já mostra "Continuar assistindo: Esta TV" marcado, e a gaveta mostra o pill **"Continuar assistindo: Esta TV · Alterar"**.

Arquivos **novos** (não rastreados):

| Arquivo | O que faz |
|---|---|
| `data/LocalStore.kt` | `Sources` (YOUTUBE/NETFLIX/UNITV, títulos e badges "YT", "N", "UTV"), modelo `LocalItem`, `LocalItem.toWatchItem()`, JSON; `object LocalStore` com `init`, `items`, `find`, `upsert` (merge preservando arte/ids), `update`, `upsertOrUpdate`, `removeByKey`, `saveUniTvHistory`, `replaceNetflixHistory`; limites por fonte (UniTV histórico 90, Netflix 80, YouTube 80; **canais UniTV nunca são descartados**), prefs `"veil_local"`, `@Volatile version` + listeners; `saveArt()`; `fmtDuration()`/`fmtClock()`. Funções puras `mergeLocalItems`, `mergeUniTvHistory` (item inalterado — episode/positionMs/title iguais — mantém `sortTime`/`updatedAt`; item existente alterado e id novo ganham `sortTime = now - index`, `updatedAt = now`, subindo no Continue Watching; canais e outras fontes nunca entram no merge; `trimItems(UNITV, 90)` só corta histórico) e `trimItems`. |
| `data/LocalTracker.kt` | `LocalTracker : Tracker` (sempre conectado, `continueWatching = LocalWatch.pick()`, remover = `LocalStore.removeByKey`), `isSeriesItem` e `pickContinueWatching` (puras): YouTube até **3 vídeos**; Netflix e UniTV (nunca `category == "Canal"`) **último filme + última série**, ou os **2 mais novos de um só tipo**; ordem final por `sortTime` desc. Em `object LocalWatch`: `pick()`, `enrichSome`/`enrichSoon` (TMDB em background, throttle 15 s, 4 por vez), `enrichUnitv`, `enrichNetflix` (tenta o tipo do CSV primeiro e **preserva o tipo do CSV** — `isMovie`/`category`/`runtimeMin` só são sobrescritos quando o match do TMDB concorda com o tipo do CSV; um match do tipo oposto serve só para arte/ids), `historyLine`, `channelLine`, `netflixLine`. Canais ao vivo não aparecem no Continue Watching. `youtubeLine` (código morto) foi removido. |
| `data/YouTubeWatcher.kt` | Gravador do YouTube via **MediaSession** (`MediaSessionManager.addOnActiveSessionsChangedListener` com `MediaListener`): lê título/canal/duração/posição de `app.birdytv.android.youtube.tv` e `com.google.android.youtube.tv`; grava no `LocalStore` ao começar, ao trocar de vídeo, ao pausar/parar, a cada ~15 s tocando e ao destruir a sessão; id = SHA-1 de título+canal; categoria "Vídeo"; progresso = posição/duração; arte da sessão como fallback. **Resolução do ID**: busca o título no YouTube (`youtube.com/results?search_query=...`), escolhe o resultado por `titleScore`/`pickVideoId` com pontuação mínima (`MIN_VIDEO_TITLE_SCORE = 50.0`), sem fallback aleatório; preenche `videoId`, `deepLink = vnd.youtube://watch?v=<id>`, `thumb = i.ytimg.com/vi/<id>/mqdefault.jpg`, `backdrop = i.ytimg.com/vi/<id>/maxresdefault.jpg`. **Privacidade**: a busca envia somente o título da sessão (nunca canal, posição, histórico ou conta); sem correspondência confiável, o item fica sem ID/deep link/thumb e ainda abre o YouTube. |
| `UniTVSync.kt` | Dentro do `HomeButtonService`: (1) **poll passivo a cada 1,5 s somente quando o UniTV está em primeiro plano** (`onWindowChanged` chamado em `TYPE_WINDOW_STATE_CHANGED`); **para no screen-off** (`onScreenOff()`, commitando o tempo do canal já assistido) e **religa no `ACTION_SCREEN_ON`** via `onScreenOn()` se o UniTV estiver em primeiro plano; lê `mTvChannel` e acumula `watchMs` por canal (trecho mínimo de 15 s; grava a cada 15 s e ao trocar de canal/sair/desligar a tela) em itens `category="Canal"`; (2) **sync do histórico** quando o Veil está ocioso na Home por `HOME_QUIET_MS = 40_000L` (40 s), há flag `want` e o serviço é LOCAL: abre o UniTV, clica em `mImgRecords`, seleciona `mRbHistory`, lê `mGridView` (`tvVideoName` + `tvUpdateNum`, total em `mTotalText`), rola com `ACTION_SCROLL_FORWARD` (fallback gesto), interpreta "… Temp.N" → temporada, "Assistiu até o episódio N" → episódio, "Assistiu até o HH:MM:SS" → posição do filme, grava com `LocalStore.saveUniTvHistory` e volta (Back + `goHome()`). Qualquer tecla do controle cancela, salva o parcial e volta ao Veil. `fail()` registra o erro, salva parcial e chama `goHome()`. (3) **lista completa de canais ao vivo** (`ScanMode.ALL_CHANNELS`): varre a lista do UniTV de cima a baixo e guarda os rótulos em `liveChannels`/`live_channels` + `live_channels_at` **somente com topo e fim natural da lista confirmados** (`complete`); TTL de **6 h** (`LIVE_CHANNELS_TTL_MS`), retry mínimo de **30 min** (`LIVE_CHANNELS_RETRY_MS`), falha/varredura incompleta mantém a lista anterior e faz backoff via `live_channels_try`, qualquer tecla cancela e volta ao Veil; `autoVisit` marca visitas automáticas (sync de histórico/varredura da lista) para que **não contem como uso**, não disparem sync ao sair e não marquem uso ao ligar a tela (se a tela desligar durante uma visita automática, `onScreenOn()` devolve ao Veil sem virar visita do usuário). Abertura/verificação de canal usa `matchChannelName`/`channelNameMatches` (de `UniTVChannelNames.kt`), escolhe o melhor candidato global na lista em cache (`channelPicked`) e compara o canal atual com ele, não com "qualquer canal que contém o nome"; **sem hardcode de canal/número**. Também varre e guarda até 12 canais marcados como 24h (`channels24`, `ScanMode.CHANNELS_24H`). Função pura `parseHistory`. |
| `UniTVChannelNames.kt` | Helpers puros (top-level `internal`, sem dependências Android) extraídos do `object UniTVSync` para teste em JVM: `ascii`, `keyOf`, `matchChannelName` e `channelNameMatches`. Ranking de `matchChannelName`: **exato** → **frase contígua de palavras inteiras** → **menos palavras extras** → **sem palavra de notícia** (`news`, `noticia(s)`, `jornal`, `jornalismo`, `24h`/`24hs`) → **menor `keyOf`** → ordem da lista. |
| `data/NetflixHistory.kt` | Parser do **CSV oficial de histórico da Netflix** (`Title`/`Título`, `Date`/`Data`; delimitador `,` ou `;`; aspas; até 2 MB; até 80 títulos; agrupa por título, extrai temporada/episódio quando presente, ignora linhas inválidas, ordena por data e devolve `LocalItem` com `netflixLine`). |
| `data/WatchNow.kt` | Núcleo de **"Onde assistir"** (novo): modelos `Title`, `Row`, `Provider`, `ProviderType` (`FLATRATE`/`FREE`/`ADS`/`RENT`/`BUY`), `Availability`, `ProviderGroup`, `Detail`, `Offers`, `ProviderAction`/`ProviderResult`; `object WatchNow` com `REGION="BR"`, `LANG="pt-BR"`, `BADGE="Você tem"`, `ATTRIBUTION="Dados via JustWatch · TMDB"` e `TMDB_NOTICE`; catálogo `trending/all/week?language=pt-BR` com fallback `movie/popular` + `tv/popular` (region BR), até 20 títulos; detalhe com `append_to_response=images,watch/providers,release_dates` (filme) ou `content_ratings` (série) e `include_image_language=pt,en,null`; `certificationFrom` (BR → US), `logoFrom` (PNG pt → en → qualquer), gêneros `genres[].name` e `percent` no `TitleInfo`; dicionário estático `PROVIDER_PACKAGES` (Netflix 8 → `com.netflix.ninja`/`com.netflix.mediaclient`; Prime Video 119/9 → `com.amazon.amazonvideo.livingroom`; Disney+ 337 → `com.disney.disneyplus`; Max 384/1899 → `com.wbd.stream`/`com.wbd.hbomax`/`com.hbo.hbonow`; Globoplay 307 → `com.globo.globotv`; Apple TV 2/350 → `com.apple.atve.androidtv.appletv`; Paramount+ 531 → `com.cbs.ott`; Crunchyroll 283 → `com.crunchyroll.crunchyroid`; YouTube 192/235 → `com.google.android.youtube.tv` + `app.birdytv.android.youtube.tv`) e `KNOWN_NAMES`; **lojas canônicas**: `STORE_ALIASES` + `canonicalStore(id, name)` (1796 Netflix Standard with Ads → 8; 119/2100/10 → 9 Prime Video, incluindo "Amazon Video" 10; 384 → 1899 Max/HBO Max; 350 → 2 Apple TV; 235 → 192 YouTube; 2303 → 531 Paramount+; ids desconhecidos: fallback por nome normalizado, ex. "Netflix Standard with Ads" → Netflix; canais "… Amazon Channel" não entram nos aliases); `displayName`, `packagesFor` e `organize` usam o id canônico, então a tela mostra um único ícone/nome por loja; **canais Amazon**: `channelParent(name)` devolve a loja pai canônica (ex.: "HBO Max Amazon Channel" → Max 1899; null se a base não é loja conhecida), `organize` omite a oferta "… Amazon Channel" quando a loja pai também está ofertada no mesmo título (sem "Max" + "HBO Max Amazon Channel"); quando o canal aparece sozinho, `displayName` mostra "[Loja] (canal Amazon)" (ex.: "Max (canal Amazon)", "Looke (canal Amazon)") e `providerPackage` nunca resolve canal Amazon para o pacote do Prime Video (canal não vira "Você tem" nem abre o app errado); **títulos**: `preferLatinTitle(localized, original)` usa `original_title`/`original_name` quando o título pt-BR não tem letras latinas e o original tem (ex.: "किंग" → "King"), aplicado em `titlesFrom` e `parseDetail`; caches em memória + disco: `watchnow.json` (catálogo 6 h; parcial 10 min) e `watchnow_providers.json` (72 h; expira em 7 dias, até 400 títulos; guarda só dados do TMDB, nunca `installed`); detalhes 24 h; throttle de 300 ms entre chamadas e pausa de 10 min em HTTP 429; `MiniJson` próprio; `init`, `refresh`, `rows`, `detail`, `availability`, `refreshInstalled`, `installedPackages`, `launchIntent`/`storeIntent`. O modelo prevê `ProviderAction.OpenStore` para app conhecido não instalado, mas a UI atual não abre loja: mostra lista informativa. |
| `ui/WatchNowScreen.kt` | Tela **"Onde assistir"** (`Screen.WATCH_NOW`): backdrop 1280×720 + gradiente `WatchNowArt.shade`, `TopBar` compacta; painel começa **16 dp abaixo da TopBar** (`padding(top = 16.dp)`), logo/título, uma linha de metadados à esquerda agrupando `MetaLine(ano, classificação, gêneros)` + `TmdbScore(compact = true)` (anel **26 dp** + crédito "TMDB" 10 sp) inline (`ano · [classificação] gêneros  (74%) TMDB`), sinopse 2 linhas, "ONDE ASSISTIR" sem atribuição no cabeçalho; atribuição "Dados via JustWatch · TMDB" + aviso TMDB só no rodapé full-width (9 sp, alpha 0.68, `padding(bottom = 12.dp)`); `ProviderArea`: pills das lojas instaladas (logo, selo **"Você tem"**, "Abrir no {nome}") → `state.openOnStore(title, provider)` (abre só o app daquela loja; falha → toast); lojas não instaladas em lista informativa não focável agrupada (`ASSINATURA`/`GRÁTIS`/`COM ANÚNCIOS`/`ALUGAR`/`COMPRAR`); mensagens "Nenhum desses apps está instalado nesta TV.", "Não está disponível para streaming no Brasil.", "Não foi possível consultar onde assistir." + pill "Tentar de novo", "Consultando onde assistir…"; estados de catálogo "Carregando títulos…"/"Não foi possível carregar os títulos."; rail de pôsteres 110×165 dp (`poster(342)`) com `padding(bottom = 28.dp)` (antes 24 dp), foco inicial no 1º pôster, Cima/Baixo entre pôster e pills/retry, OK no pôster também abre a 1ª loja instalada quando o detalhe já chegou; `BroadcastReceiver` de pacotes instalados/removidos → `installedTick`; `produceState` relê instalados via `WatchNow.installedPackages`; `delay(140)` antes de pedir o detalhe; salva `state.watchNowTitle` para o backdrop da Home. |
| `ui/TitleBadges.kt` | Componentes compartilhados: `RatingRing`/`TmdbScore` (anel verde % estilo TMDB com crédito textual "TMDB"; a Home e a tela "Onde assistir" usam o mesmo tamanho compacto: **26 dp** + "TMDB" 10 sp; `compact=false`/36 dp permanece só como variante no componente), `CertificationGenresRow` (classificação em quadradinho + gêneros), `MetaLine` (ano + classificação + gêneros). Na tela "Onde assistir", `MetaLine` e `TmdbScore(compact = true)` ficam juntos, inline e alinhados à esquerda, numa única linha de metadados que agrupa ano, classificação, gêneros e anel. |
| `ui/WatchNowArt.kt` | Artes de "Onde assistir": `card(context, posters)` (card de 3 pôsteres para o card da Home, `LruCache(4)`) e `shade` (gradiente escuro pré-renderizado 960×540 com dither). |
| `app/src/test/.../data/WatchNowDataTest.kt` | Testes dos helpers puros de `WatchNow` (parsers de catálogo/detalhe/providers, mapeamento de pacotes, ordenação/partição instalados, certificação, logo, cache, lojas canônicas, canais Amazon, título latino etc.) — **22 casos**, incluindo `sameStorePlansCollapseIntoOneProvider`, `amazonChannelIsHiddenWhenParentStoreIsOfferedAndNeverLooksInstalled` e `nonLatinLocalizedTitleFallsBackToLatinOriginal`. |
| `res/drawable/logo_tv.xml` | Ícone vetorial de TV (fundo #3D5AFE) usado no card "Esta TV" na tela de conexão. |
| `res/drawable-nodpi/channel_globo.webp` | Logo da Globo para a tela "Ao vivo" (fonte: Wikimedia Commons, citada no README). |
| `res/drawable-nodpi/channel_sbt.webp` | Logo do SBT para a tela "Ao vivo" (fonte: Wikimedia Commons, citada no README). |
| `res/drawable/splash_window.xml` | Splash de janela do cold start (pós-Inspetor Visual): `layer-list` com fundo `@color/veil_bg` (#0B0C0F) e `ic_launcher` centralizado (144 dp), usado como `android:windowBackground` em `themes.xml` para o app não abrir em tela preta. |
| `app/src/test/.../data/NetflixHistoryTest.kt` | Testes do parser de CSV da Netflix (3). |
| `app/src/test/.../ui/CompactVideoTitleTest.kt` | Testes do título compacto dos cartões do YouTube (2). |
| `app/src/test/.../data/YouTubeWatcherMatchTest.kt` | Testes de `titleScore`/`pickVideoId` do `YouTubeWatcher` (11). |
| `app/src/test/.../data/LocalStoreMergeTest.kt` | Testes de `mergeUniTvHistory`/`mergeLocalItems`/`trimItems` (13). |
| `app/src/test/.../UniTVSyncTest.kt` | Testes de `UniTVChannelNames` (`matchChannelName`/`channelNameMatches`/`keyOf`/`ascii`) e `parseHistory` (10). |
| `PADRAO-VISUAL-VEIL.md` | **Padrão visual oficial do fork** (documento de design na raiz do repo, não rastreado; não alterado pelo código): tela virtual 960×540 dp (1 dp = 2 px), margens laterais de **48 dp** nas telas de navegação/imersivas e **72 dp laterais + 48 dp topo/base** em **Pareie seu celular** (`CompanionScreen`) e **Configure o Veil pelo celular** (`SetupScreen`), topo 26 dp (24 dp em Onde assistir), **TopBar compacta** (Home, Onde assistir, Ao vivo) × **completa** (Todos os apps, Loja), 8 temas e tokens de cor/alpha, tipografia Manrope, formas/raios, foco e seleção, anatomia por tela (Home, Onde assistir, Ao vivo, Drawer, Loja, Pareie/Configure/Conectar, Ambient, cold start/splash) e **§10**: relato obrigatório do Inspetor Visual (print + coordenadas + regra + esperado × observado) com classificação **BLOQUEANTE / FORA DO PADRÃO / COSMÉTICO / OK**. É o checklist usado pelo Inspetor Visual na E2E. |

Arquivos **alterados** (principais):

| Arquivo | Mudança |
|---|---|
| `data/Tracker.kt` | `Service.LOCAL("local", "Esta TV", …)` como primeira entrada e **padrão** de `Service.of()`; `currentTracker` devolve `LocalTracker` para LOCAL. |
| `data/WatchItem.kt` | Novos campos `source`, `deepLink`, `customLine`, `customHeroLine`, `category`; `key` local usa `source`; `isLocal`, `sourceTitle`, `pillLine`, `heroLine`. |
| `data/Tmdb.kt` | `Match` + `lookup(query, series)`: busca em pt-BR (`search/multi`, fallbacks, `search/movie|tv`), pontuação por similaridade, detalhes com `images,external_ids`; categoria **"Filme"**, **"Série"** ou **"Anime"** (Animation/Anime/Animação **e** `original_language == ja` ou `origin_country` JP); runtime, imdb, artes; cache em memória. **Novo:** `TitleInfo` ganhou `certification` (classificação etária BR com fallback US; filmes via `release_dates`, séries via `content_ratings`), `genres` (`genres[].name`) e `percent` (nota TMDB em %). |
| `LauncherState.kt` | `Screen` ganhou `WATCH_NOW` e `LIVE` (`Screen.SHELF` removido); `local` tracker; `init` registra listener do `LocalStore`; `refreshWatching` recarrega quando `LocalStore.version` muda, pula `ContinueWatching.withArt` para LOCAL, chama `LocalWatch.enrichSoon()`; `beginSignIn`/`disconnect` para LOCAL; `open(item)` despacha `openYouTube` / `openNetflix` / `openUnitv`; `openUniTvChannel`, `findUniTvChannels24`; `homeIdle(ms)`; `homeApps`: somente `AppCategory.STREAMING`, no máximo **4**, ordenados por mais usados (7 dias) > fixados > restantes instalados, com modo fixados alternativo; `refreshApps` chama `WatchNow.refreshInstalled(context)`; `toggleHomeApps`, `openUsageSettings`; **"Onde assistir"**: `watchNowFocused`, `watchNowTitle`, `openWatchNow()`, `refreshWatchNowInstalled()` (chamado no `onResume`), `openOnStore(title, provider)` (abre só o pacote daquela loja via leanback/launch intent; YouTube usa BirdyTV se instalado, senão YouTube oficial; falha → toast); `checkBirdyPatch`/`availableBirdyPatch`/`openBirdyPatchNotes`; constantes de pacotes (`BIRDY_PKG`, `STOCK_YT_PKG`, `NETFLIX_TV_PKG`, `UNITV_PKG` etc.). |
| `data/Apps.kt` | `AppCategory` (`STREAMING`/`MUSIC`/`GAMES`/`TOOLS`) com pacotes de streaming comuns no Brasil (Disney+, Prime Video, Max/HBO, Globoplay, Paramount+, Apple TV, Crunchyroll, etc.); `Apps.load` carrega apps com banner/ícone (120 px) e categoriza; `Apps.mostUsed` ranqueia por tempo em primeiro plano nos últimos 7 dias via `UsageStatsManager` (`PACKAGE_USAGE_STATS`, soma BirdyTV + YouTube oficial); **BirdyTV exibido como "YouTube"** com ícone/banner do YouTube de sistema e o pacote oficial ocultado. O limite de 4 apps de streaming da Home fica em `LauncherState.homeApps`. |
| `ui/HomeScreen.kt` | Home em pt-BR; `HERO_HEIGHT = 266.dp`; hero sem "Temp./Ep." no topo (prefixo via `uniTvHeroLine`; cartões do CW mantêm), `CertificationGenresRow`, ano + `TmdbScore(compact=true)` (anel 26 dp + crédito TMDB), sinopse até **4 linhas**; estado vazio local; `front = if (state.watchNowFocused) state.watchNowTitle else null` para o backdrop; `ContinueRow`: exclui `category == "Canal"`, sem atalhos de apps no fim, card **"Onde assistir"** no fim (só com `WatchNow.enabled && WatchNow.titles.isNotEmpty()`; 3 pôsteres de `WatchNowArt.card`, textos "Onde assistir"/"Nos seus apps de streaming", foco em `watchNowFocused`); **`LiveScreen`** dedicada (`Screen.LIVE`): atalhos fixos Globo (foco inicial)/SBT/Canais 24h com logos locais, grade rolável **6 colunas** (`LIVE_COLUMNS=6`) com `UniTVSync.liveChannels` (fallback `UniTVSync.channels24` + dica quando a lista completa ainda não existe), `ChannelCircle` 63 dp, canais Globo/SBT/Canais 24h não se repetem na grade; `AppsRow`: `state.homeApps` (até 4 streaming) + **"Ao vivo"** (se `state.sourceApp(Sources.UNITV) != null`, abre `Screen.LIVE`) + **"Todos os apps"** no fim (abre `Screen.DRAWER`). |
| `ui/VeilApp.kt` | Rotas `Screen.WATCH_NOW -> WatchNowScreen(state)` e `Screen.LIVE -> LiveScreen(state)`; Back em `WATCH_NOW`/`LIVE` volta para `Screen.HOME`; menu de item local: abrir na fonte + "Remover de Continuar assistindo". |
| `ui/Components.kt` | **Loja** como pill (`StorePill`) ao lado do wordmark "veil" na `TopBar`; rótulos "Loja"/"Todos os apps" em pt-BR. |
| `ui/VeilMenu.kt` | Menu do Veil em pt-BR (textos visíveis; correções pós-Inspetor Visual): jogadores sem "(instale)" — linha "Não instalado nesta TV: …" abaixo dos chips ("Nuvio"/"Stremio"); "Visualizador" fixo + explicação curta abaixo ("Visualizador indisponível nesta TV"/"Visualizador sem acesso ao áudio"); "Modo ambiente: fotos"/"continuar assistindo" com subtítulo "Arte do que você está assistindo"; "Mais N foto(s) sua(s), adicionada(s) pelo celular"; "$N celular(es) pareado(s) · pareie outro ou esqueça"; UpdateDialog e status do updater em pt-BR via `updateStatusPt`; "Ativo"; gráficos "completo"/"leve"; painel rolável (`verticalScroll`) com padding start/top/end 16 dp e bottom 30 dp (nada encosta na borda arredondada). Modo de apps da Home (mais usados × fixados) e atalho de permissão de uso; **aviso "Patches Birdy X disponíveis"**; seção de atualizações. |
| `ui/DrawerScreen.kt` | Abas de categoria **Favoritos, Streaming, Música, Jogos, Ferramentas**; pill "Continuar assistindo: Esta TV · Alterar". |
| `ui/ConnectScreen.kt` | Card "Esta TV" + fileira de trackers (Trakt, Simkl, MDBList, WeTrakr); foco no serviço atual. |
| `companion/CompanionServer.kt`, `assets/companion/index.html` | Rota `POST /api/netflix/history` (autenticada, limite 2 MB) e tela **Mais → Histórico da Netflix** para escolher o CSV oficial e substituir a importação anterior. |
| `data/UpdateCheck.kt` | Consulta diária do Veil + verificação de patch estável mais novo do Birdy (`BIRDY141/Birdy-Patches`) para o build `732300320`. |
| `ui/Sfx.kt` | **Sons da interface desligados por padrão** (`sounds` default `false`; ligáveis no menu). |
| `VeilApplication.kt` | `Config.init`, `Store.init`, **`WatchNow.init(this)`**, `LocalStore.init(this)`, `YouTubeWatcher.ensureStarted(this)` e `CompanionServer.start(this)` no `onCreate`. |
| `MainActivity.kt` | `onStart` chama `YouTubeWatcher.ensureStarted`; loop de idle chama `state.checkIdle()` e `UniTVSync.maybeSync(state)`; `onResume` chama `refreshApps()`, `refreshWatching()`, `refreshStore()`, **`refreshWatchNowInstalled()`** e **`WatchNow.refresh()`**. |
| `HomeButtonService.kt` | Registra `UniTVSync.attach(this)`, `onWindowChanged(pkg)` em `TYPE_WINDOW_STATE_CHANGED`, `onRemoteKey()` (HOME e teclas durante sync) e um `BroadcastReceiver` de `ACTION_SCREEN_OFF`/`ACTION_SCREEN_ON` que chama `UniTVSync.onScreenOff()`/`onScreenOn()` (desregistrado em `onUnbind`/`onDestroy`, junto de `detach`). |
| `AndroidManifest.xml` | Permissão `PACKAGE_USAGE_STATS`; `<queries>` para BirdyTV, YouTube oficial, Netflix TV/mobile e UniTV. |
| `res/xml/home_button_service.xml` | Flags `flagRequestFilterKeyEvents|flagRetrieveInteractiveWindows|flagReportViewIds`, `canRetrieveWindowContent=true`, `canPerformGestures=true`. |
| `res/values/strings.xml` | `a11y_desc` atualizado para descrever também a leitura do canal ao vivo e do Histórico do UniTV. |
| `res/values/themes.xml` | `Theme.Veil`: `android:windowBackground` mudou de `@color/veil_bg` para `@drawable/splash_window` (splash de janela no cold start). |
| `assets/setup/index.html`, `ui/SetupScreen.kt` | Setup parcialmente traduzido para pt-BR; ainda restam textos em inglês (seção 5.4). |
| `source/installer/...` (`Installer.kt`, `MainActivity.kt`, `EndScreens.kt`, `Net.kt`) | Removido o **relatório anônimo de instalação** (tela `REPORT`, coleta/envio e mensagens); o instalador segue com backup, instalação e desinstalação. |

**Removidos:** `data/Shelf.kt`, `ui/ShelfScreen.kt` e `ui/RackArt.kt` (substituídos por `WatchNow.kt`, `WatchNowScreen.kt` e `WatchNowArt.kt`). Saíram `Screen.SHELF`, `openShelf`/`playFilm`/`hideFilm`/`seenFilm`/`setShelfGenres`, gêneros/“mantidos”/**Seen it** e o clique que tocava o filme no Nuvio/Stremio a partir da Estante. Não restam referências de produção a `Shelf` (só comentários históricos em `WatchNow.kt`/`LauncherState.kt`/`Tracker.kt` e o método `watchedFilms` do contrato `Tracker`, sem uso na UI atual).

### 4.4. Correções aplicadas — etapa 1 e follow-up (Builder 3 + Tester)

**Etapa 1:**

- **`YouTubeWatcher.kt`**:
  - Callbacks de `MediaController` são guardados por token e **desregistrados corretamente** (`callbacks` + `unregisterCallback`) ao sumir/destruir a sessão.
  - `pickVideoId`/`titleScore` substituem a escolha antiga: o melhor resultado só é aceito acima de `MIN_VIDEO_TITLE_SCORE = 50.0`; **sem fallback aleatório** quando nada casa.
  - A busca no YouTube envia **somente o título** da sessão (sem canal/posição/histórico/conta), com comentário de privacidade no código.
- **`LocalStore.kt`**:
  - `saveUniTvHistory` usa `mergeUniTvHistory` + `trimItems`: preserva `sortTime`/`updatedAt` dos itens existentes, mantém ordem estável, faz trim **somente do histórico** (limite 90) e **nunca descarta canais** (`category == "Canal"`).
  - Código morto removido: `LocalStore.remove`/`findByKey` e `LocalWatch.youtubeLine`.
- **`UniTVSync.kt` / `HomeButtonService.kt`**:
  - Poll de 1,5 s roda **somente com o UniTV em primeiro plano**, controlado por `onWindowChanged` a partir de `TYPE_WINDOW_STATE_CHANGED` (entrar no UniTV inicia; qualquer outro app para o poll).
  - Constante real de ociosidade: **`HOME_QUIET_MS = 40_000L`** (não ~6 s).
  - Seleção de canal por `matchChannelName` (nome normalizado), **sem nomes/números de canal fixos no código**.
  - `fail()` registra o motivo, salva o que já foi lido e **chama `goHome()`** para não deixar o usuário preso no UniTV.

**Follow-up (Builder 3) e testes (Tester):**

- **`UniTVChannelNames.kt` (novo, puro/JVM)**: `ascii`, `keyOf`, `matchChannelName` e `channelNameMatches` saíram do `object UniTVSync` e viraram funções top-level `internal` sem dependências Android, testáveis em JVM comum; `UniTVSync.kt` e `HomeButtonService.kt` foram atualizados para usá-las.
- **`UniTVSync.kt` — tela e verificação de canal**:
  - **Screen-off**: `onScreenOff()` para o poll e faz commit do tempo do canal já assistido (mantido); **`ACTION_SCREEN_ON`** chama `onScreenOn()`, que religa o poll se o UniTV estiver em primeiro plano (via `observe()`).
  - A verificação de canal aberto compara o canal atual com o **melhor candidato** (`channelPicked`) em vez de aceitar "qualquer canal que contém o nome"; idem para o caso "já está tocando".
  - Ranking de `matchChannelName`: **exato** → **frase contígua de palavras inteiras** → **menos palavras extras** → **sem palavra de notícia** (`news`, `noticia(s)`, `jornal`, `jornalismo`, `24h`/`24hs`) → **menor `keyOf`** → ordem da lista.
- **`LocalStore.mergeUniTvHistory`**:
  - Item **inalterado** (mesmos episode/positionMs/title) mantém `sortTime`/`updatedAt`.
  - Item existente **alterado** e **id novo** ganham `sortTime = now - index` e `updatedAt = now` (sobem no Continue Watching).
  - Canais (`category == "Canal"`) e outras fontes **nunca entram** no merge; `trimItems(UNITV, 90)` só corta histórico.
- **Testes (snapshot do follow-up)**: `:app:testDebugUnitTest` → **55 testes, 55 passaram** (21 existentes + 34 novos: `YouTubeWatcherMatchTest` 11, `LocalStoreMergeTest` 13, `UniTVSyncTest` 10); `:app:assembleDebug` OK. Depois vieram os testes de "Onde assistir" (`WatchNowDataTest`, 22 casos) e o build final — ver seção 7.3; a validação oficial é a E2E na Mi Box S.

### 4.5. "Onde assistir" no lugar de "A Estante", Home, apps e "Ao vivo" — estado final

**"Onde assistir" (substitui "A Estante"):**

- **Tela e navegação**: card no **fim do Continue Watching** (só aparece com `WatchNow.enabled && WatchNow.titles.isNotEmpty()`); ao focar o card, o hero da Home mostra "Onde assistir / Filmes e séries nos seus apps de streaming" e usa o backdrop do título em foco (`state.watchNowTitle`); OK chama `state.openWatchNow()` → `Screen.WATCH_NOW` (`openWatchNow` relê instalados e dispara `WatchNow.refresh()`; `MainActivity.onResume` chama `refreshWatchNowInstalled()` e `WatchNow.refresh()`; `VeilApplication.onCreate` chama `WatchNow.init(this)`).
- **Catálogo e detalhe**: `WatchNow.rows()` busca `trending/all/week?language=pt-BR` (até 20 títulos; fallback `movie/popular` + `tv/popular` com `region=BR`); `WatchNow.detail()` busca `/movie/{id}` ou `/tv/{id}` com `append_to_response=images,watch/providers,release_dates` (filme) / `content_ratings` (série) e `include_image_language=pt,en,null`. Fornece pôster/banner/logo/sinopse, ano, nota TMDB em % (`percent`), classificação etária BR com fallback US e gêneros `genres[].name`. O título exibido passa por `preferLatinTitle(localized, original)`: quando o título pt-BR do TMDB não tem letras latinas e o original tem (ex.: "किंग" → "King"), usa o original; vale no catálogo (`titlesFrom`) e no detalhe (`parseDetail`).
- **UI (`WatchNowScreen`)**: backdrop em tela cheia + `WatchNowArt.shade`, painel começando **16 dp abaixo da TopBar** (`top = 16.dp`, sem colar no wordmark "veil"), logo ou título, uma linha de metadados alinhada à esquerda que agrupa ano, classificação, gêneros e o anel verde TMDB **compacto** (**26 dp** + crédito "TMDB" 10 sp) inline (`ano · [classificação] gêneros  (74%) TMDB`), sinopse (2 linhas), "ONDE ASSISTIR" (sem atribuição no cabeçalho) e rail de pôsteres 110×165 dp com `bottom = 28.dp`; estados próprios de carregamento/erro do catálogo e do detalhe ("Tentar de novo").
- **Provedores (TMDB Watch Providers / JustWatch, região BR)**: instalados primeiro, com selo **"Você tem"** e ação **"Abrir no {nome}"** → `state.openOnStore(title, provider)` — abre **somente o app daquela loja** (leanback/launch intent; YouTube prefere BirdyTV, senão YouTube oficial); se não abrir, toast "Não foi possível abrir {nome}". Não há deep link por título nem abertura de outra loja. Lojas não instaladas aparecem como **lista informativa não focável**, agrupadas em **ASSINATURA / GRÁTIS / COM ANÚNCIOS / ALUGAR / COMPRAR**; sem nenhum instalado, aparece "Nenhum desses apps está instalado nesta TV." e a lista de disponibilidade continua. Sem provedores no BR: "Não está disponível para streaming no Brasil."; falha: "Não foi possível consultar onde assistir." + "Tentar de novo". O modelo ainda prevê `ProviderAction.OpenStore` (app conhecido não instalado), mas a UI atual não abre loja.
- **Uma loja, um ícone**: provedores TMDB que são a mesma loja em planos/variantes diferentes colapsam num provedor canônico via `canonicalStore(id, name)` (`STORE_ALIASES`: 1796 Netflix Standard with Ads → 8; 119/2100/10 → 9 Prime Video, incluindo "Amazon Video" 10; 384 → 1899 Max/HBO Max; 350 → 2 Apple TV; 235 → 192 YouTube; 2303 → 531 Paramount+; ids desconhecidos: fallback por nome normalizado, ex. "Netflix Standard with Ads" → Netflix; canais "… Amazon Channel" não entram nos aliases). `displayName`, `packagesFor` e `organize` usam o id canônico, então a tela mostra **um único ícone/nome por loja** (ex.: só "Netflix", nunca "Netflix" + "Netflix Standard with Ads"). Motivo: o usuário viu dois ícones de Netflix no mesmo filme na TV.
- **Canais Amazon**: ofertas "… Amazon Channel" (ex.: "HBO Max Amazon Channel") são lojas revendidas via Prime Video. `channelParent(name)` acha a loja pai canônica (ex.: "HBO Max Amazon Channel" → Max 1899; "Looke Amazon Channel" → null). Quando a loja pai também está ofertada no mesmo título, `organize` omite o canal (não aparece "Max" + "HBO Max Amazon Channel"); quando o canal aparece sozinho, permanece como loja separada, com nome pt-BR "[Loja] (canal Amazon)" (ex.: "Max (canal Amazon)", "Looke (canal Amazon)") e sem pacote (`pkg = null`) — `providerPackage` nunca resolve canal Amazon para o pacote do Prime Video, então o canal não vira "Você tem" nem abre o app errado. "Amazon Video" (10) → alias 9 "Prime Video" (coberto por teste).
- **Atribuição e cache**: "Dados via JustWatch · TMDB" + aviso TMDB **somente no rodapé full-width** (9 sp, alpha 0.68, `padding(bottom = 12.dp)`), fora do cabeçalho do painel; catálogo em `watchnow.json` (6 h) e provedores por título em `watchnow_providers.json` (72 h; guarda só dados do TMDB, nunca `installed`; expira em 7 dias, até 400 títulos); throttle de 300 ms entre chamadas e pausa de 10 min em HTTP 429. Instalados são relidos via `PackageManager`, `BroadcastReceiver` de `PACKAGE_ADDED`/`REMOVED`/`REPLACED` e `onResume`.
- **Remoção**: `Shelf.kt`, `ShelfScreen.kt` e `RackArt.kt` apagados; `Screen.SHELF` removido; nenhum uso de `watchedFilms` na UI atual.

**Home:**

- Hero com `HERO_HEIGHT = 266.dp`, sem "Temp./Ep." no topo (`uniTvHeroLine` retira `Temp. N`/`Ep. N` do prefixo; os cartões do Continue Watching mantêm), `CertificationGenresRow`, ano + `TmdbScore(compact = true)` (anel 26 dp + TMDB) e sinopse até **4 linhas**.
- Card "Onde assistir" no fim do Continue Watching; o backdrop do hero usa `state.watchNowTitle` quando `watchNowFocused`.
- Fileira de apps (`AppsRow`): somente `AppCategory.STREAMING`, máximo **4** (`LauncherState.homeApps`: mais usados nos últimos 7 dias > fixados > restantes instalados; modo fixados alternativo), depois **"Ao vivo"** (só se UniTV instalado) e **"Todos os apps"** no fim; Launcher Manager/utilitários ficam fora da fileira (continuam na gaveta).
- Continue Watching local (`pickContinueWatching` + `ContinueRow`): exclui `category == "Canal"`; YouTube até **3 vídeos**; Netflix e UniTV último filme + última série (fallback 2 filmes ou 2 séries); sem atalhos de apps no fim; `enrichNetflix` preserva o tipo do CSV.

**Ao vivo (`Screen.LIVE` / `LiveScreen`):**

- Tela dedicada (não é fileira recolhível) aberta pela pill "Ao vivo" (se UniTV instalado): atalhos fixos **Globo** (foco inicial), **SBT** e **Canais 24h** com logos locais (`channel_globo.webp`, `channel_sbt.webp`), título "Ao vivo", contagem de canais e grade rolável `LazyVerticalGrid` de **6 colunas** (`ChannelCircle` 63 dp) com os demais canais.
- Fonte da grade: `UniTVSync.liveChannels` (lista completa persistida em `live_channels`); antes da primeira varredura, fallback `UniTVSync.channels24` + dica "Os canais são atualizados automaticamente quando a TV fica ociosa na Home."; Globo/SBT/Canais 24h não se repetem na grade.
- Varredura `ALL_CHANNELS` (em background, quando a TV está ociosa na Home): só substitui `live_channels`/`live_channels_at` com **topo + fim natural confirmados**; TTL 6 h; retry mínimo 30 min; falha/cancelamento mantém a lista anterior e faz backoff (`live_channels_try`); qualquer tecla cancela e volta ao Veil; `autoVisit` impede que a visita automática conte como uso, dispare sync ou seja marcada como uso ao religar a tela.
- Escolha de canal: `openUniTvChannel(name)` usa o melhor candidato global da lista em cache (`matchChannelName` → `channelPicked`) e compara com o canal atual; sem hardcode de canal/número. "Canais 24h" chama `findUniTvChannels24()` (`ScanMode.CHANNELS_24H`, até 12 canais).

**Correções visuais pós-relatório do Inspetor Visual (build final `4880AAE3…0852`):**

Referência do Inspetor Visual: [`PADRAO-VISUAL-VEIL.md`](PADRAO-VISUAL-VEIL.md) — padrão visual oficial do fork (margens de 48 dp nas telas de conteúdo e 72 dp nas telas Pareie/Configure; TopBar compacta × completa; tokens, tipografia, foco e seleção; §10 com classificação BLOQUEANTE/FORA DO PADRÃO/COSMÉTICO/OK).

- **Cold start / splash de janela**: novo `res/drawable/splash_window.xml` (`layer-list` simples, sem selo oval: fundo `@color/veil_bg` #0B0C0F + `ic_launcher` centralizado 144 dp) usado como `android:windowBackground` em `themes.xml` (antes `@color/veil_bg`) — a janela não fica mais em tela preta ao abrir.
- **"Onde assistir"**: crédito "Dados via JustWatch · TMDB" removido do cabeçalho do painel (ficava solto no meio da tela/colado nas pílulas); atribuição obrigatória + aviso TMDB agora só no rodapé full-width (fonte 9 sp, alpha 0.68, `padding(bottom = 12.dp)`); rail de pôsteres com `bottom = 28.dp` (antes 24 dp).
- **Menu veil**: textos visíveis traduzidos para pt-BR (jogadores, "Arte do que você está assistindo", "Mais N foto(s) sua(s)…", "N celular(es) pareado(s) · pareie outro ou esqueça", UpdateDialog/status via `updateStatusPt`, "Ativo", gráficos completo/leve); chips encurtados ("Nuvio"/"Stremio", "Visualizador" fixo + explicação curta abaixo, "Modo ambiente: fotos"/"continuar assistindo"); painel rolável (`verticalScroll`) com padding start/top/end 16 dp e bottom 30 dp para nada encostar na borda arredondada.

**Adendo do Inspetor Visual (build final `4880AAE3…0852`):**

- **Canais Amazon**: `data/WatchNow.kt` ganhou `channelParent(name)` (loja pai canônica de "… Amazon Channel", ex.: "HBO Max Amazon Channel" → Max 1899) e `organize` omite a oferta de canal quando a loja pai também está ofertada no mesmo título; quando o canal aparece sozinho, `displayName` mostra "[Loja] (canal Amazon)" e `providerPackage` nunca resolve canal Amazon para o pacote do Prime Video (canal não vira "Você tem" nem abre o app errado); "Amazon Video" (10) → alias 9 "Prime Video".
- **Título latino**: `preferLatinTitle(localized, original)` usa `original_title`/`original_name` quando o título pt-BR do TMDB não tem letras latinas e o original tem (ex.: "किंग" → "King"); aplicado em `titlesFrom` (catálogo) e `parseDetail` (detalhe).

**Testes JVM desta etapa:** `WatchNowDataTest` com 22 casos (helpers puros de `WatchNow`, incluindo `sameStorePlansCollapseIntoOneProvider`, `amazonChannelIsHiddenWhenParentStoreIsOfferedAndNeverLooksInstalled` e `nonLatinLocalizedTitleFallsBackToLatinOriginal`) + testes existentes; **complementares** — a validação oficial é a E2E na Mi Box S (seção 7.3).

### 4.6. Testes já feitos na TV (histórico — antes das correções da etapa 1)

- [x] **Veil fork abre**; tela de setup mostra "Esta TV", "Pular por enquanto" funciona.
- [x] **Home local vazia**: estado vazio local; na época, a antecessora "A Estante" ainda aparecia (hoje substituída por "Onde assistir").
- [x] **Drawer (All apps)** mostra "Continuar assistindo: Esta TV · Alterar".
- [x] **YouTube → Continue Watching funcionando de ponta a ponta** (com o build anterior):
  - BirdyTV tocou "Rick Astley - Cry for Help (Official Video) (4K Remaster)".
  - Log `VeilYT` mostrou `TITLE`, `ARTIST=Rick Astley`, `DURATION=291821`.
  - Itens salvos no `LocalStore`; ID resolvido (`<video-id>`).
  - Home mostrou hero "CONTINUE ON YOUTUBE · VÍDEO" (versão anterior à tradução), título, linha "YouTube · Rick Astley", progresso, thumb e backdrop.
  - Pill com miniatura + título + canal.
- [x] **Abrir o item do YouTube a partir do Veil**: deep link `vnd.youtube://watch?v=<video-id>` foi para o BirdyTV; como estava frio/no modo convidado, caiu no **seletor de perfil** ("Adicionar uma c…", "Convidado"). Com o app já aquecido, o deep link funciona direto (testado antes).
- [ ] **UniTV — validação E2E final na TV ainda não concluída**: o teste histórico tinha acabado de começar (UniTV em `WelcomeActivity`); a validação oficial é a E2E do build final na Mi Box S (seção 5.1).
- [ ] **Netflix via CSV** — implementado e coberto por teste JVM; **importação real na TV ainda não validada na E2E final**.

---

## 5. O que falta (pendências e próximos passos)

### 5.1. Curto prazo — validação E2E do build final na Mi Box S
O build final está pronto (`:app:assembleDebug` OK; APK debug com SHA-256 `4880AAE3…0852`, 24.455.147 bytes) e o Tester vai validar na TV. A **validação oficial é a E2E na Mi Box S**; os testes JVM são complementares. Checklist oficial do Inspetor Visual: **`PADRAO-VISUAL-VEIL.md`** (margens de 48 dp e 72 dp em Pareie/Configure, TopBar compacta × completa, tokens, tipografia, foco e §10 — BLOQUEANTE/FORA DO PADRÃO/COSMÉTICO/OK).

1. **Instalar o APK debug do build final** e refazer as permissões necessárias se for o caso.
2. **"Onde assistir" e Home**:
   - Conferir o card "Onde assistir" no fim do Continue Watching (só aparece com TMDB configurado e catálogo carregado), o backdrop no hero ao focar, OK abrindo a tela e Back voltando à Home.
   - Conferir catálogo (`trending/all/week`; fallback popular), pôsteres/backdrop/logo, painel 16 dp abaixo da TopBar, linha de metadados à esquerda agrupando ano + classificação etária BR→US em quadradinho + gêneros + anel % TMDB compacto (26 dp + "TMDB" 10 sp) inline, sinopse, rail de pôsteres e navegação Cima/Baixo.
   - Conferir títulos pt-BR sem letras latinas: quando o original é latino (ex.: "किंग" → "King"), o card e o painel mostram o título original.
   - Conferir provedores BR por título: instalados primeiro com **"Você tem"** e OK abrindo **só** o app daquela loja (ex.: Netflix não abre Disney+); **um único ícone/nome por loja** (ex.: só "Netflix", nunca "Netflix" + "Netflix Standard with Ads"); **canais "… Amazon Channel"** omitidos quando a loja pai está no mesmo título e, quando sozinhos, exibidos como "[Loja] (canal Amazon)" sem "Você tem" mesmo com o Prime Video instalado; "Amazon Video" exibido como "Prime Video"; não instalados como lista informativa agrupada; mensagens de sem instalados/sem provedores/erro + "Tentar de novo"; atribuição "Dados via JustWatch · TMDB" + aviso TMDB **somente no rodapé full-width** (não no cabeçalho do painel); rail de pôsteres 28 dp acima da borda; cache `watchnow.json` (6 h) e `watchnow_providers.json` (72 h); `onResume` e instalação/remoção de app atualizando "Você tem".
   - Conferir Home: hero 266 dp sem "Temp./Ep." no topo (cartões do CW mantêm), sinopse até 4 linhas, anel 26 dp + TMDB, classificação + gêneros; fileira de apps só streaming (máx. 4), "Ao vivo" (se UniTV instalado) e "Todos os apps" no fim.
3. **Menu veil e cold start**:
   - Abrir o app do zero (cold start) e conferir o splash de janela: fundo escuro (#0B0C0F) com o ícone do Veil centralizado, sem tela preta.
   - Abrir o menu veil e conferir os textos em pt-BR (jogadores, linha "Não instalado nesta TV: …" quando faltar player, "Visualizador" + explicação curta, "Modo ambiente: fotos"/"continuar assistindo", "Mais N foto(s) sua(s)…", "N celular(es) pareado(s) · pareie outro ou esqueça", diálogo de atualização e status via `updateStatusPt`, "Ativo", gráficos completo/leve), os chips encurtados ("Nuvio"/"Stremio") e a rolagem com padding sem encostar na borda arredondada (16 dp nas laterais/topo, 30 dp embaixo).
4. **Validar UniTV e "Ao vivo"**:
   - Abrir **Ao vivo** pela pill: atalhos Globo (foco inicial), SBT, Canais 24h e grade de 6 colunas; conferir o fallback `channels24` + dica antes da primeira varredura completa e a lista `liveChannels` depois.
   - Com a TV ociosa na Home, conferir a varredura `ALL_CHANNELS` (só salva com topo + fim confirmados; TTL 6 h; retry 30 min), o cancelamento por tecla e a volta ao Veil.
   - Abrir o UniTV, deixar um canal ao vivo tocando ≥ 15–30 s e conferir nos logs (`VeilUniTV`: `live channel +Xs`, `VeilLocal`); conferir que canais **não** aparecem no Continue Watching.
   - Sair do UniTV (Home) e deixar o Veil parado na Home por **≥ 40 s**; acompanhar a sync (`sync: opening UniTV`, `records button clicked`, `history tab clicked`, `finished` / `sync failed: …`) e conferir se o UniTV abriu, navegou até Meus Registros → Histórico, leu e voltou sozinho ao Veil.
   - Conferir na Home os itens do UniTV (Filme/Série/Anime), a regra do Continue Watching local (YouTube até 3; Netflix e UniTV último filme + última série, fallback 2 de um tipo), a ausência de atalhos de apps no fim e OK para abrir.
   - Testar a tecla do controle durante a sync (cancelar e voltar), a abertura de canais (Globo, SBT, Canais 24h, grade) e o `autoVisit` (visita automática não marca uso nem dispara sync).
   - Com o UniTV tocando um canal, **desligar a tela**: o poll para e o tempo do canal é commitado; ao religar com o UniTV em primeiro plano, o poll volta (sem contar o período desligado); se era visita automática, volta ao Veil sem marcar uso.
5. **Private DNS**: ligar o bloqueador no fork recém-instalado (Home mostra "Ad blocking off" após instalação limpa; `WRITE_SECURE_SETTINGS` já concedido) e confirmar que liga/desliga e pausa sem derrubar a rede.
6. **Botão Home**: reconferir se o `HomeButtonService` intercepta sempre, inclusive após reiniciar a TV.
7. **BirdyTV cold start**: testar o deep link com o BirdyTV frio; opções são fazer login com conta Google no BirdyTV (usuário) ou implementar fallback por gesto no seletor de perfil.
8. **Netflix na TV**: importar um CSV real pelo companion (**Mais → Histórico da Netflix**), conferir os títulos na Home (tipo filme/série preservado), a substituição em uma segunda importação e a abertura do cartão no app Netflix.

### 5.2. Netflix — decisão e pendências
- **Caminho principal e atual: importação do CSV oficial** (`NetflixHistory.kt` + rota `/api/netflix/history` + tela no companion). A decisão foi apoiada em pesquisa:
  - o app de TV do Netflix **não expõe texto à acessibilidade**;
  - a API interna de atividade de visualização está **removida/frágil e viola os ToS** do serviço;
  - o companion é bloqueado por **CORS** para acesso direto.
- O CSV fornece títulos, datas e o tipo filme/série; **não há posição exata nem ID do título**. `LocalTracker.enrichNetflix` preserva o tipo vindo do CSV (um match do TMDB do tipo oposto não reclassifica o item). Os cartões abrem o Netflix (tenta deep link de título quando o app trata o link; senão abre o app).
- Login WebView/API e leitura via acessibilidade **não estão no plano** como caminho principal.
- [ ] Melhorias de usabilidade no CSV são **opcionais** (não bloqueiam o projeto).

### 5.3. YouTube / BirdyTV
- [ ] **Auto-atualização do BirdyTV**: só existe o aviso de patch novo (`UpdateCheck.kt`/`VeilMenu.kt`); baixar/instalar exigiria um APK pré-compilado (o Birdy publica só `.mpp`) — não implementado.
- [ ] Verificar a resolução de ID com títulos que tenham emojis/variações e confirmar se `maxresdefault.jpg` existe para todos os vídeos (previsto fallback visual, mas validar na prática).
- [ ] Limpar apps de teste da TV: `com.myyt.tv` (ReVanced YT TV) e `app.ultimatiumtube.tv` (UltimatiumTube), com reativação via ADB se preciso; decidir sobre o YouTube TV oficial 5.30.340 (fallback do `openYouTube`).

### 5.4. Tradução pt-BR restante
A UI do app já está majoritariamente em pt-BR — o menu do Veil (`ui/VeilMenu.kt`) foi traduzido no build `4880AAE3…0852` (textos visíveis, status do updater via `updateStatusPt`, gráficos, jogadores, pareamento); restam apenas as chaves em inglês comparadas dentro de `updateStatusPt` (não visíveis). Ainda há textos em inglês (lista atual, conferir linhas após novas edições):

- `ui/StoreScreen.kt:317-343` — textos de status do app na Loja ("On this TV", "updated by Veil", "from …", build diferente, etc.).
- `ui/SetupScreen.kt:71-72` — instrução de escanear o QR code / mesma rede Wi-Fi.
- `ui/CodeDialog.kt:134,176,186` — notas sobre app também na Loja, permissão de instalação e app instalado.
- `ui/ConnectScreen.kt:269` — instrução do Client ID próprio do Trakt.
- `assets/setup/index.html` — página de setup no celular parcialmente traduzida (título "Set up Veil", "Interface sounds", mensagens finais em inglês etc.).
- Também há resíduos pontuais em outros arquivos (ex.: toasts em `LauncherState.kt`); revisar com busca antes de considerar a tradução concluída.

### 5.5. Acabamento e decisões
- [x] **Fileira "Ao vivo" recolhível**: descartada pelo usuário; manter a tela "Ao vivo" dedicada.
- [x] **"Onde assistir" no lugar de "A Estante"**: implementado (seção 4.5); a Estante e seus arquivos foram removidos do código.
- [ ] **Ideias visuais 1–10 e opções para a faixa inferior** de `IDEIAS!.txt`: não implementadas (ver seção 2.5).
- [ ] **Commit** das alterações no git do fork ou geração de patch — hoje tudo está no working tree. **Não commitar `source/keys.properties`** (já gitignored), nem `IDEIAS!.txt` como está (mojibake de encoding).
- [ ] **Build release** assinado com chave própria (hoje só debug; o release do Gradle usa a chave de debug se não houver `keys.properties`/keystore).
- [ ] Remover os apps de teste da TV (seção 5.3).

---

## 6. Alterações no repositório git (`D:\Projeto\veil`)

**Estado do branch**: `main` em `7ec055b` (tag `v3.4.1`), `origin = https://github.com/trbrnt/Veil.git`, **0 commits à frente / 0 atrás de `origin/main`**. Nada foi commitado.

**Resumo do `git status` atual** (`git -c safe.directory=D:/Projeto/veil -C D:/Projeto/veil status --short` — **67 entradas** no total):

- **41 arquivos modificados** (rastreados) — inclui `README.md`, código do app, recursos (agora também `res/values/themes.xml`) e os 4 arquivos do instalador;
- **3 arquivos deletados** (rastreados): `Shelf.kt`, `RackArt.kt` e `ShelfScreen.kt`;
- **23 arquivos não rastreados** (novos): os 16 do follow-up/testes + 5 da etapa "Onde assistir" (`WatchNow.kt`, `TitleBadges.kt`, `WatchNowArt.kt`, `WatchNowScreen.kt`, `WatchNowDataTest.kt`) + 1 do ajuste visual (`res/drawable/splash_window.xml`) + 1 do padrão visual (`PADRAO-VISUAL-VEIL.md`). **Tudo não commitado.**

### 6.1. Arquivos novos (não rastreados — 23)

Os 12 do fechamento da etapa 1:

```
?? IDEIAS!.txt
?? PROJETO-VEIL-MIBOX.md
?? source/app/src/main/java/dev/veil/launcher/UniTVSync.kt
?? source/app/src/main/java/dev/veil/launcher/data/LocalStore.kt
?? source/app/src/main/java/dev/veil/launcher/data/LocalTracker.kt
?? source/app/src/main/java/dev/veil/launcher/data/NetflixHistory.kt
?? source/app/src/main/java/dev/veil/launcher/data/YouTubeWatcher.kt
?? source/app/src/main/res/drawable-nodpi/channel_globo.webp
?? source/app/src/main/res/drawable-nodpi/channel_sbt.webp
?? source/app/src/main/res/drawable/logo_tv.xml
?? source/app/src/test/java/dev/veil/launcher/data/NetflixHistoryTest.kt
?? source/app/src/test/java/dev/veil/launcher/ui/CompactVideoTitleTest.kt
```

Adicionados depois do fechamento da etapa 1 (follow-up do Builder 3 + testes do Tester; também não rastreados):

```
?? source/app/src/main/java/dev/veil/launcher/UniTVChannelNames.kt
?? source/app/src/test/java/dev/veil/launcher/UniTVSyncTest.kt
?? source/app/src/test/java/dev/veil/launcher/data/LocalStoreMergeTest.kt
?? source/app/src/test/java/dev/veil/launcher/data/YouTubeWatcherMatchTest.kt
```

Da etapa "Onde assistir" (5):
```
?? source/app/src/main/java/dev/veil/launcher/data/WatchNow.kt
?? source/app/src/main/java/dev/veil/launcher/ui/TitleBadges.kt
?? source/app/src/main/java/dev/veil/launcher/ui/WatchNowArt.kt
?? source/app/src/main/java/dev/veil/launcher/ui/WatchNowScreen.kt
?? source/app/src/test/java/dev/veil/launcher/data/WatchNowDataTest.kt
```

Do ajuste visual pós-Inspetor Visual (1):
```
?? source/app/src/main/res/drawable/splash_window.xml
```

Do padrão visual oficial (1):
```
?? PADRAO-VISUAL-VEIL.md
```

(`WatchNowScreen.kt` já está entre os ?? acima; `VeilMenu.kt` e `res/values/themes.xml` estão entre os modificados em 6.2.)

### 6.2. Arquivos modificados (41)

```
 M README.md
 M source/app/src/main/AndroidManifest.xml
 M source/app/src/main/assets/companion/index.html
 M source/app/src/main/assets/setup/index.html
 M source/app/src/main/java/dev/veil/launcher/HomeButtonService.kt
 M source/app/src/main/java/dev/veil/launcher/LauncherState.kt
 M source/app/src/main/java/dev/veil/launcher/MainActivity.kt
 M source/app/src/main/java/dev/veil/launcher/VeilApplication.kt
 M source/app/src/main/java/dev/veil/launcher/VeilDream.kt
 M source/app/src/main/java/dev/veil/launcher/companion/CompanionServer.kt
 M source/app/src/main/java/dev/veil/launcher/companion/More.kt
 M source/app/src/main/java/dev/veil/launcher/companion/Watching.kt
 M source/app/src/main/java/dev/veil/launcher/data/Apps.kt
 M source/app/src/main/java/dev/veil/launcher/data/Config.kt
 M source/app/src/main/java/dev/veil/launcher/data/Tmdb.kt
 M source/app/src/main/java/dev/veil/launcher/data/Tracker.kt
 M source/app/src/main/java/dev/veil/launcher/data/UpdateCheck.kt
 M source/app/src/main/java/dev/veil/launcher/data/WatchItem.kt
 M source/app/src/main/java/dev/veil/launcher/ui/Ambient.kt
 M source/app/src/main/java/dev/veil/launcher/ui/ArtColor.kt
 M source/app/src/main/java/dev/veil/launcher/ui/CodeDialog.kt
 M source/app/src/main/java/dev/veil/launcher/ui/CompanionScreen.kt
 M source/app/src/main/java/dev/veil/launcher/ui/Components.kt
 M source/app/src/main/java/dev/veil/launcher/ui/ConnectScreen.kt
 M source/app/src/main/java/dev/veil/launcher/ui/DrawerScreen.kt
 M source/app/src/main/java/dev/veil/launcher/ui/GlassMotion.kt
 M source/app/src/main/java/dev/veil/launcher/ui/HomeScreen.kt
 M source/app/src/main/java/dev/veil/launcher/ui/SetupScreen.kt
 M source/app/src/main/java/dev/veil/launcher/ui/Sfx.kt
 M source/app/src/main/java/dev/veil/launcher/ui/StoreScreen.kt
 M source/app/src/main/java/dev/veil/launcher/ui/VeilApp.kt
 M source/app/src/main/java/dev/veil/launcher/ui/VeilMenu.kt
 M source/app/src/main/java/dev/veil/launcher/ui/VizSettingsDialog.kt
 M source/app/src/main/res/values/strings.xml
 M source/app/src/main/res/values/themes.xml
 M source/app/src/main/res/xml/home_button_service.xml
 M source/app/src/test/java/dev/veil/launcher/data/UpdateNotesTest.kt
 M source/installer/src/main/java/dev/veil/installer/EndScreens.kt
 M source/installer/src/main/java/dev/veil/installer/Installer.kt
 M source/installer/src/main/java/dev/veil/installer/MainActivity.kt
 M source/installer/src/main/java/dev/veil/installer/Net.kt
```

### 6.3. Arquivos deletados (3)

```
 D source/app/src/main/java/dev/veil/launcher/data/Shelf.kt
 D source/app/src/main/java/dev/veil/launcher/ui/RackArt.kt
 D source/app/src/main/java/dev/veil/launcher/ui/ShelfScreen.kt
```

**Fora do git**: `source/keys.properties` existe, está no `.gitignore` de `source/` e contém `WEATHER_CITY=Parnamirim`; não aparece no `git status`.

---

## 7. Referências e evidências

### 7.1. Evidências do UniTV (coletadas antes de desinstalar/limpar nada)
Em `%USERPROFILE%\AppData\Local\Temp\opencode\`:
- `unitv_ui7.xml` — layout da **TV ao vivo**: `mLvChannelList` (canais), `mTvChannel` (canal tocando, ex.: "UFC Fight Pass"), `mIvPlay`, `mTvChannelName`, `mTotalText` etc.
- `unitv_ui8.xml` — layout do **Histórico**: `mRbHistory` ("Histórico"), `mRbFavorite`, `mRbSubscribe`, `mTitleText`, `mTotalText` ("64"), `mGridView` (RecyclerView `[361,188][1920,1080]`, 10 células visíveis: 5 col × 2 linhas); cada célula é um `RelativeLayout` com `broader` (`ivProPoster`, `tvUpdateNum`) + `tvVideoName`.
  - Exemplos: `Dragon Ball Super: Beerus Temp.1` / `Assistiu até o episódio 11`; `Futurama Temp.14` / `Assistiu até o episódio 8`; `Harry Potter e o Cálice de Fogo` / `Assistiu até o 02:20:19`; `Solo Leveling Temp.2` / `Assistiu até o episódio 12`; `Percy Jackson e os Olimpianos Temp.3`; `VisionQuest Temp.1`; `Bleach: Thousand-Year Blood War Temp.4`.
- `unitv_manifest.txt` — manifesto do UniTV 4.22.0 (`com.global.unitviptv`): activity exportada de entrada `com.interactive.brasiliptv.ui.activity.WelcomeActivity` (MAIN/LAUNCHER/LEANBACK_LAUNCHER, `launchMode=singleTask`); `com.main.ui.activity.HomeActivity` não exportada; app protegido (SecNeo), dados privados inacessíveis via adb, por isso a leitura é pela árvore de acessibilidade.

### 7.2. Evidências do YouTube/BirdyTV
- `%USERPROFILE%\AppData\Local\Temp\opencode\ytmods\`: `birdy_analysis.md`, `birdy_readme.md`, `readme.md`, `apps.md`, `birdy-patches-2.10.0.mpp`, `morphe-desktop-2.9.0-all.jar`, `BirdyTV-7.32.300.apk`, `youtube-tv-7.32.300.xapk`, `UltimatiumTube.apk`, `ReVanced-YT-TV.apk`, além de capturas (`birdy1..9.png`, `skv1..9.png`, `ult1..8.png`) e XMLs (`birdy*_ui.xml`, `skv*_ui.xml`).
- Comandos úteis de depuração:
```powershell
adb -s 192.0.2.10:5555 shell "dumpsys media_session | sed -n '/app.birdytv/,/^$/p'"
adb -s 192.0.2.10:5555 logcat -d -s VeilYT VeilLocal VeilUniTV | tail -30
```
- Capturas da sessão anterior (em `%USERPROFILE%\AppData\Local\Temp\opencode\`): `tv1.png` (Google TV launcher), `tv2.png` (setup do Veil), `tv3.png` (foco em "Skip for now"), `tv5.png` (Home vazia do fork), `yt1.png` (BirdyTV), `yt2.png` (Continue Watching com o vídeo do YouTube), `yt3.png` (All apps), `yt6.png` (seletor de perfil do BirdyTV após deep link frio), `u1.png` (UniTV, teste em andamento).

### 7.3. Build e testes (unidade)
- **Build final**: `:app:assembleDebug` OK (EXIT=0, 06:12:14); APK debug universal em `source/app/build/outputs/apk/debug/app-debug.apk` — 24.455.147 bytes, SHA-256 `4880AAE3FFA1B9902FFE98AA612F7BCD12DD65ED402EFCF2F3F3A47CB7590852` (`4880AAE3…0852`); cópia idêntica em `%USERPROFILE%\AppData\Local\Temp\opencode\veil-final\app-debug.apk` (mesmo SHA-256). Substitui o build intermediário `DD589ADE…8FAA` (06:08:56, splash com selo oval) e o `0795BEFD…3E00` (fix de loja canônica); inclui as correções pós-Inspetor Visual (splash de janela simples, crédito só no rodapé, menu veil pt-BR) e o adendo (canais Amazon, título latino).
- **Suíte JVM em `source/app/src/test`** (8 arquivos, **77 casos `@Test`** — contagem estática): `WatchNowDataTest` **22** (helpers puros de "Onde assistir", incluindo `sameStorePlansCollapseIntoOneProvider`, `amazonChannelIsHiddenWhenParentStoreIsOfferedAndNeverLooksInstalled` e `nonLatinLocalizedTitleFallsBackToLatinOriginal`), `YouTubeWatcherMatchTest` 11, `LocalStoreMergeTest` 13, `UniTVSyncTest` 10, `LyricsParseTest`/`LyricsCacheTest`/`LyricsMatchTest` 12 (5+2+5 no mesmo arquivo), `UpdateNotesTest` 4, `NetflixHistoryTest` 3, `CompactVideoTitleTest` 2. O arquivo `source/app/build/test-results/testDebugUnitTest/TEST-dev.veil.launcher.data.WatchNowDataTest.xml` registra **22/22, 0 falhas** para `WatchNowDataTest` (timestamp 2026-12-28T09:12:14).
- **Snapshots anteriores**: após o follow-up do Builder 3 e os testes do Tester, `:app:testDebugUnitTest` tinha **55/55** (21 existentes + 34 novos) e o installer **5/5** (`TraceTest` 3 + `NamesTest` 2). Hoje `source/installer/src/test` tem 3 arquivos e **13 casos `@Test`** (AdbTvTest 8, NamesTest 2, TraceTest 3 — contagem estática). O resultado consolidado da suíte completa de 77 casos + installer deve ser conferido no build; nesta etapa de documentação não foram rodados builds/testes.
- **Os testes JVM são complementares**: a validação oficial é a **E2E na Mi Box S** (Tester), com o build final. Os arquivos de teste novos seguem não rastreados (seção 6.1).
- **Checklist visual da E2E**: `D:\Projeto\veil\PADRAO-VISUAL-VEIL.md` — padrão visual oficial do fork, usado pelo Inspetor Visual (margens de 48 dp e 72 dp em Pareie/Configure, TopBar compacta × completa, tokens, tipografia, foco, §10 BLOQUEANTE/FORA DO PADRÃO/COSMÉTICO/OK).

---

## 8. Decisões técnicas (e o porquê)

1. **Local em vez de tracker**: o usuário quer ver o que assiste na TV, sem depender de Trakt/Simkl; por isso `Service.LOCAL` ("Esta TV") é o padrão, mantendo os trackers existentes como opção na tela de conexão.
2. **Um armazenamento só (`LocalStore`)**: simples, em SharedPreferences JSON, com merge que preserva arte/IDs já enriquecidos e listeners que disparam refresh automático no Veil. No histórico do UniTV, a mesclagem mantém `sortTime`/`updatedAt` de itens inalterados, dá `sortTime = now - index`/`updatedAt = now` a itens novos ou alterados (para subirem no Continue Watching), exclui canais e outras fontes, limita apenas o histórico (90) e **nunca descarta canais ao vivo**.
3. **YouTube via MediaSession**: é a fonte mais confiável e leve (o serviço de acessibilidade não tem árvore no BirdyTV); título/canal/duração/posição vêm prontos. O ID do vídeo é resolvido depois por busca do **título apenas** no YouTube, com pontuação mínima de confiança e sem escolha aleatória; se não houver match confiável, o item continua abrindo o app.
4. **UniTV via acessibilidade**: o histórico e os canais só existem dentro do app (sem API e sem dados acessíveis). O poll passivo roda a cada 1,5 s **somente com o UniTV em primeiro plano**, para no screen-off (mantendo o commit do tempo assistido) e religa no `ACTION_SCREEN_ON` se o UniTV estiver na frente; a sync do histórico só roda quando o Veil está ocioso na Home por **40 s** (`HOME_QUIET_MS = 40_000L`) após uso do UniTV, é cancelável por qualquer tecla e volta ao Veil (`goHome()`) também em falha. Canais são localizados por nome normalizado em `UniTVChannelNames.kt` (`matchChannelName`/`channelNameMatches`, sem hardcode; ranking exato → frase contígua → menos extras → sem palavra de notícia → menor chave → ordem da lista) e a verificação compara com o melhor candidato (`channelPicked`).
5. **TMDB em pt-BR para arte/categoria**: os títulos do UniTV e do CSV da Netflix são casados com o TMDB em português; a classificação de Anime usa gênero + idioma/país de origem. Enriquecimento limitado (4 por vez, a cada 15 s) para não pesar na Mi Box.
6. **DNS não bloqueia YouTube**: mantido o Private DNS do Veil (AdGuard por padrão, NextDNS opcional) para o resto; o YouTube sem anúncios é responsabilidade do BirdyTV. O BirdyTV é o único cliente modificado e aparece no Veil como "YouTube" do sistema.
7. **Netflix via CSV oficial**: decisão apoiada em pesquisa — o app de TV do Netflix não expõe texto à acessibilidade, a API interna de atividade foi removida/é frágil e viola os ToS, e o companion é bloqueado por CORS. O CSV dá títulos e datas (sem posição exata/ID) e o cartão abre o Netflix.
8. **Fileira de apps: no máximo 4 apps de streaming**: `LauncherState.homeApps` usa somente `AppCategory.STREAMING` e ordena por mais usados nos últimos 7 dias (`UsageStatsManager`; BirdyTV e YouTube oficial somados), depois fixados, depois os demais de streaming; sem permissão de uso, cai para fixados; o modo fixados pode ser alternado no menu do Veil. **Ao vivo** (só com UniTV instalado) e **Todos os apps** ficam no fim; Launcher Manager, utilitários e outros ficam fora da fileira (continuam na gaveta).
9. **"Onde assistir" no lugar de "A Estante"**: modelo do Google TV com **TMDB Watch Providers** (dados do JustWatch) na região **BR**, sem dependências externas e sem deep link por título — o OK em provedor instalado abre **somente o app daquela loja** (leanback/launch intent; YouTube prefere BirdyTV, senão YouTube TV oficial) e, se não abrir, mostra um toast; provedores não instalados são uma **lista informativa** agrupada (ASSINATURA/GRÁTIS/COM ANÚNCIOS/ALUGAR/COMPRAR), não focável (não abre Play Store). O modelo prevê `ProviderAction.OpenStore`, mas a UI atual não o aciona. Atribuição obrigatória **"Dados via JustWatch · TMDB"** e aviso do TMDB, somente no rodapé full-width (fora do cabeçalho do painel). Cache em disco: catálogo `watchnow.json` (6 h; 10 min em falha parcial) e provedores `watchnow_providers.json` (72 h; expira em 7 dias, até 400 títulos; guarda só dados do TMDB, nunca `installed`); detalhes 24 h; throttle de 300 ms e pausa de 10 min em HTTP 429. Instalados relidos via `PackageManager` no `onResume`, no `BroadcastReceiver` de pacotes e no `refreshApps`; o `Shelf`/`ShelfScreen`/`RackArt`, `Screen.SHELF` e os recursos de gêneros/“mantidos”/**Seen it** foram removidos. Provedores que são a mesma loja em planos/variantes diferentes colapsam num id canônico (`canonicalStore`/`STORE_ALIASES`; fallback por nome normalizado; "Amazon Video" 10 → 9 "Prime Video"), e `displayName`, `packagesFor` e `organize` usam o id canônico — a tela mostra **um único ícone/nome por loja** (ex.: só "Netflix"). Ofertas "… Amazon Channel" são canais revendidos: `channelParent(name)` acha a loja pai canônica e `organize` omite o canal quando a loja pai também está ofertada no mesmo título; sozinho, o canal aparece como "[Loja] (canal Amazon)" e `providerPackage` nunca o resolve para o pacote do Prime Video (nunca vira "Você tem" nem abre o app errado). Títulos: `preferLatinTitle(localized, original)` usa `original_title`/`original_name` quando o pt-BR do TMDB não tem letras latinas e o original tem (ex.: "किंग" → "King"), em `titlesFrom` e `parseDetail`.
10. **"Ao vivo" dedicada**: canais ao vivo saíram do Continue Watching e viraram a tela `Screen.LIVE` (grade rolável de 6 colunas + atalhos fixos Globo, SBT e Canais 24h) — a fileira recolhível foi descartada pelo usuário. A lista completa vem do `UniTVSync` (`ScanMode.ALL_CHANNELS`), só é salva com **topo e fim natural confirmados**, tem TTL de 6 h, retry mínimo de 30 min e backoff em falha; enquanto não há lista, a grade usa `channels24` com dica. `autoVisit` impede que visitas automáticas contem como uso ou disparem sync.
11. **Continue Watching local**: `pickContinueWatching` (pura) — YouTube até **3 vídeos**; Netflix e UniTV (nunca `category == "Canal"`) **último filme + última série**, ou os 2 mais novos de um só tipo; ordenação por `sortTime` desc; sem atalhos de apps no fim da fileira. `enrichNetflix` tenta o tipo vindo do CSV primeiro e preserva o tipo do CSV (match do TMDB do tipo oposto só fornece arte/ids).
12. **Home e "Onde assistir"**: na Home, hero com bloco de arte mais alto (`HERO_HEIGHT = 266.dp`), sem "Temp./Ep." na linha do topo (os cartões do Continue Watching mantêm via `uniTvHeroLine`), sinopse até 4 linhas, anel verde % do TMDB compacto (26 dp + crédito TMDB) e linha de classificação etária + gêneros. Na tela "Onde assistir", o mesmo anel compacto (**26 dp** + "TMDB" 10 sp) fica inline e alinhado à esquerda na linha de metadados do detalhe, que agrupa ano, classificação, gêneros e anel (`ano · [classificação] gêneros  (74%) TMDB`), e o painel começa **16 dp abaixo da TopBar** (`top = 16.dp`), sem colar no wordmark "veil".
13. **Nada de root**; permissões concedidas via ADB (Private DNS, listener de notificação, acessibilidade; `PACKAGE_USAGE_STATS` para o ranking de apps).
14. **pt-BR**: textos locais em português e tradução da UI do Veil em andamento (decisão mais recente); o que ainda está em inglês está listado na seção 5.4.
15. **Instalador local sem relatório anônimo**: removido o envio de relatórios de instalação do instalador do fork, mantendo as chamadas necessárias a clima, imagens, histórico, serviços escolhidos e verificações de versão.
16. **Acabamento visual pós-Inspetor Visual**: `res/drawable/splash_window.xml` como `android:windowBackground` em `themes.xml` (`layer-list` simples, sem selo oval: fundo #0B0C0F + `ic_launcher` centralizado 144 dp) para o cold start não ficar em tela preta; menu do Veil 100% pt-BR nos textos visíveis, com chips encurtados ("Nuvio"/"Stremio", "Visualizador" fixo + explicação curta) e painel rolável com padding 16 dp (start/top/end) e 30 dp embaixo; em "Onde assistir", atribuição "Dados via JustWatch · TMDB" + aviso TMDB só no rodapé full-width (9 sp, alpha 0.68, `padding(bottom = 12.dp)`), sem crédito solto no cabeçalho do painel, e rail de pôsteres com `bottom = 28.dp`.

---

## 9. Limitações e riscos conhecidos

- **BirdyTV cold start** cai no seletor de perfil quando não está aquecido; com convidado é preciso escolher "Convidado" e depois "Assistir como visitante". Depende de login/teste.
- **BirdyTV sem atualização automática**: o Veil só avisa quando há patch estável mais novo; aplicar exige gerar e assinar um APK novo (o repo publica só `.mpp`).
- **UniTV sync** é frágil por natureza (depende da árvore de acessibilidade e do layout do app; se o UniTV mudar ids/layout, precisa ajustar seletores). A sincronização abre o UniTV sozinha após 40 s de ociosidade na Home — qualquer tecla cancela e volta ao Veil.
- **Canais ao vivo**: só contam trechos ≥ 15 s; durante a troca rápida de canais nada é somado. O poll não roda com o UniTV em segundo plano nem com a tela desligada (religa no `ACTION_SCREEN_ON` se o UniTV estiver em primeiro plano). A escolha do canal usa heurística de nome (`matchChannelName`); homônimos/variações regionais podem exigir ajuste fino do ranking.
- **LocalStore merge**: preserva progresso antigo quando o novo vem 0 (para o histórico do UniTV) e usa `max(sortTime)`; canais nunca são descartados pelo trim.
- **Netflix**: CSV oficial não traz posição exata nem ID do título; abertura do título depende do Netflix tratar o deep link (senão abre o app).
- **"Onde assistir" sem deep link por título**: o OK em provedor instalado abre só o app daquela loja (na tela inicial do app, não no título); provedores não instalados são apenas informativos (não abrem Play Store nem loja; `ProviderAction.OpenStore` existe no modelo mas não é acionado pela UI); se o app não abrir, toast "Não foi possível abrir {nome}". O mapa estático `PROVIDER_PACKAGES` cobre 9 provedores BR em 13 IDs TMDB (Netflix 8; Prime Video 9/119; Disney+ 337; Max 384/1899; Globoplay 307; Apple TV 2/350; Paramount+ 531; Crunchyroll 283; YouTube 192/235); provedores fora do mapa nunca contam como instalados.
- **Lojas canônicas e canais Amazon**: o colapso de planos/variantes da mesma loja depende de `STORE_ALIASES` + fallback por nome normalizado; ofertas "… Amazon Channel" só são omitidas quando `channelParent(name)` reconhece a loja pai e ela também está ofertada no mesmo título — sozinhas, aparecem como "[Loja] (canal Amazon)" na lista informativa (nunca "Você tem", nunca abrem o Prime Video); uma variante nova do TMDB com nome fora dos padrões pode aparecer como loja separada até ajustar a tabela. Títulos sem letras latinas no pt-BR e no original permanecem como o TMDB retorna.
- **Dependência de TMDB/JustWatch**: disponibilidade e agrupamento (assinatura/grátis/com anúncios/alugar/comprar) vêm do TMDB Watch Providers e podem mudar sem aviso; throttle de 300 ms entre chamadas e pausa de 10 min em HTTP 429; catálogo limitado a até 20 títulos (`trending/all/week`, fallback populares BR). Cache em disco `watchnow.json` (6 h) e `watchnow_providers.json` (72 h; 7 dias no máximo), só com dados do TMDB (nunca `installed`).
- **"Ao vivo" e a varredura de canais**: a lista completa depende da árvore de acessibilidade do UniTV; até a primeira varredura `ALL_CHANNELS` salva com topo + fim confirmados, a grade mostra só `channels24` + dica; a lista pode ficar até 6 h desatualizada; falha/cancelamento mantém a lista anterior e espera ≥ 30 min para tentar de novo; atalhos fixos Globo/SBT/Canais 24h não se repetem na grade.
- **Fileira de apps**: o ranking por uso depende de `PACKAGE_USAGE_STATS`; sem essa permissão, a Home cai para o modo de apps fixados e a ordem dos 4 streaming pode variar.
- **Acessibilidade**: o `a11y_desc` foi atualizado para refletir a leitura do canal ao vivo e do histórico do UniTV (transparência).
- **APK universal**: sem `abiFilters`; a Mi Box S (32 bits) roda a build atual, mas o APK não é filtrado por ABI.
- **Tradução pt-BR incompleta**: restam textos em inglês listados na seção 5.4.
- **Encoding de `IDEIAS!.txt`**: mojibake; não commitar como está.
- **Veil oficial foi desinstalado** (dados dele foram perdidos; o APK 3.4.1 está salvo em backup no temp).
- **adbd**: o servidor adb caiu uma vez durante o trabalho; se a TV sumir, rodar `adb connect 192.0.2.10:5555`.

---

## 10. Histórico resumido (linha do tempo)

1. Fork do Veil (v3.4.1, GPL-3.0) baixado em `D:\Projeto\veil`; build debug validado.
2. Pesquisa e testes de YouTube sem anúncios: ReVanced YT TV (`com.myyt.tv`), UltimatiumTube (`app.ultimatiumtube.tv`), BirdyTV. Escolha: **Birdy Patches 2.10.0 + Morphe 2.9.0 + YouTube TV 7.32.300**.
3. BirdyTV instalado e testado (modo convidado, deep link aquecido, MediaSession, seletor de perfil no cold start).
4. Análise da UI do UniTV (layouts de TV ao vivo e Histórico, manifesto).
5. Implementação do Continue Watching local: `LocalStore`, `LocalTracker`/`LocalWatch`, `Tmdb.lookup`, `WatchItem`, `Service.LOCAL`, `LauncherState`, telas (Connect/Home/Drawer/VeilApp).
6. Implementação do `YouTubeWatcher` + init no `VeilApplication`/`MainActivity`.
7. Implementação do `UniTVSync` + integração no `HomeButtonService` (flags de acessibilidade, gestos, manifest queries, string de descrição).
8. Build debug OK; instalação do fork na TV (backup do oficial, desinstalação, instalação, permissões, acessibilidade); Skip no setup.
9. Teste do YouTube: gravação, resolução de ID (`<video-id>`), hero e pill na Home, abertura via deep link (caiu no seletor de perfil por estar frio/convidado); início do teste do UniTV (interrompido).
10. Evolução da UI e recursos: UI em pt-BR (em andamento), apps por uso (na época 5 apps/7 dias, fallback fixados — depois limitado a 4 apps de streaming; ver item 17), tela "Ao vivo" dedicada (Globo/SBT/Canais 24h), gaveta com categorias, Loja como pill, BirdyTV exibido como "YouTube", sons desligados por padrão, importação do CSV da Netflix no companion, aviso de patch do BirdyTV, instalador sem relatório anônimo, `keys.properties` com `WEATHER_CITY=Parnamirim` (gitignored).
11. **Etapa 1 — correções aplicadas no código**: `YouTubeWatcher` (unregisterCallback correto, `pickVideoId`/`titleScore` sem fallback aleatório, busca só do título), `LocalStore.saveUniTvHistory` (preserva `sortTime`/`updatedAt`, ordem estável, trim só do histórico, canais nunca descartados), `UniTVSync` (poll só com UniTV em primeiro plano via `onWindowChanged`, `matchChannelName` sem hardcode, `fail()` → `goHome()`, `HOME_QUIET_MS = 40_000L`), remoção de código morto (`LocalStore.remove`/`findByKey`, `LocalWatch.youtubeLine`).
12. **Build/testes após a etapa 1**: `:app:assembleDebug` OK; `:app:testDebugUnitTest` 21/21 e installer 5/5 no snapshot da etapa 1.
13. **Follow-up do Builder 3 + testes do Tester**: `UniTVChannelNames.kt` extraído (funções puras `internal`: `ascii`, `keyOf`, `matchChannelName`, `channelNameMatches`); `UniTVSync` para o poll no screen-off (com commit do canal) e religa via `onScreenOn()` no `ACTION_SCREEN_ON`, verifica o canal contra o melhor candidato (`channelPicked`) e ordena candidatos por exato → frase contígua → menos extras → sem palavra de notícia → menor `keyOf` → ordem; `LocalStore.mergeUniTvHistory` mantém `sortTime`/`updatedAt` de itens inalterados e dá `now - index`/`now` a itens alterados/novos; `HomeButtonService` registra o receiver de tela. Testes: **55/55** (`YouTubeWatcherMatchTest` 11, `LocalStoreMergeTest` 13, `UniTVSyncTest` 10 + 21 existentes), installer 5/5, `:app:assembleDebug` OK.
14. **Etapa 3 — documentação (snapshot)**: este arquivo foi atualizado em `D:\Projeto\veil\PROJETO-VEIL-MIBOX.md` (e retocado após o follow-up/testes) para refletir o estado real do código, do git (naquele momento 42 modificados + 16 não rastreados), as decisões atuais e as pendências (validação na TV ainda não realizada após as correções).
15. **Design de "Onde assistir"** (Architect, somente leitura/planejamento): pesquisa do modelo Google TV (Researcher) e plano de implementação com as diretrizes do usuário — TMDB Watch Providers BR sem dependências externas, atribuição obrigatória "Dados via JustWatch" + crédito TMDB, cache local (24 h–7 dias), fallback sem deep link (abrir o app), dicionário estático `provider_id` TMDB → pacote Android TV BR e checagem de instalados na inicialização e no `onResume`.
16. **Implementação de "Onde assistir"** (Design Estante + Dev Estante): novos `WatchNow.kt`, `WatchNowScreen.kt`, `TitleBadges.kt`, `WatchNowArt.kt` e `WatchNowDataTest.kt`; removidos `Shelf.kt`, `ShelfScreen.kt` e `RackArt.kt`; `Tmdb.kt` ganhou `certification`, `genres` e `percent`; `LauncherState` (`Screen.WATCH_NOW`, `openWatchNow`, `openOnStore`, `refreshWatchNowInstalled`), `MainActivity`, `VeilApplication` (`WatchNow.init`) e `VeilApp` atualizados.
17. **Ajustes de Home, CW local, fileira de apps e "Ao vivo"**: hero 266 dp sem "Temp./Ep." no topo (cartões do CW mantêm), sinopse até 4 linhas, anel TMDB 26 dp + crédito e linha classificação + gêneros; card "Onde assistir" no fim do Continue Watching; fileira só com `STREAMING` (máx. 4: mais usados > fixados > restantes) + "Ao vivo" + "Todos os apps"; `LocalTracker.pickContinueWatching`/`isSeriesItem` (YouTube até 3; Netflix e UniTV último filme + última série; canais fora; sem atalhos) e `enrichNetflix` preservando o tipo do CSV; `UniTVSync` com `live_channels` (scan `ALL_CHANNELS` só com topo + fim confirmados, TTL 6 h, retry 30 min, backoff, `autoVisit`), `LiveScreen` com grade de 6 colunas + atalhos Globo/SBT/Canais 24h e fallback `channels24` + dica.
18. **Build final e testes**: `:app:assembleDebug` OK (APK debug universal, 24.455.147 bytes, SHA-256 `4880AAE3…0852`, substituindo o build intermediário `DD589ADE…8FAA` e o `0795BEFD…3E00`); suíte JVM em `source/app/src/test` com **77 casos `@Test`** (contagem estática; `WatchNowDataTest` 22/22 no único XML presente); a **validação oficial é a E2E na Mi Box S** (Tester), ainda não concluída.
19. **Documentação final (snapshot)**: `README.md` (inglês, seção "Where to watch"/"This TV (local build)") e este `PROJETO-VEIL-MIBOX.md` atualizados para o estado pós-"Onde assistir" (naquele momento: 40 modificados + 3 deletados + 21 não rastreados = 64 entradas, nada commitado; estado atual no item 23 e na seção 6).
20. **Ajuste pós-feedback da TV — lojas canônicas em "Onde assistir"** (usuário viu dois ícones de Netflix no mesmo filme): em `data/WatchNow.kt`, provedores TMDB que são a mesma loja em planos/variantes diferentes passaram a colapsar num único provedor canônico via `canonicalStore(id, name)` (`STORE_ALIASES`: 1796 → 8; 119/2100/10 → 9; 384 → 1899; 350 → 2; 235 → 192; 2303 → 531; ids desconhecidos por nome normalizado; "… Amazon Channel" não entram nos aliases); `displayName`, `packagesFor` e `organize` usam o id canônico. Teste JVM `sameStorePlansCollapseIntoOneProvider` adicionado em `WatchNowDataTest` (**20/20 OK**). Build desta etapa: `:app:assembleDebug` OK — SHA-256 `0795BEFD…3E00` (sem commit; depois substituído pelos builds `DD589ADE…8FAA`, item 21, e `4880AAE3…0852`, item 22).
21. **Build intermediário `DD589ADE…8FAA` — correções visuais pós-relatório do Inspetor Visual** (`:app:assembleDebug` OK, EXIT=0, 06:08:56, 24.455.147 bytes; cópia em `%USERPROFILE%\AppData\Local\Temp\opencode\veil-final\app-debug.apk`; substituído 3 min depois pelo `4880AAE3…0852`, item 22): primeiro corte das correções visuais — `res/drawable/splash_window.xml` (nesta versão ainda com selo oval) como `android:windowBackground` em `res/values/themes.xml`; `ui/WatchNowScreen.kt` com crédito "Dados via JustWatch · TMDB" removido do cabeçalho do painel, atribuição + aviso TMDB só no rodapé full-width (9 sp, alpha 0.68, `padding(bottom = 12.dp)`), rail de pôsteres com `bottom = 28.dp`; `ui/VeilMenu.kt` com textos visíveis em pt-BR, chips encurtados e painel rolável. Git já com **41 modificados + 3 deletados + 22 não rastreados = 66 entradas**; sem commit.
22. **Build final `4880AAE3…0852` — Inspetor Visual + adendo** (`:app:assembleDebug` OK, EXIT=0, 06:12:14, 24.455.147 bytes; cópia idêntica em `%USERPROFILE%\AppData\Local\Temp\opencode\veil-final\app-debug.apk`, SHA-256 `4880AAE3FFA1B9902FFE98AA612F7BCD12DD65ED402EFCF2F3F3A47CB7590852`; substitui o `DD589ADE…8FAA` e mantém o fix de loja canônica): `res/drawable/splash_window.xml` final é `layer-list` simples (fundo `@color/veil_bg` #0B0C0F + `ic_launcher` centralizado 144 dp, sem selo oval); "Onde assistir" com crédito "Dados via JustWatch · TMDB" + aviso TMDB só no rodapé full-width (9 sp, alpha 0.68, `padding(bottom = 12.dp)`) e rail de pôsteres `bottom = 28.dp`; menu veil em pt-BR (chips encurtados, painel rolável com padding start/top/end 16 dp e bottom 30 dp). Adendo do Inspetor Visual em `data/WatchNow.kt`: `channelParent(name)` + `organize` omite "… Amazon Channel" quando a loja pai canônica (ex.: Max 1899) também está ofertada; canal sozinho mostra "[Loja] (canal Amazon)" e `providerPackage` nunca resolve canal Amazon para o pacote do Prime Video (não vira "Você tem" nem abre o app errado); "Amazon Video" (10) → alias 9 "Prime Video"; `preferLatinTitle(localized, original)` usa `original_title`/`original_name` quando o pt-BR não tem letras latinas e o original tem (ex.: "किंग" → "King"), em `titlesFrom`/`parseDetail`. `WatchNowDataTest`: novos `amazonChannelIsHiddenWhenParentStoreIsOfferedAndNeverLooksInstalled` e `nonLatinLocalizedTitleFallsBackToLatinOriginal` → **22/22**; suíte JVM **77 `@Test`** em 8 arquivos (contagem estática; XML `TEST-dev.veil.launcher.data.WatchNowDataTest.xml` com timestamp 2026-12-28T09:12:14). Git: **41 M + 3 D + 22 ?? = 66 entradas** (depois + `PADRAO-VISUAL-VEIL.md` = 67, item 23); sem commit. Documentação atualizada em seguida.
23. **Padrão visual oficial (`PADRAO-VISUAL-VEIL.md`)**: novo documento não rastreado na raiz de `D:\Projeto\veil` (conteúdo não alterado por este trabalho de docs; git atual: **41 M + 3 D + 23 ?? = 67 entradas**; sem commit). É o checklist de referência do Inspetor Visual: margens laterais de 48 dp nas telas de conteúdo e 72 dp (com 48 dp topo/base) em **Pareie seu celular** e **Configure o Veil pelo celular**, TopBar **compacta × completa**, tokens de cor/alpha, tipografia Manrope, foco/seleção, anatomia por tela, cold start/splash e **§10** com classificação **BLOQUEANTE / FORA DO PADRÃO / COSMÉTICO / OK**. Citado no `README.md` (seção "Visual standard") e nas seções 1, 4.3, 4.5, 5.1, 6, 7.3 e 10 deste documento.
