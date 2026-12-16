package de.ibikus.appa.hephaestus.bdd.steps.kube;

import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import java.time.Duration;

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

    /**
     * Runs {@code sh -c <command>} in a pod (its first container unless {@code container} is given) and returns stdout
     * without carriage returns. A non-zero exit is not an error: curl exits non-zero on a reset connection.
     */
    public String exec(String namespace, String pod, String container, String command, Duration timeout) {
        var out = new java.io.ByteArrayOutputStream();
        var err = new java.io.ByteArrayOutputStream();
        var resource = client().pods().inNamespace(namespace).withName(pod);
        var exec = container == null
                ? resource.writingOutput(out).writingError(err)
                : resource.inContainer(container).writingOutput(out).writingError(err);
        try (var watch = exec.exec("sh", "-c", command)) {
            watch.exitCode().get(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException(
                    "exec in " + pod + " timed out after " + timeout.toSeconds() + " s: " + command);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException("exec in " + pod + " failed: " + command + "; " + err, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted: " + command, e);
        }
        return out.toString(java.nio.charset.StandardCharsets.UTF_8).replace("\r", "");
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
