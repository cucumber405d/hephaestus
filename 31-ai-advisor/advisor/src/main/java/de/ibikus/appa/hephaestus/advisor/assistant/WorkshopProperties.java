package de.ibikus.appa.hephaestus.advisor.assistant;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("advisor.workshop")
public record WorkshopProperties(
        @DefaultValue("http://localhost:18311") URI url,
        @DefaultValue("5s") Duration timeout) {}
