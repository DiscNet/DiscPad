# DiscPad

Transforme um celular Android em um controle de jogos nativo para Linux.

**Versão 0.1.0 (prévia de desenvolvimento)** · [APK e releases](https://github.com/DiscNet/DiscPad/releases) · [Compilações](https://github.com/DiscNet/DiscPad/actions)

## Recursos

- Aplicativo Android nativo em Java, sem WebView e sem dependências de UI.
- Layout em paisagem: dois analógicos, direcionais com diagonais, quatro botões de ação, L1/R1, L2/R2, SHARE, OPTIONS, HOME, L3/R3 e botão auxiliar.
- Multitoque, zona morta radial e retorno automático dos analógicos.
- 60 atualizações por segundo por TCP, com desafio HMAC para pareamento e watchdog de 750 ms no receptor.
- Controle virtual Linux via /dev/uinput, sem servidor de Windows ou Wine.
- Wi-Fi local ou compartilhamento de rede USB (tethering).

O DiscPad cria um gamepad genérico Linux no padrão evdev. Ele não se apresenta como um DualShock 4 de hardware: touchpad com coordenadas, giroscópio, vibração, Bluetooth HID e USB HID direto ainda não foram implementados. Os gatilhos são digitais no aplicativo (0% ou 100%, enviados como eixos). A compatibilidade com jogos depende de SDL/Steam Input e do suporte a gamepads.

## Instalar no CachyOS / Arch Linux

Requisitos: Python 3, kernel Linux com uinput e sessão gráfica local com udev/logind.

```bash
git clone https://github.com/DiscNet/DiscPad.git
cd DiscPad
sudo bash linux/install.sh
discpad-receiver
```

Caso receba erro de permissão em /dev/uinput, saia e entre novamente na sessão gráfica após instalar. O instalador carrega o módulo uinput, permite acesso ao dispositivo para a sessão local ativa por meio de uma regra udev e instala o receptor em /usr/local/bin. Esse dispositivo permite criar entradas virtuais no sistema; não use permissões globais como chmod 666. O receptor normalmente não precisa de sudo.

Para testar o transporte sem criar um dispositivo virtual:

```bash
python3 linux/receiver.py --dry-run
```

## Conectar o Android

1. Baixe a versão de teste do APK na página de [releases](https://github.com/DiscNet/DiscPad/releases).
2. Instale o APK no seu Android (Android 6.0 ou mais recente).
3. Abra o receptor no Linux; ele mostra os endereços IP, a porta e um código de pareamento de 16 caracteres.
4. Conecte o PC e o telefone à mesma rede local. Se houver firewall, permita a porta TCP 27182 apenas na rede local.
5. Abra o DiscPad, digite as informações e toque em **Conectar**.
6. O dispositivo **DiscPad Virtual Gamepad** permanece disponível enquanto o receptor roda. Abra o jogo ou configure a entrada genérica no Steam Input.

### USB

O compartilhamento de rede USB do Android cria uma interface de rede no Linux (não é emulação HID USB direta). Conecte um cabo de dados, ative o compartilhamento USB nas configurações do Android e use o IP da nova interface exibida pelo receptor. Não precisa de depuração USB, root no celular nem acesso à Internet.

## Testar no Linux

```bash
# Ver dispositivos reconhecidos:
grep -A 7 "DiscPad Virtual Gamepad" /proc/bus/input/devices

# Testar botões/eixos (instale evtest previamente):
evtest

# Testes automatizados, sem necessidade do dispositivo uinput:
python3 -m unittest discover -s tests -v
```

Para usar outro IP ou porta:
```bash
discpad-receiver --bind 192.168.1.10 --port 27182
```

Desinstalação: `sudo bash linux/uninstall.sh`.

## Build do APK

Requisitos para build local: JDK 17, Gradle 8.9, Android SDK API 35 e Build Tools 35.0.0 configurados no ANDROID_HOME.

```bash
cd android
gradle :app:assembleDebug
```

Saída: `android/app/build/outputs/apk/debug/app-debug.apk`.

A integração do GitHub Actions testa o receptor, compila e verifica a assinatura do APK e publica uma pré-release com a soma SHA-256 quando o build da branch main termina. O APK é assinado com uma chave de debug do ambiente de build; a chave pode mudar entre builds, portanto esta prévia ainda não garante atualização direta sobre instalações antigas.

## Estrutura

```
android/       aplicativo Android nativo
linux/         receptor e instalador Linux
tests/         testes de transporte e mapeamento
.github/       CI e publicação do APK
```

## Protocolo DP01

TCP, porta 27182 por padrão. Um único celular por receptor.

1. O servidor envia 20 bytes: ASCII DP01 + nonce aleatório de 16 bytes.
2. O cliente responde HMAC-SHA256 desses 20 bytes, usando o código de pareamento (ASCII minúsculo) como chave.
3. Servidor responde 0x01 (aceito) ou 0x00 (recusado).
4. Cada pacote de estado tem 14 bytes big-endian: mask u32, LX/LY/RX/RY i16, LT/RT u8. Mask bits 0–11: south/east/west/north/L1/R1/share/options/L3/R3/home/aux. Bits 12–15: cima/baixo/esquerda/direita. Valores dos eixos: -32767 a 32767; gatilhos 0 a 255.
5. A cada 30 pacotes, o servidor confirma com 0x02. Sem receber um pacote completo por 750 ms, encerra a conexão e neutraliza o controle.

O código é aleatório a cada inicialização e não é transmitido diretamente. O HMAC autentica o pareamento; os estados seguintes não são criptografados. Use somente em rede local confiável e não exponha a porta à Internet.

## Próximos passos

Validação em dispositivos Android reais e no kernel do CachyOS, mapeamentos Steam/SDL, descoberta local, perfis de layout, sensibilidade configurável, giroscópio, vibração e gatilhos analógicos.
