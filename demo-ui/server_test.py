import http.client
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import threading
import time
import unittest

import server


class QuietThreadingServer(ThreadingHTTPServer):
    daemon_threads = True

    def handle_error(self, request, client_address):
        pass


class DelayedGatewayHandler(BaseHTTPRequestHandler):
    def do_POST(self):
        time.sleep(16)
        body = b'{"code":"OK"}'
        try:
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def log_message(self, format, *args):
        pass


class WriteGatewayHandler(BaseHTTPRequestHandler):
    methods = []

    def do_PUT(self):
        self.respond()

    def do_PATCH(self):
        self.respond()

    def respond(self):
        type(self).methods.append(self.command)
        body = b'{"code":"OK"}'
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, format, *args):
        pass


class DemoProxyTest(unittest.TestCase):
    def test_markdown_script_is_served(self):
        demo = QuietThreadingServer((server.HOST, 0), server.DemoHandler)
        demo_thread = threading.Thread(target=demo.serve_forever, daemon=True)
        demo_thread.start()
        connection = http.client.HTTPConnection(server.HOST, demo.server_address[1], timeout=5)
        try:
            connection.request("GET", "/markdown.js")
            response = connection.getresponse()
            body = response.read()

            self.assertEqual(200, response.status)
            self.assertEqual("text/javascript; charset=utf-8", response.getheader("Content-Type"))
            self.assertEqual("no-store", response.getheader("Cache-Control"))
            self.assertEqual((server.ROOT / "markdown.js").read_bytes(), body)
        finally:
            connection.close()
            demo.shutdown()
            demo.server_close()
            demo_thread.join(timeout=2)

    def test_delayed_gateway_response_is_proxied_after_fifteen_seconds(self):
        gateway = QuietThreadingServer((server.HOST, 0), DelayedGatewayHandler)
        gateway_thread = threading.Thread(target=gateway.serve_forever, daemon=True)
        gateway_thread.start()
        demo = QuietThreadingServer((server.HOST, 0), server.DemoHandler)
        demo_thread = threading.Thread(target=demo.serve_forever, daemon=True)
        original_gateway_port = server.GATEWAY_PORT
        server.GATEWAY_PORT = gateway.server_address[1]
        demo_thread.start()
        connection = http.client.HTTPConnection(server.HOST, demo.server_address[1], timeout=25)
        started = time.monotonic()
        try:
            connection.request("POST", "/api/support-bot/dialogs", body=b"{}",
                               headers={"Content-Type": "application/json"})
            response = connection.getresponse()
            body = response.read()
            elapsed = time.monotonic() - started

            self.assertEqual(200, response.status)
            self.assertGreaterEqual(elapsed, 15)
            self.assertEqual(b'{"code":"OK"}', body)
            self.assertEqual("application/json; charset=utf-8", response.getheader("Content-Type"))
            self.assertEqual("no-store", response.getheader("Cache-Control"))
        finally:
            connection.close()
            server.GATEWAY_PORT = original_gateway_port
            demo.shutdown()
            demo.server_close()
            gateway.shutdown()
            gateway.server_close()
            demo_thread.join(timeout=2)
            gateway_thread.join(timeout=2)

    def test_put_and_patch_are_proxied(self):
        WriteGatewayHandler.methods = []
        gateway = QuietThreadingServer((server.HOST, 0), WriteGatewayHandler)
        demo = QuietThreadingServer((server.HOST, 0), server.DemoHandler)
        gateway_thread = threading.Thread(target=gateway.serve_forever, daemon=True)
        demo_thread = threading.Thread(target=demo.serve_forever, daemon=True)
        original_gateway_port = server.GATEWAY_PORT
        server.GATEWAY_PORT = gateway.server_address[1]
        gateway_thread.start()
        demo_thread.start()
        try:
            for method in ("PUT", "PATCH"):
                connection = http.client.HTTPConnection(server.HOST, demo.server_address[1], timeout=5)
                connection.request(method, "/api/support-bot/messages/test", body=b"{}",
                                   headers={"Content-Type": "application/json"})
                response = connection.getresponse()
                self.assertEqual(200, response.status)
                self.assertEqual(b'{"code":"OK"}', response.read())
                connection.close()
            self.assertEqual(["PUT", "PATCH"], WriteGatewayHandler.methods)
        finally:
            server.GATEWAY_PORT = original_gateway_port
            demo.shutdown()
            demo.server_close()
            gateway.shutdown()
            gateway.server_close()
            demo_thread.join(timeout=2)
            gateway_thread.join(timeout=2)


if __name__ == "__main__":
    unittest.main()
