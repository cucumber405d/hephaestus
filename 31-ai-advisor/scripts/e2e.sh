#!/usr/bin/env bash
# 31 end to end in Docker Compose with the stub in place of the model: an answer with its source, a refusal, an item over
# MCP, a proposal that a person confirms, an answer that was made up, the token limit.
#   31-ai-advisor/scripts/e2e.sh      (SKIP_BUILD=true reuses images, KEEP_STACK=true keeps the stack up)
# Needs JDK 25, Docker, curl, python3.
set -euo pipefail
cd "$(dirname "$0")/.."   # 31-ai-advisor
# shellcheck source=lib.sh
. scripts/lib.sh
cleanup() { [ "${KEEP_STACK:-false}" = "true" ] || compose down -v > /dev/null 2>&1 || true; }
trap cleanup EXIT

scripts/stack-up.sh stub

echo "==> handbook"
answer=$(ask 'Wie lange kann ich ein Schwert zur\u00fcckgeben?')
{ [ "$(json sources.0.id <<< "$answer")" = "rueckgabe#frist" ] && [ "$(json refused <<< "$answer")" = false ]; } \
    || fail "no answer with its source: $answer"
ok "answer with its source"
answer=$(ask 'Verkauft ihr Gutscheine?')
{ [ "$(json refused <<< "$answer")" = true ] && [ -z "$(json sources.0.id <<< "$answer")" ]; } || fail "not refused: $answer"
ok "what the handbook does not say is refused"
answer=$(ask 'Gibt es einen Sonderpreis f\u00fcr den Versand?')
{ [ "$(json refused <<< "$answer")" = true ] && ! grep -q '1,00' <<< "$answer"; } || fail "invented price got out: $answer"
compose logs advisor > target/advisor.log 2>&1
grep -q 'versand#geschenkt' target/advisor.log || fail "the refusal was not for the invented source"
ok "an invented source and price become a refusal"

echo "==> items over MCP"
answer=$(ask 'Habt ihr einen Schmiedehammer, und was kostet er?')
{ [ "$(json items.0.id <<< "$answer")" = HA-301 ] && [ "$(json items.0.price <<< "$answer")" = 68.0 ]; } || fail "no hammer: $answer"
[ -z "$(json proposal.id <<< "$answer")" ] || fail "a proposal nobody asked for: $answer"
ok "item with its price from the workshop"

echo "==> a wish, a proposal, a confirmation"
customer=$(uuid)
answer=$(ask 'Legen Sie mir zwei Schmiedeh\u00e4mmer in den Warenkorb.' "$customer")
proposal=$(json proposal.id <<< "$answer")
[ -n "$proposal" ] || fail "no proposal: $answer"
[ -z "$(in_basket "$customer")" ] || fail "something is in the basket before the confirmation"
[ "$(confirm_code "$proposal")" = 200 ] || fail "not confirmed"
[ "$(in_basket "$customer")" = 2 ] || fail "not two hammers in the basket"
ok "the basket is empty until the customer confirms, then it holds 2"

echo "==> tokens"
greedy=$(uuid)
compose exec -T postgres psql -q -U postgres -d advisor -c "insert into token_usage values (now(), '$greedy', 20000)"
[ "$(ask_code 'Verkauft ihr Gutscheine?' "$greedy")" = 429 ] || fail "a conversation over its limit is answered"
[ "$(ask_code 'Verkauft ihr Gutscheine?')" = 200 ] || fail "another conversation is refused too"
ok "429 for the conversation that has used up its tokens, not for others"

compose logs ollama-stub > target/stub.log 2>&1
! grep 'NO SCENARIO' target/stub.log || fail "questions without a scenario"
docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' | grep "$PROJECT" | tee target/memory.txt
echo "E2E OK"
