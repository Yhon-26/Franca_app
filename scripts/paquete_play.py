"""Export a local review kit, never a signed production release."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import csv
import hashlib
import re
import struct

from verificar_play import APP, ROOT, BUNDLE, check_repository, check_bundle, require


def main():
    check_repository()
    check_bundle(BUNDLE, False)
    info = (APP / "build.gradle.kts").read_text("utf-8")
    version = re.search(r'val baseVersion = "([0-9.]+)"', info)[1]
    code = re.search(r"versionCode = (\d+)", info)[1]
    docs = ROOT / "docs/google-play"
    out = ROOT / "build/play"
    kit = out / f"Franca-{version}-{code}-REVISION-LOCAL.zip"
    assets = docs / f"recursos-{version}"
    files = {
        f"NO-SUBIR/Franca-{version}-{code}-SIN-FIRMA.aab": BUNDLE,
        "web/privacidad.html": out / "privacidad.html",
        "web/soporte.html": out / "soporte.html",
        "tecnico/dependencias.sha256": APP / "build/reports/play-runtime.sha256",
    }
    for name in ("FICHA.md", "DECLARACIONES.md", "REVISION.md", "PUBLICACION.md",
                 "PRUEBAS.csv", "CONSOLA.md", "PARTICIPANTES.md", f"VALIDACION-{version}.md"):
        files[name] = docs / name
    listing = files["FICHA.md"].read_text("utf-8")
    with files["PRUEBAS.csv"].open(encoding="utf-8-sig", newline="") as handle:
        header, *cases = csv.reader(handle)
    require(len(header) == 7 and cases and all(len(row) == len(header) and all(row[:4])
            and row[1] in {"interna", "cerrada"} for row in cases), "Revisar matriz de pruebas")
    require(len(set(row[0] for row in cases)) == len(cases), "Caso duplicado en la matriz")
    for name in ("FICHA.md", "DECLARACIONES.md", "REVISION.md", "PUBLICACION.md",
                 "CONSOLA.md", "PARTICIPANTES.md", f"VALIDACION-{version}.md"):
        header = "\n".join(files[name].read_text("utf-8").splitlines()[:3])
        require(version in header,
                f"Revisar versión en {name}")
    require(len(re.search(r"Descripción breve\*\* — (.+)", listing)[1]) <= 80, "Resumen demasiado largo")
    description = listing.split("## Descripción completa propuesta\n")[1].split("## Novedades")[0].strip()
    require(0 < len(description) <= 4000, "Revisar longitud de la ficha")
    require(len(list(assets.glob("*.png"))) == 8, "Revisar cantidad de recursos")
    for png in sorted(assets.glob("*.png")):
        data = png.read_bytes()
        expected = {"icono": (512, 512, 8, 6), "grafico": (1024, 500, 8, 2)}.get(png.stem, (1080, 1920, 8, 2))
        require(data[:8] == b"\x89PNG\r\n\x1a\n" and struct.unpack(">IIBB", data[16:26]) == expected,
                f"Revisar formato de {png.name}")
        require(len(data) <= (1 if png.stem == "icono" else 8) * 1024**2, "PNG demasiado grande")
        name = f"{assets.name}/{png.name}"
        require(name in listing, f"Falta referencia a {name}")
        files[name] = png
    with ZipFile(kit.with_suffix(".partial"), "w", ZIP_DEFLATED) as archive:
        hashes = []
        for name, source in files.items():
            data = source.read_bytes()
            if name.endswith(".md"):
                data = data.replace(b"](../seguridad/play-runtime.sha256)", b"](tecnico/dependencias.sha256)")
                for link in re.findall(r"\]\(([^)]+)\)", data.decode("utf-8")):
                    require(link.startswith("https://") or link in files, f"Enlace roto en {name}: {link}")
            archive.writestr(name, data)
            hashes.append(f"{hashlib.sha256(data).hexdigest()}  {name}")
        archive.writestr("SHA256SUMS.txt", "\n".join(hashes) + "\n")
    with ZipFile(kit.with_suffix(".partial")) as archive:
        require(not archive.testzip(), "Paquete dañado")
    kit.with_suffix(".partial").replace(kit)
    print(kit, hashlib.sha256(kit.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
