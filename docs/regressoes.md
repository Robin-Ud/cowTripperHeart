# Regressões: bug do histórico → teste

Cada bug que já chegou a um usuário do app Android ganha um teste aqui, ou uma marca de "fora do beta". A fonte é
o `CHANGELOG` e o histórico do repositório de referência. Teste que cobre = nome em `core/src/commonTest`.

| Bug (versão) | Teste |
|---|---|
| Setas de entrar, bifurcação e saída espelhadas (1.04) | `ManobraTest › ímpar é direita em convergir bifurcação e saída setas espelhadas` |
| Recálculo lento depois de errar o caminho (1.04) | `ReroutingTest` (3 leituras e 4 s; espera 8/16/32/60 s; zera após 30 s na linha), `RouteTrackerTest` |
| Pista paralela virava "retorno/contramão": o rumo não ia ao OSRM (T-0002) | `RouteServiceTest › rumoDaMotoVaiNoPedidoDoOsrm`, `rumoRejeitadoRepeteSemRumo` |
| "R. Dr. Diogo de Faria 912" não achava nada: abreviações (1.09) | `PlaceQueryTest › drEProfViramPorExtenso` |
| "aqui perto" levava a lugar longe | `PlaceFinderTest › aquiPertoFicaPertoNaoLongeDemais`, `aquiPertoSemPosicaoPedeSinal` |
| Cidade digitada caía num homônimo local | `PlaceFinderTest › cidadeDigitadaNaoCaiEmHomonimoPerto`, `homonimoLongePedeACidade` |
| Texto só com link virava `Não achei ""` | `PlaceFinderTest › textoSoComLinkNaoViraNaoAcheiVazio` |
| Repetidos da mesma rua | `PlaceSearchTest › repetidosDaMesmaRuaFicamComOMaisPerto` |
| Consultas à reserva coladas (limite do Nominatim) | `ReserveLimiterTest`, `PlaceFinderTest › buscasSeguidasEspera` |
| Reserva recebia a consulta sem normalizar | `PlaceFinderTest › photonVazioVaiParaReservaComConsultaNormalizada` |
| Busca e rota caíam no Rio sem GPS (Salvador via Juiz de Fora) | `PlaceSearchTest › posicaoAusenteNaoInventaORioNemFiltraPorDistancia`, `PlaceFinderTest › semGpsPosicaoGravadaNaoServePraPerto` |
| Distância negativa deixava campo vazio (Pod) | `DashMessagesTest › distancia extrema nunca estoura nem fica negativa`, `RouteGuideTest › perto do fim...` |
| km truncado em vez de arredondado (Pod) | `DashMessagesTest` (1550 m → 16) |
| Relógio fora de 0–23 h e 0–59 min (Pod) | `DashSessionTest › hora fora da faixa e recusada` |
| Número formatado conforme o idioma do aparelho (PIX) | `DashFrameTest › hex e sempre maiusculo...`, `PlaceQueryTest › fixedDecimalSempreComPonto` |
| Autenticação recusada: o app desistia para sempre | `DashSessionTest › recusa pede de novo ate a quinta`, `› contador de recusas zera...` |
| Quadro do painel truncado derrubava o app | `DashFrameTest › parse nunca lanca excecao`, `DashSessionTest › lixo e quadro truncado...` |
| Retorno velho alterava o estado (fila do Pod, rota) | `RouteTrackerTest › retorno velho é ignorado...`, `FachadaPontaAPontaTest › resposta de um pedido velho e ignorada` |
| Dado pessoal no log (MAC, coordenadas, e-mail) | `LogMaskTest` |

## Fora do beta (existe no Android, não neste núcleo)
Todos os bugs de Pod/Bluetooth (fila de escrita, PIN, status 19, limite de buscas BLE), vídeo e codificador
(Xiaomi, MP4 corrompido), mapa e GPS do Android (reserva pela rede, vigia), permissões, atualização do app, PIX e
abertura, arquivo de rolê, Relatar problema. Quando o Pod entrar (`protocol/pod/`), a lista de testes a portar é
`PodWriteQueueTest`, `PodLinkStateTest`, `BleScanLimiterTest`, `RetryBackoffTest` e `PodProtocolTest`.

## Bug conhecido do Android que este núcleo corrige
O contador de recusas de autenticação nunca zerava no Android. Aqui zera por conexão e ao autenticar.
