# Integração no iPhone

Para quem faz a interface SwiftUI. O núcleo vira o framework `CowHeart` (XCFramework). Você implementa as portas
em Swift e chama a fachada `CowHeart`. **Crie uma só `CowHeart` quando o app abre** e a mantenha: ela atende o painel
Dash (Wi-Fi) e o Pod (Bluetooth) e guarda destino, paradas, radares e o rolê.

> Os nomes Swift abaixo vêm do `iosSmoke/Smoke.swift`, que o CI do macOS compila contra o framework de verdade.
> Se o CI estiver vermelho, o nome pode ter mudado: o `Smoke.swift` é a fonte.

## Gerar o framework
No macOS: `./gradlew assembleCowHeartReleaseXCFramework`. A saída fica em `core/build/XCFrameworks/release/`.
O CI guarda o mesmo artefato por 7 dias.

## O que implementar (portas)
| Porta | Como no iPhone |
|---|---|
| `DashTransport.send(data)` | UDP para o painel, reaproveitando o `DashLink.swift` (provado na moto no iF0). **Espaçar 20 ms entre pacotes.** |
| `DashCrypto.randomBytes(count)` | `SecRandomCopyBytes` |
| `DashCrypto.rsaPkcs1Encrypt(modulus, exponent, plain)` | o `RSA.swift` do iF0. Devolve `nil` se falhar |
| `HeartClock` | `nowMs` (monotônico), `epochMs` (UTC), hora local e `sleepMs` (`Thread.sleep`) |
| `PodTransport.write(packet)` | `CBPeripheral.writeValue(_, for:, type: .withResponse)`. Devolva `PodWrite.shared.OK` se a escrita começou, `BUSY` se o iOS recusou por ocupado (o núcleo tenta de novo em 50 ms) e `FATAL` se não há conexão. **Uma por vez** |
| `HeartScheduler.schedule(delayMs, task)` / `cancel(task)` | `DispatchQueue.main.asyncAfter` (a fila principal). `cancel` impede a execução pendente |
| `HttpFetcher.get(url, timeoutMs)` | `URLSession` síncrono (semáforo), **fora da fila principal**. Devolve `HttpResult(body, error)`; nunca lança |
| `LogSink.line(text)` | passe por `MaskedLogSink` se for guardar ou exportar o log |
| `HeartListener` | `onAuthenticated`, `onAuthRejected`, `onNavStep`, `onArrived`, `onStopReached`, `onPoiListRequested`, `onPoiChosen`, `onPodState`, `onPodNeedPin`, `onPodPaired`, `onPodPairingLost`, `onPodReconnect`, `onTripSnapshot` |

## Duas filas (obrigatório)
O núcleo não é thread-safe e não cria thread.

- **Fila principal** (serial): tudo que não é da fila de trabalho: `connect`, `onPacket`, `onLocation`,
  `setDestination`, `addStop`, `beginRouteRequest`, `deliverRoute`, `tick`, `stopNavigation`, `disconnect`,
  `podConnected`, `podWriteDone`, `podDisconnected`, `sendPoiList`, `startTrip`... O `HeartScheduler` roda aqui.
  Chame o `tick()` a cada 1 s com um `Timer`.
- **Fila de trabalho** (serial, outra): `suggest`, `findDestination`, `computeRoute`, `findNearby`,
  `downloadSpeedCameras`. Bloqueiam na rede.

```swift
// destino escolhido
heart.setDestination(lat: lat, lon: lon)          // principal

// a cada posição do GPS (principal)
let out = heart.onLocation(fix: fix)
if out.needsRoute, let req = heart.beginRouteRequest(from: fix) {
    work.async {
        let resp = heart.computeRoute(request: req)   // trabalho: rede
        main.async { _ = heart.deliverRoute(response: resp) }   // principal
    }
}
```

`deliverRoute` ignora resposta velha. Se `resp.error != nil`, mostre a mensagem e tente de novo no próximo
`needsRoute` (o núcleo já espera 8, 16, 32 e 60 s entre tentativas).

## Receber do painel
Escute as portas UDP 2000 e 2002 e entregue cada pacote com `onPacket(data:fromIp:fromPort:)` na fila principal.
O núcleo descarta sozinho o eco dos próprios pacotes.

## Paradas
`addStop(lat:lon:name:)` (até 11, só com destino), `removeNextStop()`, `setPlan(stops:destLat:destLon:)` e `stops()`.
Mudar as paradas descarta a rota: o próximo `onLocation` devolve `needsRoute` e o fluxo normal calcula a rota com todas
as paradas. Ao passar a 60 m de uma, vem `onStopReached(name)`. O botão "remover parada" do painel faz o mesmo que
`removeNextStop()`.

## Radares
1. Na abertura: leia seu arquivo de radares e chame `loadSpeedCameras(json:)` (devolve a contagem, ou -1 se o arquivo
   não serve). Depois `setIgnoredCameras(keys:)` com as chaves que você guardou.
2. Uma vez por dia: `downloadSpeedCameras()` (fila de trabalho). Se `error == nil`, grave `json` no arquivo para a próxima
   abertura (o núcleo recusa base com menos de 5000 radares).
3. Cada `onLocation` devolve `radarLimitKmh` (-1 sem radar, 0 limite desconhecido), `radarDistanceM` e `overSpeed`.
   O desenho (brilho e placa) é seu. O Pod já recebe o radar até 300 m.
4. "Não tem radar aqui": `ignoreRecentCamera()` devolve a `key` (guarde) e a mensagem para mostrar.

## Pontos próximos
O painel pede listas pelo menu: `onPoiListRequested(type)`. Tipos 10 a 13 (posto, restaurante, Royal Enfield,
estacionamento): chame `findNearby(type:near:)` na fila de trabalho e devolva com `sendPoiList(type:places:)`. Tipos 20
(favoritos) e 30 (recentes) são seus: monte as `PoiPlace` e chame `sendPoiList`. O painel pede o 30 assim que autentica.
Quando ele escolhe um item, vem `onPoiChosen(place)`: defina como destino.

## Pod (Bluetooth)
Você faz a busca e o GATT com CoreBluetooth; o núcleo diz o que escrever. Pelo `RE_DISP`:
1. Abriu a característica `01FF0101-BA5E-F4EE-5CA1-EB1E5E4B1CE0`: `let c = heart.podConnected(paired: guardado)`.
   Guarde `c`. `guardado` é se você já recebeu `onPodPaired` para este aparelho.
2. Cada `peripheral(_:didWriteValueFor:error:)`: `heart.podWriteDone(connection: c, status: erro == nil ? 0 : 1)`.
3. `onPodNeedPin`: peça o PIN que o Pod mostra e chame `heart.podSendPin(pin:)`.
4. `onPodPaired`: guarde o identificador do aparelho. `onPodPairingLost`: apague.
5. `onPodReconnect(reason)`: cancele a conexão e chame o próximo passo.
6. Desconectou (ou nunca abriu): `let espera = heart.podDisconnected(status: s, podDropped: foiOPod)` e procure de novo
   daqui a `espera` ms. O status é o código do GATT (19 = o Tripper fechou).
7. `onPodState(0..4)` serve para a interface: 0 desligado, 1 procurando, 2 conectando, 3 esperando PIN, 4 conectado.
8. Mande também `setPhoneBattery(percent:)` (ao mudar; -1 carregando) e `setCallActive(_:)` (CallKit).
9. Sem rota o Pod mostra o **relógio** (`setPodCompassWhenIdle(true)` troca pela bússola). **Pendente de teste na moto.**

## Rolê
`startTrip()`, depois `onLocation` grava sozinho. `onTripSnapshot(json)` chega a cada minuto: salve por cima do arquivo
da viagem. `finishTrip()` devolve `TripSummary`: se `saved`, grave `json` (viagem com menos de 500 m é descartada).

## Mapa
`mapPose(nowMs:)` devolve onde desenhar a moto (a linha da rota quando ela está colada, senão a posição suavizada), ou
`nil` antes do primeiro GPS. Chame a cada quadro com `nowMs` na mesma escala do `HeartClock.nowMs`.

## GPS
`LocationFix(lat, lon, bearingDeg, speedMs, accuracyM, altitudeM, measuredAtMs)`. Use `NaN` na altitude quando não souber. Use `-1` quando o rumo for desconhecido
(parado). **Nunca invente posição**: sem GPS, não chame `onLocation`. Peça `allowsBackgroundLocationUpdates`.

## Roteiro do testador do beta
1. Ligue a moto, conecte o iPhone ao Wi-Fi `RE_...` e abra o app. Esperado: `onAuthenticated` e a hora no painel.
2. Digite 3 letras de uma rua: aparecem sugestões (precisa de internet móvel; o Wi-Fi do painel não tem internet,
   então o iPhone precisa estar com dados móveis e usar o Wi-Fi só para o painel).
3. Escolha um destino e comece a andar: a seta aparece no painel e a distância diminui.
4. Erre o caminho de propósito: em cerca de 4 s vem o recálculo e a seta volta a acompanhar.
5. Chegue ao destino (ou cancele): o painel volta ao normal (`fim` + `inativa`).
6. Com o Pod da moto: conecte, digite o PIN na primeira vez e veja o relógio. Defina um destino e confira a seta e a
   distância. Passe perto de um radar (a seta pequena de radar aparece até 300 m).
7. Se algo falhar, exporte o log (já mascarado) e **leia antes de mandar**: endereços e telefones de ligações não
   são mascarados.

## Pendente de teste na moto
- A marca de projeção `06 05` fica sempre desligada, como no iF0 (ver `docs/paridade.md`, divergência 2). Se a seta
  não aparecer no painel, essa é a primeira suspeita.
- Pod em repouso mostra o relógio, e não a bússola do Android (divergência 13).
