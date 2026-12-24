package de.ibikus.appa.hephaestus.advisor.assistant;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param load whether the handbook is read at the start
 * @param retry pause between two tries while the model is away
 * @param extra resource pattern of further pages, for example {@code file:/extra/*.md}
 */
@ConfigurationProperties("advisor.handbook")
public record HandbookProperties(
        @DefaultValue("true") boolean load,
        @DefaultValue("10s") Duration retry,
        @DefaultValue("") String extra) {}
