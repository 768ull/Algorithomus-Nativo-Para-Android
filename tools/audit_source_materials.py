#!/usr/bin/env python3
from __future__ import annotations
import argparse, collections, hashlib, json, re, subprocess, urllib.request, zipfile
from email import policy
from email.parser import BytesParser
from pathlib import Path, PurePosixPath

def run(cmd, timeout=900):
    try:
        p=subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                         text=True, errors="replace", timeout=timeout)
        return p.returncode, p.stdout
    except Exception as exc:
        return 127, f"{type(exc).__name__}: {exc}"

def sha256(path):
    h=hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda:f.read(1024*1024),b""): h.update(block)
    return h.hexdigest()

def ext(path):
    return PurePosixPath(path.lower()).suffix or "[sem extensão]"

def add(report,title,lines):
    report.extend(["\n"+"="*88+"\n"+title+"\n"+"="*88+"\n"])
    report.extend(lines); report.append("\n")

def safe_extract(z,root):
    root=root.resolve()
    for info in z.infolist():
        p=PurePosixPath(info.filename)
        if p.is_absolute() or ".." in p.parts:
            raise ValueError(f"Caminho ZIP inseguro: {info.filename}")
        target=(root/Path(*p.parts)).resolve()
        if root not in target.parents and target != root:
            raise ValueError(f"Caminho ZIP fora da pasta: {info.filename}")
    z.extractall(root)

def inspect_zip(path,out,report):
    lines=[]
    try:
        with zipfile.ZipFile(path) as z:
            infos=z.infolist()
            counts=collections.Counter(ext(x.filename) for x in infos)
            total=sum(x.file_size for x in infos)
            compressed=sum(x.compress_size for x in infos)
            lines += [f"Entradas: {len(infos)}",f"Não compactado declarado: {total} bytes",
                      f"Compactado declarado: {compressed} bytes",
                      "Extensões: "+json.dumps(counts.most_common(),ensure_ascii=False),
                      "Lista completa:"]
            for item in infos:
                lines.append(f"{item.file_size:>12} | {item.compress_size:>12} | {item.filename}")
            bad=z.testzip()
            lines.append("CRC: "+("OK" if bad is None else "FALHA: "+bad))
            if total <= 4*1024*1024*1024:
                target=out/"archives"/path.stem
                target.mkdir(parents=True,exist_ok=True)
                safe_extract(z,target)
                for info in infos:
                    if ext(info.filename) in {".html",".htm"} and info.file_size < 8_000_000:
                        text=z.read(info.filename).decode("utf-8",errors="replace")
                        refs=re.findall(r"""(?:src|href)=["']([^"']+)["']""",text,flags=re.I)
                        lines.append(f"HTML {info.filename}: referências={len(refs)}")
                        lines.extend("  REF "+ref for ref in refs[:100])
            else:
                lines.append("Extração ignorada: limite de segurança de 4 GiB excedido.")
    except Exception as exc:
        lines.append(f"ERRO ZIP: {type(exc).__name__}: {exc}")
    add(report,"ZIP: "+path.name,lines)

def inspect_mhtml(path,out,report):
    lines=[]
    try:
        msg=BytesParser(policy=policy.default).parsebytes(path.read_bytes())
        parts=list(msg.walk())
        lines += [f"Tipo raiz: {msg.get_content_type()}",f"Partes MIME: {len(parts)}"]
        for i,part in enumerate(parts):
            if part.is_multipart(): continue
            payload=part.get_payload(decode=True) or b""
            location=part.get("Content-Location","")
            cid=part.get("Content-ID","")
            ctype=part.get_content_type()
            lines.append(f"{i:03d} | {ctype:30} | {len(payload):>10} bytes | {location or cid}")
            if ctype=="text/html":
                target=out/"mhtml"/f"part-{i:03d}.html"
                target.parent.mkdir(parents=True,exist_ok=True)
                target.write_bytes(payload)
    except Exception as exc:
        lines.append(f"ERRO MHTML: {type(exc).__name__}: {exc}")
    add(report,"MHTML: "+path.name,lines)

def inspect_pdf(path,report):
    rc,info=run(["pdfinfo",str(path)],60)
    add(report,"PDF — metadados estruturais: "+path.name,[f"pdfinfo exit={rc}",info])

def inspect_apk(path,report):
    lines=[]
    try:
        with zipfile.ZipFile(path) as z:
            infos=z.infolist()
            lines.append(f"ZIP/APK válido: sim; entradas={len(infos)}")
            lines.extend(f"{i.file_size:>12} bytes | {i.filename}" for i in infos)
            manifest=z.read("AndroidManifest.xml") if "AndroidManifest.xml" in z.namelist() else b""
            lines.append(f"AndroidManifest.xml: {len(manifest)} bytes; início={manifest[:24].hex()}")
    except Exception as exc:
        lines.append(f"ZIP/APK inválido: {type(exc).__name__}: {exc}")
    for cmd in (["aapt","dump","badging",str(path)],["apkanalyzer","manifest","print",str(path)]):
        rc,out=run(cmd,90)
        lines.append(f"$ {' '.join(cmd[:3])} exit={rc}\n{out[:16000]}")
        if rc==0: break
    add(report,"APK: "+path.name,lines)

def inspect_gsi(path,out,report):
    lines=[]
    rc,listing=run(["xz","--robot","--list","--verbose",str(path)],120)
    lines += [f"xz-list exit={rc}",listing]
    raw=out/"system-quack.img"
    try:
        with raw.open("wb") as stream:
            proc=subprocess.run(["xz","-dc",str(path)],stdout=stream,stderr=subprocess.PIPE,
                                timeout=1800,check=False)
        lines.append(f"Descompactação xz exit={proc.returncode}; {proc.stderr.decode(errors='replace')[:1000]}")
        if proc.returncode==0:
            lines.append(f"Imagem descompactada: {raw.stat().st_size} bytes")
            frc,file_info=run(["file",str(raw)],60)
            lines.append(f"file exit={frc}: {file_info}")
            header=raw.read_bytes()[:64]
            lines.append("Header: "+header.hex())
            image=raw
            if header[:4]==bytes.fromhex("3aff26ed"):
                target=out/"system-quack.raw.img"
                src,info=run(["simg2img",str(raw),str(target)],1800)
                lines.append(f"simg2img exit={src}: {info[:2000]}")
                if src==0: image=target
            for probe in (
                ["debugfs","-R","ls -p /",str(image)],
                ["debugfs","-R","ls -p /app",str(image)],
                ["debugfs","-R","ls -p /priv-app",str(image)],
                ["debugfs","-R","ls -p /framework",str(image)],
                ["debugfs","-R","cat /build.prop",str(image)],
                ["debugfs","-R","cat /system/build.prop",str(image)]
            ):
                prc,pout=run(probe,120)
                lines.append(f"$ {' '.join(probe)} [exit={prc}]\n{pout[:14000]}")
    except Exception as exc:
        lines.append(f"ERRO GSI: {type(exc).__name__}: {exc}")
    add(report,"GSI Android 10: "+path.name,lines)

def probe_server(report):
    url="https://algorithomus.com.br/"
    lines=[]
    try:
        req=urllib.request.Request(url,headers={"User-Agent":"Algorithomus-Native-Audit/1.0"})
        with urllib.request.urlopen(req,timeout=20) as r:
            lines=[f"URL: {url}",f"URL final: {r.geturl()}",f"HTTP: {r.status}",
                   f"Content-Type: {r.headers.get('Content-Type')}",
                   f"Content-Length: {r.headers.get('Content-Length')}",
                   f"Primeiros bytes: {len(r.read(4096))}"]
    except Exception as exc:
        lines=[f"Falha ao consultar {url}: {type(exc).__name__}: {exc}"]
    add(report,"Servidor oficial",lines)

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--repo",type=Path,required=True)
    p.add_argument("--release-dir",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    a.output.mkdir(parents=True,exist_ok=True)
    report=["AUDITORIA DOS MATERIAIS DO ALGorithOMUS NATIVO PARA ANDROID\n",
            f"Checkout: {a.repo}\n","A imagem GSI é inspecionada em leitura; não é modificada nem instalada.\n"]
    rc,tracked=run(["git","-C",str(a.repo),"ls-files","-s"])
    add(report,"Arquivos versionados",[f"git ls-files exit={rc}",tracked])
    inventory=[]
    for f in sorted(a.repo.rglob("*")):
        if f.is_file() and ".git" not in f.parts and "audit-artifact" not in f.parts:
            try: inventory.append({"path":f.relative_to(a.repo).as_posix(),"bytes":f.stat().st_size,
                                   "sha256":sha256(f),"extension":ext(f.name)})
            except Exception: pass
    add(report,"Inventário físico de todos os arquivos do checkout",
        [json.dumps(x,ensure_ascii=False) for x in inventory])

    main_html=a.repo/"text 1.txt"
    if main_html.exists():
        text=main_html.read_text("utf-8",errors="replace")
        title=re.search(r"<title[^>]*>(.*?)</title>",text,re.I|re.S)
        scripts=re.findall(r'<script[^>]+src=["\']([^"\']+)',text,re.I)
        styles=re.findall(r'<link[^>]+href=["\']([^"\']+\.css[^"\']*)',text,re.I)
        ids=re.findall(r'\bid=["\']([^"\']+)',text,re.I)
        lines=[f"Título: {title.group(1).strip() if title else '(sem título)'}",
               f"HTML bytes: {len(text.encode())}",f"Scripts externos: {len(scripts)}",
               *["JS "+x for x in scripts],f"Folhas CSS: {len(styles)}",
               *["CSS "+x for x in styles],f"IDs DOM: {len(ids)}",
               *["ID "+x for x in ids],
               "Hosts absolutos: "+", ".join(sorted(set(re.findall(r"https?://([^/'\"?#]+)",text))))]
        add(report,"HTML principal text 1.txt",lines)
    off=a.repo/"text.txt"
    if off.exists(): add(report,"Página de fallback text.txt",[off.read_text("utf-8",errors="replace")])

    mhtml=a.repo/"Algorithomus — O final.html"
    if mhtml.exists(): inspect_mhtml(mhtml,a.output,report)
    for f in a.repo.glob("*.pdf"): inspect_pdf(f,report)
    for f in a.repo.glob("*.apk"): inspect_apk(f,report)

    release_files=[f for f in a.release_dir.rglob("*") if f.is_file()]
    hashes=collections.defaultdict(list)
    for f in release_files: hashes[sha256(f)].append(f.name)
    lines=[f"{f.stat().st_size:>14} bytes | sha256={sha256(f)} | {f.name}" for f in sorted(release_files)]
    for digest,names in hashes.items():
        if len(names)>1: lines.append(f"DUPLICADOS EXATOS {digest}: {', '.join(names)}")
    add(report,"Assets da release Algorithomus",lines)

    for f in release_files:
        if f.suffix.lower()==".zip": inspect_zip(f,a.output,report)
        elif f.suffix.lower()==".apk": inspect_apk(f,report)
        elif f.name.endswith(".img.xz"): inspect_gsi(f,a.output,report)
    probe_server(report)

    txt="".join(report)
    (a.output/"AUDITORIA.txt").write_text(txt,encoding="utf-8")
    (a.output/"AUDITORIA.json").write_text(json.dumps({
        "repo_files":inventory,
        "release_assets":[{"name":f.name,"bytes":f.stat().st_size,
                           "sha256":sha256(f),"extension":ext(f.name)} for f in release_files]
    },ensure_ascii=False,indent=2),encoding="utf-8")
    print(txt)
    print(f"[OK] Relatório: {a.output}")

if __name__=="__main__": main()
