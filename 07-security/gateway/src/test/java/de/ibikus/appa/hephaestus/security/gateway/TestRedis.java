package de.ibikus.appa.hephaestus.security.gateway;

import org.testcontainers.containers.GenericContainer;

/** One Redis for all gateway tests: the session store, as in Compose and Kubernetes. Started on first use. */
final class TestRedis {

    private static final GenericContainer<?> REDIS = start();

    private TestRedis() {}

    static String url() {
        return "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379);
    }

    private static GenericContainer<?> start() {
        var redis = new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);
        redis.start();
        return redis;
    }
}
