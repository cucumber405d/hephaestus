#!/usr/bin/env python3
"""Which revision of Rollout inventory to go back to, and the patch that does it.

    rollback.py [revision] < state.json      state: {"replicasets": [...], "analysisruns": [...], "rollout": {...}}

Prints the JSON patch with the whole pod template of the chosen ReplicaSet (image and environment, not one variable) on
stdout and what it does on stderr. Exit 1 with the reason when there is nothing safe to go back to: a second rollback in a
row would otherwise return to the release that caused the incident.
"""
import json
import sys

HASH = "rollouts-pod-template-hash"
REVISION = "rollout.argoproj.io/revision"
ROLLED_BACK = "hephaestus.io/rolled-back"   # set by mitigate.sh on the release it left


class NoRollback(Exception):
    pass


def pod_hash(item):
    return item["metadata"].get("labels", {}).get(HASH, "")


def revision(replicaset):
    return int(replicaset["metadata"].get("annotations", {}).get(REVISION, 0))


def bare(replicaset):
    """The template as it stood in the Rollout: without the label the controller added."""
    template = json.loads(json.dumps(replicaset["spec"]["template"]))
    template.get("metadata", {}).get("labels", {}).pop(HASH, None)
    return template


def choose(state, wanted=None):
    current = state["rollout"]["status"]["currentPodHash"]
    failed = {pod_hash(run) for run in state["analysisruns"] if run.get("status", {}).get("phase") in ("Failed", "Error")}
    ordered = sorted(state["replicasets"], key=revision, reverse=True)
    now = next((r for r in ordered if pod_hash(r) == current), None)
    if now is None:
        raise NoRollback("the ReplicaSet of the running release is not there")
    if wanted is not None:
        found = next((r for r in ordered if revision(r) == wanted), None)
        if found is None:
            raise NoRollback(f"no revision {wanted}; there are {[revision(r) for r in ordered]}")
    else:
        newer_left = [r for r in ordered if ROLLED_BACK in r["metadata"].get("annotations", {})]
        if any(revision(r) == revision(now) - 1 for r in newer_left):
            raise NoRollback("Inventory was rolled back just now; name the revision to go back further")
        found = next((r for r in ordered if revision(r) < revision(now) and pod_hash(r) not in failed
                      and ROLLED_BACK not in r["metadata"].get("annotations", {})), None)
        if found is None:
            raise NoRollback("no earlier release that passed its analysis")
    if bare(found) == bare(now):
        raise NoRollback(f"revision {revision(found)} is what already runs")
    return now, found


def main():
    try:
        now, found = choose(json.load(sys.stdin), int(sys.argv[1]) if len(sys.argv) > 1 else None)
    except NoRollback as reason:
        print(f"NO ROLLBACK  {reason}", file=sys.stderr)
        return 1
    print(f"from revision {revision(now)} back to revision {revision(found)}", file=sys.stderr)
    json.dump({"leave": now["metadata"]["name"],
               "patch": [{"op": "replace", "path": "/spec/template", "value": bare(found)}]}, sys.stdout)
    return 0


if __name__ == "__main__":
    sys.exit(main())
