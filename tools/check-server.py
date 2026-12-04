"""Check the Android session routes against a TitanOS checkout, optionally with live OpenAPI."""
import json
from pathlib import Path
import re
import sys

server = Path(sys.argv[1]) / "backend/internal/api"
net = next(Path("core-net/src/main").rglob("PersonalAgent.kt")).parent
methods = r"GET|POST|PUT|DELETE|PATCH"
routes = set()
for path in server.glob("*.go"):
    if not path.name.endswith("_test.go") and path.name != "appwatch_rights.go":
        routes.update(re.findall(r'\("(' + methods + r') /api/v1/([^"]+)"', path.read_text()))
if len(sys.argv) > 2:
    spec = json.loads(Path(sys.argv[2]).read_text())
    routes.update((method.upper(), path.removeprefix("/api/v1").lstrip("/"))
                  for path, ops in spec["paths"].items() for method in ops)

personal = re.findall(r'\("(' + methods + r')", "([^"]+)"\)', (net / "PersonalAgent.kt").read_text().split("@Serializable")[0])
assert len(personal) >= 16
# The optional personal-agent calls were introduced together in 1.83.
if not (server / "personal_approvals.go").exists():
    personal = [(m, p) for m, p in personal if p.split("/")[0] not in {"approvals", "kill"}]
required = {(method, "personal-agent/" + path) for method, path in personal}
required.update((verb.upper(), path.replace("$id", "{id}"))
                for verb, path in re.findall(r'\b(get|post)(?:<[^>]+>)?\("([^"]+)"', (net / "TitanApi.kt").read_text()))
watch = {("GET", "personal-agent/state"), ("POST", "personal-agent/jobs"),
         ("GET", "personal-agent/jobs/{id}"), ("POST", "personal-agent/jobs/{id}/{action}"),
         ("POST", "agent/speech/hear"), ("POST", "agent/speech/say")}
required.update(watch)
required.update({("GET", "openapi.json"), ("GET", "notifications"), ("POST", "notifications/read"),
                 ("POST", "notifications/dismiss"), ("POST", "apps/{app}/window"), ("GET", "certs/{file}")})
allowed = set(re.findall(r'"(' + methods + r') /api/v1/([^"]+)":\s*true', (server / "appwatch_rights.go").read_text()))
if (server / "personal_approvals.go").exists():
    bridge = set(re.findall(r'^(' + methods + r') /api/v1/(.+)$', (net / "AgentRoutes.kt").read_text(), re.M))
    assert len([p for _, p in bridge if p.startswith("personal-agent/")]) >= 76
    required.update(bridge)
missing = required - routes | (watch - allowed)
if missing:
    sys.exit("Missing TitanOS methods: " + repr(sorted(missing)))
print(f"Checked {len(required)} session routes and {len(watch)} watch permissions.")
