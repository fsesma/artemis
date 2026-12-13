"""Resume `dumpsys SurfaceFlinger --timestats -dump` para las capas SurfaceView de PULSAR.
Uso: python tsanalyze.py fichero.txt [id_capa ...]   (sin ids: todas las SurfaceView de com.pulsar.streaming)"""
import re
import sys
from collections import Counter, defaultdict

HISTS = ["present2present", "post2present", "desired2present", "latch2present", "acquire2present"]


def parse(path):
    lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
    records = []
    for i, line in enumerate(lines):
        if not line.startswith("layerName = "):
            continue
        rec = {"layer": line.split("= ", 1)[1], "hists": {}}
        for back in lines[max(0, i - 3):i]:
            m = re.match(r"(displayRefreshRate|renderRate) = (\d+)", back)
            if m:
                rec[m.group(1)] = int(m.group(2))
        j = i + 1
        while j < len(lines) and not lines[j].startswith("layerName = ") and not lines[j].startswith("displayRefreshRate"):
            m = re.match(r"(\w+) = ([\d.]+)$", lines[j])
            if m:
                rec[m.group(1)] = float(m.group(2))
            m = re.match(r"(\w+) histogram is as below:", lines[j])
            if m and j + 1 < len(lines):
                rec["hists"][m.group(1)] = Counter({int(k): int(v) for k, v in re.findall(r"(\d+)ms=(\d+)", lines[j + 1])})
            j += 1
        records.append(rec)
    return records


def quantile(hist, q):
    total = sum(hist.values())
    if not total:
        return float("nan")
    acc = 0
    for bucket in sorted(hist):
        acc += hist[bucket]
        if acc >= q * total:
            return bucket
    return max(hist)


def summarize(path, ids):
    by_layer = defaultdict(list)
    for rec in parse(path):
        if "SurfaceView[com.pulsar.streaming" not in rec["layer"]:
            continue
        layer_id = rec["layer"].rsplit("#", 1)[-1]
        if ids and layer_id not in ids:
            continue
        by_layer[layer_id].append(rec)
    for layer_id, recs in by_layer.items():
        total = sum(r.get("totalFrames", 0) for r in recs)
        dropped = sum(r.get("droppedFrames", 0) for r in recs)
        hists = {h: sum((r["hists"].get(h, Counter()) for r in recs), Counter()) for h in HISTS}
        rates = Counter()
        for r in recs:
            rates[r.get("displayRefreshRate")] += r.get("totalFrames", 0)
        fps = [r.get("averageFPS") for r in recs if r.get("averageFPS")]
        print(f"\n== capa #{layer_id}  ({path})")
        print(f"   pantalla (Hz: fotogramas) = {dict(rates)}   FPS medios por registro = {fps}")
        print(f"   fotogramas = {total:.0f}   descartados por SurfaceFlinger = {dropped:.0f} ({dropped / max(total, 1) * 100:.2f} %)")
        p2p = hists["present2present"]
        n = sum(p2p.values())
        if n:
            slow = sum(c for b, c in p2p.items() if b >= 24)
            print(f"   present→present: mediana {quantile(p2p, .5)} ms, p95 {quantile(p2p, .95)} ms, p99 {quantile(p2p, .99)} ms; "
                  f"≥24 ms (repetición/salto) = {slow / n * 100:.2f} %")
        for h in ("post2present", "desired2present", "latch2present"):
            hist = hists[h]
            if sum(hist.values()):
                print(f"   {h}: mediana {quantile(hist, .5)} ms, p95 {quantile(hist, .95)} ms, p99 {quantile(hist, .99)} ms")


if __name__ == "__main__":
    summarize(sys.argv[1], set(sys.argv[2:]))
