"""Read-only checks for Franca's unsigned Play bundle and tracked credentials."""
from pathlib import Path
from html import unescape
from zipfile import ZipFile
import argparse
import hashlib
import os
from urllib.parse import urlsplit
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
    sensitive = {".jks", ".keystore", ".pem", ".key", ".p12", ".pfx", ".apk", ".aab", ".apks", ".der", ".pkcs12"}
    signatures = re.compile(
        rb"-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----|"
        rb'"type"\s*:\s*"service_account"|'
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


def check_identity(policy, approved):
    header = policy.strip().split("\n\n")[0]
    require(approved == PACKAGE, "Falta confirmar FRANCA_PLAY_PACKAGE con el identificador público")
    require(not re.search(r"borrador|pendiente|por definir|placeholder|\bTODO\b", header, re.I),
            "Política en borrador o incompleta")
    def field(name):
        found = re.findall(rf"^{name}: (.+)$", header, re.M)
        require(len(found) == 1 and found[0].strip(), f"Revisar campo {name}")
        return found[0].strip()

    field("Responsable")
    mail = field("Contacto")
    require(re.fullmatch(r"[a-zA-Z0-9._+-]+@[a-zA-Z0-9.-]+[.][a-zA-Z]{2,}", mail), "Contacto no válido")
    web = field("Web")
    url = urlsplit(web)
    require(web.startswith("https://") and url.netloc == url.hostname and not url.username and not url.password and not url.fragment
            and not re.search(r"[\s\\@#]", web) and url.hostname, "Se necesita una URL pública HTTPS")
    for host in (url.hostname, mail.split("@")[1].lower()):
        require(re.fullmatch(r"(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}", host)
                and not re.search(r"(^|\.)(example\.(org|net|com)|test|example|invalid|local|localhost)$", host),
                "Dominio de ejemplo o no válido")


def compare_payload(original, signed):
    # La verificación criptográfica la realiza jarsigner -strict antes de este paso.
    def contents(path):
        with ZipFile(path) as archive:
            names = archive.namelist()
            require(len(names) == len(set(names)), "Entradas duplicadas")
            return {n: hashlib.sha256(archive.read(n)).digest() for n in names
                    if not re.fullmatch(r"META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))", n, re.I)}
    with ZipFile(signed) as archive:
        require(any(re.fullmatch(r"META-INF/[^/]+\.(RSA|DSA|EC)", n, re.I)
                    for n in archive.namelist()), "Sin bloque de firma")
    require(contents(original) == contents(signed), "Contenido firmado diferente al aprobado")


def check_bundle(path, final):
    build = (APP / "build.gradle.kts").read_text("utf-8")
    version = re.search(r'val baseVersion = "([^"]+)"', build)[1]
    code = re.search(r"versionCode = (\d+)", build)[1]
    policy = (APP / "src/main/res/raw/privacidad.txt").read_text("utf-8")
    require(policy.splitlines()[0] == f"Franca · Versión {version}", "La política pertenece a otra versión")
    draft = bool(re.search(r"borrador|pendiente de definición", policy, re.I))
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
    faq = (APP / "src/main/res/raw/ayuda.txt").read_text("utf-8")
    support = (ROOT / "build/play/soporte.html").read_text("utf-8-sig")
    for html, link in ((page, "soporte.html"), (support, "privacidad.html")):
        require(f'href="{link}"' in html and "default-src 'none'" in html
                and "{{" not in html, "Revisar navegación y aislamiento de las páginas")
    require(draft == ('content="noindex,nofollow"' in support), "Revisar la visibilidad de soporte")
    for section in faq.strip().split("\n\n"):
        title, body = section.split("\n", 1)
        require(f"<h2>{title}</h2><p>{body}</p>" in unescape(support), "Soporte web desactualizado")
    if final:
        check_identity(policy, os.getenv("FRANCA_PLAY_PACKAGE"))
        require(not draft and os.getenv("FRANCA_PLAY_APPROVED_VERSION") == f"{version}/{code}",
                "Confirma la versión y el código que se autoriza firmar")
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
        require(bundle.read("base/res/raw/ayuda.txt").decode().replace("\r\n", "\n") == faq,
                "El AAB no contiene la ayuda revisada")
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
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--final", action="store_true")
    mode.add_argument("--preflight", action="store_true")
    mode.add_argument("--signed", type=Path)
    parser.add_argument("--bundle", type=Path, default=BUNDLE)
    args = parser.parse_args()
    check_repository()
    if args.signed:
        compare_payload(args.bundle, args.signed)
    elif args.preflight:
        check_identity((APP / "src/main/res/raw/privacidad.txt").read_text("utf-8"), os.getenv("FRANCA_PLAY_PACKAGE"))
    else:
        check_bundle(args.bundle, args.final)
