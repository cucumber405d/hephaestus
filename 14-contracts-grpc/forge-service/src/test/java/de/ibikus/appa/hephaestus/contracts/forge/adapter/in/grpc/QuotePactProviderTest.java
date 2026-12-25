package de.ibikus.appa.hephaestus.contracts.forge.adapter.in.grpc;

import au.com.dius.pact.provider.junitsupport.loader.PactFolder;

/**
 * forge-service honours what Ordering expects of QuoteService: the pact committed in ../pacts. Scenario 2 of
 * scripts/breaking-change.sh — a field Ordering reads, removed wire-compatibly — passes buf and fails here.
 */
@PactFolder("../pacts")
class QuotePactProviderTest extends QuotePactVerification {}
