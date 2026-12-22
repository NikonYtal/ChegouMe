"""Genera app/src/main/assets/rutas.json a partir del GTFS de Vigo (datos abiertos, ODC-BY):
una entrada por "recorrido" (línea + sentido + trazado), con el trazado simplificado, el color oficial
y la lista de paradas con su distancia a lo largo del trazado.

    python build_routes.py <carpeta_con_gtfs_descomprimido>
"""
import csv, json, math, os, re, sys, collections

SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "rutas.json")

def rd(name):
    return csv.DictReader(open(os.path.join(SRC, name), encoding="utf-8-sig", errors="replace"))

routes = {r["route_id"]: r for r in rd("routes.txt")}
stops = {s["stop_id"]: s for s in rd("stops.txt")}
def app_id(gtfs_stop):
    code = stops[gtfs_stop]["stop_code"]
    d = re.sub(r"\D", "", code)
    return int(d) if d else None

# trazados
shapes = collections.defaultdict(list)
for r in rd("shapes.txt"):
    shapes[r["shape_id"]].append((int(r["shape_pt_sequence"]), float(r["shape_pt_lat"]), float(r["shape_pt_lon"]), float(r["shape_dist_traveled"] or 0)))
for k in shapes: shapes[k].sort()

# un viaje representativo por (ruta, trazado, sentido, cabecera)
trips = {}
for t in rd("trips.txt"):
    key = (t["route_id"], t["shape_id"], t["direction_id"], t["trip_headsign"])
    trips.setdefault(key, t["trip_id"])
wanted = set(trips.values())
st = collections.defaultdict(list)
for r in rd("stop_times.txt"):
    if r["trip_id"] in wanted:
        st[r["trip_id"]].append((int(r["stop_sequence"]), r["stop_id"], float(r["shape_dist_traveled"] or 0)))

def simplify(pts, tol_m=6.0):
    """Douglas-Peucker sobre (lat, lon, dist)."""
    if len(pts) < 3: return pts
    lat0 = math.radians(pts[0][0]); kx = 111320 * math.cos(lat0); ky = 110540
    P = [((p[1]) * kx, p[0] * ky) for p in pts]
    keep = [False] * len(pts); keep[0] = keep[-1] = True
    stack = [(0, len(pts) - 1)]
    while stack:
        a, b = stack.pop()
        ax, ay = P[a]; bx, by = P[b]
        dx, dy = bx - ax, by - ay; L = dx * dx + dy * dy
        md, mi = -1, -1
        for i in range(a + 1, b):
            px, py = P[i]
            if L == 0: d = math.hypot(px - ax, py - ay)
            else:
                t = max(0, min(1, ((px - ax) * dx + (py - ay) * dy) / L))
                d = math.hypot(px - (ax + t * dx), py - (ay + t * dy))
            if d > md: md, mi = d, i
        if md > tol_m:
            keep[mi] = True; stack += [(a, mi), (mi, b)]
    return [p for p, k in zip(pts, keep) if k]

out = []
for (rid, sid, direction, head), tid in trips.items():
    if sid not in shapes or tid not in st: continue
    r = routes[rid]
    pts = simplify([(la, lo, d) for _, la, lo, d in shapes[sid]])
    seq = sorted(st[tid])
    stp = []
    for _, gs, dist in seq:
        a = app_id(gs)
        if a is not None: stp.append([a, int(round(dist))])
    out.append({
        "l": r["route_short_name"].strip(),
        "n": r["route_long_name"].strip(),
        "h": head.strip(),
        "c": "#" + (r["route_color"] or "D32F2F"),
        "p": [[round(la, 5), round(lo, 5), int(round(d))] for la, lo, d in pts],
        "s": stp,
    })
# quitar duplicados exactos (misma línea, mismo trazado y mismas paradas)
seen, uniq = set(), []
for o in out:
    k = (o["l"], json.dumps(o["p"][:3] + o["p"][-3:]), tuple(x[0] for x in o["s"]))
    if k in seen: continue
    seen.add(k); uniq.append(o)
with open(OUT, "w", encoding="utf-8") as f:
    json.dump(uniq, f, ensure_ascii=False, separators=(",", ":"))
print(len(uniq), "recorridos,", os.path.getsize(OUT) // 1024, "KB ->", os.path.normpath(OUT))
