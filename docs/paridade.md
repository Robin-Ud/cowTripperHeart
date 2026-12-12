# Paridade com o app Android e o iPhone

Mapa do que veio de onde (`cow-tripper-dash`, Java) e **onde este núcleo diverge de propósito**. Divergência não
testada na moto está marcada.

## Arquivo a arquivo
| Java (Android) | Kotlin (aqui) |
|---|---|
| `DashProtocol` | `protocol/dash/DashFrame`, `DashMessages`, `Tlv`, `Bytes`, `DashButtons` |
| `DashLink` (autenticação e eventos) | `protocol/dash/DashSession`, `DashSender`, `DashEcho` |
| `RouteManager.dashManeuver` | `nav/Maneuver` |
| `RouteManager.guide` e `computeRoute` (índices) | `nav/RouteGuide` |
| `RouteManager.onPosition` | `nav/RouteTracker`, `nav/Rerouting` |
| `NavParser.remainingField/remainingUnit`, `NavState` | `nav/RemainingTime`, `nav/NavState` |
| `RetryBackoff` | `nav/RetryBackoff` |
| `RouteManager.find/reserve`, `PlaceSearch` | `search/PlaceFinder`, `PlaceSearch`, `PlaceQuery`, `ReserveLimiter` |
| `RouteManager.computeRoute` (OSRM) | `route/Osrm`, `route/RouteService` |
| `Logger` (máscara), `LogRing` | `log/LogMask`, `LogRing`, `MaskedLogSink` |
| `DashService.updateNav/sendNav/endNav` | `PanelNavigation` |

## Divergências deliberadas
| # | Onde | Android | Aqui | Na moto? |
|---|---|---|---|---|
| 1 | contador de recusas | nunca zera | zera por conexão e ao autenticar | não precisa |
| 2 | marca de projeção `06 05` na navegação | liga junto com o vídeo | **sempre desligada**, sem "navegação ativa" (como o iF0) | **pendente** |
| 3 | log | só mascara MAC | também coordenadas e e-mail; não loga SSID nem nome do aparelho | não precisa |
| 4 | sem posição | usava o Rio / a última gravada | nunca inventa posição; sem GPS não filtra por distância | não precisa |
| 5 | `projectionOn` | estado global estático | parâmetro; nada global | não precisa |
| 6 | falha de rede na busca | lançava exceção | `Problem`/`Failure` com texto legível | não precisa |
| 7 | número de endereço exato no Photon | buscava `q` duas vezes | reaproveita a resposta | não precisa |
| 8 | abreviação em maiúscula com acento ("PÇA.") | não casava | casa | não precisa |
| 9 | passo do OSRM sem `maneuver` ou `location` | derrubava a rota | descartado | não precisa |
| 10 | recálculo: marcador "nunca" | `0` | `null` (com relógio falso começando em 0, `0` confundia) | não precisa |
| 11 | texto com par substituto UTF-16 (emoji) | cada metade vira `?` | idem (preservado) | — |
| 12 | `bearingDeg` desconhecido | NaN | `-1` | não precisa |

## Não portado
Censo (endpoint externo e concorrência), paradas intermediárias, vídeo/projeção/RTP, Pod/BLE, música, ligações
(só a mensagem `callState` e `callerBytes`), radares e POIs, feed/login, PIX/abertura, mapa e desenho,
decifragem de telemetria no log (`logDecrypted`), `RouteFollower`, `MotionSmoother`, o espaçamento de 20 ms
(responsabilidade do `DashTransport`).

## Em relação ao `ios-if1`
O `ios-if1` reimplementa busca, rota, guia e desvio em Swift (Photon + OSRM, `RouteGuidance`, `OffRouteMonitor`) e
**não tem registro de teste na moto**. Este núcleo cobre o mesmo escopo em Kotlin com a mesma regra do Android
(50 m, 3 leituras, 4 s). Quando o app do iPhone passar a usar o `CowHeart`, o `DashLink.swift` e o `RSA.swift`
(provados na moto no iF0) continuam como as implementações de `DashTransport` e `DashCrypto`.
