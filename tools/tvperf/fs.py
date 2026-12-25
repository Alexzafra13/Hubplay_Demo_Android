"""Desglosa `dumpsys gfxinfo <pkg> framestats` por fases (ms).

Uso: python fs.py framestats.txt | awk 'NR==1 || $NF+0 > 20'

Las columnas se buscan por su nombre en la cabecera: cambian entre versiones
de Android (la 11 y la 14 no coinciden). `hueco` es lo que tardó en empezar
el fotograma respecto al anterior: es lo que se ve como tirón. `total`
incluye la espera en cola, así que con la GPU justa sale alto aunque la
imagen se mueva a ritmo. Al final, un resumen.
"""
import sys

SPANS = {
    "hilo": ("IntendedVsync", "DrawStart"),
    "dibujo": ("DrawStart", "SyncQueued"),
    "render": ("SyncStart", "SwapBuffers"),
    "gpu": ("SwapBuffers", "GpuCompleted"),
}


def frames(path):
    header, seen = None, set()
    for line in open(path, encoding="utf-8", errors="replace"):
        cells = line.strip().rstrip(",").split(",")
        if cells[0] == "Flags":
            header = cells
        elif header and len(cells) == len(header) and cells[0].isdigit():
            row = dict(zip(header, map(int, cells)))
            if row["Flags"] == 0 and row["IntendedVsync"] not in seen:
                seen.add(row["IntendedVsync"])
                yield row


def main():
    rows = sorted(frames(sys.argv[1]), key=lambda r: r["IntendedVsync"])
    print(" ".join(f"{n:>7}" for n in ["t", "hueco", *SPANS, "total"]))
    if not rows:
        return
    start, prev, gaps = rows[0]["IntendedVsync"], None, []
    for row in rows:
        vsync = row["IntendedVsync"]
        gap = (vsync - prev) / 1e6 if prev else 0.0
        prev = vsync
        # Más de 300 ms sin fotogramas es que no había nada que mover.
        if 0 < gap < 300:
            gaps.append(gap)
        spans = [(row.get(b, 0) - row.get(a, 0)) / 1e6 for a, b in SPANS.values()]
        cells = [(vsync - start) / 1e6, gap, *spans, (row["FrameCompleted"] - vsync) / 1e6]
        print(" ".join(f"{c:7.1f}" for c in cells))
    gaps.sort()
    if gaps:
        gpu = sorted((r["GpuCompleted"] - r["IssueDrawCommandsStart"]) / 1e6 for r in rows)
        late = sum(g > 25 for g in gaps)
        print(f"# {len(rows)} fotogramas; hueco mediano {gaps[len(gaps) // 2]:.1f}, "
              f"p95 {gaps[int(len(gaps) * .95)]:.1f}, máx {gaps[-1]:.1f}; {late} tarde (>25 ms); gpu mediana {gpu[len(gpu) // 2]:.1f}")


main()
