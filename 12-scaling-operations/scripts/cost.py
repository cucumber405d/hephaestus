#!/usr/bin/env python3
"""What the manifests of 12 would cost in a cloud: requests x prices (cost.json), per service, per month and per order.

A cloud is paid for what is requested, not for what is used, so the answer stands in the manifests: no cluster needed.
Compares the scaled saga (minimum replicas in quiet hours, maximum at the peak) with one sized for the peak all day.

    cost.py [folder with manifests]     default: ../k8s
"""
import json
import pathlib
import re
import sys

import yaml

HERE = pathlib.Path(__file__).resolve().parent
HOURS_PER_MONTH = 30 * 24
UNITS = {"Ki": 2**-20, "Mi": 2**-10, "Gi": 1.0, "Ti": 2**10}


def cpu(text):
    text = str(text or 0)
    return float(text[:-1]) / 1000 if text.endswith("m") else float(text)


def gib(text):
    match = re.fullmatch(r"([\d.]+)(Ki|Mi|Gi|Ti)", str(text or "0Gi"))
    if not match:
        raise ValueError(f"unknown amount of memory: {text}")
    return float(match[1]) * UNITS[match[2]]


def requests(containers):
    asked = [c.get("resources", {}).get("requests", {}) for c in containers]
    missing = [c["name"] for c, r in zip(containers, asked) if "cpu" not in r or "memory" not in r]
    if missing:
        raise ValueError(f"containers without requests, their price is unknown: {missing}")
    return sum(cpu(r["cpu"]) for r in asked), sum(gib(r["memory"]) for r in asked)


def workloads(documents):
    """{name: {min, max, cpu, gib, storage}}: Deployments with the range of their ScaledObject, and the databases."""
    found, ranges = {}, {}
    for doc in documents:
        kind, spec = doc.get("kind"), doc.get("spec", {})
        if kind == "Deployment":
            cores, memory = requests(spec["template"]["spec"]["containers"])
            replicas = spec.get("replicas", 1)
            found[doc["metadata"]["name"]] = {"min": replicas, "max": replicas, "cpu": cores, "gib": memory, "storage": 0.0}
        elif kind == "Cluster" and doc["apiVersion"].startswith("postgresql.cnpg.io"):
            cores, memory = requests([{"name": doc["metadata"]["name"], "resources": spec.get("resources", {})}])
            found[doc["metadata"]["name"]] = {"min": spec["instances"], "max": spec["instances"], "cpu": cores,
                                              "gib": memory, "storage": gib(spec["storage"]["size"]) * spec["instances"]}
        elif kind == "ScaledObject":
            ranges[spec["scaleTargetRef"]["name"]] = (spec.get("minReplicaCount", 0), spec["maxReplicaCount"])
    for name, (low, high) in ranges.items():
        found[name].update(min=low, max=high)
    return found


def month(item, day, prices, replicas=None):
    """Euros a month; `replicas` ("min" or "max") fixes the number of pods, otherwise every part of the day has its own."""
    hour = item["cpu"] * prices["cpu_hour"] + item["gib"] * prices["gib_hour"]
    pods = sum(part["hours"] / 24 * item[replicas or part["replicas"]] for part in day.values())
    return pods * hour * HOURS_PER_MONTH + item["storage"] * prices["storage_gib_month"]


def orders_per_month(day):
    return sum(part["hours"] * 3600 * part["orders_per_second"] for part in day.values()) * 30


def report(found, config):
    day, prices = config["day"], config["prices"]
    lines = ["| Что | Подов | Ядер на под | ГиБ на под | Под нагрузку, €/мес | Всегда на пик, €/мес |", "|---|---:|---:|---:|---:|---:|"]
    scaled = fixed = 0.0
    for name, item in sorted(found.items()):
        a, b = month(item, day, prices), month(item, day, prices, "max")
        scaled, fixed = scaled + a, fixed + b
        pods = str(item["min"]) if item["min"] == item["max"] else f"{item['min']}–{item['max']}"
        lines.append(f"| {name} | {pods} | {item['cpu']:g} | {item['gib']:g} | {a:.2f} | {b:.2f} |")
    lines.append(f"| **Всего** | | | | **{scaled:.2f}** | **{fixed:.2f}** |")
    orders = orders_per_month(day)
    lines += ["", f"Заказов в месяц: {orders / 1e6:.1f} млн. Сто тысяч заказов стоят {1e5 * scaled / orders:.2f} € с масштабированием "
              f"и {1e5 * fixed / orders:.2f} € без него."]
    return "\n".join(lines)


def main():
    folder = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else HERE.parent / "k8s"
    documents = [d for f in sorted(folder.glob("*.yaml")) for d in yaml.safe_load_all(f.read_text(encoding="utf-8")) if d]
    print(report(workloads(documents), json.loads((HERE.parent / "cost.json").read_text(encoding="utf-8"))))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
