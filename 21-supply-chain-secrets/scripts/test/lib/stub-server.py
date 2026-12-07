#!/usr/bin/env python3
"""Stand-in for OpenBao and the local registry in scripts/test/lib-test.sh: answers on 127.0.0.1:<port>.
  GET  /v1/sys/seal-status          -> {"sealed": <SEALED>, "initialized": <INITIALIZED, default true>}
  PUT  /v1/sys/init                 -> a root token and an unseal key (fixed test values)
  POST /v1/auth/kubernetes/login    -> client token "s.<role>-token"; "<role> <jwt>" appended to the file LOGINS
  POST /v1/auth/token/create        -> a client token (fixed test value)
  POST /v1/auth/token/revoke-self   -> 204; the X-Vault-Token is appended to the file REVOKED
  GET  /v1/secret/data/hephaestus-21/{oauth2,users} -> KV v2 data (fixed test values)
  GET  /v1/sys/mounts, /v1/sys/auth, /v1/transit/keys/cosign-21 -> a configured OpenBao
  HEAD /v2/<repo>/manifests/<ref>   -> 200 if <ref> is in KNOWN (comma-separated), else 404
Every other request: 200 with {} (configuration calls). With REQUESTS set, every PUT and POST
is appended to that file as "<method> <path> <body>".
"""
import http.server, json, os, sys

ROOT_TOKEN = "s.root-token-of-the-stand-in"
UNSEAL_KEY = "unseal-key-of-the-stand-in"
CLIENT_TOKEN = "s.cosign-token-of-the-stand-in"
KV = {"/v1/secret/data/hephaestus-21/oauth2": {"ordering": "ordering-secret-of-the-stand-in"},
      "/v1/secret/data/hephaestus-21/users": {"alice": "alice-password-of-the-stand-in"}}

# what the scripts read back from a configured OpenBao
CONFIG = {"/v1/sys/mounts": {"data": {"secret/": {}, "transit/": {}}},
          "/v1/sys/auth": {"data": {"kubernetes/": {}}},
          "/v1/transit/keys/cosign-21": {"data": {"latest_version": 1, "keys": {"1": {
              "public_key": "-----BEGIN PUBLIC KEY-----\nstand-in\n-----END PUBLIC KEY-----\n"}}}}}


class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def answer(self, code, data=None):
        body = json.dumps(data if data is not None else {}).encode() if code != 204 else b""
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path == "/v1/sys/seal-status":
            self.answer(200, {"sealed": os.environ.get("SEALED") == "true",
                              "initialized": os.environ.get("INITIALIZED", "true") == "true"})
        elif self.path in KV:
            self.answer(200, {"data": {"data": KV[self.path]}})
        elif self.path in CONFIG:
            self.answer(200, CONFIG[self.path])
        elif self.path.startswith("/v1/"):
            self.answer(200)
        else:
            self.answer(404)

    def body(self):
        data = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        if os.environ.get("REQUESTS"):
            with open(os.environ["REQUESTS"], "a") as f:
                f.write(f"{self.command} {self.path} {data.decode().strip()}\n")
        return data

    def do_PUT(self):
        self.body()
        if self.path == "/v1/sys/init":
            self.answer(200, {"root_token": ROOT_TOKEN, "keys_base64": [UNSEAL_KEY]})
        else:
            self.answer(200)

    def do_POST(self):
        data = self.body()
        if self.path == "/v1/auth/kubernetes/login":
            req = json.loads(data or b"{}")
            if os.environ.get("LOGINS"):
                with open(os.environ["LOGINS"], "a") as f:
                    f.write(f"{req.get('role')} {req.get('jwt')}\n")
            self.answer(200, {"auth": {"client_token": f"s.{req.get('role')}-token"}})
        elif self.path == "/v1/auth/token/create":
            self.answer(200, {"auth": {"client_token": CLIENT_TOKEN}})
        elif self.path == "/v1/auth/token/revoke-self":
            with open(os.environ["REVOKED"], "a") as f:
                f.write(self.headers.get("X-Vault-Token", "") + "\n")
            self.answer(204)
        else:
            self.answer(200)

    def do_HEAD(self):
        ref = self.path.rsplit("/", 1)[-1]
        known = os.environ.get("KNOWN", "").split(",")
        self.send_response(200 if self.path.startswith("/v2/") and ref in known else 404)
        if ref in known:
            self.send_header("Docker-Content-Digest", ref)
        self.end_headers()

http.server.HTTPServer(("127.0.0.1", int(sys.argv[1])), Handler).serve_forever()
