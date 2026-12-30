# Padrão visual oficial do Veil (fork TV — Mi Box S, 1080p)

Documento de referência para o **Inspetor Visual** (e para qualquer auditoria de UI).
Baseado nos tokens e componentes do código atual (`ui/Theme.kt`, `ui/Components.kt`, `ui/VeilMenu.kt`,
`ui/HomeScreen.kt`, `ui/WatchNowScreen.kt`, `ui/TitleBadges.kt`, `ui/DrawerScreen.kt`, `ui/StoreScreen.kt`,
`ui/CompanionScreen.kt`, `ui/SetupScreen.kt`, `ui/ConnectScreen.kt`, `ui/VeilApp.kt`, `ui/Ambient.kt`).

Regra de ouro: **um desvio visível em relação a este documento é um achado "FORA DO PADRÃO"**, mesmo que
"funcione". Só não é achado quando este documento (ou o orquestrador) disser explicitamente que é intencional.

---

## 1. Tela, grade e margens

- A TV desenha a UI em **1920×1080 px** com densidade 2.0 → **1 dp = 2 px**; tela virtual de **960×540 dp**.
- **Margem lateral de conteúdo = 48 dp (96 px)** nas telas de navegação e imersivas:
  Home, Onde assistir, Ao vivo, Todos os apps, Loja e Conectar.
  - **Exceção prevista (dupla coluna centralizada)**: "Pareie seu celular" (`CompanionScreen.kt`) e
    "Configure o Veil pelo celular" (`SetupScreen.kt`) usam **72 dp laterais e 48 dp topo/base**, com o
    conteúdo centralizado verticalmente numa Row (não têm TopBar).
  - Outras exceções previstas: arte/backdrop full-bleed (sangra até a borda).
- **Margem superior**: 26 dp (52 px) em Home, Ao vivo, Todos os apps, Loja e Conectar;
  24 dp (48 px) em Onde assistir. A TopBar fica dentro dessa margem (Pareie/Configure: 48 dp, ver acima).
- **Nada de texto ou controle encostando nas bordas** da tela nem nas bordas arredondadas de painéis.
  Referência mínima para respiro inferior em conteúdo rolável/rail: **≥ 24–30 dp** da borda física;
  rail de pôsteres do Onde assistir: 28 dp da borda (não há rodapé de atribuição na tela).
- **Alinhamento**: tudo que é texto/controle à esquerda alinha na mesma coluna de 48 dp. Não pode existir
  texto "flutuando" no meio da tela nem deslocado para a direita de um bloco de 486 dp. Exceção prevista: o
  bloco `ONDE ASSISTIR` + pílulas do Onde assistir, recuado 45 dp e com o rótulo centralizado sobre a fileira
  (ver §7.2 e §9).

## 2. Cores e temas

- **8 temas** (fundo / acento):
  - Veil `#15171C` / `#D9FF6B`
  - Aurora `#0E1621` / `#5EF0C2`
  - Ember `#1B1411` / `#FFA45C`
  - Haze `#17131F` / `#C9B8FF`
  - Glacier `#0F1820` / `#8FD3FF`
  - Bloom `#1D1217` / `#FF8FB1`
  - Mono `#121212` / `#F4F5F7`
  - Gilded `#0F1116` / `#F2C94C`
- **Tokens fixos**:
  - Texto: `#F4F5F7`; tinta sobre branco/foco: `#111318`.
  - `Sheet` (painéis/menus): mistura do fundo do tema com 10% de branco, **alpha 0.93** (vidro fosco).
  - `Glass` = branco 8%; `GlassStrong` = branco 12%; `Line` (bordas finas) = branco 16%.
  - Fundo do Onde assistir: `#07080B`; pôster/tile: `#1A1D24`/`#232731`. As pílulas de provedor usam um
    fundo escuro da família cromática da marca (55 superfícies para 78 logos), logo em cores originais numa
    caixa de 32×24 dp e borda branca de 2 dp quando focadas.
    Tiles do Drawer: `#22252C` (foco `#2C3038`); tiles de apps na Loja usam o mesmo padrão.
- **Uso do acento** (cor do tema, ou da arte quando "Cores da capa" está ligado):
  - Permitido em: kickers (`CONTINUAR`, `FILME`, `SÉRIE`), barra de progresso, borda fina (1 dp, 62%) das
    pílulas de provedor instaladas no Onde assistir, arco/trilha/glow do badge TMDB (matiz do acento do tema
    ou da arte do título), chip `ATIVO`, números/realces de estatística, anel do tema selecionado/seleção de
    chip, ponto de novidade, `NOVO`.
  - **Nunca** como cor de texto corrido, fundo grande ou foco. Foco é sempre inversão branco/preto.
- **Hierarquia por alpha** (sobre `Veil.Text`): primário 1.0; secundário 0.82–0.92; terciário 0.55–0.70;
  legenda/atribuição 0.68; dica 0.45–0.55. Texto dentro de pill/linha usa `dimColor()` = alpha 0.72 do conteúdo.
- **TMDB (Onde assistir)**: badge circular de **22 dp** — disco `#121922` a 90% com fio externo branco 20%
  (mínimo 1 px), trilha no matiz do acento (S 0,34 · V 0,25, alpha 96%) na banda 0,806–0,896 R, arco de
  progresso com glow em 2 camadas recortado no disco na mesma banda (S 0,64–0,82 · V 0,92), pontas redondas,
  início às 12 h no sentido horário, anel fechado sem pontas em 100%; "84" Manrope ExtraBold ~6,5 sp (tinta
  ≈ 22,4% do diâmetro) + "%" ~44% menor e elevado 0,003 D, brancos, gap 0,014 D. Arco/trilha/glow seguem a cor
  da arte do título quando "Cores da capa" está ligado (fallback acento do tema, transição de 1,1 s); disco e
  fio são fixos. Sem o crédito textual `TMDB` ao lado (o leitor de tela anuncia "Avaliação TMDB 84 por cento").
  Classificação etária: quadrado com borda 1 dp branco 50%, raio 3 dp, mínimo 18 dp, texto 9.5 sp Bold.
  Gêneros: 11.5 sp Medium, branco 86%, separados por ` · `.

## 3. Tipografia

- **Família única: Manrope** (400/500/600/700/800). Nada de outra fonte na UI.
- Pesos por papel: ExtraBold (títulos/realces), Bold (rótulos/kickers/valores), SemiBold (pills/botões/legendas
  enfáticas), Medium (gêneros/descrições), Regular (texto corrido).
- **Títulos de tela**: 28–32 sp ExtraBold, letterSpacing −0.8 a −1.0 sp:
  - Home hero em texto: 40–48 sp ExtraBold (−0.8 a −1.6), até 2 linhas; logo até 104 dp de altura / 440 dp de largura.
  - Onde assistir (painel): 32 sp / 32 lineHeight ExtraBold (−1.1), até 2 linhas; logo até 36 dp de altura / 300 dp.
  - Ao vivo: 32 sp; Todos os apps e Loja: 28 sp; Pareie/Configure: 32 sp; Conectar: 30–34 sp.
  - Título de diálogo (Atualização): 20 sp ExtraBold (−0.5); título de erro/vazio grande: 24 sp ExtraBold.
- **Kickers** (tudo maiúsculo, Bold, letterSpacing 1.2–1.4 sp): `CONTINUAR` 12 sp (acento);
  `FILME`/`SÉRIE` 10.5 sp (acento); `ONDE ASSISTIR` 10.5 sp (branco); `ATUALIZAÇÃO DISPONÍVEL` 9 sp (acento).
- **Rótulos de seção** (dentro de painéis): 8–10 sp Bold, maiúsculo, letterSpacing 0.7–1 sp, branco 50–55%.
- **Corpo**:
  - Home hero: metadados 14 sp/18 (branco 90%); barra + texto de progresso 13 sp/16 (86%); sinopse 12 sp/15
    (84%), **máx. 4 linhas**, ellipsis; gêneros 11.5 sp Medium.
  - Onde assistir (painel): ano 12.5 sp SemiBold (92%) + `·` + classificação/gêneros; badge TMDB de 22 dp
    (proporções no §2, cor do filme); sinopse 11 sp/14 (82%), **máx. 2 linhas**; estado/mensagem 11–11.5 sp
    SemiBold (88%).
  - Pílulas de provedor (Onde assistir): cápsula fixa de 56×38 dp com a marca em cores numa caixa de 32×24 dp
    (`ContentScale.Fit`). Na falta do logo empacotado, ícone do app instalado (24 dp, raio 5 dp) ou logo TMDB na
    mesma caixa; o nome em até 2 linhas (~7,5 sp) é apenas placeholder enquanto o logo carrega.
  - Pílula `Indisponível`: texto 12 sp SemiBold (branco 80%) + cadeado 13 dp (branco 55%), estática e não focável.
  - Sem rodapé de atribuição no Onde assistir: créditos e aviso do TMDB não são desenhados na tela.
- **Pills e botões**: rótulo 11.5–12 sp SemiBold/Bold (apps 11.5 SemiBold; "Onde assistir" 12 Bold;
  "Indisponível" no Onde assistir 12 sp SemiBold; TopBar `Loja` 11 Bold; privacidade 9 sp; relógio 20 sp
  compacto / 17 sp completo; clima 14 sp).
- **Menus**: item título 12 sp Bold + subtítulo 9 sp `dimColor()`, 1 linha com ellipsis; chips 11 sp Bold;
  cabeçalho do menu `veil` 24 sp ExtraBold (−0.8); status do updater 11 sp SemiBold no acento.
- **Nada de texto visível abaixo de ~8.5 sp** (legendas mínimas 8.5–9 sp; exceções: selo `NOVO` 7 sp e
  placeholder de nome na pílula sem logo, ~7,5 sp). Textos truncados sem `…` ou
  cortados ao meio são defeito. Todos os textos visíveis em **pt-BR** (nomes de gêneros vindos do TMDB podem
  vir em inglês por decisão de design; marcas mantêm o nome original).

## 4. Formas, foco e seleção

- **Escala de raios**: pill = 50% (cápsula); painéis/menus/diálogos = 20 dp; ActionSheet = 18 dp;
  tiles de app (16:9) = 18 dp; cartões/quadros = 12–14 dp; pílula de provedor = 50% (cápsula fixa de 56×38 dp;
  substitui o antigo tile de logo de provedor de 7 dp); pôster = 10 dp; quadrado de classificação = 3 dp;
  tooltip = 7 dp.
- **Pill de vidro (padrão universal)**: fundo branco 8% + borda 1 dp branco 16%; **focada = fundo sólido
  `Veil.Text` (branco) + conteúdo `Ink` (escuro), sem borda**; pressionada = branco 85%; escala de foco 1.03
  (glow preto suave 12 dp) quando animações estão ligadas; em modo "gráficos leves" (`lite`/still) escala 1 e
  sem glow/tilt.
- **Botões circulares da TopBar**: 34 dp (compacta, ícone 16 dp) ou 30 dp (completa, ícone 13 dp); fundo
  branco 12%/GlassStrong; foco branco sólido + Ink; escala 1.0 (compacta) / 1.1 (completa).
- **Botões de menu**: raio 14 dp, fundo branco 6%, foco inverte para branco/Ink (escala 1.02); ícone em
  quadrado 30 dp raio 10 dp (acento 16% + ícone acento; no foco, Ink 8% + Ink).
- **Chips de opção**: cápsula; selecionado = fundo acento 14% + borda 1.5 dp acento + ícone Check;
  não selecionado = branco 6%; foco = branco/Ink; padding 12 h / 8 v; ícone 12 dp; escala 1.04.
- **Bolinhas de tema**: 32 dp, brilho radial do acento; selecionada = anel 2 dp do acento; foco = anel
  2.5 dp branco, escala 1.22.
- **Pôsteres (Onde assistir)**: 110×165 dp, raio 10 dp, gap 12 dp; não focado 72% de opacidade; foco/seleção
  100%, anel branco 2 dp, escala 1.05 (140 ms); rótulo abaixo 11 sp (Bold branco no foco/seleção; Medium 80%
  nos demais), 5 dp acima, 1 linha.
- **Tiles de app (Todos os apps / Loja)**: 16:9, raio 18 dp; 5 colunas, gaps 16 dp; ícone 38 dp circular +
  rótulo 11 sp SemiBold 7 dp abaixo; foco = escala 1.05 + borda 2.5 dp branca; selo de fixado = círculo
  20 dp no acento, canto superior direito 7 dp, ícone 11 dp Ink.
- **Regra de foco**: foco nunca usa a cor de acento. É inversão (fundo branco + texto escuro) em pills,
  botões, linhas de menu e ações; ou anel branco + leve escala em mídia (pôster, tile, círculo, pílula de
  provedor). Seleção é estado separado (acento/check/borda), sem preenchimento branco.
- **Pílulas de provedor (Onde assistir)**: cápsula fixa de 56×38 dp; foco indicado pelo anel branco de 2 dp,
  com escala 1,03 em aparelhos que suportam animação. O fundo e as cores da marca permanecem legíveis no foco.
- **Nada não acionável pode receber foco** (pílula `Indisponível`, mensagens de estado, textos). Todo item
  focável precisa de estado de foco visível e inconfundível a ≥ 2 m. As pílulas de provedor — instaladas **e**
  não instaladas — são acionáveis e focáveis (OK abre o app ou a página da Play Store).

## 5. TopBar — duas variantes (intencional)

- **Compacta** (`compact = true`): usada em **Home, Onde assistir, Ao vivo**. Altura 38 dp; padding lateral
  48 dp.
  - Esquerda: pill do wordmark `veil` (18 sp ExtraBold −0.3, cadeado 13 dp, padding 13 h / 7 v, fundo
    branco 9%, borda 1 dp Line, sem chevron).
  - Centro: relógio 20 sp regular (letterSpacing 0.3) + clima (ícone 14 dp + temperatura 14 sp, 12 dp e 4 dp
    de espaço).
  - Direita: 2 botões circulares de 34 dp com 9 dp entre si: escudo (se DNS disponível; foco mostra tooltip
    10 sp abaixo, 35 dp, raio 7 dp) e engrenagem. **Sem** pill "Loja", **sem** NowPlaying, **sem** pill de
    privacidade textual.
- **Completa** (`TopBar(state)`): usada em **Todos os apps e Loja**. Altura 34 dp; padding lateral 48 dp.
  - Esquerda: pill `veil` (15 sp ExtraBold, cadeado 13 dp, chevron 11 dp, padding 9 h / 5 v, Glass + borda;
    opcional ponto de 6 dp no acento), pill `Loja` (11 sp Bold, sacola 12 dp, 9/11/6/6, ponto de 6 dp se há
    atualizações) e, se tocando, pill NowPlaying (arte 26 dp, título 9.5 sp Bold, artista 8 sp, largura máx.
    130 dp, play/pause 11 dp) — 10 dp entre pills.
  - Centro: relógio 17 sp + clima.
  - Direita: pill de privacidade textual ("Bloqueio de anúncios ativo", 9 sp, escudo 11 dp, padding 8/11/5/5;
    estados pausado/desligado/verificando) + engrenagem 30 dp; 9 dp entre elas. Ao focar o pill de privacidade,
    abre o painel suspenso alinhado à direita, 42 dp abaixo do topo, 405 dp de largura.
- As duas variantes nunca se misturam na mesma tela. A compacta é a das telas imersivas (arte em tela cheia
  ou foco no conteúdo); a completa é a das telas de navegação.

## 6. Painéis, menus e overlays

- **Receita de vidro**: raio 20 dp (18 dp ActionSheet), fundo `Veil.Sheet` (alpha 0.93), borda 1 dp `Veil.Line`,
  padding interno 16 dp (20 dp em diálogo), espaçamento vertical 12–14 dp. Conteúdo rolável: padding
  start/top/end 16 dp e **bottom 30 dp** (nada encosta na borda arredondada no fim da rolagem).
  Entrada: fade + slide de −24 dp em 200 ms (saída 120 ms).
- **Menu veil**: 330 dp de largura, altura máx. 445 dp, ancorado à esquerda **40 dp abaixo** do topo do pill
  `veil`; rola verticalmente; cabeçalho `veil` 24 sp ExtraBold + subtítulo `Privacidade e personalização`
  9 sp (60%); título de seção 8 sp Bold maiúsculo (55%) e 8 dp até o conteúdo; 14 dp entre seções.
- **Painel de privacidade (DNS)**: 405 dp, raio 20 dp, Sheet + borda, padding 16 dp, 12 dp entre blocos;
  cabeçalho com logo 30 dp (raio 8 dp) + nome do provedor 13 sp ExtraBold + subtítulo 8.5 sp (60%) + chip de
  status 8 sp Bold maiúsculo (`ATIVO` = acento + Ink; `PAUSADO`/`DESLIGADO` = branco 12%);
  manchete 15 sp ExtraBold; explicação 11 sp/15 (72%); 3 quadros de estatística (raio 12 dp, branco 6%,
  padding 10/8, valor 15 sp ExtraBold — acento em "Bloqueados", rótulo 8 sp 60%); lista "MAIS BLOQUEADOS ·
  24 H" 8 sp Bold (55%) com marcador 5 dp no acento; gráfico de barras de 14 dp (raio 3 dp; hoje no acento
  cheio, demais 40%) com letras 8.5 sp; divisores de 1 dp `Line`; dica final 9 sp (60%).
- **ActionSheet (segurar OK)**: diálogo de 220 dp, raio 18 dp, Sheet, padding 9 dp, 4 dp entre itens;
  título 10 sp (65%), 1 linha, ellipsis; ações em cápsula transparente → foco branco/Ink (sem escala),
  padding 11 h / 9 v, ícone 12 dp + rótulo 11.5 sp SemiBold; foco inicial na 1ª ação (sem som de movimento).
- **Diálogo de atualização**: 400 dp (470 dp com várias versões), raio 20 dp, Sheet + borda, padding 20 dp,
  8–10 dp entre blocos; botões pill 16 h / 7 v, 10 sp SemiBold; dica `Voltar para fechar` 8.5 sp (45%).
- **Toast**: centro inferior, 30 dp da borda, cápsula branca (`Veil.Text`) com texto 11 sp SemiBold Ink,
  padding 18 h / 9 v.
- **Tooltip**: 10 sp, 1 linha, raio 7 dp, `Veil.Sheet`, padding 9 h / 5 v.
- **Frost**: ao abrir menu/painel, o fundo (backdrop) desfoca e a página recua (overlay escuro 58% no modo
  still / alpha 0.15) em 260 ms; a TopBar só recua em menus de tela cheia (hold menus, pickers), não no menu
  veil nem no painel de privacidade.

## 7. Telas — anatomia e padrões

### 7.1 Home
- Backdrop full-bleed com pan/zoom lento (espera 3 s, ciclos de 24 s, zoom 8%, deslocamento 3.5%) sob
  `HomeShade` (gradientes escuros + brilho da cor da arte). Em "gráficos leves": estático, sem brilho.
- Coluna: padding top 26 dp, bottom 22 dp; TopBar compacta; `Spacer(weight)`; bloco hero de **266 dp de altura
  fixa**, largura máx. 520 dp, alinhado à esquerda em 48 dp, itens com 3 dp:
  1. kicker `CONTINUAR` 12 sp Bold acento (ou título de estado vazio 42 sp, ex. "Onde assistir");
  2. logo (até 104 dp de altura, 440 dp de largura, alinhado embaixo à esquerda) ou título 40–48 sp ExtraBold
     (até 2 linhas);
  3. linha classificação + gêneros (quadrado 18 dp + gêneros 11.5 sp);
  4. linha prefixo 14 sp (ex. `UniTV · Filme · 2005`, sem `Temp./Ep.`), inline à esquerda;
  5. linha de progresso (barra 132 dp × 2.5 dp) + tempo restante 13 sp;
  6. sinopse 12 sp/15 (84%), até 4 linhas.
  Todos os dados (ano, classificação, gêneros, sinopse) devem estar presentes no estado estável.
- 24 dp; rótulo `Continuar assistindo` 12 sp Bold em 48 dp; 5 dp; fileira CW: gap 11 dp, padding de conteúdo
  48 h / 6 topo / 8 baixo, fade lateral de 130 dp quando há mais conteúdo; pills com miniatura 74×42 dp
  (cápsula), título 12 sp Bold (máx. 220 dp), linha 9.5 sp dim, barra de progresso 2.5 dp na base; selo `NOVO`
  7 sp ExtraBold Ink sobre acento no canto superior esquerdo (9/5, padding 5/1); placeholder de origem quando
  não há arte; cartão "Onde assistir" no fim (67×42 dp com 3 pôsteres + título 12 sp Bold + subtítulo 9.5 sp).
- 14 dp; fileira de apps: pills com ícone circular 30 dp + rótulo 11.5 sp SemiBold; gap 10 dp; padding 48 h;
  até 4 apps de streaming, depois `Ao vivo` (círculo 30 dp branco 14% + ícone Live 14 dp) e `Todos os apps`
  (círculo 30 dp branco 14% + grade 13 dp).
- Sem sobreposições: hero, fileiras e TopBar nunca se cruzam em 960×540 dp.

### 7.2 Onde assistir
- Backdrop full-bleed + `WatchNowArt.shade`; base `#07080B`. TopBar compacta (topo 24 dp, laterais 48 dp).
- Painel TopStart, **23 dp abaixo da TopBar**, largura **486 dp**, x = 60 dp:
  1. rótulo `FILME`/`SÉRIE` 10.5 sp Bold na cor de acento (tracking 1.4), recuado mais 21 dp;
  2. logo (até 36 dp de altura / 300 dp) ou título 32 sp/32 ExtraBold (−1.1) até 2 linhas;
  3. **uma única linha** de metadados à esquerda, com **5 dp** entre os blocos e **altura mínima reservada de
     48 dp**: ano 12.5 sp SemiBold, `·`, quadrado de classificação + gêneros e o **badge TMDB de 22 dp**
     (disco escuro, fio, trilha, arco com glow e "84%" nas proporções do §2; arco/trilha/glow na cor da arte do
     título quando "Cores da capa" está ligado, animada em 1,1 s, senão acento do tema). Sem o texto `TMDB` ao
     lado. A altura reservada mantém a sinopse na posição aprovada;
  4. sinopse 11 sp/14 (82%), até 2 linhas (sempre 2; a fileira de pílulas tem altura fixa);
  5. bloco `ONDE ASSISTIR` + pílulas recuado **57 dp** da borda esquerda do painel (x = 117 dp) e **11 dp**
     abaixo da sinopse. O rótulo de 10.5 sp Bold (tracking 1.3) fica em uma linha, centrado na largura visível
     da fileira (`56 dp × n + 10 dp × (n − 1)` a partir de `providerPillOrder`), mesmo com um único serviço. Há
     **5 dp** entre a caixa do rótulo e o topo das pílulas (Spacer 3 dp + padding de conteúdo superior 2 dp).
     Com `Indisponível`, o rótulo é centralizado sobre a pílula. Durante o carregamento ou em caso de erro,
     o rótulo fica alinhado à esquerda do bloco. A fileira de pílulas de
     provedor (`LazyRow`, gap 10 dp, padding de conteúdo 4 dp início / 10 dp fim / 2 dp topo / 2 dp base,
     recuada 4 dp para a 1ª pílula ficar rente ao bloco; fade lateral de 44 dp quando há rolagem e animações
     ligadas);
  6. **Pílulas de provedor**: uma única fileira com serviços instalados primeiro. Cada pílula tem **56×38 dp
     fixos**, raio 50% e fundo escuro da família cromática da marca (55 superfícies; 78 logos empacotados; os
     11 planos revendidos reaproveitam o logo do serviço-base).
     - O logo empacotado (`provider_icon_<slug>.png`, origem e licença no README) ocupa o centro numa caixa de
       **32×24 dp** (`ContentScale.Fit`). Na falta dele, o botão usa o ícone instalado (24 dp, raio 5 dp) ou o
       logo do catálogo TMDB na mesma caixa; o nome em até 2 linhas (~7,5 sp) é só placeholder de carregamento
       (ou quando não há URL de logo).
     - A cor do acento na borda fina identifica o app instalado. O anel branco de 2 dp indica o foco.
     - OK abre o app ou a página correspondente na Play Store. O leitor de tela identifica a ação e a marca.
     - Navegação: LEFT trava na 1ª pílula e RIGHT na última (não sobe para a TopBar); DOWN volta ao pôster em
       foco; OK no pôster continua abrindo o primeiro app instalado do título, se houver;
  7. **sem provedores** (nenhuma loja no Brasil): pílula estática `Indisponível` (cadeado 13 dp + texto 12 sp
     SemiBold branco 80%, fundo `#0B0D12` 90%, borda 1 dp `Veil.Line`, altura de 38 dp), **não focável**
     (não há ação). Substitui a frase "Não está disponível para streaming no Brasil."; sem ponto final.
- Rail de pôsteres: ancorado embaixo à esquerda, bottom 28 dp, pôsteres 110×165 dp (raio 10 dp, gap 12 dp,
  padding 48 h, fade de 130 dp).
- **Sem rodapé de atribuição**: a tela não desenha o crédito `Dados via JustWatch · TMDB` nem o aviso do TMDB
  (ficam apenas nos documentos e nos dados do app). Nada de crédito flutuando no vazio, no cabeçalho ou no
  meio do painel.
- Estados: catálogo vazio/carregando = mensagem centralizada à esquerda em 48 dp (título 24 sp ExtraBold,
  sub 12 sp, pill `Tentar de novo`); provedores = `Consultando onde assistir…` 11 sp (68%) ou falha com
  "Não foi possível consultar onde assistir." 11 sp (82%) + pill `Tentar de novo` 11 sp Bold (focável; primeiro
  foco via `firstAction`); sem provedores = pílula estática `Indisponível` (item 7, não focável).
- **Altura do painel** (largura 486 dp): kicker 13 + logo (10 + até 36 = 46) ou título 32 sp/32 até 2 linhas
  (32–64) + meta 48 + sinopse 11 sp/14 até 2 linhas (28) + bloco `ONDE ASSISTIR`/pílulas
  (4 + rótulo 13 + 3 + fileira 42 = 62) = **~183–215 dp** (logo 197 dp; título de 1 linha 183 dp; título de
  2 linhas 215 dp; sem sinopse −28 dp). O rail de pôsteres fica ancorado embaixo (bottom 28 dp).
- Em 0 provedores não pode haver crédito flutuando no vazio; a tela não tem rodapé nem crédito visível.

### 7.3 Ao vivo
- Catálogo "Ao vivo" (direção A aprovada): fundo sólido `Veil.Bg`; padding top 26 dp; TopBar compacta 48 dp.
- Cabeçalho (8 dp abaixo): `Ao vivo` 32 sp/36 ExtraBold (−0.8) + contagem `N canais` 11 sp SemiBold (55%) à
  direita (12 dp de espaço, 6 dp acima da base).
- Chips de categoria (4 dp abaixo; `LazyRow`, padding de conteúdo 48 h / 4 topo / 4 base, gap 8 dp): `Todos`,
  `Recentes` (só quando há histórico local `veil_live`) e uma categoria por grupo presente no catálogo
  (`Abertos`, `Esportes`, `Filmes e séries`, `Notícias`, `Infantil`, `Documentários`, `Variedades`,
  `Regionais`, `Internacionais`). Cápsula: padding 13 h / 7 v, gap 6 dp; **selecionado** = acento 14% + borda
  1.5 dp acento + check 11 dp; **normal** = branco 6% + borda 1 dp `Veil.Line`; **foco** = inversão padrão
  (`Veil.Text` + conteúdo `Veil.Ink`, sem borda); texto 11.5 sp SemiBold + contagem 10 sp Bold (60% do
  conteúdo); escala 1.03 + glow 12 dp fora de `lite`.
- Conteúdo (topo 6 dp, base 20 dp, margens 48 dp): **preview/spotlight** à esquerda (260 dp de largura,
  altura total da área, raio 20 dp, gradiente da marca + brilho, borda 1 dp branco 14%; padding 18 h / 16 v):
  kicker da categoria 9 sp ExtraBold acento (tracking 1.3, barra de acento 3×11 dp), selo de qualidade
  `HD`/`UHD` (cápsula branca 94% + Ink 7.5 sp ExtraBold), wordmark grande (até 2 linhas) ou logo real
  Globo/SBT 112 dp, nome completo 18 sp/22 Bold (até 2 linhas), linha `Categoria · qualidade` 10.5 sp SemiBold
  (78%) e cápsula `OK para assistir` (play 10 dp + 10.5 sp SemiBold, branco 14%, borda branco 20%);
  **nunca focável** — mostra o último tile focado (ou o 1º da lista).
- **Grade** à direita, 20 dp de espaço: 4 colunas, gaps 10 h / 14 v, padding de conteúdo 4 h / 6 topo / 24 base;
  tiles 16:9 (raio 14 dp) com gradiente da marca (`liveBackdrop`), wordmark + variante tipográficos ou logo
  real Globo/SBT 42 dp, selo de qualidade no topo direito (6 dp) e kicker de categoria (7.5 sp ExtraBold,
  branco 80%) em listas mistas (`Recentes`); rótulo de 1 linha abaixo (5 dp, 11.5 sp/15 SemiBold 82%, branco
  cheio no foco). Foco = anel branco 2.5 dp + escala 1.05 (1.0 em `lite`) + som de foco.
- Aba `Todos`: cabeçalhos de seção de largura total (nome da categoria 9.5 sp ExtraBold maiúsculo 62% + chip
  de contagem 8.5 sp Bold + linha 1 dp `Veil.Line` 60%; 14 dp acima, 2 dp abaixo); abas de categoria: grade
  direta sem cabeçalho; `Recentes`: cabeçalho `Abertos recentemente`.
- Fluxo: foco inicial no 1º tile da grade; setas navegam na grade; UP no 1º tile vai aos chips; DOWN num chip
  volta à grade; clicar num chip troca a lista, rola para o topo e o preview mostra o 1º canal; OK no tile
  abre o canal no UniTV (`openUniTvChannel(channel.openAs)`) e grava o canal nos recentes locais.
- Sem canais varridos: estado vazio com `Nenhum canal por enquanto` 24 sp ExtraBold, texto 12 sp/17 (68%) até
  520 dp e pill `Buscar canais 24h` (foco inicial).

### 7.4 Todos os apps (Drawer)
- Fundo `Veil.Bg`; padding 48 h / 26 topo; TopBar completa.
- 28 dp; linha de título: `Todos os apps` 28 sp ExtraBold (−0.8) + pill à direita (serviço atual
  "Continuar assistindo: Esta TV · Alterar" etc., padding 14/7, 10 sp SemiBold); 12 dp;
- fileira de abas em pills (padding 4 v, gap 9 dp; pill 14/7; ativa com Check 12 dp; 11 sp SemiBold);
  12 dp; grade de 5 colunas (gaps 16 dp, padding de conteúdo 4 h / 6 topo / 40 base), tiles 16:9 raio 18 dp
  (ver §4). Estado vazio: texto 12 sp dim em 4 dp de recuo.

### 7.5 Loja
- Mesmo esqueleto do Drawer: fundo `Veil.Bg`, padding 48 h / 26 topo, TopBar completa, título `Loja` 28 sp
  ExtraBold (−0.8), tiles 18 dp, painel de detalhe 440 dp raio 20 dp Sheet + borda.

### 7.6 Pareie seu celular / Configure o Veil / Conectar
- Layout: Pareie/Configure = padding 72 dp laterais + 48 dp topo/base, Row centralizada verticalmente, sem
  TopBar (a tela é um passo a passo em duas colunas); Conectar = 48 h / 26 topo.
- Títulos 32 sp ExtraBold (−1.0) (`Pareie seu celular`, `Configure o Veil pelo celular`) ou 30 sp
  (`Veja o que você está assistindo`, `Onde você assiste?`); texto de apoio 13 sp/19 (70%), largura máx.
  470 dp.
- Cartões de vidro: `Veil.Glass` (8%) com raios 12–22 dp; caixa de QR/glass 190 dp raio 12 dp; cartão lateral
  330 dp raio 22 dp padding 22 dp; código de pareamento 28 sp ExtraBold (tracking 2 sp) — destaque branco
  conforme tela; foco em cartões de opção = borda/realce, sem quebrar o padrão de inversão.

### 7.7 Ambient / protetor de tela
- Arte/fotos em tela cheia + relógio, clima, letras e controles de música (títulos 20 sp, artista 14–20 sp).
- Texto de © embutido na própria foto/wallpaper **não é UI** (não reportar como corte de layout).
- Controles e textos do app devem respeitar margem de segurança (≥ 48 dp nas laterais).

### 7.8 Cold start / splash
- `windowBackground` = `@drawable/splash_window`: fundo `@color/veil_bg` (`#0B0C0F`) + `@drawable/ic_launcher`
  (ícone do app) 144 dp centralizado.
- O primeiro frame não pode ser tela preta vazia; a splash deve aparecer de imediato e a Home entra em
  seguida, já completa (sem "Home pela metade" persistente).

## 8. Movimento

- Troca de telas: fade (AnimatedContent).
- Hero: texto entra com fade 420 ms + slide vertical de 12 dp em 560 ms (120 ms de atraso), saída 160 ms.
- Backdrop: crossfade 600 ms (Home) / 420 ms (Onde assistir); pan/zoom conforme §7.1.
- Pôster: escala 140 ms; alpha 160 ms. Logo: crossfade 350 ms. Frost: 260 ms. Toast: 200/250/300 ms.
- Menu veil: 200 ms entrada / 120 ms saída, slide −24 dp; painel de privacidade: −12 dp.
- Ambient: fade 900 ms entrada / 350 ms saída.
- Em `lite`/still: sem escala/glow/tilt/fades decorativos; layout e estados de foco continuam iguais.

## 9. Intencional (NÃO reportar como defeito)

- TopBar compacta em Home/Onde assistir/Ao vivo vs completa em Todos os apps/Loja (§5).
- Gêneros em inglês quando o TMDB pt-BR devolve em inglês.
- Texto de © dentro de artwork/foto do Ambient.
- Badge TMDB de 22 dp apenas no Onde assistir, com arco/trilha/glow na cor da arte do título (fallback no
  acento do tema) e sem o crédito textual `TMDB` ao lado; as variantes antigas de 26/36 dp não são usadas.
- Bloco `ONDE ASSISTIR` + pílulas recuado 57 dp e 11 dp abaixo da sinopse, com o rótulo centralizado
  em uma linha sobre a fileira. Os créditos e o aviso do TMDB ficam nos documentos.
- Pílulas de provedor não inverterem para branco no foco (anel branco 2 dp + superfície escura da marca +
  escala 1,03; em `lite`/still, só anel e escala 1): exceção à inversão do §4 para preservar as cores dos logos.
- Pílulas de provedor não instaladas serem focáveis (OK → página do app na Play Store) e aparecerem na mesma
  fileira das instaladas, sem grupos nem rótulos, com a mesma superfície escura da marca e o logo em cores
  originais; só a borda fina (acento 62% nas instaladas; `Veil.Line` nas demais) as distingue.
- Logos empacotados manterem as cores originais sobre a superfície escura da marca mesmo quando o contraste
  WCAG fica abaixo de 4,5:1, como na referência do usuário.
- Provedor sem logo empacotado usar o ícone do app instalado (24 dp, raio 5 dp) ou o logo TMDB (24 dp,
  `ContentScale.Fit`) na caixa de 32×24 dp; o nome em até 2 linhas (~7,5 sp) é só placeholder enquanto o logo
  carrega ou quando não há URL de logo — nunca um fallback final em texto.
- Acento vindo da arte quando "Cores da capa" está ligado (pode diferir do acento do tema), inclusive no
  arco/trilha/glow do badge TMDB (transição de 1,1 s).
- Modo `lite` remover animações/glow (por definição).

## 10. Como reportar (obrigatório para o Inspetor Visual)

- Todo achado: **arquivo do print + coordenadas medidas (px em 1080p) + regra deste documento + esperado ×
  observado**. Sem medição, não é achado.
- Classificação:
  - **BLOQUEANTE**: quebra operação, ilegibilidade, corte de conteúdo essencial, tela preta/erro.
  - **FORA DO PADRÃO**: desvio visível de qualquer regra deste documento (grade, margem, tipografia,
    espaçamento, raio, cor/alpha, foco, seleção, pt-BR, truncamento, estado vazio/erro).
  - **COSMÉTICO**: refinamento sem desvio de regra.
  - **OK**: em conformidade.
- Checklist mínimo por tela: (1) margem 48 dp e topo 26/24 dp; (2) variante correta da TopBar; (3) hierarquia
  de títulos/kickers/corpo; (4) idioma pt-BR e truncamento com `…`; (5) raios e vidro (§6); (6) foco e seleção
  (§4); (7) sobreposições/colisões; (8) respiro inferior/overscan; (9) estados vazio/carregando/erro;
  (10) movimento perceptível (se visível em prints/vídeo).
- Se algo parecer errado mas não houver regra aqui: **não invente padrão** — aponte como "regra ausente" e
  peça definição ao orquestrador.
