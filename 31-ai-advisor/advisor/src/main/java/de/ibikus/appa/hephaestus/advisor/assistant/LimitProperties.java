package de.ibikus.appa.hephaestus.advisor.assistant;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param question time for the whole question, whatever number of model calls it takes */
@ConfigurationProperties("advisor.limits")
public record LimitProperties(
        @DefaultValue("20000") long tokensPerConversation,
        @DefaultValue("500000") long tokensPerDay,
        @DefaultValue("90s") Duration question) {}
