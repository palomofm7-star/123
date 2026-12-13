#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Servidor de radio de PRUEBA para CyberRadio (solo desarrollo local; no lo expongas a Internet).

Uso:
    python3 test_radio_server.py cancion.mp3 [--port 8000] [--bitrate 128] [--lrc cancion.lrc]

Endpoints:
    http://localhost:8000/live      Radio "en vivo" infinita: tu MP3 en bucle a velocidad real,
                                    con metadatos ICY (el título cambia cada 20 s).
                                    -> estación normal (modo "live") en stations.json
    http://localhost:8000/file.mp3  Tu MP3 como archivo estático con soporte HTTP Range.
                                    -> estación con "mode": "loop" y "durationSeconds": <duración>
    /lyrics.lrc                     La letra indicada con --lrc (para probar "lyricsUrl").
    /stream.pls  /stream.m3u        Listas de reproducción que apuntan a /live (el mod las resuelve solo).
    /hls.m3u8  /aac  /page.html     Casos NO soportados: el mod debe mostrar SIN SEÑAL con un motivo claro.
"""
import argparse
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TITLES = ["Test Artist - Neon Rain", "Test Artist - Chrome Skyline", "Glitch Unit - Static Heart"]
TITLE_EVERY_S = 20
METAINT = 16000
BITRATES_V1_L3 = [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320]

FULL = b""          # el archivo tal cual (para /file.mp3)
AUDIO = b""         # sin la etiqueta ID3v2 (para repetirlo en bucle en /live)
BYTES_PER_SEC = 16000.0
LRC_TEXT = ""      # letras opcionales (--lrc) servidas en /lyrics.lrc


def strip_id3v2(data: bytes) -> bytes:
    if data[:3] == b"ID3" and len(data) > 10:
        size = (data[6] & 0x7F) << 21 | (data[7] & 0x7F) << 14 | (data[8] & 0x7F) << 7 | (data[9] & 0x7F)
        return data[10 + size:]
    return data


def detect_bitrate_kbps(audio: bytes, fallback: int) -> int:
    """Lee el bitrate del primer frame MPEG-1 Layer III (CBR). Si no puede, usa el valor por defecto."""
    for i in range(min(len(audio) - 4, 200000)):
        if audio[i] == 0xFF and (audio[i + 1] & 0xFE) == 0xFA:  # sync + MPEG1 + Layer III
            idx = (audio[i + 2] >> 4) & 0x0F
            if 0 < idx < 15:
                return BITRATES_V1_L3[idx]
    return fallback


def icy_block(title: str) -> bytes:
    payload = ("StreamTitle='%s';" % title.replace("'", " ")).encode("utf-8")
    blocks = (len(payload) + 15) // 16
    return bytes([blocks]) + payload.ljust(blocks * 16, b"\0")


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.0"
    server_version = "CyberRadioTest/1.0"

    def log_message(self, fmt, *args):
        sys.stderr.write("[test-radio] %s\n" % (fmt % args))

    def do_HEAD(self):
        if self.path.startswith("/file.mp3"):
            self.send_response(200)
            self.send_header("Content-Type", "audio/mpeg")
            self.send_header("Content-Length", str(len(FULL)))
            self.send_header("Accept-Ranges", "bytes")
            self.end_headers()
        elif self.path.startswith("/live"):
            self.send_response(200)
            self.send_header("Content-Type", "audio/mpeg")
            self.end_headers()
        else:
            self.send_error(404)

    def do_GET(self):
        try:
            if self.path.startswith("/live"):
                self.serve_live()
            elif self.path.startswith("/file.mp3"):
                self.serve_file()
            elif self.path.startswith("/lyrics.lrc"):    # letras de prueba (opción --lrc)
                self.reply_text(LRC_TEXT, "text/plain; charset=utf-8")
            elif self.path.startswith("/stream.pls"):   # lista PLS que apunta a /live
                self.reply_text("[playlist]\nNumberOfEntries=1\nFile1=http://%s/live\nTitle1=Test\nLength1=-1\nVersion=2\n" % self.headers.get("Host"), "audio/x-scpls")
            elif self.path.startswith("/stream.m3u8") or self.path.startswith("/hls.m3u8"):  # HLS (no soportado)
                self.reply_text("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\nseg0.ts\n", "application/vnd.apple.mpegurl")
            elif self.path.startswith("/stream.m3u"):   # lista M3U que apunta a /live
                self.reply_text("#EXTM3U\n#EXTINF:-1,Test\nhttp://%s/live\n" % self.headers.get("Host"), "audio/x-mpegurl")
            elif self.path.startswith("/aac"):          # AAC (no soportado)
                self.send_response(200)
                self.send_header("Content-Type", "audio/aacp")
                self.end_headers()
                self.wfile.write(b"\xff\xf1" + bytes(range(256)) * 8)
            elif self.path.startswith("/page.html"):    # una página web, no un stream
                self.reply_text("<html><body>no soy un stream</body></html>", "text/html")
            else:
                self.send_error(404)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            pass  # el cliente cerró la conexión: normal al cambiar de estación

    def reply_text(self, text, content_type):
        data = text.encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def serve_live(self):
        want_icy = self.headers.get("Icy-MetaData") == "1"
        self.send_response(200)
        self.send_header("Content-Type", "audio/mpeg")
        self.send_header("icy-name", "CyberRadio Test")
        if want_icy:
            self.send_header("icy-metaint", str(METAINT))
        self.send_header("Cache-Control", "no-cache")
        self.end_headers()

        chunk = METAINT if want_icy else 4096
        start = time.time()
        sent = 0
        pos = 0
        last_title = None
        burst = 4  # como Icecast: al conectar manda unos segundos de golpe y luego sigue a tiempo real
        while True:
            part = bytearray()
            while len(part) < chunk:
                need = chunk - len(part)
                part += AUDIO[pos:pos + need]
                pos = (pos + need) % len(AUDIO)
            self.wfile.write(bytes(part))
            sent += len(part)
            if want_icy:
                title = TITLES[int((time.time() - start) // TITLE_EVERY_S) % len(TITLES)]
                if title != last_title:
                    self.wfile.write(icy_block(title))
                    last_title = title
                else:
                    self.wfile.write(b"\0")  # longitud 0: sin cambios
            if burst > 0:
                burst -= 1
            else:
                delay = start + sent / BYTES_PER_SEC - time.time()
                if delay > 0:
                    time.sleep(delay)

    def serve_file(self):
        total = len(FULL)
        start, end, status = 0, total - 1, 200
        rng = self.headers.get("Range")
        if rng and rng.startswith("bytes="):
            a, _, b = rng[6:].split(",")[0].partition("-")
            start = int(a) if a else 0
            end = min(int(b), total - 1) if b else total - 1
            if start >= total:
                self.send_response(416)
                self.send_header("Content-Range", "bytes */%d" % total)
                self.end_headers()
                return
            status = 206
        self.send_response(status)
        self.send_header("Content-Type", "audio/mpeg")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        if status == 206:
            self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, total))
        self.end_headers()
        self.wfile.write(FULL[start:end + 1])


def main():
    global FULL, AUDIO, BYTES_PER_SEC, LRC_TEXT
    ap = argparse.ArgumentParser(description="Servidor de radio de prueba para CyberRadio")
    ap.add_argument("mp3", help="archivo MP3 (preferiblemente CBR)")
    ap.add_argument("--port", type=int, default=8000)
    ap.add_argument("--bitrate", type=int, default=128, help="kbps si no se puede detectar")
    ap.add_argument("--lrc", help="archivo .lrc con la letra de la canción (se sirve en /lyrics.lrc)")
    args = ap.parse_args()
    with open(args.mp3, "rb") as f:
        FULL = f.read()
    AUDIO = strip_id3v2(FULL)
    if args.lrc:
        with open(args.lrc, encoding="utf-8") as f:
            LRC_TEXT = f.read()
    kbps = detect_bitrate_kbps(AUDIO, args.bitrate)
    BYTES_PER_SEC = kbps * 1000 / 8.0
    dur = len(AUDIO) / BYTES_PER_SEC
    print("[test-radio] %s: %d kbps, duración aprox. %.1f s" % (args.mp3, kbps, dur))
    print("[test-radio] /live -> modo live   |   /file.mp3 -> modo loop (durationSeconds ~ %d)" % round(dur))
    srv = ThreadingHTTPServer(("0.0.0.0", args.port), Handler)
    srv.daemon_threads = True
    print("[test-radio] escuchando en http://localhost:%d" % args.port)
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
