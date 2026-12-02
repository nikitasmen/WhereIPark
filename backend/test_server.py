# Run: python3 backend/test_server.py
import json
import socket
import os
import re
import sys
import tempfile
import threading
import time
import urllib.request
from http.server import ThreadingHTTPServer

os.environ["PARK_DATA"] = tempfile.mkdtemp()
sys.path.insert(0, os.path.dirname(__file__))
import server  # noqa: E402

server.Handler.timeout = 0.5
srv = ThreadingHTTPServer(("127.0.0.1", 0), server.Handler)
threading.Thread(target=srv.serve_forever, daemon=True).start()
base = f"http://127.0.0.1:{srv.server_port}"


def call(method, path, body=None, token=None):
    req = urllib.request.Request(base + path, method=method, data=None if body is None else json.dumps(body).encode())
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req) as r:
            raw = r.read().decode()
            return r.status, json.loads(raw) if raw and r.headers["Content-Type"] == "application/json" else raw
    except urllib.error.HTTPError as e:
        return e.code, None


def login_code(verifier):
    status, page = call("GET", f"/login?challenge={server.sha(verifier)}&device=Pixel")
    assert status == 200
    return re.search(r'whereipark://auth\?code=([A-Za-z0-9_-]+)', page)[1]


# Sign-in: wrong verifier fails and burns the code; right verifier gets a token; codes are one-time.
assert call("GET", "/login?challenge=short")[0] == 400
assert call("POST", "/token", {"code": login_code("v" * 43), "verifier": "wrong"})[0] == 400
code = login_code("v" * 43)
status, body = call("POST", "/token", {"code": code, "verifier": "v" * 43})
assert status == 200
token = body["token"]
assert call("POST", "/token", {"code": code, "verifier": "v" * 43})[0] == 400
assert token not in open(os.path.join(os.environ["PARK_DATA"], "tokens.json")).read()  # stored hashed

# Spots
spot = {"id": "vehicle-1", "name": "Car 1", "lat": 37.9, "lng": 23.7, "savedAtMillis": 1, "accuracyMeters": 5.0}
assert call("GET", "/spots")[0] == 401
assert call("GET", "/spots", token="wrong")[0] == 401
assert call("GET", "/spots", token=token) == (200, {})
assert call("PUT", "/spots/vehicle-1", spot, token=token)[0] == 204
assert call("PUT", "/spots/vehicle-1", spot, token=token)[0] == 204  # retry is harmless
assert call("GET", "/spots", token=token) == (200, {"vehicle-1": spot})
assert call("PUT", "/spots/vehicle-2", spot, token=token)[0] == 400  # id mismatch
assert call("PUT", "/spots/vehicle-1", {**spot, "lat": 999}, token=token)[0] == 400
assert call("DELETE", "/spots/vehicle-1", token=token)[0] == 204
assert call("GET", "/spots", token=token) == (200, {})

assert call("PUT", "/spots/vehicle-1", {**spot, "savedAtMillis": float("inf")}, token=token)[0] == 400  # Infinity
for i in range(server.MAX_SPOTS):
    assert call("PUT", f"/spots/v{i}", {**spot, "id": f"v{i}"}, token=token)[0] == 204
assert call("PUT", "/spots/one-too-many", {**spot, "id": "one-too-many"}, token=token)[0] == 409
assert call("PUT", "/spots/v0", {**spot, "id": "v0"}, token=token)[0] == 204  # replacing an existing one still works

# A client that stalls mid-body (unauthenticated /token) blocks no one: others are served well before its timeout.
server.Handler.timeout = 5
stalled = socket.create_connection(("127.0.0.1", srv.server_port))
stalled.sendall(b"POST /token HTTP/1.1\r\nHost: x\r\nContent-Length: 4000\r\n\r\n{")
started = time.monotonic()
assert call("GET", "/spots", token=token)[0] == 200
assert time.monotonic() - started < 1, "a stalled client blocked the server"
stalled.close()
server.Handler.timeout = 0.5

# Parallel writers don't corrupt the JSON files (lock around load/store).
writers = [threading.Thread(target=call, args=("PUT", f"/spots/v{i}", {**spot, "id": f"v{i}", "savedAtMillis": 2}, token)) for i in range(30)]
for t in writers:
    t.start()
for t in writers:
    t.join()
status, spots = call("GET", "/spots", token=token)
assert status == 200 and all(spots[f"v{i}"]["savedAtMillis"] == 2 for i in range(30))  # no lost updates

# Expiry
tokens = server.load(server.TOKENS)
for entry in tokens.values():
    entry["expires"] = 0
server.store(server.TOKENS, tokens)
assert call("GET", "/spots", token=token)[0] == 401
print("ok")
