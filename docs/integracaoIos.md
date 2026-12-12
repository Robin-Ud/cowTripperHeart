# Integração no iPhone

Para quem faz a interface SwiftUI. O núcleo vira o framework `CowHeart` (XCFramework). Você implementa as portas
em Swift e chama a fachada `CowHeart`.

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
| `HeartClock` | `nowMs`, hora local e `sleepMs` (`Thread.sleep`) |
| `HttpFetcher.get(url, timeoutMs)` | `URLSession` síncrono (semáforo), **fora da fila principal**. Devolve `HttpResult(body, error)`; nunca lança |
| `LogSink.line(text)` | passe por `MaskedLogSink` se for guardar ou exportar o log |
| `HeartListener` | `onAuthenticated`, `onAuthRejected`, `onNavStep`, `onArrived` |

## Duas filas (obrigatório)
O núcleo não é thread-safe e não cria thread.

- **Fila principal** (serial): `connect`, `onPacket`, `onLocation`, `setDestination`, `beginRouteRequest`,
  `deliverRoute`, `tick`, `stopNavigation`, `disconnect`. Chame o `tick()` a cada 1 s com um `Timer`.
- **Fila de trabalho** (serial, outra): `suggest`, `findDestination`, `computeRoute`. Bloqueiam na rede.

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

## GPS
`LocationFix(lat, lon, bearingDeg, speedMs, accuracyM, measuredAtMs)`. Use `-1` quando o rumo for desconhecido
(parado). **Nunca invente posição**: sem GPS, não chame `onLocation`. Peça `allowsBackgroundLocationUpdates`.

## Roteiro do testador do beta
1. Ligue a moto, conecte o iPhone ao Wi-Fi `RE_...` e abra o app. Esperado: `onAuthenticated` e a hora no painel.
2. Digite 3 letras de uma rua: aparecem sugestões (precisa de internet móvel; o Wi-Fi do painel não tem internet,
   então o iPhone precisa estar com dados móveis e usar o Wi-Fi só para o painel).
3. Escolha um destino e comece a andar: a seta aparece no painel e a distância diminui.
4. Erre o caminho de propósito: em cerca de 4 s vem o recálculo e a seta volta a acompanhar.
5. Chegue ao destino (ou cancele): o painel volta ao normal (`fim` + `inativa`).
6. Se algo falhar, exporte o log (já mascarado) e **leia antes de mandar**: endereços e telefones de ligações não
   são mascarados.

## Pendente de teste na moto
A marca de projeção `06 05` fica sempre desligada, como no iF0 (ver `docs/paridade.md`, divergência 2). Se a seta
não aparecer no painel, essa é a primeira suspeita.
