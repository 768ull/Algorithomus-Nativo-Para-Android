#!/usr/bin/env python3
from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import shutil
import urllib.error
import urllib.request
import zipfile
from pathlib import Path, PurePosixPath

APPS = {
    "calculadora": "apps/calculadora/?v=2",
    "configuracoes": "apps/configuracoes/?v=10",
    "mensagens": "apps/mensagens/?v=12",
    "y": "apps/y/?v=5",
    "galeria": "apps/galeria/?v=9",
    "telefone": "apps/telefone/?v=2",
    "tetris": "apps/tetris/?v=2",
    "cobrinha": "apps/cobrinha/?v=2",
    "sem-nome": "apps/sem-nome/?v=5",
}
ORIGIN = "https://algorithomus.com.br/"

def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()

def safe_extract_site(archive: zipfile.ZipFile, destination: Path) -> int:
    prefix = "assets/site/"
    names = [entry for entry in archive.infolist() if entry.filename.startswith(prefix)]
    if not names:
        raise RuntimeError("O pacote New.Folder.zip não contém assets/site.")
    base = destination.resolve()
    count = 0
    for entry in names:
        rel = PurePosixPath(entry.filename[len(prefix):])
        # ZIPs commonly contain an explicit empty root-directory entry such as
        # "assets/site/". It is safe and must not be confused with a traversal.
        if not rel.parts:
            if entry.is_dir():
                continue
            raise RuntimeError(f"Caminho de recurso vazio: {entry.filename}")
        if rel.is_absolute() or ".." in rel.parts:
            raise RuntimeError(f"Caminho de recurso inseguro: {entry.filename}")
        target = (base / Path(*rel.parts)).resolve()
        if base not in target.parents:
            raise RuntimeError(f"Recurso escaparia da pasta de assets: {entry.filename}")
        if entry.is_dir():
            target.mkdir(parents=True, exist_ok=True)
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        with archive.open(entry) as source, target.open("wb") as output:
            shutil.copyfileobj(source, output)
        count += 1
    return count

def safe_extract_supporting_assets(archive: zipfile.ZipFile, assets_root: Path, site_root: Path) -> dict:
    """
    Preserve the original media/config/data/offline trees. Identical media bytes
    are stored once and recorded in media-index.json so every original path
    still resolves without inflating the APK with duplicate files.
    """
    assets_base = assets_root.resolve()
    site_hashes = {}
    for site_file in site_root.rglob("*"):
        if site_file.is_file():
            site_hashes.setdefault(sha256(site_file), "site/" + site_file.relative_to(site_root).as_posix())

    media_prefix = "assets/media/"
    media_root = assets_root / "media"
    aliases = {}
    stored_hashes = dict(site_hashes)
    media_logical_count = 0
    media_unique_count = 0
    media_unique_bytes = 0

    for entry in archive.infolist():
        if not entry.filename.startswith(media_prefix):
            continue
        relative = PurePosixPath(entry.filename[len(media_prefix):])
        if not relative.parts:
            if entry.is_dir():
                continue
            raise RuntimeError(f"Caminho de mídia vazio: {entry.filename}")
        if relative.is_absolute() or ".." in relative.parts:
            raise RuntimeError(f"Caminho de mídia inseguro: {entry.filename}")
        if entry.is_dir():
            target = (media_root / Path(*relative.parts)).resolve()
            if assets_base not in target.parents:
                raise RuntimeError(f"Diretório de mídia escaparia dos assets: {entry.filename}")
            target.mkdir(parents=True, exist_ok=True)
            continue

        raw = archive.read(entry)
        digest = hashlib.sha256(raw).hexdigest()
        logical = relative.as_posix()
        media_logical_count += 1

        if digest in stored_hashes:
            aliases[logical] = stored_hashes[digest]
            continue

        target = (media_root / Path(*relative.parts)).resolve()
        if assets_base not in target.parents:
            raise RuntimeError(f"Mídia escaparia dos assets: {entry.filename}")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(raw)
        stored = "media/" + logical
        stored_hashes[digest] = stored
        media_unique_count += 1
        media_unique_bytes += len(raw)

    # Keep the manifests, extra data and the original offline page available to
    # native Activities and WebAppAssetLoader.
    supporting_count = 0
    for prefix in ("assets/config/", "assets/data/", "assets/offline/"):
        for entry in archive.infolist():
            if not entry.filename.startswith(prefix):
                continue
            relative = PurePosixPath(entry.filename[len("assets/"):])
            if not relative.parts:
                if entry.is_dir():
                    continue
                raise RuntimeError(f"Caminho auxiliar vazio: {entry.filename}")
            if relative.is_absolute() or ".." in relative.parts:
                raise RuntimeError(f"Caminho auxiliar inseguro: {entry.filename}")
            target = (assets_root / Path(*relative.parts)).resolve()
            if assets_base not in target.parents:
                raise RuntimeError(f"Arquivo auxiliar escaparia dos assets: {entry.filename}")
            if entry.is_dir():
                target.mkdir(parents=True, exist_ok=True)
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(entry) as source, target.open("wb") as output:
                shutil.copyfileobj(source, output)
            supporting_count += 1

    offline_file = "assets/offline.html"
    try:
        target = assets_root / "offline.html"
        with archive.open(offline_file) as source, target.open("wb") as output:
            shutil.copyfileobj(source, output)
        supporting_count += 1
    except KeyError:
        pass

    index = {
        "schemaVersion": 1,
        "logicalMediaFiles": media_logical_count,
        "uniqueMediaFilesStored": media_unique_count,
        "duplicateMediaAliases": aliases,
    }
    (assets_root / "media-index.json").write_text(
        json.dumps(index, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    return {
        "mediaLogicalFiles": media_logical_count,
        "mediaUniqueFilesStored": media_unique_count,
        "mediaUniqueBytesStored": media_unique_bytes,
        "mediaAliases": len(aliases),
        "supportingFiles": supporting_count,
        "mediaIndex": "media-index.json",
    }


def probe(path: str) -> dict:
    url = ORIGIN + path
    request = urllib.request.Request(url, headers={"User-Agent": "Algorithomus-Nativo-Test/0.1"})
    try:
        with urllib.request.urlopen(request, timeout=12) as response:
            return {
                "path": path,
                "http": response.status,
                "finalUrl": response.geturl(),
                "contentType": response.headers.get("Content-Type"),
                "contentLength": response.headers.get("Content-Length"),
            }
    except urllib.error.HTTPError as exc:
        return {"path": path, "http": exc.code, "error": str(exc)}
    except Exception as exc:
        return {"path": path, "http": None, "error": f"{type(exc).__name__}: {exc}"}

def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-zip", required=True, type=Path)
    parser.add_argument("--app-dir", required=True, type=Path)
    parser.add_argument("--report", required=True, type=Path)
    args = parser.parse_args()

    if not args.source_zip.is_file():
        raise FileNotFoundError(args.source_zip)
    args.app_dir.mkdir(parents=True, exist_ok=True)
    assets_root = args.app_dir / "src" / "main" / "assets"
    site_root = assets_root / "site"
    if site_root.exists():
        shutil.rmtree(site_root)
    site_root.mkdir(parents=True)

    with zipfile.ZipFile(args.source_zip) as archive:
        bad = archive.testzip()
        if bad is not None:
            raise RuntimeError(f"Falha CRC no pacote base: {bad}")
        count = safe_extract_site(archive, site_root)
        supporting_assets = safe_extract_supporting_assets(archive, assets_root, site_root)

    required = [site_root / "index.html", site_root / "assets" / "img" / "bg.webp",
                site_root / "assets" / "img" / "Icones" / "calculadora.webp"]
    for path in required:
        if not path.is_file():
            raise RuntimeError(f"Recurso principal ausente no pacote-base: {path.relative_to(site_root)}")

    app_pages = {}
    for app_id, relative in APPS.items():
        folder = relative.split("?", 1)[0].rstrip("/")
        target = site_root / folder / "index.html"
        if not target.is_file():
            raise RuntimeError(f"WebApp ausente no pacote-base: {app_id} ({target})")
        app_pages[app_id] = {
            "path": target.relative_to(site_root).as_posix(),
            "bytes": target.stat().st_size,
            "sha256": sha256(target),
        }

    # The native launcher uses the original site's own icon; no generic Android icon.
    icon_source = site_root / "assets" / "img" / "icon.webp"
    if not icon_source.is_file():
        icon_source = site_root / "assets" / "img" / "Icones" / "calculadora.webp"
    icon_dir = args.app_dir / "src" / "main" / "res" / "drawable-nodpi"
    icon_dir.mkdir(parents=True, exist_ok=True)
    shutil.copy2(icon_source, icon_dir / "app_icon.webp")

    all_files = sorted(p for p in assets_root.rglob("*") if p.is_file())
    total_bytes = sum(p.stat().st_size for p in all_files)

    # Probe the live service from the build runner. A 404 does not block the test:
    # that WebApp will try its bundled copy at the same URL origin.
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        server_results = list(pool.map(probe, APPS.values()))
    homepage = probe("")

    report = {
        "project": "Algorithomus Nativo para Android",
        "buildVersion": "0.1.0-test",
        "sourceArchive": args.source_zip.name,
        "bundledRoots": ["assets/site", "assets/media (deduplicated by SHA-256)", "assets/config", "assets/data", "assets/offline"],
        "siteFileCount": count,
        "bundledSupportingAssets": supporting_assets,
        "bundledFileCount": len(all_files),
        "bundledBytes": total_bytes,
        "bundledSha256": sha256(args.source_zip),
        "apps": app_pages,
        "officialServer": {
            "homepage": homepage,
            "webApps": server_results,
            "availableWebApps": sum(1 for item in server_results if item.get("http") and 200 <= item["http"] < 400),
        },
        "architecture": {
            "nativeLauncher": True,
            "webViewOnlyInsideWebApps": True,
            "webApps": list(APPS.keys()),
            "networkService": "Android ConnectivityManager",
            "batteryService": "Android BatteryManager",
            "offlineStrategy": "WebViewAssetLoader custom handler serves the bundled site at the official origin",
        },
        "notes": [
            "The complete assets/media tree is represented in media-index.json; identical bytes are stored only once and aliases preserve every original media path.",
            "The original assets/config, assets/data and assets/offline trees are also included.",
            "All original release and Android 10 source files remain in the repository and are not deleted.",
            "The test APK has a separate application ID so it can be installed beside earlier Algorithomus APKs.",
            "HTTP resource availability is checked again at build time; offline fallbacks are still used when a route is unavailable.",
        ],
        "files": [
            {"path": p.relative_to(args.app_dir / "src" / "main" / "assets").as_posix(),
             "bytes": p.stat().st_size, "sha256": sha256(p)}
            for p in all_files
        ],
    }
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    (assets_root / "native-build-info.json").write_text(
        json.dumps({
            "version": "0.1.0-test",
            "fileCount": count,
            "totalBytes": total_bytes,
            "media": supporting_assets,
            "serverHomepageHttp": homepage.get("http"),
        }, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )
    print(f"[OK] {count} arquivos do site e {supporting_assets['mediaLogicalFiles']} caminhos de mídia preservados.")
    print(f"[MEDIA] {supporting_assets['mediaUniqueFilesStored']} arquivos de mídia únicos armazenados; {supporting_assets['mediaAliases']} duplicatas mapeadas por hash.")
    print(f"[ASSETS] {len(all_files)} arquivos preservados em assets/ ({total_bytes} bytes).")
    print(f"[OK] {len(app_pages)} WebApps validados.")
    print(f"[SERVER] Homepage HTTP={homepage.get('http')}; {report['officialServer']['availableWebApps']}/{len(server_results)} rotas WebApp responderam.")
    print(f"[REPORT] {args.report}")

if __name__ == "__main__":
    main()
