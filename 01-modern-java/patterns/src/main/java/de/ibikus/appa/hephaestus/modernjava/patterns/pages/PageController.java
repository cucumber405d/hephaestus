package de.ibikus.appa.hephaestus.modernjava.patterns.pages;

import java.util.Optional;

/** Page controller: one object per page. Reads the request, asks the model, fills the template. */
@FunctionalInterface
public interface PageController {

    /** @param rest what follows the path of the page; empty answer: there is no such page */
    Optional<Html> show(String rest);
}
