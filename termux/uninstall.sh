#!/usr/bin/env bash
set -euo pipefail
: "${PREFIX:?Execute no Termux}"
rm -f -- "$PREFIX/bin/discpad-receiver" "$PREFIX/lib/discpad/receiver.py"
rmdir "$PREFIX/lib/discpad" 2>/dev/null || true
echo "DiscPad removido."
