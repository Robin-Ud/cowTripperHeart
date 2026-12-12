# Protocolo do Tripper Pod

O que o núcleo implementa para o Tripper Pod (o display redondo da Meteor, Hunter, Classic e Scram 411, que fala
Bluetooth LE com o nome `RE_DISP`). **Não** é o painel da Himalayan 450 (esse é o [Dash](protocoloDash.md)).
Vem do app Android e do projeto WazeTripper (Apache 2.0, `docs/PROTOCOL.md`), **como foi observado**, não de
documentação oficial. Cada afirmação aponta o teste que a prova; os vetores hexadecimais são os do Java original.
Mudar qualquer byte aqui só vale se for testado na moto.

## Transporte
- Bluetooth LE. Serviço `01FF0100-BA5E-F4EE-5CA1-EB1E5E4B1CE0`, característica
  `01FF0101-BA5E-F4EE-5CA1-EB1E5E4B1CE0`. O app abre o canal; o núcleo só diz o que escrever (`PodTransport`).
- **Uma escrita por vez**: o próximo pacote só sai quando o app avisar o fim da anterior
  (`podWriteDone`) ou o núcleo der a escrita por presa depois de 1,5 s
  (`PodWriteQueueTest › escrita presa destrava em 1500 ms`, `› sai em ordem um de cada vez`).

## Pacote
Todo pacote tem **20 bytes**: 18 de dados e o CRC-16/CCITT-FALSE (polinômio `0x1021`, início `0xFFFF`) em 2 bytes.
- CRC: `PodProtocolTest › crc padrao` (`"123456789"` = `0x29B1`) e `› todo pacote tem 20 bytes e crc`.

| Pacote | Dados | Prova |
|---|---|---|
| ping | `03` | `PodProtocolTest › pacotes conhecidos` |
| mostrar PIN | `21 01` | idem |
| entrar sem PIN | `21 00` | `› pacotes sem tela` |
| ícone de ligação | `40 05` | `› pacotes sem tela` |
| PIN | `20` + até 6 dígitos ASCII (só `0-9`) | `› pin corta em 6`, `› pin so com digitos` |
| relógio | `50 HH MM`, cada campo dá a volta (24 → 0, 60 → 0) | `› pacotes conhecidos`, `› relogio fora da faixa` |
| bússola | `10 11 41 …` com o setor de 45° no byte 14 | `› bussola pacote`, `› setores da bussola` |
| navegação | `10 11 <ícone> <dist> <intensidade+noite> <radar> … 41 <resta>` | `› pacotes conhecidos`, `› radar e noite` |
| alerta | igual à navegação, com o ícone do alerta (bateria `44`, sinal `45`) | `PodLinkTest › gps perdido por mais de 10 s...`, `› bateria fraca pisca 3 s...` |

- Distância: até 999 m em metros (unidade 1); acima, km × 10 arredondado (unidade 2). **Nunca** unidade 0 nem campo
  vazio (`FF`): reinicia o Tripper (`› distancia nunca usa unidade 0`, `› distancia negativa nao vira campo vazio`).
- Intensidade conforme a manobra se aproxima: 0x50 até 10 m, 0x40, 0x30, 0x20, 0x10 até 95 m, 0 acima
  (`› intensidade`). O bit de **noite** soma 1.
- Radar a até 300 m vira a seta pequena de radar (`3C`) e a distância embaixo (`› radar e noite`).
- Ícones: o código de manobra do Dash vira o ícone do Pod (`› tabela de icones`); rotatória sem saída conhecida ou
  acima de 9 vai sem número (`› icones de rotatoria`).

## Fila de escrita
Três tipos de pacote (`PodWriteQueueTest`):
- **essencial** (PIN, entrar sem PIN, relógio do handshake, ligação): nunca é descartado; se o Bluetooth não destrava
  em 20 tentativas de 50 ms, o núcleo pede para reconectar (`› essencial nunca e descartado e derruba a conexao`,
  `› pin nao some numa rajada de telas`);
- **tela**: só vale a última; entra no lugar da que espera (`› tela substitui a tela pendente`);
- **outro** (ping, relógio em repouso): a fila guarda 6; passando disso cai o mais antigo que não é essencial
  (`› fila cheia descarta o mais antigo nao essencial`).
- Escrita com erro permanente: esvazia a fila e avisa uma vez por conexão
  (`› fatal nao reagenda avisa uma vez e esvazia a fila`). Retorno de conexão velha é ignorado
  (`› retorno de conexao velha e ignorado`).

## Conexão
(`PodLinkTest`, `PodLinkStateTest`)
- **Pareado**: `21 00`, 200 ms depois o relógio, 150 ms depois dois pings, 300 ms depois conectado
  (`PodLinkTest › entrada sem pin manda resume relogio e pings e fica conectado`).
- **Novo**: `21 01` (o Pod mostra um PIN); o usuário digita; o núcleo manda o PIN, 300 ms depois o relógio e fica
  conectado. O pareamento só vale se o Pod continuar conectado por **3 s**
  (`PodLinkTest › pin enviado conecta e so pareia depois de 3 s`, `› queda antes de confirmar o pin nao pareia`).
- **Perdeu o pareamento**: 3 quedas em menos de 3 s depois do "entrar sem PIN" (status 19 em laço). O núcleo avisa
  `onPodPairingLost` e a próxima conexão pede PIN novo (`› tres quedas rapidas depois do resume perdem o pareamento`).
- **Espera pela nova busca**: base de 1 s (quando o próprio Pod fechou) ou 3 s, dobra a cada falha seguida, no máximo
  30 s, zera depois de 10 s conectado (`› espera pela nova busca dobra a cada falha e zera depois de 10 s conectado`).
- Passa de 15 s conectando: pede reconexão (`› conectando por mais de 15 s pede para reconectar`).

## O que o Pod mostra
- **Em repouso (sem rota): o relógio dele.** Na conexão e a cada troca de minuto vai `50 HH MM`, e a cada 2 s um
  ping como sinal de vida (`PodLinkTest › em repouso manda o ping a cada 2 s e o relogio so na troca de minuto`).
  A bússola é opção (`setPodCompassWhenIdle`; `› com a bussola ligada em repouso...`). **Pendente de teste na moto**
  (o Android mandava a bússola).
- **Com rota**: a tela de navegação, reenviada a cada 2 s (`› com rota manda a seta e so repete a cada 2 s`).
  Manobra sem ícone conhecido mantém o anterior (`› manobra sem icone conhecido mantem o anterior`).
- **Parada** do meio da rota: ícone `40` no lugar do de destino (`› chegada numa parada do meio da rota...`).
- **GPS perdido** (mais de 10 s sem posição): alerta `45` (`› gps perdido por mais de 10 s...`).
- **Bateria do celular** abaixo de 15%: alerta `44` por 3 s a cada 10 min (`› bateria fraca pisca 3 s...`).
- **Ligação**: ícone `40 05` no lugar da seta, reenviado a cada 2 s (`› ligacao troca a tela pelo icone...`).
- **Noite**: com posição, o sol (declinação, equação do tempo, zênite 90,833°); **sem posição, a hora local**, noite
  das 18h às 6h. O núcleo nunca inventa um lugar (`SunNightTest`, `PodLinkTest › sem gps a hora local decide a noite`).
