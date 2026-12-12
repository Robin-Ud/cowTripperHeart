# Segurança

## Como relatar uma vulnerabilidade
Não abra uma issue pública. Use o relato privado de vulnerabilidades do GitHub (aba *Security* › *Report a vulnerability*) neste repositório. Se ele não estiver disponível, peça um canal privado na issue **sem** descrever a falha.

Respondemos em até 7 dias e combinamos o prazo de correção antes de qualquer divulgação.

## O que é sensível aqui
- **Handshake do painel** (RSA + chave de sessão AES): uma falha pode permitir controlar o painel de outra moto na mesma rede.
- **Vazamento em log ou fixture:** posição do usuário, SSID do painel, nome do aparelho. Todo log passa pela máscara do pacote `log/`.
- **Segredos:** este repositório nunca contém chaves, tokens, chave PIX nem e-mails pessoais. O CI roda gitleaks.

## Versões com correção
O núcleo está em beta (0.x): só a versão mais recente recebe correção.
