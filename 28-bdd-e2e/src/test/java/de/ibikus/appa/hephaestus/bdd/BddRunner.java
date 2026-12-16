package de.ibikus.appa.hephaestus.bdd;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;

/**
 * The Gherkin e2e of one subproject (profile bdd): the POM passes {@code cucumber.features} =
 * {@code <subproject>/e2e/features}, which replaces the selector below. A run that discovers no scenario fails
 * (Suite failIfNoTests); {@link BddPreflight} names the missing path.
 */
@Suite
@IncludeEngines("cucumber")
@SelectPackages("de.ibikus.appa.hephaestus.bdd")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "de.ibikus.appa.hephaestus.bdd")
@ConfigurationParameter(
        key = PLUGIN_PROPERTY_NAME,
        value = "pretty, summary, html:target/cucumber/report.html, json:target/cucumber/report.json")
public class BddRunner {}
