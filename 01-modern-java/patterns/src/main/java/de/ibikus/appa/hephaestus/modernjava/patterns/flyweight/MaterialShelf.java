package de.ibikus.appa.hephaestus.modernjava.patterns.flyweight;

import de.ibikus.appa.hephaestus.modernjava.java09.Material;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

/**
 * Hands out one instance per material code. Sharing is safe because {@link Material} is immutable. The JDK does the
 * same in {@code Integer.valueOf} (small values) and {@code String.intern}.
 */
public final class MaterialShelf {

    private final ConcurrentMap<String, Material> shared = new ConcurrentHashMap<>();
    private final Function<String, Material> loader;

    public MaterialShelf(Function<String, Material> loader) {
        this.loader = loader;
    }

    public Material material(String code) {
        return shared.computeIfAbsent(code, loader);
    }
}
