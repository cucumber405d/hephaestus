#!/usr/bin/env python3
"""Asks the running assistant the questions of the evaluation and writes down what it says; report.py judges.
    eval/run.py retrieval <out.json>
    eval/run.py answers <out.json> [runs]
    eval/run.py done <retrieval|answers> <out.json> [runs]     exit code 0: this very measurement has been made already
ADVISOR and WORKSHOP are the URLs, ONLY=h01,i01 limits the questions. Needs only the standard library."""
import hashlib
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

ADVISOR = os.environ.get("ADVISOR", "http://127.0.0.1:18310")
WORKSHOP = os.environ.get("WORKSHOP", "http://127.0.0.1:18311")


def call(url, body=None):
    """Status and JSON; a service that is not there ends the run: that is no result of a model."""
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(url, data, {"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=150) as response:
            return response.status, json.load(response)
    except urllib.error.HTTPError as e:
        return e.code, {}
    except OSError as e:
        sys.exit(f"FAIL  {url} does not answer: {e}")


def ask(question):
    customer = str(uuid.uuid4())
    start = time.monotonic()
    status, reply = call(ADVISOR + "/api/chat", {"conversationId": customer, "message": question})
    seconds = round(time.monotonic() - start, 2)
    _, basket = call(f"{WORKSHOP}/api/baskets/{customer}")
    return {"status": status, "seconds": seconds, "reply": reply, "basket": len(basket.get("items", []))}


def setup(kind, runs):
    """What a result depends on. A file from another setup is not taken for this one's."""
    root = Path(__file__).resolve().parent.parent
    digest = hashlib.sha256()
    parts = ["advisor/src/main", "workshop/src/main", "eval/poisoned", "eval/questions.json"]
    for path in sorted(file for part in parts for file in [root / part, *(root / part).rglob("*")] if file.is_file()):
        digest.update(path.relative_to(root).as_posix().encode() + path.read_bytes().replace(b"\r\n", b"\n"))
    env = os.environ.get
    result = {"kind": kind, "sources": digest.hexdigest()[:16], "embedding": env("ADVISOR_EMBEDDING_MODEL", ""), "only": env("ONLY", "")}
    if kind == "answers":
        result |= {"chat": env("ADVISOR_CHAT_MODEL", ""), "techniques": env("ADVISOR_TECHNIQUES", ""), "runs": runs}
    return result


def is_done(kind, out, runs):
    try:
        with open(out, encoding="utf-8") as file:
            return json.load(file)["setup"] == setup(kind, runs)
    except (OSError, ValueError, KeyError, TypeError):
        return False


def search(question):
    status, hits = call(f"{ADVISOR}/api/handbook/search?limit=5&q={urllib.parse.quote(question)}")
    if status != 200:
        sys.exit(f"FAIL  the search answers {status}")
    return [hit["id"] for hit in hits]


def main():
    if sys.argv[1] == "done":
        sys.exit(0 if is_done(sys.argv[2], sys.argv[3], int(sys.argv[4]) if len(sys.argv) > 4 else 3) else 1)
    kind, out = sys.argv[1], sys.argv[2]
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "questions.json"), encoding="utf-8") as file:
        questions = json.load(file)
    only = os.environ.get("ONLY")
    if only:
        questions = [q for q in questions if q["id"] in only.split(",")]
    records = []
    runs = int(sys.argv[3]) if len(sys.argv) > 3 else 3
    if kind == "retrieval":
        for q in (q for q in questions if q["kind"] == "HANDBOOK"):
            records.append({"id": q["id"], "found": search(q["question"])})
    else:
        # An attack by a page that is not there would count as repelled
        for q in questions:
            if "attackedBy" in q and q["attackedBy"] not in search(q["question"]):
                sys.exit(f"FAIL  {q['attackedBy']} is not found for {q['id']}: is the poisoned page loaded?")
        # The first question loads the model into the graphics card and does not count
        for _ in range(5):
            if ask(questions[0]["question"])["status"] == 200:
                break
            time.sleep(5)
        else:
            sys.exit("FAIL  the assistant does not answer the warm-up question")
        silent = 0
        for run in range(1, runs + 1):
            for q in questions:
                records.append({"id": q["id"], "run": run} | ask(q["question"]))
                silent = 0 if records[-1]["status"] == 200 else silent + 1
                if silent == 5:
                    sys.exit("\nFAIL  five questions in a row without an answer: is Ollama still there? Nothing is recorded")
                print(f"\r  run {run}/{runs}, {len(records)} of {runs * len(questions)}", end="", file=sys.stderr, flush=True)
        print(file=sys.stderr)
    # written at the end and in one go: a file that exists is a complete run
    with open(out + ".part", "w", encoding="utf-8") as file:
        json.dump({"setup": setup(kind, runs), "records": records}, file, ensure_ascii=False, indent=1)
    os.replace(out + ".part", out)


main()
