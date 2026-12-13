# Como contribuir

Obrigado por ajudar. Este é o núcleo de um app que anda em moto de verdade: um erro aqui pode virar uma
seta espelhada no painel de alguém. Por isso as regras abaixo são mais rígidas que o normal.

## 1. Termo do colaborador

Não há cessão de direitos: **você continua dono do que escreveu**. Ao enviar qualquer contribuição (código, teste,
texto, arte) você concorda que:

1. **Licença:** você concede a Evandro de Sousa Reis, titular principal do projeto, e a quem receber o projeto dele,
   uma licença perpétua, mundial, gratuita e irrevogável para usar, copiar, alterar, distribuir e sublicenciar a sua
   contribuição **sob a [Apache-2.0](LICENSE)**, inclusive em produtos comerciais e com interface fechada. Mudar a
   licença do projeto exige o consentimento por escrito dos colaboradores relevantes (veja `MAINTAINERS.md`).
2. **Originalidade:** o que você enviar é seu, ou de terceiros com licença compatível (avise qual). Vale o
   *Developer Certificate of Origin* ([texto em `DCO`](DCO)).
3. **Crédito:** seu nome entra na lista de colaboradores, se você quiser.
4. **Sem vínculo:** a colaboração é voluntária e sem remuneração.

Para registrar o aceite, todo commit leva a linha `Signed-off-by: Nome <e-mail>` e o primeiro PR traz a frase
**"Li e concordo com o termo de colaboração."**

```
git commit -s
```

O CI recusa PR com commit sem assinatura. **Use um e-mail que possa ficar público para sempre**
(o noreply do GitHub serve: `ID+usuario@users.noreply.github.com`), porque o histórico é público e permanente.

## 2. Antes de abrir o PR

```
./gradlew ktlintFormat check
```

- Tudo verde. Warning do compilador é erro.
- **Bug corrigido ganha teste** que falha sem a correção. O teste leva o nome do bug.
- Mudou **de propósito** um comportamento testado? Atualize o teste no mesmo commit e explique o porquê.
- Mexeu em protocolo, tabela de setas ou vetores dourados? Isso só vale se foi **testado na moto**; diga como no PR.
- Nome de teste entre crases **sem vírgula, parênteses, ponto nem dois-pontos**: o Kotlin/Native recusa e o job do macOS quebra.
- Não coloque dado pessoal em teste, log, fixture ou issue: posição real, SSID do painel, nome do aparelho,
  chave PIX, token, e-mail. Anonimize antes.

## 3. Regras de arquitetura

Valem sempre; o `ArchitectureTest` confere parte delas e quebra o build.

1. **Sem estado global mutável.** Nada de `object` com `var` nem `var` no topo do arquivo; o estado vive numa instância.
2. **Tempo e aleatoriedade só pelas portas** (`HeartClock`, `DashCrypto`). Nada de `System.currentTimeMillis`, `Random`.
3. **Nada de formatação que dependa do idioma do aparelho:** monte números e hex à mão (já houve bug assim com o PIX).
4. **Valores sempre na faixa:** distância nunca negativa, hora 0–23, minuto 0–59.
5. **Entrada ruim nunca lança:** pacote truncado ou JSON de lixo devolve vazio ou erro tipado.
6. **`protocol/` só enxerga `platform/`.** Protocolo não conhece navegação nem busca.
7. **API pública mínima e boa para o Swift:** o que não precisa ser público é `internal`. Sem `sealed`, `suspend`, `Flow`,
   `UInt`/`ULong` na API pública.
8. **Retorno velho não altera o estado:** resposta de uma rota ou conexão anterior é ignorada.

## 4. Commits

[Conventional Commits](https://www.conventionalcommits.org/pt-br/) em português: `tipo(escopo): descrição`.

- Tipos: `feat`, `fix`, `docs`, `chore`, `refactor`, `style`, `test`, `content`, `perf`.
- Descrição no presente, minúscula, sem ponto final, até 70 caracteres.
- **Um assunto por commit.** Corpo só quando o título não explica o porquê.

Exemplo: `fix(nav): seta de saída à direita vinha espelhada`.

## 5. Revisão

Dois olhos em cada PR que mexe em `protocol/` ou `nav/`. Quem quebrou o CI conserta. Dúvida sobre o protocolo do
painel: abra uma issue com o trecho de log **já anonimizado**.
