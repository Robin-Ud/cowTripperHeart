# Protocolo do painel Tripper Dash

O que o núcleo implementa, **como foi observado** no app Android e no iPhone (iF0) em uso com o painel da
Himalayan 450. Não é documentação oficial. Cada afirmação aponta o teste que a prova; os vetores dourados estão em
`core/src/commonTest/.../protocol/dash/Vectors.kt` e vieram do código Java original, validado na moto.
Mudar qualquer byte aqui só vale se for testado na moto.

## Transporte
UDP, porta **2000** (controle) e **2002** (auxiliar), na rede Wi-Fi do próprio painel (`RE_...`, painel em
`192.168.1.1`). O Android manda em broadcast (`192.168.1.255`); o iPhone pode ser barrado nisso e manda direto.
O broadcast volta para quem enviou: pacote nosso vindo de outro `192.168.1.x` é ignorado
(`DashSessionTest › eco dos nossos pacotes...`). Espaçar os envios em 20 ms.

## Quadro
```
[tamanho:2][contagem:2][02 01 00 05 'K' '1' 'G' ' ' seq] [TLV]...
TLV = [grupo:1][id:1][comprimento:2][dados]
```
- `tamanho` conta o quadro inteiro; `seq` é 1 byte, dá a volta (0 depois de 255).
- `contagem` = TLVs + 1 (o cabeçalho). **Exceção:** quando o quadro começa pelo brilho (`06 08`) a contagem não
  soma o cabeçalho, e o `parse` descarta o último TLV. Peculiaridade preservada.
- Provas: `DashFrameTest › quadro com um tlv`, `› quadro que comeca pelo brilho...`,
  `DashSessionTest › sequencia dos quadros dá a volta em 255`.
- Entrada truncada, curta ou lixo nunca lança: `DashFrameTest › parse nunca lanca excecao`.
- Texto vai em latin1 com zero no fim, até 19 caracteres; o que não cabe em um byte vira `?`
  (`DashFrameTest › texto em latin1...`). O nome de quem liga vai sem o zero (`DashMessagesTest`).

## Autenticação (grupo 7 e 8)
1. App manda a **abertura** de 9 quadros (`DashSessionTest › a abertura manda os nove quadros...`), a primeira pede
   a chave: `08 04 01`.
2. O painel manda a chave pública RSA em dois TLVs do grupo 7: o **módulo** (mais de 8 bytes) e o **expoente**
   (até 8 bytes).
3. App gera 32 bytes aleatórios e manda `08 00` = RSA-PKCS1(`ssid` UTF-8 + os 32 bytes). Uma vez só por
   autenticação (`DashSessionTest › chave rsa completa gera uma unica chave...`). Prova com RSA real:
   `HandshakeComRsaRealTest`.
4. O painel responde `07 01` = `01` (aceito) ou outro código (recusado). Aceito: o app manda o relógio
   (`06 06 hh mm ss`). Recusado: zera a chave e pede de novo, **até 5 vezes**
   (`DashSessionTest › recusa pede de novo ate a quinta`).
5. O aceite antes da chave de sessão é ignorado.

A chave AES é gerada e enviada, mas o núcleo não cifra nada com ela depois: o app Android só a usa para decifrar
telemetria no log, o que não foi portado.

## Navegação (grupos 5 e 6)
- **Início:** `05 56 55`. **Fim:** `05 56 AA` e depois `06 05 AA`.
- **Seta** (`navStep`): 14 TLVs (13 sem o nome da rua): manobra `05 02`, saída da rotatória `05 03` (255 se não
  houver), distância até a manobra `05 04`/`05 06`, chegada `05 08` ("HHMM"), distância restante `05 09`/`05 46`,
  tempo restante `05 0B` ("HHMMDD") e unidade `05 55`, rua `05 01`, marca de projeção `06 05`.
  Prova: `DashMessagesTest` com quadros do Java original.
- **Distância:** até 100 m arredonda de 10 em 10, depois de 50 em 50; até 999 em metros (unidade 48), acima em
  décimos de km (unidade 16), no máximo 65535; nunca negativa. Arredonda o km (1550 m vira 16), não trunca.
- **Marca de projeção `06 05`:** no Android acompanha o vídeo. **Este núcleo manda sempre desligada** (`AA`), como o
  iPhone validado, porque sem vídeo o painel espera imagem e dá tempo esgotado. Pendente de teste na moto
  (ver `paridade.md`).
- A seta é reenviada a cada 1 s: o painel a apaga se ficar sem notícia
  (`FachadaPontaAPontaTest › tick reenvia a seta atual...`).

## Eventos do painel (grupo 9)
Botões do guidão (`09 00`), com eco `06 80` para os códigos que o painel espera ver ecoados; sincronias
(`09 04` e `09 06`, em ordem inversa); `09 05`, `09 0A`, modo de tela (`09 07`) e POI (`09 03`). Provas:
`DashEventsTest`. Os pedidos de quadro-chave de vídeo não foram portados.

## Como gravar uma sessão real para virar teste
Anonimize antes: tire o SSID, o nome do aparelho e qualquer coordenada. Guarde os quadros em hex, um por linha, e
reproduza-os em `DashSession` com transporte e cripto falsos. Nunca commite o log bruto de um testador.
