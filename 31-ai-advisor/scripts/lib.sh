# Shared helpers of the 31 scripts (sourced from 31-ai-advisor): the stack, its URLs, HTTP and JSON.
# shellcheck shell=bash
PROJECT=hephaestus-31
# 127.0.0.1 and not localhost: Windows tries ::1 first, waits, and every measured answer gets two seconds longer
ADVISOR=http://127.0.0.1:18310
WORKSHOP=http://127.0.0.1:18311
STUB=http://127.0.0.1:18312
export ADVISOR WORKSHOP STUB

compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" --profile stub "$@"; }
ok() { echo "ok    $*"; }
fail() {
    echo "FAIL  $*" >&2
    compose ps -a >&2 || true
    # the services log JSON: what went wrong is a WARN or ERROR, what they decided about an answer is in AskService
    compose logs --no-log-prefix advisor workshop ollama-stub 2>&1 | grep -E '"level":"(WARN|ERROR)"|AskService|NO SCENARIO|Traceback' \
        | tail -15 | cut -c1-600 >&2 || true
    exit 1
}
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
# json <path> reads a value from stdin: json id, json items.0.name; nothing there gives an empty line
json() { PYTHONIOENCODING=utf-8 python3 -c 'import json,sys
try: v=json.loads(sys.stdin.buffer.read())
except ValueError: v=None
for k in sys.argv[1].split("."):
    v=None if v is None else (v[int(k)] if int(k) < len(v) else None) if isinstance(v,list) else v.get(k)
print("" if v is None else str(v).lower() if isinstance(v,bool) else v)' "$1" | tr -d '\r'; }
uuid() { python3 -c 'import uuid; print(uuid.uuid4())' | tr -d '\r'; }
# question <text with \u escapes> [conversation]: the body of a question. Git Bash hands arguments to curl in the Windows
# code page, so questions with umlauts are written as \u00fc
question() { printf '{"conversationId":"%s","message":"%s"}' "${2:-$(uuid)}" "$1"; }
# ask <text> [conversation]: the answer as JSON; ask_code: only the HTTP status
ask() { curl -s -X POST "$ADVISOR/api/chat" -H 'Content-Type: application/json' -d "$(question "$@")"; }
ask_code() { code -X POST "$ADVISOR/api/chat" -H 'Content-Type: application/json' -d "$(question "$@")"; }
confirm_code() { code -X POST "$ADVISOR/api/proposals/$1/confirm"; }
# in_basket <conversation>: pieces of the first item, empty for an empty basket
in_basket() { curl -s "$WORKSHOP/api/baskets/$1" | json items.0.quantity; }
# wait_code <status> <seconds> <url> [curl args]
wait_code() {
    local wanted="$1" deadline=$((SECONDS + $2)); shift 2
    until [ "$(code "$@")" = "$wanted" ]; do
        [ "$SECONDS" -lt "$deadline" ] || return 1
        sleep 1
    done
}
