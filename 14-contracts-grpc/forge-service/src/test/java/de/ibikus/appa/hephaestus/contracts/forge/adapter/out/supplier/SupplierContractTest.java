package de.ibikus.appa.hephaestus.contracts.forge.adapter.out.supplier;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.contracts.forge.domain.SupplyResult.Delivered;
import de.ibikus.appa.hephaestus.contracts.forge.domain.SupplyResult.PermanentFailure;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.cloud.contract.stubrunner.junit.StubRunnerExtension;
import org.springframework.cloud.contract.stubrunner.spring.StubRunnerProperties;

/**
 * The ACL against the supplier as its contract describes it: the stubs Spring Cloud Contract generated from
 * supplier-stub's contracts (src/test/resources/contracts/lieferant), not a hand-written server. When the supplier
 * changes an answer, its own build fails first; when Forge misreads one, this test does.
 */
class SupplierContractTest {

    private static final String SUPPLIER = "contracts-grpc-supplier-stub";

    // tag::stub-runner[]
    @RegisterExtension
    static StubRunnerExtension stubs = new StubRunnerExtension()
            .downloadStub("de.ibikus.appa.hephaestus", SUPPLIER, "+", "stubs")
            .stubsMode(StubRunnerProperties.StubsMode.CLASSPATH);
    // end::stub-runner[]

    @Test
    void status0IsDelivered() {
        assertThat(supplier().order("IRON-01", 5)).isEqualTo(new Delivered(5));
    }

    @Test
    void status17IsAnUnknownArticle() {
        assertThat(supplier().order("FOO", 1)).isEqualTo(new PermanentFailure(PermanentFailure.UNKNOWN_ARTICLE));
    }

    @Test
    void status42IsPermanentlyNotDeliverable() {
        assertThat(supplier().order("MITHRIL-01", 1)).isEqualTo(new PermanentFailure(PermanentFailure.NOT_DELIVERABLE));
    }

    private static HttpSupplier supplier() {
        return new HttpSupplier(stubs.findStubUrl(SUPPLIER).toString(), Duration.ofSeconds(2));
    }
}
