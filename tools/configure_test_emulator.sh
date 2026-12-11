#!/usr/bin/env bash
set -euo pipefail

AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
CONFIG="$AVD_HOME/test.avd/config.ini"

if [ ! -f "$CONFIG" ]; then
  echo "::error::Configuração do AVD não encontrada: $CONFIG"
  find "$AVD_HOME" -maxdepth 3 -name config.ini -print || true
  exit 1
fi

python3 - "$CONFIG" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
values = {
    # Render at one quarter of the previous 1080x1920 pixel count. The
    # virtual phone remains approximately 360x640 dp at 240 dpi.
    "hw.lcd.width": "540",
    "hw.lcd.height": "960",
    "hw.lcd.density": "240",
    # Smaller guest memory reduces host pressure during TCG emulation.
    "hw.ramSize": "2048",
    "vm.heapSize": "256",
    "hw.cpu.ncore": "2",
    "hw.audioInput": "no",
    "hw.audioOutput": "no",
    "hw.camera.back": "none",
    "hw.camera.front": "none",
}
lines = path.read_text(encoding="utf-8").splitlines()
for key, value in values.items():
    prefix = key + "="
    lines = [line for line in lines if not line.startswith(prefix)]
    lines.append(prefix + value)
path.write_text("\\n".join(lines) + "\\n", encoding="utf-8")
print("AVD otimizado:", ", ".join(f"{k}={v}" for k, v in values.items()))
PY
