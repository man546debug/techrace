# TechRace Android V1

Primeira versão diagnóstica para Android, escrita em Kotlin.

## O que faz
- Detecta conversor USB-serial via USB OTG.
- Configura 19200 baud, 8N1.
- Envia quadro de leitura `F3 00 00 43 0A FD`.
- Exibe resposta bruta em hexadecimal.
- Tenta decodificar RPM, tempo de injeção, correção, MAP e lambda.
- Mantém temperatura como RAW nesta versão.
- Possui comandos de Programar Sonda/RPM e Programar MAP, ambos protegidos por confirmação.

## Hardware
Celular Android com USB OTG + conversor USB/serial compatível com a interface elétrica do TechRace.

**Atenção:** USB-serial TTL, RS-232 e outros níveis elétricos NÃO são intercambiáveis. Confirme o nível físico do cabo/interface TechRace antes de conectar diretamente ao celular/conversor.

## Como abrir
1. Abra a pasta no Android Studio.
2. Aguarde o Gradle baixar dependências.
3. Conecte um celular Android com depuração USB ativada.
4. Run > Run 'app'.

## Primeiro teste recomendado
Não use os botões de programação inicialmente.
1. Conecte USB.
2. Clique `Ler uma vez`.
3. Copie o conteúdo de `RX HEX`.
4. Compare os valores exibidos com o programa Windows.

A captura RX real permitirá fechar o enquadramento de resposta, temperatura, flags e demais bytes.
