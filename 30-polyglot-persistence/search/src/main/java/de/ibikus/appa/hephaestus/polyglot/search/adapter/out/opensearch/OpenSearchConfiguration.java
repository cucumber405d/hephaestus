package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.opensearch;

import java.net.http.HttpClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenSearchConfiguration {

    /** Plain HTTP/1.1: the JDK client would offer the upgrade to HTTP/2 with every first request. */
    @Bean
    ClientHttpRequestFactoryBuilder<?> openSearchHttp() {
        return ClientHttpRequestFactoryBuilder.jdk()
                .withHttpClientCustomizer(client -> client.version(HttpClient.Version.HTTP_1_1));
    }
}
