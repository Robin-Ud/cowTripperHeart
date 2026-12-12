# Arquitetura

Um módulo (`:core`) organizado por **domínio**, com **portas** para tudo que depende da plataforma e uma
**fachada** (`CowHeart`) que é a única API que o app chama. **Uma instância por app aberto**: ela atende o painel
Dash (Wi-Fi) e o Pod (Bluetooth) ao mesmo tempo, pensando em unificar os apps. Sem camadas de clean architecture, sem injeção de
dependência por framework e sem coroutines: o núcleo é pequeno, e o que evita bug aqui é estado isolado e
núcleo determinístico, não pasta.

```
core/src/commonMain/kotlin/br/com/cowdash/heart/
├── CowHeart.kt            fachada pública (uma instância por app)
├── HeartListener.kt       avisos para o app
├── HeartTypes.kt          tipos públicos simples (NavStep, PlaceSuggestion, RouteRequest...)
├── PanelNavigation.kt     o que o painel vê da navegação (início, seta, fim)
├── platform/              PORTAS: o app implementa
├── protocol/dash/         quadro, handshake, mensagens, eventos. Sem I/O
├── protocol/pod/          pacotes do Pod e fila de escrita BLE. Sem I/O
├── pod/                   conexão, tela e noite do Pod
├── nav/                   setas, distâncias, guia, paradas, recálculo, suavizador, seguidor
├── route/                 rota pelo OSRM (com paradas) e posição na linha
├── search/                busca de destino
├── radar/                 base de radares e aviso à frente da moto
├── poi/                   pontos próximos (posto, restaurante...) e a lista que o painel escolhe
├── trip/                  gravação do rolê
└── log/                   anel de log com máscara de dados pessoais
```

## Regras de dependência

| Pacote | Pode importar |
|---|---|
| `protocol/dash`, `protocol/pod` | `platform` e eles mesmos (nunca outro domínio) |
| `nav`, `route`, `search`, `log`, `radar`, `poi`, `trip`, `pod` | `platform`, `protocol/pod` (só o `pod`) e (quando preciso) uns aos outros sem ciclo |
| `CowHeart` e `PanelNavigation` | tudo |

O `ArchitectureTest` confere: `protocol/` não importa outro domínio, não existe `object` com `var` nem `var` no
topo do arquivo, relógio e aleatoriedade só entram pelas portas, e a API pública não usa `sealed`, `suspend`,
`Flow` nem `UInt`/`ULong`. O próprio teste tem amostras ruins, para provar que o guardião pega.

## Portas (`platform/`)

São interfaces que o app implementa. Para o Swift viram protocolos.

| Porta | Para quê | Referência Swift |
|---|---|---|
| `DashTransport` | enviar UDP ao painel (2000), espaçado em 20 ms | `DashLink.swift` |
| `DashCrypto` | RSA PKCS#1 e bytes aleatórios | `RSA.swift` |
| `HeartClock` | tempo monotônico, hora UTC (sol e rolê), hora local, dormir | |
| `HttpFetcher` | GET bloqueante com timeout | `URLSession` |
| `PodTransport` | escrever 20 bytes no Pod (uma escrita por vez; devolve `PodWrite.OK/BUSY/FATAL`) | CoreBluetooth |
| `HeartScheduler` | rodar uma tarefa curta daqui a N ms **na fila principal** (50 ms, 150/200/300 ms do handshake) | `DispatchQueue.asyncAfter` |
| `LogSink` | linhas de log | |
| `LocationFix` | uma leitura do GPS, com altitude (dado, não porta) | CoreLocation |

## Duas filas

O núcleo não cria threads. O app respeita:

- **Fila principal** (serial; a mesma que recebe o GPS, os pacotes do painel e os retornos do Bluetooth): tudo que
  não está na lista abaixo, como `connect`, `onPacket`, `onLocation`, `setDestination`, `addStop`,
  `beginRouteRequest`, `deliverRoute`, `tick`, `podConnected`, `podWriteDone`, `sendPoiList`, `startTrip`. O
  `HeartScheduler` também roda aqui. Nunca bloqueiam.
- **Fila de trabalho** (serial, separada): `suggest`, `findDestination`, `computeRoute`, `findNearby`,
  `downloadSpeedCameras`. Bloqueiam na rede.

O cálculo da rota atravessa as duas e por isso tem um **id de pedido**: se outro pedido abrir (ou o destino mudar)
enquanto a rota calcula, a resposta velha é ignorada. É a lição da fila do Pod, que já deu bug no Android.

```
GPS ─► onLocation ─► RouteTracker ─► guia ─► NavState ─► PanelNavigation ─► DashSender ─► DashTransport ─► painel
          │ needsRoute
          ▼
   beginRouteRequest ─► computeRoute (rede) ─► deliverRoute
```

```
GPS ─► onLocation ─┬► RouteTracker ─► NavState ─┬► PanelNavigation ─► painel Dash
                   ├► MotionSmoother / RouteFollower ─► mapPose       │
                   ├► SpeedCameras ─► LocationOutcome (radar)         └► PodLink ─► PodWriteQueue ─► PodTransport
                   └► TripRecorder ─► onTripSnapshot
```

## Estado

Tudo vive em instâncias. Duas `CowHeart` não dividem nada (há teste). A numeração dos quadros (`seq`), a
autenticação, o contador de recusas, o limitador de consultas, a política de recálculo, a lista de paradas, a base de
radares e o rolê são por instância. As conexões do Dash e do Pod zeram só o próprio estado: `disconnect()` não apaga
a rota, e `podDisconnected()` não apaga a navegação.

## O que o núcleo não guarda
Arquivos. Pareamento do Pod, base de radares, radares ignorados, favoritos, recentes e viagens são do app: o núcleo
entrega o texto (`onTripSnapshot`, `finishTrip`, `downloadSpeedCameras`, `IgnoreResult.key`) e recebe de volta
(`loadSpeedCameras`, `setIgnoredCameras`, `podConnected(paired)`).

## Por que não clean architecture, DI ou multimódulo

Decidido na revisão do conselho (12/12/2026): use cases e repositories num pipeline pequeno só repassariam
chamada; um container de DI é estado global com outro nome e atrapalha o Swift; vários módulos multiplicam o custo
do XCFramework e do CI do macOS. Pacote vira módulo depois com pouco custo (o contrário não). Revisitar quando o
Android passar a usar o núcleo e as dependências divergirem.
