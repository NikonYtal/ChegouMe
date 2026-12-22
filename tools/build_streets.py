"""Convierte la descarga de Overpass (calles y peatonales de Vigo, OpenStreetMap, ODbL) en assets/calles.json.
Uso: python tools/build_streets.py vigo.json app/src/main/assets/calles.json
Formato: lista de vías; cada vía = [lat0, lon0, dlat1, dlon1, ...] en 1e-5 grados (≈1 m), deltas respecto al punto anterior."""
import json, sys
src, dst = sys.argv[1], sys.argv[2]
d = json.load(open(src, encoding="utf-8"))
out = []
for w in d["elements"]:
    g = w.get("geometry")
    if w.get("type") != "way" or not g or len(g) < 2: continue
    pts = [(round(p["lat"] * 1e5), round(p["lon"] * 1e5)) for p in g]
    flat = [pts[0][0], pts[0][1]]
    for a, b in zip(pts, pts[1:]):
        if a != b: flat += [b[0] - a[0], b[1] - a[1]]
    if len(flat) >= 4: out.append(flat)
json.dump(out, open(dst, "w"), separators=(",", ":"))
print(len(out), "vías")
