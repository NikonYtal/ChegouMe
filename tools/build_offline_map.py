"""Mete el mapa de Vigo dentro de la app: teselas, letras e iconos de OpenFreeMap en assets/mapa/.

Uso (desde la raíz del proyecto):  python tools/build_offline_map.py
Vuelve a lanzarlo para actualizar el mapa, y siempre después de build_map_styles.py.
Se incluyen solo las teselas a menos de MARGIN_KM de alguna parada. El resto del mundo lo descarga la app
de OpenFreeMap al moverse (MapTiles.kt: si la tesela está aquí la sirve de aquí; si no, de internet).
"""
import concurrent.futures as cf, gzip, json, math, os, re, shutil, time, urllib.request

A = 'app/src/main/assets'; OUT = f'{A}/mapa'; BASE = 'https://tiles.openfreemap.org'
MARGIN_KM = 1.5; ZOOMS = range(10, 15)
TEXT_KEYS = {'name', 'name:latin', 'name:nonlatin', 'name_en', 'name_int', 'ref'}

def get(url):
    for i in range(4):
        try:
            r = urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'map-builder', 'Accept-Encoding': 'gzip'}), timeout=30)
            b = r.read()
            return gzip.decompress(b) if b[:2] == b'\x1f\x8b' else b
        except Exception:
            if i == 3: raise
            time.sleep(2 * (i + 1))

def save(path, data):
    p = f'{OUT}.tmp/{path}'; os.makedirs(os.path.dirname(p), exist_ok=True); open(p, 'wb').write(data)

def fields(b):
    """Campos de un mensaje protobuf: (número, valor)."""
    i = 0
    def varint():
        nonlocal i
        r = s = 0
        while True:
            c = b[i]; i += 1; r |= (c & 127) << s; s += 7
            if c < 128: return r
    while i < len(b):
        k = varint(); t = k & 7
        if t == 0: yield k >> 3, varint()
        elif t == 2: n = varint(); yield k >> 3, b[i:i + n]; i += n
        else: n = 8 if t == 1 else 4; yield k >> 3, b[i:i + n]; i += n

def label_chars(tile):
    """Letras de los nombres que se pueden escribir en el mapa."""
    out = set()
    for f, layer in fields(tile):
        if f != 3: continue
        keys, vals, feats = [], [], []
        for g, v in fields(layer):
            if g == 3: keys.append(v.decode())
            elif g == 4: vals.append(next((x.decode() for h, x in fields(v) if h == 1), None))
            elif g == 2: feats.append(v)
        for ft in feats:
            tags = next((v for g, v in fields(ft) if g == 2), b'')
            t = []; r = s = 0
            for c in tags:
                r |= (c & 127) << s; s += 7
                if c < 128: t.append(r); r = s = 0
            for k, v in zip(t[::2], t[1::2]):
                if keys[k] in TEXT_KEYS and vals[v]: out |= set(vals[v] + vals[v].upper())
    return out

stops = json.load(open(f'{A}/paradas.json', encoding='utf-8'))
shutil.rmtree(f'{OUT}.tmp', ignore_errors=True)
planet = json.loads(get(f'{BASE}/planet')); url = planet['tiles'][0]
assert planet['maxzoom'] == ZOOMS[-1]
def tx(lon, z): return int((lon + 180) / 360 * 2 ** z)
def ty(lat, z): return int((1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * 2 ** z)
jobs = set()
for st in stops:
    dy = MARGIN_KM / 111; dx = MARGIN_KM / 82.5
    for z in ZOOMS:
        for x in range(tx(st['lon'] - dx, z), tx(st['lon'] + dx, z) + 1):
            for y in range(ty(st['lat'] + dy, z), ty(st['lat'] - dy, z) + 1): jobs.add((z, x, y))
jobs = sorted(jobs)
print(len(jobs), 'teselas de', url)
def one(j):
    b = get(url.format(z=j[0], x=j[1], y=j[2]))
    if b: save('t/%d/%d/%d.pbf' % j, b)
    return len(b), len(gzip.compress(b)), label_chars(b)
with cf.ThreadPoolExecutor(6) as ex: res = list(ex.map(one, jobs))
chars = set().union(*(r[2] for r in res))
print('teselas: %.1f MB, comprimidas %.1f MB, vacías %d' % (sum(r[0] for r in res) / 1e6, sum(r[1] for r in res) / 1e6, sum(r[0] == 0 for r in res)))

ranges = sorted({0} | {ord(c) // 256 for c in chars if ord(c) < 65536})
print('rangos de letras:', {r: ''.join(sorted(c for c in chars if ord(c) // 256 == r))[:30] for r in ranges if r})
styles = {f: json.load(open(f'{A}/map_{f}.json', encoding='utf-8')) for f in ('dark', 'light')}
fonts = {'Noto Sans Regular', 'Noto Sans Bold', 'Noto Sans Italic'}
used = {f for s in styles.values() for l in s['layers'] for f in l.get('layout', {}).get('text-font', [])}
assert used <= fonts, used
for f in fonts:
    for r in ranges: save(f'letras/{f}/{r * 256}-{r * 256 + 255}.pbf', get(f'{BASE}/fonts/{f.replace(" ", "%20")}/{r * 256}-{r * 256 + 255}.pbf'))
for s in ('', '@2x'):
    for e in ('json', 'png'): save(f'iconos{s}.{e}', get(f'{BASE}/sprites/ofm_f384/ofm{s}.{e}'))

shutil.rmtree(OUT, ignore_errors=True); os.rename(f'{OUT}.tmp', OUT)
for f, s in styles.items():
    s['sources'] = {'openmaptiles': {'type': 'vector', 'tiles': [f'{BASE}/planet/app/{{z}}/{{x}}/{{y}}.pbf'], 'minzoom': 0, 'maxzoom': ZOOMS[-1], 'attribution': planet['attribution']}}
    s['layers'] = [l for l in s['layers'] if l.get('source') in (None, 'openmaptiles')]
    s['glyphs'] = f'{BASE}/fonts/{{fontstack}}/{{range}}.pbf'; s['sprite'] = 'asset://mapa/iconos'
    json.dump(s, open(f'{A}/map_{f}.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
n = [os.path.getsize(os.path.join(d, x)) for d, _, fs in os.walk(OUT) for x in fs]
print(len(n), 'archivos, %.1f MB' % (sum(n) / 1e6), 'mapa:', re.search(r'\d{8}', url).group())
