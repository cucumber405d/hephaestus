package de.ibikus.appa.hephaestus.flags.ordering.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.flags.ordering.application.fakes.FakeFeatureFlags;
import de.ibikus.appa.hephaestus.flags.ordering.application.fakes.FakeInventory;
import de.ibikus.appa.hephaestus.flags.ordering.application.fakes.InMemoryOrderRepository;
import de.ibikus.appa.hephaestus.flags.ordering.application.service.OrderService;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import java.time.Clock;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The flags at the HTTP edge: who the customer is, 503 for a paused intake, 409 with every short SKU. */
@WebMvcTest(OrdersController.class)
@Import({ProblemDetailsAdvice.class, OrdersControllerFlagsTest.Fakes.class})
class OrdersControllerFlagsTest {

    private static final String PROBLEMS = "https://hephaestus.ibikus.de/problems/";

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {

        @Bean
        FakeInventory fakeInventory() {
            return new FakeInventory();
        }

        @Bean
        FakeFeatureFlags fakeFeatureFlags() {
            return new FakeFeatureFlags();
        }

        @Bean
        OrderService orderService(FakeInventory inventory, FakeFeatureFlags flags) {
            return new OrderService(inventory, new InMemoryOrderRepository(), flags, Clock.systemUTC());
        }
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    FakeFeatureFlags flags;

    @Autowired
    FakeInventory inventory;

    @BeforeEach
    void defaults() {
        flags.reset();
        inventory.succeed();
        inventory.stock("ANVIL-01", 7);
        inventory.stock("TONGS-01", 7);
    }

    @Test
    void intakePausedIs503WithRetryAfter() {
        flags.intakeOpen = false;

        var result = post(json("ANVIL-01"), "c-1", null);

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result.getResponse().getHeader("Retry-After")).isEqualTo("5");
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo(PROBLEMS + "intake-paused");
    }

    @Test
    void shortageIs409WithAllSkus() {
        flags.precheck = true;
        inventory.stock("ANVIL-01", 0);
        inventory.stock("TONGS-01", 0);

        var result = post(json("TONGS-01", "ANVIL-01"), "c-1", null);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo(PROBLEMS + "insufficient-stock");
        assertThat(result).bodyJson().extractingPath("$.skus").asArray().containsExactly("ANVIL-01", "TONGS-01");
        assertThat(result.getResponse().getHeader("X-Stock-Precheck")).isEqualTo("on");
    }

    @Test
    void precheckHeaderOnEveryPost() {
        assertThat(post(json("ANVIL-01"), "c-1", null).getResponse().getHeader("X-Stock-Precheck"))
                .isEqualTo("off");
        flags.precheck = true;
        var placed = post(json("ANVIL-01"), "c-1", null);
        assertThat(placed).hasStatus(HttpStatus.CREATED);
        assertThat(placed.getResponse().getHeader("X-Stock-Precheck")).isEqualTo("on");
    }

    @Test
    void headersBecomeTheCustomer() {
        post(json("ANVIL-01"), "c-7", "wholesale");

        assertThat(flags.asked()).isNotEmpty().allMatch(Customer.of("c-7", "wholesale")::equals);
    }

    @Test
    void withoutHeadersTheCustomerIsAnonymous() {
        post(json("ANVIL-01"), null, null);

        assertThat(flags.asked()).isNotEmpty().allMatch(Customer.of(null, null)::equals);
    }

    @Test
    void fiftyOneLinesIs400() {
        flags.maxLines = 50;
        var skus = IntStream.rangeClosed(1, 51).mapToObj("SKU-%02d"::formatted).toArray(String[]::new);

        assertThat(post(json(skus), "c-1", "wholesale")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void fiftyLinesForWholesaleIs201() {
        flags.maxLines = 50;
        var skus = IntStream.rangeClosed(1, 50).mapToObj("SKU-%02d"::formatted).toArray(String[]::new);

        assertThat(post(json(skus), "c-1", "wholesale")).hasStatus(HttpStatus.CREATED);
    }

    private MvcTestResult post(String body, String customer, String segment) {
        var request = mvc.post()
                .uri("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (customer != null) {
            request = request.header("X-Customer-Id", customer);
        }
        if (segment != null) {
            request = request.header("X-Customer-Segment", segment);
        }
        return request.exchange();
    }

    private static String json(String... skus) {
        return java.util.Arrays.stream(skus)
                .map("{\"sku\":\"%s\",\"quantity\":1}"::formatted)
                .collect(Collectors.joining(",", "{\"lines\":[", "]}"));
    }
}
