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

def dismiss_immersive_cling(output_dir):
    """Dismiss Android's first-use immersive-mode prompt before inspecting app UI."""
    xml_file = output_dir / "initial-system-ui.xml"
    for _ in range(5):
        adb("shell", "uiautomator", "dump", "/sdcard/algorithomus-initial-ui.xml", timeout=60)
        adb("pull", "/sdcard/algorithomus-initial-ui.xml", str(xml_file))
        root = ET.parse(xml_file).getroot()
        for node in root.iter("node"):
            label = node.attrib.get("text", "").strip().casefold()
            if label in {"got it", "entendi", "ok"}:
                bounds = node.attrib.get("bounds", "")
                match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
                if match:
                    x1, y1, x2, y2 = map(int, match.groups())
                    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
                    time.sleep(2)
                    return
        # No immersive first-use prompt is present; do not tap arbitrary UI.
        time.sleep(1)
        return

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--apk",required=True,type=Path)
    parser.add_argument("--output-dir",required=True,type=Path)
    args=parser.parse_args()
    args.output_dir.mkdir(parents=True,exist_ok=True)
    if not args.apk.is_file(): raise FileNotFoundError(args.apk)

    adb("wait-for-device",timeout=120)
    adb("shell","am","force-stop",PACKAGE,check=False)
    # Remove any previous test build before installing the fresh APK. This
    # avoids stale package/signature conflicts on reused emulator images.
    adb("uninstall",PACKAGE,check=False,timeout=60)
    adb("install","-r",str(args.apk),timeout=180)
    adb("logcat","-c")
    # The APK applicationId is intentionally different from the Android namespace.
    # Resolve and launch the declared launcher Activity instead of assuming
    # that the Activity class lives under the applicationId.
    _, resolved = adb("shell", "cmd", "package", "resolve-activity", "--brief", PACKAGE)
    component = next((line.strip() for line in resolved.splitlines()
                      if "/" in line and not line.startswith("priority=")), "")
    if not component:
        raise RuntimeError(f"Não foi possível resolver a Activity inicial de {PACKAGE}:\\n{resolved}")
    adb("shell", "am", "start", "-W", "-n", component, timeout=60)
    wait_activity("MainActivity",40)
    time.sleep(3)
    dismiss_immersive_cling(args.output_dir)

    before=args.output_dir/"01-native-home.png"
    # Run subprocess in binary mode for the actual screenshot.
    raw=subprocess.run(["adb","exec-out","screencap","-p"],stdout=subprocess.PIPE,stderr=subprocess.PIPE,check=True).stdout
    if not raw.startswith(b"\x89PNG\r\n\x1a\n"): raise RuntimeError("A captura inicial não é PNG.")
    before.write_bytes(raw)

    xml_path="/sdcard/algorithomus-window.xml"
    adb("shell","uiautomator","dump",xml_path,timeout=60)
    adb("pull",xml_path,str(args.output_dir/"hierarchy.xml"))
    root=ET.parse(args.output_dir/"hierarchy.xml").getroot()
    bounds=None
    for node in root.iter("node"):
        label = node.attrib.get("text", "").strip().casefold()
        description = node.attrib.get("content-desc", "").strip().casefold()
        if label == "calculadora" or description == "calculadora":
            bounds = node.attrib.get("bounds")
            if bounds:
                break
    if not bounds:
        hierarchy=(args.output_dir/"hierarchy.xml").read_text(encoding="utf-8",errors="replace")
        raise RuntimeError("Não encontrei o item Calculadora na tela inicial.\n"+hierarchy[:8000])
    match=re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",bounds)
    if not match: raise RuntimeError(f"Bounds inválidos: {bounds}")
    x1,y1,x2,y2=map(int,match.groups())
    adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
    wait_activity("WebAppActivity",45)
    time.sleep(10)

    _,process=adb("shell","pidof",PACKAGE,check=False)
    if not process.strip():
        raise RuntimeError("O processo do aplicativo morreu após abrir o WebApp.")
    webshot=args.output_dir/"02-calculadora-webapp.png"
    raw=subprocess.run(["adb","exec-out","screencap","-p"],stdout=subprocess.PIPE,stderr=subprocess.PIPE,check=True).stdout
    if not raw.startswith(b"\x89PNG\r\n\x1a\n"): raise RuntimeError("A captura do WebApp não é PNG.")
    webshot.write_bytes(raw)

    _,logs=adb("logcat","-d","-t","1600",check=False,timeout=45)
    (args.output_dir/"logcat.txt").write_text(logs,encoding="utf-8")
    if "FATAL EXCEPTION" in logs or "Process: "+PACKAGE in logs and "AndroidRuntime" in logs and "FATAL" in logs:
        raise RuntimeError("Foi detectada exceção fatal ao entrar no WebApp. Veja logcat.txt.")

    adb("shell","input","keyevent","4")
    wait_activity("MainActivity",30)
    time.sleep(2)
    raw=subprocess.run(["adb","exec-out","screencap","-p"],stdout=subprocess.PIPE,stderr=subprocess.PIPE,check=True).stdout
    (args.output_dir/"03-return-to-native-home.png").write_bytes(raw)
    print("[OK] MainActivity abriu.")
    print("[OK] Calculadora abriu em WebAppActivity sem encerrar o processo.")
    print("[OK] O botão Voltar retornou ao shell nativo.")
    print(f"[SCREENSHOTS] {args.output_dir}")

if __name__=="__main__":
    try: main()
    except Exception as exc:
        print(f"[FAIL] {type(exc).__name__}: {exc}",file=sys.stderr)
        sys.exit(1)
