"""Revisión de registros y consulta opcional de versiones Maven públicas en OSV."""
import argparse
import json
import re
from urllib.request import Request, urlopen

from verificar_play import APP, ROOT, require


def revisar_logs(src):
    allowed = 'Log.w("FrancaWidget", "No se pudieron actualizar los widgets")'
    pattern = re.compile(r'\b(?:Log\.\w+|printStackTrace|println|Timber\.\w+)\s*\(')
    for path in src.rglob("*"):
        if path.suffix not in (".kt", ".java"):
            continue
        for number, line in enumerate(path.read_text("utf-8").splitlines(), 1):
            if pattern.search(line):
                require(path.name == "FrancaWidget.kt" and line.strip() == allowed,
                        f"Revisar registro en {path.name}:{number}")
    print("Registros directos de la aplicación revisados")


def versiones():
    entries = set()
    for line in (ROOT / "docs/seguridad/play-runtime.sha256").read_text("utf-8").splitlines():
        name = line.split()[1]
        require(name.startswith(("androidx.", "com.google.", "javax.", "org.jetbrains.",
                                 "net.zetetic:", "com.squareup.okio:", "org.jspecify:", "org.jetbrains:")),
                "Revisar origen antes de consultar OSV para " + name)
        entries.add(name)
    return sorted(entries)


def consultar(coords):
    queries = []
    for coord in coords:
        package, version = coord.rsplit(":", 1)
        queries.append({"package": {"ecosystem": "Maven", "name": package}, "version": version})
    request = Request("https://api.osv.dev/v1/querybatch", json.dumps({"queries": queries}).encode(),
                      headers={"Content-Type": "application/json"})
    with urlopen(request, timeout=35) as response:
        results = json.load(response)["results"]
    require(len(results) == len(coords), "Respuesta OSV incompleta")
    alerts = {}
    for name, result in zip(coords, results):
        require(not result.get("next_page_token") and "error" not in result, "Consulta incompleta")
        if result.get("vulns"):
            alerts[name] = sorted(item["id"] for item in result["vulns"])
    print(json.dumps({"consultados": len(coords), "avisos": alerts}, indent=2))
    require(not alerts, "Revisar los avisos antes de distribuir")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--osv", action="store_true", help="Enviar solo coordenadas públicas de Maven")
    revisar_logs(APP / "src/main")
    if parser.parse_args().osv:
        consultar(versiones())
