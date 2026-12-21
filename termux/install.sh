#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
if [[ -z "${PREFIX:-}" || ! -d "$PREFIX/bin" ]] || ! command -v pkg >/dev/null; then
  echo "Execute este instalador no Termux nativo (não em uma distribuição PRoot)." >&2
  exit 1
fi
if ! command -v python3 >/dev/null; then
  pkg install -y python
fi
install -Dm644 ../linux/receiver.py "$PREFIX/lib/discpad/receiver.py"
# Resolve o Python com o PATH do próprio Termux, sem depender de /usr/bin.
cat > "$PREFIX/bin/discpad-receiver" <<'LAUNCHER'
#!/data/data/com.termux/files/usr/bin/bash
exec python3 "${PREFIX:?}/lib/discpad/receiver.py" --android "$@"
LAUNCHER
# Use o caminho real do bash da instalação, inclusive variantes do Termux.
sed -i "1c#!$(command -v bash)" "$PREFIX/bin/discpad-receiver"
chmod 755 "$PREFIX/bin/discpad-receiver"
echo "DiscPad instalado: discpad-receiver"
echo "Para testar a conexão sem dispositivo virtual: discpad-receiver --dry-run"
