from http.client import HTTPConnection
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path

HOST = "127.0.0.1"
PORT = 18082
GATEWAY_PORT = 8080
MAX_BODY_BYTES = 65536
MAX_RESPONSE_BYTES = 4 * 1024 * 1024
STATIC_FILES = {
    "/": ("index.html", "text/html; charset=utf-8"),
    "/index.html": ("index.html", "text/html; charset=utf-8"),
    "/styles.css": ("styles.css", "text/css; charset=utf-8"),
    "/app.js": ("app.js", "text/javascript; charset=utf-8"),
    "/markdown.js": ("markdown.js", "text/javascript; charset=utf-8"),
}
ROOT = Path(__file__).resolve().parent


class DemoHandler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path.startswith("/api/support-bot/"):
            self.proxy()
        else:
            self.static_file()

    def do_POST(self):
        if self.path.startswith("/api/support-bot/"):
            self.proxy()
        else:
            self.json_error(404, "NOT_FOUND")

    def do_PUT(self):
        if self.path.startswith("/api/support-bot/"):
            self.proxy()
        else:
            self.json_error(404, "NOT_FOUND")

    def do_PATCH(self):
        if self.path.startswith("/api/support-bot/"):
            self.proxy()
        else:
            self.json_error(404, "NOT_FOUND")

    def static_file(self):
        resource = STATIC_FILES.get(self.path)
        if resource is None:
            self.json_error(404, "NOT_FOUND")
            return
        filename, content_type = resource
        body = (ROOT / filename).read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        self.wfile.write(body)

    def proxy(self):
        try:
            body = self.request_body()
        except ValueError:
            self.json_error(400, "INVALID_CONTENT_LENGTH")
            return
        except OverflowError:
            self.json_error(413, "REQUEST_TOO_LARGE")
            return
        try:
            connection = HTTPConnection(HOST, GATEWAY_PORT, timeout=170)
            headers = {}
            for name in ("Authorization", "Content-Type"):
                value = self.headers.get(name)
                if value:
                    headers[name] = value
            connection.request(self.command, self.path, body=body, headers=headers)
            response = connection.getresponse()
            response_body = response.read(MAX_RESPONSE_BYTES + 1)
            if len(response_body) > MAX_RESPONSE_BYTES:
                self.json_error(502, "GATEWAY_RESPONSE_TOO_LARGE")
                return
            self.send_response(response.status)
            for name in ("Content-Type", "Cache-Control"):
                value = response.getheader(name)
                if value:
                    self.send_header(name, value)
            self.send_header("Content-Length", str(len(response_body)))
            self.end_headers()
            self.wfile.write(response_body)
        except (OSError, TimeoutError):
            self.json_error(502, "GATEWAY_UNAVAILABLE")
        finally:
            if "connection" in locals():
                connection.close()

    def request_body(self):
        if self.command == "GET":
            return None
        length_header = self.headers.get("Content-Length")
        if length_header is None:
            return b""
        try:
            length = int(length_header)
        except ValueError:
            raise ValueError("Invalid Content-Length")
        if length < 0 or length > MAX_BODY_BYTES:
            raise OverflowError("Request body too large")
        return self.rfile.read(length)

    def json_error(self, status, code):
        body = json.dumps({"code": code}, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, format, *args):
        pass


class DemoServer(ThreadingHTTPServer):
    def handle_error(self, request, client_address):
        pass


if __name__ == "__main__":
    print(f"Демочат: http://{HOST}:{PORT}/")
    print(f"API проксируется только на http://{HOST}:{GATEWAY_PORT}/api/support-bot/**")
    DemoServer((HOST, PORT), DemoHandler).serve_forever()
