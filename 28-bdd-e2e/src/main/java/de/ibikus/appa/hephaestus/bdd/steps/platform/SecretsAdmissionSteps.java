package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.scripts.SubprojectLib;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.time.Duration;

/**
 * 21: secrets from OpenBao, HTTPS from cert-manager, image admission by Kyverno, on kind. The checks are the functions
 * of {@code 21-supply-chain-secrets/scripts/lib.sh} that its e2e.sh uses too; secrets are compared as short hashes and
 * never reach the output.
 */
public class SecretsAdmissionSteps {

    private static final String TAG = "bdd-tag";

    private final ScenarioContext context;
    private final SubprojectLib lib;
    private String secretBefore;
    private String sealBefore;

    public SecretsAdmissionSteps(ScenarioContext context, SubprojectLib lib) {
        this.context = context;
        this.lib = lib;
    }

    @Given("OpenBao is unsealed")
    public void unsealed() {
        lib.call("bao_unsealed");
    }

    @Then("Ordering's client secret from OpenBao gets a token at Keycloak")
    public void clientCredentials() {
        assertThat(lib.call("client_credentials_code"))
                .as("client credentials for ordering")
                .isEqualTo("200");
    }

    @Then("alice logs in with her password from OpenBao and orders")
    public void aliceOrders() {
        assertThat(lib.call("order_as_alice"))
                .as("order as alice (target/e2e/order.json)")
                .isEqualTo("201");
    }

    @Then("the shop answers over HTTPS with a chain of the cert-manager CA")
    public void https() {
        assertThat(lib.call("https_check"))
                .as("readiness over HTTPS (from the host or a pod)")
                .endsWith(" 200");
    }

    @Then("our signed image is admitted in hephaestus-21")
    public void goodAdmitted() {
        String answer = lib.call("admit", good());
        assertThat(answer).as("admission of our signed image").startsWith("pod/");
    }

    @Then("the variant {word} of Inventory is denied by {string} with {string}")
    public void variantDenied(String variant, String policy, String text) {
        denied(lib.call(Duration.ofMinutes(15), "variant", variant), policy, text);
    }

    @Then("the image {string} is denied by {string} with {string}")
    public void imageDenied(String image, String policy, String text) {
        denied(image, policy, text);
    }

    @When("our signed image is tagged in the local registry")
    public void tagGood() {
        lib.call("registry_tag", good(), TAG);
    }

    @Then("by that tag it is admitted, pinned to its digest")
    public void pinned() {
        String good = good();
        String image = lib.call("admit", tagged(), "-o", "jsonpath={.spec.containers[0].image}");
        assertThat(image)
                .as("image of the admitted pod")
                .startsWith(good.substring(0, good.indexOf('@')))
                .endsWith(good.substring(good.indexOf('@')));
    }

    @When("the tag is moved to the unsigned variant")
    public void tagMoved() {
        lib.call("registry_tag", lib.call(Duration.ofMinutes(15), "variant", "unsigned"), TAG);
    }

    @Then("by that tag it is denied by {string} with {string}")
    public void taggedDenied(String policy, String text) {
        denied(tagged(), policy, text);
    }

    @When("the unsigned variant runs in the namespace supply-audit")
    public void audit() {
        String unsigned = lib.call(Duration.ofMinutes(15), "variant", "unsigned");
        context.onCleanup(() -> lib.quietly("kubectl", "delete", "namespace", "supply-audit", "--wait=false"));
        // the bash e2e deletes it without waiting: a namespace still terminating cannot take a pod
        Waits.until(
                "namespace supply-audit gone",
                Duration.ofSeconds(180),
                () -> lib.succeeds("kubectl", "get", "namespace", "supply-audit"),
                exists -> !exists);
        lib.call("kubectl", "create", "namespace", "supply-audit");
        lib.call(
                "kubectl",
                "-n",
                "supply-audit",
                "run",
                "unsigned",
                "--image=" + unsigned,
                "--restart=Never",
                "-o",
                "name");
    }

    @Then("a policy report there records audit-supply-images as fail within {int} seconds")
    public void auditReport(int seconds) {
        Waits.until(
                "policy report audit-supply-images fail",
                Duration.ofSeconds(seconds),
                () -> lib.succeeds("audit_report_fails"),
                Boolean::booleanValue);
    }

    @When("OpenBao is restarted")
    public void restart() {
        secretBefore = lib.call("secret_hash");
        sealBefore = lib.call("seal_hash");
        lib.call(Duration.ofMinutes(10), "bao_restart");
    }

    @Then("it is unsealed again by itself")
    public void unsealedAgain() {
        lib.call("bao_unsealed");
    }

    @Then("the ExternalSecrets sync again with the same values and the same seal key")
    public void sameValues() {
        lib.call(Duration.ofMinutes(3), "externalsecret_resync");
        assertThat(lib.call("secret_hash"))
                .as("Secret oauth2-clients across the restart")
                .isEqualTo(secretBefore);
        assertThat(lib.call("seal_hash")).as("seal key across the restart").isEqualTo(sealBefore);
    }

    private void denied(String image, String policy, String text) {
        String answer = lib.call("admit", image);
        assertThat(answer)
                .as("admission of %s", image)
                .contains("denied the request")
                .contains(policy)
                .contains(text);
    }

    private String good() {
        String good = lib.call("good_image");
        assertThat(good).as("our image (target/supply/images.txt)").contains("@sha256:");
        return good;
    }

    private String tagged() {
        String good = good();
        return good.substring(0, good.indexOf('@')) + ":" + TAG;
    }
}
