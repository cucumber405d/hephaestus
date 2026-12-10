package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.FeatureFlags;
import dev.openfeature.contrib.providers.flagd.Config;
import dev.openfeature.contrib.providers.flagd.FlagdOptions;
import dev.openfeature.contrib.providers.flagd.FlagdProvider;
import dev.openfeature.sdk.OpenFeatureAPI;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenFeature with the flagd provider. The provider is set without waiting: Ordering starts even when flagd is down
 * and serves the code defaults until the first flag set arrives (the flag source is no point of failure).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(FlagsProperties.class)
class FeatureFlagsConfiguration {

    /** OpenFeature domain of this service's client: its provider is independent of any other in the JVM. */
    static final String DOMAIN = "ordering";

    @Bean
    FeatureFlags featureFlags(FlagsProperties properties, MeterRegistry registry) {
        var api = OpenFeatureAPI.getInstance();
        api.setProvider(DOMAIN, new FlagdProvider(options(properties)));
        var client = api.getClient(DOMAIN);
        client.addHooks(new FlagMetricsHook(registry));
        return new OpenFeatureFlags(client);
    }

    /** Closes the provider's sync stream with the context. */
    @Bean
    DisposableBean openFeatureShutdown() {
        return () -> OpenFeatureAPI.getInstance().shutdown();
    }

    static FlagdOptions options(FlagsProperties properties) {
        return FlagdOptions.builder()
                .resolverType(
                        properties.provider() == FlagsProperties.Mode.IN_PROCESS
                                ? Config.Resolver.IN_PROCESS
                                : Config.Resolver.RPC)
                .host(properties.host())
                .port(properties.portOrDefault())
                .deadline((int) properties.deadline().toMillis())
                .build();
    }
}
