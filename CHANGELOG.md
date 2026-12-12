# Histórico de versões

Formato: [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/). Versionamento semântico; enquanto for 0.x a API pública pode mudar entre betas (sempre avisado aqui).

## [Não lançado]

### Adicionado
- Esqueleto Kotlin Multiplatform (`:core`) com alvos JVM e iOS (XCFramework `CowHeart`).
- Protocolo do painel Tripper Dash: quadro, autenticação (RSA + chave de sessão), abertura e relógio.
- Fachada `CowHeart` por conexão, portas de plataforma (transporte, cripto, relógio, HTTP, log, posição).

### Diferenças em relação ao app Android (de propósito)
- O contador de recusas de autenticação é da sessão e zera ao autenticar e a cada conexão. No Android ele nunca zera: depois de 5 recusas acumuladas o app nunca mais pede autenticação.
