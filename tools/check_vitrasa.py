"""Comprueba que la web de tiempos de Vitrasa responde con el formato que lee la app."""
import datetime
import html
import re
import sys
import time
import urllib.request
from zoneinfo import ZoneInfo

URL = "http://infobus.vitrasa.es:8002/Default.aspx?parada={}"
STOPS = (8820, 5500, 1220, 14264)
TRIES = 3
WAIT_S = 60


def download(stop):
    request = urllib.request.Request(URL.format(stop), headers={"User-Agent": "vigo-bus-app/0.1"})
    with urllib.request.urlopen(request, timeout=20) as answer:
        return answer.read().decode("utf-8")


def parse(page):
    clean = re.sub(r"(?s)<style.*?</style>|<script.*?</script>", "", page)
    tokens = [html.unescape(t).strip() for t in re.sub(r"<[^>]+>", "|", clean).split("|")]
    tokens = [t for t in tokens if t]
    clock = next((t for t in tokens if t.startswith("Hora:")), None)
    if "Min." not in tokens:
        return clock, None
    rows = tokens[tokens.index("Min.") + 1:]
    buses = []
    for i in range(0, len(rows) - 2, 3):
        line, route, minutes = rows[i:i + 3]
        if not minutes.isdecimal() or route.isdecimal():
            break
        buses.append((line, route, int(minutes)))
    return clock, buses


def clock_is_right(clock):
    match = re.search(r"(\d{1,2}):(\d{2})", clock)
    if not match:
        return False
    now = datetime.datetime.now(ZoneInfo("Europe/Madrid"))
    gap = abs(int(match[1]) * 60 + int(match[2]) - now.hour * 60 - now.minute)
    return min(gap, 1440 - gap) <= 15


def check():
    problems, total = [], 0
    for stop in STOPS:
        try:
            clock, buses = parse(download(stop))
        except Exception as error:
            problems.append(f"Parada {stop}: no responde ({type(error).__name__}: {error}).")
            continue
        if clock is None:
            problems.append(f"Parada {stop}: la página ya no tiene la hora, así que ha cambiado el formato.")
        elif not clock_is_right(clock):
            problems.append(f"Parada {stop}: la hora de la página no es la actual ({clock}).")
        if buses is not None and not buses:
            problems.append(f"Parada {stop}: hay tabla de buses, pero la app no podría leerla.")
        print(f"Parada {stop}: {clock}, {len(buses or [])} buses", file=sys.stderr)
        total += len(buses or [])
        time.sleep(1)
    if not problems and total == 0:
        problems.append("Ninguna de las paradas consultadas tiene buses en pleno día.")
    return problems


def main():
    problems = []
    for attempt in range(TRIES):
        if attempt:
            time.sleep(WAIT_S)
        problems = check()
        if not problems:
            print("Vitrasa responde bien y la app puede leer los tiempos.")
            return 0
    print("\n".join(f"- {p}" for p in problems))
    return 1


if __name__ == "__main__":
    sys.exit(main())
