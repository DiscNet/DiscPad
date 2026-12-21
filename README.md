# DiscPad

Transforme um celular Android em um controle de jogos para Linux ou outro Android.

**Versão 0.4.0 (prévia de desenvolvimento)** · [APK e releases](https://github.com/DiscNet/DiscPad/releases) · [Compilações](https://github.com/DiscNet/DiscPad/actions)

## Recursos

- Aplicativo Android nativo em Java, sem WebView e sem dependências de UI.
- Layout em paisagem: dois analógicos, direcionais com diagonais, quatro botões de ação, L1/R1, L2/R2, SHARE, OPTIONS, HOME, L3/R3 e botão auxiliar.
- Multitoque, analógicos com origem no toque, zona morta radial e retorno automático.
- Touchpad central para mover o mouse, toque para clicar e dois dedos para clique direito; botões para arrastar e clicar. Mouse virtual separado do gamepad.
- 60 atualizações por segundo por TCP, com desafio HMAC para pareamento e watchdog de 750 ms no receptor.
- Controle virtual Linux via /dev/uinput, sem servidor de Windows ou Wine.
- Wi-Fi local, compartilhamento de rede USB (tethering) e USB direto via ADB Reverse no Linux.
- Receiver no Android/Termux com mapeamento de gamepad Android, em dispositivos com acesso autorizado ao uinput.
- Bluetooth HID: controle e mouse nativos em aparelhos Android 9+ que disponibilizem o perfil HID Device, sem instalar receptor no segundo celular.

O DiscPad cria um gamepad genérico Linux no padrão evdev. Ele não se apresenta como um DualShock 4 de hardware: touchpad HID com coordenadas absolutas, giroscópio, vibração e USB HID direto ainda não foram implementados. Os gatilhos são digitais por padrão no Linux para evitar mapeamento incorreto dos eixos de analógico. Se o jogo exigir gatilhos como eixos, use `--analog-triggers`. Use `--no-mouse` se não desejar o mouse virtual. A compatibilidade com jogos depende de SDL/Steam Input e do suporte a gamepads.

## Atualizar de uma versão anterior

Encerre o receptor antigo (Ctrl+C). Na pasta DiscPad existente:

```bash
git pull
sudo bash linux/install.sh
discpad-receiver
```

Instale o novo APK 0.4.0. Se o Android informar conflito de assinatura, desinstale a versão anterior e instale a nova. Reconfigure o controle no jogo/Steam Input caso ele tenha memorizado os antigos eixos de gatilho; o novo receptor expõe quatro eixos de analógico, direcionais e gatilhos digitais. O protocolo DP02 continua compatível com a versão 0.2.0; para a configuração automática do USB, atualize o receptor.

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

## Receber comandos em outro Android

### Opção 1 — Bluetooth HID (sem root e sem Termux)

Use o APK 0.4.0 no celular que será o **controle** (Android 9 ou superior com suporte ao perfil Bluetooth HID Device). O outro aparelho será o **receptor**, usando o Bluetooth nativo do Android.

1. No aparelho controle, abra o DiscPad e selecione **Bluetooth HID (sem receiver)**.
2. Autorize o Bluetooth e a visibilidade temporária quando o sistema pedir. Mantenha o DiscPad aberto.
3. No Android receptor, abra as configurações Bluetooth, procure o aparelho controle e confirme o pareamento nos dois.
4. Se não conectar automaticamente, toque em **Selecionar aparelho pareado** no DiscPad e escolha o receptor.
5. Quando a interface de controle aparecer, abra um jogo que aceite gamepads externos no receptor.

O perfil Bluetooth apresenta um controle genérico e um mouse, não um DualShock oficial. Alguns fabricantes desabilitam HID Device no celular transmissor; nesse caso o app exibe erro. O modo Bluetooth é independente de Wi-Fi, USB e Termux. O controle não injeta toques em jogos que não aceitam controles externos. A compatibilidade deve ser validada em cada aparelho/jogo. Ao sair do DiscPad os comandos são neutralizados e a conexão é encerrada.

### Opção 2 — Termux (rede local)

No Android receptor, instale o Termux e execute:

```bash
pkg update
pkg install git python
git clone https://github.com/DiscNet/DiscPad.git
cd DiscPad
bash termux/install.sh
discpad-receiver
```

Se o repositório já existir, use `git pull` dentro dele antes de executar o instalador novamente, sem sudo. O instalador usa o prefixo do Termux e não altera udev, módulos do kernel nem permissões do Android. O receiver procura tanto `/dev/uinput` quanto `/dev/input/uinput` e usa mapeamento Android (X/Y, Z/RZ, gatilhos e direcional). O aparelho transmissor usa o mesmo APK e o mesmo pareamento Wi-Fi do Linux, com IP do receptor, porta e código de 16 caracteres. Se não aparecer IP no terminal, consulte os detalhes da rede Wi-Fi do receptor; em conexão por hotspot use o endereço da interface correspondente.

**Importante:** um Termux comum normalmente não tem autorização para criar dispositivos virtuais de entrada. O comando acima só controla jogos quando o sistema já permite uinput ao processo. Não é suficiente instalar Python, usar PRoot ou receber pacotes. Se uinput estiver indisponível, o modo Bluetooth HID é a alternativa para jogos compatíveis. Para verificar o transporte sem gerar entradas no Android:

```bash
discpad-receiver --dry-run
```

O modo de teste mostra os estados dos botões e dos eixos enviados pelo outro aparelho, mas não controla jogos. Pode-se testar com ambos na mesma rede ou em um hotspot local, sem internet. O USB direto do receiver continua restrito ao Linux; no Android use rede ou Bluetooth.

Desinstalar somente o receiver: `bash termux/uninstall.sh`.

## Conectar o Android

1. Baixe a versão de teste do APK na página de [releases](https://github.com/DiscNet/DiscPad/releases).
2. Instale o APK no seu Android (Android 6.0 ou mais recente).
3. Abra o receptor no Linux; ele mostra os endereços IP, a porta e um código de pareamento de 16 caracteres.
4. Conecte o PC e o telefone à mesma rede local. Se houver firewall, permita a porta TCP 27182 apenas na rede local.
5. Abra o DiscPad, digite as informações e toque em **Conectar**.
6. O dispositivo **DiscPad Virtual Gamepad** permanece disponível enquanto o receptor roda. Abra o jogo ou configure a entrada genérica no Steam Input.

### USB direto (novo)

Funciona sem roteador, sem Wi-Fi e sem dados móveis, pela conexão física ADB. Não exige root. Instale o ADB uma vez no CachyOS/Arch:

```bash
sudo pacman -S android-tools
```

1. No Android, habilite as opções do desenvolvedor e a depuração USB. Use um cabo de dados e autorize apenas seu próprio PC quando o Android pedir.
2. Encerre o receiver antigo (Ctrl+C), atualize o repositório com `git pull` e rode `sudo bash linux/install.sh`.
3. Execute `discpad-receiver --usb` sem sudo. O receptor escuta somente em 127.0.0.1, configura o ADB Reverse automaticamente e mostra o código de pareamento. Conecte apenas um celular via USB.
4. No app 0.3.0 ou posterior selecione **USB direto**, digite o código e toque em Conectar. Não é necessário IP. A porta padrão é 27182.
5. Se o cabo desconectar, o receptor solta os comandos e reconfigura o túnel quando o mesmo celular volta. No app, toque novamente em Conectar. O código permanece na memória enquanto o aplicativo estiver aberto.

Se o ADB indicar falta de permissão, verifique as regras udev do pacote android-udev (se necessário instale-o com o pacman) e reconecte o celular. Para outra porta use `discpad-receiver --usb --port 27183` e informe a mesma porta no app. O modo USB direto não é um dispositivo HID USB: usa ADB como transporte e uinput no Linux. Desative a depuração USB quando não estiver usando.

### USB por compartilhamento de rede (sem ADB)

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
linux/         receptor compartilhado e instalador Linux
termux/        instalador e desinstalador para Android
tests/         testes de transporte e mapeamento
.github/       CI e publicação do APK
```

## Protocolo DP01 / DP02

TCP, porta 27182 por padrão. Um único celular por receptor.

1. O servidor envia 20 bytes: ASCII DP01 + nonce aleatório de 16 bytes.
2. O cliente DP01 responde HMAC-SHA256 desses 20 bytes. O cliente DP02 troca o prefixo para DP02 antes de calcular o HMAC; o servidor verifica ambos. A chave é o código de pareamento (ASCII minúsculo).
3. Servidor responde 0x01 (aceito) ou 0x00 (recusado).
4. O pacote legado DP01 tem 14 bytes big-endian: mask u32, LX/LY/RX/RY i16, LT/RT u8. Mask bits 0–11: south/east/west/north/L1/R1/share/options/L3/R3/home/aux. Bits 12–15: cima/baixo/esquerda/direita. Valores dos eixos: -32767 a 32767; gatilhos 0 a 255.
5. DP02 acrescenta 7 bytes: deslocamento relativo de mouse X/Y i16, botões de mouse u8 (bits 0 e 1), cliques pendentes esquerdo/direito u8. Total: 21 bytes. O deslocamento e os cliques são consumidos uma vez; os botões são estados de retenção.
6. A cada 30 pacotes, o servidor confirma com 0x02. Sem receber um pacote completo por 750 ms, encerra a conexão e neutraliza o controle.

O código é aleatório a cada inicialização e não é transmitido diretamente. O HMAC autentica o pareamento; os estados seguintes não são criptografados. Use somente em rede local confiável e não exponha a porta à Internet.

## Próximos passos

Validação em dispositivos Android reais (incluindo Bluetooth HID e uinput autorizado) e no kernel do CachyOS, mapeamentos Steam/SDL, descoberta local, perfis de layout, sensibilidade configurável, giroscópio, vibração e gatilhos analógicos.
