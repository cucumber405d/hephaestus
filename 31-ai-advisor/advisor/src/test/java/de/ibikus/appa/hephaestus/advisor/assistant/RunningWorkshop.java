package de.ibikus.appa.hephaestus.advisor.assistant;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** The real workshop from the neighbour module's jar, in a process of its own: two services never share a class path. */
public final class RunningWorkshop implements AutoCloseable {

    private static final Path JAR = Path.of("../workshop/target/ai-advisor-workshop-0.1.0-SNAPSHOT.jar");

    private final PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
    private final int port;
    private Process process;

    public RunningWorkshop() throws IOException {
        if (!Files.exists(JAR)) {
            throw new IllegalStateException(JAR + " is missing: build with -pl workshop,advisor");
        }
        try (var socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        postgres.start();
    }

    public URI url() {
        return URI.create("http://localhost:" + port);
    }

    public void start() throws IOException, InterruptedException {
        var builder = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx256m", "-jar", JAR.toString());
        builder.environment().put("PORT", String.valueOf(port));
        builder.environment().put("SPRING_DATASOURCE_URL", postgres.getJdbcUrl());
        builder.environment().put("SPRING_DATASOURCE_USERNAME", postgres.getUsername());
        builder.environment().put("SPRING_DATASOURCE_PASSWORD", postgres.getPassword());
        process = builder.redirectErrorStream(true)
                .redirectOutput(Path.of("target/workshop.log").toFile())
                .start();
        var deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        while (get("/actuator/health/readiness") != 200) {
            if (System.nanoTime() > deadline || !process.isAlive()) {
                throw new IllegalStateException("The workshop does not start, see target/workshop.log");
            }
            Thread.sleep(300);
        }
    }

    public void stop() throws InterruptedException {
        process.destroy();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
        }
    }

    private int get(String path) throws InterruptedException {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(
                            HttpRequest.newBuilder(url().resolve(path)).build(), HttpResponse.BodyHandlers.discarding())
                    .statusCode();
        } catch (IOException e) {
            return 0;
        }
    }

    @Override
    public void close() throws InterruptedException {
        if (process != null) {
            stop();
        }
        postgres.stop();
    }
}
