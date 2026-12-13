# cowTripperHeart

Núcleo em Kotlin Multiplatform do **Cow Dash**: o app que leva navegação ao painel Tripper Dash da
Royal Enfield Himalayan 450 e ao Tripper Pod das motos menores. Aqui fica só a **lógica** (protocolos do painel e do
Pod, guia da rota, paradas, busca de destino, radares, rolê, log). A interface é de cada app e não faz parte deste
repositório.

Independente, sem vínculo com a Royal Enfield.

> **Beta (0.1.0-beta).** A API pública pode mudar entre betas. Titular principal dos direitos: Evandro de Sousa Reis,
> que autorizou a publicação sob Apache-2.0. Mantenedor do repositório: Matheus Prestes Barros.

## O que tem

| Pacote | Faz |
|---|---|
| `protocol/dash` | quadro do painel (TLV), handshake RSA + sessão, abertura, setas, botões. Sem I/O. |
| `protocol/pod` | pacotes do Tripper Pod (CRC-16) e fila de escrita BLE. Sem I/O. |
| `pod` | conexão com o Pod (com ou sem PIN), tela, relógio em repouso, noite. |
| `nav` | tabela de setas, distâncias, guia da rota, paradas, política de recálculo, suavizador e seguidor da rota. |
| `search` | busca de destino (Photon/Nominatim), normalização, "aqui perto". |
| `route` | rota pelo OSRM, com o rumo da moto e as paradas. |
| `radar` | base de radares, aviso à frente da moto e validação da base baixada. |
| `poi` | pontos próximos (posto, restaurante...) e a lista que o painel escolhe. |
| `trip` | gravação do rolê. |
| `log` | anel de log com máscara de dados pessoais. |
| `platform` | **portas** que cada plataforma implementa: transporte UDP e BLE, cripto, relógio, agendador, HTTP, posição. |
| `CowHeart` | a fachada que o app chama. Uma instância por app, atende o painel e o Pod. |

Alvos: `jvm` (testes e Android no futuro) e `iosArm64` / `iosSimulatorArm64` (XCFramework `CowHeart`).
Veja [docs/arquitetura.md](docs/arquitetura.md).

## Compilar e testar

```
./gradlew check            # testes JVM, ktlint e cobertura
./gradlew :core:jvmTest    # só os testes
```

Precisa de um JDK 17 ou superior (com `javac`). O XCFramework só compila no macOS:
`./gradlew :core:assembleCowHeartReleaseXCFramework`. No Linux o CI do macOS faz isso por você.

## Contribuir

Leia o [CONTRIBUTING.md](CONTRIBUTING.md): cada commit leva `Signed-off-by` (DCO), e bug corrigido ganha teste.
Vulnerabilidades: [SECURITY.md](SECURITY.md).

## Licença

[Apache-2.0](LICENSE). Permite uso comercial, inclusive em produto com interface fechada.
