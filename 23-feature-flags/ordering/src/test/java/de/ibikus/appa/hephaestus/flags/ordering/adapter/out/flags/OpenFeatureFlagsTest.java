package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import dev.openfeature.sdk.EvaluationContext;
import dev.openfeature.sdk.FeatureProvider;
import dev.openfeature.sdk.Hook;
import dev.openfeature.sdk.HookContext;
import dev.openfeature.sdk.Metadata;
import dev.openfeature.sdk.OpenFeatureAPI;
import dev.openfeature.sdk.ProviderEvaluation;
import dev.openfeature.sdk.Value;
import dev.openfeature.sdk.exceptions.GeneralError;
import dev.openfeature.sdk.providers.memory.Flag;
import dev.openfeature.sdk.providers.memory.InMemoryProvider;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The adapter against OpenFeature's in-memory provider: values, context, safe defaults. */
class OpenFeatureFlagsTest {

    private static final Customer WHOLESALE = Customer.of("c-7", "wholesale");

    @Test
    void readsEachFlag() {
        var flags = flags(new InMemoryProvider(Map.of(
                "order-intake", bool(false),
                "order-stock-precheck", bool(true),
                "max-order-lines", number(50))));

        assertThat(flags.orderIntakeOpen(WHOLESALE)).isFalse();
        assertThat(flags.stockPrecheck(WHOLESALE)).isTrue();
        assertThat(flags.maxOrderLines(WHOLESALE)).isEqualTo(50);
    }

    @Test
    void readsTheOtherValues() {
        var flags = flags(new InMemoryProvider(Map.of(
                "order-intake", bool(true),
                "order-stock-precheck", bool(false),
                "max-order-lines", number(30))));

        assertThat(flags.orderIntakeOpen(WHOLESALE)).isTrue();
        assertThat(flags.stockPrecheck(WHOLESALE)).isFalse();
        assertThat(flags.maxOrderLines(WHOLESALE)).isEqualTo(30);
    }

    @Test
    void theCustomerIsTheEvaluationContext() {
        var seen = new ArrayList<EvaluationContext>();
        var domain = domain();
        OpenFeatureAPI.getInstance()
                .setProviderAndWait(domain, new InMemoryProvider(Map.of("max-order-lines", number(50))));
        var client = OpenFeatureAPI.getInstance().getClient(domain);
        client.addHooks(new Hook<Object>() {
            @Override
            public Optional<EvaluationContext> before(HookContext<Object> ctx, Map<String, Object> hints) {
                seen.add(ctx.getCtx());
                return Optional.empty();
            }
        });

        new OpenFeatureFlags(client).maxOrderLines(WHOLESALE);

        assertThat(seen).hasSize(1);
        assertThat(seen.getFirst().getTargetingKey()).isEqualTo("c-7");
        assertThat(seen.getFirst().getValue("segment").asString()).isEqualTo("wholesale");
    }

    @Test
    void defaultsWhenProviderNotReady() {
        // Set without waiting, as FeatureFlagsConfiguration does: the provider never becomes ready
        var domain = domain();
        OpenFeatureAPI.getInstance().setProvider(domain, new UnreachableProvider());
        var flags = new OpenFeatureFlags(OpenFeatureAPI.getInstance().getClient(domain));

        assertThat(flags.orderIntakeOpen(WHOLESALE)).isTrue();
        assertThat(flags.stockPrecheck(WHOLESALE)).isFalse();
        assertThat(flags.maxOrderLines(WHOLESALE)).isEqualTo(20);
    }

    @Test
    void typeMismatchFallsBackToDefault() {
        var flags = flags(new InMemoryProvider(Map.of(
                "max-order-lines",
                Flag.<String>builder()
                        .variant("fifty", "fifty")
                        .defaultVariant("fifty")
                        .build())));

        assertThat(flags.maxOrderLines(WHOLESALE)).isEqualTo(20);
    }

    @Test
    void metricsHookCountsEvaluations() {
        var registry = new SimpleMeterRegistry();
        var domain = domain();
        OpenFeatureAPI.getInstance()
                .setProviderAndWait(domain, new InMemoryProvider(Map.of("order-stock-precheck", bool(true))));
        var client = OpenFeatureAPI.getInstance().getClient(domain);
        client.addHooks(new FlagMetricsHook(registry));

        new OpenFeatureFlags(client).stockPrecheck(WHOLESALE);

        assertThat(registry.get(FlagMetricsHook.METRIC)
                        .tag("key", "order-stock-precheck")
                        .tag("variant", "on")
                        .counter()
                        .count())
                .isEqualTo(1.0);
    }

    // Waits for the provider: setProvider initialises on another thread, and an evaluation before that returns the
    // defaults (the tests passed on a fast laptop and failed in CI)
    private static OpenFeatureFlags flags(FeatureProvider provider) {
        var domain = domain();
        OpenFeatureAPI.getInstance().setProviderAndWait(domain, provider);
        return new OpenFeatureFlags(OpenFeatureAPI.getInstance().getClient(domain));
    }

    private static String domain() {
        return "test-" + UUID.randomUUID();
    }

    private static Flag<Boolean> bool(boolean on) {
        return Flag.<Boolean>builder()
                .variant("on", true)
                .variant("off", false)
                .defaultVariant(on ? "on" : "off")
                .build();
    }

    private static Flag<Integer> number(int lines) {
        return Flag.<Integer>builder()
                .variant("lines", lines)
                .defaultVariant("lines")
                .build();
    }

    /** A provider whose start fails, like flagd that cannot be reached: it never becomes ready. */
    static final class UnreachableProvider implements FeatureProvider {

        @Override
        public Metadata getMetadata() {
            return () -> "unreachable";
        }

        @Override
        public void initialize(EvaluationContext evaluationContext) {
            throw new GeneralError("flagd unreachable");
        }

        @Override
        public ProviderEvaluation<Boolean> getBooleanEvaluation(String key, Boolean value, EvaluationContext ctx) {
            throw new GeneralError("not ready");
        }

        @Override
        public ProviderEvaluation<String> getStringEvaluation(String key, String value, EvaluationContext ctx) {
            throw new GeneralError("not ready");
        }

        @Override
        public ProviderEvaluation<Integer> getIntegerEvaluation(String key, Integer value, EvaluationContext ctx) {
            throw new GeneralError("not ready");
        }

        @Override
        public ProviderEvaluation<Double> getDoubleEvaluation(String key, Double value, EvaluationContext ctx) {
            throw new GeneralError("not ready");
        }

        @Override
        public ProviderEvaluation<Value> getObjectEvaluation(String key, Value value, EvaluationContext ctx) {
            throw new GeneralError("not ready");
        }
    }
}
