package de.ibikus.appa.hephaestus.modernjava.patterns.flyweight;

import de.ibikus.appa.hephaestus.modernjava.java09.Material;

/** A piece of metal: its weight is its own, its material is shared with all billets of the same kind. */
public record Billet(Material material, int weightGrams) {}
