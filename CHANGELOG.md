# Histórico de versões

Formato: [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/). Versionamento semântico; enquanto for 0.x a API pública pode mudar entre betas (sempre avisado aqui).

## [Não lançado]

### Adicionado
- Esqueleto Kotlin Multiplatform (`:core`) com alvos JVM e iOS (XCFramework `CowHeart`).
- Protocolo do painel Tripper Dash: quadro, autenticação (RSA + chave de sessão), abertura e relógio.
- Fachada `CowHeart` por conexão, portas de plataforma (transporte, cripto, relógio, HTTP, log, posição).
- Navegação: setas, distâncias, guia da rota, recálculo por desvio (50 m, 3 leituras, 4 s, espera 8/16/32/60 s).
- Busca de destino (Photon com reserva Nominatim, 1 s entre consultas) e rota pelo OSRM com o rumo da moto.
- Anel de log com máscara de MAC, coordenadas e e-mail.
- Fachada com duas filas e pedido de rota com id (resposta velha é ignorada); a seta vai ao painel só depois de
  autenticar, repete a cada 1 s e fecha com fim e inativa.
- Guia do protocolo, da arquitetura, das regressões, da paridade e da integração no iPhone em `docs/`.

### Etapa 2: núcleo mais completo
- Uma só `CowHeart` por app, atendendo o painel Dash e o Tripper Pod (BLE) juntos.
- Pod: pacotes e CRC, fila de escrita, entrada com ou sem PIN, relógio em repouso, tela de navegação com radar,
  parada, GPS perdido, bateria fraca e ligação; noite pelo sol (com GPS) ou pela hora local.
- Paradas intermediárias (até 11), com o botão "remover parada" do painel e `onStopReached`.
- Suavizador de movimento e seguidor da rota (`mapPose`).
- Radares: base, aviso à frente, limite e excesso de velocidade no `LocationOutcome`, "não tem radar aqui" e
  validação da base baixada.
- Pontos próximos pelo menu do painel (`findNearby`, `sendPoiList`, `onPoiChosen`).
- Gravação do rolê com JSON compatível com o Android, mais resumo e snapshot a cada minuto.
- `docs/protocoloPod.md`; guia de integração com o Pod, paradas, radares, POIs, rolê e mapa.

### Mudou (quebra a API do beta)
- O construtor da `CowHeart` recebe também `PodTransport` e `HeartScheduler`.
- `HeartClock.epochMs()` e `LocationFix.altitudeM` são novos e obrigatórios.
- `LocationOutcome` ganha `radarLimitKmh`, `radarDistanceM` e `overSpeed`.
- `HeartListener` ganha nove avisos (`onStopReached`, `onPoiListRequested`, `onPoiChosen`, `onPodState`,
  `onPodNeedPin`, `onPodPaired`, `onPodPairingLost`, `onPodReconnect`, `onTripSnapshot`).
- `disconnect()` continua a só encerrar o painel: a rota, as paradas, os radares e o rolê seguem.

### Diferenças em relação ao app Android (de propósito)
- A marca de projeção `06 05` fica sempre desligada na navegação (como no iPhone iF0). **Pendente de teste na moto.**
- Nunca inventa posição: sem GPS não há filtro por distância (o Android usava o Rio).
- O log também mascara coordenadas e e-mail, e não registra o SSID nem o nome do aparelho.
- O contador de recusas de autenticação é da sessão e zera ao autenticar e a cada conexão. No Android ele nunca zera: depois de 5 recusas acumuladas o app nunca mais pede autenticação.
- Pod em repouso mostra o relógio, e não a bússola (a bússola é opção). **Pendente de teste na moto.**
- A noite do Pod, sem GPS, vem da hora local (18h às 6h), e não do Rio. O POI espera 1 s entre consultas ao Nominatim.
  Radar com rumo desconhecido não avisa. Veja `docs/paridade.md` (13 a 22).
