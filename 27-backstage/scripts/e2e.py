#!/usr/bin/env python3
"""The portal on kind (profile backstage), through the platform Gateway:

    e2e.py [base-url] [host]        (defaults http://127.0.0.1, backstage.localtest.me)

healthcheck; every subproject Component in the catalog API; every API of catalog/apis.yaml with its definition read
from GitHub; TechDocs of 26 built and served; the template new-app in
dry-run mode — three files (App equal to the fixture, catalog Component, impact file), publish not executed — and a
name against the schema refused; the Kubernetes plugin sees the pods of 02's catalog. Prints "E2E OK".
"""
import base64
import json
import pathlib
import sys
import time
import urllib.error
import urllib.request

import yaml

ROOT = pathlib.Path(__file__).resolve().parents[2]
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1"
HOST = sys.argv[2] if len(sys.argv) > 2 else "backstage.localtest.me"


def call(method, path, body=None, token=None, timeout=300):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method, headers={"Host": HOST})
    if data is not None:
        req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()


def ok(msg):
    print("ok    " + msg)


def fail(msg):
    print("FAIL  " + msg)
    sys.exit(1)


def main():
    for _ in range(90):
        status, _ = call("GET", "/healthcheck")
        if status == 200:
            break
        time.sleep(5)
    else:
        fail("the portal does not answer /healthcheck")
    ok("portal /healthcheck 200")
    status, body = call("POST", "/api/auth/guest/refresh")
    token = json.loads(body)["backstageIdentity"]["token"]

    subprojects = sorted(p.name for p in ROOT.iterdir() if p.is_dir() and p.name[:2].isdigit() and p.name[2] == "-")
    for _ in range(40):
        status, body = call("GET", "/api/catalog/entities?filter=kind=component&fields=metadata.name", token=token)
        names = {e["metadata"]["name"] for e in json.loads(body)} if status == 200 else set()
        if set(subprojects) <= names:
            break
        time.sleep(10)
    else:
        fail(f"catalog misses {sorted(set(subprojects) - names)}")
    ok(f"catalog: all {len(subprojects)} subproject Components")

    # Each declared API with its definition: a $text placeholder that cannot be read leaves the entity out
    declared = sorted(d["metadata"]["name"] for d in yaml.safe_load_all(
        (ROOT / "27-backstage/catalog/apis.yaml").read_text(encoding="utf-8")) if d and d.get("kind") == "API")
    for _ in range(20):
        status, body = call("GET", "/api/catalog/entities?filter=kind=api&fields=metadata.name,spec.definition",
                            token=token)
        apis = {e["metadata"]["name"]: e.get("spec", {}).get("definition", "") for e in json.loads(body)} \
            if status == 200 else {}
        if all(apis.get(name) for name in declared):
            break
        time.sleep(10)
    else:
        fail(f"APIs without a definition: {[n for n in declared if not apis.get(n)]}")
    if "openapi:" not in apis["catalog-openapi"]:
        fail("catalog-openapi: the definition is not the OpenAPI contract of 02")
    ok(f"catalog: all {len(declared)} APIs with their definitions, catalog-openapi is the contract of 02")

    # The catalog may still hold an entity from before a restart: retry the build for a few minutes
    for _ in range(10):
        _, log = call("GET", "/api/techdocs/sync/default/component/26-knative", token=token, timeout=600)
        status, body = call("GET", "/api/techdocs/static/docs/default/component/26-knative/index.html", token=token)
        if status == 200 and b"knative" in body.lower():
            break
        time.sleep(30)
    else:
        fail(f"TechDocs of 26-knative: {status}; build log tail: {log[-400:]!r}")
    ok("TechDocs of 26-knative built and served")

    tdir = ROOT / "27-backstage/templates/new-app"
    template = yaml.safe_load((tdir / "template.yaml").read_text(encoding="utf-8"))
    files = [{"path": str(p.relative_to(tdir)).replace("\\", "/"),
              "base64Content": base64.b64encode(p.read_bytes()).decode()}
             for p in sorted((tdir / "skeleton").rglob("*")) if p.is_file()]
    values = json.loads((ROOT / "27-backstage/test/template/values.json").read_text(encoding="utf-8"))
    status, body = call("POST", "/api/scaffolder/v2/dry-run", token=token,
                        body={"template": template, "values": values, "secrets": {}, "directoryContents": files})
    if status != 200:
        fail(f"template dry-run: {status} {body[:300]!r}")
    result = json.loads(body)
    out = {f["path"]: base64.b64decode(f["base64Content"]).decode() for f in result["directoryContents"]}
    name = values["name"]
    app_path = next((p for p in out if p.endswith(f"27-backstage/team/{name}.yaml")), None)
    if not app_path:
        fail(f"no App file in the dry-run: {sorted(out)}")
    expected = yaml.safe_load((ROOT / "27-backstage/test/template/expected-app.yaml").read_text(encoding="utf-8"))
    if yaml.safe_load(out[app_path]) != expected:
        fail(f"the App differs from the fixture:\n{out[app_path]}")
    if not any(p.endswith(f"27-backstage/catalog-team/{name}.yaml") for p in out):
        fail("no catalog Component in the dry-run")
    if not any(p.endswith(f"impacts/impact_backstage_new-app-{name}.md") for p in out):
        fail("no impact file in the dry-run")
    ok(f"template dry-run: App = fixture, Component and impact file ({len(out)} files)")
    status, body = call("POST", "/api/scaffolder/v2/dry-run", token=token,
                        body={"template": template, "values": {**values, "name": "Bad_Name"}, "secrets": {},
                              "directoryContents": files})
    if status == 200:
        fail("the template accepted the name Bad_Name")
    ok(f"template refuses the name Bad_Name ({status})")

    entity = {"apiVersion": "backstage.io/v1alpha1", "kind": "Component",
              "metadata": {"name": "02-rest-service",
                           "annotations": {"backstage.io/kubernetes-label-selector": "app.kubernetes.io/name=catalog"}}}
    # The call the Kubernetes tab makes (POST /api/kubernetes/services/<name> with the entity)
    status, body = call("POST", "/api/kubernetes/services/02-rest-service", token=token, body={"entity": entity})
    data = json.loads(body) if status == 200 else {}
    pods = sum(len(r.get("resources", [])) for c in data.get("items", []) for r in c.get("resources", [])
               if r.get("type") == "pods")
    if pods < 1:
        fail(f"the Kubernetes plugin sees no pods of 02: {status} {body[:300]!r}")
    ok(f"Kubernetes plugin: {pods} pod(s) of 02's catalog")
    print("E2E OK")


if __name__ == "__main__":
    main()
