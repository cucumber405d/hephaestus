package de.ibikus.appa.hephaestus.contracts.forge.adapter.in.grpc;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junit5.PluginTestTarget;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import de.ibikus.appa.hephaestus.contracts.forge.Containers;
import de.ibikus.appa.hephaestus.contracts.forge.FreePort;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Replays every interaction of a pact against the real gRPC server (protobuf plugin); the subclass says whose pacts. */
@Provider("forge-service-quote")
@SpringBootTest
@Import(Containers.class)
abstract class QuotePactVerification {

    static final int PORT = FreePort.find();

    @DynamicPropertySource
    static void grpcPort(DynamicPropertyRegistry registry) {
        registry.add("spring.grpc.server.port", () -> PORT);
    }

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new PluginTestTarget(Map.of("host", "localhost", "port", PORT, "transport", "grpc")));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    /** The price list in application.yaml already says so; the state names the assumption in the pact. */
    @State("IRON-01 costs 1200 per unit and needs 2 base days")
    void ironOnThePriceList() {}

    @State("FOO is not on the price list")
    void fooUnknown() {}
}
