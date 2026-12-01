package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Properties;

/**
 * Which workflow code this jar carries, fixed at build time ({@code -Dwf.variant=…}) for the upgrade drill: three
 * images from one source. Read once from the classpath, so it is a constant for the workflow code — not
 * configuration that could differ between the run and its replay on the same jar.
 *
 * <ul>
 *   <li>{@code v1} — one reminder; the code before the change.
 *   <li>{@code v2} — a second reminder, behind {@code Workflow.getVersion}: running v1 workflows keep the old path.
 *   <li>{@code unsafe} — the second reminder without {@code getVersion}: what goes wrong without it.
 * </ul>
 */
public enum WorkflowVariant {
    V1,
    V2,
    UNSAFE;

    private static volatile WorkflowVariant current = load();

    public static WorkflowVariant current() {
        return current;
    }

    /** Tests only: replays the same history against another variant. */
    static void override(WorkflowVariant variant) {
        current = variant;
    }

    static void reset() {
        current = load();
    }

    private static WorkflowVariant load() {
        var properties = new Properties();
        try (var in = WorkflowVariant.class.getResourceAsStream("/workflow-variant.properties")) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var value = properties.getProperty("variant", "v2").trim();
        return value.startsWith("@") ? V2 : valueOf(value.toUpperCase(java.util.Locale.ROOT));
    }
}
