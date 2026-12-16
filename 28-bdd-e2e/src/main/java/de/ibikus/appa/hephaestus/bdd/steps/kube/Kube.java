package de.ibikus.appa.hephaestus.bdd.steps.kube;

import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;

/** The Kubernetes client of the scenarios: the current kubeconfig context (kind-hephaestus), built on first use. */
public class Kube {

    private static KubernetesClient shared;
    private KubernetesClient client;

    public KubernetesClient client() {
        if (client == null) {
            client = sharedClient();
        }
        return client;
    }

    /** Tests: a mock server's client. */
    void use(KubernetesClient testClient) {
        this.client = testClient;
    }

    private static synchronized KubernetesClient sharedClient() {
        if (shared == null) {
            shared = new KubernetesClientBuilder().build();
        }
        return shared;
    }
}
