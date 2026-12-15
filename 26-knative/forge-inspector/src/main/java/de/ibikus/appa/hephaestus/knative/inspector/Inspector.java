package de.ibikus.appa.hephaestus.knative.inspector;

import io.cloudevents.CloudEvent;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Handles one CloudEvent of the forge, independent of HTTP: known types are accepted (202), others rejected (400). */
public final class Inspector {

    /** A furnace inspection, sent by the PingSource on a schedule. */
    public static final String INSPECTION = "de.ibikus.hephaestus.forge.inspection";

    /** A maintenance request, sent to the Broker on demand. */
    public static final String MAINTENANCE = "de.ibikus.hephaestus.forge.maintenance";

    /** What a Knative PingSource sends: its type is fixed by Knative, so the schedule's ping counts as an inspection. */
    public static final String PING = "dev.knative.sources.ping";

    private static final Set<String> KNOWN = Set.of(INSPECTION, MAINTENANCE, PING);

    /** The outcome as an HTTP status and the line that was logged. */
    public record Result(int status, String message) {}

    public Result handle(CloudEvent event) {
        if (!KNOWN.contains(event.getType())) {
            return log(400, "rejected id=%s unknown type=%s".formatted(event.getId(), event.getType()));
        }
        String data = event.getData() == null ? "" : new String(event.getData().toBytes(), StandardCharsets.UTF_8);
        return log(
                202,
                "inspected id=%s type=%s source=%s data=%s"
                        .formatted(event.getId(), event.getType(), event.getSource(), data));
    }

    private static Result log(int status, String message) {
        // One line on stdout per event: Knative and kubectl logs pick it up, the e2e test looks for the event id
        System.out.println(message);
        return new Result(status, message);
    }
}
