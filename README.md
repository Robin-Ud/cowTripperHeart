# cowTripperHeart

Núcleo em Kotlin Multiplatform do **Cow Dash**: o app que leva navegação ao painel Tripper Dash da
Royal Enfield Himalayan 450. Aqui fica só a **lógica** (protocolo do painel, guia da rota, busca de
destino, log). A interface é de cada app e não faz parte deste repositório.

Independente, sem vínculo com a Royal Enfield.

> **Beta (0.1.0-beta).** A API pública pode mudar entre betas. Pendente antes de abrir ao público:
> a licença (Apache-2.0) e o titular dos direitos aguardam a autorização do Evandro.

## O que tem

| Pacote | Faz |
|---|---|
| `protocol/dash` | quadro do painel (TLV), handshake RSA + sessão, abertura, setas, botões. Sem I/O. |
| `nav` | tabela de setas, distâncias, guia da rota, política de recálculo. |
| `search` | busca de destino (Photon/Nominatim), normalização, "aqui perto". |
| `route` | rota pelo OSRM, com o rumo da moto. |
| `log` | anel de log com máscara de dados pessoais. |
| `platform` | **portas** que cada plataforma implementa: transporte UDP, cripto, relógio, HTTP, posição. |
| `CowHeart` | a fachada que o app chama. Uma instância por conexão. |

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
