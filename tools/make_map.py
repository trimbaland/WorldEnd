#!/usr/bin/env python3
"""Turns OpenStreetMap extracts into the app's offline map.

  pip install osmium shapely
  make_map.py --lat 51.1411 --lon -0.4836 --km 25 surrey.osm.pbf west-sussex.osm.pbf ...

Writes to app/assets: map.bin (roads, paths, water, woods), places.txt (towns and useful places) and streets.txt.
Detail covers --km around the centre. Main roads, railways, towns and hospitals cover every file given.

map.bin, big-endian:  "WEM1", centre lat and lon (double), detail box S W N E (4 doubles), number of tiles (int),
then per tile: zoom (byte), x, y, offset, length (ints), then the tiles. A tile is zlib data holding varints:
the names it uses, then features. See encode() and MapData.java.
"""
import argparse, collections, math, os, re, struct, sys, zlib
import numpy as np
import osmium
import shapely
from shapely import wkb
from shapely.geometry import LineString, MultiLineString, Polygon, box
from shapely.ops import linemerge

WOOD, WATER, BUILT, OPEN = 1, 2, 3, 4
MOTORWAY, MAIN, SECOND, MINOR, TRACK, PATH, RAIL, RIVER, STREAM, COAST = range(32, 42)
ROADS = {'motorway': MOTORWAY, 'motorway_link': MOTORWAY, 'trunk': MAIN, 'trunk_link': MAIN, 'primary': MAIN, 'primary_link': MAIN,
         'secondary': SECOND, 'secondary_link': SECOND, 'tertiary': SECOND, 'tertiary_link': SECOND,
         'unclassified': MINOR, 'residential': MINOR, 'living_street': MINOR, 'road': MINOR,
         'service': TRACK, 'track': TRACK,
         'path': PATH, 'footway': PATH, 'bridleway': PATH, 'cycleway': PATH, 'pedestrian': PATH, 'steps': PATH}
# zoom: which kinds, how far a line may move when simplified (tile units), smallest area kept (tile units squared)
LEVELS = {
    9: ({MOTORWAY, MAIN, SECOND, RAIL, RIVER, COAST, WATER, BUILT}, 5, 900),
    12: ({WOOD, WATER, BUILT, OPEN, MOTORWAY, MAIN, SECOND, MINOR, RAIL, RIVER, STREAM}, 4, 1500),
    14: ({WOOD, WATER, BUILT, OPEN, MOTORWAY, MAIN, SECOND, MINOR, TRACK, PATH, RAIL, RIVER, STREAM}, 2, 300),
}
EXTENT = 4096


def line_class(t):
    h = t.get('highway')
    if h in ROADS:
        c = ROADS[h]
        if t.get('area') == 'yes' or t.get('footway') in ('sidewalk', 'crossing', 'traffic_island'): return None
        if h == 'service' and t.get('service') in ('driveway', 'parking_aisle', 'drive-through'): return None
        if h == 'secondary' or h == 'secondary_link': return SECOND
        return c
    if t.get('railway') in ('rail', 'light_rail', 'subway', 'tram') and not t.get('service') and t.get('tunnel') != 'yes': return RAIL
    if t.get('natural') == 'coastline': return COAST
    w = t.get('waterway')
    if w in ('river', 'canal'): return RIVER
    if w in ('stream', 'drain') and t.get('tunnel') not in ('yes', 'culvert'): return STREAM
    return None


def area_class(t):
    n, l, e = t.get('natural'), t.get('landuse'), t.get('leisure')
    if n == 'water' or l == 'reservoir' or t.get('waterway') == 'riverbank': return WATER
    if n == 'wood' or l == 'forest': return WOOD
    if l in ('residential', 'retail', 'commercial', 'industrial'): return BUILT
    if n in ('heath', 'grassland') or l in ('village_green', 'recreation_ground') or e in ('park', 'common', 'nature_reserve'): return OPEN
    return None


def point_kind(t):
    p, a, s = t.get('place'), t.get('amenity'), t.get('shop')
    if p == 'city': return 'C'
    if p == 'town': return 'T'
    if p == 'village': return 'V'
    if p in ('hamlet', 'suburb', 'neighbourhood', 'isolated_dwelling'): return 'H'
    private = t.get('access') in ('private', 'no')
    if a == 'drinking_water' and not private or t.get('drinking_water') == 'yes' and t.get('man_made') in ('water_tap', 'water_well'): return 'w'
    if a == 'hospital': return 'h'
    if a in ('doctors', 'clinic'): return 'd'
    if a == 'pharmacy': return 'p'
    if t.get('emergency') == 'defibrillator': return 'a'
    if a == 'police': return 'o'
    if a == 'fire_station': return 'f'
    if s in ('supermarket', 'convenience'): return 's'
    if a == 'fuel': return 'u'
    if a == 'shelter' and t.get('shelter_type') not in ('public_transport', 'smoking_shelter'): return 'l'
    if a == 'toilets' and not private: return 't'
    if t.get('railway') == 'station': return 'r'
    if a == 'community_centre': return 'm'
    if n_spring(t): return 'g'
    if t.get('natural') == 'peak' and t.get('name'): return 'k'
    return None


def n_spring(t): return t.get('natural') == 'spring'


# Tagged as emergency departments by some volunteers, but not places to take a serious injury
NOT_EMERGENCY = re.compile('Nuffield|Minor Injur|Urgent Treatment|Treatment Centre|Mental Health|Eye Hospital|War Memorial|Medical Centre')
WIDE_POINTS = set('CTVhr')


def world(lon, lat):
    s = math.sin(math.radians(lat))
    return (lon + 180) / 360, 0.5 - math.log((1 + s) / (1 - s)) / (4 * math.pi)


def project(g):
    """Longitude and latitude to 0..1 across the world, as web maps do."""
    def f(xy):
        out = xy.copy()
        s = np.sin(np.radians(xy[:, 1]))
        out[:, 0] = (xy[:, 0] + 180) / 360
        out[:, 1] = 0.5 - np.log((1 + s) / (1 - s)) / (4 * math.pi)
        return out
    return shapely.transform(g, f)


class Read(osmium.SimpleHandler):
    def __init__(self, detail):
        super().__init__()
        self.f, self.detail = osmium.geom.WKBFactory(), detail
        self.lines, self.areas, self.points, self.streets, self.lost = [], [], [], [], 0
        self.seen = set()

    def add_point(self, t, lon, lat, key):
        k = point_kind(t)
        if not k or key in self.seen: return
        w, s, e, n = self.detail
        if k not in WIDE_POINTS and not (w <= lon <= e and s <= lat <= n): return
        self.seen.add(key)
        name = t.get('name') or (t.get('defibrillator:location') if k == 'a' else '') or t.get('brand') or ''
        self.points.append((k, ' '.join(name.split())[:60], lat, lon, t.get('emergency') == 'yes'))

    def node(self, n):
        if len(n.tags): self.add_point({t.k: t.v for t in n.tags}, n.location.lon, n.location.lat, ('n', n.id))

    def way(self, w):
        t = {x.k: x.v for x in w.tags}
        c = line_class(t)
        if c is None or ('w', w.id) in self.seen: return
        try: g = wkb.loads(self.f.create_linestring(w), hex=True)
        except (osmium.InvalidLocationError, RuntimeError): self.lost += 1; return
        self.seen.add(('w', w.id))
        name = t.get('name', '') if c != PATH or t.get('name') else ''
        if c in (MOTORWAY, MAIN, SECOND) and t.get('ref'): name = t['ref'] + (' ' + name if name else '')
        # Tertiary roads are too many for the widest view
        self.lines.append((c, name, g, t.get('highway', '').startswith('tertiary')))
        if t.get('highway') in ROADS and t.get('name'): self.streets.append((t['name'], g))

    def area(self, a):
        t = {x.k: x.v for x in a.tags}
        c, k = area_class(t), point_kind(t)
        if (c is None and k is None) or ('a', a.id) in self.seen: return
        try: g = wkb.loads(self.f.create_multipolygon(a), hex=True)
        except RuntimeError: self.lost += 1; return
        self.seen.add(('a', a.id))
        if k and k not in 'CTVH':
            p = g.representative_point(); self.add_point(t, p.x, p.y, ('p', a.id))
        if c is not None: self.areas.append((c, t.get('name', '') if c == WATER else '', g))


def varint(out, v):
    while v > 127: out.append(v & 127 | 128); v >>= 7
    out.append(v)


def encode(feats):
    names, order, body, cur = {}, [], bytearray(), [0, 0]
    def xy(x, y):
        for i, v in enumerate((x, y)):
            d = v - cur[i]; cur[i] = v
            varint(body, d * 2 if d >= 0 else -d * 2 - 1)
    for c, name, parts in feats:
        if name and name not in names: names[name] = len(names) + 1; order.append(name)
        body.append(c); varint(body, names.get(name, 0))
        if c < 32: varint(body, len(parts))
        for p in parts:
            varint(body, len(p))
            for q in p: xy(*q)
    head = bytearray(); varint(head, len(order))
    for n in order:
        b = n.encode(); varint(head, len(b)); head += b
    return zlib.compress(bytes(head + body), 9)


def ints(coords):
    out = []
    for x, y in coords:
        q = (round(x), round(y))
        if not out or out[-1] != q: out.append(q)
    return out


def tiles_for(g, z, limit):
    n = 1 << z
    x0, y0, x1, y1 = g.bounds
    for x in range(max(int(x0 * n), limit[0]), min(int(x1 * n), limit[2]) + 1):
        for y in range(max(int(y0 * n), limit[1]), min(int(y1 * n), limit[3]) + 1): yield x, y


def build(r, detail, whole):
    out = {}
    for z, (kinds, tol, small) in LEVELS.items():
        n, unit = 1 << z, 1 / (1 << z) / EXTENT
        b = whole if z == 9 else detail
        w0, n0 = world(b[0], b[3]); w1, s1 = world(b[2], b[1])
        limit = (int(w0 * n), int(n0 * n), int(w1 * n), int(s1 * n))
        tiles = collections.defaultdict(list)
        def put(c, name, g, polygon):
            for x, y in tiles_for(g, z, limit):
                m = 8 * unit
                try: q = shapely.clip_by_rect(g, x / n - m, y / n - m, (x + 1) / n + m, (y + 1) / n + m)
                except shapely.errors.GEOSException: q = g.buffer(0).intersection(box(x / n - m, y / n - m, (x + 1) / n + m, (y + 1) / n + m))
                if q.is_empty: continue
                scale = lambda cs: ints(((a * n - x) * EXTENT, (d * n - y) * EXTENT) for a, d in cs)
                for part in getattr(q, 'geoms', [q]):
                    if polygon and part.geom_type == 'Polygon':
                        rings = [scale(part.exterior.coords)] + [scale(i.coords) for i in part.interiors if Polygon(i).area / unit ** 2 > small]
                        rings = [i[:-1] for i in rings if len(i) > 3]
                        if rings: tiles[x, y].append((c, name, rings))
                    elif not polygon and part.geom_type == 'LineString':
                        p = scale(part.coords)
                        if len(p) > 1: tiles[x, y].append((c, name, [p]))
        for c, name, g in r.wareas:
            if c in kinds and g.area / unit ** 2 > small * (6 if z == 9 else 1):
                g = g.simplify(tol * unit)
                put(c, name if g.area / unit ** 2 > 20000 else '', g, True)
        groups = collections.defaultdict(list)
        for c, name, g, tertiary in r.wlines:
            if c not in kinds or (z == 9 and tertiary): continue
            if z == 9: name = name.split(' ')[0] if c in (MOTORWAY, MAIN) else ''
            if z == 12 and c in (MINOR, STREAM): name = ''
            groups[c, name].append(g)
        for (c, name), gs in groups.items():
            g = linemerge(MultiLineString(gs)) if len(gs) > 1 else gs[0]
            for part in getattr(g, 'geoms', [g]):
                if z < 14 and c == STREAM and part.length / unit < 400: continue
                put(c, name, part.simplify(tol * unit), False)
        if z > 9:  # an empty field is still part of the detail, not a gap in it
            for x in range(limit[0], limit[2] + 1):
                for y in range(limit[1], limit[3] + 1): tiles[x, y]
        for k, f in tiles.items():
            f.sort(key=lambda q: (q[0], q[1]))
            out[(z,) + k] = encode(f)
        print(f'zoom {z}: {len(tiles)} tiles, {sum(len(v) for k, v in out.items() if k[0] == z) / 1e6:.2f} MB')
    return out


def metres(a, b):
    return math.hypot((a[0] - b[0]) * 111195, (a[1] - b[1]) * 111195 * math.cos(math.radians(a[0])))


def nearest_town(towns, la, lo):
    """Leans towards larger places, which more people know."""
    return min(towns, key=lambda t: metres((la, lo), t[2:]) * {'C': 0.4, 'T': 0.55, 'V': 1}[t[0]])[1] if towns else ''


def write_places(r, path):
    towns = [p[:4] for p in r.points if p[0] in 'CTV' and p[1]]
    near = lambda la, lo: nearest_town(towns, la, lo)
    rows = []
    kept = collections.defaultdict(list)
    for k, name, la, lo, er in r.points:
        # The same place is often drawn both as a dot and as a building
        if any(metres((la, lo), q) < 120 for q in kept[k, name]): continue
        if k in 'CTVH' and not name: continue
        kept[k, name].append((la, lo))
        rows.append((k, name + (' (emergency)' if er and k == 'h' and 'A&E' not in name and not NOT_EMERGENCY.search(name) else ''), la, lo, '' if k in 'CTV' else near(la, lo)))
    by = collections.defaultdict(list)
    w, s, e, n = r.detail
    for name, g in r.streets:
        p = g.interpolate(0.5, normalized=True)
        if w <= p.x <= e and s <= p.y <= n: by[' '.join(name.split())].append((p.y, p.x))
    for name, ps in by.items():
        groups = []
        for p in ps:
            hit = [q for q in groups if any(metres(p, o) < 900 for o in q)]
            joined = [p] + [o for q in hit for o in q]
            groups = [q for q in groups if q not in hit] + [joined]
        for q in groups:
            mid = q[len(q) // 2]
            rows.append(('S', name, mid[0], mid[1], near(*mid)))
    rows.sort(key=lambda q: (q[0], q[1], q[2]))
    # Streets go in a file of their own, read only when somebody searches
    streets = os.path.join(os.path.dirname(path), 'streets.txt')
    with open(path, 'w', encoding='utf-8') as f, open(streets, 'w', encoding='utf-8') as g:
        for k, name, la, lo, by_ in rows: (g if k == 'S' else f).write(f'{k}\t{name}\t{round(la * 1e5)}\t{round(lo * 1e5)}\t{by_}\n')
    print('places', dict(collections.Counter(q[0] for q in rows)))


def main():
    a = argparse.ArgumentParser()
    a.add_argument('--lat', type=float, required=True); a.add_argument('--lon', type=float, required=True); a.add_argument('--km', type=float, default=25)
    a.add_argument('--out', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), '../app/assets'))
    a.add_argument('files', nargs='+')
    o = a.parse_args()
    dy = o.km / 111.195; dx = dy / math.cos(math.radians(o.lat))
    detail = (o.lon - dx, o.lat - dy, o.lon + dx, o.lat + dy)
    r = Read(detail)
    for f in o.files:
        print('reading', f, flush=True)
        r.apply_file(f, locations=True)
        # Detail-only kinds outside the detail box are of no use
        d = box(*detail)
        r.lines = [q for q in r.lines if q[0] in LEVELS[9][0] and not q[3] or q[2].intersects(d)]
        r.areas = [q for q in r.areas if q[0] in LEVELS[9][0] or q[2].intersects(d)]
        print(len(r.lines), 'lines', len(r.areas), 'areas', len(r.points), 'points', r.lost, 'skipped')
    r.wlines = [(c, n, project(g), t) for c, n, g, t in r.lines]
    r.wareas = [(c, n, project(g)) for c, n, g in r.areas]
    bs = shapely.total_bounds([g for _, _, g, _ in r.lines])
    whole = (min(bs[0], detail[0]), min(bs[1], detail[1]), max(bs[2], detail[2]), max(bs[3], detail[3]))
    tiles = build(r, detail, whole)
    keys = sorted(tiles)
    head = b'WEM1' + struct.pack('>6d', o.lat, o.lon, detail[1], detail[0], detail[3], detail[2]) + struct.pack('>i', len(keys))
    at = len(head) + 17 * len(keys)
    index = bytearray()
    for k in keys: index += struct.pack('>biiii', *k, at, len(tiles[k])); at += len(tiles[k])
    with open(os.path.join(o.out, 'map.bin'), 'wb') as f:
        f.write(head + index)
        for k in keys: f.write(tiles[k])
    print(f'map.bin {at / 1e6:.2f} MB')
    write_places(r, os.path.join(o.out, 'places.txt'))


if __name__ == '__main__': main()
