#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
if [[ -n "${PREFIX:-}" ]] && command -v pkg >/dev/null; then
  exec bash ../termux/install.sh
fi
if [[ "$EUID" -ne 0 ]]; then
  echo "Execute: sudo bash linux/install.sh" >&2; exit 1
fi
command -v python3 >/dev/null || { echo "Instale python3 primeiro." >&2; exit 1; }
modprobe uinput
install -Dm644 70-discpad.rules /etc/udev/rules.d/70-discpad.rules
printf '%s\n' uinput > /etc/modules-load.d/discpad.conf
install -Dm755 receiver.py /usr/local/bin/discpad-receiver
udevadm control --reload-rules
udevadm trigger --subsystem-match=misc --sysname-match=uinput
echo "Instalado. Se necessário, saia e entre novamente na sessão gráfica."
echo "Inicie sem sudo: discpad-receiver"
