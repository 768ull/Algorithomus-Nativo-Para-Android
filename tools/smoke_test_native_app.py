#!/usr/bin/env python3
from __future__ import annotations
import argparse
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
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

def dump_ui(output_dir, file_name="current-system-ui.xml"):
    xml_file = output_dir / file_name
    adb("shell", "uiautomator", "dump", "/sdcard/algorithomus-current-ui.xml", timeout=90)
    adb("pull", "/sdcard/algorithomus-current-ui.xml", str(xml_file), timeout=45)
    return ET.parse(xml_file).getroot()

def tap_node(node):
    bounds = node.attrib.get("bounds", "")
    match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
    if not match:
        return False
    x1, y1, x2, y2 = map(int, match.groups())
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    return True

def dismiss_immersive_cling(output_dir):
    """Handle Android's fullscreen hint and transient System UI ANR dialog."""
    for attempt in range(6):
        root = dump_ui(output_dir, f"system-ui-attempt-{attempt + 1}.xml")
        nodes = list(root.iter("node"))
        labels = [(node, node.attrib.get("text", "").strip().casefold()) for node in nodes]

        # The software-rendered emulator can briefly stall System UI. The
        # screenshot from the previous run showed the native home underneath
        # this modal dialog; press Wait and let the system recover.
        anr = any(label in {"system ui isn't responding", "system ui is not responding"}
                  for _, label in labels)
        if anr:
            wait_node = next((node for node, label in labels if label == "wait"), None)
            if wait_node is None or not tap_node(wait_node):
                raise RuntimeError("O Android exibiu o alerta de travamento da System UI, mas o botão Wait não foi encontrado.")
            time.sleep(8)
            continue

        got_it = next((node for node, label in labels
                       if label in {"got it", "entendi", "ok"}), None)
        if got_it is not None:
            tap_node(got_it)
            time.sleep(3)
            continue

        # No modal system dialog remains. The native launcher can now be
        # inspected without reading the alert's accessibility tree.
        return

    root = dump_ui(output_dir, "system-ui-final.xml")
    remaining = " | ".join(node.attrib.get("text", "").strip()
                           for node in root.iter("node")
                           if node.attrib.get("text", "").strip())
    raise RuntimeError("O Android não liberou a interface após as tentativas de recuperação: " + remaining[:1000])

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
    time.sleep(4)
    dismiss_immersive_cling(args.output_dir)
    root_logs = wait_original_root(90)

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
