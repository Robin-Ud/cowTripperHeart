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
| PIN do Pod sumia numa rajada de telas (fila) | `PodWriteQueueTest › pin nao some numa rajada de telas`, `› essencial nunca e descartado e derruba a conexao` |
| Escrita BLE presa travava o Pod | `PodWriteQueueTest › escrita presa destrava em 1500 ms` |
| Tripper sem pareamento fechava em laço (status 19) | `PodLinkStateTest › tres quedas rapidas recusam o resume`, `PodLinkTest › tres quedas rapidas depois do resume perdem o pareamento` |
| PIN aceitava letras e espaços | `PodProtocolTest › pin so com digitos`, `› pin corta em 6` |
| Rotatória acima da saída 9 virava ícone errado | `PodProtocolTest › icones de rotatoria` |
| Distância negativa deixava campo vazio no Pod | `PodProtocolTest › distancia negativa nao vira campo vazio` |
| Nova busca do Pod sem espera crescente (issue #17) | `PodLinkTest › espera pela nova busca dobra a cada falha e zera depois de 10 s conectado` |
| Túnel congelava a seta no Pod | `PodLinkTest › gps perdido por mais de 10 s mostra o alerta de sinal` |
| Radar de quem cruza a rua avisava | `SpeedCamerasTest` (sentido e eixo) |
| Parada intermediária fazia o guia ir ao destino | `RouteTrackerTest` (paradas) e `FachadaEtapa2Test › chegar numa parada avisa o app e pede a rota do trecho seguinte` |

## Fora do beta (existe no Android, não neste núcleo)
Os bugs de Bluetooth que são do app (busca de aparelhos, limite de buscas BLE, GATT), vídeo e codificador
(Xiaomi, MP4 corrompido), mapa e GPS do Android (reserva pela rede, vigia), permissões, atualização do app, PIX e
abertura, Relatar problema. Os testes do Pod (`PodWriteQueueTest`, `PodLinkStateTest`, `RetryBackoffTest` e
`PodProtocolTest`) já foram portados; o `BleScanLimiterTest` fica de fora porque a busca é do app.

## Bug conhecido do Android que este núcleo corrige
O contador de recusas de autenticação nunca zerava no Android. Aqui zera por conexão e ao autenticar.
