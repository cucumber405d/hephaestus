package de.ibikus.appa.hephaestus.modernjava.patterns.servicelocator;

@FunctionalInterface
public interface Stock {

    boolean reserve(String product);
}
