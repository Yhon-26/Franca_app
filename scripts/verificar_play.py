"""Read-only checks for Franca's unsigned Play bundle and tracked credentials."""
from pathlib import Path
from html import unescape
from zipfile import ZipFile
import argparse
import hashlib
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app"
PACKAGE = "com.grafito.finanzas.play"
BUNDLE = APP / "build/outputs/bundle/release/app-release.aab"


def require(condition, reason):
    if not condition:
        raise SystemExit(reason)


def check_repository():
    paths = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode().split("\0")
    names = {"local.properties", "google-services.json", "credentials.json", ".env"}
    sensitive = {".jks", ".keystore", ".pem", ".key", ".p12", ".pfx", ".apk", ".aab"}
    signatures = re.compile(
        rb"-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----|"
        rb"AIza[0-9A-Za-z_-]{35}|gh[pousr]_[0-9a-zA-Z]{36}|"
        rb'(?i:(?:storePassword|keyPassword|FRANCA_PLAY_(?:STORE|KEY)_PASSWORD)\s*=\s*["\x27][^"\x27\r\n]{5,}["\x27])'
    )
    count = 0
    for entry in filter(None, paths):
        path = ROOT / entry
        name = path.name.lower()
        require(name not in names and not name.startswith(".env.") and path.suffix.lower() not in sensitive,
                f"Archivo sensible o binario de entrega en Git: {entry}")
        if path.is_file() and path.stat().st_size <= 2_000_000:
            data = path.read_bytes()
            if b"\0" not in data:
                require(not signatures.search(data), f"Revisar posible credencial en {entry}")
                count += 1
    print(f"Archivos de texto versionados revisados por patrones: {count}")


def check_bundle(path, final):
    build = (APP / "build.gradle.kts").read_text("utf-8")
    version = re.search(r'val baseVersion = "([^"]+)"', build)[1]
    code = re.search(r"versionCode = (\d+)", build)[1]
    policy = (APP / "src/main/res/raw/privacidad.txt").read_text("utf-8")
    require(policy.splitlines()[0] == f"Franca · Versión {version}", "La política pertenece a otra versión")
    draft = "Borrador pendiente" in policy
    page = (ROOT / "build/play/privacidad.html").read_text("utf-8-sig")
    require(draft == ('content="noindex,nofollow"' in page), "Revisar la visibilidad de la política web")
    parts = re.split(r"\n\n", policy.strip())
    for index, part in enumerate(parts):
        title, body = part.split("\n", 1)
        require(f"<p>{body}</p>" in unescape(page), f"Texto web distinto en {title}")
        if index:
            require(f'<a href="#parte-{index}">{title}</a>' in unescape(page)
                    and f'<section id="parte-{index}"><h2>{title}</h2>' in unescape(page),
                    f"Índice web incompleto en {title}")
    if final:
        require(not draft and re.search(r"[\w.+-]+@[\w.-]+\.[a-zA-Z]{2,}", parts[0]),
                "Faltan la política definitiva y el contacto")
    metadata = APP / "build/intermediates/merged_manifests/release"
    manifests = list(metadata.rglob("AndroidManifest.xml"))
    require(len(manifests) == 1, "Se necesita un manifiesto release generado")
    manifest = ET.parse(manifests[0]).getroot()
    android = "{http://schemas.android.com/apk/res/android}"
    require(manifest.get("package") == PACKAGE and manifest.get(android+"versionName") == version
            and manifest.get(android+"versionCode") == code, "Identidad o versión incorrectas")
    require(manifest.find("application").get(android+"label") == "@string/app_name", "Etiqueta inesperada")
    strings = APP / "src/main/res/values/strings.xml"
    require(ET.parse(strings).findtext("string[@name='app_name']") == "Franca", "Nombre público incorrecto")
    with ZipFile(path) as bundle:
        files = bundle.namelist()
        require(len(set(files)) == len(files) and not bundle.testzip(), "Entradas duplicadas o corruptas")
        require(not any(re.match(r"META-INF/.*\.(SF|RSA|DSA|EC)$", n, re.I) for n in files),
                "La entrada debe ser el AAB sin firma")
        binary = bundle.read("base/manifest/AndroidManifest.xml")
        require(PACKAGE.encode() in binary and version.encode() in binary, "El AAB no corresponde a la edición pública")
        require(b"android.permission.INTERNET" not in binary, "INTERNET en el manifiesto del AAB")
        require(bundle.read("base/res/raw/privacidad.txt").decode().replace("\r\n", "\n") == policy,
                "El AAB no contiene la política revisada")
        dex = [n for n in files if re.fullmatch(r"base/dex/classes\d*\.dex", n)]
        require(dex, "Falta el código de la aplicación")
        for name in dex:
            data = bundle.read(name)
            for marker in (b"gmail.readonly", b"gmail.googleapis.com", b"Conectar Gmail",
                           b"com.grafito.finanzas.validation", b"com.grafito.finanzas.personal"):
                require(marker not in data, f"Referencia no pública en {name}: {marker!r}")
        require(not any(Path(n).suffix.lower() in {".jks", ".keystore", ".p12", ".key"} for n in files),
                "Posible material de firma dentro del AAB")
    print(f"{PACKAGE} {version} ({code}) | Política: {'borrador' if draft else 'revisar antes de publicar'}")
    print("SHA-256", hashlib.sha256(path.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--final", action="store_true")
    parser.add_argument("--bundle", type=Path, default=BUNDLE)
    args = parser.parse_args()
    check_repository()
    check_bundle(args.bundle, args.final)
