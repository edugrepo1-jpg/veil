# Veil — app do celular (`:installer`)

App Android (Kotlin + Jetpack Compose) que:

- **instala o Veil na TV** por Wi‑Fi (pareamento de depuração sem fio, sem computador);
- funciona como **Phone companion** quando o Veil já está na TV;
- desde a **1.2.0-remote** é também um **controle remoto completo** para Android TV / Google TV / Mi Box, com teclado e **voz**.

O fluxo instalador e o Phone companion continuam iguais.

---

## Versão e build

- **1.2.0-remote** (`versionCode 10103`) — instala por cima do 1.1.2 (`10102`) já publicado, desde que assinado com a mesma chave.
- Build local: `./gradlew :installer:assembleDebug` a partir de `D:\Projeto\veil\source` → APK em `source\installer\build\outputs\apk\debug\`.
- Se o Android recusar o APK com "app não instalado" (chave de assinatura diferente da versão que está no celular), desinstale o Veil antigo antes — isso apaga o pareamento do controle, então será preciso parear de novo.

## Instalar no celular (manual)

1. Copie o APK para o celular (cabo USB, Drive, chat…) e abra.
2. Se pedido, permita "instalar apps desconhecidos" para o app de onde você abriu o arquivo.
3. Abra o Veil. A tela inicial agora tem a seção **Use this phone as a remote** → **TV remote**.

---

## Controle remoto da TV

Funciona em qualquer Android TV / Google TV com o app de sistema **Android TV Remote Service** ativo (a Mi Box S com Android 9 tem, e é o mesmo protocolo do app oficial Google TV). Não precisa de ADB, root, nem instalar nada na TV.

**Requisitos**

- Celular e TV na mesma rede Wi‑Fi (evite redes de convidados ou roteadores com "isolamento de clientes").
- Na TV: **Android TV Remote Service** ativo/habilitado (Configurações › Apps › Ver todos os apps).

### Parear (uma vez)

1. Abra Veil → **TV remote**.
2. O app procura TVs na Wi‑Fi e lista o que encontrar. Toque na sua TV.
   - Se não aparecer, digite o IP da TV (ex.: `192.0.2.10`) e toque em **Parear por IP**.
3. A TV mostra um **código de 6 caracteres** (0‑9 e A‑F) na tela. Digite nas 6 caixinhas e toque em **Parear**.
4. O controle conecta sozinho. O nome da TV aparece no topo com o ponto verde.

### O que dá para fazer

| Área | Controles |
|---|---|
| Navegação | **D‑pad** (toque = uma seta; **segure** = repetição automática, como num controle de verdade) e **OK** |
| Sistema | **Home**, **Voltar**, **Menu**, **Power** |
| Volume | **−**, **+** e **Mudo**, com o nível e o estado de mudo lidos da própria TV |
| Mídia | Retroceder, Play/Pause, Avançar, Anterior, Parar, Próximo |
| Atalhos | **Buscar** (abre o Assistente), **Entrada** (TV input), **Ajustes** |
| Teclado | Toque num campo de texto na TV e digite no painel **Teclado**: **Enviar** substitui o texto do campo; **Apagar**, **Espaço** e **Enter** mandam as teclas |
| Voz | Botão **Segure para falar** — veja abaixo |
| Apps | YouTube, Netflix, Prime Video, Disney+, Globoplay, Max, Spotify, Apple TV (abre por app link; o app precisa estar instalado na TV) |

### Voz (push‑to‑talk)

- **Segure** o botão, fale e **solte** para enviar. O celular abre o assistente da TV e transmite o microfone em tempo real (PCM 16 bits, 8 kHz, mono).
- Um **toque rápido** deixa o microfone aberto (hands‑free) até você tocar de novo.
- Na primeira vez, o Android pede a permissão de microfone (`RECORD_AUDIO`) na hora, só quando você usa a voz.
- Se a TV não abrir a sessão de voz, o app usa o reconhecimento de voz do celular e digita o texto reconhecido na TV (o campo de texto precisa estar focado se a TV exigir IME).

### Estados, erros e reconexão

- **Conectando a &lt;IP&gt;…** — abrindo a conexão.
- **Sem conexão — tentando de novo** (cartão âmbar): TV desligada, fora da Wi‑Fi, ou o Android TV Remote Service não respondeu. O app reconecta sozinho (1 s, 2 s, 4 s e depois a cada 8 s). Toque em **Tentar agora** ou em qualquer tecla para tentar na hora.
- **A TV recusou este celular…** (cartão vermelho): o pareamento expirou (TV formatada, dados do Remote Service apagados, ou app desinstalado/reinstalado). Toque em **Reparear** — o IP já vem preenchido; digite o novo código.
- **Reparear** (topo) esquece o pareamento atual e reabre a tela de pareamento com o IP preenchido; **Trocar TV** esquece e volta para a busca de TVs.

### Solução de problemas

- **A TV não aparece na busca:** confira se está ligada e na mesma Wi‑Fi; use **Parear por IP**. Redes de convidados / isolamento de clientes bloqueiam o mDNS.
- **Pareamento não mostra código ou falha:** na TV, Configurações › Apps › Ver todos os apps › **Android TV Remote Service** › **Limpar dados** (e reinicie a TV). Ele precisa estar habilitado.
- **Código incorreto:** o app avisa na hora sem cancelar a sessão; confira o código na tela (letras de A a F).
- **Teclado não digita:** o campo de texto precisa estar focado na TV; o painel mostra o campo atual quando a TV informa qual é.
- **Voz não abre o assistente da TV:** confirme o Google Assistente configurado na TV; o fallback usa o reconhecimento do celular.
- **Permissão de microfone negada:** a voz fica indisponível até liberar a permissão em Configurações do Android › Apps › Veil › Permissões › Microfone.

### Privacidade e segurança

- O celular gera um par de chaves RSA 2048 próprio na primeira vez (`remote-key.pk8` e `remote-cert.der` nos dados privados do app) e o apresenta à TV no pareamento.
- No controle, o app exige exatamente o certificado da TV obtido no pareamento (pinagem); se ele mudar, pede novo pareamento.
- Tudo é TLS 1.2 mútuo na rede local; nada é enviado para a internet. O app não guarda áudio.

---

## Estrutura do código do controle remoto

`src/main/java/dev/veil/installer/remote/`:

- `Proto.kt` — protobuf wire mínimo (varint/tag/bytes/mensagens) + framing delimitado.
- `RemoteProto.kt` — mensagens do pareamento (polo) e do controle (remotemessage): configure/setActive/ping/key/appLink/IME/voz.
- `RemoteCert.kt` — certificado do celular + `Tls.connect` com pinagem do certificado da TV.
- `PairingClient.kt` — pareamento na porta 6467 (request → request_ack → options → configuration → secret).
- `RemoteClient.kt` — controle na porta 6466: handshake, fila ordenada de envio, reconexão com backoff, volume, IME e voz.
- `VoiceRecorder.kt` — captura do microfone (8 kHz mono PCM16).
- `RemoteStore.kt` — TV pareada (SharedPreferences `tv_remote`).

Fora do pacote: `RemoteActivity.kt` (tela do controle), entrada **TV remote** em `MainActivity.kt`, permissão `RECORD_AUDIO` e activity no `AndroidManifest.xml`.

Testes JVM (rodam no PC, sem celular/TV): `src/test/java/dev/veil/installer/RemoteProtoTest.kt` — 11 testes do protocolo (varint/framing, pareamento, digest do código, mensagens de controle, IME, voz, parse).

---

## Créditos

O protocolo **Android TV Remote v2** e o **pareamento do Google TV** (`polo.proto` / `remotemessage.proto`) foram implementados do zero em Kotlin para este projeto, usando como referência:

- **tronikos/androidtvremote2** (Apache‑2.0) — referência principal dos fluxos de pareamento, controle e voz;
- **Google TV pairing protocol** (definições públicas `polo.proto` e `remotemessage.proto`);
- **Ayaan48/universal-tv-remote** — referência (captura de voz).

Nenhum arquivo de projetos GPL foi copiado; os créditos também aparecem nos cabeçalhos dos arquivos em `remote/` e no rodapé da tela do controle.

## Voz em português no Veil da TV

Pareie o app com o Veil e abra o controle remoto no celular. Toque em **Toque para falar** para abrir a onda na TV.
O reconhecimento usa o modelo pequeno de português do [Vosk](https://alphacephei.com/vosk/models), com licença Apache 2.0. O APK do GitHub inclui o modelo. O celular envia à TV pareada o nível do microfone e o comando transcrito.
