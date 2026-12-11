package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import dev.openfeature.sdk.FlagEvaluationDetails;
import dev.openfeature.sdk.Hook;
import dev.openfeature.sdk.HookContext;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;

/**
 * Counts every flag evaluation by key, variant and reason (Prometheus: feature_flag_evaluations_total): during a
 * rollout it shows how many evaluations got the new path, and a reason ERROR or DEFAULT shows a broken flag source.
 */
class FlagMetricsHook implements Hook<Object> {

    static final String METRIC = "feature_flag.evaluations";

    private final MeterRegistry registry;

    FlagMetricsHook(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void after(HookContext<Object> ctx, FlagEvaluationDetails<Object> details, Map<String, Object> hints) {
        count(ctx.getFlagKey(), details.getVariant(), details.getReason());
    }

    @Override
    public void error(HookContext<Object> ctx, Exception error, Map<String, Object> hints) {
        count(ctx.getFlagKey(), null, "ERROR");
    }

    private void count(String key, String variant, String reason) {
        registry.counter(
                        METRIC,
                        "key",
                        key,
                        "variant",
                        variant == null ? "none" : variant,
                        "reason",
                        reason == null ? "UNKNOWN" : reason)
                .increment();
    }
}
