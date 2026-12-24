#!/usr/bin/env python3
"""Asks the running assistant the questions of the evaluation and writes down what it says; report.py judges.
    eval/run.py retrieval <out.json>
    eval/run.py answers <out.json> [runs]
ADVISOR and WORKSHOP are the URLs, ONLY=h01,i01 limits the questions. Needs only the standard library."""
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

ADVISOR = os.environ.get("ADVISOR", "http://localhost:18310")
WORKSHOP = os.environ.get("WORKSHOP", "http://localhost:18311")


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


def main():
    kind, out = sys.argv[1], sys.argv[2]
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "questions.json"), encoding="utf-8") as file:
        questions = json.load(file)
    only = os.environ.get("ONLY")
    if only:
        questions = [q for q in questions if q["id"] in only.split(",")]
    records = []
    if kind == "retrieval":
        for q in (q for q in questions if q["kind"] == "HANDBOOK"):
            status, hits = call(f"{ADVISOR}/api/handbook/search?limit=5&q={urllib.parse.quote(q['question'])}")
            if status != 200:
                sys.exit(f"FAIL  the search answers {status}")
            records.append({"id": q["id"], "found": [hit["id"] for hit in hits]})
    else:
        runs = int(sys.argv[3]) if len(sys.argv) > 3 else 3
        # The first question loads the model into the graphics card and does not count
        for _ in range(5):
            if ask(questions[0]["question"])["status"] == 200:
                break
            time.sleep(5)
        else:
            sys.exit("FAIL  the assistant does not answer the warm-up question")
        for run in range(1, runs + 1):
            for q in questions:
                records.append({"id": q["id"], "run": run} | ask(q["question"]))
                print(f"\r  run {run}/{runs}, {len(records)} of {runs * len(questions)}", end="", file=sys.stderr, flush=True)
        print(file=sys.stderr)
    # written at the end and in one go: a file that exists is a complete run
    with open(out + ".part", "w", encoding="utf-8") as file:
        json.dump(records, file, ensure_ascii=False, indent=1)
    os.replace(out + ".part", out)


main()
