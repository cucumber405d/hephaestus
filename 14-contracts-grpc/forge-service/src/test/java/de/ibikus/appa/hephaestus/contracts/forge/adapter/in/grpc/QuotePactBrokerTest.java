package de.ibikus.appa.hephaestus.contracts.forge.adapter.in.grpc;

import au.com.dius.pact.provider.junitsupport.loader.PactBroker;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The same verification with the pacts a Pact Broker selects (Ordering's main branch and every version deployed), and
 * the results sent back to it: that is what can-i-deploy asks. Runs only from scripts/can-i-deploy.sh, which sets
 * pactbroker.url, pact.verifier.publishResults and pact.provider.version.
 */
@PactBroker
@EnabledIfSystemProperty(named = "pactbroker.url", matches = "http.+")
class QuotePactBrokerTest extends QuotePactVerification {}
