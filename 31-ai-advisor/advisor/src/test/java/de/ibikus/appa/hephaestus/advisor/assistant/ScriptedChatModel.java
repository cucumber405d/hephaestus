package de.ibikus.appa.hephaestus.advisor.assistant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/** A model that says what the test has written down, in this order; one call more than expected is an error. */
public class ScriptedChatModel implements ChatModel {

    public final List<Prompt> prompts = new ArrayList<>();
    private final Deque<AssistantMessage> script = new ArrayDeque<>();

    public ScriptedChatModel says(String... texts) {
        Arrays.stream(texts)
                .forEach(text ->
                        script.add(AssistantMessage.builder().content(text).build()));
        return this;
    }

    public ScriptedChatModel wants(String tool, String arguments) {
        script.add(AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall("id-" + script.size(), "function", tool, arguments)))
                .build());
        return this;
    }

    @Override
    public synchronized ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        if (script.isEmpty()) {
            throw new IllegalStateException("The script has ended, but the model is asked: " + prompt.getContents());
        }
        return new ChatResponse(
                List.of(new Generation(script.poll())),
                ChatResponseMetadata.builder().usage(new DefaultUsage(100, 10)).build());
    }

    public synchronized void reset() {
        prompts.clear();
        script.clear();
    }

    public String system(int call) {
        return prompts.get(call).getInstructions().getFirst().getText();
    }

    public String user(int call) {
        return prompts.get(call).getInstructions().get(1).getText();
    }
}
