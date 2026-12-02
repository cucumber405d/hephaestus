package de.ibikus.appa.hephaestus.restservice.catalog.adapter.in.web;

import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI for the hand-written contract while the generated documentation stays off.
 *
 * <p>{@code springdoc.api-docs.enabled=false} switches off every springdoc auto-configuration, Swagger UI included,
 * because the UI is conditional on a {@link SpringDocConfiguration} bean. Declaring that bean and the two beans the UI
 * needs (the setup the springdoc FAQ gives for "Swagger UI with a provided spec") brings the UI back without the
 * {@code /v3/api-docs} endpoint; {@code springdoc.swagger-ui.url} points it at {@code /catalog-api.yaml}.
 */
@Configuration(proxyBeanMethods = false)
class SwaggerUiConfiguration {

    @Bean
    SpringDocConfiguration springDocConfiguration() {
        return new SpringDocConfiguration();
    }

    @Bean
    SpringDocConfigProperties springDocConfigProperties() {
        return new SpringDocConfigProperties();
    }

    @Bean
    ObjectMapperProvider objectMapperProvider(SpringDocConfigProperties springDocConfigProperties) {
        return new ObjectMapperProvider(springDocConfigProperties);
    }
}
