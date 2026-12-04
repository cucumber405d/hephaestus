#!/usr/bin/env python3
"""Stand-in for OpenBao and the local registry in scripts/test/lib-test.sh: answers on 127.0.0.1:<port>.
  GET  /v1/sys/seal-status          -> {"sealed": <SEALED>, "initialized": true}
  HEAD /v2/<repo>/manifests/<ref>   -> 200 if <ref> is in KNOWN (comma-separated), else 404
"""
import http.server, json, os, sys

class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        if self.path == "/v1/sys/seal-status":
            body = json.dumps({"sealed": os.environ.get("SEALED") == "true", "initialized": True}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        else:
            self.send_response(404)
            self.end_headers()

    def do_HEAD(self):
        ref = self.path.rsplit("/", 1)[-1]
        known = os.environ.get("KNOWN", "").split(",")
        self.send_response(200 if self.path.startswith("/v2/") and ref in known else 404)
        if ref in known:
            self.send_header("Docker-Content-Digest", ref)
        self.end_headers()

http.server.HTTPServer(("127.0.0.1", int(sys.argv[1])), Handler).serve_forever()
