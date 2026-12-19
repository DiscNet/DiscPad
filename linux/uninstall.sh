#!/usr/bin/env bash
set -euo pipefail
if [[ "$EUID" -ne 0 ]]; then echo "Execute: sudo bash linux/uninstall.sh"; exit 1; fi
rm -f /etc/udev/rules.d/70-discpad.rules /etc/modules-load.d/discpad.conf /usr/local/bin/discpad-receiver
udevadm control --reload-rules
udevadm trigger --subsystem-match=misc --sysname-match=uinput
echo "DiscPad removido. Encerre qualquer receptor em execução."
