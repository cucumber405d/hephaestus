package de.ibikus.appa.hephaestus.advisor.workshop.adapter.in.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.advisor.workshop.PostgresTestcontainers;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** The tools as an MCP client sees them. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainers.class)
class WorkshopToolsIT {

    @LocalServerPort
    int port;

    private McpSyncClient client;

    @BeforeEach
    void connect() {
        client = McpClient.sync(HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
                        .build())
                .build();
        client.initialize();
    }

    @AfterEach
    void disconnect() {
        client.closeGracefully();
    }

    /** The right of the model ends here: a tool that changes something must not appear unnoticed. */
    @Test
    void toolsListIsExactlyTwoReadOnlyTools() {
        assertThat(client.listTools().tools())
                .extracting(McpSchema.Tool::name)
                .containsExactlyInAnyOrder("findItems", "stockOf");
        assertThat(client.listTools().tools())
                .allSatisfy(
                        tool -> assertThat(tool.annotations().readOnlyHint()).isTrue());
    }

    @Test
    void findsItems() {
        var found = call("findItems", Map.of("text", "Langschwert"));
        assertThat(found.isError()).isNotEqualTo(true);
        assertThat(text(found)).contains("SW-101", "420.00", "\"stock\":3");
    }

    @Test
    void tellsTheStock() {
        assertThat(text(call("stockOf", Map.of("itemId", "SW-104")))).contains("Damastdolch", "\"stock\":0");
    }

    @Test
    void wrongArgumentsGiveAnErrorTheModelCanRead() {
        var unknown = call("stockOf", Map.of("itemId", "XX-999"));
        assertThat(unknown.isError()).isTrue();
        assertThat(text(unknown)).contains("XX-999").doesNotContain("Exception", "\tat ");
        assertThat(call("findItems", Map.of("text", "Axt", "category", "FOOD")).isError())
                .isTrue();
    }

    private McpSchema.CallToolResult call(String name, Map<String, Object> arguments) {
        return client.callTool(new McpSchema.CallToolRequest(name, arguments));
    }

    private static String text(McpSchema.CallToolResult result) {
        return ((McpSchema.TextContent) result.content().getFirst()).text();
    }
}
