"""Resume la serie física de validación y la contrasta con la serie USB de 0.3.8."""
import argparse
from pathlib import Path
import re

SIZES = (1000, 10000, 50000, 100000)
BASE = {"room_read_all": 8738, "ui_open_history": 530, "ui_search": 235, "ui_switch_report_month": 362}
METRICS = ("room_dashboard", "room_read_all", "ui_open_history", "ui_search",
           "ui_search_archive", "ui_switch_report_month")


def series(folder):
    results = {}
    current = None
    for line in (folder / "perf.log").read_text(encoding="utf-8").splitlines():
        if "FrancaHistoryPerf:" not in line:
            continue
        if match := re.search(r"history_size=(\d+)", line):
            current = int(match[1])
            if current in results:
                raise ValueError("Separar las ejecuciones repetidas")
            results[current] = {}
        elif match := re.search(r"(\w+) n=(\d+) median=([\d.]+)ms p90=([\d.]+)ms", line):
            results[current][match[1]] = (int(match[2]), float(match[3]), float(match[4]))
    for size in SIZES:
        if "OK (1 test)" not in (folder / f"t{size}").read_text(encoding="utf-8"):
            raise ValueError(f"Ensayo incompleto para {size}")
        for metric in METRICS:
            n, median, p90 = results[size][metric]
            if n < 1 or p90 < median:
                raise ValueError(f"Serie inválida para {size} y {metric}")
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    folder = parser.parse_args().folder
    results = series(folder)
    print("| Mediana (ms) | 1000 | 10 000 | 50 000 | 100 000 | P90 a 100 000 | Cambio USB a 100 000 |")
    print("|---|---:|---:|---:|---:|---:|---:|")
    for metric in METRICS:
        values = [results[size][metric][1] for size in SIZES]
        n, _, p90 = results[100000][metric]
        change = f"{(values[-1] / BASE[metric] - 1) * 100:+.1f}%" if metric in BASE else "—"
        print("", metric, *values, p90 if n > 1 else "—", change, "", sep=" | ")
    for size in SIZES:
        data = (folder / f"mem{size}").read_text(encoding="utf-8")
        pss = list(map(int, re.findall(r"TOTAL PSS:\s+(\d+)", data)))
        print(size, len(pss), "muestras, máximo PSS (kB)", max(pss))


if __name__ == "__main__":
    main()
