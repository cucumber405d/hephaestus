package de.ibikus.appa.hephaestus.contracts.supplier;

import io.restassured.module.mockmvc.RestAssuredMockMvc;
import org.junit.jupiter.api.BeforeEach;

/**
 * Base of the provider tests that Spring Cloud Contract generates from src/test/resources/contracts: the supplier's
 * controller on MockMvc, no Spring context and no server.
 */
public abstract class SupplierContractBase {

    @BeforeEach
    void setUp() {
        RestAssuredMockMvc.standaloneSetup(new LieferantController());
    }
}
