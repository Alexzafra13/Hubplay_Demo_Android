"""Servidor HubPlay de mentira para medir la app en el emulador.

    python tools/tvperf/fakeserver.py [--delay MS] [--slow RUTA=MS ...]

Escucha en 127.0.0.1:8097; el emulador lo ve como http://10.0.2.2:8097.
Catálogo e imágenes inventados, retardo fijo por petición (red + servidor) y
un registro con la hora de cada petición y cuántas iban a la vez: sirve para
ver qué se pide de más, qué va en fila y qué bloquea una pantalla.
Emparejar: la app pide el código y aquí se aprueba solo.

Con --video CARPETA también se reproduce: movie.mp4 para películas, episodios
y online, y live.m3u8 + live*.ts (HLS de ffmpeg, en bucle) para los canales.
"""
import argparse
import json
import os
import random
import struct
import threading
import time
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

TICKS = 10_000_000
LIVE_SEGMENT_S = 4
ADJ = ["Último", "Eterno", "Salvaje", "Secreto", "Rojo", "Perdido", "Azul", "Frágil"]
NOUN = ["Verano", "Faro", "Viaje", "Reino", "Invierno", "Puerto", "Camino", "Bosque", "Espejo"]
API = "/api/v1/"
STARTED = time.time()
lock = threading.Lock()
in_flight = 0
images = {}


def img(kind, key):
    return f"/api/v1/images/file/{kind}-{key}"


def item(kind, n):
    rnd = random.Random(f"{kind}{n}")
    title = f"{rnd.choice(NOUN)} {rnd.choice(ADJ)} {n}"
    return {
        "id": f"{kind}-{n}", "type": kind, "title": title, "year": 1980 + n % 46,
        "community_rating": round(rnd.uniform(5, 9), 1), "duration_ticks": (80 + n % 60) * 60 * TICKS,
        "poster_url": img("poster", f"{kind}{n}"), "backdrop_url": img("backdrop", f"{kind}{n}"),
        "overview": "Una historia inventada para probar la aplicación. " * 4, "genres": ["Drama", "Aventura"],
        "user_data": {"played": n % 7 == 0, "is_favorite": n % 5 == 0},
    }


def episode(series, season, n):
    return {**item("episode", series * 100 + season * 10 + n), "title": f"Capítulo {n}", "season_number": season,
            "episode_number": n, "parent_id": f"season-{series}-{season}"}


def continue_watching():
    out = []
    for n in range(1, 9):
        base = item("movie", n * 3)
        out.append({**base, "position_ticks": base["duration_ticks"] // 3,
                    "user_data": {"progress": {"position_ticks": base["duration_ticks"] // 3, "percentage": 33.0}}})
    return out


def listing(kind, start, count, total=600):
    return [item(kind, n) for n in range(start, min(start + count, total))]


def live(n):
    return {"channel_id": f"ch-{n}", "channel_name": f"Canal {n}", "logo_initials": f"C{n}", "logo_bg": "#204060",
            "logo_fg": "#ffffff", "program_title": f"Programa {n}"}


def channel(n):
    return {"id": f"ch-{n}", "name": f"Canal {n}", "number": n, "group_name": ["Cine", "Deportes", "Noticias"][n % 3],
            "logo_initials": f"C{n}", "logo_bg": "#204060", "logo_fg": "#ffffff", "library_id": "lib-tv"}


def detail(item_id):
    kind, _, rest = item_id.partition("-")
    n = int(rest.split("-")[0]) if rest.split("-")[0].isdigit() else 1
    streams = [{"stream_index": 0, "stream_type": "video", "codec": "hevc", "width": 3840, "height": 2160},
               {"stream_index": 1, "stream_type": "audio", "codec": "eac3", "channels": 6, "language": "spa"}]
    people = [{"id": f"p{i}", "name": f"Persona {i}", "role": "actor", "character": f"Papel {i}"} for i in range(10)]
    return {**item(kind, n), "tagline": "Nada es lo que parece", "media_streams": streams, "people": people}


def children(item_id):
    kind, *nums = item_id.split("-")
    if kind == "series":
        return [{"id": f"season-{nums[0]}-{s}", "type": "season", "title": f"Temporada {s}", "season_number": s}
                for s in (1, 2, 3)]
    if kind == "season":
        return [episode(int(nums[0]), int(nums[1]), e) for e in range(1, 11)]
    return []


def schedule(body):
    """Guía de esos canales: programas de media hora desde hace una hora."""
    start = int(time.time()) // 1800 * 1800 - 3600
    def at(i):
        return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(start + i * 1800))
    return {ch: [{"id": f"{ch}-{i}", "title": f"Programa {i} de {ch}", "description": "Un programa inventado.",
                  "start_time": at(i), "end_time": at(i + 1)} for i in range(12)] for ch in body.get("channels", [])}


def online(n):
    return {**{k: v for k, v in item("movie", n).items() if k in ("title", "year", "overview", "poster_url", "backdrop_url")},
            "id": f"tt{n}", "type": "movie", "rating": "7.5", "source": "online"}


def online_answer(parts, limit, skip):
    """Explorar: filas, búsqueda, ficha, fuentes y cómo reproducir una."""
    if parts == ["home"]:
        return {"rails": [{"id": r, "items": [online(k * 20 + n) for n in range(20)]} for k, r in enumerate(("trending", "new", "top"))],
                "lists": [{"addon": "a1", "addon_name": "Prueba", "type": "movie", "id": "l1", "name": "Lista", "paged": True}],
                "region": "ES"}
    if parts[:2] == ["addons", "list"]:
        return {"items": [online(200 + skip + n) for n in range(limit)], "next": skip + limit if skip < 100 else None}
    if parts[:2] == ["addons", "search"]:
        return [online(n) for n in range(300, 320)]
    if parts[:2] == ["addons", "meta"]:
        n = int(parts[3].removeprefix("tt"))
        return {"title": online(n), "genres": ["Drama"], "runtime": "1h 40min", "related": [online(n + i) for i in range(1, 9)],
                "people": [{"name": f"Persona {i}", "character": f"Papel {i}"} for i in range(8)]}
    if parts[:2] == ["addons", "streams"]:
        return {"candidates": [{"key": f"k{i}", "addon": "Prueba", "label": f"1080p fuente {i}", "langs": ["spa"]} for i in range(4)], "found": 4}
    if parts[:2] == ["addons", "play"]:
        return {"mode": "direct", "url": "/api/v1/stream/online/direct", "duration": 8400}
    return [] if parts == ["me", "online", "continue"] else None


PROFILES = [{"id": "u1", "display_name": "Prueba", "username": "prueba", "role": "admin"},
            {"id": "u2", "display_name": "Peque", "username": "peque", "parent_user_id": "u1", "avatar_color": "#c05020"},
            {"id": "u3", "display_name": "Con PIN", "username": "pin", "parent_user_id": "u1", "has_pin": True}]
SESSIONS = [{"id": "s1", "device_name": "Emulador", "ip_address": "10.0.2.15", "current": True},
            {"id": "s2", "device_name": "Navegador", "ip_address": "10.0.2.2"}]
LIBRARIES = [{"id": "lib-m", "name": "Películas", "content_type": "movies"},
             {"id": "lib-s", "name": "Series", "content_type": "shows"},
             {"id": "lib-tv", "name": "TV", "content_type": "livetv"}]
LAYOUT = {"version": 1, "sections": [
    {"id": "cw", "type": "continue_watching"},
    {"id": "l1", "type": "latest_in_library", "library_id": "lib-m", "library_name": "Películas"},
    {"id": "l2", "type": "latest_in_library", "library_id": "lib-s", "library_name": "Series"},
    {"id": "tv", "type": "live_now"}]}
TOKENS = {"access_token": "fake", "refresh_token": "fake", "token_type": "Bearer", "expires_in": 86400}


def rail(items):
    return {"items": items, "total": len(items)}


def answer(path, query):
    """Cuerpo de `data` para una ruta GET/POST, o None = 404."""
    def q(name, default):
        return query.get(name, [default])[0]
    limit, offset = int(q("limit", 20)), int(q("offset", 0))
    kind = q("type", "movie")
    fixed = {
        "me": lambda: {"id": "u1", "role": "admin", "can_edit_metadata": True},
        "me/home/layout": lambda: LAYOUT, "libraries": lambda: LIBRARIES,
        "me/continue-watching": continue_watching, "me/next-up": lambda: [],
        "me/home/trending": lambda: rail(listing("movie", 40, limit)),
        "me/home/recommended": lambda: rail(listing("movie", 80, limit)),
        "me/home/because-you-watched": lambda: {"seed": {"id": "movie-3", "title": "Faro"}, "items": listing("movie", 120, limit)},
        "me/home/live-now": lambda: rail([live(n) for n in range(limit)]),
        "items/latest": lambda: rail(listing(kind, 0, limit)),
        "items": lambda: rail(listing(kind, offset, limit)),
        "items/search": lambda: listing("movie", offset, limit, 90),
        "collections": lambda: {"collections": [{"id": f"c{n}", "name": f"Saga {n}", "item_count": n + 2,
                                                 "poster_url": img("poster", f"c{n}")} for n in range(12)]},
        "me/peers": lambda: [], "me/peers/continue-watching": lambda: [], "me/peers/recent": lambda: {"items": []},
        "favorites/channels": lambda: [channel(n) for n in range(4)],
        "favorites/channels/ids": lambda: [f"ch-{n}" for n in range(4)],
        "me/iptv/channels": lambda: [channel(n) for n in range(400)],
        "me/channels/continue-watching": lambda: [channel(n) for n in range(5)],
        "hubtv/channels": lambda: [],
        "me/profiles": lambda: PROFILES, "me/sessions": lambda: SESSIONS,
        "auth/switch-profile": lambda: {**TOKENS, "user_id": "u2", "role": "user"},
        "auth/refresh": lambda: TOKENS, "auth/device/poll": lambda: TOKENS,
        "auth/device/start": lambda: {"device_code": "d", "user_code": "ABCD-EFGH", "interval": 1, "expires_in": 600,
                                      "verification_url": "http://10.0.2.2:8097/link"},
    }
    if path in fixed:
        return fixed[path]()
    parts = path.split("/")
    if parts[0] == "items" and len(parts) == 2:
        return detail(parts[1])
    if parts[0] == "items" and parts[-1] == "children":
        return children(parts[1])
    if parts[0] == "items" and parts[-1] == "recommendations":
        return {"items": []}
    if parts[0] == "libraries" and parts[-1] == "channels":
        return [channel(n) for n in range(40)]
    if parts[0] == "collections":
        return {"id": parts[1], "name": f"Saga {parts[1][1:]}", "overview": "Una saga.", "items": listing("movie", 0, 5)}
    if parts[0] == "people":
        return {"id": parts[1], "name": "Persona", "filmography": []}
    if parts[0] == "stream" and parts[-1] == "info":
        return {"method": "DirectPlay", "item_id": parts[1], "container": "mp4"}
    return online_answer(parts, limit, int(q("skip", 0)))


def png(width, rows):
    def chunk(tag, body):
        return struct.pack(">I", len(body)) + tag + body + struct.pack(">I", zlib.crc32(tag + body))
    head = struct.pack(">IIBBBBB", width, len(rows), 8, 2, 0, 0, 0)
    raw = b"".join(b"\0" + row for row in rows)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + chunk(b"IDAT", zlib.compress(raw, 1)) + chunk(b"IEND", b"")


def picture(name, width):
    """Degradado de dos colores con una banda clara, distinto para cada nombre."""
    if (name, width) not in images:
        rnd = random.Random(name)
        width = min(width, 1920)
        height = width * 3 // 2 if name.startswith("poster") else width * 9 // 16
        a, b = ([rnd.randrange(30, 200) for _ in range(3)] for _ in range(2))
        left = rnd.randrange(width // 2)
        rows = []
        for y in range(height):
            color = [p + (q - p) * y // height for p, q in zip(a, b)]
            light = bytes(min(c + 40, 255) for c in color)
            rows.append(bytes(color) * left + light * (width // 4) + bytes(color) * (width - left - width // 4))
        images[(name, width)] = png(width, rows)
    return images[(name, width)]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    args = None

    def log_message(self, *_):
        pass

    def send(self, body, ctype="application/json", code=200):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def events(self):
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.end_headers()
        while True:
            self.wfile.write(b": ping\n\n")
            self.wfile.flush()
            time.sleep(15)

    def video(self, path):
        """Vídeo de --video. True si la ruta era de vídeo."""
        parts = path.split("/")
        if parts[0] == "stream" and parts[-1] == "direct":
            self.file("movie.mp4", "video/mp4")
        elif parts[0] == "channels" and parts[-1] == "stream":
            self.send(self.live_playlist(), "application/vnd.apple.mpegurl")
        elif parts[0] == "live-segment":
            self.file(os.path.basename(parts[1]), "video/mp2t")
        else:
            return False
        return True

    def live_playlist(self):
        """Ventana de seis trozos que avanza con el reloj y da la vuelta al llegar al final."""
        with open(os.path.join(self.args.video, "live.m3u8"), encoding="utf-8") as f:
            names = [line.strip() for line in f if line.strip().endswith(".ts")]
        first = int(time.time() - STARTED) // LIVE_SEGMENT_S
        lines = ["#EXTM3U", "#EXT-X-VERSION:3", f"#EXT-X-TARGETDURATION:{LIVE_SEGMENT_S}", f"#EXT-X-MEDIA-SEQUENCE:{first}",
                 f"#EXT-X-DISCONTINUITY-SEQUENCE:{max(first - 1, 0) // len(names)}"]
        for n in range(first, first + 6):
            if n % len(names) == 0 and n > 0:
                lines.append("#EXT-X-DISCONTINUITY")
            lines += [f"#EXTINF:{LIVE_SEGMENT_S}.0,", f"/api/v1/live-segment/{names[n % len(names)]}"]
        return "\n".join(lines).encode()

    def file(self, name, ctype):
        """Un fichero de --video, con rangos (saltar en la película)."""
        full = os.path.join(self.args.video, name)
        size = os.path.getsize(full)
        wanted = self.headers.get("Range")
        start = int(wanted.removeprefix("bytes=").split("-")[0]) if wanted else 0
        self.send_response(206 if wanted else 200)
        self.send_header("Content-Type", ctype)
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(size - start))
        if wanted:
            self.send_header("Content-Range", f"bytes {start}-{size - 1}/{size}")
        self.end_headers()
        with open(full, "rb") as f:
            f.seek(start)
            while block := f.read(1 << 16):
                self.wfile.write(block)

    def handle_any(self):
        global in_flight
        url = urlparse(self.path)
        path = url.path.removeprefix(API)
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        with lock:
            in_flight += 1
            now = in_flight
        print(f"{time.time() - STARTED:9.3f} x{now:<2} {self.command} {path}{'?' + url.query if url.query else ''}", flush=True)
        try:
            if path == "me/events":
                return self.events()
            time.sleep(self.args.slow.get(path, self.args.delay) / 1000)
            query = parse_qs(url.query)
            if self.args.video and self.command == "GET" and self.video(path):
                return None
            if path.startswith("images/file/"):
                return self.send(picture(path.rsplit("/", 1)[1], int(query.get("w", ["400"])[0])), "image/png")
            if path == "health":
                return self.send(b'{"product":"hubplay","status":"ok","server_id":"fake","version":"fake"}')
            if path == "auth/switch-profile" and json.loads(body)["profile_id"] == "u3" and json.loads(body).get("pin") != "1234":
                return self.send(b'{"error":{"code":"INVALID_CREDENTIALS"}}', code=401)
            data = schedule(json.loads(body)) if path == "channels/schedule" else answer(path, query)
            if data is None and self.command == "GET":
                return self.send(b'{"error":{"code":"NOT_FOUND"}}', code=404)
            return self.send(json.dumps({"data": data}).encode())
        except (ConnectionError, BrokenPipeError):
            return None
        finally:
            with lock:
                in_flight -= 1

    do_GET = do_POST = do_PUT = do_DELETE = handle_any


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--delay", type=int, default=120, help="ms por petición")
    ap.add_argument("--slow", action="append", default=[], metavar="RUTA=MS")
    ap.add_argument("--video", metavar="CARPETA", help="para reproducir: movie.mp4, live.m3u8 y live*.ts")
    ap.add_argument("--port", type=int, default=8097)
    args = ap.parse_args()
    args.slow = {k: int(v) for k, v in (s.split("=") for s in args.slow)}
    Handler.args = args
    ThreadingHTTPServer(("127.0.0.1", args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
