package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.mcp;

import de.ibikus.appa.hephaestus.advisor.assistant.WorkshopProperties;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.ItemTools;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.WorkshopUnavailableException;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The tools of the workshop over MCP. A session per question: there is none to lose when the workshop restarts. */
@Component
class McpItemTools implements ItemTools {

    /** A tool the workshop adds tomorrow does not reach the model by itself. */
    private static final Set<String> ALLOWED = Set.of("findItems", "stockOf");

    private final WorkshopProperties properties;
    private final JsonMapper json = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    McpItemTools(WorkshopProperties properties) {
        this.properties = properties;
    }

    @Override
    public Toolbox open() {
        var client = McpClient.sync(HttpClientStreamableHttpTransport.builder(
                                properties.url().toString())
                        .connectTimeout(properties.timeout())
                        .build())
                .requestTimeout(properties.timeout())
                .initializationTimeout(properties.timeout())
                .build();
        try {
            client.initialize();
            var tools = client.listTools().tools().stream()
                    .filter(tool -> ALLOWED.contains(tool.name()))
                    .map(tool -> new Tool(tool.name(), tool.description(), json.writeValueAsString(tool.inputSchema())))
                    .toList();
            return new Session(client, tools);
        } catch (RuntimeException e) {
            client.close();
            throw new WorkshopUnavailableException("The workshop does not offer its tools", e);
        }
    }

    private final class Session implements Toolbox {

        private final McpSyncClient client;
        private final List<Tool> tools;

        private Session(McpSyncClient client, List<Tool> tools) {
            this.client = client;
            this.tools = tools;
        }

        @Override
        public List<Tool> tools() {
            return tools;
        }

        /** What the model got wrong goes back to the model as a text; only a silent workshop is an exception. */
        @Override
        public Result call(String name, String arguments) {
            if (tools.stream().noneMatch(tool -> tool.name().equals(name))) {
                return new Result("Das Werkzeug " + name + " gibt es nicht.", List.of());
            }
            try {
                Map<String, Object> read = json.readValue(arguments, new TypeReference<>() {});
                var result = client.callTool(new McpSchema.CallToolRequest(name, read));
                var text = result.content().stream()
                        .filter(McpSchema.TextContent.class::isInstance)
                        .map(content -> ((McpSchema.TextContent) content).text())
                        .collect(Collectors.joining("\n"));
                return new Result(text, Boolean.TRUE.equals(result.isError()) ? List.of() : items(text));
            } catch (JacksonException e) {
                return new Result("Die Argumente sind kein gültiges JSON.", List.of());
            } catch (McpError e) {
                return new Result("Falscher Aufruf: " + e.getMessage(), List.of());
            } catch (RuntimeException e) {
                throw new WorkshopUnavailableException("The workshop does not answer " + name, e);
            }
        }

        private List<ItemFact> items(String text) {
            JsonNode node = json.readTree(text);
            return node.isArray()
                    ? json.convertValue(node, new TypeReference<List<ItemFact>>() {})
                    : List.of(json.treeToValue(node, ItemFact.class));
        }

        @Override
        public void close() {
            client.close();
        }
    }
}
