"""Disposable HTTPS JWKS server. Signing keys and token issuance stay with the test operator."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import ssl

class Identity(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path != '/jwks':
            self.send_error(404)
            return
        body = Path('/fixture/jwks.json').read_bytes()
        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

if __name__ == '__main__':
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain('/fixture/server.pem', '/fixture/server.key')
    server = ThreadingHTTPServer(('0.0.0.0', 8443), Identity)
    server.socket = context.wrap_socket(server.socket, server_side=True)
    server.serve_forever()
