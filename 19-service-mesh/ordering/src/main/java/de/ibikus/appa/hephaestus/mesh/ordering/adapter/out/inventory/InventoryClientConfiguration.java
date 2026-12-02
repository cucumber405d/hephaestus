package de.ibikus.appa.hephaestus.mesh.ordering.adapter.out.inventory;

import de.ibikus.appa.hephaestus.mesh.ordering.adapter.out.inventory.InventoryResilienceProperties.Resilience;
import de.ibikus.appa.hephaestus.mesh.ordering.application.port.out.InventoryPort;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ApiVersionInserter;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Builds the Inventory client explicitly: base URL, connect and read timeouts, and the API-Version header for the
 * version declared on each interface method. (@ImportHttpServices could register the proxy with less code; the
 * explicit factory keeps every knob visible for learning.)
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({InventoryClientProperties.class, InventoryResilienceProperties.class})
class InventoryClientConfiguration {

    @Bean
    InventoryHttpApi inventoryHttpApi(
            RestClient.Builder builder,
            InventoryClientProperties properties,
            InventoryResilienceProperties resilience) {
        return create(
                builder,
                new InventoryClientProperties(
                        properties.url(), properties.connectTimeout(), readTimeout(properties, resilience)));
    }

    /** Mode r4j: Resilience4j wraps the HTTP adapter and becomes the port Ordering's service uses. */
    @Bean
    @Primary
    @ConditionalOnProperty(name = "ordering.inventory.resilience", havingValue = "r4j")
    InventoryPort resilientInventory(InventoryHttpAdapter adapter, InventoryResilienceProperties resilience) {
        return new ResilientInventoryClient(adapter, resilience);
    }

    /** Mode none: one long attempt (above the mesh's 3 s); mode r4j: the per-attempt timeout. */
    static Duration readTimeout(InventoryClientProperties properties, InventoryResilienceProperties resilience) {
        return resilience.resilience() == Resilience.R4J ? resilience.attemptTimeout() : properties.readTimeout();
    }

    /** Also used by tests to build a client against a stub server without a Spring context. */
    static InventoryHttpApi create(RestClient.Builder builder, InventoryClientProperties properties) {
        var httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                // HTTP/1.1: no h2c upgrade attempt against a plain-HTTP Tomcat
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        var restClient = builder.baseUrl(properties.url().toString())
                .requestFactory(requestFactory)
                .apiVersionInserter(ApiVersionInserter.useHeader("API-Version"))
                .build();
        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(InventoryHttpApi.class);
    }
}
