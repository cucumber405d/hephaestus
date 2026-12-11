package de.ibikus.appa.hephaestus.flags.ordering.adapter.out.flags;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the flags come from. {@code in-process}: the provider syncs the whole flag set from flagd (port 8015) and
 * evaluates locally; {@code rpc}: every evaluation is a call to flagd (port 8013). Port empty = the mode's default.
 */
@ConfigurationProperties("flags")
record FlagsProperties(
        @DefaultValue("in-process") Mode provider,
        @DefaultValue("localhost") String host,
        @Nullable Integer port,
        @DefaultValue("500ms") Duration deadline) {

    enum Mode {
        IN_PROCESS,
        RPC
    }

    int portOrDefault() {
        return port != null ? port : provider == Mode.IN_PROCESS ? 8015 : 8013;
    }
}
