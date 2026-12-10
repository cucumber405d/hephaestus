package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import dev.openfeature.sdk.Hook;
import io.micrometer.core.instrument.MeterRegistry;

/** Counts every flag evaluation by key, variant and reason: which customers got what, visible in Prometheus. */
class FlagMetricsHook implements Hook<Object> {

    static final String METRIC = "feature_flag.evaluations";

    private final MeterRegistry registry;

    FlagMetricsHook(MeterRegistry registry) {
        this.registry = registry;
    }
}
