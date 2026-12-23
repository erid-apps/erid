"""Servidor HTTP local con fallos inyectables."""

import gzip
import hashlib
import ssl
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit


class Server:
    """faults se consulta en cada petición; los de un solo uso se retiran al aplicarse."""

    def __init__(self, repo, tls=None):
        self.repo = repo
        self.faults = {}
        self.log = []  # (ruta, cabeceras)
        self.release = threading.Event()
        self.gate = threading.Event()    # reanuda un cuerpo detenido a mitad
        self.gated = threading.Event()   # el cuerpo ya está detenido
        server = self

        class Handler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, *args):
                pass

            def do_GET(self):
                # Como proxy llega la URI absoluta; se sirve solo por su ruta.
                self.raw_path = self.path
                self.path = urlsplit(self.path).path
                server.log.append((self.path[1:], self.headers))  # sin distinguir mayúsculas
                try:
                    server.handle(self)
                except (BrokenPipeError, ConnectionResetError):
                    self.close_connection = True

        self.http = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.http.daemon_threads = True
        scheme = "http"
        if tls:
            context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            context.load_cert_chain(*tls)
            # El handshake se hace en el hilo de cada conexión, no al aceptarla.
            self.http.socket = context.wrap_socket(self.http.socket, server_side=True, do_handshake_on_connect=False)
            self.http.handle_error = lambda *args: None
            scheme = "https"
        self.port = self.http.server_address[1]
        self.url = f"{scheme}://127.0.0.1:{self.port}"
        threading.Thread(target=self.http.serve_forever, daemon=True).start()

    def close(self):
        self.release.set()
        self.gate.set()
        self.http.shutdown()
        self.http.server_close()

    def target_requests(self):
        return [headers for path, headers in self.log if path.startswith("targets/")]

    def reply(self, handler, status, headers=None, body=b"", declared=None):
        handler.send_response(status)
        for key, value in (headers or {}).items():
            handler.send_header(key, value)
        handler.send_header("Content-Length", str(len(body) if declared is None else declared))
        handler.end_headers()
        handler.wfile.write(body)

    def handle(self, handler):
        path, faults = handler.path[1:], self.faults
        if "proxy_status" in faults:
            return self.reply(handler, faults["proxy_status"], {"Proxy-Authenticate": 'Basic realm="poc"'})
        mirrored = path.startswith("mirror/")
        path = path.removeprefix("mirror/")
        if path.startswith("metadata/"):
            if faults.get("offline"):
                handler.close_connection = True
                return
            data = self.repo.files.get(path)
            if data is None:
                missing = 403 if faults.get("root_403") and path.endswith(".root.json") else 404
                return self.reply(handler, missing)
            name = path.removeprefix("metadata/")
            if faults.get("redirect_metadata") and not mirrored:
                return self.reply(handler, 302, {"Location": f"/mirror/{path}"})
            if "meta_delay" in faults:
                self.release.wait(faults["meta_delay"])
            if faults.get("stall_metadata") == name:
                self.reply(handler, 200, body=data[:20], declared=len(data))
                handler.wfile.flush()
                self.release.wait(150)
                handler.close_connection = True
                return
            if faults.get("blackhole_after") and name.endswith(faults["blackhole_after"]):
                faults["blackhole"]()
                handler.close_connection = True
            if faults.get("gzip_metadata"):
                return self.reply(handler, 200, {"Content-Encoding": "gzip"}, gzip.compress(data))
            return self.reply(handler, 200, body=data)

        data = self.repo.files.get(path)
        if data is None:
            return self.reply(handler, 404)
        hook = faults.pop("before_reply", None)
        if hook:
            hook()
        if faults.get("redirect") and not mirrored:
            return self.reply(handler, 302, {"Location": f"/mirror/{path}"})
        if "silent" in faults:
            self.release.wait(faults["silent"])
            handler.close_connection = True
            return
        etag = faults.get("etag", f'"{hashlib.sha256(data).hexdigest()}"')
        if faults.get("corrupt"):
            data = bytes([data[0] ^ 0xFF]) + data[1:]
        data += faults.get("extra", b"")
        headers = {"ETag": etag} if etag else {}

        start = 0
        requested = handler.headers.get("Range")
        if requested and not faults.get("ignore_range") and handler.headers.get("If-Range") == etag:
            start = int(requested.removeprefix("bytes=").rstrip("-"))
        if requested and faults.pop("force_416", False):
            return self.reply(handler, 416, {"Content-Range": f"bytes */{len(data)}"})

        status, body = 200, data
        if "content_encoding" in faults:
            headers["Content-Encoding"] = faults["content_encoding"]
        if faults.get("unsolicited_206") and not requested:
            headers["Content-Range"] = f"bytes 0-{len(data) - 1}/{len(data)}"
            return self.reply(handler, 206, headers, data)
        if start:
            end = min(len(data), start + faults.get("chunk_206", len(data)))
            body, status = data[start:end], 206
            shown_start = start + faults.get("range_delta", 0)
            total = faults.get("range_total", len(data))
            headers["Content-Range"] = f"bytes {shown_start}-{end - 1}/{total}"
            if "etag_206" in faults:
                headers.pop("ETag", None)
                if faults["etag_206"]:
                    headers["ETag"] = faults["etag_206"]
            if faults.get("multipart"):
                headers["Content-Type"] = "multipart/byteranges; boundary=poc"

        cut = faults.pop("cut_after", None)
        if cut is not None:
            self.reply(handler, status, headers, body[:cut], declared=len(body))
            handler.close_connection = True
            return
        stall = faults.pop("stall_after", None)
        if stall is not None:
            self.reply(handler, status, headers, body[:stall], declared=len(body))
            handler.wfile.flush()
            self.release.wait(faults.get("stall_seconds", 20))
            handler.close_connection = True
            return
        gate = faults.pop("gate_after", None)
        if gate is not None:
            self.reply(handler, status, headers, body[:gate], declared=len(body))
            handler.wfile.flush()
            self.gated.set()
            self.gate.wait(25)
            handler.wfile.write(body[gate:])
            return
        drip = faults.pop("drip", None)
        if drip is not None:
            pieces, gap = drip
            size = len(body) // pieces
            self.reply(handler, status, headers, body[:size], declared=len(body))
            for index in range(1, pieces):
                handler.wfile.flush()
                time.sleep(gap)
                handler.wfile.write(body[index * size: None if index == pieces - 1 else (index + 1) * size])
            return
        self.reply(handler, status, headers, body)
