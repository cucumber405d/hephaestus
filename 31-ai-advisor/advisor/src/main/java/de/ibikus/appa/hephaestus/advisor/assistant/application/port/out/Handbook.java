package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.Page;
import java.util.List;

/** The pages as their authors wrote them. */
public interface Handbook {

    List<Page> pages();
}
