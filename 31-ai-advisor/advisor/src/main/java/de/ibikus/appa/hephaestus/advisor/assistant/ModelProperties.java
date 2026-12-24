package de.ibikus.appa.hephaestus.advisor.assistant;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param contextWindow tokens the model sees at once, prompt and answer together
 * @param maxAnswerTokens tokens an answer may have
 * @param techniques what is done on top of the plain prompt
 */
@ConfigurationProperties("advisor.model")
public record ModelProperties(
        @DefaultValue("8192") int contextWindow,
        @DefaultValue("800") int maxAnswerTokens,
        @DefaultValue Set<Technique> techniques) {}
