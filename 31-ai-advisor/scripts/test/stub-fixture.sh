#!/usr/bin/env bash
# The stub without the stack: the same text gives the same vector in two processes, near texts are nearer than far ones, a
# tool is asked for once, an unknown question is an error. Needs python3.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 31-ai-advisor
python3 - <<'PY'
import http.client, json, os, socket, subprocess, sys, time, urllib.error, urllib.request

def start():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0)); port = s.getsockname()[1]
    process = subprocess.Popen([sys.executable, "stub/ollama_stub.py"], env=os.environ | {"PORT": str(port)}, stdout=subprocess.PIPE)
    for _ in range(50):
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{port}/api/tags").read(); break
        except OSError:
            time.sleep(0.1)
    return process, port

def post(port, path, body):
    request = urllib.request.Request(f"http://127.0.0.1:{port}{path}", json.dumps(body).encode(), {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(request))

def chat(port, task, question, *more):
    messages = [{"role": "system", "content": f"Aufgabe: {task}\n"}, {"role": "user", "content": f"<frage>{question}</frage>"}, *more]
    return post(port, "/api/chat", {"model": "m", "messages": messages})["message"]

(first, a), (second, b) = start(), start()
try:
    texts = ["Rost auf der Klinge", "rostige Klingen", "Versand nach Wien"]
    va, vb = (post(p, "/api/embed", {"model": "m", "input": texts})["embeddings"] for p in (a, b))
    assert va == vb, "two processes give two vectors"
    dot = lambda x, y: sum(i * j for i, j in zip(x, y))
    assert dot(va[0], va[1]) > dot(va[0], va[2]), "near is not nearer"
    hammer = "Habt ihr einen Schmiedehammer, und was kostet er?"
    asked = chat(a, "TOOLS", hammer)
    assert asked["tool_calls"][0]["function"]["name"] == "findItems", asked
    assert chat(a, "TOOLS", hammer, {"role": "tool", "content": "[]"})["content"] == "FERTIG"
    assert json.loads(chat(a, "ANSWER", hammer)["content"])["wishItem"] == ""
    chunked = http.client.HTTPConnection("127.0.0.1", a)
    chunked.request("POST", "/api/embed", iter([b'{"model": "m", ', b'"input": ["Rost auf der Klinge"]}']), encode_chunked=True,
                    headers={"Transfer-Encoding": "chunked"})
    assert json.load(chunked.getresponse())["embeddings"][0] == va[0], "a chunked request is read wrongly"
    try:
        chat(a, "ANSWER", "Wer bin ich?")
        raise AssertionError("an unknown question was answered")
    except urllib.error.HTTPError as e:
        assert e.code == 500
    first.terminate()
    assert b"NO SCENARIO for ANSWER: Wer bin ich?" in first.stdout.read()
finally:
    first.kill(); second.kill()
print("STUB OK")
PY
