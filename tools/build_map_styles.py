"""Genera los estilos de mapa de la app a partir del estilo "Liberty" de OpenFreeMap
(https://openfreemap.org, datos © OpenStreetMap contributors, © OpenMapTiles).

    python build_map_styles.py

Salida: ../app/src/main/assets/map_light.json y map_dark.json
Cambios respecto al original:
  - Las calles pequeñas (servicio, pistas) ya no llevan nombre: antes se repetía "Avenida de Galicia"
    en cada callejón. Las calles de barrio se rotulan solo a zoom alto y más pequeñas.
  - Las calles principales se rotulan en negrita y más grandes.
  - Los lugares (asociaciones, tiendas...) llevan texto más pequeño y aparecen más tarde.
  - Las paradas de bus de OpenStreetMap se ocultan (la app dibuja las suyas).
  - map_dark.json: mismos colores con la luminosidad invertida (el tono se conserva: el agua sigue azul).
"""
import colorsys
import copy
import json
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "app", "src", "main", "assets")
base = json.load(open(os.path.join(HERE, "openfreemap_liberty.json"), encoding="utf-8"))
layers = {l["id"]: l for l in base["layers"]}


def zoom_size(*pairs):
    flat = [v for p in pairs for v in p]
    return ["interpolate", ["linear"], ["zoom"], *flat]


def tweak(style):
    L = {l["id"]: l for l in style["layers"]}

    # --- Calles pequeñas: sin nombres en callejones/pistas; las de barrio, solo de cerca
    m = L["highway-name-minor"]
    m["filter"] = ["all", ["match", ["geometry-type"], ["LineString", "MultiLineString"], True, False],
                   ["==", ["get", "class"], "minor"]]
    m["minzoom"] = 15.5
    m["layout"]["text-size"] = zoom_size((15.5, 10), (18, 12.5))
    m["layout"]["symbol-spacing"] = 500          # el nombre no se repite cada pocos metros
    m["layout"]["text-padding"] = 8

    # --- Calles principales: más grandes y en negrita
    M = L["highway-name-major"]
    M["layout"]["text-font"] = ["Noto Sans Bold"]
    M["layout"]["text-size"] = zoom_size((12, 11), (15, 14), (18, 18))
    M["layout"]["symbol-spacing"] = 450
    M["paint"]["text-color"] = "#3d3d3d"
    M["paint"]["text-halo-width"] = 1.5

    # --- Senderos
    L["highway-name-path"]["layout"]["text-size"] = zoom_size((15.5, 9), (18, 11))
    L["highway-name-path"]["minzoom"] = 16.5

    # --- Lugares (POI): texto pequeño y más tarde
    for pid, mz in (("poi_r1", 16), ("poi_r7", 17), ("poi_r20", 18)):
        p = L[pid]
        p["minzoom"] = mz
        p["layout"]["text-size"] = zoom_size((16, 8.5), (19, 10.5))
        p["layout"]["text-max-width"] = 7
        p["layout"]["text-padding"] = 6
        p["layout"]["icon-size"] = 0.8
        p["paint"]["text-opacity"] = 0.85

    # --- Paradas de bus de OSM fuera (la app pinta las de Vitrasa)
    t = L["poi_transit"]
    t["filter"] = ["match", ["get", "class"], ["airport", "rail"], True, False]

    # --- Sin pantalla de inclinación: el mapa va plano
    return style


# ------------------------------------------------------------------ modo oscuro
COLOR_RE = re.compile(r"^(#[0-9a-fA-F]{3,8}|(?:rgb|rgba|hsl|hsla)\([^)]*\))$")


def parse_color(s):
    s = s.strip()
    if s.startswith("#"):
        h = s[1:]
        if len(h) in (3, 4):
            h = "".join(c * 2 for c in h)
        r, g, b = (int(h[i:i + 2], 16) / 255 for i in (0, 2, 4))
        a = int(h[6:8], 16) / 255 if len(h) == 8 else 1.0
        return r, g, b, a
    nums = [float(x) for x in re.findall(r"[-+]?\d*\.?\d+", s)]
    if s.startswith("rgb"):
        r, g, b = nums[0] / 255, nums[1] / 255, nums[2] / 255
        return r, g, b, (nums[3] if len(nums) > 3 else 1.0)
    h, sat, l = nums[0] / 360, nums[1] / 100, nums[2] / 100
    r, g, b = colorsys.hls_to_rgb(h, l, sat)
    return r, g, b, (nums[3] if len(nums) > 3 else 1.0)


def dark_color(s):
    r, g, b, a = parse_color(s)
    h, l, sat = colorsys.rgb_to_hls(r, g, b)
    l2 = 0.07 + (1 - l) * 0.80           # fondo muy oscuro, texto/calles claros
    sat2 = sat * 0.5
    r2, g2, b2 = colorsys.hls_to_rgb(h, l2, sat2)
    return "rgba(%d,%d,%d,%.3f)" % (round(r2 * 255), round(g2 * 255), round(b2 * 255), a)


def convert(v):
    if isinstance(v, str) and COLOR_RE.match(v.strip()):
        return dark_color(v)
    if isinstance(v, list):
        return [convert(x) for x in v]
    if isinstance(v, dict):
        return {k: convert(x) for k, x in v.items()}
    return v


def to_dark(style):
    d = copy.deepcopy(style)
    for l in d["layers"]:
        if "paint" in l:
            l["paint"] = convert(l["paint"])
        if l["type"] == "raster":
            l.setdefault("layout", {})["visibility"] = "none"
    return d


light = tweak(copy.deepcopy(base))
dark = to_dark(light)
os.makedirs(OUT, exist_ok=True)
for name, st in (("map_light.json", light), ("map_dark.json", dark)):
    with open(os.path.join(OUT, name), "w", encoding="utf-8") as f:
        json.dump(st, f, ensure_ascii=False, separators=(",", ":"))
    print(name, os.path.getsize(os.path.join(OUT, name)) // 1024, "KB")
