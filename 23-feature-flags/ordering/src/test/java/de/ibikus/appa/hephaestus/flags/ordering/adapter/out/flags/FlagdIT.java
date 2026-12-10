package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import dev.openfeature.contrib.providers.flagd.FlagdProvider;
import dev.openfeature.sdk.OpenFeatureAPI;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

/**
 * The adapter against a real flagd with the repository's flags/flags.json. The file is copied into the container (not
 * bind-mounted: from a Windows disk Docker Desktop does not pass file change events on, flagd would not see edits).
 */
class FlagdIT {

    static final String IMAGE = System.getProperty("flagd.image", "ghcr.io/open-feature/flagd:v0.19.0");
    static final Path FLAGS = Path.of("..", "flags", "flags.json");
    static final String IN_CONTAINER = "/flags/flags.json";
    static final Customer WHOLESALE = Customer.of("c-7", "wholesale");

    static GenericContainer<?> shared;
    static OpenFeatureFlags inProcess;

    @BeforeAll
    static void start() throws IOException {
        shared = flagd(read());
        shared.start();
        inProcess = flags(shared, FlagsProperties.Mode.IN_PROCESS);
    }

    @AfterAll
    static void stop() {
        shared.stop();
    }

    @Test
    void fractionalIsStickyPerCustomer() {
        var customer = Customer.of("c-42", "retail");
        var first = inProcess.stockPrecheck(customer);

        assertThat(IntStream.range(0, 100).mapToObj(i -> inProcess.stockPrecheck(customer)))
                .allMatch(value -> value == first);
    }

    @Test
    void fractionalShareMatches() {
        var on = IntStream.range(0, 1000)
                .filter(i -> inProcess.stockPrecheck(Customer.of("c-" + i, "retail")))
                .count();

        // flags.json starts the rollout at 10 %
        assertThat(on).isBetween(70L, 130L);
    }

    @Test
    void targetingReadsTheSegment() {
        assertThat(inProcess.maxOrderLines(WHOLESALE)).isEqualTo(50);
        assertThat(inProcess.maxOrderLines(Customer.of("c-7", "retail"))).isEqualTo(20);
    }

    @Test
    void fileChangeAppliesWithoutRestart() throws IOException {
        // order-intake's default variant to "off" (a regex: the checkout may have CRLF line ends)
        var paused = read().replaceFirst("(\"order-intake\"[\\s\\S]*?\"defaultVariant\": )\"on\"", "$1\"off\"");
        assertThat(paused).isNotEqualTo(read());
        try {
            shared.copyFileToContainer(Transferable.of(paused), IN_CONTAINER);

            assertThat(within(Duration.ofSeconds(10), () -> !inProcess.orderIntakeOpen(WHOLESALE)))
                    .isTrue();
        } finally {
            shared.copyFileToContainer(Transferable.of(read()), IN_CONTAINER);
            within(Duration.ofSeconds(10), () -> inProcess.orderIntakeOpen(WHOLESALE));
        }
    }

    /** In-process keeps evaluating the last flag set it received: a flagd restart is no outage. */
    @Test
    void inProcessKeepsTheLastFlagSetWhenFlagdStops() throws IOException {
        try (var own = flagd(read())) {
            own.start();
            var flags = flags(own, FlagsProperties.Mode.IN_PROCESS);
            assertThat(flags.maxOrderLines(WHOLESALE)).isEqualTo(50);

            own.stop();

            assertThat(during(Duration.ofSeconds(10), () -> flags.maxOrderLines(WHOLESALE) == 50))
                    .isTrue();
        }
    }

    /** RPC asks flagd for every evaluation: without flagd the code defaults answer. */
    @Test
    void rpcFallsBackToDefaultsWhenFlagdStops() throws IOException {
        try (var own = flagd(read())) {
            own.start();
            var flags = flags(own, FlagsProperties.Mode.RPC);
            assertThat(flags.maxOrderLines(WHOLESALE)).isEqualTo(50);

            own.stop();

            assertThat(within(Duration.ofSeconds(15), () -> flags.maxOrderLines(WHOLESALE) == 20))
                    .isTrue();
        }
    }

    static GenericContainer<?> flagd(String flagsJson) {
        return new GenericContainer<>(DockerImageName.parse(IMAGE))
                .withCopyToContainer(Transferable.of(flagsJson), IN_CONTAINER)
                .withCommand("start", "--uri", "file:" + IN_CONTAINER)
                .withExposedPorts(8013, 8014, 8015)
                .waitingFor(Wait.forHttp("/healthz").forPort(8014));
    }

    static OpenFeatureFlags flags(GenericContainer<?> flagd, FlagsProperties.Mode mode) {
        var port = flagd.getMappedPort(mode == FlagsProperties.Mode.IN_PROCESS ? 8015 : 8013);
        var properties = new FlagsProperties(mode, flagd.getHost(), port, Duration.ofMillis(500));
        var domain = "it-" + UUID.randomUUID();
        OpenFeatureAPI.getInstance()
                .setProviderAndWait(domain, new FlagdProvider(FeatureFlagsConfiguration.options(properties)));
        return new OpenFeatureFlags(OpenFeatureAPI.getInstance().getClient(domain));
    }

    static String read() throws IOException {
        return Files.readString(FLAGS, StandardCharsets.UTF_8);
    }

    /** True as soon as the condition holds, false if it never did within the time. */
    static boolean within(Duration time, BooleanSupplier condition) {
        var deadline = System.nanoTime() + time.toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return true;
            }
            sleep();
        }
        return false;
    }

    /** True if the condition held at every check for the whole time. */
    static boolean during(Duration time, BooleanSupplier condition) {
        var deadline = System.nanoTime() + time.toNanos();
        while (System.nanoTime() < deadline) {
            if (!condition.getAsBoolean()) {
                return false;
            }
            sleep();
        }
        return true;
    }

    static void sleep() {
        try {
            Thread.sleep(250);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
