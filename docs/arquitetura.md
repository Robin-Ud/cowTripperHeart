# Arquitetura

Um módulo (`:core`) organizado por **domínio**, com **portas** para tudo que depende da plataforma e uma
**fachada** (`CowHeart`) que é a única API que o app chama. Sem camadas de clean architecture, sem injeção de
dependência por framework e sem coroutines: o núcleo é pequeno, e o que evita bug aqui é estado isolado e
núcleo determinístico, não pasta.

```
core/src/commonMain/kotlin/br/com/cowdash/heart/
├── CowHeart.kt            fachada pública (uma instância por conexão)
├── HeartListener.kt       avisos para o app
├── HeartTypes.kt          tipos públicos simples (NavStep, PlaceSuggestion, RouteRequest...)
├── PanelNavigation.kt     o que o painel vê da navegação (início, seta, fim)
├── platform/              PORTAS: o app implementa
├── protocol/dash/         quadro, handshake, mensagens, eventos. Sem I/O
├── nav/                   setas, distâncias, guia, recálculo, rastreador
├── route/                 rota pelo OSRM
├── search/                busca de destino
└── log/                   anel de log com máscara de dados pessoais
```

## Regras de dependência

| Pacote | Pode importar |
|---|---|
| `protocol/dash` | `platform` e ele mesmo |
| `nav`, `route`, `search`, `log` | `platform` e (quando preciso) uns aos outros sem ciclo |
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
| `HeartClock` | tempo monotônico, hora local, dormir | |
| `HttpFetcher` | GET bloqueante com timeout | `URLSession` |
| `LogSink` | linhas de log | |
| `LocationFix` | uma leitura do GPS (dado, não porta) | CoreLocation |

## Duas filas

O núcleo não cria threads. O app respeita:

- **Fila principal** (serial; a mesma que recebe o GPS e os pacotes): `connect`, `onPacket`, `onLocation`,
  `setDestination`, `beginRouteRequest`, `deliverRoute`, `tick`, `stopNavigation`, `disconnect`. Nunca bloqueiam.
- **Fila de trabalho** (serial, separada): `suggest`, `findDestination`, `computeRoute`. Bloqueiam na rede.

O cálculo da rota atravessa as duas e por isso tem um **id de pedido**: se outro pedido abrir (ou o destino mudar)
enquanto a rota calcula, a resposta velha é ignorada. É a lição da fila do Pod, que já deu bug no Android.

```
GPS ─► onLocation ─► RouteTracker ─► guia ─► NavState ─► PanelNavigation ─► DashSender ─► DashTransport ─► painel
          │ needsRoute
          ▼
   beginRouteRequest ─► computeRoute (rede) ─► deliverRoute
```

## Estado

Tudo vive em instâncias. Duas `CowHeart` não dividem nada (há teste). A numeração dos quadros (`seq`), a
autenticação, o contador de recusas, o limitador de consultas e a política de recálculo são por instância.

## Por que não clean architecture, DI ou multimódulo

Decidido na revisão do conselho (12/12/2026): use cases e repositories num pipeline pequeno só repassariam
chamada; um container de DI é estado global com outro nome e atrapalha o Swift; vários módulos multiplicam o custo
do XCFramework e do CI do macOS. Pacote vira módulo depois com pouco custo (o contrário não). Revisitar quando o
Android passar a usar o núcleo e as dependências divergirem.
