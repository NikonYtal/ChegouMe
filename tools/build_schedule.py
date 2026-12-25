"""Genera el horario programado que usa la app a partir del GTFS del Concello de Vigo (datos.vigo.org, ODC-BY).

    python build_schedule.py <salida.json> [gtfs.zip]
"""
import collections
import csv
import datetime
import io
import json
import re
import sys
import urllib.request
import zipfile

URL = "https://datos.vigo.org/data/transporte/gtfs_vigo.zip"
NORMAL_DAY = 0.95


def build(archive):
    def rows(name):
        with archive.open(name) as f:
            yield from csv.DictReader(io.TextIOWrapper(f, encoding="utf-8-sig", newline=""))

    codes = {}
    for r in rows("stops.txt"):
        match = re.fullmatch(r"PA?(\d+)", r["stop_code"].strip())
        if match:
            codes[r["stop_id"]] = int(match[1])
    lines = {r["route_id"]: r["route_short_name"].strip() for r in rows("routes.txt")}
    trips = {r["trip_id"]: (r["service_id"], lines[r["route_id"]], r["trip_headsign"].strip()) for r in rows("trips.txt")}
    per_service = collections.Counter(t[0] for t in trips.values())

    by_date = collections.defaultdict(set)
    for r in rows("calendar_dates.txt"):
        if r["exception_type"] == "1":
            by_date[r["date"]].add(r["service_id"])
    services = {s: i for i, s in enumerate(sorted(set().union(*by_date.values())))}
    dates = {d: sorted(services[s] for s in by_date[d]) for d in sorted(by_date)}
    size = {d: sum(per_service[s] for s in by_date[d]) for d in dates}

    weekdays = {}
    for d in dates:
        weekdays[datetime.datetime.strptime(d, "%Y%m%d").weekday()] = d
    working = [weekdays[n] for n in range(5) if n in weekdays]
    usual = max(working, key=lambda d: size[d])
    for n in range(5):
        if n not in weekdays or size[weekdays[n]] < NORMAL_DAY * size[usual]:
            weekdays[n] = usual

    stops = collections.defaultdict(list)
    for r in rows("stop_times.txt"):
        trip = trips.get(r["trip_id"])
        code = codes.get(r["stop_id"])
        if trip and code and trip[0] in services:
            h, m, s = (int(x) for x in r["departure_time"].split(":"))
            stops[code].append((h * 3600 + m * 60 + s, trip[1], trip[2], services[trip[0]]))

    routes, packed = {}, {}
    for code in sorted(stops):
        flat, before = [], 0
        for sec, line, head, service in sorted(stops[code]):
            flat += [sec - before, routes.setdefault((line, head), len(routes)), service]
            before = sec
        packed[str(code)] = flat
    return {
        "from": min(dates), "to": max(dates), "dates": dates,
        "weekdays": {str(n): dates[weekdays[n]] for n in sorted(weekdays)},
        "routes": [list(r) for r in routes], "stops": packed,
    }


def problems(schedule, today):
    departures = sum(len(v) for v in schedule["stops"].values()) // 3
    if len(schedule["stops"]) < 1000 or departures < 100_000 or len(schedule["routes"]) < 80:
        yield f"El archivo del Concello viene incompleto: {len(schedule['stops'])} paradas y {departures} salidas."
    if len(schedule["dates"]) < 5 or len(schedule["weekdays"]) < 7:
        yield f"El archivo del Concello solo trae {len(schedule['dates'])} días."
    if schedule["to"] < today:
        yield f"El Concello no ha publicado horarios nuevos: los últimos llegan hasta el {schedule['to']}."


def main():
    if len(sys.argv) > 2:
        with open(sys.argv[2], "rb") as f:
            data = f.read()
    else:
        request = urllib.request.Request(URL, headers={"User-Agent": "vigo-bus-app/0.1"})
        with urllib.request.urlopen(request, timeout=120) as answer:
            data = answer.read()
    schedule = build(zipfile.ZipFile(io.BytesIO(data)))
    found = list(problems(schedule, datetime.date.today().strftime("%Y%m%d")))
    if found:
        print("\n".join(f"- {p}" for p in found))
        return 1
    with open(sys.argv[1], "w", encoding="utf-8", newline="\n") as f:
        json.dump(schedule, f, ensure_ascii=False, separators=(",", ":"))
    print(f"Horarios del {schedule['from']} al {schedule['to']}, {len(schedule['stops'])} paradas.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
