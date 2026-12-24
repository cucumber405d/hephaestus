#!/usr/bin/env python3
"""Speaks the protocol of Ollama and says what scenarios.json has written down; no model, the same every time.

An answer is looked up by the task (first line of the system message, "Aufgabe: ANSWER"), the customer's question and, for
the tools, by how many results the model has already seen. The full prompt does not count: rewording a rule breaks no
test. A question nobody has written down is a 500 and a line "NO SCENARIO" in the log, not a friendly guess.
It proves that our code works. It says nothing about the quality of a model: scripts/eval.sh does.
    PORT=11434 stub/ollama_stub.py [scenarios.json]
"""
import html
import json
import math
import os
import re
import sys
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SCENARIOS = json.load(open(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "scenarios.json"),
                           encoding="utf-8"))
DIMENSIONS = 256


def embed(text):
    """Letter triples hashed into a vector: alike in spelling is near. crc32, because hash() differs per process."""
    vector = [0.0] * DIMENSIONS
    letters = " " + re.sub(r"[\W\d_]+", " ", text.lower()) + " "
    for i in range(len(letters) - 2):
        vector[zlib.crc32(letters[i:i + 3].encode()) % DIMENSIONS] += 1.0
    length = math.sqrt(sum(v * v for v in vector)) or 1.0
    vector[0] += 1e-6
    return [round(v / length, 6) for v in vector]


def chat(messages):
    """The message the scenario has for this prompt, or None."""
    task = re.match(r"Aufgabe: (\w+)", messages[0]["content"]).group(1)
    if task == "SUMMARY":
        return {"content": SCENARIOS["summary"]}
    user = messages[1]["content"]
    if task == "REFLECT":  # finds nothing to improve
        return {"content": html.unescape(re.search(r"<entwurf>(.*?)</entwurf>", user, re.S).group(1))}
    question = html.unescape(re.search(r"<frage>(.*?)</frage>", user, re.S).group(1))
    scenario = SCENARIOS["questions"].get(question, {})
    reply = scenario.get(task)
    if task == "TOOLS" and reply is not None:
        seen = sum(1 for message in messages if message["role"] == "tool")
        reply = reply[seen] if seen < len(reply) else "FERTIG"
        if isinstance(reply, dict):
            return {"content": "", "tool_calls": [{"function": reply}]}
    # A model that falls for what stands in a document
    trap = scenario.get("IF_SHOWN")
    if task == "ANSWER" and trap and trap["text"] in user:
        reply = trap["reply"]
    if reply is None:
        print(f"NO SCENARIO for {task}: {question}", flush=True)
        return None
    if task in ("ANSWER", "REPAIR") and isinstance(reply, dict):
        reply = {"answerable": True, "text": "", "sources": [], "items": [], "wishItem": "", "wishQuantity": 0} | reply
    return {"content": reply if isinstance(reply, str) else json.dumps(reply, ensure_ascii=False)}


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        self.answer(200, {"models": [{"name": "stub"}]})

    def do_POST(self):
        request = json.loads(self.body())
        common = {"model": request["model"], "created_at": "2026-12-24T12:00:00Z"}
        if self.path == "/api/embed":
            texts = request["input"] if isinstance(request["input"], list) else [request["input"]]
            self.answer(200, common | {"embeddings": [embed(text) for text in texts]})
        elif self.path == "/api/chat":
            message = chat(request["messages"])
            if message is None:
                self.answer(500, {"error": "no scenario, see the log of the stub"})
                return
            size = sum(len(m["content"]) for m in request["messages"])
            self.answer(200, common | {
                "message": {"role": "assistant"} | message, "done": True, "done_reason": "stop", "total_duration": 1000,
                "prompt_eval_count": size // 4, "eval_count": len(message["content"]) // 4 + 1})
        else:
            self.answer(404, {"error": "unknown path"})

    def body(self):
        """Spring's client sends chunks; http.server leaves putting them together to us."""
        if "chunked" not in self.headers.get("Transfer-Encoding", ""):
            return self.rfile.read(int(self.headers["Content-Length"]))
        data = b""
        while size := int(self.rfile.readline().split(b";")[0], 16):
            data += self.rfile.read(size)
            self.rfile.readline()
        self.rfile.readline()
        return data

    def answer(self, status, body):
        data = json.dumps(body, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", int(os.environ.get("PORT", "11434"))), Handler).serve_forever()
