package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import de.ibikus.appa.hephaestus.bdd.steps.compose.ComposeSteps;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 13: the Strangler Fig — the monolith's local forge is cut over to forge-service while custom orders keep coming
 * and a smith bot keeps working; then the monolith drains, the local forge is decommissioned, and a reconciliation
 * shows every accepted custom order with exactly one finished work order. The steps drive the subproject's own
 * scripts (cutover.sh, reconcile.sh) and its traffic jar (bot, generator).
 */
public class StranglerSteps {

    private final ScenarioContext context;
    private final Commands commands;
    private final ComposeSteps compose;
    private final Path home = Settings.current().repoRoot().resolve("13-modular-monolith");
    private Path run;
    private Process generator;

    public StranglerSteps(ScenarioContext context, Commands commands, ComposeSteps compose) {
        this.context = context;
        this.commands = commands;
        this.compose = compose;
    }

    @Given("the monolith makes the work orders")
    public void before() {
        cutover("before");
    }

    @Given("a smith bot works on the work orders all the time")
    public void bot() {
        Process bot = java(
                "bot",
                "bot.log",
                List.of(
                        "MONOLITH_URL=http://localhost:18080",
                        "SERVICE_URL=http://localhost:18081",
                        "INTERVAL_MS=500"));
        context.onCleanup(bot::destroy);
    }

    @Given("custom orders arrive at {int} per second for {int} seconds")
    public void generate(int rate, int seconds) {
        generator = java(
                "generate",
                "generator.log",
                List.of(
                        "ORDERS_URL=http://localhost:18080",
                        "RATE=" + rate,
                        "SECONDS=" + seconds,
                        "OUT=" + run().resolve("orders.csv")));
        context.onCleanup(generator::destroy);
    }

    @When("the work orders are cut over to forge-service")
    public void cutoverStep() {
        cutover("cutover");
    }

    @Then("the order generator finishes without errors")
    public void generatorDone() throws InterruptedException, IOException {
        assertThat(generator.waitFor(10, TimeUnit.MINUTES))
                .as("generator finished")
                .isTrue();
        assertThat(generator.exitValue())
                .as("generator exit; log: %s", tail(run().resolve("generator.log")))
                .isZero();
    }

    @When("the monolith drains its work orders")
    public void drain() {
        script(
                Duration.ofMinutes(4),
                Commands.bash(),
                "-c",
                "DRAIN_TIMEOUT=180 " + path("scripts/cutover.sh") + " drain");
    }

    @When("the local forge is decommissioned")
    public void decommission() {
        cutover("decommission");
    }

    @Then("every accepted custom order has exactly one finished work order")
    public void reconcile() {
        script(
                Duration.ofMinutes(4),
                Commands.bash(),
                "-c",
                "WAIT_S=120 " + path("scripts/reconcile.sh") + " "
                        + run().resolve("orders.csv").toString().replace('\\', '/'));
    }

    @Then("both the monolith and forge-service have served work orders")
    public void bothServed() {
        int local = count("postgres-monolith", "workshop", "workshop", "select count(*) from forge.work_order");
        int service = count("postgres-forge", "forge", "forge", "select count(*) from work_order");
        assertThat(local).as("work orders in the monolith (before the cutover)").isPositive();
        assertThat(service)
                .as("work orders in forge-service (after the cutover)")
                .isPositive();
    }

    private void cutover(String step) {
        script(Duration.ofMinutes(2), Commands.bash(), path("scripts/cutover.sh"), step);
    }

    private void script(Duration timeout, String... argv) {
        Commands.Result result = commands.run(List.of(argv), timeout);
        assertThat(result.exit())
                .as("%s: %s", String.join(" ", argv), result.out())
                .isZero();
    }

    private Process java(String mode, String log, List<String> env) {
        try {
            String javaBin =
                    Path.of(System.getProperty("java.home"), "bin", "java").toString();
            ProcessBuilder pb = new ProcessBuilder(javaBin, "-jar", path("traffic/target/traffic.jar"), mode)
                    .redirectErrorStream(true)
                    .redirectOutput(run().resolve(log).toFile());
            for (String kv : env) {
                pb.environment().put(kv.substring(0, kv.indexOf('=')), kv.substring(kv.indexOf('=') + 1));
            }
            return pb.start();
        } catch (IOException e) {
            throw new IllegalStateException("cannot start the traffic jar (" + mode + ")", e);
        }
    }

    private int count(String service, String user, String db, String sql) {
        return Integer.parseInt(
                compose.exec(service, "psql", "-U", user, "-d", db, "-Atc", sql).strip());
    }

    private Path run() {
        if (run == null) {
            run = home.resolve("target").resolve("bdd-" + System.currentTimeMillis());
            try {
                Files.createDirectories(run);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return run;
    }

    private String path(String relative) {
        return home.resolve(relative).toString().replace(File.separatorChar, '/');
    }

    private static String tail(Path log) throws IOException {
        List<String> lines = Files.readAllLines(log);
        return String.join("\n", lines.subList(Math.max(0, lines.size() - 5), lines.size()));
    }
}
