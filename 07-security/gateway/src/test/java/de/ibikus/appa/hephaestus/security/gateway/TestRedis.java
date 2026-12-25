package de.ibikus.appa.hephaestus.security.gateway;

import org.testcontainers.containers.GenericContainer;

/** One Redis for all gateway tests: the session store, as in Compose and Kubernetes. Started on first use. */
final class TestRedis {

    private static final GenericContainer<?> REDIS = start();

    private TestRedis() {}

    static String url() {
        return "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379);
    }

    /** How many keys, that is sessions, the store holds. */
    static long sessions() {
        return Long.parseLong(cli("DBSIZE"));
    }

    private static String cli(String... arguments) {
        var command = new String[arguments.length + 1];
        command[0] = "redis-cli";
        System.arraycopy(arguments, 0, command, 1, arguments.length);
        try {
            return REDIS.execInContainer(command).getStdout().strip();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static GenericContainer<?> start() {
        var redis = new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);
        redis.start();
        return redis;
    }
}
