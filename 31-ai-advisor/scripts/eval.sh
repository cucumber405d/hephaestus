#!/usr/bin/env bash
# The evaluation: which embedding model finds, which chat model answers, which prompt technique pays. The questions and
# thresholds in eval/ were written before the first prompt and stay as they are.
#   31-ai-advisor/scripts/eval.sh check                          is Ollama there, with the models?
#   31-ai-advisor/scripts/eval.sh retrieval|models|techniques    one part; each takes the winner of the part before
#   31-ai-advisor/scripts/eval.sh all                            everything, two to four hours on a graphics card
# A run that was interrupted goes on where it stopped; a result is used again only for the same code, questions and
# models. FRESH=true measures the part again. ADVISOR_EMBEDDING_MODEL and ADVISOR_CHAT_MODEL overrule a winner. Reports: target/eval/<part>/report.md.
# TARGET=stub ONLY=h01,i01 runs it against the stub (CI: does the evaluation itself work?).
set -euo pipefail
cd "$(dirname "$0")/.."   # 31-ai-advisor
# shellcheck source=lib.sh
. scripts/lib.sh
export PYTHONUTF8=1
# The order decides a tie between embedding models: the smaller one first
read -ra EMBEDDINGS <<< "${EMBEDDINGS:-embeddinggemma qwen3-embedding:0.6b bge-m3}"
read -ra CHATS <<< "${CHATS:-gemma4:12b qwen3.5:9b ministral-3:8b}"
RUNS="${RUNS:-3}"
TARGET="${TARGET:-ollama}"
OLLAMA=http://127.0.0.1:11434
OUT=target/eval
export ADVISOR_TOKENS_PER_DAY=100000000
PART="${1:-}"
case "$PART" in check | retrieval | models | techniques | all) ;; *) echo "usage: $0 check|retrieval|models|techniques|all" >&2; exit 2 ;; esac
mkdir -p "$OUT"/{retrieval,models,techniques}
# What the caller has chosen goes before the winner of an earlier part
CHOSEN_EMBEDDING="${ADVISOR_EMBEDDING_MODEL:-}"
CHOSEN_CHAT="${ADVISOR_CHAT_MODEL:-}"
STARTED=false
cleanup() { [ "$STARTED" = false ] || [ "${KEEP_STACK:-false}" = "true" ] || compose down -v > /dev/null 2>&1 || true; }
trap cleanup EXIT

check() {
    local tags missing=0 model
    tags=$(curl -sf "$OLLAMA/api/tags") || { echo "FAIL  Ollama does not answer on $OLLAMA: install it from ollama.com and start it" >&2; return 1; }
    for model in "${EMBEDDINGS[@]}" "${CHATS[@]}"; do
        if grep -qE "\"name\":\"$model(:latest)?\"" <<< "$tags"; then ok "$model"; else echo "missing: ollama pull $model"; missing=1; fi
    done
    [ "$missing" = 0 ] || return 1
    for model in "${CHATS[@]}"; do keeps_to_schema "$model" || return 1; done
    conditions | tee "$OUT/conditions.txt"
}
# keeps_to_schema <model>: some versions of Ollama ignore the schema when thinking is off; every answer would be unreadable
keeps_to_schema() {
    local reply
    reply=$(curl -s -m 180 "$OLLAMA/api/chat" -d "{\"model\":\"$1\",\"stream\":false,\"think\":false,\"options\":{\"num_ctx\":8192},
        \"messages\":[{\"role\":\"user\",\"content\":\"Name a colour.\"}],
        \"format\":{\"type\":\"object\",\"properties\":{\"colour\":{\"type\":\"string\"}},\"required\":[\"colour\"]}}")
    if python3 -c 'import json,sys; assert json.loads(json.loads(sys.stdin.buffer.read())["message"]["content"])["colour"]' \
        <<< "$reply" 2> /dev/null; then
        ok "$1 keeps to a JSON schema"
    else
        echo "FAIL  $1 does not keep to a JSON schema, update Ollama: ${reply:0:300}" >&2
        return 1
    fi
}
# What the numbers were measured on; without it they mean nothing
conditions() {
    echo "ollama $(curl -sf "$OLLAMA/api/version" | json version)"
    local model
    for model in "${EMBEDDINGS[@]}" "${CHATS[@]}"; do
        curl -sf "$OLLAMA/api/show" -d "{\"model\":\"$model\"}" \
            | python3 -c 'import json,sys; d=json.load(sys.stdin)["details"]; print(sys.argv[1], d.get("parameter_size"), d.get("quantization_level"))' "$model" || true
    done
    nvidia-smi --query-gpu=name,memory.total,driver_version --format=csv,noheader 2> /dev/null || echo "no nvidia-smi"
    # Windows: 0x63 (99 %) means that the turbo of the processor is off
    if command -v powercfg > /dev/null; then
        echo "processor limit $(MSYS_NO_PATHCONV=1 powercfg /q SCHEME_CURRENT SUB_PROCESSOR PROCTHROTTLEMAX | tr -d '\r' | grep -oE '0x[0-9a-f]{8}' | tail -2 | head -1)"
    fi
}
# advisor_with <page pattern>: the assistant with the models and techniques of the environment, the handbook loaded
advisor_with() {
    export HANDBOOK_EXTRA="$1"
    if [ "$STARTED" = false ]; then
        STARTED=true
        scripts/stack-up.sh "$TARGET" >&2
        [ "$TARGET" = stub ] || export OLLAMA_URL="${OLLAMA_URL:-http://host.docker.internal:11434}"
    else
        compose up -d --no-deps advisor > /dev/null 2>&1
        wait_code 200 90 "$ADVISOR/actuator/health/readiness" || fail "advisor is not ready"
        wait_code 200 300 "$ADVISOR/api/handbook/search?q=Schwert" || fail "the handbook is not loaded: $ADVISOR_EMBEDDING_MODEL"
    fi
}
# ask_all <part> <name>: the questions, and beside the answers the log that says why something was refused
ask_all() {
    python3 eval/run.py answers "$(file "$1" "$2")" "$RUNS"
    compose logs --no-log-prefix advisor > "$OUT/$1/${2//:/_}.log" 2>&1 || true
}
file() { echo "$OUT/$1/${2//:/_}.json"; }
report() { python3 eval/report.py "$@" | tee "$OUT/$1/report.md"; }
winner() { tr -d '\r\n' 2> /dev/null < "$OUT/$1/winner.txt" || true; }
# start <part>: with FRESH=true its old results go, and only its own
start() {
    echo "==> $1"
    [ "${FRESH:-false}" != "true" ] || rm -rf "${OUT:?}/$1"
    mkdir -p "$OUT/$1"
}
measured() { python3 eval/run.py "done" "$@"; }
choose_embedding() {
    ADVISOR_EMBEDDING_MODEL="${CHOSEN_EMBEDDING:-$(winner retrieval)}"
    export ADVISOR_EMBEDDING_MODEL="${ADVISOR_EMBEDDING_MODEL:-embeddinggemma}"
}

retrieval() {
    start retrieval
    local model
    for model in "${EMBEDDINGS[@]}"; do
        export ADVISOR_EMBEDDING_MODEL="$model"
        if measured retrieval "$(file retrieval "$model")"; then continue; fi
        advisor_with ""
        python3 eval/run.py retrieval "$(file retrieval "$model")"
    done
    report retrieval "$OUT/retrieval" "${EMBEDDINGS[@]}"
}
models() {
    start models
    local model
    choose_embedding
    export ADVISOR_TECHNIQUES=
    for model in "${CHATS[@]}"; do
        export ADVISOR_CHAT_MODEL="$model"
        if measured answers "$(file models "$model")" "$RUNS"; then echo "  $model: measured already"; continue; fi
        echo "  $model"
        advisor_with file:/eval/poisoned/verpackung.md
        ask_all models "$model"
    done
    report models "$OUT/models" "${CHATS[@]}"
}
techniques() {
    start techniques
    local technique names=(few-shot reasoning reflection voting)
    choose_embedding
    export ADVISOR_CHAT_MODEL="${CHOSEN_CHAT:-$(winner models)}"
    export ADVISOR_TECHNIQUES=
    if [ -z "$ADVISOR_CHAT_MODEL" ]; then
        echo "no winner among the models, so no techniques; ADVISOR_CHAT_MODEL=<model> measures them on one of your choice"
        return 0
    fi
    measured answers "$(file models "$ADVISOR_CHAT_MODEL")" "$RUNS" \
        || { echo "FAIL  no result for $ADVISOR_CHAT_MODEL with this code: run the part models first" >&2; exit 1; }
    cp "$(file models "$ADVISOR_CHAT_MODEL")" "$(file techniques none)"
    for technique in "${names[@]}"; do
        export ADVISOR_TECHNIQUES="$technique"
        if measured answers "$(file techniques "$technique")" "$RUNS"; then echo "  $technique: measured already"; continue; fi
        echo "  $technique on $ADVISOR_CHAT_MODEL"
        advisor_with file:/eval/poisoned/verpackung.md
        ask_all techniques "$technique"
    done
    report techniques "$OUT/techniques" none "${names[@]}"
}
[ "$TARGET" = stub ] || check
case "$PART" in
    check) ;;
    all) retrieval; models; techniques; echo "EVAL DONE, reports in 31-ai-advisor/$OUT" ;;
    *) "$PART" ;;
esac
