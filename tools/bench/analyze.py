"""Resume capturas de `adb logcat -s PULSAR_TEL:I` (una línea clave=valor por segundo).
Uso: python analyze.py A1.log B1.log ...   (descarta los primeros 10 s de cada sesión: arranque/IDR)"""
import re
import statistics as st
import sys

WARMUP_S = 10
# por segundo -> se muestran mediana y p95 entre ventanas
PER_WINDOW = ["rx", "dec", "rend", "disp", "d50", "d95", "d99", "dmax", "p50", "p95", "host", "reasm", "jit",
              "mbps", "rtt", "pend", "cpu", "batt", "hz"]
# contadores por ventana -> se suman
COUNTERS = ["lost", "lossEv", "drop", "rep", "rec"]


def parse(path):
    rows = []
    for line in open(path, encoding="utf-8", errors="replace"):
        if "PULSAR_TEL" not in line or "res=" not in line:
            continue
        kv = dict(re.findall(r"(\w+)=(\S+)", line.split("PULSAR_TEL", 1)[1]))
        row = {}
        for k, v in kv.items():
            try:
                row[k] = float(v)
            except ValueError:
                row[k] = v
        rows.append(row)
    return rows


def pct(values, q):
    values = sorted(values)
    return values[min(len(values) - 1, int(q * len(values)))]


def summarize(path):
    rows = [r for r in parse(path) if r.get("rx", 0) > 0][WARMUP_S:]
    print(f"\n== {path}: {len(rows)} s útiles (tras {WARMUP_S} s de arranque)")
    if not rows:
        return
    print(f"   res={rows[0].get('res')} fps={rows[0].get('fps'):.0f}")
    for k in PER_WINDOW:
        vals = [r[k] for r in rows if isinstance(r.get(k), float) and r[k] == r[k] and r[k] >= 0]
        if vals:
            print(f"   {k:6s} mediana={st.median(vals):8.2f}  p95={pct(vals, 0.95):8.2f}  media={st.mean(vals):8.2f}")
    totals = {k: int(sum(r.get(k, 0) for r in rows)) for k in COUNTERS}
    frames = sum(r.get("rx", 0) for r in rows)
    print("   totales: " + "  ".join(f"{k}={v}" for k, v in totals.items()) + f"  (≈{frames:.0f} fotogramas recibidos)")
    shown = sum(r.get("disp", 0) for r in rows)
    rendered = sum(r.get("rend", 0) for r in rows)
    if rendered:
        print(f"   presentados/liberados = {shown / rendered * 100:.2f} %  (lo que falta lo descartó SurfaceFlinger)")


if __name__ == "__main__":
    for p in sys.argv[1:]:
        summarize(p)
