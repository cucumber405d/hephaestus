package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.ollama;

import de.ibikus.appa.hephaestus.advisor.assistant.ModelProperties;
import de.ibikus.appa.hephaestus.advisor.assistant.Technique;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Brain;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.ItemTools;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ContextWindow;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Draft;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Evidence;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Reply;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Route;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Routed;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Wish;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** The model behind Ollama: one prompt per task, answers in the shape of a JSON schema, a short leash for the tools. */
@Component
class OllamaBrain implements Brain {

    /** A model that has not found it after five looks will not find it with fifty. */
    static final int MAX_TOOL_CALLS = 5;

    private static final String ROUTE_SCHEMA = """
            {"type": "object", "properties": {
              "route": {"type": "string", "enum": ["HANDBOOK", "ITEMS", "OTHER"]},
              "query": {"type": "string"}},
             "required": ["route", "query"]}""";

    private static final String ANSWER_SCHEMA = """
            {"type": "object", "properties": {
              "answerable": {"type": "boolean"},
              "text": {"type": "string"},
              "sources": {"type": "array", "items": {"type": "string"}},
              "items": {"type": "array", "items": {"type": "string"}},
              "wishItem": {"type": "string"},
              "wishQuantity": {"type": "integer"}},
             "required": ["answerable", "text", "sources", "items", "wishItem", "wishQuantity"]}""";

    /** The reasons stand first: a model writes from left to right and cannot give reasons for what it has not thought of. */
    private static final String REASONED_ANSWER_SCHEMA = ANSWER_SCHEMA
            .replace("\"properties\": {", "\"properties\": {\n  \"reasoning\": {\"type\": \"string\"},")
            .replace("\"required\": [", "\"required\": [\"reasoning\", ");

    private static final String REASONING_RULE =
            "\n6. Schreibe zuerst in reasoning in höchstens drei Sätzen, welche Stelle die Frage beantwortet und warum.\n";

    private static final int VOTES = 3;

    private static final Logger LOG = LoggerFactory.getLogger(OllamaBrain.class);

    private record RouteJson(
            @Nullable Route route, @Nullable String query) {}

    private record AnswerJson(
            @Nullable Boolean answerable,
            @Nullable String text,
            @Nullable List<String> sources,
            @Nullable List<String> items,
            @Nullable String wishItem,
            @Nullable Integer wishQuantity) {}

    private final ChatModel model;
    private final ModelProperties properties;
    private final String name;
    private final ContextWindow window;
    private final JsonMapper json = JsonMapper.shared();

    OllamaBrain(ChatModel model, ModelProperties properties, @Value("${spring.ai.ollama.chat.model}") String name) {
        this.model = model;
        this.properties = properties;
        this.name = name;
        this.window = new ContextWindow(properties.contextWindow() - properties.maxAnswerTokens());
    }

    @Override
    public Reply<Routed> route(String question, History history) {
        var response = call(
                messages(rules("route"), Evidence.NONE, history, (none, said) -> Prompts.question(question, said)),
                options().outputSchema(ROUTE_SCHEMA).build());
        var read = read(text(response), RouteJson.class);
        // when in doubt the handbook: the check of the answer comes later anyway
        var route = read == null || read.route() == null ? Route.HANDBOOK : read.route();
        var query = read == null || read.query() == null || read.query().isBlank() ? question : read.query();
        return new Reply<>(new Routed(route, query), tokens(response));
    }

    @Override
    public Reply<List<ItemFact>> lookUp(String question, History history, ItemTools.Toolbox toolbox) {
        var messages = new ArrayList<>(
                messages(rules("tools"), Evidence.NONE, history, (none, said) -> Prompts.question(question, said)));
        var options = options()
                .toolCallbacks(
                        toolbox.tools().stream().map(OllamaBrain::declaration).toList())
                .build();
        var seen = new LinkedHashMap<String, ItemFact>();
        int tokens = 0;
        int calls = 0;
        while (calls < MAX_TOOL_CALLS) {
            var response = call(messages, options);
            tokens += tokens(response);
            var answer = response.getResult().getOutput();
            if (!answer.hasToolCalls()) {
                break;
            }
            messages.add(answer);
            var results = new ArrayList<ToolResponseMessage.ToolResponse>();
            for (var wanted : answer.getToolCalls()) {
                // the model may ask for several at once; every request gets an answer, beyond the limit a refusal
                var result = calls++ < MAX_TOOL_CALLS
                        ? toolbox.call(wanted.name(), wanted.arguments())
                        : new ItemTools.Result("Zu viele Aufrufe.", List.of());
                LOG.info(
                        "Tool {} {}: {} items",
                        wanted.name(),
                        wanted.arguments(),
                        result.items().size());
                result.items().forEach(item -> seen.put(item.id(), item));
                results.add(new ToolResponseMessage.ToolResponse(wanted.id(), wanted.name(), result.text()));
            }
            messages.add(ToolResponseMessage.builder().responses(results).build());
        }
        return new Reply<>(List.copyOf(seen.values()), tokens);
    }

    @Override
    public Reply<Draft> answer(Route route, String question, Evidence evidence, History history) {
        var reply = properties.techniques().contains(Technique.VOTING)
                ? vote(question, evidence, history)
                : answer(question, evidence, history, options());
        if (!properties.techniques().contains(Technique.REFLECTION)) {
            return reply;
        }
        var second = draft(
                rules("reflect"),
                ANSWER_SCHEMA,
                evidence,
                History.EMPTY,
                (shown, said) -> Prompts.reflect(question, shown, json.writeValueAsString(answerJson(reply.value()))),
                options());
        return new Reply<>(second.value(), reply.tokens() + second.tokens());
    }

    private Reply<Draft> answer(
            String question, Evidence evidence, History history, OllamaChatOptions.Builder options) {
        boolean reasoning = properties.techniques().contains(Technique.REASONING);
        var rules = rules("answer")
                + (reasoning ? REASONING_RULE : "")
                + (properties.techniques().contains(Technique.FEW_SHOT) ? rules("examples") : "");
        return draft(
                rules,
                reasoning ? REASONED_ANSWER_SCHEMA : ANSWER_SCHEMA,
                evidence,
                history,
                (shown, said) -> Prompts.evidence(question, shown, said),
                options);
    }

    /** Texts are never equal, so the vote is about what an answer claims: whether, from where, which items, what to buy. */
    private Reply<Draft> vote(String question, Evidence evidence, History history) {
        var votes = new LinkedHashMap<Object, List<Draft>>();
        int tokens = 0;
        for (int seed = 1; seed <= VOTES; seed++) {
            var reply = answer(
                    question, evidence, history, options().temperature(0.7).seed(seed));
            tokens += reply.tokens();
            var draft = reply.value();
            var claim = Arrays.asList(
                    draft.answerable(), Set.copyOf(draft.sources()), Set.copyOf(draft.items()), draft.wish());
            votes.computeIfAbsent(claim, none -> new ArrayList<>()).add(draft);
        }
        var most =
                votes.values().stream().max(Comparator.comparingInt(List::size)).orElseThrow();
        // three answers and three opinions: the model does not know
        return new Reply<>(most.size() == 1 ? Draft.unknown() : most.getFirst(), tokens);
    }

    @Override
    public Reply<Draft> repair(Route route, String question, Evidence evidence, Draft bad, List<String> problems) {
        return draft(
                rules("repair"),
                ANSWER_SCHEMA,
                evidence,
                History.EMPTY,
                (shown, said) -> Prompts.repair(question, shown, bad, problems),
                options());
    }

    @Override
    public Reply<String> summarise(History history) {
        var response = call(
                messages(rules("summary"), Evidence.NONE, history, (none, said) -> Prompts.conversation(said)),
                options().build());
        return new Reply<>(text(response).strip(), tokens(response));
    }

    private static String rules(String task) {
        return Prompts.system(task);
    }

    private List<Message> messages(
            String rules, Evidence evidence, History history, BiFunction<Evidence, History, String> prompt) {
        return List.of(new SystemMessage(rules), new UserMessage(window.fit(rules, evidence, history, prompt)));
    }

    private Reply<Draft> draft(
            String rules,
            String schema,
            Evidence evidence,
            History history,
            BiFunction<Evidence, History, String> prompt,
            OllamaChatOptions.Builder options) {
        var response = call(
                messages(rules, evidence, history, prompt),
                options.outputSchema(schema).build());
        var read = read(text(response), AnswerJson.class);
        return new Reply<>(read == null ? Draft.unreadable() : draft(read), tokens(response));
    }

    private static AnswerJson answerJson(Draft draft) {
        var wish = draft.wish();
        return new AnswerJson(
                draft.answerable(),
                draft.text(),
                draft.sources(),
                draft.items(),
                wish == null ? "" : wish.itemId(),
                wish == null ? 0 : wish.quantity());
    }

    private static Draft draft(AnswerJson read) {
        var item = read.wishItem();
        var quantity = read.wishQuantity();
        return new Draft(
                read.answerable() == null || read.answerable(),
                read.text() == null ? "" : read.text().strip(),
                read.sources() == null ? List.of() : read.sources(),
                read.items() == null ? List.of() : read.items(),
                item == null || item.isBlank() || quantity == null || quantity < 1 ? null : new Wish(item, quantity));
    }

    private OllamaChatOptions.Builder options() {
        return OllamaChatOptions.builder()
                .model(name)
                .temperature(0.0)
                .numCtx(properties.contextWindow())
                .numPredict(properties.maxAnswerTokens())
                .disableThinking();
    }

    private ChatResponse call(List<Message> messages, OllamaChatOptions options) {
        try {
            return model.call(new Prompt(messages, options));
        } catch (RuntimeException e) {
            throw new ModelUnavailableException("The model " + name + " does not answer", e);
        }
    }

    private static String text(ChatResponse response) {
        var text = response.getResult().getOutput().getText();
        return text == null ? "" : text;
    }

    private static int tokens(ChatResponse response) {
        var total = response.getMetadata().getUsage().getTotalTokens();
        return total == null ? 0 : total;
    }

    private <T> @Nullable T read(String text, Class<T> type) {
        try {
            return json.readValue(text, type);
        } catch (JacksonException e) {
            LOG.warn("The model did not keep to the schema: {}", e.getOriginalMessage());
            return null;
        }
    }

    /** Only the description for the model: this class calls the tools itself, so that nothing runs unseen. */
    private static ToolCallback declaration(ItemTools.Tool tool) {
        var definition = ToolDefinition.builder()
                .name(tool.name())
                .description(tool.description())
                .inputSchema(tool.schema())
                .build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public String call(String input) {
                throw new IllegalStateException("Tools are called by OllamaBrain");
            }
        };
    }
}
