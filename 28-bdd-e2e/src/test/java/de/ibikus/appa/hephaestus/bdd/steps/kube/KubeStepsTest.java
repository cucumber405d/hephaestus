package de.ibikus.appa.hephaestus.bdd.steps.kube;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.server.mock.EnableKubernetesMockClient;
import org.junit.jupiter.api.Test;

@EnableKubernetesMockClient(crud = true)
class KubeStepsTest {

    KubernetesClient client;

    @Test
    void outsidePodIsDeletedAfterTheScenario() {
        Kube kube = new Kube();
        kube.use(client);
        ScenarioContext context = new ScenarioContext();
        KubeSteps steps = new KubeSteps(context, kube, "hephaestus-19");

        steps.startOutsidePod("outside", "http://ordering:8080/actuator/health");
        Pod pod = client.pods().inNamespace("hephaestus-19").withName("outside").get();
        assertThat(pod.getMetadata().getLabels()).containsEntry("istio.io/dataplane-mode", "none");
        assertThat(pod.getSpec().getContainers().getFirst().getImage()).isEqualTo(KubeSteps.CURL_IMAGE);

        context.cleanUp();

        assertThat(client.pods()
                        .inNamespace("hephaestus-19")
                        .withName("outside")
                        .get())
                .isNull();
    }
}
