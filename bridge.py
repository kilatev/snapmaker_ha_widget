import hashlib
import hmac
import json
import os
import posixpath
import re
import urllib.parse as u
import urllib.request as r
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

OWNER = os.environ["TS_OWNER"].lower()
ORIGIN = os.environ["MOONRAKER_URL"].rstrip("/")
ACTIVE = {"printing", "paused", "complete", "error"}


class NoRedirect(r.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


http = r.build_opener(r.ProxyHandler({}), NoRedirect())


def read(path, limit):
    with http.open(ORIGIN + path, timeout=3) as data:
        raw = data.read(limit + 1)
        if len(raw) > limit:
            raise ValueError("too large")
        return raw


def api(path):
    return json.loads(read(path, 256 * 1024))["result"]


def job():
    s = api("/printer/objects/query?print_stats&virtual_sdcard&display_status")["status"]
    p = s["print_stats"]
    filename = p.get("filename") or ""
    if p.get("state") not in ACTIVE:
        filename = ""
    key = hashlib.sha256(filename.encode()).hexdigest() if filename else ""
    info = p.get("info") or {}
    return filename, key, {
        "print_stats": {
            "state": p.get("state"),
            "filename": key,
            "print_duration": p.get("print_duration"),
            "info": {k: info.get(k) for k in ("current_layer", "total_layer")},
        },
        "virtual_sdcard": {"progress": (s.get("virtual_sdcard") or {}).get("progress")},
        "display_status": {"progress": (s.get("display_status") or {}).get("progress")},
    }


def preview(filename):
    data = api("/server/files/metadata?" + u.urlencode({"filename": filename}))
    thumbs = [t for t in (data.get("thumbnails") or []) if 0 < t.get("width", 0) <= 512 and 0 < t.get("height", 0) <= 512]
    if not thumbs:
        return None
    rel = max(thumbs, key=lambda x: x["width"] * x["height"])["relative_path"]
    path = posixpath.join(posixpath.dirname(filename), rel)
    if any(p in {"", ".", ".."} or "\\" in p for p in path.split("/")):
        return None
    raw = read("/server/files/gcodes/" + u.quote(path), 1024 * 1024)
    return raw if raw.startswith(b"\x89PNG\r\n\x1a\n") else None


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def send(self, code, body=b"", content_type="text/plain"):
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def do_GET(self):
        login = self.headers.get("Tailscale-User-Login", "").lower()
        if not hmac.compare_digest(login.encode(), OWNER.encode()):
            return self.send(403)
        if "?" in self.path:
            return self.send(404)
        path = self.path.removeprefix("/u1-widget")
        match = re.fullmatch(r"/preview/([0-9a-f]{64})", path)
        if path != "/status" and not match:
            return self.send(404)
        try:
            filename, key, state = job()
            if path == "/status":
                return self.send(200, json.dumps({"result": {"status": state}}).encode(), "application/json")
            if not key or match[1] != key:
                return self.send(404)
            raw = preview(filename)
            return self.send(200, raw, "image/png") if raw else self.send(404)
        except (BrokenPipeError, ConnectionResetError):
            return
        except (OSError, ValueError, TypeError, KeyError):
            return self.send(502)


ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
