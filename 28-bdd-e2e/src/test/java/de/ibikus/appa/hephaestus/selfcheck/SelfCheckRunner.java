package de.ibikus.appa.hephaestus.selfcheck;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

/** The shared steps against stubs (no environment): {@code src/test/resources/selfcheck}. */
@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("selfcheck")
@ConfigurationParameter(
        key = GLUE_PROPERTY_NAME,
        value = "de.ibikus.appa.hephaestus.bdd,de.ibikus.appa.hephaestus.selfcheck")
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME, value = "pretty, summary")
public class SelfCheckRunner {}
