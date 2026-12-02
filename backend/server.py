"""Where I Park sync endpoint. Stdlib only.

Sign-in (per device, PKCE-style so a hijacked whereipark:// link is useless):
  GET  /login?challenge=C&device=D  behind Google SSO (Caddy) -> page that opens whereipark://auth?code=X
  POST /token {code, verifier}      sha256(verifier) must equal C -> {"token": T}
Tokens are stored hashed and expire after TOKEN_TTL of no use. Revoke one: delete its entry in tokens.json in the data volume.

Spots (need `Authorization: Bearer T`):
  GET    /spots        -> {"<vehicleId>": {spot}, ...}
  PUT    /spots/<id>   -> create or replace one spot (idempotent, so retries are safe)
  DELETE /spots/<id>   -> forget one vehicle
"""
import base64
import hashlib
import hmac
import json
import os
import re
import secrets
import threading
import time
from html import escape
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, quote, urlsplit

DATA_DIR = os.environ.get("PARK_DATA", "/data")
SPOTS = "spots.json"
TOKENS = "tokens.json"
TOKEN_TTL = 30 * 86400  # unused for 30 days -> signed out
CODE_TTL = 120
ID_PATH = re.compile(r"^/spots/([A-Za-z0-9_-]{1,64})$")
MAX_SPOTS = 50  # caps disk use; far above any real number of vehicles
CHALLENGE = re.compile(r"^[A-Za-z0-9_-]{43}$")  # base64url(sha256)

codes = {}  # one-time login codes: code -> (challenge, device, expires). Memory only: they live 2 minutes.
lock = threading.Lock()  # guards codes + the JSON files. Never held during network I/O, so a slow client blocks no one.


def b64(raw):
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode()


def sha(text):
    return b64(hashlib.sha256(text.encode()).digest())


def load(name):
    try:
        with open(os.path.join(DATA_DIR, name)) as f:
            return json.load(f)
    except FileNotFoundError:
        return {}


def store(name, data):
    path = os.path.join(DATA_DIR, name)
    with open(path + ".tmp", "w") as f:
        json.dump(data, f)
    os.replace(path + ".tmp", path)  # atomic: a crash mid-write never leaves a half file


def valid_spot(vid, s):
    return (
        isinstance(s, dict)
        and s.get("id") == vid
        and isinstance(s.get("name"), str)
        and all(isinstance(s.get(k), (int, float)) and not isinstance(s.get(k), bool) for k in ("lat", "lng", "savedAtMillis"))
        and -90 <= s["lat"] <= 90
        and -180 <= s["lng"] <= 180
    )


def reject_constant(name):
    raise ValueError(name)  # NaN/Infinity: json.loads accepts them, but they'd be stored as invalid JSON


LOGIN_PAGE = """<!doctype html><meta name="viewport" content="width=device-width"><title>Where I Park</title>
<p style="font:1.2em sans-serif;text-align:center;margin-top:3em">
<a href="{href}">Open Where I Park to finish signing in</a></p>
<script>location.href = {js}</script>"""


class Handler(BaseHTTPRequestHandler):
    timeout = 10  # a client that stalls mid-request gives up its thread after this

    def reply(self, code, body=None, content_type="application/json"):
        raw = b"" if body is None else (body.encode() if isinstance(body, str) else json.dumps(body).encode())
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(raw)

    def read_json(self):
        length = int(self.headers.get("Content-Length") or 0)
        if not 0 < length <= 4096:
            return None
        try:
            return json.loads(self.rfile.read(length), parse_constant=reject_constant)
        except (ValueError, OSError):  # bad JSON, NaN/Infinity, or the client timed out
            return None

    def authorized(self):
        header = self.headers.get("Authorization", "")
        if header.startswith("Bearer "):
            now = time.time()
            with lock:
                tokens = load(TOKENS)
                entry = tokens.get(sha(header[7:]))
                if entry and entry["expires"] > now:
                    if entry["expires"] - now < TOKEN_TTL - 86400:  # slide the expiry, at most one write a day
                        entry["expires"] = now + TOKEN_TTL
                        store(TOKENS, {k: v for k, v in tokens.items() if v["expires"] > now})
                    return True
        self.reply(401, {"error": "unauthorized"})
        return False

    def do_GET(self):
        url = urlsplit(self.path)
        if url.path == "/login":
            return self.login(parse_qs(url.query))
        if not self.authorized():
            return
        if url.path != "/spots":
            return self.reply(404)
        with lock:
            spots = load(SPOTS)
        self.reply(200, spots)

    def login(self, query):
        # Only reachable after Google SSO: Caddy runs forward_auth for park's /login.
        challenge = query.get("challenge", [""])[0]
        device = query.get("device", ["unknown"])[0][:64]
        if not CHALLENGE.match(challenge):
            return self.reply(400)
        now = time.time()
        code = b64(secrets.token_bytes(32))
        with lock:
            for c in [c for c, (_, _, exp) in codes.items() if exp < now]:
                del codes[c]
            codes[code] = (challenge, device, now + CODE_TTL)
        href = "whereipark://auth?code=" + quote(code)
        self.reply(200, LOGIN_PAGE.format(href=escape(href), js=json.dumps(href)), "text/html; charset=utf-8")

    def do_POST(self):
        if urlsplit(self.path).path != "/token":
            return self.reply(404)
        body = self.read_json()
        if not isinstance(body, dict) or not isinstance(body.get("code"), str) or not isinstance(body.get("verifier"), str):
            return self.reply(400)
        with lock:
            entry = codes.pop(body["code"], None)  # one-time, even on a failed attempt
        if not entry or entry[2] < time.time() or not hmac.compare_digest(sha(body["verifier"]), entry[0]):
            return self.reply(400, {"error": "invalid code"})
        token = b64(secrets.token_bytes(32))
        now = time.time()
        with lock:
            tokens = {k: v for k, v in load(TOKENS).items() if v["expires"] > now}
            tokens[sha(token)] = {"device": entry[1], "created": int(now), "expires": now + TOKEN_TTL}
            store(TOKENS, tokens)
        self.reply(200, {"token": token})

    def do_PUT(self):
        if not self.authorized():
            return
        m = ID_PATH.match(self.path)
        spot = self.read_json()
        if not m or not valid_spot(m[1], spot):
            return self.reply(400)
        with lock:
            spots = load(SPOTS)
            full = m[1] not in spots and len(spots) >= MAX_SPOTS
            if not full:
                spots[m[1]] = spot
                store(SPOTS, spots)
        if full:
            return self.reply(409, {"error": "too many vehicles"})
        self.reply(204)

    def do_DELETE(self):
        if not self.authorized():
            return
        m = ID_PATH.match(self.path)
        if not m:
            return self.reply(404)
        with lock:
            spots = load(SPOTS)
            if spots.pop(m[1], None) is not None:
                store(SPOTS, spots)
        self.reply(204)


if __name__ == "__main__":
    # ponytail: one thread per connection, unbounded; Caddy + CrowdSec in front. Cap with a semaphore if floods show up.
    ThreadingHTTPServer(("0.0.0.0", 8000), Handler).serve_forever()
