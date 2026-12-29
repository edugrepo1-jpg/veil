# Auditoria do Veil para Mi Box

A revisão inspecionou as rotas do launcher, o código compartilhado com o app do celular e, por busca estática, os 109 arquivos Kotlin de produção. A compilação, os testes de unidade e o Android Lint rodam no GitHub Actions.

| Área | Correções e verificações |
| --- | --- |
| Tela inicial e Continuar assistindo | Preserva o foco com histórico vazio. Mantém Onde assistir acessível após falha inicial. Uma recarga forçada aguarda a consulta em andamento, e trocar ou desconectar a conta invalida os resultados anteriores. |
| Ao vivo e UniTV | O Veil mantém o catálogo salvo e registra canais e histórico visíveis enquanto a pessoa usa o UniTV. A coleta passiva não navega nem muda de aplicativo. Os atalhos de títulos usam links diretos publicados pelo UniTV quando há correspondência. Sem um link, o Veil avisa. A sintonia iniciada por quem seleciona um canal continua disponível. |
| Todos os apps e Loja | Aplica o estado de rolagem à categoria exibida, preserva o botão de nova tentativa e impede duas atualizações do catálogo em paralelo. |
| Onde assistir | Mantém as ofertas locais quando a internet falha e informa quando o título em foco ainda está carregando ou não tem opção de reprodução. |
| Conta e configuração pelo celular | Corrige a troca/desconexão durante a atualização do histórico. Evita a queda da configuração se as portas estiverem indisponíveis. O log compartilhável deixa de gravar o endereço completo da página de configuração com seu código de acesso. |
| Clima e descanso de tela | Cancela a busca anterior ao editar o nome da cidade. Aceita miniaturas e pôsteres para títulos que não tenham uma capa de fundo. |
| Celular, pareamento e compartilhamento | Valida octetos de IP e porta antes do pareamento manual. Trata identificadores de título inválidos. O controle consulta as releases do repositório que a TV informa. |
| Atualização do launcher | O GitHub verifica pacote, versão, assinatura para Android 9 e checksum antes de publicar. A primeira versão que consulta este repositório é a 3.4.2. |

A revisão inclui as telas de conexão, ajustes, tema, músicas e privacidade. A navegação com o controle, o pareamento, a sintonia, o suporte real a links por título e a confirmação do instalador dependem do aparelho. As verificações do GitHub não acessam a Mi Box.
