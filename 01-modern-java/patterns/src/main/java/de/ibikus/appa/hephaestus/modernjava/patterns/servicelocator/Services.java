package de.ibikus.appa.hephaestus.modernjava.patterns.servicelocator;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Service locator: one registry for the whole program, open to everybody. */
public final class Services {

    private static final Map<Class<?>, Object> REGISTRY = new ConcurrentHashMap<>();

    private Services() {}

    public static <T> void register(Class<T> type, T service) {
        REGISTRY.put(type, service);
    }

    public static <T> T find(Class<T> type) {
        var service = REGISTRY.get(type);
        if (service == null) {
            throw new IllegalStateException("No service registered: " + type.getSimpleName());
        }
        return type.cast(service);
    }

    static void clear() {
        REGISTRY.clear();
    }
}
