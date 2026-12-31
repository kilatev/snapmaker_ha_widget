import hashlib
import hmac
import json
import math
import os
import posixpath
import re
import time
from datetime import datetime
import urllib.parse as u
import urllib.request as r
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

OWNER = os.getenv("TS_OWNER", "").lower()
ORIGIN = os.getenv("MOONRAKER_URL", "").rstrip("/")
SPOOLMAN = os.getenv("SPOOLMAN_URL", "").rstrip("/")
HA = os.getenv("HA_URL", "").rstrip("/")
HA_TOKEN = os.getenv("HA_TOKEN", "")
HA_REMAINING = os.getenv("HA_REMAINING_ENTITY", "")
ACTIVE = {"printing", "paused", "complete", "error"}


class NoRedirect(r.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


http = r.build_opener(r.ProxyHandler({}), NoRedirect())


def read(path, limit, base=ORIGIN, timeout=3):
    with http.open(base + path, timeout=timeout) as data:
        raw = data.read(limit + 1)
        if len(raw) > limit:
            raise ValueError("too large")
        return raw


def api(path):
    return json.loads(read(path, 256 * 1024))["result"]


def spool_slots(config, inventory):
    def value(key, i):
        values = config.get(key)
        return values[i] if isinstance(values, list) and i < len(values) else None

    slots = []
    for i in range(4):
        loaded = value("filament_exist", i)
        rgba, vendor, material = (value(k, i) for k in ("filament_color_rgba", "filament_vendor", "filament_type"))
        slot = {"loaded": loaded if isinstance(loaded, bool) else None}
        slots.append(slot)
        if loaded is not True or not isinstance(rgba, str) or not re.fullmatch(r"[0-9a-fA-F]{8}", rgba):
            continue
        rgb = rgba[:6].upper()
        slot["color"] = rgb
        if not isinstance(vendor, str) or not isinstance(material, str) or not vendor or not material:
            continue
        matches = []
        for spool in inventory:
            f = spool.get("filament") or {}
            name = (f.get("vendor") or {}).get("name") or ""
            if (not spool.get("archived") and
                    (f.get("color_hex") or "").upper() == rgb and
                    name.casefold() == vendor.casefold() and
                    (f.get("material") or "").casefold() == material.casefold()):
                matches.append(spool)
        if len(matches) == 1:
            grams = matches[0].get("remaining_weight")
            if isinstance(grams, (int, float)) and math.isfinite(grams) and 0 <= grams <= 100000:
                slot["grams"] = round(grams)
                slot["_match"] = matches[0]["id"]
    # Do not assign one inventory record to two physical heads.
    for slot in slots:
        match = slot.get("_match")
        if match is not None and sum(other.get("_match") == match for other in slots) != 1:
            slot.pop("grams", None)
    for slot in slots:
        slot.pop("_match", None)
    return slots


def inventory():
    if SPOOLMAN:
        try:
            rows = json.loads(read("/api/v1/spool?limit=1000", 2 * 1024 * 1024, SPOOLMAN, 1.5))
            if isinstance(rows, list) and len(rows) < 1000:
                return rows
        except (OSError, ValueError, TypeError):
            pass
    return []


def remaining_minutes(stats):
    """Read HA's actual U1 ETA; never extrapolate from file progress."""
    if stats.get("state") not in {"printing", "paused"} or not (HA and HA_TOKEN):
        return None
    if not re.fullmatch(r"sensor\.[a-z0-9_]+", HA_REMAINING):
        return None
    try:
        # Fixed, configured HA endpoint; do not follow redirects or expose the token.
        request = r.Request(HA + "/api/states/" + HA_REMAINING,
                            headers={"Authorization": "Bearer " + HA_TOKEN})
        with http.open(request, timeout=1.0) as response:
            state = json.loads(response.read(16384))
        if state.get("entity_id") != HA_REMAINING or state.get("attributes", {}).get("unit_of_measurement") != "min":
            return None
        now = time.time()
        updated = datetime.fromisoformat(state["last_updated"].replace("Z", "+00:00")).timestamp()
        duration = stats.get("total_duration")
        if not isinstance(duration, (int, float)) or not math.isfinite(duration) or duration < 0:
            return None
        # Reject a stale estimate or one from before this print started.
        if not now - min(120, duration) <= updated <= now + 5:
            return None
        minutes = float(state["state"])
        return minutes if math.isfinite(minutes) and 0 <= minutes <= 10080 else None
    except (OSError, ValueError, TypeError, KeyError, AttributeError, OverflowError):
        return None


def job(with_slots=False):
    items = "print_stats&virtual_sdcard&display_status"
    if with_slots:
        items += "&print_task_config=filament_exist,filament_vendor,filament_type,filament_color_rgba"
    s = api("/printer/objects/query?" + items)["status"]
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
        **({"remaining_minutes": remaining_minutes(p), "widget_spools": spool_slots(s.get("print_task_config") or {}, inventory())} if with_slots else {}),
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
            filename, key, state = job(with_slots=path == "/status")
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


if __name__ == "__main__":
    if not OWNER or not ORIGIN:
        raise SystemExit("TS_OWNER and MOONRAKER_URL are required")
    ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
