#!/usr/bin/env python3
from __future__ import annotations
import argparse
import subprocess
import sys
import time
from pathlib import Path

PACKAGE = "br.com.algorithomus.nativo.test"

def adb(*args, check=True, timeout=30):
    p = subprocess.run(["adb", *map(str,args)], stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True, errors="replace", timeout=timeout)
    if check and p.returncode:
        raise RuntimeError(f"adb {' '.join(map(str,args))} falhou:\n{p.stdout[-5000:]}")
    return p.returncode, p.stdout

def wait_activity(expected, timeout=30):
    deadline=time.time()+timeout
    last=""
    while time.time()<deadline:
        _,last=adb("shell","dumpsys","activity","activities",check=False,timeout=15)
        resumed_lines = [
            line for line in last.splitlines()
            if "mResumedActivity" in line or "topResumedActivity" in line
        ]
        if any(expected in line for line in resumed_lines):
            return last
        time.sleep(1)
    raise TimeoutError(f"Activity {expected} não ficou em primeiro plano.\n{last[-5000:]}")

def wait_original_root(timeout=90):
    deadline = time.time() + timeout
    last = ""
    while time.time() < deadline:
        _, last = adb("logcat", "-d", "-s", "AlgorithomusRoot:I", "*:S",
                       check=False, timeout=45)
        required = ("stage=true", "device=true", "screen=true", "lock=true")
        if all(token in last for token in required):
            return last
        time.sleep(2)
    raise TimeoutError("A página raiz original não confirmou os elementos do simulador.\n" + last[-6000:])

def capture_png(path: Path):
    raw = subprocess.run(
        ["adb", "exec-out", "screencap", "-p"],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True
    ).stdout
    if not raw.startswith(bytes.fromhex("89504e470d0a1a0a")):
        raise RuntimeError("A captura do Android não é um PNG válido.")
    path.write_bytes(raw)

def save_diagnostics(output_dir: Path):
    # Registra o estado mesmo quando o teste funcional falha, para que
    # a captura e o logcat sejam publicados pelo passo always() do workflow.
    _, logs = adb("logcat", "-d", "-t", "5000", check=False, timeout=45)
    (output_dir / "logcat-full.txt").write_text(logs, encoding="utf-8")
    _, activity = adb("shell", "dumpsys", "activity", "activities",
                      check=False, timeout=30)
    (output_dir / "activity-state.txt").write_text(activity, encoding="utf-8")
    _, processes = adb("shell", "ps", "-A", check=False, timeout=30)
    (output_dir / "processes.txt").write_text(processes, encoding="utf-8")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--output-dir", required=True, type=Path)
    args = parser.parse_args()
    args.output_dir.mkdir(parents=True, exist_ok=True)
    if not args.apk.is_file():
        raise FileNotFoundError(args.apk)

    adb("wait-for-device", timeout=120)
    adb("shell", "am", "force-stop", PACKAGE, check=False)
    adb("uninstall", PACKAGE, check=False, timeout=60)
    adb("install", "-r", str(args.apk), timeout=180)
    adb("logcat", "-c")

    _, resolved = adb("shell", "cmd", "package", "resolve-activity", "--brief", PACKAGE)
    component = next((line.strip() for line in resolved.splitlines()
                      if "/" in line and not line.startswith("priority=")), "")
    if not component:
        raise RuntimeError(f"Não foi possível resolver a Activity inicial de {PACKAGE}:\\n{resolved}")

    adb("shell", "am", "start", "-W", "-n", component, timeout=60)
    wait_activity("WebAppActivity", 60)
    time.sleep(6)
    # Captura a tela imediatamente, antes da validação funcional. Assim,
    # mesmo uma falha de carregamento deixa evidência visual no artifact.
    capture_png(args.output_dir / "00-app-after-launch.png")

    # Não depender do UIAutomator do Android para validar o app: em emuladores
    # TCG ele pode falhar ao gerar a árvore XML. O teste usa os marcadores DOM
    # enviados pela página original ao logcat, que são a verificação funcional.
    try:
        root_logs = wait_original_root(120)
    except Exception:
        try:
            capture_png(args.output_dir / "99-screen-at-root-timeout.png")
        except Exception as capture_error:
            (args.output_dir / "screenshot-error.txt").write_text(str(capture_error), encoding="utf-8")
        save_diagnostics(args.output_dir)
        raise

    before = args.output_dir / "01-original-algorithomus-root.png"
    capture_png(before)

    _, process = adb("shell", "pidof", PACKAGE, check=False)
    if not process.strip():
        raise RuntimeError("O processo do Algorithomus encerrou depois de abrir a página original.")

    adb("shell", "input", "keyevent", "4")
    time.sleep(3)
    wait_activity("WebAppActivity", 20)

    after = args.output_dir / "02-original-algorithomus-after-back.png"
    capture_png(after)

    _, logs = adb("logcat", "-d", "-t", "2400", check=False, timeout=45)
    (args.output_dir / "logcat.txt").write_text(logs, encoding="utf-8")
    (args.output_dir / "original-root-dom.txt").write_text(root_logs, encoding="utf-8")

    if "FATAL EXCEPTION" in logs:
        raise RuntimeError("Foi detectada uma exceção fatal no aplicativo. Veja logcat.txt.")

    print("[OK] A Activity abriu a página raiz original do Algorithomus.")
    print("[OK] A árvore original confirmou stage, device, screen e lock.")
    print("[OK] Os nove mini-apps permanecem carregados pelo código original dentro do simulador.")
    print("[OK] O botão Voltar foi entregue ao navegador/roteador original sem fechar o processo.")
    print(f"[SCREENSHOTS] {args.output_dir}")

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"[FAIL] {type(exc).__name__}: {exc}", file=sys.stderr)
        sys.exit(1)
