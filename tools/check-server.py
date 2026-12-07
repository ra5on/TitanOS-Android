"""Check the Android session routes against a TitanOS checkout, optionally with live OpenAPI."""
import json
from pathlib import Path
import re
import sys

server = Path(sys.argv[1]) / "backend/internal/api"
net = next(Path("core-net/src/main").rglob("TitanApi.kt")).parent
methods = r"GET|POST|PUT|DELETE|PATCH"
routes = set()
for path in server.glob("*.go"):
    if not path.name.endswith("_test.go") and path.name != "appwatch_rights.go":
        routes.update(re.findall(r'\("(' + methods + r') /api/v1/([^"]+)"', path.read_text()))
if len(sys.argv) > 2:
    spec = json.loads(Path(sys.argv[2]).read_text())
    routes.update((method.upper(), path.removeprefix("/api/v1").lstrip("/"))
                  for path, ops in spec["paths"].items() for method in ops)

required = {(verb.upper(), path.replace("$id", "{id}"))
            for verb, path in re.findall(r'\b(get|post)(?:<[^>]+>)?\("([^"]+)"', (net / "TitanApi.kt").read_text())}
# Nod ends with TitanOS 1.92; the app treats a missing nod/mine as "no Nod".
if not (server / "nod.go").exists():
    required.discard(("GET", "nod/mine"))
required.update({("GET", "openapi.json"), ("GET", "notifications"), ("POST", "notifications/read"),
                 ("POST", "notifications/dismiss"), ("POST", "apps/{app}/window"), ("GET", "certs/{file}")})
# Delete dialog of the users program, from TitanOS 1.92 (older NAS: 404, the dialog without the list).
if (server / "account_data.go").exists():
    required.add(("GET", "users/{name}/account-data"))
# What the watch calls (app-watch WatchApi) must be open for watch sessions too.
watch = {("GET", "system"), ("GET", "storage"), ("GET", "app/notifications"),
         ("GET", "homeassistant/entities"), ("POST", "homeassistant/call"),
         ("GET", "docker"), ("POST", "docker/containers/{id}/{action}"),
         ("GET", "vms"), ("POST", "vms/{name}/{action}"),
         ("GET", "nvr/cameras"), ("GET", "nvr/cameras/{id}/snapshot.jpg"),
         ("GET", "nvr/events"), ("GET", "nvr/events/{id}/thumbnail.jpg")}
required.update(watch)
allowed = set(re.findall(r'"(' + methods + r') /api/v1/([^"]+)":\s*true', (server / "appwatch_rights.go").read_text()))
missing = required - routes | (watch - allowed)
if missing:
    sys.exit("Missing TitanOS methods: " + repr(sorted(missing)))
print(f"Checked {len(required)} session routes and {len(watch)} watch permissions.")
